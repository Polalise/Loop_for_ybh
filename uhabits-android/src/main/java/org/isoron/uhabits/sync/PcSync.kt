/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.*
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.utils.ModelAccess
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class ConflictChoice { APP, PC }
data class SyncConflictItem(
    val key: String,
    val label: String,
    val appRecord: JSONObject?,
    val pcRecord: JSONObject?,
    val habit: JSONObject?
)
class SyncConflict(val labels: List<String>, val items: List<SyncConflictItem> = emptyList()) : IOException("양쪽에서 다르게 바뀐 기록 ${labels.size}개") {
    internal var preservation: Preservation? = null
    internal var recovery: SyncRecovery? = null
}

enum class SyncBlockReason { PC_RESTORED, APP_DB_REPLACED, BULK_DELETE }
enum class SyncRecovery { MERGE_ALL, APPLY_DELETIONS }

/** Sync stopped before writing anything, because continuing could delete many records on one side. */
class SyncBlocked(
    val reason: SyncBlockReason,
    val pcLoss: SyncLoss? = null,
    val appLoss: SyncLoss? = null,
    val choice: ConflictChoice? = null,
    /** Keys this stop would remove on either side; "apply deletions" approves exactly these and nothing else. */
    val deletions: Set<String> = emptySet()
) : IOException("기록 보호를 위해 동기화를 멈췄습니다 ($reason)")

/** The PC's meal revision is behind this app's cursor, as after restoring an older PC DB. */
class MealCursorAhead : IOException("PC 식사 기록이 이전 상태로 돌아갔습니다.")

/** Three-way record merge. Absence is a deletion, never a blanket snapshot overwrite. */
object SyncMerge {
    fun canonical(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(value.opt(it)) }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
        is Number -> value.toString().toBigDecimal().stripTrailingZeros().toString()
        is Boolean -> value.toString()
        else -> JSONObject.quote(value.toString())
    }

    fun records(json: JSONObject): Map<String, JSONObject> = json.keys().asSequence().associateWith { json.getJSONObject(it) }

    /** Keys whose record differs between [current] and [target], including keys present on one side only. */
    fun changedKeys(current: Map<String, JSONObject>, target: Map<String, JSONObject>): Set<String> =
        (current.keys + target.keys).filterTo(sortedSetOf()) { canonical(current[it]) != canonical(target[it]) }

    fun json(records: Map<String, JSONObject>) = JSONObject().apply { records.toSortedMap().forEach { (key, value) -> put(key, value) } }

    fun merge(base: Map<String, JSONObject>, local: Map<String, JSONObject>, remote: Map<String, JSONObject>, choice: ConflictChoice? = null): Map<String, JSONObject> {
        val result = mutableMapOf<String, JSONObject>()
        val conflicts = mutableSetOf<String>()
        (base.keys + local.keys + remote.keys).forEach { key ->
            val b = base[key]; val l = local[key]; val r = remote[key]
            val selected = when {
                canonical(l) == canonical(r) -> l
                canonical(l) == canonical(b) -> r
                canonical(r) == canonical(b) -> l
                choice == ConflictChoice.APP -> l
                choice == ConflictChoice.PC -> r
                else -> { conflicts.add(key); l }
            }
            if (selected != null) result[key] = selected
        }
        // A deleted habit racing with a newly added entry requires an explicit family choice.
        val orphans = result.keys.filter { it.startsWith("entry:") && "habit:${it.split(':')[1]}" !in result }.map { it.split(':')[1] }.toSet()
        orphans.forEach { uuid ->
            if (choice == null) conflicts.add("habit:$uuid")
            else {
                result.keys.filter { it == "habit:$uuid" || it.startsWith("entry:$uuid:") }.toList().forEach { result.remove(it) }
                val source = if (choice == ConflictChoice.APP) local else remote
                source.filterKeys { it == "habit:$uuid" || it.startsWith("entry:$uuid:") }.forEach { (key, value) -> result[key] = value }
            }
        }
        if (conflicts.isNotEmpty()) {
            val items = comparison(conflicts, local, remote, base)
            throw SyncConflict(items.map { it.label }, items)
        }
        return result
    }

    internal fun comparison(
        keys: Set<String>, local: Map<String, JSONObject>, remote: Map<String, JSONObject>, base: Map<String, JSONObject> = emptyMap()
    ): List<SyncConflictItem> = keys.sorted().map { key ->
        val uuid = key.split(':')[1]
        val habit = local["habit:$uuid"] ?: remote["habit:$uuid"] ?: base["habit:$uuid"]
        val title = habit?.optString("name") ?: uuid
        val date = if (key.startsWith("entry:")) LocalDate.fromUnixTime(key.substringAfterLast(':').toLong()) else null
        val label = if (date != null) "$title · ${date.year}년 ${date.month}월 ${date.day}일" else title
        fun copy(record: JSONObject?) = record?.let { JSONObject(it.toString()) }
        SyncConflictItem(key, label, copy(local[key]), copy(remote[key]), copy(habit))
    }
}

