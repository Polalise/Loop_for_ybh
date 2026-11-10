/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStream
import java.io.OutputStream
import org.isoron.uhabits.sync.MealCursorAhead
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Meal(val id: String, val version: Long, val payload: JSONObject?, val dirty: Boolean, val analysisId: String)
class MealConflict(val mealId: String, val remote: JSONObject) : IOException("같은 식사를 앱과 PC에서 다르게 수정했습니다.")

/** Separate DB: existing habit migrations/imports cannot discard meal records. */
class MealStore private constructor(context: Context) : SQLiteOpenHelper(context, "meals.db", null, 2) {
    private val syncMutex = Mutex()
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE meals (id TEXT PRIMARY KEY, version INTEGER NOT NULL DEFAULT 0, payload TEXT, dirty INTEGER NOT NULL DEFAULT 1, analysis_id TEXT NOT NULL, day TEXT)")
        db.execSQL("CREATE INDEX meals_day ON meals(day)")
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) addDayColumn(db)
    }

    private fun query(where: String, args: Array<String>?): List<Meal> =
        readableDatabase.rawQuery("SELECT id,version,payload,dirty,analysis_id FROM meals$where", args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(Meal(cursor.getString(0), cursor.getLong(1), if (cursor.isNull(2)) null else JSONObject(cursor.getString(2)), cursor.getInt(3) != 0, cursor.getString(4)))
            }
        }

    /** Every stored photo at once: only for tests and small backups, never for a screen. */
    @Synchronized fun all(): List<Meal> = query("", null)
    /** One day's meals through the indexed day column; other days' photos are never read. */
    @Synchronized fun forDay(day: String): List<Meal> = query(" WHERE day=?", arrayOf(day))
    @Synchronized fun get(id: String): Meal? = query(" WHERE id=?", arrayOf(id)).firstOrNull()
    @Synchronized private fun dirtyIds(): List<String> = readableDatabase.rawQuery("SELECT id FROM meals WHERE dirty=1", null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }
    /** True while some meal has not reached the PC yet (offline when saved, or a failed send). */
    @Synchronized fun hasUnsent(): Boolean = readableDatabase.rawQuery("SELECT 1 FROM meals WHERE dirty=1 LIMIT 1", null).use { it.moveToFirst() }
    @Synchronized fun create(day: String): String {
        val id = UUID.randomUUID().toString()
        writableDatabase.insertOrThrow("meals", null, ContentValues().apply {
            put("id", id); put("analysis_id", UUID.randomUUID().toString())
            putPayload(JSONObject().put("date", day).put("title", "식사").put("photo", "").put("items", JSONArray()).put("note", "").put("confirmed", false))
        })
        return id
    }
    @Synchronized fun save(id: String, payload: JSONObject?, newPhoto: Boolean = false) {
        writableDatabase.update("meals", ContentValues().apply {
            putPayload(payload); put("dirty", 1)
            if (newPhoto) put("analysis_id", UUID.randomUUID().toString())
        }, "id=?", arrayOf(id))
    }
    @Synchronized fun newAnalysis(id: String) {
        writableDatabase.update("meals", ContentValues().apply { put("analysis_id", UUID.randomUUID().toString()) }, "id=?", arrayOf(id))
    }
    private fun meta(key: String): String? = readableDatabase.rawQuery("SELECT value FROM meta WHERE key=?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }
    private fun setMeta(key: String, value: String) {
        writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    @Synchronized fun resolve(conflict: MealConflict, keepLocal: Boolean) {
        writableDatabase.update("meals", ContentValues().apply {
            put("version", conflict.remote.getLong("version")); put("dirty", if (keepLocal) 1 else 0)
            if (!keepLocal) {
                val payload = conflict.remote.optJSONObject("payload")
                putPayload(payload)
                if (this@MealStore.get(conflict.mealId)?.payload?.optString("photo") != payload?.optString("photo"))
                    put("analysis_id", UUID.randomUUID().toString())
            }
        }, "id=?", arrayOf(conflict.mealId))
    }
    @Synchronized private fun acknowledge(meal: Meal, version: Long) {
        val current = get(meal.id) ?: return
        writableDatabase.update("meals", ContentValues().apply {
            put("version", version)
            put("dirty", if (current.payload?.toString() == meal.payload?.toString()) 0 else 1)
        }, "id=?", arrayOf(meal.id))
    }
    @Synchronized private fun applyPage(response: JSONObject) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val changes = response.getJSONArray("changes")
            for (index in 0 until changes.length()) {
                val remote = changes.getJSONObject(index)
                val id = remote.getString("id")
                val local = get(id)
                if (local?.dirty == true) throw MealConflict(id, remote)
                val payload = remote.optJSONObject("payload")
                val analysisId = local?.analysisId?.takeIf { local.payload?.optString("photo") == payload?.optString("photo") }
                    ?: UUID.randomUUID().toString()
                db.insertWithOnConflict("meals", null, ContentValues().apply {
                    put("id", id); put("version", remote.getLong("version")); putPayload(payload)
                    put("dirty", 0); put("analysis_id", analysisId)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            setMeta("cursor", response.getLong("cursor").toString())
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** Stream one record at a time so photo backups do not need to fit in memory. */
    @Synchronized fun writeBackup(output: OutputStream) {
        val writer = output.bufferedWriter(Charsets.UTF_8)
        writer.write("{\"format\":\"loop-meals-v1\",\"meals\":[")
        readableDatabase.rawQuery("SELECT id,payload FROM meals WHERE payload IS NOT NULL ORDER BY id", null).use { cursor ->
            var first = true
            while (cursor.moveToNext()) {
                if (!first) writer.write(",")
                first = false
                writer.write(JSONObject().put("id", cursor.getString(0)).put("payload", JSONObject(cursor.getString(1))).toString())
            }
        }
        writer.write("]}")
        writer.flush()
    }

    /** Validate and restore in one transaction, including errors near the end of a large file. */
    @Synchronized fun readBackup(input: InputStream) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            JsonReader(input.reader(Charsets.UTF_8).buffered()).use { reader ->
                val fields = mutableSetOf<String>()
                val ids = mutableSetOf<String>()
                reader.beginObject()
                while (reader.hasNext()) {
                    val field = reader.nextName()
                    require(fields.add(field)) { "중복 백업 필드입니다." }
                    when (field) {
                        "format" -> require(reader.nextString() == "loop-meals-v1") { "식사 백업 파일이 아닙니다." }
                        "meals" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                val row = readBackupValue(reader, 0) as? JSONObject ?: error("잘못된 식사 기록입니다.")
                                require(row.keys().asSequence().toSet() == setOf("id", "payload"))
                                val id = row.getString("id")
                                require(UUID.fromString(id).toString() == id && ids.add(id)) { "잘못되거나 중복된 식사 ID입니다." }
                                val payload = row.getJSONObject("payload")
                                validate(payload)
                                db.insertWithOnConflict("meals", null, ContentValues().apply {
                                    put("id", id); put("version", this@MealStore.get(id)?.version ?: 0)
                                    putPayload(payload); put("dirty", 1)
                                    put("analysis_id", UUID.randomUUID().toString())
                                }, SQLiteDatabase.CONFLICT_REPLACE)
                            }
                            reader.endArray()
                        }
                        else -> error("알 수 없는 백업 필드입니다.")
                    }
                }
                reader.endObject()
                require(fields == setOf("format", "meals") && reader.peek() == JsonToken.END_DOCUMENT)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    private fun readBackupValue(reader: JsonReader, depth: Int): Any {
        require(depth <= 8) { "백업 구조가 너무 깊습니다." }
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> JSONObject().apply {
                reader.beginObject()
                while (reader.hasNext()) {
                    require(length() < 16)
                    val key = reader.nextName()
                    require(!has(key))
                    put(key, readBackupValue(reader, depth + 1))
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> JSONArray().apply {
                reader.beginArray()
                while (reader.hasNext()) { require(length() < 30); put(readBackupValue(reader, depth + 1)) }
                reader.endArray()
            }
            JsonToken.STRING -> reader.nextString().also { require(it.length <= 800000) }
            JsonToken.NUMBER -> reader.nextDouble().also { require(it.isFinite()) }
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> { reader.nextNull(); JSONObject.NULL }
            else -> error("잘못된 백업 값입니다.")
        }
    }

    @Synchronized fun backup(): JSONObject = JSONObject().put("format", "loop-meals-v1").put("meals", JSONArray().apply {
        all().filter { it.payload != null }.forEach { put(JSONObject().put("id", it.id).put("payload", it.payload)) }
    })

    @Synchronized fun restore(backup: JSONObject) {
        require(backup.getString("format") == "loop-meals-v1") { "식사 백업 파일이 아닙니다." }
        val rows = backup.getJSONArray("meals")
        require(rows.length() <= 10000) { "백업 기록이 너무 많습니다." }
        val ids = mutableSetOf<String>()
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            require(ids.add(UUID.fromString(row.getString("id")).toString())) { "중복 식사 ID입니다." }
            validate(row.getJSONObject("payload"))
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index); val id = row.getString("id")
                val version = get(id)?.version ?: 0
                db.insertWithOnConflict("meals", null, ContentValues().apply {
                    put("id", id); put("version", version); putPayload(row.getJSONObject("payload"))
                    put("dirty", 1); put("analysis_id", UUID.randomUUID().toString())
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** Keeps local records but forgets PC versions, so every meal is offered again and differences become conflicts. */
    @Synchronized private fun startFreshMerge(serverId: String) {
        writableDatabase.execSQL("UPDATE meals SET version=0,dirty=1")
        setMeta("cursor", "0"); setMeta("server_id", serverId)
    }

    suspend fun synchronize(sync: PcSync): String = syncMutex.withLock {
        require(sync.isConfigured) { "PC 연결을 먼저 설정해 주세요. 앱 기록은 보관됩니다." }
        // Re-pairing to a different PC keeps local records but starts a fresh merge.
        synchronized(this) { if (meta("server_id") != sync.serverId) startFreshMerge(sync.serverId) }
        try {
            push(sync)
            pull(sync)
        } catch (e: MealCursorAhead) {
            // The PC DB went back to an older copy: same fresh merge as a different PC, retried once.
            startFreshMerge(sync.serverId)
            push(sync)
            pull(sync)
        }
        "식사 기록 PC 동기화 완료"
    }

    /**
     * Retries meals that earlier failed to reach the PC, so they do not wait for the next meal edit.
     * Called from the Today screen's PC sync; does nothing when every meal is already on the PC.
     */
    suspend fun retryUnsent(sync: PcSync) {
        if (sync.isConfigured && hasUnsent()) synchronize(sync)
    }

    private fun cursor() = meta("cursor")?.toLong() ?: 0

    /** The PC numbers each accepted change; when ours is the very next one, nothing in between needs pulling. */
    @Synchronized private fun skipOwnVersion(version: Long) {
        if (version == cursor() + 1) setMeta("cursor", version.toString())
    }

    private suspend fun push(sync: PcSync) {
        // One meal (and photo) in memory at a time, even when a fresh merge marks every meal dirty.
        for (id in dirtyIds()) {
            val meal = get(id)?.takeIf { it.dirty } ?: continue
            val change = JSONObject().put("id", meal.id).put("base_version", meal.version).put("payload", meal.payload ?: JSONObject.NULL)
            // Sending the cursor lets the PC refuse a push after it went back to an older DB, before any write.
            val response = sync.mealRequest("/v1/meals/sync", JSONObject().put("server_id", sync.serverId).put("since", cursor()).put("changes", JSONArray().put(change)))
            val conflicts = response.getJSONArray("conflicts")
            if (conflicts.length() > 0) throw MealConflict(meal.id, conflicts.getJSONObject(0))
            val version = response.getJSONArray("accepted").getJSONObject(0).getLong("version")
            acknowledge(meal, version)
            // Without this the next pull would download the photo that was just uploaded.
            skipOwnVersion(version)
        }
    }

    private suspend fun pull(sync: PcSync) {
        do {
            val response = sync.mealRequest("/v1/meals/sync", JSONObject().put("server_id", sync.serverId).put("since", cursor()).put("changes", JSONArray()))
            applyPage(response)
        } while (response.getBoolean("has_more"))
    }

    companion object {
        @Volatile private var instance: MealStore? = null
        fun get(context: Context): MealStore = instance ?: synchronized(this) {
            instance ?: MealStore(context.applicationContext).also { instance = it }
        }

        private fun dayOf(payload: JSONObject?): String? = payload?.optString("date")?.takeIf { it.isNotEmpty() }

        /** Every write keeps the indexed day in step with the payload; deletions (null payload) have no day. */
        private fun ContentValues.putPayload(payload: JSONObject?) {
            put("payload", payload?.toString())
            put("day", dayOf(payload))
        }

        /** v1 → v2: fill the day column one row at a time, so the upgrade never holds every photo in memory. */
        internal fun addDayColumn(db: SQLiteDatabase) {
            db.execSQL("ALTER TABLE meals ADD COLUMN day TEXT")
            val days = mutableListOf<Pair<String, String>>()
            db.rawQuery("SELECT id, payload FROM meals WHERE payload IS NOT NULL", null).use { cursor ->
                while (cursor.moveToNext()) {
                    // A payload this app cannot parse keeps no day: it stays stored and syncable, only unlisted.
                    val day = try { dayOf(JSONObject(cursor.getString(1))) } catch (_: org.json.JSONException) { null }
                    if (day != null) days.add(cursor.getString(0) to day)
                }
            }
            days.forEach { (id, day) -> db.execSQL("UPDATE meals SET day=? WHERE id=?", arrayOf<Any>(day, id)) }
            db.execSQL("CREATE INDEX meals_day ON meals(day)")
        }
        fun total(payload: JSONObject): Double {
            val items = payload.getJSONArray("items")
            return (0 until items.length()).sumOf { items.getJSONObject(it).let { food -> food.getDouble("grams") * food.getDouble("kcal_per_100g") / 100.0 } }
        }
        fun validate(p: JSONObject) {
            require(p.keys().asSequence().toSet() == setOf("date", "title", "photo", "items", "note", "confirmed"))
            require(java.time.LocalDate.parse(p.getString("date")).toString() == p.getString("date"))
            require(p.getString("title").length <= 100 && p.getString("note").length <= 2000)
            require(p.get("confirmed") is Boolean)
            val photo = p.getString("photo")
            require(photo.length <= 800000)
            if (photo.isNotEmpty()) {
                val raw = android.util.Base64.decode(photo, android.util.Base64.NO_WRAP)
                require(raw.size in 4..600000 && raw[0] == 0xff.toByte() && raw[1] == 0xd8.toByte() && raw[2] == 0xff.toByte())
            }
            val foods = p.getJSONArray("items")
            require(foods.length() <= 30)
            for (i in 0 until foods.length()) {
                val food = foods.getJSONObject(i)
                require(food.keys().asSequence().toSet() == setOf("name", "grams", "kcal_per_100g", "source"))
                require(food.getString("name").isNotBlank() && food.getString("name").length <= 100 && food.getString("source").length <= 200)
                val g = food.getDouble("grams"); val k = food.getDouble("kcal_per_100g")
                require(g.isFinite() && g in 0.0..10000.0 && k.isFinite() && k in 0.0..1000.0)
            }
        }
    }
}
