/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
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
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.io.query
import org.isoron.platform.io.querySingle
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
import org.isoron.uhabits.utils.requestFocusWithKeyboard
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
import java.util.concurrent.atomic.AtomicInteger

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
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(!PcSync.get(context).isConfigured)
        oldTheme = app.preferences.theme
        oldLocales = AppCompatDelegate.getApplicationLocales()
        guarded = true
        if (!testName.methodName.startsWith("deleted") && !testName.methodName.startsWith("invalid")) {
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
                repo.assign(uuid, null)
                app.habitList.getByUUID(uuid)?.let { app.habitList.remove(it) }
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
    private fun text(scenario: ActivityScenario<EditHabitActivity>, id: Int): String {
        var result = ""
        scenario.onActivity { result = it.getString(id) }
        return result
    }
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

    private fun assertNoHabitWrite(action: () -> Unit) {
        val writes = AtomicInteger()
        val before = rows()
        val listener = object : CommandRunner.Listener {
            override fun onCommandFinished(command: Command) {
                if (command is CreateHabitCommand || command is EditHabitCommand) writes.incrementAndGet()
            }
        }
        instrumentation.runOnMainSync { app.commandRunner.addListener(listener) }
        try {
            action()
            instrumentation.waitForIdleSync()
            val end = SystemClock.uptimeMillis() + 10000
            var active = 0
            do {
                instrumentation.runOnMainSync { active = app.taskRunner.activeTaskCount }
                if (active == 0) break
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < end)
            assertEquals(0, active)
            assertEquals("Invalid input must not dispatch a habit write", 0, writes.get())
            assertEquals(before, rows())
        } finally { instrumentation.runOnMainSync { app.commandRunner.removeListener(listener) } }
    }

    private fun keyboardTop(scenario: ActivityScenario<EditHabitActivity>, id: Int): Int {
        scenario.onActivity { activity ->
            val input = activity.findViewById<EditText>(id)
            input.requestFocusWithKeyboard()
        }
        val imePackage = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).substringBefore('/')
        assertTrue("Actual native keyboard panel must be visible", device.wait(Until.hasObject(By.pkg(imePackage)), 5000))
        scenario.onActivity { activity ->
            val input = activity.findViewById<EditText>(id)
            input.setSelection(input.text.length)
        }
        instrumentation.waitForIdleSync()
        return device.findObject(By.pkg(imePackage)).visibleBounds.top.also { assertTrue(it > 0) }
    }

    private fun assertAboveKeyboard(id: Int, top: Int) {
        onView(withId(id)).check { view, error ->
            if (error != null) throw error
            val location = IntArray(2); view.getLocationOnScreen(location)
            val visible = Rect()
            assertTrue("${view.resources.getResourceEntryName(id)} must be fully above real keyboard", view.getGlobalVisibleRect(visible) && visible.height() == view.height && visible.width() == view.width && location[1] + view.height <= top)
        }
    }

    private fun recordKeyboard(scenario: ActivityScenario<EditHabitActivity>, label: String, top: Int, focused: Int) {
        val metrics = JSONObject().put("actualKeyboardTop", top).put("field", context.resources.getResourceEntryName(focused))
        scenario.onActivity { activity ->
            val input = activity.findViewById<EditText>(focused)
            val location = IntArray(2); input.getLocationOnScreen(location)
            val cursor = location[1] + input.totalPaddingTop + input.layout.getLineBottom(input.layout.getLineForOffset(input.selectionEnd)) - input.scrollY
            assertTrue("Editing cursor must be above the actual keyboard", cursor <= top)
            metrics.put("cursorBottom", cursor).put("value", input.text.toString())
            for (id in listOf(focused, R.id.buttonSave)) {
                val view = activity.findViewById<View>(id)
                view.getLocationOnScreen(location)
                metrics.put(activity.resources.getResourceEntryName(id), JSONObject().put("x", location[0]).put("y", location[1]).put("width", view.width).put("height", view.height))
            }
        }
        val stage = InstrumentationRegistry.getArguments().getString("capture_stage") ?: "before"
        File(context.getExternalFilesDir(null), "form-$stage-$label-keyboard.json").writeText(metrics.toString(2))
    }

    private fun awaitEditorExit(scenario: ActivityScenario<EditHabitActivity>, recreated: Boolean, action: () -> Unit) {
        lateinit var original: EditHabitActivity
        scenario.onActivity { original = it }
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val closed = CountDownLatch(1)
        val callback = ActivityLifecycleCallback { activity, stage ->
            if (activity is EditHabitActivity && stage == Stage.DESTROYED) {
                val matches = if (recreated) {
                    activity !== original && activity.intent.getLongExtra("habitId", -1) == original.intent.getLongExtra("habitId", -1)
                } else {
                    activity === original
                }
                if (matches) closed.countDown()
            }
        }
        instrumentation.runOnMainSync { monitor.addLifecycleCallback(callback) }
        try {
            action()
            assertTrue("The target editor must actually finish", closed.await(5, TimeUnit.SECONDS))
        } finally { instrumentation.runOnMainSync { monitor.removeLifecycleCallback(callback) } }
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
        assertEquals("저녁마다 작은 실천을 이어가는 건강한 한국어 루틴", habit.name)
        assertEquals("오늘 나를 위한 시간을 보냈나요?", habit.question)
        assertEquals("첫 줄의 설명\n둘째 줄의 설명도 보존해 주세요.", habit.description)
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
        edit(habit).use { scenario ->
            field(R.id.nameInput, "저장한 숫자 루틴")
            field(R.id.targetInput, "72.375")
            onView(withId(R.id.targetTypePicker)).perform(scrollTo(), click())
            onView(withText(text(scenario, R.string.target_type_at_most))).perform(click())
            onView(withId(R.id.numericalFrequencyPicker)).perform(scrollTo(), click())
            onView(withText(text(scenario, R.string.every_week))).perform(click())
            val saved = save()
            assertEquals(habit.uuid, saved.uuid); assertEquals(72.375, saved.targetValue, 0.0)
            assertEquals(NumericalHabitType.AT_MOST, saved.targetType); assertEquals(7, saved.frequency.denominator)
        }
        val entry = (habit.originalEntries as SQLiteEntryList).repository.findAllByHabitId(habit.id!!).single { it.timestamp == getToday().unixTime }
        assertEquals(70125, entry.value); assertEquals("원본 기록 메모", entry.notes)
        assertEquals("exercise", repo.categoryFor(habit.uuid!!))
        assertEquals("원본 질문", habit.question)
        assertEquals("저장된 원본 설명", habit.description)
        edit(habit).use {
            onView(withId(R.id.nameInput)).check(matches(withText("저장한 숫자 루틴")))
            onView(withId(R.id.targetInput)).perform(scrollTo()).check(matches(withText("72.375")))
            shot("numeric-edited-reentry")
            device.pressBack()
        }
    }

    @Test fun booleanEditSaveReentryAndBackKeepUuidRecordsAndCategory() {
        val habit = seed()
        edit(habit).use {
            field(R.id.nameInput, "실제로 수정하고 저장한 한국어 루틴")
            field(R.id.notesInput, "저장한 수정 설명")
            onView(withId(R.id.boolean_frequency_picker)).perform(scrollTo(), click())
            onView(withId(R.id.everyXDaysRadioButton)).perform(click())
            field(R.id.everyXDaysTextView, "2")
            onView(withId(android.R.id.button1)).perform(click())
            assertEquals(habit.uuid, save().uuid)
        }
        assertEquals("실제로 수정하고 저장한 한국어 루틴", habit.name)
        assertEquals(1, habit.frequency.numerator); assertEquals(2, habit.frequency.denominator)
        val entry = (habit.originalEntries as SQLiteEntryList).repository.findAllByHabitId(habit.id!!).single { it.timestamp == getToday().unixTime }
        assertEquals(Entry.YES_MANUAL, entry.value); assertEquals("원본 기록 메모", entry.notes)
        assertEquals("exercise", repo.categoryFor(habit.uuid!!))
        val savedRow = rows()[habit.uuid]
        edit(habit).use {
            onView(withId(R.id.nameInput)).check(matches(withText(habit.name)))
            onView(withId(R.id.notesInput)).perform(scrollTo()).check(matches(withText("저장한 수정 설명")))
            shot("boolean-edited-reentry")
            field(R.id.nameInput, "뒤로가기로 취소할 이름")
            device.pressBack()
        }
        assertEquals(savedRow, rows()[habit.uuid])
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
            field(R.id.targetInput, "70,12,5")
            onView(withId(R.id.targetInput)).check(matches(withText("70,12,5")))
            assertNoHabitWrite { onView(withId(R.id.buttonSave)).perform(click()) }
            onView(withId(R.id.targetInput)).check { view, _ -> assertNotNull((view as EditText).error) }
            shot("numeric-comma-error")
            field(R.id.targetInput, "70,125")
            onView(withId(R.id.targetInput)).check(matches(withText("70,125")))
            shot("numeric-comma")
            habit = save()
        }
        assertEquals(70.125, habit.targetValue, 0.0)
        assertEquals(70.125, database.querySingle("SELECT target_value FROM Habits WHERE uuid=?", habit.uuid!!) { it.getReal(0) }!!, 0.0)
        edit(habit).use {
            onView(withId(R.id.targetInput)).perform(scrollTo()).check(matches(withText("70,125")))
            field(R.id.targetInput, "0,003")
            assertEquals(habit.uuid, save().uuid)
        }
        assertEquals("Goal0.003 is valid and is not a record SKIP state", 0.003, habit.targetValue, 0.0)
    }

    @Test fun invalidNumericGoalsDoNotWriteAndCorrectionSaves() {
        val habit = seed(HabitType.NUMERICAL)
        edit(habit).use {
            for (target in listOf("", "-1", "NaN", "∞", "70.12.5")) {
                field(R.id.targetInput, target)
                onView(withId(R.id.targetInput)).check(matches(withText(target)))
                assertNoHabitWrite { onView(withId(R.id.buttonSave)).perform(click()) }
                onView(withId(R.id.targetInput)).check { view, _ -> assertNotNull((view as EditText).error) }
            }
            field(R.id.targetInput, "72.375")
            onView(withId(R.id.targetInput)).check { view, _ -> assertNull((view as EditText).error) }
            save()
        }
        assertEquals(72.375, database.querySingle("SELECT target_value FROM Habits WHERE uuid=?", habit.uuid!!) { it.getReal(0) }!!, 0.0)
    }

    @Test fun compactDarkKoreanImeValidationIsReachable() {
        val font = device.executeShellCommand("settings get system font_scale").trim()
        val density = Regex("Override density: (\\d+)").find(device.executeShellCommand("wm density"))?.groupValues?.get(1)
        try {
            instrumentation.runOnMainSync { app.preferences.theme = ThemeSwitcher.THEME_DARK }
            device.executeShellCommand("wm density 540"); device.executeShellCommand("settings put system font_scale 1.3")
            create().use { scenario ->
                shot("compact-empty")
                onView(withId(R.id.notesInput)).perform(scrollTo(), click(), replaceText((1..12).joinToString("\n") { "긴 한국어 설명의 $it 번째 줄입니다." }))
                var imeTop = keyboardTop(scenario, R.id.notesInput)
                assertAboveKeyboard(R.id.buttonSave, imeTop)
                recordKeyboard(scenario, "compact-notes", imeTop, R.id.notesInput)
                shot("compact-notes-ime")
                assertNoHabitWrite { onView(withId(R.id.buttonSave)).perform(click()) }
                onView(withId(R.id.nameInput)).check(matches(isDisplayed()))
                onView(withId(R.id.nameInput)).check { view, _ -> assertNotNull((view as EditText).error); assertTrue(view.hasFocus()) }
                imeTop = keyboardTop(scenario, R.id.nameInput)
                assertAboveKeyboard(R.id.nameInput, imeTop); assertAboveKeyboard(R.id.buttonSave, imeTop)
                recordKeyboard(scenario, "compact-error", imeTop, R.id.nameInput)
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
                field(R.id.nameInput, "작은 화면에서도 저장하는 한국어 루틴 이름")
                imeTop = keyboardTop(scenario, R.id.nameInput)
                assertAboveKeyboard(R.id.buttonSave, imeTop)
                val habit = save()
                assertTrue(habit.description.contains("12 번째 줄"))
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
            repo.assign(habit.uuid!!, null)
            // ActivityScenario.recreate waits for RESUMED; this missing target should finish.
            awaitEditorExit(scenario, recreated = true) { scenario.onActivity { it.recreate() } }
        }
        assertEquals(baseline, rows())
    }

    @Test fun invalidTypeEntryExitsWithoutChangingRoutines() {
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java).putExtra("habitType", 42)).use {
            assertEquals(Lifecycle.State.DESTROYED, it.state)
        }
        assertEquals(baseline, rows())
    }

    @Test fun deletedTargetSaveClosesWithoutWritingAnotherRoutine() {
        val habit = seed()
        edit(habit).use { scenario ->
            field(R.id.nameInput, "삭제 후 저장하지 않을 값")
            repo.assign(habit.uuid!!, null); app.habitList.remove(habit)
            awaitEditorExit(scenario, recreated = false) {
                assertNoHabitWrite { onView(withId(R.id.buttonSave)).perform(click()) }
            }
        }
        assertEquals(baseline, rows())
    }

    @Test fun invalidMissingIdEntryExitsWithoutChangingRoutines() {
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java).putExtra("habitId", Long.MAX_VALUE)).use {
            assertEquals(Lifecycle.State.DESTROYED, it.state)
        }
        assertEquals(baseline, rows())
    }

    @Test fun nativeEditableLabelsAndHintsExposeDistinctPurposeAndExamples() {
        fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
        val proof = JSONObject()
        for (type in listOf(HabitType.YES_NO, HabitType.NUMERICAL)) create(type).use { scenario ->
            scenario.onActivity {
                val labels = descendants(it.findViewById(android.R.id.content)).map { view -> view.labelFor }.toSet()
                val fields = listOf(R.id.nameInput, R.id.questionInput, R.id.notesInput) + if (type == HabitType.NUMERICAL) listOf(R.id.targetInput, R.id.unitInput) else emptyList()
                fields.forEach { id ->
                    val input = it.findViewById<EditText>(id)
                    assertTrue("Visible purpose label must be associated", id in labels)
                    assertTrue("Keep the distinct input example", !input.hint.isNullOrBlank())
                }
            }
            val fields = mapOf(R.id.nameInput to R.string.name, R.id.questionInput to R.string.question, R.id.notesInput to R.string.notes) +
                if (type == HabitType.NUMERICAL) mapOf(R.id.targetInput to R.string.target, R.id.unitInput to R.string.unit) else emptyMap()
            val nodes = JSONObject()
            for ((id, labelResource) in fields) {
                onView(withId(id)).perform(scrollTo())
                device.waitForIdle()
                val node = instrumentation.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByViewId("${context.packageName}:id/${context.resources.getResourceEntryName(id)}").single()
                val label = node.labeledBy?.text?.toString()
                val hint = node.hintText?.toString()
                assertEquals("Native accessibility label must identify purpose", text(scenario, labelResource), label)
                assertTrue("Native input example must be available", !hint.isNullOrBlank())
                assertNotEquals("Purpose and example must not duplicate the same words", label, hint)
                nodes.put(context.resources.getResourceEntryName(id), JSONObject().put("label", label).put("hint", hint).put("editable", node.isEditable))
            }
            proof.put(type.name, nodes)
            device.pressBack()
        }
        File(context.getExternalFilesDir(null), "form-native-accessibility-nodes.json").writeText(proof.toString(2))
    }
}
