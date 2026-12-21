/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.AtomicFile
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.activities.today.SyncConflictSheet
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList
import org.isoron.uhabits.sync.*
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.utils.ModelAccess
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/** Disposable quality app only. R1 uses the same isolated HTTPS fixture as PcSyncTest. */
class PcSyncRecoveryTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val mode = InstrumentationRegistry.getArguments().getString("loop201R1")
    private val app get() = context.component
    private val file = File(context.noBackupFilesDir, "pc-sync.json")
    private val server = UUID.randomUUID().toString()
    private lateinit var habit: Habit
    private lateinit var remote: JSONObject
    private lateinit var sync: PcSync
    private val key get() = "habit:${habit.uuid}"
    private val day get() = "entry:${habit.uuid}:${getToday().unixTime}"
    private val posts = mutableListOf<String>()
    private var get: () -> String = { remote.toString() }
    private var post: (JSONObject) -> String = { error("unexpected POST") }

    private fun restart() = PcSync(context) { path, body ->
        when (path) {
            "/v1/snapshot" -> get()
            "/v1/commit" -> {
                posts.add(requireNotNull(body).toString())
                post(body)
            }
            else -> error("unexpected endpoint")
        }
    }

    private fun state() = JSONObject(file.readText())
    private fun agreed() = state().getJSONObject("base").getLong("revision")
    private fun snapshot(revision: Long, records: JSONObject) = JSONObject()
        .put("protocol", 1).put("server_id", server).put("revision", revision).put("records", records)

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        check(context.packageName == "org.isoron.uhabits.quality")
        // For kill/resume, build the test APK with only PcSync*Test.kt. Loading BaseAndroidTest
        // makes HabitsApplication delete test.db at every process start.
        if (mode != null) check(!HabitsApplication.isTestMode()) { "R1 needs an isolated test APK" }
        if (mode == "resume") return@runBlocking
        PcSync.get(context).disconnect()
        app.habitList.removeAll()
        habit = app.modelFactory.buildHabit().apply { name = "검증"; app.habitList.add(this) }
        sync = restart()
        sync.configure(JSONObject().put("url", "https://127.0.0.1").put("server_id", server)
            .put("token", UUID.randomUUID().toString()).put("fingerprint", "0".repeat(64)).toString())
        remote = snapshot(7, SyncMerge.json(sync.exportRecords()))
        sync.synchronize()
        assertEquals(7L, agreed())
    }

    @After fun disconnect() {
        if (!::sync.isInitialized || context.packageName != "org.isoron.uhabits.quality") return
        runBlocking(Dispatchers.IO) { PcSync.get(context).disconnect() }
    }

    private suspend fun comparison(block: suspend () -> Unit): SyncConflict {
        try { block() } catch (e: SyncConflict) { return e }
        error("must show both sides before preserving")
    }

    private fun interrupt(response: JSONObject, corrupt: Boolean = false) {
        val captured = sync.exportRecords()
        val pending = SyncValidation.stage(captured, SyncMerge.records(response.getJSONObject("records")), response, false)
        assertFalse(pending.has("request"))
        if (corrupt) pending.getJSONObject("response").put("records", JSONObject())
        file.writeText(state().put("pending", pending).toString())
    }

    private fun corruptCache() {
        remote.put("revision", 8)
        interrupt(JSONObject(remote.toString()), corrupt = true)
        sync = restart()
    }

    @Test fun teardownWithoutSuccessfulPackageCheckLeavesTheJournalIntact() {
        // JUnit runs @After even if @Before throws before granting access to the fixture.
        val before = file.readText()
        PcSyncRecoveryTest().disconnect()
        assertTrue("unguarded recovery teardown", before == file.readText())
        PcSyncTest().cleanup()
        assertTrue("unguarded round-trip teardown", before == file.readText())
    }

    @Test fun oversizedSuccessStopsAutomaticPostsAcrossRestarts() = runBlocking(Dispatchers.IO) {
        val limit = 16 * 1024 * 1024
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "합성 메모"))
        val before = SyncMerge.canonical(SyncMerge.json(sync.exportRecords()))
        val base = state().getJSONObject("base").toString()
        post = {
            ByteArray(limit + 1).inputStream().readBytesLimited(limit)
            error("oversize accepted")
        }
        repeat(3) {
            try { restart().synchronize(); fail("invalid success") } catch (_: IOException) { }
        }
        assertEquals(2, posts.size)
        val pending = state().getJSONObject("pending")
        assertEquals(2, pending.getInt("invalid_responses"))
        assertFalse(pending.has("response"))
        assertEquals(base, state().getJSONObject("base").toString())
        assertEquals(before, SyncMerge.canonical(pending.getJSONObject("capture")))
        assertEquals(before, SyncMerge.canonical(SyncMerge.json(sync.exportRecords())))
        post = { request ->
            remote = snapshot(8, request.getJSONObject("records"))
            remote.toString()
        }
        restart().synchronize(manual = true)
        restart().synchronize()
        assertEquals(3, posts.size)
        assertEquals(setOf(pending.getJSONObject("request").toString()), posts.toSet())
        assertEquals(8L, agreed())
    }

    @Test fun f1EmptyCacheRequiresFreshSnapshot() = runBlocking(Dispatchers.IO) {
        corruptCache()
        var reads = 0
        get = { reads++; remote.toString() }
        sync.synchronize()
        assertTrue(reads > 0)
        assertTrue(posts.isEmpty())
        assertEquals(setOf(key), sync.exportRecords().keys)
        assertTrue(state().getJSONObject("base").getJSONObject("records").has(key))
        assertEquals(8L, agreed())
    }

    @Test fun f1FailedOrInvalidReadDoesNotChangeTheJournal() = runBlocking(Dispatchers.IO) {
        corruptCache()
        val before = file.readText()
        for (read in listOf<() -> String>({ throw IOException() }, { "{}" },
            { snapshot(7, JSONObject()).toString() }, { snapshot(6, JSONObject()).toString() })) {
            get = read
            try { sync.synchronize(); fail("must stop") } catch (_: IOException) { }
            assertTrue(before == file.readText())
            assertEquals(7L, agreed())
            assertEquals(setOf(key), sync.exportRecords().keys)
            assertTrue(posts.isEmpty())
        }
    }

    @Test fun f1ActualEmptyPcCannotReuseEarlierDeletionApproval() = runBlocking(Dispatchers.IO) {
        corruptCache()
        remote.put("records", JSONObject())
        val before = file.readText()
        val stop = comparison { sync.synchronize(ConflictChoice.PC, SyncRecovery.APPLY_DELETIONS, setOf(key)) }
        assertNull(stop.items.single().pcRecord)
        assertTrue(before == file.readText())
        assertTrue(posts.isEmpty())
        assertEquals(setOf(key), sync.exportRecords().keys)
        post = { request ->
            assertFalse(request.has("confirm_bulk_delete"))
            remote = snapshot(9, request.getJSONObject("records"))
            remote.toString()
        }
        sync.synchronize(preserve = stop)
        assertEquals(1, posts.size)
        assertTrue(remote.getJSONObject("records").has(key))
        assertEquals(9L, agreed())
    }

    @Test fun missingEntryIsShownAndAChangedPcRequiresAnotherDecision() = runBlocking(Dispatchers.IO) {
        remote.getJSONObject("records").put(day, JSONObject().put("value", Entry.YES_MANUAL).put("notes", "PC 메모"))
        corruptCache()
        val before = file.readText()
        val stop = comparison { sync.synchronize() }
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        ActivityScenario.launch(PcConnectionActivity::class.java).use { scenario ->
            scenario.onActivity { SyncConflictSheet.show(it, stop) { error("deferred") } }
            assertTrue(device.wait(Until.hasObject(By.text("중단된 동기화 확인")), 5000))
            assertTrue(device.hasObject(By.text("기록 없음")))
            assertTrue(device.hasObject(By.text("PC 메모")))
            assertTrue(device.findObject(By.text("기록 보존하고 합치기")).isEnabled)
            device.findObject(By.text("나중에 결정")).click()
            assertTrue(device.wait(Until.gone(By.text("중단된 동기화 확인")), 5000))
        }
        remote.getJSONObject("records").getJSONObject(day).put("notes", "입력 변경")
        val again = comparison { sync.synchronize(preserve = stop) }
        assertEquals("입력 변경", again.items.single().pcRecord!!.getString("notes"))
        assertTrue(before == file.readText())
        assertTrue(posts.isEmpty())
        assertFalse(sync.exportRecords().containsKey(day))
    }

    @Test fun replacementIdIsPublishedOnlyWithTheRecoveredAgreement() = runBlocking(Dispatchers.IO) {
        val previous = state().getString("db_id")
        DatabaseUtils.openDatabase().execSQL("DELETE FROM PcSyncIdentity")
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "새 DB 메모"))
        try { sync.synchronize(); fail("replacement") } catch (e: SyncBlocked) {
            assertEquals(SyncBlockReason.APP_DB_REPLACED, e.reason)
        }
        post = { request ->
            remote = snapshot(8, request.getJSONObject("records"))
            snapshot(8, JSONObject()).toString()
        }
        try { sync.synchronize(recovery = SyncRecovery.MERGE_ALL); fail("bad echo") } catch (_: InvalidSyncResponse) { }
        assertEquals(previous, state().getString("db_id"))
        assertEquals(7L, agreed())
        val next = state().getJSONObject("pending").getString("merge_db_id")
        assertNotEquals(previous, next)
        post = { remote.toString() }
        restart().synchronize()
        assertEquals(next, state().getString("db_id"))
        assertEquals(8L, agreed())
        assertFalse(state().has("pending"))
        assertEquals(2, posts.size)
        assertEquals(posts.first(), posts.last())
    }

    @Test fun mergeAllMustNotDiscardAgreementOnBadSuccess() = runBlocking(Dispatchers.IO) {
        val base = state().getJSONObject("base").toString()
        remote.getJSONObject("records").getJSONObject(key).put("name", "다른 값")
        try { sync.synchronize(); fail("same revision changed") } catch (e: SyncBlocked) {
            assertEquals(SyncBlockReason.PC_RESTORED, e.reason)
        }
        val conflict = comparison { sync.synchronize(recovery = SyncRecovery.MERGE_ALL) }
        assertEquals(SyncRecovery.MERGE_ALL, conflict.recovery)
        post = { snapshot(8, JSONObject()).toString() }
        try { sync.synchronize(ConflictChoice.APP, conflict.recovery); fail("bad echo") } catch (_: InvalidSyncResponse) { }
        assertEquals(base, state().getJSONObject("base").toString())
        assertEquals(posts.single(), state().getJSONObject("pending").getJSONObject("request").toString())
        assertEquals("검증", habit.name)
    }

    @Test fun invalidCommitAndCorruptedCachedResponsePreserveTheSameRequest() = runBlocking(Dispatchers.IO) {
        remote.getJSONObject("records").getJSONObject(key).put("name", "PC")
        remote.put("revision", 8)
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "앱 메모"))
        val appBefore = SyncMerge.canonical(SyncMerge.json(sync.exportRecords()))
        val base = state().getJSONObject("base").toString()
        post = { request ->
            val journal = state().getJSONObject("pending")
            assertEquals(9L, journal.getLong("expected_revision"))
            assertEquals(setOf("request_id", "server_id", "base_revision", "records"), request.keys().asSequence().toSet())
            remote = snapshot(9, request.getJSONObject("records"))
            snapshot(9, JSONObject()).toString()
        }
        try { sync.synchronize(); fail("invalid success") } catch (_: InvalidSyncResponse) { }
        fun assertUntouched() {
            assertEquals(base, state().getJSONObject("base").toString())
            val pending = state().getJSONObject("pending")
            assertEquals(posts.first(), pending.getJSONObject("request").toString())
            assertFalse(pending.has("response"))
            assertEquals(appBefore, SyncMerge.canonical(pending.getJSONObject("capture")))
            assertEquals(appBefore, SyncMerge.canonical(SyncMerge.json(sync.exportRecords())))
        }
        assertUntouched()
        val disk = state()
        disk.getJSONObject("pending").put("response", snapshot(9, JSONObject()))
        file.writeText(disk.toString())
        sync = restart()
        try { sync.synchronize(); fail("repeated mismatch") } catch (_: InvalidSyncResponse) { }
        assertUntouched()
        assertEquals(1, posts.size)
        post = { remote.toString() }
        sync.synchronize(manual = true)
        restart().synchronize()
        assertEquals(2, posts.size)
        assertEquals(posts.first(), posts.last())
        assertEquals("PC", habit.name)
        assertEquals("앱 메모", habit.originalEntries.get(getToday()).notes)
        assertEquals(9L, agreed())
        assertFalse(state().has("pending"))
    }

    @Test fun legacyInvalidCacheIsRemovedBeforeTheRetryAndOfflineKeepsTheBody() = runBlocking(Dispatchers.IO) {
        val requested = SyncMerge.json(sync.exportRecords()).apply { getJSONObject(key).put("name", "수정") }
        val pending = SyncValidation.stage(sync.exportRecords(), SyncMerge.records(requested), remote, false)
        pending.remove("expected_revision")
        pending.put("response", snapshot(8, JSONObject()))
        file.writeText(state().put("pending", pending).toString())
        post = {
            assertFalse(state().getJSONObject("pending").has("response"))
            throw IOException("offline")
        }
        try { restart().synchronize(); fail("offline") } catch (_: IOException) { }
        assertEquals("검증", habit.name)
        assertEquals(7L, agreed())
        assertEquals(pending.getJSONObject("request").toString(), posts.single())
        post = { remote = snapshot(8, requested); remote.toString() }
        restart().synchronize()
        assertEquals(posts.first(), posts.last())
        assertEquals("수정", habit.name)
        assertFalse(state().has("pending"))
    }

    private class BeforeCompletion : IOException()

    // The normal run stops the real writer without killing JUnit. Two explicit am instrument
    // calls (-e loop201R1 kill / resume) test process death, with S0 re-entry between them.
    @Test fun r1SameEntryRecreatedOnPcAfterSqliteButBeforeJson() = runBlocking(Dispatchers.IO) {
        val pc = PcSync.get(context)
        val receipt = File(context.noBackupFilesDir, "loop201-stop-pid")
        fun read() = pc.request("/v1/snapshot")
        fun save(s: JSONObject) = pc.request("/v1/commit", JSONObject()
            .put("request_id", UUID.randomUUID().toString()).put("server_id", pc.serverId)
            .put("base_revision", s.getLong("revision")).put("records", s.getJSONObject("records")))
        if (mode == "resume") {
            check(receipt.readText().toInt() != Process.myPid())
            check(pc.endpoint == "https://10.0.2.2:8766")
        } else {
            require(mode == null || mode == "kill")
            val pairing = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("cat /data/local/tmp/loop-pc-test-connection.json")).use { it.readBytes().toString(Charsets.UTF_8) }
            check(JSONObject(pairing).getString("url") == "https://10.0.2.2:8766")
            pc.configure(pairing)
            val initial = read()
            check(initial.getLong("revision") == 0L && initial.getJSONObject("records").length() == 0)
            habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "같은 메모"))
            repeat(7) {
                habit.name = "검증 $it"
                app.habitList.update(listOf(habit))
                pc.synchronize()
            }
            assertEquals(7L, agreed())
            val seven = read()
            val entry = seven.getJSONObject("records").remove(day) as JSONObject
            val eight = save(seven)
            assertEquals(8L, eight.getLong("revision"))

            val client = PcSync(context, null)
            val writer = object : AtomicFile(file) {
                override fun startWrite(): FileOutputStream {
                    val journal = state()
                    val pending = journal.optJSONObject("pending") ?: return super.startWrite()
                    assertEquals(7L, journal.getJSONObject("base").getLong("revision"))
                    assertFalse(pending.has("request"))
                    assertEquals(8L, pending.getJSONObject("response").getLong("revision"))
                    assertTrue(pending.getJSONObject("capture").has(day))
                    assertFalse("JSON completion before SQLite", client.exportRecords().containsKey(day))
                    if (mode == "kill") {
                        receipt.outputStream().use {
                            it.write(Process.myPid().toString().toByteArray())
                            it.fd.sync()
                        }
                        Process.killProcess(Process.myPid())
                        error("process survived")
                    }
                    throw BeforeCompletion()
                }
            }
            PcSync::class.java.getDeclaredField("file").apply { isAccessible = true }.set(client, writer)
            try { client.synchronize(); fail("completion boundary not reached") } catch (_: BeforeCompletion) { }
            ModelAccess.lock.withLock {
                withContext(Dispatchers.Main) { (app.habitList as SQLiteHabitList).reload() }
            }
            assertFalse(pc.exportRecords().containsKey(day))
            eight.getJSONObject("records").put(day, entry)
            assertEquals(9L, save(eight).getLong("revision"))
        }

        val before = file.readText()
        val pending = state().getJSONObject("pending")
        val restoredKey = pending.getJSONObject("capture").keys().asSequence().single { it.startsWith("entry:") }
        assertFalse(pending.has("request"))
        assertEquals(8L, pending.getJSONObject("response").getLong("revision"))
        assertEquals(7L, agreed())
        assertEquals(9L, read().getLong("revision"))
        get = { read().toString() }
        sync = restart()
        assertFalse(sync.exportRecords().containsKey(restoredKey))
        val stop = comparison { sync.synchronize() }
        assertEquals(restoredKey, stop.items.single().key)
        assertTrue(before == file.readText())
        assertFalse(sync.exportRecords().containsKey(restoredKey))
        assertEquals("같은 메모", read().getJSONObject("records").getJSONObject(restoredKey).getString("notes"))
        sync.synchronize(preserve = stop)
        assertEquals(9L, agreed())
        assertFalse(state().has("pending"))
        restart().synchronize()
        assertEquals(9L, read().getLong("revision"))
        assertTrue(posts.isEmpty())
        for (record in listOf(sync.exportRecords().getValue(restoredKey), read().getJSONObject("records").getJSONObject(restoredKey))) {
            assertEquals(Entry.YES_MANUAL, record.getInt("value"))
            assertEquals("같은 메모", record.getString("notes"))
        }
        if (mode == "resume") check(receipt.delete())
    }
}
