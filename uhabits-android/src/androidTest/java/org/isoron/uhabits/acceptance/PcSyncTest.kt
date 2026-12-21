/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.sync.*
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.utils.ModelAccess
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import java.util.UUID

/** Uses a separate temporary PC server on port 8766; never clears the personal central DB. */
class PcSyncTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private lateinit var sync: PcSync
    private lateinit var pairing: String
    private val routine get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)

    @Before
    fun setup() = runBlocking(Dispatchers.IO) {
        check(context.packageName == "org.isoron.uhabits.quality")
        pairing = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("cat /data/local/tmp/loop-pc-test-connection.json")).use { it.readBytes().toString(Charsets.UTF_8) }
        check(JSONObject(pairing).getString("url") == "https://10.0.2.2:8766")
        sync = PcSync.get(context)
        sync.disconnect()
        app.habitList.removeAll()
        sync.configure(pairing)
        val remote = sync.request("/v1/snapshot")
        commit(remote, JSONObject(), confirmBulk = true)
        Unit
    }

    private fun commit(snapshot: JSONObject, records: JSONObject, confirmBulk: Boolean = false): JSONObject = sync.request("/v1/commit", JSONObject()
        .put("request_id", UUID.randomUUID().toString()).put("server_id", snapshot.getString("server_id"))
        .put("base_revision", snapshot.getLong("revision")).put("records", records)
        .apply { if (confirmBulk) put("confirm_bulk_delete", true) })

    private fun habit(name: String = "PC 왕복 검증") = app.modelFactory.buildHabit().apply { this.name = name; app.habitList.add(this) }

    private fun pcRecords() = sync.request("/v1/snapshot").getJSONObject("records")

    private fun pcHabits() = pcRecords().keys().asSequence().filter { it.startsWith("habit:") }.map { it.substringAfter(':') }.toSet()

    private fun stateOf(target: PcSync) = PcSync::class.java.getDeclaredField("state").apply { isAccessible = true }.get(target) as JSONObject

    private suspend fun stop(): SyncBlocked {
        try { sync.synchronize() } catch (e: SyncBlocked) { return e }
        throw AssertionError("Sync must stop to protect records")
    }

    @After
    fun cleanup() {
        if (!::sync.isInitialized || context.packageName != "org.isoron.uhabits.quality") return
        runBlocking(Dispatchers.IO) { sync.disconnect() }
    }

    @Test
    fun realTlsRoundTripOfflineRecoveryAndNumericalNotes() = runBlocking(Dispatchers.IO) {
        val h = habit()
        h.type = HabitType.NUMERICAL; h.targetValue = 100.0; h.unit = "g"
        app.habitList.update(listOf(h))
        h.originalEntries.add(Entry(getToday(), 120000, "앱에서 입력"))
        routine.assign(h.uuid!!, "nutrition")
        sync.synchronize()
        val remote = sync.request("/v1/snapshot")
        val records = remote.getJSONObject("records")
        val entryKey = "entry:${h.uuid}:${getToday().unixTime}"
        assertEquals(120000, records.getJSONObject(entryKey).getInt("value"))
        assertEquals("nutrition", records.getJSONObject("habit:${h.uuid}").getString("category"))
        records.getJSONObject("habit:${h.uuid}").put("name", "PC에서 바꾼 이름").put("category", "life")
        records.getJSONObject(entryKey).put("value", 125000).put("notes", "PC에서 입력")
        commit(remote, records)
        sync.synchronize()
        assertEquals("PC에서 바꾼 이름", h.name)
        assertEquals("life", routine.categoryFor(h.uuid!!))
        assertEquals(125000, h.originalEntries.get(getToday()).value)
        assertEquals("PC에서 입력", h.originalEntries.get(getToday()).notes)
        h.originalEntries.add(Entry(getToday(), 130000, "오프라인 기록"))
        val unavailable = JSONObject(pairing).put("url", "https://10.0.2.2:1")
        sync.configure(unavailable.toString())
        try { sync.synchronize(); fail("Offline request must fail") } catch (_: java.io.IOException) { }
        assertEquals(130000, h.originalEntries.get(getToday()).value)
        sync.configure(pairing)
        sync.synchronize()
        assertEquals(130000, sync.request("/v1/snapshot").getJSONObject("records").getJSONObject(entryKey).getInt("value"))
    }

    @Test
    fun conflictsRequireChoiceAndLocalDeletionReachesPc() = runBlocking(Dispatchers.IO) {
        val h = habit()
        sync.synchronize()
        h.name = "앱 이름"; app.habitList.update(listOf(h))
        val remote = sync.request("/v1/snapshot")
        remote.getJSONObject("records").getJSONObject("habit:${h.uuid}").put("name", "PC 이름")
        commit(remote, remote.getJSONObject("records"))
        try { sync.synchronize(); fail("Conflict must not overwrite") } catch (_: SyncConflict) { }
        assertEquals("앱 이름", h.name)
        sync.synchronize(ConflictChoice.PC)
        assertEquals("PC 이름", h.name)
        h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "앱 메모"))
        sync.synchronize()
        h.originalEntries.add(Entry(getToday(), Entry.NO, "앱 수정"))
        val again = sync.request("/v1/snapshot")
        val key = "entry:${h.uuid}:${getToday().unixTime}"
        again.getJSONObject("records").getJSONObject(key).put("value", Entry.SKIP).put("notes", "PC 수정")
        commit(again, again.getJSONObject("records"))
        try { sync.synchronize(); fail("Entry conflict must be reported") } catch (_: SyncConflict) { }
        sync.synchronize(ConflictChoice.APP)
        assertEquals("앱 수정", sync.request("/v1/snapshot").getJSONObject("records").getJSONObject(key).getString("notes"))
        app.habitList.remove(h)
        // Removing the only habit is a bulk deletion: the PC keeps it until the user confirms.
        val deletion = stop()
        assertEquals(SyncBlockReason.BULK_DELETE, deletion.reason)
        assertEquals(SyncLoss(1, 0), deletion.pcLoss)
        assertTrue(pcRecords().has("habit:${h.uuid}"))
        sync.synchronize(deletion.choice, SyncRecovery.APPLY_DELETIONS, deletion.deletions)
        assertEquals(0, sync.request("/v1/snapshot").getJSONObject("records").length())
        val empty = sync.request("/v1/snapshot")
        commit(empty, again.getJSONObject("records"))
        sync.synchronize()
        assertNotNull(app.habitList.getByUUID(h.uuid))
        val restored = sync.request("/v1/snapshot")
        commit(restored, JSONObject(), confirmBulk = true)
        val pcDeletion = stop()
        assertEquals(SyncLoss(1, 0), pcDeletion.appLoss)
        assertNotNull(app.habitList.getByUUID(h.uuid))
        sync.synchronize(pcDeletion.choice, SyncRecovery.APPLY_DELETIONS, pcDeletion.deletions)
        assertNull(app.habitList.getByUUID(h.uuid))
        assertNull(sync.blocked)
    }

    @Test
    fun replacedAppDatabaseStopsInsteadOfDeletingPcRecords() = runBlocking(Dispatchers.IO) {
        val h = habit()
        h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "PC에 보존"))
        sync.synchronize()
        val before = pcRecords().length()
        // A recreated DB has neither the identity row nor the habits that pc-sync.json still remembers.
        DatabaseUtils.openDatabase().execSQL("DELETE FROM PcSyncIdentity")
        app.habitList.removeAll()
        val stopped = stop()
        assertEquals(SyncBlockReason.APP_DB_REPLACED, stopped.reason)
        assertSame(stopped, sync.blocked)
        assertEquals(PcSync.BLOCKED_STATUS, sync.status)
        assertEquals(before, pcRecords().length())
        assertEquals(0, app.habitList.size())
        sync.synchronize(null, SyncRecovery.MERGE_ALL)
        val restored = requireNotNull(app.habitList.getByUUID(h.uuid))
        assertEquals("PC에 보존", restored.originalEntries.get(getToday()).notes)
        assertEquals(before, pcRecords().length())
        assertNull(sync.blocked)
        // The new DB ID was adopted with the merge, so later syncs no longer stop.
        assertEquals("PC 동기화 완료", sync.synchronize())
    }

    @Test
    fun pcRestoredToOlderRevisionStopsInsteadOfDeletingAppRecords() = runBlocking(Dispatchers.IO) {
        val kept = habit()
        sync.synchronize()
        val recent = habit("PC 복원 뒤에도 남을 기록")
        recent.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "앱 최근 기록"))
        sync.synchronize()
        // The PC returns to a copy without the recent habit, behind the revision the app last agreed on.
        val remote = sync.request("/v1/snapshot")
        commit(remote, JSONObject().put("habit:${kept.uuid}", remote.getJSONObject("records").getJSONObject("habit:${kept.uuid}")))
        val base = stateOf(sync).getJSONObject("base")
        base.put("revision", sync.request("/v1/snapshot").getLong("revision") + 5)
        val stopped = stop()
        assertEquals(SyncBlockReason.PC_RESTORED, stopped.reason)
        assertEquals("앱 최근 기록", requireNotNull(app.habitList.getByUUID(recent.uuid)).originalEntries.get(getToday()).notes)
        assertEquals(setOf(kept.uuid), pcHabits())
        sync.synchronize(null, SyncRecovery.MERGE_ALL)
        assertEquals(setOf(kept.uuid, recent.uuid), pcHabits())
        assertEquals("앱 최근 기록", pcRecords().getJSONObject("entry:${recent.uuid}:${getToday().unixTime}").getString("notes"))
        assertNotNull(app.habitList.getByUUID(kept.uuid))
        assertNotNull(app.habitList.getByUUID(recent.uuid))
    }

    @Test
    fun bulkDeletionNeedsConfirmationAndMergingBringsHabitsBack() = runBlocking(Dispatchers.IO) {
        val uuids = (1..3).map { requireNotNull(habit("대량 삭제 검증 $it").uuid) }
        sync.synchronize()
        fun removeFirstTwo() = uuids.take(2).forEach { app.habitList.remove(requireNotNull(app.habitList.getByUUID(it))) }
        removeFirstTwo()
        val stopped = stop()
        assertEquals(SyncBlockReason.BULK_DELETE, stopped.reason)
        assertEquals(SyncLoss(2, 0), stopped.pcLoss)
        assertEquals(SyncLoss(0, 0), stopped.appLoss)
        assertEquals(uuids.toSet(), pcHabits())
        // The PC screen answers a stop from a background sync with the safety sheet.
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        ActivityScenario.launch<PcConnectionActivity>(Intent(context, PcConnectionActivity::class.java)).use {
            assertTrue(device.wait(Until.hasObject(By.text("한 번에 많은 기록이 지워져요")), 5000))
            assertTrue(device.hasObject(By.text("PC에서 습관 2개가 지워집니다.")))
            assertTrue(device.hasObject(By.text("삭제 그대로 반영")))
            requireNotNull(device.findObject(By.text("양쪽 기록 합치기"))).click()
            assertTrue(device.wait(Until.hasObject(By.textContains("PC 동기화 완료")), 10000))
        }
        assertEquals(3, app.habitList.size())
        assertEquals(uuids.toSet(), pcHabits())
        removeFirstTwo()
        val again = stop()
        assertEquals(uuids.take(2).map { "habit:$it" }.toSet(), again.deletions)
        // The confirmation covers only what the sheet showed: one more deletion since then asks again.
        app.habitList.remove(requireNotNull(app.habitList.getByUUID(uuids[2])))
        val wider = try { sync.synchronize(again.choice, SyncRecovery.APPLY_DELETIONS, again.deletions); null } catch (e: SyncBlocked) { e }
        assertEquals(SyncLoss(3, 0), requireNotNull(wider).pcLoss)
        assertEquals(uuids.toSet(), pcHabits())
        sync.synchronize(wider.choice, SyncRecovery.APPLY_DELETIONS, wider.deletions)
        assertEquals(emptySet<String>(), pcHabits())
        assertEquals(0, app.habitList.size())
        assertNull(sync.blocked)
    }

    @Test
    fun pendingBulkDeletionRejectedByPcBecomesASafetyStop() = runBlocking(Dispatchers.IO) {
        val h = habit()
        sync.synchronize()
        // A journal written by an earlier app version: an unconfirmed request that empties the PC.
        val remote = sync.request("/v1/snapshot")
        val request = JSONObject().put("request_id", UUID.randomUUID().toString()).put("server_id", remote.getString("server_id"))
            .put("base_revision", remote.getLong("revision")).put("records", JSONObject())
        val state = stateOf(sync)
        state.put("pending", JSONObject().put("capture", remote.getJSONObject("records")).put("request", request))
        val stopped = stop()
        assertEquals(SyncBlockReason.BULK_DELETE, stopped.reason)
        assertEquals(SyncLoss(1, 0), stopped.pcLoss)
        assertTrue("habit:${h.uuid}" in stopped.deletions)
        assertFalse(state.has("pending"))
        assertEquals(setOf(h.uuid), pcHabits())
        assertNotNull(app.habitList.getByUUID(h.uuid))
        sync.synchronize()
        assertEquals(setOf(h.uuid), pcHabits())
    }

    @Test
    fun refusedPendingRequestIsDroppedInsteadOfResentForever() = runBlocking(Dispatchers.IO) {
        val h = habit()
        sync.synchronize()
        // A journal whose request the PC refuses (400): resending the same body could never succeed.
        val remote = sync.request("/v1/snapshot")
        val invalid = JSONObject(remote.getJSONObject("records").toString())
        invalid.getJSONObject("habit:${h.uuid}").put("name", " ")
        val request = JSONObject().put("request_id", UUID.randomUUID().toString()).put("server_id", remote.getString("server_id"))
            .put("base_revision", remote.getLong("revision")).put("records", invalid)
        val state = stateOf(sync)
        state.put("pending", JSONObject().put("capture", remote.getJSONObject("records")).put("request", request))
        val refused = try { sync.synchronize(); null } catch (e: java.io.IOException) { e }
        assertTrue(requireNotNull(refused?.message).contains("Invalid habit/category"))
        assertFalse(state.has("pending"))
        assertTrue(sync.status.contains("확인 필요"))
        assertEquals("PC 동기화 완료", sync.synchronize())
        assertEquals(h.name, pcRecords().getJSONObject("habit:${h.uuid}").getString("name"))
    }

    @Test
    fun slowPcNeverHoldsTheModelLock() = runBlocking(Dispatchers.IO) {
        habit()
        // A PC that accepts TCP but never answers TLS keeps the sync waiting on the network.
        val silent = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        sync.configure(JSONObject(pairing).put("url", "https://127.0.0.1:${silent.localPort}").toString())
        val waiting = async { try { sync.synchronize(); "synced" } catch (_: java.io.IOException) { "offline" } }
        delay(1500)
        assertTrue("Sync must still be waiting on the silent PC", waiting.isActive)
        assertFalse("A check must be savable while the PC is slow", ModelAccess.lock.isLocked)
        withTimeout(1000) { ModelAccess.lock.withLock { } }
        silent.close()
        assertEquals("offline", waiting.await())
        sync.configure(pairing)
    }

    @Test
    fun journalSurvivesRestartAfterPcCommitResponseLost() = runBlocking(Dispatchers.IO) {
        val h = habit(); sync.synchronize()
        h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "응답 유실"))
        val captured = SyncMerge.json(sync.exportRecords())
        val remote = sync.request("/v1/snapshot")
        val request = JSONObject().put("request_id", UUID.randomUUID().toString()).put("server_id", remote.getString("server_id"))
            .put("base_revision", remote.getLong("revision")).put("records", captured)
        val field = PcSync::class.java.getDeclaredField("state").apply { isAccessible = true }
        (field.get(sync) as JSONObject).put("pending", JSONObject().put("capture", captured).put("request", request))
        PcSync::class.java.getDeclaredMethod("save").apply { isAccessible = true }.invoke(sync)
        val committed = sync.request("/v1/commit", request)
        val recovered = PcSync::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(context)
        recovered.synchronize()
        assertEquals(committed.getLong("revision"), recovered.request("/v1/snapshot").getLong("revision"))
        assertEquals("응답 유실", h.originalEntries.get(getToday()).notes)
        sync.disconnect()
    }

    @Test
    fun incorrectCertificatePinIsRejected() = runBlocking(Dispatchers.IO) {
        sync.configure(JSONObject(pairing).put("fingerprint", "0".repeat(64)).toString())
        try { sync.synchronize(); fail("Wrong certificate must be rejected") } catch (_: javax.net.ssl.SSLException) { }
        assertEquals(0, app.habitList.size())
        sync.configure(pairing)
    }

    @Test
    fun atomicJournalBackupIsRecoveredEvenIfMainFileIsMissing() {
        val file = java.io.File(context.noBackupFilesDir, "pc-sync.json")
        val backup = java.io.File(file.path + ".bak")
        assertTrue(file.renameTo(backup))
        val recovered = PcSync::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(context)
        assertTrue(recovered.isConfigured)
        assertEquals(JSONObject(pairing).getString("url"), recovered.endpoint)
        assertTrue(file.exists())
    }

    @Test
    fun rejectedMergeAfterDatabaseReplacementMustNotDeleteAnEntryOnRestart() = runBlocking(Dispatchers.IO) {
        val h = habit()
        val key = "entry:${h.uuid}:${getToday().unixTime}"
        h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "PC에 보존"))
        sync.synchronize()
        val before = sync.request("/v1/snapshot").getLong("revision")
        val oldId = stateOf(sync).getString("db_id")
        DatabaseUtils.openDatabase().execSQL("DELETE FROM PcSyncIdentity")
        h.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, ""))
        habit("새 DB에만 있는 습관")
        var posts = 0
        fun client() = PcSync(context) { path, body ->
            if (path == "/v1/commit" && ++posts == 1) {
                assertTrue(requireNotNull(body).getJSONObject("records").has(key))
                val raced = sync.request("/v1/snapshot")
                val records = raced.getJSONObject("records")
                records.getJSONObject("habit:${h.uuid}").put("name", "동시 수정")
                assertEquals(before + 1, commit(raced, records).getLong("revision"))
            }
            sync.request(path, body).toString()
        }
        val merging = client()
        try { merging.synchronize(); fail("replaced DB") } catch (e: SyncBlocked) {
            assertEquals(SyncBlockReason.APP_DB_REPLACED, e.reason)
        }
        try { merging.synchronize(recovery = SyncRecovery.MERGE_ALL); fail("expected revision conflict") }
        catch (e: java.io.IOException) { assertEquals("RevisionChanged", e.javaClass.simpleName) }

        val restarted = client()
        val blocked = try { restarted.synchronize(); null } catch (e: SyncBlocked) { e }
        val after = sync.request("/v1/snapshot")
        assertTrue("The restart deleted the PC entry", after.getJSONObject("records").has(key))
        assertEquals(before + 1, after.getLong("revision"))
        assertEquals(1, posts)
        assertEquals(SyncBlockReason.APP_DB_REPLACED, blocked?.reason)
        assertEquals(oldId, stateOf(restarted).getString("db_id"))
        assertEquals(before, stateOf(restarted).getJSONObject("base").getLong("revision"))
        assertFalse(stateOf(restarted).has("pending"))
        assertFalse(restarted.exportRecords().containsKey(key))
    }

    private fun descendants(view: android.view.View): List<android.view.View> = listOf(view) +
        if (view is android.view.ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    /**
     * The Today check of [name] once it meets [condition]. The home dashboard can keep the routine list below
     * the fold, where UiAutomator does not see it, so this searches the view tree like ShowcaseHomeTest.
     */
    private fun awaitCheck(scenario: ActivityScenario<TodayActivity>, name: String, condition: (android.view.View) -> Boolean): android.view.View {
        val end = android.os.SystemClock.uptimeMillis() + 8000
        do {
            var found: android.view.View? = null
            scenario.onActivity { activity ->
                found = descendants(activity.findViewById(android.R.id.content))
                    .firstOrNull { it.contentDescription?.startsWith("$name, 오늘") == true && condition(it) }
            }
            found?.let { return it }
            android.os.SystemClock.sleep(60)
        } while (android.os.SystemClock.uptimeMillis() < end)
        throw AssertionError("Today check for $name never reached the expected state")
    }

    @Test
    fun todayCheckRemainsUsableWhenPcIsOffline() = runBlocking(Dispatchers.IO) {
        val h = habit()
        sync.configure(JSONObject(pairing).put("url", "https://10.0.2.2:1").toString())
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            val check = awaitCheck(scenario, h.name) { it.isEnabled }
            scenario.onActivity { check.performClick() }
            // Saved locally and usable again without waiting for the unreachable PC.
            awaitCheck(scenario, h.name) { view ->
                val description = view.contentDescription.toString()
                view.isEnabled && description.startsWith("${h.name}, 오늘 완료,") && !description.contains("저장 중")
            }
            assertEquals(Entry.YES_MANUAL, h.originalEntries.get(getToday()).value)
        }
    }

    @Test
    fun mergePreservesIndependentEditsAndGuardsDeleteAgainstNewEntry() {
        val uuid = "5b424800000040008000000000000001"
        val key = "habit:$uuid"
        val a = JSONObject().put("name", "운동")
        val base = mapOf(key to a)
        val entry = "entry:$uuid:1792540800000"
        val local = base + (entry to JSONObject().put("value", 2))
        val remote = mapOf(key to JSONObject().put("name", "PC 운동"))
        val merged = SyncMerge.merge(base, local, remote)
        assertEquals("PC 운동", merged.getValue(key).getString("name"))
        assertTrue(entry in merged)
        try { SyncMerge.merge(base, emptyMap(), local); fail("Deletion conflict required") } catch (_: SyncConflict) { }
        assertEquals(emptyMap<String, JSONObject>(), SyncMerge.merge(base, emptyMap(), local, ConflictChoice.APP))
        assertTrue(entry in SyncMerge.merge(base, emptyMap(), local, ConflictChoice.PC))
    }
}
