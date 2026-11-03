/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.about.AboutActivity
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.show.ShowHabitActivity
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.activities.common.dialogs.FrequencyPickerDialog
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Captures actual native routes, with synthetic habits in the isolated quality APK only. */
class WholeAppSurfaceCaptureTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrument)
    private val stage = InstrumentationRegistry.getArguments().getString("capture_stage") ?: "audit"
    private fun shot(name: String) {
        instrument.waitForIdleSync()
        SystemClock.sleep(300)
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "surface-$stage-$name.png")))
    }
    private fun intent(type: Class<out Activity>) = Intent(context, type)
    private fun visit(type: Class<out Activity>, name: String, data: Uri? = null) {
        val launch = intent(type).apply { this.data = data }
        ActivityScenario.launch<Activity>(launch).use { scenario ->
            scenario.onActivity { assertFalse(it.isFinishing) }
            shot(name)
        }
    }
    @Test fun captureLegacyAndUtilitySurfaces() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        val oldTheme = app.preferences.theme
        val oldFirst = app.preferences.isFirstRun
        val oldLocales = AppCompatDelegate.getApplicationLocales()
        val created = mutableListOf<Habit>()
        try {
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
            app.preferences.isFirstRun = false
            instrument.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ko")) }
            val habit = app.modelFactory.buildHabit().apply {
                name = "검증용 산책"; description = "화면 검증용 예시입니다. 실제 사용자 기록이 아닙니다."
                frequency = Frequency.DAILY; color = PaletteColor(11)
            }
            app.habitList.add(habit); created.add(habit)
            habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "화면 검증용 메모")); habit.recompute()
            visit(SettingsActivity::class.java, "settings-light")
            visit(PcConnectionActivity::class.java, "pc-unpaired-light")
            ActivityScenario.launch<ListHabitsActivity>(intent(ListHabitsActivity::class.java)).use { scenario ->
                scenario.onActivity { assertNotNull(it.intent) }
                shot("routine-list-light")
                scenario.recreate()
                scenario.onActivity { assertNotNull(it.intent) }
            }
            visit(ShowHabitActivity::class.java, "habit-detail-light", Uri.parse(habit.uriString))
            visit(AboutActivity::class.java, "about-light")
            ActivityScenario.launch<EditHabitActivity>(intent(EditHabitActivity::class.java).putExtra("habitType", HabitType.NUMERICAL.value)).use { scenario ->
                shot("numeric-create-light")
            }
            ActivityScenario.launch<EditHabitActivity>(intent(EditHabitActivity::class.java).putExtra("habitType", HabitType.YES_NO.value)).use { scenario ->
                shot("boolean-create-light")
                scenario.onActivity { FrequencyPickerDialog(1, 1).show(it.supportFragmentManager, "quality-frequency") }
                shot("frequency-light")
            }
            ActivityScenario.launch<TodayActivity>(intent(TodayActivity::class.java)).use {
                assertTrue(device.wait(Until.hasObject(By.desc("루틴 관리 메뉴")), 5000))
                onView(withContentDescription("루틴 관리 메뉴")).perform(click())
                shot("routine-management-light")
            }
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            visit(SettingsActivity::class.java, "settings-dark")
            visit(PcConnectionActivity::class.java, "pc-unpaired-dark")
            ActivityScenario.launch<EditHabitActivity>(intent(EditHabitActivity::class.java).putExtra("habitType", HabitType.YES_NO.value)).use { scenario ->
                shot("boolean-create-dark")
                scenario.onActivity { FrequencyPickerDialog(3, 7).show(it.supportFragmentManager, "quality-frequency-dark") }
                shot("frequency-dark")
            }
            assertTrue(app.habitList.getByUUID(habit.uuid!!)!!.originalEntries.get(getToday()).notes == "화면 검증용 메모")
        } finally {
            created.forEach { app.habitList.remove(it) }
            app.preferences.theme = oldTheme
            app.preferences.isFirstRun = oldFirst
            instrument.runOnMainSync { AppCompatDelegate.setApplicationLocales(oldLocales) }
        }
    }
    @Test fun widgetEditIntentSurvivesReentryAndRejectsStaleTargets() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        val first = app.preferences.isFirstRun
        app.preferences.isFirstRun = false
        val habit = app.modelFactory.buildHabit().apply { name = "검증용 위젯 기록"; frequency = Frequency.DAILY }
        app.habitList.add(habit)
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "원본 위젯 메모")); habit.recompute()
        try {
            val edit = intent(ListHabitsActivity::class.java).setAction(ListHabitsActivity.ACTION_EDIT)
                .putExtra("habit", habit.id!!).putExtra("timestamp", getToday().unixTime)
            ActivityScenario.launch<ListHabitsActivity>(edit).use { scenario ->
                instrument.waitForIdleSync()
                scenario.onActivity {
                    assertNotNull(it.intent)
                    assertTrue(it.intent.action == ListHabitsActivity.ACTION_EDIT)
                    assertFalse(it.intent.hasExtra("habit"))
                    assertFalse(it.intent.hasExtra("timestamp"))
                    assertTrue(it.supportFragmentManager.fragments.filterIsInstance<androidx.fragment.app.DialogFragment>().any { d -> d.dialog?.isShowing == true })
                }
                device.pressBack()
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                scenario.recreate()
                scenario.onActivity {
                    assertNotNull(it.intent)
                    assertFalse(it.supportFragmentManager.fragments.filterIsInstance<androidx.fragment.app.DialogFragment>().any { d -> d.dialog?.isShowing == true })
                }
                assertTrue(habit.originalEntries.get(getToday()).value == Entry.YES_MANUAL)
                assertTrue(habit.originalEntries.get(getToday()).notes == "원본 위젯 메모")
            }
            listOf(
                intent(ListHabitsActivity::class.java).setAction(ListHabitsActivity.ACTION_EDIT).putExtra("habit", Long.MAX_VALUE).putExtra("timestamp", getToday().unixTime),
                intent(ListHabitsActivity::class.java).setAction(ListHabitsActivity.ACTION_EDIT).putExtra("habit", habit.id!!)
            ).forEach { request ->
                ActivityScenario.launch<ListHabitsActivity>(request).use { scenario ->
                    scenario.onActivity {
                        assertNotNull(it.intent)
                        assertFalse(it.supportFragmentManager.fragments.filterIsInstance<androidx.fragment.app.DialogFragment>().any { d -> d.dialog?.isShowing == true })
                    }
                }
            }
        } finally {
            app.habitList.remove(habit)
            app.preferences.isFirstRun = first
        }
    }

}
