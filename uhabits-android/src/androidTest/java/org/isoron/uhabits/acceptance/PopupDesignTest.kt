/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.*
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import androidx.preference.PreferenceManager
import kotlinx.coroutines.runBlocking
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.activities.settings.SettingsFragment
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.meals.MealActivity
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Synthetic .quality database only. Cancel tests never call remote analysis or remove user data. */
class PopupDesignTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val store get() = MealStore.get(context)
    private val owned = mutableListOf<String>()
    private val dir get() = File(context.getExternalFilesDir(null), "popup-design").apply { mkdirs() }
    @Before fun setup() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(android.os.Build.FINGERPRINT.contains("generic"))
        runBlocking { PcSync.get(context).disconnect() }
        app.habitList.removeAll()
        RoutineRepository((app.modelFactory as SQLModelFactory).database).installStarter(app.modelFactory, app.habitList)
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.0")
        device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
    }
    @After fun cleanup() {
        owned.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.0")
    }
    private fun shot(name: String) {
        if (name == "002-home-date") assertTrue(device.wait(Until.hasObject(By.clazz("android.widget.DatePicker")), 5000))
        else if (name.startsWith("141-") || name.contains("settings-keyboard"))
            assertTrue(device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 5000))
        else if (name == "003-management") assertTrue(device.wait(Until.hasObject(By.text("루틴 관리")), 5000))
        else if (name !in listOf("120-legacy-overflow", "158-automation-actions"))
            assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "alertTitle")), 5000))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        device.waitForIdle(); SystemClock.sleep(700)
        device.dumpWindowHierarchy(File(dir, "$name.xml"))
        SystemClock.sleep(300)
        assertTrue(device.takeScreenshot(File(dir, "$name.png")))
    }
    private fun tap(text: String) { onView(withText(text)).perform(click()); device.waitForIdle() }
    private fun cancel() { onView(withId(android.R.id.button2)).perform(click()); device.waitForIdle() }
    private fun meal(): String {
        val id = store.create("2026-10-28"); owned.add(id)
        val bitmap = Bitmap.createBitmap(12, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(0xffd1e5dc.toInt()) }
        val out = java.io.ByteArrayOutputStream(); bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out); bitmap.recycle()
        store.save(id, store.get(id)!!.payload!!.put("photo", android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)))
        return id
    }
    private fun showMeal(scenario: ActivityScenario<MealActivity>, id: String) = scenario.onActivity {
        MealActivity::class.java.getDeclaredField("activeId").apply { isAccessible = true }.set(it, id)
        MealActivity::class.java.getDeclaredMethod("render", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(it, false)
    }
    private fun invoke(scenario: ActivityScenario<MealActivity>, method: String) = scenario.onActivity {
        MealActivity::class.java.getDeclaredMethod(method).apply { isAccessible = true }.invoke(it)
    }
    @Test fun mealChoicesAndConfirmationsCancelWithoutWrites() {
        val id = meal(); val before = store.get(id)!!.payload!!.toString(); val request = store.get(id)!!.analysisId
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java)).use { scenario ->
            showMeal(scenario, id)
            invoke(scenario, "choosePhoto"); shot("069-photo-change"); cancel()
            scenario.onActivity { MealActivity::class.java.getDeclaredMethod("confirmAnalysis", String::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(it, id, false) }
            shot("070-analysis-consent"); cancel()
            scenario.onActivity { MealActivity::class.java.getDeclaredMethod("confirmAnalysis", String::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(it, id, true) }
            shot("083-reanalysis-consent"); cancel()
            invoke(scenario, "management"); onView(withText("이 식사 삭제")).perform(scrollTo(), click()); shot("080-delete-confirm"); cancel()
            invoke(scenario, "management"); onView(withText("식사 백업 복원")).perform(scrollTo(), click()); shot("054-restore-confirm"); cancel()
            assertEquals(before, store.get(id)!!.payload!!.toString()); assertEquals(request, store.get(id)!!.analysisId)
        }
    }
    private fun preference(scenario: ActivityScenario<SettingsActivity>, key: String) = scenario.onActivity { activity ->
        val fragment = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().first()
        fragment.onDisplayPreferenceDialog(requireNotNull(fragment.findPreference(key)))
    }
    @Test fun settingsSelectionsAndDeveloperDraftSaveCancelAndRecreate() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val keys = listOf("pref_sync_base_url", "pref_sync_key", "pref_encryption_key", "pref_widget_opacity", "pref_first_weekday")
        val before = keys.associateWith { prefs.getString(it, null) }
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                preference(scenario, "pref_widget_opacity"); shot("126-widget-opacity"); cancel()
                preference(scenario, "pref_first_weekday"); shot("127-first-weekday"); cancel()
                keys.take(3).forEachIndexed { index, key ->
                    preference(scenario, key); shot("141-developer-${index + 1}")
                    onView(isAssignableFrom(android.widget.EditText::class.java)).perform(replaceText("quality-draft-$index"))
                    scenario.recreate()
                    onView(isAssignableFrom(android.widget.EditText::class.java)).check { view, error ->
                        if (error != null) throw error
                        assertEquals("quality-draft-$index", (view as android.widget.EditText).text.toString())
                    }
                    tap("취소"); assertEquals(before[key], prefs.getString(key, null))
                }
                preference(scenario, "pref_sync_base_url")
                onView(isAssignableFrom(android.widget.EditText::class.java)).perform(replaceText("https://example.invalid/quality"))
                tap("저장"); assertEquals("https://example.invalid/quality", prefs.getString("pref_sync_base_url", null))
            }
        } finally { prefs.edit().apply { before.forEach { (key, value) -> if (value == null) remove(key) else putString(key, value) } }.commit() }
    }
    @Test fun homeDateAndLegacyTypeMenuKeepTheirCallbacks() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            requireNotNull(device.wait(Until.findObject(By.desc("날짜 선택")), 8000)).click()
            onView(withId(android.R.id.button1)).check { view, error ->
                if (error != null) throw error
                val button = view as android.widget.Button
                button.backgroundTintList?.let { assertNotEquals(android.graphics.Color.WHITE, it.defaultColor) }
                val visible = android.graphics.Rect()
                assertTrue(button.getGlobalVisibleRect(visible))
                assertTrue("Native date action must keep a 52dp visible target", visible.height() >= (52 * button.resources.displayMetrics.density).toInt())
                assertNotNull(button.background)
            }
            shot("002-home-date")
            val day = org.isoron.platform.time.getToday().minus(1)
            onView(withClassName(org.hamcrest.Matchers.equalTo(android.widget.DatePicker::class.java.name)))
                .perform(androidx.test.espresso.contrib.PickerActions.setDate(day.year, day.month, day.day))
            onView(withId(android.R.id.button1)).perform(click())
            scenario.onActivity { assertEquals(day, TodayActivity::class.java.getDeclaredField("selectedDay").apply { isAccessible = true }.get(it)) }
        }
        ActivityScenario.launch(ListHabitsActivity::class.java).use {
            onView(withId(R.id.actionCreateHabit)).perform(click()); shot("091-habit-type")
            onView(withId(R.id.buttonYesNo)).perform(click())
            onView(withId(R.id.nameInput)).check { view, error -> if (error != null) throw error; assertTrue(view.isShown) }
            device.pressBack(); device.waitForIdle()
            openActionBarOverflowOrOptionsMenu(context); shot("120-legacy-overflow"); device.pressBack()
        }
    }
    @Test fun snoozeAndDeleteKeepExplicitChoiceCallbacks() {
        val habit = app.habitList.first()
        ActivityScenario.launch<org.isoron.uhabits.notifications.SnoozeDelayPickerActivity>(
            Intent(context, org.isoron.uhabits.notifications.SnoozeDelayPickerActivity::class.java)
                .setData(android.net.Uri.parse("content://quality/habits/${habit.id}"))
        ).use { scenario ->
            shot("159-snooze")
            val names = context.resources.getStringArray(R.array.snooze_picker_names)
            tap(names.last()); device.waitForIdle(); SystemClock.sleep(500)
            assertTrue(device.hasObject(By.res(context.packageName, "done_button")))
            shotTime("159b-snooze-custom")
            device.pressBack()
        }
        var confirmed = 0
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            fun show() = scenario.onActivity {
                org.isoron.uhabits.activities.common.dialogs.ConfirmDeleteDialog(it,
                    org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback { confirmed++ }, 1).show()
            }
            show(); shot("114-delete-confirm"); cancel(); assertEquals(0, confirmed)
            show(); onView(withId(android.R.id.button1)).perform(click()); assertEquals(1, confirmed)
        }
    }
    private fun shotTime(name: String) {
        device.waitForIdle(); SystemClock.sleep(700)
        assertTrue(device.takeScreenshot(File(dir, "$name.png")))
        device.dumpWindowHierarchy(File(dir, "$name.xml"))
    }
    @Test fun sharedMenusAndAutomationDropdownsPreserveRoutines() {
        val count = app.habitList.count()
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            scenario.onActivity {
                TodayActivity::class.java.getDeclaredMethod("management").apply { isAccessible = true }.invoke(it)
            }
            shot("003-management")
            onView(withText(R.string.showcase_close)).perform(scrollTo(), click())
        }
        ActivityScenario.launch<org.isoron.uhabits.automation.EditSettingActivity>(
            Intent(context, org.isoron.uhabits.automation.EditSettingActivity::class.java)
        ).use {
            onView(withText(R.string.toggle)).perform(scrollTo())
            shot("158-automation-actions"); device.pressBack()
        }
        assertEquals(count, app.habitList.count())
    }
    @Test fun darkLargeTextChoicesAndInputKeepActionsReachable() {
        app.preferences.theme = ThemeSwitcher.THEME_DARK
        device.executeShellCommand("settings put system font_scale 1.3")
        val id = meal(); val before = store.get(id)!!.payload!!.toString()
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java)).use { scenario ->
            showMeal(scenario, id); invoke(scenario, "choosePhoto"); shot("dark-large-photo-choice"); cancel()
            invoke(scenario, "management"); onView(withText("이 식사 삭제")).perform(scrollTo(), click()); shot("dark-large-delete"); cancel()
            assertEquals(before, store.get(id)!!.payload!!.toString())
        }
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            preference(scenario, "pref_sync_base_url")
            onView(isAssignableFrom(android.widget.EditText::class.java)).perform(click())
            shot("dark-large-settings-keyboard")
            assertTrue(device.hasObject(By.text("저장"))); assertTrue(device.hasObject(By.text("취소")))
            tap("취소")
        }
    }
}
