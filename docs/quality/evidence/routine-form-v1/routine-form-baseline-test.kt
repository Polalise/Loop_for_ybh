/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.graphics.Rect
import android.os.SystemClock
import android.widget.EditText
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.io.query
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLiteEntryList
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.rules.Timeout
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Native editor actions; owned quality UUIDs only, never the meal or personal database. */
class RoutineFormCompletionTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    @get:Rule val testName = TestName()
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val database get() = (app.modelFactory as SQLModelFactory).database
    private val repo get() = RoutineRepository(database)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val owned = linkedSetOf<String>()
    private var baseline = emptyMap<String, List<String?>>()
    private var oldTheme = 0
    private var oldLocales = LocaleListCompat.getEmptyLocaleList()
    private var guarded = false
    private val creations = object : CommandRunner.Listener {
        override fun onCommandFinished(command: Command) {
            if (command is CreateHabitCommand) {
                command.model.uuid?.let { uuid ->
                    check(uuid !in baseline)
                    synchronized(owned) { owned.add(uuid) }
                }
            }
        }
    }

    @Before fun prepare() {
        require(context.packageName == "org.isoron.uhabits.quality")
        require(!PcSync.get(context).isConfigured)
        oldTheme = app.preferences.theme
        oldLocales = AppCompatDelegate.getApplicationLocales()
        guarded = true
        if (!testName.methodName.startsWith("deleted")) {
            instrumentation.runOnMainSync {
                app.preferences.theme = ThemeSwitcher.THEME_LIGHT
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ko-KR"))
            }
        }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            val end = SystemClock.uptimeMillis() + 15000
            var ready = false
            do {
                scenario.onActivity { ready = it.findViewById<android.view.View>(R.id.loop_startup) == null }
                if (ready) break
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < end)
            assertTrue("Bootstrap must finish before fixture baseline", ready)
        }
        baseline = rows()
        instrumentation.runOnMainSync { app.commandRunner.addListener(creations) }
    }

    @After fun cleanup() {
        if (!guarded) return
        try {
            val end = SystemClock.uptimeMillis() + 10000
            var active = 0
            do {
                instrumentation.runOnMainSync { active = app.taskRunner.activeTaskCount }
                if (active == 0) break
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < end)
            assertEquals("Tasks must settle before owned cleanup", 0, active)
            synchronized(owned) { owned.toList() }.forEach { uuid ->
                app.habitList.getByUUID(uuid)?.let { repo.assign(uuid, null); app.habitList.remove(it) }
            }
            assertEquals("Existing routines and categories must survive", baseline, rows())
        } finally {
            instrumentation.runOnMainSync {
                app.commandRunner.removeListener(creations)
                app.preferences.theme = oldTheme
                AppCompatDelegate.setApplicationLocales(oldLocales)
            }
        }
    }

    private fun rows(): Map<String, List<String?>> {
        val columns = mutableListOf<String>()
        database.query("PRAGMA table_info(Habits)") { columns.add(it.getText(1)) }
        val result = linkedMapOf<String, List<String?>>()
        database.query("SELECT h.*,m.category_id FROM Habits h LEFT JOIN RoutineHabitMeta m ON h.uuid=m.habit_uuid ORDER BY h.uuid") {
            result[it.getText(columns.indexOf("uuid"))] = (0..columns.size).map { i -> it.getTextOrNull(i) }
        }
        return result
    }

    private fun field(id: Int, text: String) {
        onView(withId(id)).perform(scrollTo(), replaceText(text))
        closeSoftKeyboard()
    }

    private fun create(type: HabitType = HabitType.YES_NO) = ActivityScenario.launch<EditHabitActivity>(app.intentFactory.startEditActivity(context, type.value))
    private fun edit(habit: Habit) = ActivityScenario.launch<EditHabitActivity>(app.intentFactory.startEditActivity(context, habit))
    private fun seed(type: HabitType = HabitType.YES_NO) = app.modelFactory.buildHabit().apply {
        name = "원본 루틴"; question = "원본 질문"; description = "저장된 원본 설명"; this.type = type
        unit = if (type == HabitType.NUMERICAL) "kg" else ""
        targetValue = if (type == HabitType.NUMERICAL) 70.125 else 0.0
        app.habitList.add(this); owned.add(uuid!!); repo.assign(uuid!!, "exercise")
        originalEntries.add(Entry(getToday(), if (type == HabitType.NUMERICAL) 70125 else Entry.YES_MANUAL, "원본 기록 메모"))
        recompute()
    }

    private fun save(): Habit {
        val completed = CountDownLatch(1)
        var savedUuid: String? = null
        val listener = object : CommandRunner.Listener {
            override fun onCommandFinished(command: Command) {
                savedUuid = when (command) {
                    is CreateHabitCommand -> command.model.uuid
                    is EditHabitCommand -> command.modified.uuid
                    else -> return
                }
                completed.countDown()
            }
        }
        instrumentation.runOnMainSync { app.commandRunner.addListener(listener) }
        try {
            onView(withId(R.id.buttonSave)).perform(click())
            assertTrue("Actual habit command must finish", completed.await(10, TimeUnit.SECONDS))
            return requireNotNull(app.habitList.getByUUID(requireNotNull(savedUuid)))
        } finally { instrumentation.runOnMainSync { app.commandRunner.removeListener(listener) } }
    }

    private fun shot(label: String) {
        val stage = InstrumentationRegistry.getArguments().getString("capture_stage") ?: "before"
        instrumentation.waitForIdleSync(); device.waitForIdle()
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "form-$stage-$label.png")))
        File(context.getExternalFilesDir(null), "form-$stage-$label-db.json").writeText(JSONObject(rows().mapValues { org.json.JSONArray(it.value) }).toString(2))
    }

    private fun chooseColor() {
        onView(withId(R.id.colorButton)).perform(scrollTo(), click())
        assertTrue(device.wait(Until.hasObject(By.descStartsWith("Color 5")), 5000))
        device.findObject(By.descStartsWith("Color 5")).click()
    }

    @Test fun booleanCreateSelectionsSaveAndReenter() {
        lateinit var habit: Habit
        create().use { scenario ->
            shot("boolean-empty")
            field(R.id.nameInput, "저녁마다 작은 실천을 이어가는 건강한 한국어 루틴")
            field(R.id.questionInput, "오늘 나를 위한 시간을 보냈나요?")
            field(R.id.notesInput, "첫 줄의 설명\n둘째 줄의 설명도 보존해 주세요.")
            chooseColor()
            onView(withId(R.id.boolean_frequency_picker)).perform(scrollTo(), click())
            onView(withId(R.id.xTimesPerWeekRadioButton)).perform(click())
            field(R.id.xTimesPerWeekTextView, "3")
            onView(withId(android.R.id.button1)).perform(click())
            onView(withId(R.id.reminderTimePicker)).perform(scrollTo(), click())
            onView(withId(R.id.done_button)).perform(click())
            onView(withId(R.id.reminderDatePicker)).perform(scrollTo(), click())
            onView(withText("토요일")).perform(click())
            onView(withId(android.R.id.button1)).perform(click())
            scenario.recreate()
            onView(withId(R.id.nameInput)).perform(scrollTo()).check(matches(withText("저녁마다 작은 실천을 이어가는 건강한 한국어 루틴")))
            shot("boolean-filled")
            habit = save()
        }
        assertEquals(3, habit.frequency.numerator); assertEquals(7, habit.frequency.denominator)
        assertEquals(8, habit.reminder!!.hour); assertEquals(126, habit.reminder!!.days.toInteger())
        assertNotEquals(11, habit.color.paletteIndex)
        edit(habit).use {
            onView(withId(R.id.nameInput)).check(matches(withText(habit.name)))
            onView(withId(R.id.notesInput)).perform(scrollTo()).check(matches(withText(habit.description)))
            shot("boolean-saved-reentry")
            device.pressBack()
        }
        assertTrue(rows().containsKey(habit.uuid))
    }

    @Test fun numericEditRecreateCancelAndSaveKeepsUuidAndEntries() {
        val habit = seed(HabitType.NUMERICAL)
        val original = rows()[habit.uuid]
        edit(habit).use { scenario ->
            field(R.id.nameInput, "바뀐 숫자 루틴 이름")
            field(R.id.targetInput, "72.375")
            field(R.id.notesInput, "취소할 새 설명")
            scenario.recreate()
            onView(withId(R.id.targetInput)).perform(scrollTo()).check(matches(withText("72.375")))
            device.pressBack()
        }
        assertEquals(original, rows()[habit.uuid])
        edit(habit).use {
            field(R.id.nameInput, "저장한 숫자 루틴")
            field(R.id.targetInput, "72.375")
            onView(withId(R.id.targetTypePicker)).perform(scrollTo(), click())
            onView(withText(context.getString(R.string.target_type_at_most))).perform(click())
            onView(withId(R.id.numericalFrequencyPicker)).perform(scrollTo(), click())
            onView(withText(context.getString(R.string.every_week))).perform(click())
            val saved = save()
            assertEquals(habit.uuid, saved.uuid); assertEquals(72.375, saved.targetValue, 0.0)
            assertEquals(NumericalHabitType.AT_MOST, saved.targetType); assertEquals(7, saved.frequency.denominator)
        }
        val entry = (habit.originalEntries as SQLiteEntryList).repository.findAllByHabitId(habit.id!!).single { it.timestamp == getToday().unixTime }
        assertEquals(70125, entry.value); assertEquals("원본 기록 메모", entry.notes)
        assertEquals("exercise", repo.categoryFor(habit.uuid!!))
    }

    @Test fun frequencyDraftSurvivesRecreationAndFinishes() {
        create().use { scenario ->
            field(R.id.nameInput, "주기 복원 루틴")
            onView(withId(R.id.boolean_frequency_picker)).perform(scrollTo(), click())
            onView(withId(R.id.everyXDaysRadioButton)).perform(click())
            field(R.id.everyXDaysTextView, "17")
            shot("frequency-draft"); scenario.recreate()
            onView(withId(R.id.everyXDaysTextView)).check(matches(withText("17")))
            onView(withId(android.R.id.button1)).perform(click())
            val habit = save(); assertEquals(1, habit.frequency.numerator); assertEquals(17, habit.frequency.denominator)
        }
    }

    @Test fun colorPickerSurvivesRecreationAndFinishes() {
        create().use { scenario ->
            field(R.id.nameInput, "색상 복원 루틴")
            onView(withId(R.id.colorButton)).perform(click())
            shot("color-draft"); scenario.recreate()
            assertTrue("Color picker must remain open", device.wait(Until.hasObject(By.descStartsWith("Color 5")), 3000))
            device.findObject(By.descStartsWith("Color 5")).click()
            assertNotEquals(11, save().color.paletteIndex)
        }
    }

    @Test fun timePickerSurvivesRecreationAndFinishes() {
        create().use { scenario ->
            field(R.id.nameInput, "알림 시각 복원 루틴")
            onView(withId(R.id.reminderTimePicker)).perform(scrollTo(), click())
            shot("time-draft"); scenario.recreate()
            onView(withId(R.id.done_button)).perform(click())
            assertEquals(8, save().reminder!!.hour)
        }
    }

    @Test fun weekdayDraftSurvivesRecreationAndFinishes() {
        create().use { scenario ->
            field(R.id.nameInput, "알림 요일 복원 루틴")
            onView(withId(R.id.reminderTimePicker)).perform(scrollTo(), click())
            onView(withId(R.id.done_button)).perform(click())
            onView(withId(R.id.reminderDatePicker)).perform(scrollTo(), click())
            onView(withText("토요일")).perform(click())
            shot("weekday-draft"); scenario.recreate()
            onView(withText("토요일")).check(matches(isDisplayed()))
            onView(withId(android.R.id.button1)).perform(click())
            assertEquals(126, save().reminder!!.days.toInteger())
        }
    }

    @Test fun correctedNameClearsItsValidationError() {
        create().use {
            onView(withId(R.id.buttonSave)).perform(click())
            onView(withId(R.id.nameInput)).check { view, _ -> assertNotNull((view as EditText).error) }
            shot("blank-name-error")
            field(R.id.nameInput, "올바르게 입력한 이름")
            onView(withId(R.id.nameInput)).check { view, _ -> assertNull("Corrected input must clear stale error", (view as EditText).error) }
            save()
        }
    }

    @Test fun commaLocaleGoalCreatesWithoutLosingPrecision() {
        instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("de-DE")) }
        lateinit var habit: Habit
        create(HabitType.NUMERICAL).use {
            field(R.id.nameInput, "수치 목표 정밀도")
            field(R.id.unitInput, "kg")
            field(R.id.targetInput, "70,125")
            onView(withId(R.id.targetInput)).check(matches(withText("70,125")))
            shot("numeric-comma")
            habit = save()
        }
        assertEquals(70.125, habit.targetValue, 0.0)
        edit(habit).use { onView(withId(R.id.targetInput)).perform(scrollTo()).check(matches(withText("70,125"))); device.pressBack() }
    }

    @Test fun compactDarkKoreanImeValidationIsReachable() {
        val font = device.executeShellCommand("settings get system font_scale").trim()
        val density = Regex("Override density: (\\d+)").find(device.executeShellCommand("wm density"))?.groupValues?.get(1)
        try {
            instrumentation.runOnMainSync { app.preferences.theme = ThemeSwitcher.THEME_DARK }
            device.executeShellCommand("wm density 540"); device.executeShellCommand("settings put system font_scale 1.3")
            create().use {
                shot("compact-empty")
                onView(withId(R.id.notesInput)).perform(scrollTo(), click(), replaceText((1..12).joinToString("\n") { "긴 한국어 설명의 $it 번째 줄입니다." }))
                shot("compact-notes-ime")
                onView(withId(R.id.buttonSave)).perform(click())
                onView(withId(R.id.nameInput)).check(matches(isDisplayed()))
                onView(withId(R.id.nameInput)).check { view, _ -> assertNotNull((view as EditText).error); assertTrue(view.hasFocus()) }
                shot("compact-name-error-ime")
                closeSoftKeyboard()
                for (id in listOf(R.id.nameInput, R.id.colorButton, R.id.boolean_frequency_picker, R.id.reminderTimePicker, R.id.buttonSave)) {
                    if (id != R.id.buttonSave) onView(withId(id)).perform(scrollTo())
                    onView(withId(id)).check { view, error ->
                        if (error != null) throw error
                        val d = view.resources.displayMetrics.density
                        val bounds = Rect(); val shown = view.getGlobalVisibleRect(bounds)
                        assertTrue("${view.resources.getResourceEntryName(id)}48dp/full visible", view.width / d >= 48 && view.height / d >= 48 && shown && bounds.width() == view.width && bounds.height() == view.height)
                    }
                }
            }
        } finally {
            device.executeShellCommand(if (density == null) "wm density reset" else "wm density $density")
            device.executeShellCommand("settings put system font_scale ${font.toFloatOrNull() ?: 1.0f}")
        }
    }

    @Test fun deletedTargetRecreationClosesWithoutWritingAnotherRoutine() {
        val habit = seed()
        edit(habit).use { scenario ->
            app.habitList.remove(habit)
            scenario.recreate()
            assertEquals(Lifecycle.State.DESTROYED, scenario.state)
        }
        assertEquals(baseline, rows())
    }
}
