/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.sync.*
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
    private val sync get() = PcSync.get(context)
    private lateinit var pairing: String
    private val routine get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)

    @Before
    fun setup() = runBlocking(Dispatchers.IO) {
        pairing = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("cat /data/local/tmp/loop-pc-test-connection.json")).use { it.readBytes().toString(Charsets.UTF_8) }
        sync.disconnect()
        app.habitList.removeAll()
        sync.configure(pairing)
        val remote = sync.request("/v1/snapshot")
        commit(remote, JSONObject())
        Unit
    }

    private fun commit(snapshot: JSONObject, records: JSONObject): JSONObject = sync.request("/v1/commit", JSONObject()
        .put("request_id", UUID.randomUUID().toString()).put("server_id", snapshot.getString("server_id"))
        .put("base_revision", snapshot.getLong("revision")).put("records", records))

    private fun habit() = app.modelFactory.buildHabit().apply { name = "PC 왕복 검증"; app.habitList.add(this) }

    @After
    fun cleanup() = runBlocking(Dispatchers.IO) { sync.disconnect() }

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
        sync.synchronize()
        assertEquals(0, sync.request("/v1/snapshot").getJSONObject("records").length())
        val empty = sync.request("/v1/snapshot")
        commit(empty, again.getJSONObject("records"))
        sync.synchronize()
        assertNotNull(app.habitList.getByUUID(h.uuid))
        val restored = sync.request("/v1/snapshot")
        commit(restored, JSONObject())
        sync.synchronize()
        assertNull(app.habitList.getByUUID(h.uuid))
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
    fun todayCheckRemainsUsableWhenPcIsOffline() = runBlocking(Dispatchers.IO) {
        val h = habit()
        sync.configure(JSONObject(pairing).put("url", "https://10.0.2.2:1").toString())
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        ActivityScenario.launch(TodayActivity::class.java).use {
            val button = requireNotNull(device.wait(Until.findObject(By.descStartsWith("${h.name}, 오늘").enabled(true)), 5000))
            button.click()
            assertTrue(device.wait(Until.hasObject(By.descContains("${h.name}, 오늘 완료,").enabled(true)), 3000))
            assertTrue(device.wait(Until.gone(By.desc(java.util.regex.Pattern.compile(java.util.regex.Pattern.quote("${h.name}, 오늘 완료,") + ".*저장 중.*"))), 5000))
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
