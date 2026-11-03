/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.io.query
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.showShowcaseActionSheet
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.io.File

/** Real management taps on the synthetic quality app. Never delete baseline routines. */
class RoutineManagementSheetTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(75)
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val database get() = (app.modelFactory as SQLModelFactory).database
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private var originalTheme = 0
    private var originalLocales = LocaleListCompat.getEmptyLocaleList()
    private var baseline = JSONObject()
    private var guarded = false
    private val labels = listOf("전체 기록", "기본 루틴", "백업", "PC 연결", "앱 설정·백업 복원")
    private val preservedTables = listOf("Habits", "Repetitions", "RoutineHabitMeta", "RoutineCategories", "RoutineTemplates", "RoutineTemplateItems", "RoutineProgramState")

    @Before fun prepare() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(!PcSync.get(context).isConfigured)
        originalTheme = app.preferences.theme
        originalLocales = AppCompatDelegate.getApplicationLocales()
        guarded = true
        instrumentation.runOnMainSync {
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ko-KR"))
        }
        launch().use { awaitHome() }
        baseline = snapshot()
    }

    @After fun restore() {
        if (!guarded) return
        try {
            instrumentation.waitForIdleSync()
            assertEquals("Every existing row/category/template/entry must survive", baseline.toString(), snapshot().toString())
            assertFalse(PcSync.get(context).isConfigured)
        } finally {
            instrumentation.runOnMainSync {
                app.preferences.theme = originalTheme
                AppCompatDelegate.setApplicationLocales(originalLocales)
            }
        }
    }

    private fun snapshot(): JSONObject {
        val result = JSONObject()
        for (table in preservedTables) {
            val columns = mutableListOf<String>()
            database.query("PRAGMA table_info($table)") { columns.add(it.getText(1)) }
            val rows = JSONArray()
            database.query("SELECT * FROM $table ORDER BY " + columns.joinToString(",")) { cursor ->
                rows.put(JSONArray(columns.indices.map { cursor.getTextOrNull(it) ?: JSONObject.NULL }))
            }
            result.put(table, JSONObject().put("columns", JSONArray(columns)).put("rows", rows))
        }
        return result
    }

    private fun launch() = ActivityScenario.launch(TodayActivity::class.java)

    private fun awaitHome() {
        assertTrue(device.wait(Until.hasObject(By.desc("루틴 관리 메뉴")), 10000))
        val end = SystemClock.uptimeMillis() + 10000
        var ready = false
        do {
            instrumentation.runOnMainSync {
                val home = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<TodayActivity>().singleOrNull()
                ready = home != null && home.findViewById<View>(R.id.loop_startup) == null
            }
            if (ready) break
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        assertTrue("Startup must finish before snapshot or native menu input", ready)
        instrumentation.waitForIdleSync()
    }

    private fun open() {
        awaitHome()
        onView(withContentDescription("루틴 관리 메뉴")).perform(click())
        assertTrue(device.wait(Until.hasObject(By.text("루틴 관리")), 5000))
    }

    private fun tap(label: String) {
        revealAction(label)
        onView(withText(label)).perform(scrollTo(), click())
        instrumentation.waitForIdleSync()
    }

    private fun revealAction(label: String) {
        repeat(4) {
            var fullyVisible = false
            onView(withText(label)).check { view, error ->
                if (error != null) throw error
                val bounds = Rect()
                fullyVisible = view.getGlobalVisibleRect(bounds) && bounds.width() == view.width && bounds.height() == view.height
            }
            if (fullyVisible) return
            val sheet = requireNotNull(device.findObject(By.res(context.packageName, "design_bottom_sheet"))).visibleBounds
            val density = context.resources.displayMetrics.density
            if (sheet.top > 64 * density) {
                // Drag the observed handle beyond the collapsed peek, into the real viewport.
                device.swipe(sheet.centerX(), sheet.top + (14 * density).toInt(), sheet.centerX(), (40 * density).toInt(), 40)
            } else {
                var targetY = 0
                onView(withText(label)).check { view, _ ->
                    val location = IntArray(2); view.getLocationOnScreen(location); targetY = location[1]
                }
                val upper = sheet.top + (40 * density).toInt()
                val lower = sheet.bottom - (24 * density).toInt()
                if (targetY < sheet.top) {
                    device.swipe(sheet.centerX(), upper, sheet.centerX(), lower, 30)
                } else {
                    device.swipe(sheet.centerX(), lower, sheet.centerX(), upper, 30)
                }
            }
            device.waitForIdle()
        }
        capture("unreachable-action")
        throw AssertionError("Native sheet swipes could not fully reveal $label")
    }

    private fun capture(label: String) {
        val stage = InstrumentationRegistry.getArguments().getString("capture_stage") ?: "baseline"
        device.waitForIdle()
        val directory = context.getExternalFilesDir(null)
        assertTrue(device.takeScreenshot(File(directory, "management-$stage-$label.png")))
        device.dumpWindowHierarchy(File(directory, "management-$stage-$label.xml"))
        File(directory, "management-$stage-$label-db.json").writeText(snapshot().toString(2))
    }

    private fun resumed(): List<Activity> {
        var result = emptyList<Activity>()
        instrumentation.runOnMainSync { result = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).toList() }
        return result
    }

    private fun assertRoute(label: String, destination: Class<out Activity>) {
        val monitor = instrumentation.addMonitor(destination.name, null, false)
        try {
            open(); tap(label)
            val activity = monitor.waitForActivityWithTimeout(5000)
            assertNotNull("Menu callback must launch ${destination.simpleName}", activity)
            val end = SystemClock.uptimeMillis() + 5000
            while (resumed().none { destination.isInstance(it) } && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
            assertEquals(1, resumed().count { destination.isInstance(it) })
            assertEquals("Exactly one destination start", 1, monitor.hits)
            capture("route-${destination.simpleName}")
            device.pressBack(); awaitHome()
            assertTrue(resumed().single() is TodayActivity)
        } finally { instrumentation.removeMonitor(monitor) }
    }

    private fun assertTouch(label: String) {
        revealAction(label)
        onView(withText(label)).perform(scrollTo()).check { view, error ->
            if (error != null) throw error
            val bounds = Rect()
            val minimum = 48 * view.resources.displayMetrics.density
            assertTrue("$label must retain48dp", view.width >= minimum && view.height >= minimum)
            assertTrue("$label fully visible after native scroll", view.getGlobalVisibleRect(bounds) && bounds.width() == view.width && bounds.height() == view.height)
            if (view is TextView) {
                assertTrue("$label text must not ellipsize", (0 until view.layout.lineCount).all { view.layout.getEllipsisCount(it) == 0 })
                assertTrue("$label text height must fit", view.layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
            }
        }
    }

    @Test fun nativeDestinationsReturnWithoutChangingExistingRecords() {
        launch().use {
            assertRoute("전체 기록", ListHabitsActivity::class.java)
            assertRoute("PC 연결", PcConnectionActivity::class.java)
            assertRoute("앱 설정·백업 복원", SettingsActivity::class.java)
            open(); capture("normal")
            (labels + "닫기").forEach(::assertTouch)
            tap("닫기"); assertTrue(device.wait(Until.gone(By.text("루틴 관리")), 5000))
            open(); device.pressBack(); assertTrue(device.wait(Until.gone(By.text("루틴 관리")), 5000))
            open(); tap("닫기")
            assertEquals(baseline.toString(), snapshot().toString())
        }
    }

    @Test fun defaultTemplateCancelBackAndRapidReentryDoNotWrite() {
        launch().use {
            repeat(2) { pass ->
                open(); tap("기본 루틴")
                assertTrue(device.wait(Until.hasObject(By.text("주 4일 홈트레이닝 추가")), 5000))
                capture("template-cancel-$pass")
                if (pass == 0) onView(withText("취소")).perform(click()) else device.pressBack()
                assertTrue(device.wait(Until.gone(By.text("주 4일 홈트레이닝 추가")), 5000))
                assertEquals(baseline.toString(), snapshot().toString())
            }
            // Queue native taps at the observed control, never invoke a hidden callback.
            val icon = requireNotNull(device.findObject(By.desc("루틴 관리 메뉴"))).visibleBounds
            repeat(2) { device.click(icon.centerX(), icon.centerY()) }
            device.waitForIdle()
            if (device.hasObject(By.text("루틴 관리"))) device.pressBack()
            assertTrue(device.wait(Until.gone(By.text("루틴 관리")), 5000))
            open(); tap("기본 루틴"); onView(withText("취소")).perform(click())
            assertEquals(baseline.toString(), snapshot().toString())
        }
    }

    @Test fun backupCallbackExportsOnlySyntheticDatabaseAndBlocksExternalSend() {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val key = "publicBackupFolder"
        val hadValue = preferences.contains(key)
        val original = preferences.getString(key, null)
        val directory = File(context.cacheDir, "quality-management-${SystemClock.uptimeMillis()}").apply { check(mkdir()) }
        val filter = IntentFilter(Intent.ACTION_SEND).apply { addDataType("application/zip") }
        val monitor = instrumentation.addMonitor(filter, Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        try {
            launch().use {
                awaitHome()
                // Startup's automatic backup must finish before redirecting this manual export.
                preferences.edit().putString(key, directory.toURI().toString()).commit()
                open(); tap("백업")
                val end = SystemClock.uptimeMillis() + 10000
                while (monitor.hits == 0 && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                assertEquals("Real callback reached external boundary once; send blocked", 1, monitor.hits)
                val files = directory.listFiles()!!.toList()
                assertEquals(1, files.size)
                val db = android.database.sqlite.SQLiteDatabase.openDatabase(files.single().path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY)
                db.use { copy ->
                    val exported = JSONObject()
                    for (table in preservedTables) {
                        val columns = mutableListOf<String>()
                        copy.rawQuery("PRAGMA table_info($table)", null).use { cursor -> while (cursor.moveToNext()) columns.add(cursor.getString(1)) }
                        val rows = JSONArray()
                        copy.rawQuery("SELECT * FROM $table ORDER BY " + columns.joinToString(","), null).use { cursor ->
                            while (cursor.moveToNext()) rows.put(JSONArray(columns.indices.map { if (cursor.isNull(it)) JSONObject.NULL else cursor.getString(it) }))
                        }
                        exported.put(table, JSONObject().put("columns", JSONArray(columns)).put("rows", rows))
                    }
                    assertEquals("Actual export must preserve every selected table field", baseline.toString(), exported.toString())
                    File(context.getExternalFilesDir(null), "management-exported-fields.json").writeText(exported.toString(2))
                }
                capture("backup-return")
                assertEquals(baseline.toString(), snapshot().toString())
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            preferences.edit().apply { if (hadValue) putString(key, original) else remove(key) }.commit()
            directory.listFiles()?.forEach { check(it.delete()) }
            check(directory.delete())
        }
    }

    @Test fun repeatedAndRapidConfirmationDoesNotDuplicateAlreadyInstalledTemplates() {
        val templateIds = mutableListOf<String>()
        database.query("SELECT habit_uuid FROM RoutineTemplateItems WHERE template_id='starter'") { templateIds.add(it.getText(0)) }
        // Never create or replace baseline rows to manufacture an empty/first-install condition.
        require(templateIds.isNotEmpty() && templateIds.all { app.habitList.getByUUID(it) != null })
        repeat(2) { pass ->
            launch().use { scenario ->
                open(); tap("기본 루틴")
                val positive = requireNotNull(device.wait(Until.findObject(By.res("android", "button1")), 5000)).visibleBounds
                repeat(2) { device.click(positive.centerX(), positive.centerY()) }
                assertTrue(device.wait(Until.gone(By.text("주 4일 홈트레이닝 추가")), 5000))
                // This operation has no public busy indicator. Observe its existing state only;
                // never invoke work/installStarter or mutate a private product field.
                val busy = TodayActivity::class.java.getDeclaredField("busy").apply { isAccessible = true }
                val end = SystemClock.uptimeMillis() + 10000
                var settled = false
                do {
                    scenario.onActivity { settled = !busy.getBoolean(it) }
                    if (settled) break
                    SystemClock.sleep(50)
                } while (SystemClock.uptimeMillis() < end)
                assertTrue("Actual management operation must settle", settled)
                assertEquals("Rapid/repeated installation must preserve every existing field", baseline.toString(), snapshot().toString())
                capture("repeated-template-$pass")
            }
        }
    }

    @Test fun compactDarkLargeFontActionsAndRealRotationRemainReachable() {
        val oldDensity = device.executeShellCommand("wm density").trim()
        val oldFont = device.executeShellCommand("settings get system font_scale").trim()
        val autoRotate = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
        val rotation = Settings.System.getInt(context.contentResolver, Settings.System.USER_ROTATION, 0)
        require(rotation == 0) { "This isolated fixture expects natural portrait" }
        try {
            device.executeShellCommand("wm density 540")
            device.executeShellCommand("settings put system font_scale 1.3")
            instrumentation.runOnMainSync { app.preferences.theme = ThemeSwitcher.THEME_DARK }
            launch().use { scenario ->
                awaitHome(); open(); capture("compact-dark")
                (labels + "닫기").forEach(::assertTouch)
                tap("닫기")
                open(); tap("PC 연결")
                assertTrue(device.wait(Until.hasObject(By.text("PC 연결")), 5000))
                device.pressBack(); awaitHome()
                open(); tap("기본 루틴"); onView(withText("취소")).perform(click())
                // Rotate the actual display, then open the real menu on each orientation.
                device.setOrientationLeft()
                assertTrue(device.displayWidth > device.displayHeight)
                awaitHome(); open(); capture("landscape-before-actions")
                (labels + "닫기").forEach(::assertTouch)
                capture("landscape-last-action")
                tap("닫기")
                open(); tap("기본 루틴"); onView(withText("취소")).perform(click())
                device.setOrientationNatural()
                assertTrue(device.displayHeight > device.displayWidth)
                awaitHome(); open(); capture("portrait-after-rotation"); tap("닫기")
                scenario.onActivity { assertEquals(1.3f, it.resources.configuration.fontScale, 0.01f) }
                assertEquals(baseline.toString(), snapshot().toString())
            }
        } finally {
            device.setOrientationNatural()
            if (autoRotate == 1) device.unfreezeRotation() else device.freezeRotation()
            device.executeShellCommand("settings put system font_scale $oldFont")
            val density = Regex("Override density: (\\d+)").find(oldDensity)?.groupValues?.get(1)
            device.executeShellCommand(if (density == null) "wm density reset" else "wm density $density")
        }
    }

    @Test fun emptyActionsFixtureClosesAndReopensWithoutDeletingRoutines() {
        launch().use { scenario ->
            // The real management list is static. This exercises the existing public helper only.
            scenario.onActivity { showShowcaseActionSheet(it, "빈 관리 목록 검증", "등록된 작업이 없습니다.", emptyList()) }
            assertTrue(device.wait(Until.hasObject(By.text("빈 관리 목록 검증")), 5000))
            capture("empty-helper")
            assertTouch("닫기"); tap("닫기")
            assertTrue(device.wait(Until.gone(By.text("빈 관리 목록 검증")), 5000))
            open(); tap("닫기")
            assertEquals(baseline.toString(), snapshot().toString())
        }
    }
}