class PcSync internal constructor(
    private val context: Context,
    private val transport: ((String, JSONObject?) -> String)?
) {
    private constructor(context: Context) : this(context, null)

    private val app get() = (context.applicationContext as HabitsApplication).component
    private val routine get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val file = AtomicFile(File(context.noBackupFilesDir, "pc-sync.json"))
    private val mutex = Mutex()
    private var state = loadState()

    private fun loadState() = try {
        // openRead also recovers AtomicFile's .bak if a crash happened between rename and write.
        JSONObject(file.openRead().use { it.readBytes().toString(Charsets.UTF_8) })
    } catch (_: java.io.FileNotFoundException) { JSONObject() }

    val isConfigured get() = state.has("connection")
    val serverId get() = state.optJSONObject("connection")?.optString("server_id") ?: ""
    val endpoint get() = state.optJSONObject("connection")?.optString("url") ?: ""
    var status: String = if (isConfigured) "PC 동기화 준비" else "PC 연결 안 됨"
        private set

    /** The last safety stop, kept in memory until a sync succeeds or the PC is disconnected. */
    @Volatile var blocked: SyncBlocked? = null
        private set

    private fun save() {
        try {
            val stream = file.startWrite()
            try { stream.write(state.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) }
            catch (e: Exception) { file.failWrite(stream); throw e }
        } catch (e: Exception) {
            // Keep the in-memory journal aligned with AtomicFile after a failed replacement.
            state = loadState()
            throw e
        }
    }

    suspend fun configure(text: String) = mutex.withLock {
        val connection = JSONObject(text)
        val url = URL(connection.getString("url"))
        require(url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null && url.query == null && url.ref == null && url.path in listOf("", "/")) { "HTTPS 서버 주소가 필요합니다." }
        require(connection.getString("token").matches(Regex("[A-Za-z0-9_-]{32,128}"))) { "연결키가 올바르지 않습니다." }
        require(connection.getString("fingerprint").matches(Regex("[a-fA-F0-9]{64}"))) { "인증서 정보가 올바르지 않습니다." }
        UUID.fromString(connection.getString("server_id"))
        require(!isConfigured || state.getJSONObject("connection").getString("server_id") == connection.getString("server_id")) { "다른 PC입니다. 먼저 연결 해제 후 가져오세요." }
        state.put("connection", connection)
        save()
        status = "PC 연결 설정됨 · 동기화 대기"
    }

    suspend fun disconnect() = mutex.withLock {
        state = JSONObject()
        save()
        blocked = null
        status = "PC 연결 안 됨 · 앱 기록 유지"
    }

    /**
     * Identifies this habit DB file. A recreated or replaced DB has no row yet and receives a new ID,
     * which no longer matches the ID saved in pc-sync.json. Written before the JSON, never migrated.
     */
    private fun databaseId(): String {
        val db = DatabaseUtils.openDatabase()
        db.execSQL("CREATE TABLE IF NOT EXISTS PcSyncIdentity (id TEXT NOT NULL PRIMARY KEY)")
        db.rawQuery("SELECT id FROM PcSyncIdentity ORDER BY rowid LIMIT 1", null).use { if (it.moveToFirst()) return it.getString(0) }
        val id = UUID.randomUUID().toString()
        db.execSQL("INSERT INTO PcSyncIdentity (id) VALUES (?)", arrayOf<Any>(id))
        return id
    }

    fun exportRecords(): Map<String, JSONObject> {
        val records = mutableMapOf<String, JSONObject>()
        app.habitList.forEach { h ->
            val uuid = requireNotNull(h.uuid)
            records["habit:$uuid"] = JSONObject().apply {
                put("name", h.name); put("description", h.description); put("question", h.question)
                put("freqNum", h.frequency.numerator); put("freqDen", h.frequency.denominator)
                put("color", h.color.paletteIndex); put("position", h.position); put("archived", h.isArchived)
                put("type", h.type.value); put("targetType", h.targetType.value); put("targetValue", h.targetValue); put("unit", h.unit)
                put("category", routine.categoryFor(uuid) ?: JSONObject.NULL)
                put("reminder", h.reminder?.let { JSONObject().put("hour", it.hour).put("minute", it.minute).put("days", it.days.toInteger()) } ?: JSONObject.NULL)
            }
            h.originalEntries.getKnown().filter { it.value != Entry.UNKNOWN || it.notes.isNotEmpty() }.forEach { entry ->
                records["entry:$uuid:${entry.date.unixTime}"] = JSONObject().put("value", entry.value).put("notes", entry.notes)
            }
        }
        return records
    }

    /**
     * Makes the app hold [records], touching only what differs from [current] (the app's own export).
     * One remote check rewrites one entry and recomputes one habit instead of every habit and entry.
     */
    private fun applyRecords(records: Map<String, JSONObject>, current: Map<String, JSONObject>) {
        val changed = SyncMerge.changedKeys(current, records)
        if (changed.isEmpty()) return
        // Decode before opening the transaction: malformed remote input must not mutate models.
        val decoded = records.filterKeys { it.startsWith("habit:") && it in changed }.mapValues { (_, json) ->
            app.modelFactory.buildHabit().apply {
                name = json.getString("name"); description = json.getString("description"); question = json.getString("question")
                frequency = Frequency(json.getInt("freqNum"), json.getInt("freqDen"))
                color = PaletteColor(json.getInt("color")); position = json.getInt("position"); isArchived = json.getBoolean("archived")
                type = HabitType.fromInt(json.getInt("type")); targetType = NumericalHabitType.fromInt(json.getInt("targetType"))
                targetValue = json.getDouble("targetValue"); unit = json.getString("unit")
                reminder = json.optJSONObject("reminder")?.let { Reminder(it.getInt("hour"), it.getInt("minute"), WeekdayList(it.getInt("days"))) }
            }
        }
        // A key missing from [records] is a deletion: the entry becomes unknown, the habit is removed.
        val entries = changed.filter { it.startsWith("entry:") }.groupBy({ it.split(':')[1] }) { key ->
            val date = LocalDate.fromUnixTime(key.substringAfterLast(':').toLong())
            records[key]?.let { Entry(date, it.getInt("value"), it.getString("notes")) } ?: Entry(date, Entry.UNKNOWN, "")
        }
        val touched = changed.map { it.split(':')[1] }.toSet()
        val db = DatabaseUtils.openDatabase()
        db.beginTransaction()
        try {
            app.habitList.toList().filter { "habit:${it.uuid}" in changed && "habit:${it.uuid}" !in records }.forEach { h ->
                routine.assign(requireNotNull(h.uuid), null)
                app.habitList.remove(h)
            }
            touched.filter { "habit:$it" in records }.sortedBy { records.getValue("habit:$it").getInt("position") }.forEach { uuid ->
                val key = "habit:$uuid"
                var habit = app.habitList.getByUUID(uuid)
                val data = decoded[key]
                if (data != null) {
                    data.uuid = uuid
                    val target = habit ?: app.modelFactory.buildHabit().apply { copyFrom(data); app.habitList.add(this) }
                    target.copyFrom(data)
                    app.habitList.update(listOf(target))
                    val json = records.getValue(key)
                    if (json.optString("category") == "project") routine.ensureProjectCategory()
                    routine.assign(uuid, if (json.isNull("category")) null else json.getString("category"))
                    habit = target
                }
                // Only an existing, unchanged habit can lack decoded data, so a habit is always found here.
                val model = requireNotNull(habit) { "Habit $uuid is missing" }
                entries[uuid]?.forEach { model.originalEntries.add(it) }
                model.recompute()
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            (app.habitList as? SQLiteHabitList)?.reload()
            throw e
        } finally { db.endTransaction() }
        app.habitList.resort()
        app.reminderScheduler.scheduleAll()
        app.widgetUpdater.updateWidgets()
    }

    suspend fun mealRequest(path: String, body: JSONObject): JSONObject = mutex.withLock {
        require(isConfigured) { "사진 분석에는 PC 연결이 필요합니다. 오늘 화면에서 PC 연결을 설정해 주세요." }
        require(path in listOf("/v1/meals/sync", "/v1/meals/analyze"))
        withContext(Dispatchers.IO) { request(path, body) }
    }

    private fun pinnedTrust(pin: String) = object : X509TrustManager {
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw java.security.cert.CertificateException("Client certificates unsupported")
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val certificate = chain?.firstOrNull() ?: throw java.security.cert.CertificateException("Missing certificate")
            certificate.checkValidity()
            val actual = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }
            if (actual != pin) throw java.security.cert.CertificateException("PC certificate changed")
        }
    }

    internal fun request(path: String, body: JSONObject? = null): JSONObject {
        val config = state.getJSONObject("connection")
        val text = transport?.invoke(path, body) ?: exchange(config, path, body)
        val response = try {
            JSONObject(text)
        } catch (e: JSONException) {
            if (path.startsWith("/v1/meals/")) throw e
            throw InvalidSyncResponse()
        }
        if (path.startsWith("/v1/meals/")) {
            require(response.getInt("protocol") == 1 && response.getString("server_id") == config.getString("server_id")) { "연결된 PC DB가 달라졌습니다." }
        } else {
            SyncValidation.snapshot(response, config.getString("server_id"))
        }
        return response
    }

    private fun exchange(config: JSONObject, path: String, body: JSONObject?): String {
        val pin = config.getString("fingerprint").lowercase()
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(pinnedTrust(pin)), SecureRandom()) }
        val connection = URL(config.getString("url").trimEnd('/') + path).openConnection() as HttpsURLConnection
        try {
            connection.sslSocketFactory = ssl.socketFactory
            // Trust is anchored to the exact paired certificate, independent of changing LAN IPs.
            connection.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, session ->
                val cert = session.peerCertificates.first() as X509Certificate
                MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) } == pin
            }
            connection.connectTimeout = 4000; connection.readTimeout = if (path == "/v1/meals/analyze") 240000 else 12000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer ${config.getString("token")}")
            if (body != null) {
                connection.requestMethod = "POST"; connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                require(bytes.size <= 16 * 1024 * 1024) { "동기화 데이터가 너무 큽니다." }
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            if (code != 200) throw failure(path, code, errorBody(connection))
            val bytes = connection.inputStream.use { it.readBytesLimited(16 * 1024 * 1024) }
            return bytes.toString(Charsets.UTF_8)
        } finally { connection.disconnect() }
    }

    /** The server's small JSON error body, or an empty object when it is missing, malformed or too large. */
    private fun errorBody(connection: HttpsURLConnection): JSONObject = try {
        JSONObject(connection.errorStream?.use { it.readBytesLimited(8192).toString(Charsets.UTF_8) } ?: "{}")
    } catch (_: Exception) { JSONObject() }

    private fun failure(path: String, code: Int, error: JSONObject): IOException {
        val errorCode = error.optString("error")
        if (path.startsWith("/v1/meals/")) {
            return if (code == 409 && errorCode == "cursor_ahead") MealCursorAhead() else IOException(mealMessage(errorCode, code))
        }
        return when {
            code == 401 -> IOException("연결키가 맞지 않습니다. 연결 파일을 다시 가져오세요.")
            code == 409 && errorCode == "bulk_delete_blocked" -> BulkDeleteRejected(SyncLoss(error.optInt("habits"), error.optInt("entries")))
            code == 409 -> RevisionChanged()
            code == 400 || code == 413 -> RequestRejected(error.optString("detail").take(200))
            else -> IOException("PC 서버 오류 ($code)")
        }
    }

    private fun mealMessage(errorCode: String, code: Int) = when (errorCode) {
        "server_changed" -> "연결된 PC DB가 달라졌습니다. 연결 정보를 확인해 주세요."
        "analysis_key_missing" -> "PC 서버의 OpenAI API 키가 설정되지 않았습니다."
        "analysis_key_invalid" -> "PC 서버의 OpenAI API 키가 올바르지 않습니다."
        "analysis_quota_or_rate_limit" -> "분석 API 사용량 또는 호출 한도에 도달했습니다. 사진은 앱에 보관됩니다."
        "analysis_in_progress" -> "이 분석은 처리 중이거나 중단되었습니다. 기록을 확인한 뒤 새 분석을 요청해 주세요."
        "analysis_invalid_response" -> "분석 결과를 읽지 못했습니다. 수동으로 입력하거나 다시 분석해 주세요."
        "image_empty" -> "사진이 비어 있거나 너무 단순합니다. 음식이 선명하게 보이는 사진을 선택해 주세요."
        "unauthorized" -> "PC 연결키가 맞지 않습니다. 연결 파일을 다시 가져오세요."
        "not_found" -> "PC 서버를 식사 분석 기능이 포함된 버전으로 재시작해 주세요."
        else -> "PC 분석 서버에 연결하지 못했습니다 ($code). 사진은 앱에 보관됩니다."
    }

    private class RevisionChanged : IOException("PC 기록이 바뀌었습니다. 다시 동기화해 주세요.")
    private class BulkDeleteRejected(val loss: SyncLoss) : IOException("PC가 대량 삭제 확인을 요청했습니다.")
    /** The PC refused this exact request; resending it can never succeed, so it is dropped and recomputed next time. */
    private class RequestRejected(detail: String) : IOException(
        "PC가 이 변경을 받지 않았어요" + (if (detail.isNotBlank()) " ($detail)" else "") + ". 앱 기록은 그대로이며, 기록을 고친 뒤 다시 동기화하면 새로 비교합니다."
    )

    private fun keysOf(json: JSONObject) = json.keys().asSequence().toSet()

    /** Model reads and writes run on the main thread under the app-wide model lock; network waits never hold it. */
    private suspend fun <T> withModels(block: () -> T): T = ModelAccess.lock.withLock { withContext(Dispatchers.Main) { block() } }

    private fun discardRejected(pending: JSONObject) {
        if (pending.optBoolean("preserving")) {
            // A rejected preservation POST still leaves the original SQLite outcome unknown.
            state.put("pending", JSONObject().put("capture", pending.getJSONObject("capture"))
                .put("merge_db_id", pending.opt("merge_db_id")))
        } else state.remove("pending")
        save()
    }

    private fun commitPending(pending: JSONObject, choice: ConflictChoice?, manual: Boolean): JSONObject = try {
        SyncValidation.commit(pending, serverId, manual, ::save) { request("/v1/commit", it) }
    } catch (e: RevisionChanged) {
        discardRejected(pending); throw e
    } catch (e: RequestRejected) {
        // Nothing was written on either side; keeping the journal would resend the same refused body forever.
        discardRejected(pending); throw e
    } catch (e: BulkDeleteRejected) {
        // Nothing reached the PC or the app; drop the request and ask the user like a local bulk stop.
        discardRejected(pending)
        val captured = keysOf(pending.getJSONObject("capture"))
        val requested = keysOf(pending.getJSONObject("request").getJSONObject("records"))
        val remote = keysOf(request("/v1/snapshot").getJSONObject("records"))
        throw SyncBlocked(SyncBlockReason.BULK_DELETE, e.loss, SyncGuard.loss(captured, requested), choice,
            (remote - requested) + (captured - requested))
    }

    private fun complete(response: JSONObject) {
        // A replacement DB and its first agreement must be published in the same AtomicFile write.
        state.getJSONObject("pending").opt("merge_db_id")?.let { state.put("db_id", it) }
        state.put("base", response)
        state.remove("pending")
        save()
    }

    private suspend fun finishPending(choice: ConflictChoice?, manual: Boolean, fresh: JSONObject? = null) {
        val pending = state.getJSONObject("pending")
        val response = if (pending.has("request")) commitPending(pending, choice, manual) else requireNotNull(fresh)
        withModels {
            val latest = exportRecords()
            val final = SyncMerge.merge(SyncMerge.records(pending.getJSONObject("capture")), latest, SyncMerge.records(response.getJSONObject("records")), choice)
            applyRecords(final, latest)
        }
        complete(response)
    }

    /**
     * With no POST there is no request to check the cache against. SQLite may already have applied a
     * deletion. Read both sides anew on every call, including the answer to the comparison sheet.
     */
    private suspend fun recoverSnapshot(pending: JSONObject, confirmed: Preservation?, choice: ConflictChoice?) {
        val remote = request("/v1/snapshot")
        val pc = SyncMerge.records(remote.getJSONObject("records"))
        val needsPost = withModels {
            val id = DatabaseUtils.openDatabase().rawQuery("SELECT id FROM PcSyncIdentity ORDER BY rowid LIMIT 1", null).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            val mergingId = pending.opt("merge_db_id")
            if (id == null || (mergingId ?: state.opt("db_id")) != id) throw IOException("앱 DB가 달라져 중단된 동기화를 이어갈 수 없습니다.")
            val base = state.optJSONObject("base")
            if (base != null && !SyncValidation.consistent(base, remote)) throw InvalidSyncResponse()

            val latest = exportRecords()
            val merged = Preservation(pending, id, latest, remote).merge(confirmed, choice)
            guardDeletions(pc.keys, latest.keys, merged.keys, null, null, emptySet())
            val replacement = SyncValidation.stage(latest, merged, remote, false)
            if (mergingId != null) replacement.put("merge_db_id", mergingId)
            if (replacement.has("request")) replacement.put("preserving", true)
            state.put("pending", replacement)
            save()
            if (!replacement.has("request")) {
                applyRecords(merged, latest)
                complete(remote)
            }
            replacement.has("request")
        }
        // Never hold ModelAccess while waiting for the PC or pass the recovery choice to later edits.
        if (needsPost) finishPending(null, false)
    }

    private suspend fun compare(choice: ConflictChoice?, recovery: SyncRecovery?, approved: Set<String>) {
        val (captured, dbId) = withModels { exportRecords() to databaseId() }
        val remote = request("/v1/snapshot")
        val mergeAll = recovery == SyncRecovery.MERGE_ALL
        if (!mergeAll) checkIdentity(dbId, remote, choice)
        val remoteRecords = SyncMerge.records(remote.getJSONObject("records"))
        // An explicit union ignores the previous agreement, but keeps it on disk until a valid success.
        val base = if (mergeAll) null else state.optJSONObject("base")
        val merged = try {
            SyncMerge.merge(base?.let { SyncMerge.records(SyncValidation.records(it)) }.orEmpty(), captured, remoteRecords, choice)
        } catch (e: SyncConflict) {
            if (mergeAll) e.recovery = SyncRecovery.MERGE_ALL
            throw e
        }
        val confirm = guardDeletions(remoteRecords.keys, captured.keys, merged.keys, choice, recovery, approved)
        val pending = SyncValidation.stage(captured, merged, remote, confirm)
        // A 409 can discard this request. Never pair the old base with a new DB in that case.
        if (mergeAll && state.opt("db_id") != dbId) pending.put("merge_db_id", dbId)
        state.put("pending", pending)
        save()
        finishPending(choice, false, remote)
    }

    /** [preserve] is the exact interrupted-sync comparison the user answered, never a general deletion approval. */
    suspend fun synchronize(
        choice: ConflictChoice? = null,
        recovery: SyncRecovery? = null,
        approved: Set<String> = emptySet(),
        preserve: SyncConflict? = null,
        manual: Boolean = false
    ): String = mutex.withLock {
        if (!isConfigured) return@withLock status
        try {
            val pending = if (state.has("pending")) state.getJSONObject("pending") else null
            if (pending != null && !pending.has("request")) {
                blocked = null
                recoverSnapshot(pending, preserve?.preservation, choice)
            } else {
                if (preserve != null) throw IOException("동기화 상태가 바뀌었습니다. 다시 비교해 주세요.")
                if (pending != null) finishPending(choice, manual)
                compare(choice, recovery, approved)
            }
            blocked = null
            status = "PC 동기화 완료"
            status
        } catch (e: SyncBlocked) { blocked = e; status = BLOCKED_STATUS; throw e }
        catch (e: RequestRejected) { status = "PC가 변경을 받지 않음 · 확인 필요"; throw e }
        catch (e: SyncConflict) {
            blocked = null
            status = if (e.preservation == null) "수정 충돌 · 선택 필요" else "중단된 동기화 · 기록 보존 확인 필요"
            throw e
        }
        catch (e: InvalidSyncResponse) { status = "PC 응답 확인 필요 · 앱 기록 유지"; throw e }
        catch (e: Exception) { status = "PC 동기화 대기 · 앱 기록 유지"; throw e }
    }

    /** Stops before merging when the app DB or the PC DB is not the one the last agreement was made with. */
    private fun checkIdentity(dbId: String, remote: JSONObject, choice: ConflictChoice?) {
        val known = state.optString("db_id")
        if (known.isNotEmpty() && known != dbId) throw SyncBlocked(SyncBlockReason.APP_DB_REPLACED, choice = choice)
        val agreed = state.optJSONObject("base")
        if (agreed != null && !SyncValidation.consistent(agreed, remote)) throw SyncBlocked(SyncBlockReason.PC_RESTORED, choice = choice)
        // Pairings made before this check have no ID yet: adopt the current DB without stopping.
        if (known.isEmpty()) { state.put("db_id", dbId); save() }
    }

    /** Throws unless the deletion is small or confirmed; returns whether the PC must be told it was confirmed. */
    private fun guardDeletions(
        remote: Set<String>, captured: Set<String>, merged: Set<String>,
        choice: ConflictChoice?, recovery: SyncRecovery?, approved: Set<String>
    ): Boolean {
        val pcDeletions = remote - merged
        val deletions = pcDeletions + (captured - merged)
        // A confirmation covers only what the stop showed; anything removed beyond it asks again.
        val confirmed = recovery == SyncRecovery.APPLY_DELETIONS && approved.containsAll(deletions)
        if ((SyncGuard.isBulk(remote, merged) || SyncGuard.isBulk(captured, merged)) && !confirmed) {
            throw SyncBlocked(SyncBlockReason.BULK_DELETE, SyncGuard.loss(remote, merged), SyncGuard.loss(captured, merged), choice, deletions)
        }
        // Send the field only when the PC loses records, so an older server is not given it for app-only deletions.
        return confirmed && pcDeletions.isNotEmpty()
    }

    companion object {
        const val BLOCKED_STATUS = "PC 확인 필요 · 기록 보호 중"
        @Volatile private var instance: PcSync? = null
        fun get(context: Context): PcSync = instance ?: synchronized(this) {
            instance ?: PcSync(context.applicationContext).also { instance = it }
        }
    }
}

internal fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > limit) throw InvalidSyncResponse("PC 응답이 너무 큽니다.")
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
