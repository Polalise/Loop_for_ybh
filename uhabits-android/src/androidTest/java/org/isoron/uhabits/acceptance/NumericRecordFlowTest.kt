/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.clearText
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.HistoryEditorDialog
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.show.ShowHabitActivity
import org.isoron.uhabits.activities.today.ShowcaseAreaCard
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLiteEntryList
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Real activity/command/SQLite path; only owned synthetic quality habits are removed. */
class NumericRecordFlowTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val owned = mutableListOf<Habit>()
    private var originalLocale = Locale.getDefault()
    private var originalSkip = false
    private var originalQuestions = false
    private var originalFirstRun = false
    private var guarded = false

    @Before fun setup() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(!PcSync.get(context).isConfigured)
        originalLocale = Locale.getDefault()
        originalSkip = app.preferences.isSkipEnabled
        originalQuestions = app.preferences.areQuestionMarksEnabled
        originalFirstRun = app.preferences.isFirstRun
        guarded = true
        Locale.setDefault(Locale.US)
        instrumentation.runOnMainSync {
            app.preferences.isFirstRun = false
            app.preferences.isSkipEnabled = true
            app.preferences.areQuestionMarksEnabled = true
        }
    }

    @After fun cleanup() {
        if (!guarded) return
        try {
            // A command callback precedes adapter/widget task completion. Drain before removing fixtures.
            drainTasks()
            owned.forEach { repo.assign(it.uuid!!, null); app.habitList.remove(it) }
        } finally {
            instrumentation.runOnMainSync {
                app.preferences.isFirstRun = originalFirstRun
                app.preferences.isSkipEnabled = originalSkip
                app.preferences.areQuestionMarksEnabled = originalQuestions
            }
            Locale.setDefault(originalLocale)
        }
    }

    private fun drainTasks() {
        val end = SystemClock.uptimeMillis() + 10000
        var active = 0
        do {
            instrumentation.runOnMainSync { active = app.taskRunner.activeTaskCount }
            if (active == 0) break
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        assertEquals("Background tasks must settle", 0, active)
    }

    private fun assertNoWrite(habit: Habit, action: () -> Unit) {
        val writes = AtomicInteger()
        val listener = object : CommandRunner.Listener {
            override fun onCommandFinished(command: Command) {
                if (command is CreateRepetitionCommand && command.habit.id == habit.id) writes.incrementAndGet()
            }
        }
        instrumentation.runOnMainSync { app.commandRunner.addListener(listener) }
        try {
            action()
            drainTasks()
            assertEquals("Invalid input must not write a repetition", 0, writes.get())
        } finally {
            instrumentation.runOnMainSync { app.commandRunner.removeListener(listener) }
        }
    }

    private fun assertInputError(collision: Boolean = false) {
        onView(withId(R.id.numberError)).check { view, error ->
            if (error != null) throw error
            val field = view as android.widget.TextView
            val message = field.text.toString()
            val bounds = android.graphics.Rect()
            assertTrue("Validation text must be shown in full", field.getGlobalVisibleRect(bounds) && bounds.width() == field.width && bounds.height() == field.height)
            assertTrue("Validation text must wrap without truncation", field.layout != null && (0 until field.lineCount).all { field.layout.getEllipsisCount(it) == 0 })
            if (collision) {
                assertEquals(
                    context.getString(R.string.numeric_amount_unavailable_error) + " " +
                        context.getString(R.string.numeric_amount_skip_hint, context.getString(R.string.skip_day)),
                    message
                )
            } else {
                assertTrue(message, message.contains("2147483"))
            }
        }
        onView(withId(R.id.notes)).check { notes, missing ->
            if (missing != null) throw missing
            assertTrue("Notes must retain usable height", notes.height / notes.resources.displayMetrics.density >= 48)
        }
    }

    private fun seed(value: Int): Habit = app.modelFactory.buildHabit().apply {
        name = "수치 정밀도 검증"
        type = HabitType.NUMERICAL
        unit = "kg"
        targetValue = 100.0
        app.habitList.add(this)
        owned.add(this)
        originalEntries.add(Entry(getToday(), value, "기존 메모"))
        originalEntries.add(Entry(getToday().minus(1), 33333, "전날 보존"))
        recompute()
    }

    private fun open(habit: Habit, locale: Locale? = null) = ActivityScenario.launch<ListHabitsActivity>(
        Intent(context, ListHabitsActivity::class.java).apply {
            if (locale == null) {
                action = ListHabitsActivity.ACTION_EDIT
                putExtra("habit", habit.id!!)
                putExtra("timestamp", getToday().unixTime)
            }
        }
    ).also { scenario ->
        if (locale != null) {
            scenario.onActivity { activity ->
                // Activity resource setup resets Java's default locale. Configure it on the resumed owner.
                Locale.setDefault(locale)
                activity.component.listHabitsBehavior.onEdit(habit, getToday(), 0f, 0f)
            }
        }
        closeSoftKeyboard()
    }

    private fun withRecordOpenedFromIntent(habit: Habit, checkRecord: () -> Unit) {
        // ListHabitsActivity consumes this intent before ActivityScenario can match it.
        val activity = instrumentation.startActivitySync(Intent(context, ListHabitsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            action = ListHabitsActivity.ACTION_EDIT
            putExtra("habit", habit.id!!)
            putExtra("timestamp", getToday().unixTime)
        })
        try {
            closeSoftKeyboard()
            checkRecord()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun awaitWrite(habit: Habit, action: () -> Unit) {
        val completed = CountDownLatch(1)
        val trace = File(context.getExternalFilesDir(null), "number-write-${habit.uuid}.jsonl")
        fun record(stage: String, command: CreateRepetitionCommand? = null) {
            synchronized(trace) {
                trace.appendText(
                    JSONObject().put("stage", stage).put("habitUuid", habit.uuid)
                        .put("day", getToday().daysSince2000).put("uptimeMs", SystemClock.uptimeMillis())
                        .put("commandValue", command?.value).put("commandNotes", command?.notes).toString() + "\n"
                )
            }
        }
        val listener = object : CommandRunner.Listener {
            override fun onCommandFinished(command: Command) {
                if (command is CreateRepetitionCommand && command.habit.id == habit.id && command.date == getToday()) {
                    record("command_finished", command)
                    completed.countDown()
                }
            }
        }
        instrumentation.runOnMainSync { app.commandRunner.addListener(listener) }
        try {
            record("action_start")
            action()
            record("action_returned")
            assertTrue("Actual record command must finish", completed.await(10, TimeUnit.SECONDS))
            record("command_observed")
        } finally {
            record("listener_cleanup")
            instrumentation.runOnMainSync { app.commandRunner.removeListener(listener) }
        }
    }

    private fun assertStored(habit: Habit, value: Int, notes: String = "기존 메모") {
        val rows = (habit.originalEntries as SQLiteEntryList).repository.findAllByHabitId(habit.id!!)
        val today = requireNotNull(rows.firstOrNull { it.timestamp == getToday().unixTime })
        assertEquals(value, today.value)
        assertEquals(notes, today.notes)
        val previous = requireNotNull(rows.firstOrNull { it.timestamp == getToday().minus(1).unixTime })
        assertEquals(33333, previous.value)
        assertEquals("전날 보존", previous.notes)
    }

    private fun capture(name: String, habit: Habit) {
        var text = ""
        var errorText: String? = null
        onView(withId(R.id.value)).check { view, error ->
            if (error != null) throw error
            text = (view as android.widget.TextView).text.toString()
        }
        onView(withId(R.id.numberError)).check { view, error ->
            if (error != null) throw error
            if (view.isShown) errorText = (view as android.widget.TextView).text.toString()
        }
        val directory = context.getExternalFilesDir(null)
        val rows = (habit.originalEntries as SQLiteEntryList).repository.findAllByHabitId(habit.id!!)
        val stored = requireNotNull(rows.firstOrNull { it.timestamp == getToday().unixTime })
        val previous = requireNotNull(rows.firstOrNull { it.timestamp == getToday().minus(1).unixTime })
        File(directory, "number-record-$name.json").writeText(
            JSONObject().put("field", text).put("stored", stored.value).put("storedNotes", stored.notes)
                .put("storage", "fresh SQLite query").put("previousDayValue", previous.value).put("previousDayNotes", previous.notes)
                .put("habitUuid", habit.uuid).put("day", getToday().daysSince2000).put("error", errorText)
                .put("locale", Locale.getDefault().toLanguageTag()).toString(2)
        )
        device.waitForIdle()
        assertTrue(device.takeScreenshot(File(directory, "number-record-$name.png")))
    }

    @Test fun unchangedSavePreservesThirdDecimalAndReopens() {
        val habit = seed(70125)
        withRecordOpenedFromIntent(habit) {
            capture("unchanged-before", habit)
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 70125)
        }
        withRecordOpenedFromIntent(habit) {
            onView(withId(R.id.value)).check(matches(withText("70.125")))
            onView(withId(R.id.notes)).check(matches(withText("기존 메모")))
            capture("unchanged-reopened", habit)
        }
    }

    @Test fun unchangedSmallValidAmountSurvives() {
        val habit = seed(5)
        open(habit).use {
            capture("small-before", habit)
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 5)
        }
    }

    private fun saveTinyRawValueUnchanged(raw: Int) {
        val habit = seed(raw)
        assertEquals(raw, habit.computedEntries.get(getToday()).value)
        assertStored(habit, raw)
        open(habit).use {
            capture("tiny-$raw-before", habit)
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, raw)
        }
    }

    @Test fun oneThousandthRemainsARealNumericRecord() = saveTinyRawValueUnchanged(1)

    @Test fun twoThousandthsRemainARealNumericRecord() = saveTinyRawValueUnchanged(2)

    @Test fun editSaveAndValueCancelPreserveOtherDayAndNotes() {
        val habit = seed(70125)
        open(habit).use {
            onView(withId(R.id.value)).perform(replaceText("71.375"))
            onView(withId(R.id.notes)).perform(replaceText("수정 메모"))
            closeSoftKeyboard()
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 71375, "수정 메모")
        }
        open(habit).use {
            onView(withId(R.id.value)).check(matches(withText("71.375")))
            onView(withId(R.id.notes)).check(matches(withText("수정 메모")))
            onView(withId(R.id.value)).perform(replaceText("88.125"))
            closeSoftKeyboard()
            device.pressBack()
            instrumentation.waitForIdleSync()
            assertStored(habit, 71375, "수정 메모")
        }
        open(habit).use { onView(withId(R.id.value)).check(matches(withText("71.375"))) }
    }

    @Test fun notesOnlyDismissalPreservesAmount() {
        val habit = seed(70125)
        open(habit).use {
            onView(withId(R.id.notes)).perform(replaceText("메모만 수정"))
            closeSoftKeyboard()
            awaitWrite(habit) { device.pressBack() }
            assertStored(habit, 70125, "메모만 수정")
        }
    }

    @Test fun explicitSkipAndUnknownWriteTheirReservedStates() {
        val habit = seed(70125)
        for ((button, value) in listOf(R.id.skipBtnNumber to Entry.SKIP, R.id.unknownBtnNumber to Entry.UNKNOWN)) {
            withRecordOpenedFromIntent(habit) {
                awaitWrite(habit) { onView(withId(button)).perform(click()) }
                assertStored(habit, value)
            }
        }
    }

    @Test fun invalidSeparatorPreservesOriginalAmountAndOtherDay() {
        val habit = seed(70125)
        open(habit).use { scenario ->
            onView(withId(R.id.value)).perform(replaceText("."))
            closeSoftKeyboard()
            assertNoWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertInputError()
            assertStored(habit, 70125)
            capture("invalid-error", habit)
            scenario.recreate()
            closeSoftKeyboard()
            assertInputError()
            assertStored(habit, 70125)
            capture("invalid-error-restored", habit)
            onView(withId(R.id.value)).perform(replaceText("71.375"))
            closeSoftKeyboard()
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 71375)
        }
    }

    private fun saveRepeatedSeparator(text: String, locale: Locale) {
        Locale.setDefault(locale)
        val habit = seed(70125)
        open(habit, if (locale == Locale.GERMANY) locale else null).use {
            onView(withId(R.id.value)).perform(clearText(), typeText(text)).check(matches(withText(text)))
            closeSoftKeyboard()
            assertNoWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertInputError()
            assertStored(habit, 70125)
            val corrected = if (locale == Locale.GERMANY) "71,375" else "71.375"
            onView(withId(R.id.value)).perform(clearText(), typeText(corrected)).check(matches(withText(corrected)))
            closeSoftKeyboard()
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 71375)
        }
    }

    @Test fun repeatedDecimalSeparatorCannotOverwriteDatabase() = saveRepeatedSeparator("1.2.3", Locale.US)

    @Test fun repeatedCommaSeparatorCannotOverwriteDatabase() = saveRepeatedSeparator("1,2,3", Locale.GERMANY)

    @Test fun maximumRawIntegerSurvivesSave() = saveTinyRawValueUnchanged(Int.MAX_VALUE)

    @Test fun typedSkipCollisionCannotTurnARecordIntoSkip() {
        for (text in listOf("0.003", "0.0026", "0.0034")) {
            val habit = seed(70125)
            withRecordOpenedFromIntent(habit) {
                val amount = onView(withId(R.id.value))
                amount.check(matches(withText("70.125")))
                amount.perform(clearText(), typeText(text)).check(matches(withText(text)))
                closeSoftKeyboard()
                assertNoWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
                assertInputError(true)
                amount.check(matches(withText(text)))
                assertStored(habit, 70125)
                capture("reserved-error-${text.replace('.', '_')}", habit)
                if (text == "0.0034") {
                    awaitWrite(habit) { onView(withId(R.id.skipBtnNumber)).perform(click()) }
                    assertStored(habit, Entry.SKIP)
                }
            }
        }
    }

    @Test fun tooLargeAmountCannotClampDatabase() {
        val habit = seed(70125)
        open(habit).use {
            onView(withId(R.id.value)).perform(replaceText("2147483.648"))
            closeSoftKeyboard()
            assertNoWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertInputError()
            assertStored(habit, 70125)
        }
    }

    @Test fun draftAndSaveSurviveRecreation() {
        val habit = seed(70125)
        open(habit).use { scenario ->
            onView(withId(R.id.value)).perform(replaceText("71.375"))
            onView(withId(R.id.notes)).perform(replaceText("재생성 메모"))
            closeSoftKeyboard()
            scenario.recreate()
            onView(withId(R.id.value)).check(matches(withText("71.375")))
            onView(withId(R.id.notes)).check(matches(withText("재생성 메모")))
            assertStored(habit, 70125)
            closeSoftKeyboard()
            capture("recreated-draft", habit)
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 71375, "재생성 메모")
        }
        open(habit).use { scenario ->
            capture("recreated-saved-reentry", habit)
            onView(withId(R.id.value)).perform(replaceText("88.125"))
            closeSoftKeyboard()
            scenario.recreate()
            onView(withId(R.id.value)).check(matches(withText("88.125")))
            closeSoftKeyboard()
            device.pressBack()
            instrumentation.waitForIdleSync()
            assertStored(habit, 71375, "재생성 메모")
        }
    }

    @Test fun destroyedRecordActivityUnsubscribesPreferences() {
        val habit = seed(70125)
        var screen: ListHabitsActivity? = null
        val listenersField = Preferences::class.java.getDeclaredField("listeners").apply { isAccessible = true }
        try {
            open(habit).use { scenario ->
                scenario.onActivity {
                    screen = it
                    assertTrue((listenersField.get(app.preferences) as List<*>).any { listener -> listener === it })
                }
            }
            instrumentation.runOnMainSync {
                val listeners = listenersField.get(app.preferences) as List<*>
                val retained = listeners.any { it === screen }
                File(context.getExternalFilesDir(null), "number-record-listener-lifecycle.json").writeText(
                    JSONObject().put("destroyed", screen!!.isDestroyed).put("retained", retained)
                        .put("recordActivityListeners", listeners.filterIsInstance<ListHabitsActivity>().size).toString(2)
                )
                assertFalse("Destroyed record activity must unsubscribe preferences", retained)
            }
        } finally {
            // After the assertion, clean the deliberately failing baseline so it cannot poison teardown.
            screen?.let { activity -> instrumentation.runOnMainSync { app.preferences.removeListener(activity) } }
        }
    }

    private fun descendants(view: android.view.View): List<android.view.View> = listOf(view) +
        if (view is android.view.ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    private fun openProjectFocus(scenario: ActivityScenario<TodayActivity>) {
        val end = SystemClock.uptimeMillis() + 10000
        var card: ShowcaseAreaCard? = null
        do {
            scenario.onActivity { activity ->
                if (activity.findViewById<android.view.View>(R.id.loop_startup) == null) {
                    card = descendants(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().firstOrNull { it.area == "project" }
                }
            }
            if (card != null) break
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        onView(org.hamcrest.Matchers.sameInstance(requireNotNull(card))).perform(scrollTo(), click())
        onView(withText("집중 시간 입력")).perform(scrollTo(), click())
        closeSoftKeyboard()
    }

    @Test fun todayProjectRestoresSameRecordAndCancelKeepsSavedAmount() {
        val habit = seed(70125)
        val neighbor = seed(80555)
        habit.name = "검증용 집중 시간"; habit.unit = "분"; app.habitList.update(habit)
        repo.ensureProjectCategory(); repo.assign(habit.uuid!!, "project")
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            openProjectFocus(scenario)
            onView(withId(R.id.value)).check(matches(withText("70.125")))
            onView(withId(R.id.value)).perform(replaceText("71.375"))
            onView(withId(R.id.notes)).perform(replaceText("프로젝트 복원 메모"))
            closeSoftKeyboard(); scenario.recreate()
            onView(withId(R.id.value)).check(matches(withText("71.375")))
            onView(withId(R.id.notes)).check(matches(withText("프로젝트 복원 메모")))
            assertStored(habit, 70125); assertStored(neighbor, 80555)
            closeSoftKeyboard(); capture("today-restored", habit)
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 71375, "프로젝트 복원 메모"); assertStored(neighbor, 80555)
            openProjectFocus(scenario)
            onView(withId(R.id.value)).check(matches(withText("71.375")))
            onView(withId(R.id.value)).perform(replaceText("88.125"))
            closeSoftKeyboard(); scenario.recreate()
            onView(withId(R.id.value)).check(matches(withText("88.125")))
            closeSoftKeyboard(); device.pressBack(); instrumentation.waitForIdleSync()
            assertStored(habit, 71375, "프로젝트 복원 메모"); assertStored(neighbor, 80555)
        }
    }

    private fun tapHistoryToday(scenario: ActivityScenario<ShowHabitActivity>) {
        val end = SystemClock.uptimeMillis() + 10000
        var point: Pair<Int, Int>? = null
        do {
            scenario.onActivity { activity ->
                val dialog = activity.supportFragmentManager.findFragmentByTag("historyEditor") as? HistoryEditorDialog
                val dataView = dialog?.takeIf { it.dialog?.isShowing == true }?.dataView
                val chart = dataView?.view as? org.isoron.uhabits.core.ui.views.HistoryChart
                if (chart != null && dataView != null) {
                    val size = chart.javaClass.getDeclaredField("squareSize").apply { isAccessible = true }.getDouble(chart)
                    if (size > 0) {
                        val left = chart.javaClass.getDeclaredField("topLeftDate").apply { isAccessible = true }.get(chart) as org.isoron.platform.time.LocalDate
                        val offset = getToday().daysSince2000 - left.daysSince2000
                        val location = IntArray(2); dataView.getLocationOnScreen(location)
                        val density = dataView.canvas.innerDensity
                        val x = location[0] + (chart.padding + (offset / 7 + 0.5) * size) * density
                        val y = location[1] + (chart.padding + (offset % 7 + 1.5) * size) * density
                        assertTrue(x >= location[0] && x < location[0] + dataView.width && y >= location[1] && y < location[1] + dataView.height)
                        point = x.toInt() to y.toInt()
                    }
                }
            }
            if (point != null) break
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        val target = requireNotNull(point) { "History chart did not render" }
        assertTrue(device.click(target.first, target.second))
        closeSoftKeyboard()
    }

    @Test fun historyDetailRestoresSameRecordAndCancelKeepsSavedAmount() {
        val habit = seed(70125)
        val neighbor = seed(80555)
        ActivityScenario.launch<ShowHabitActivity>(app.intentFactory.startShowHabitActivity(context, habit)).use { scenario ->
            onView(org.hamcrest.Matchers.allOf(withId(R.id.edit), isDescendantOfA(withId(R.id.historyCard)))).perform(scrollTo(), click())
            tapHistoryToday(scenario)
            onView(withId(R.id.value)).check(matches(withText("70.125")))
            onView(withId(R.id.value)).perform(replaceText("71.375"))
            onView(withId(R.id.notes)).perform(replaceText("상세 복원 메모"))
            closeSoftKeyboard(); scenario.recreate()
            onView(withId(R.id.value)).check(matches(withText("71.375")))
            onView(withId(R.id.notes)).check(matches(withText("상세 복원 메모")))
            assertStored(habit, 70125); assertStored(neighbor, 80555)
            closeSoftKeyboard(); capture("history-restored", habit)
            awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
            assertStored(habit, 71375, "상세 복원 메모"); assertStored(neighbor, 80555)
            tapHistoryToday(scenario)
            onView(withId(R.id.value)).check(matches(withText("71.375")))
            onView(withId(R.id.value)).perform(replaceText("88.125"))
            closeSoftKeyboard(); scenario.recreate()
            onView(withId(R.id.value)).check(matches(withText("88.125")))
            closeSoftKeyboard(); device.pressBack(); instrumentation.waitForIdleSync()
            assertStored(habit, 71375, "상세 복원 메모"); assertStored(neighbor, 80555)
        }
    }

    private fun awaitDisplayConfiguration(densityDpi: Int, fontScale: Float) {
        val deadline = SystemClock.uptimeMillis() + 10000
        do {
            var applied = false
            instrumentation.runOnMainSync {
                val configuration = context.resources.configuration
                applied = configuration.densityDpi == densityDpi &&
                    kotlin.math.abs(configuration.fontScale - fontScale) < 0.001f
            }
            if (applied) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Expected display configuration density=$densityDpi, fontScale=$fontScale")
    }

    @Test fun compactDarkLargeTypeKeepsValueAndActionsReadable() {
        val oldTheme = app.preferences.theme
        val oldFont = device.executeShellCommand("settings get system font_scale").trim().toFloatOrNull() ?: 1.0f
        val densityText = device.executeShellCommand("wm density")
        val oldDensity = Regex("Override density: (\\d+)").find(densityText)?.groupValues?.get(1)
        val expectedDensity = oldDensity?.toInt() ?: Regex("Physical density: (\\d+)").find(densityText)!!.groupValues[1].toInt()
        try {
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            device.executeShellCommand("wm density 540")
            device.executeShellCommand("settings put system font_scale 1.3")
            awaitDisplayConfiguration(540, 1.3f)
            val habit = seed(70125)
            withRecordOpenedFromIntent(habit) {
                val metrics = JSONObject()
                val failures = mutableListOf<String>()
                for (id in listOf(R.id.value, R.id.saveBtn, R.id.skipBtnNumber, R.id.unknownBtnNumber)) {
                    onView(withId(id)).check { view, error ->
                        if (error != null) throw error
                        val density = view.resources.displayMetrics.density
                        val visible = android.graphics.Rect()
                        val shown = view.getGlobalVisibleRect(visible)
                        val label = view.resources.getResourceEntryName(id)
                        metrics.put(
                            label,
                            JSONObject().put("widthDp", view.width / density).put("heightDp", view.height / density)
                                .put("visibleWidth", visible.width()).put("visibleHeight", visible.height()).put("width", view.width).put("height", view.height)
                        )
                        if (view.width / density < 48f || view.height / density < 48f) failures.add("$label must have48dp target")
                        if (!shown || visible.width() < view.width || visible.height() < view.height) failures.add("$label must be fully visible")
                        if (id == R.id.value) {
                            val configuration = view.resources.configuration
                            assertEquals(540, configuration.densityDpi)
                            assertEquals(1.3f, configuration.fontScale, 0.001f)
                            metrics.put("densityDpi", configuration.densityDpi).put("fontScale", configuration.fontScale)
                            val field = view as android.widget.TextView
                            val available = field.width - field.compoundPaddingLeft - field.compoundPaddingRight
                            if (field.paint.measureText(field.text.toString()) > available) failures.add("All three decimal places must fit")
                        }
                    }
                }
                File(context.getExternalFilesDir(null), "number-record-compact-metrics.json").writeText(metrics.toString(2))
                capture("compact-dark-large", habit)
                assertTrue(failures.joinToString("; "), failures.isEmpty())
                onView(withId(R.id.value)).perform(click(), replaceText("."))
                assertNoWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
                assertInputError()
                assertStored(habit, 70125)
                val imeEnd = SystemClock.uptimeMillis() + 5000
                var imeShown = false
                do {
                    imeShown = device.executeShellCommand("dumpsys input_method").contains("mInputShown=true")
                    if (imeShown) break
                    SystemClock.sleep(50)
                } while (SystemClock.uptimeMillis() < imeEnd)
                assertTrue("Real system keyboard must be open for the error capture", imeShown)
                capture("compact-dark-error", habit)
                val keyboardMetrics = JSONObject()
                val keyboardFailures = mutableListOf<String>()
                for (id in listOf(R.id.value, R.id.notes, R.id.saveBtn, R.id.numberError)) {
                    // The #015 surface fixes actions above the IME and scrolls its body at large type.
                    // Verify complete access to every field/error, rather than forcing all into one viewport.
                    if (id != R.id.saveBtn) onView(withId(id)).perform(scrollTo())
                    onView(withId(R.id.saveBtn)).check(matches(androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed()))
                    onView(withId(id)).check { view, error ->
                        if (error != null) throw error
                        val bounds = android.graphics.Rect()
                        val frame = android.graphics.Rect()
                        val location = IntArray(2)
                        view.getLocationOnScreen(location)
                        val screenBounds = android.graphics.Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
                        view.getWindowVisibleDisplayFrame(frame)
                        val visible = view.getGlobalVisibleRect(bounds)
                        val label = view.resources.getResourceEntryName(id)
                        keyboardMetrics.put(label, JSONObject().put("screenBounds", screenBounds.toShortString()).put("visibleFrame", frame.toShortString()).put("localVisibleBounds", bounds.toShortString()))
                        if (!visible || !frame.contains(screenBounds) || bounds.height() != view.height || bounds.width() != view.width) keyboardFailures.add("$label: screen=$screenBounds, frame=$frame, visible=$bounds")
                    }
                }
                File(context.getExternalFilesDir(null), "number-record-keyboard-metrics.json").writeText(keyboardMetrics.toString(2))
                assertTrue("Each field/error must be fully reachable with save fixed above keyboard: ${keyboardFailures.joinToString()}", keyboardFailures.isEmpty())
                onView(withId(R.id.value)).perform(scrollTo(), replaceText("70.125"))
                awaitWrite(habit) { onView(withId(R.id.saveBtn)).perform(click()) }
                assertStored(habit, 70125)
            }
        } finally {
            device.executeShellCommand(if (oldDensity == null) "wm density reset" else "wm density $oldDensity")
            device.executeShellCommand("settings put system font_scale $oldFont")
            app.preferences.theme = oldTheme
            awaitDisplayConfiguration(expectedDensity, oldFont)
        }
        // Reproduce the old mixed-profile ordering in the same instrumented process, once.
        unchangedSavePreservesThirdDecimalAndReopens()
    }
}
