/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.database.DatabaseErrorHandler
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import kotlinx.coroutines.runBlocking
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.MealActivity
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Own UUIDs only; preserves incumbent habit and meal records. External server fixture is optional. */
class MealFeatureTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val store = MealStore.get(context)
    private val created = mutableListOf<String>()
    private val pairingFile get() = File(context.noBackupFilesDir, "pc-sync.json")
    private var originalPairing: ByteArray? = null
    @Before fun isolatePairing() {
        originalPairing = if (pairingFile.exists()) pairingFile.readBytes() else null
        runBlocking { PcSync.get(context).disconnect() }
    }
    private val day = "2040-01-02"
    private fun seed(): String = store.create(day).also { id ->
        created.add(id)
        store.save(id, store.get(id)!!.payload!!.put("title", "검증 식사").put("items", JSONArray().put(
            JSONObject().put("name", "쌀밥").put("grams", 150).put("kcal_per_100g", 150).put("source", "사용자 입력")
        )))
    }
    @After fun cleanup() {
        created.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
        runBlocking { PcSync.get(context).disconnect() }
        originalPairing?.let { pairingFile.writeBytes(it) } ?: pairingFile.delete()
    }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun labels(a: MealActivity) = views(a.findViewById(android.R.id.content)).filterIsInstance<TextView>()
    private fun tap(a: MealActivity, label: String) = labels(a).first { it.text.toString().startsWith(label) }.performClick()
    private fun launch() = ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", day))
    @Test fun todayEntrySurvivesLoadingAndRecreation() {
        ActivityScenario.launch(org.isoron.uhabits.activities.today.TodayActivity::class.java).use { scenario ->
            fun openMealRoute() {
                val deadline = android.os.SystemClock.uptimeMillis() + 10000
                var ready = false
                while (!ready && android.os.SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { activity ->
                        val card = views(activity.findViewById(android.R.id.content)).filterIsInstance<org.isoron.uhabits.activities.today.ShowcaseAreaCard>().firstOrNull { it.area == "life" }
                        ready = activity.findViewById<View>(org.isoron.uhabits.R.id.loop_startup) == null && card != null
                        if (ready) card!!.performClick()
                    }
                    if (!ready) android.os.SystemClock.sleep(50)
                }
                assertTrue("Lifestyle meal route disappeared after reconciliation", ready)
                assertTrue(androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).wait(
                    androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text("식사 사진·칼로리 기록")), 5000))
            }
            openMealRoute(); scenario.recreate(); openMealRoute()
        }
    }
    private fun shot(name: String) {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        device.waitForIdle()
        android.os.SystemClock.sleep(200)
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "meal-$name.png")))
    }
    @Test fun confirmationRecreationAndDailyTotalPreserveDraft() {
        val id = seed()
        launch().use { scenario ->
            scenario.onActivity { a ->
                assertTrue(labels(a).any { it.text.toString().contains("합계 · 약 0 kcal") })
                tap(a, "검증 식사")
                assertTrue(labels(a).any { it.text.toString().contains("한 끼 합계 · 약 225 kcal") })
            }
            scenario.recreate()
            scenario.onActivity { a ->
                assertTrue(labels(a).any { it.text == "음식과 양" })
                tap(a, "확인하고 식사 저장")
                assertTrue(store.get(id)!!.payload!!.getBoolean("confirmed"))
                assertTrue(labels(a).any { it.text.toString().contains("합계 · 약 225 kcal") })
            }
            shot("diary")
            scenario.onActivity { a -> tap(a, "검증 식사") }
            shot("editor")
        }
    }
    @Test fun backupRestoresOwnRecordAndInvalidBackupRollsBack() {
        val id = seed()
        val backup = JSONObject().put("format", "loop-meals-v1").put("meals", JSONArray().put(JSONObject().put("id", id).put("payload", store.get(id)!!.payload)))
        store.save(id, null); store.restore(backup)
        assertEquals(225.0, MealStore.total(store.get(id)!!.payload!!), 0.01)
        val malformed = JSONObject(backup.toString())
        malformed.getJSONArray("meals").getJSONObject(0).getJSONObject("payload").getJSONArray("items").getJSONObject(0).put("grams", -1)
        try { store.restore(malformed); fail("Invalid backup accepted") } catch (_: IllegalArgumentException) { }
        assertEquals(225.0, MealStore.total(store.get(id)!!.payload!!), 0.01)
    }
    @Test fun photoEditorAndConfirmationInDarkLargeType() {
        val photo = File(context.getExternalFilesDir(null), "meal-test-photo.b64")
        val analysis = File(context.getExternalFilesDir(null), "meal-test-analysis.json")
        org.junit.Assume.assumeTrue(photo.exists() && analysis.exists())
        val id = seed()
        val result = JSONObject(analysis.readText())
        store.save(id, store.get(id)!!.payload!!.put("title", "사진 분석 검증").put("photo", photo.readText()).put("items", result.getJSONArray("items")).put("note", result.getString("note")))
        fun capture(prefix: String) {
            launch().use { scenario ->
                scenario.onActivity { tap(it, "사진 분석 검증") }
                shot("$prefix-editor")
                assertTrue(UiScrollable(UiSelector().scrollable(true)).setAsVerticalList().scrollIntoView(UiSelector().text("확인하고 식사 저장")))
                shot("$prefix-save")
            }
        }
        capture("photo")
        val prefs = context.component.preferences
        val originalTheme = prefs.theme
        val fontScale = android.provider.Settings.System.getFloat(context.contentResolver, "font_scale", 1f)
        try {
            prefs.theme = org.isoron.uhabits.core.ui.ThemeSwitcher.THEME_DARK
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("settings put system font_scale 1.3").close()
            capture("dark-large")
        } finally {
            prefs.theme = originalTheme
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("settings put system font_scale $fontScale").close()
        }
    }
    @Test fun pairedHttpsAnalysisAndMealSyncWithIsolatedServer() {
        val fixture = File(context.getExternalFilesDir(null), "meal-test-connection.json")
        org.junit.Assume.assumeTrue("isolated HTTPS fixture not installed", fixture.exists())
        val syncFile = File(context.noBackupFilesDir, "pc-sync.json")
        val original = if (syncFile.exists()) syncFile.readBytes() else null
        val sync = PcSync.get(context)
        val isolatedFile = File(context.cacheDir, "meal-isolated-test.db")
        val isolatedContext = object : ContextWrapper(context) {
            override fun getDatabasePath(name: String) = isolatedFile
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(isolatedFile, factory)
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?): SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(isolatedFile.path, factory, handler)
        }
        val constructor = MealStore::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
        val isolated = constructor.newInstance(isolatedContext)
        val id = isolated.create(day)
        try {
            runBlocking {
                sync.disconnect(); sync.configure(fixture.readText())
                val photo = File(context.getExternalFilesDir(null), "meal-test-photo.b64").readText()
                val analysisId = File(context.getExternalFilesDir(null), "meal-test-analysis-id.txt").readText().trim()
                val result = sync.mealRequest("/v1/meals/analyze", JSONObject().put("request_id", analysisId).put("photo", photo))
                assertTrue(result.getJSONArray("items").length() > 0)
                assertTrue(result.getDouble("total_kcal") > 0)
                val p = isolated.get(id)!!.payload!!.put("photo", photo).put("items", result.getJSONArray("items")).put("note", result.getString("note")).put("confirmed", true)
                isolated.save(id, p)
                isolated.synchronize(sync)
                assertFalse(isolated.get(id)!!.dirty)
                isolated.save(id, null); isolated.synchronize(sync)
                assertNull(isolated.get(id)!!.payload)
            }
        } finally {
            isolated.close(); SQLiteDatabase.deleteDatabase(isolatedFile)
            if (original != null) syncFile.writeBytes(original) else syncFile.delete()
        }
    }
}
