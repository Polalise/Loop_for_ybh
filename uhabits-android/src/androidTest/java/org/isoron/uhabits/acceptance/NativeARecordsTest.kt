/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.isoron.uhabits.activities.habits.list.views.CheckmarkButtonView
import org.isoron.uhabits.activities.habits.list.views.CheckmarkPanelView
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.list.views.HabitCardView
import org.isoron.uhabits.activities.habits.show.ShowHabitActivity
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Disposable emulator only: verifies real day-cell hit targets, form persistence and IME-safe save. */
class NativeARecordsTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun await(check: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 10000
        while (!check() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(60)
        assertTrue("Persisted state did not settle", check())
    }
    private fun shot(name: String) {
        device.waitForIdle(); SystemClock.sleep(400)
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "a-records-$name.png")))
    }
    private fun dayCell(uuid: String?, index: Int) = object : org.hamcrest.TypeSafeMatcher<View>() {
        override fun describeTo(description: org.hamcrest.Description) { description.appendText("current attached day cell $index for $uuid") }
        override fun matchesSafely(view: View): Boolean {
            if (view !is CheckmarkButtonView) return false
            val panel = view.parent as? CheckmarkPanelView ?: return false
            var parent: android.view.ViewParent? = panel.parent
            while (parent != null && parent !is HabitCardView) parent = parent.parent
            return (parent as? HabitCardView)?.habit?.uuid == uuid && panel.buttons.getOrNull(index) === view
        }
    }
    @Before fun setup() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        app.habitList.removeAll(); app.preferences.isFirstRun = false
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT; app.preferences.isPureBlackEnabled = false
        app.preferences.isShortToggleEnabled = true
        device.executeShellCommand("settings put system font_scale 1.0")
        device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
    }
    @Test fun dayGridWritesTheTappedDatesAndPreservesBothNotes() {
        val habit = app.modelFactory.buildHabit().apply { name = "날짜 열 검증"; app.habitList.add(this) }
        habit.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "오늘 메모"))
        habit.originalEntries.add(Entry(getToday().minus(1), Entry.UNKNOWN, "어제 메모")); habit.recompute()
        // The incumbent list clears activity.intent on resume, so ActivityScenario cannot match its resumed intent.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(android.content.Intent(context, ListHabitsActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)) as ListHabitsActivity
        try {
            var row: HabitCardView? = null
            await { instrumentation.runOnMainSync { row = all(activity.findViewById(android.R.id.content)).filterIsInstance<HabitCardView>().firstOrNull { it.habit?.uuid == habit.uuid && it.checkmarkPanel.buttons.size >= 2 } }; row != null && activity.hasWindowFocus() }
            onView(dayCell(habit.uuid, 0)).perform(click())
            await { habit.originalEntries.get(getToday()).value == Entry.YES_MANUAL }
            onView(dayCell(habit.uuid, 1)).perform(click())
            await { habit.originalEntries.get(getToday().minus(1)).value == Entry.YES_MANUAL }
            assertEquals("오늘 메모", habit.originalEntries.get(getToday()).notes)
            assertEquals("어제 메모", habit.originalEntries.get(getToday().minus(1)).notes)
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday().minus(2)).value)
            shot("grid")
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }
    @Test fun numericalFormSavesWithKeyboardOpenAndCancelLeavesNoRecord() {
        val intent = app.intentFactory.startEditActivity(context, HabitType.NUMERICAL.value)
        ActivityScenario.launch<EditHabitActivity>(intent).use {
            shot("numeric-form")
            onView(withId(R.id.nameInput)).perform(scrollTo(), replaceText("섭취량 검증"), closeSoftKeyboard())
            onView(withId(R.id.unitInput)).perform(scrollTo(), replaceText("g"), closeSoftKeyboard())
            onView(withId(R.id.targetInput)).perform(scrollTo(), replaceText("100"), closeSoftKeyboard())
            onView(withId(R.id.notesInput)).perform(scrollTo(), click(), replaceText("입력 보존 검증"))
            onView(withId(R.id.buttonSave)).check(matches(isDisplayed()))
            shot("keyboard-save")
            onView(withId(R.id.buttonSave)).perform(click())
        }
        await { app.habitList.any { it.name == "섭취량 검증" } }
        val saved = app.habitList.first { it.name == "섭취량 검증" }
        assertEquals(HabitType.NUMERICAL, saved.type)
        assertEquals("g", saved.unit); assertEquals(100.0, saved.targetValue, 0.0)
        assertEquals("입력 보존 검증", saved.description)
        val count = app.habitList.count()
        ActivityScenario.launch<EditHabitActivity>(app.intentFactory.startEditActivity(context, HabitType.YES_NO.value)).use {
            onView(withId(R.id.nameInput)).perform(replaceText("취소할 루틴"))
            onView(withId(R.id.buttonCancel)).perform(click())
        }
        assertEquals(count, app.habitList.count())
        assertFalse(app.habitList.any { it.name == "취소할 루틴" })
    }
    @Test fun validationAndStatisticsKeepTheOriginalDescription() {
        ActivityScenario.launch<EditHabitActivity>(app.intentFactory.startEditActivity(context, HabitType.YES_NO.value)).use { scenario ->
            onView(withId(R.id.buttonSave)).perform(click())
            scenario.onActivity { activity -> assertTrue(activity.findViewById<View>(R.id.nameInput).parent.let { it as ViewGroup }.findViewWithTag<android.widget.TextView>("loop-a-field-error").let { it.visibility == View.VISIBLE && it.text.isNotBlank() }) }
            assertEquals(0, app.habitList.count())
            shot("boolean-validation")
            onView(withId(R.id.nameInput)).perform(scrollTo(), replaceText("원문 검증"), closeSoftKeyboard())
            onView(withId(R.id.notesInput)).perform(scrollTo(), replaceText("실제 저장한 설명을 그대로 보존합니다.\n긴 안내도 접거나 스크롤해 읽을 수 있어야 합니다."), closeSoftKeyboard())
            onView(withId(R.id.buttonSave)).perform(click())
        }
        await { app.habitList.any { it.name == "원문 검증" } }
        val habit = app.habitList.first { it.name == "원문 검증" }
        ActivityScenario.launch<ShowHabitActivity>(app.intentFactory.startShowHabitActivity(context, habit)).use {
            onView(withId(R.id.habitNotes)).check(matches(withText(habit.description)))
            shot("statistics")
            onView(withClassName(org.hamcrest.Matchers.endsWith("HistoryCardView"))).perform(scrollTo()).check(matches(isDisplayed()))
            shot("history")
        }
    }
    @Test fun completeSkipNoUnknownCycleAndMultiSelectionPreserveRecords() {
        val previousSkip = app.preferences.isSkipEnabled; val previousQuestions = app.preferences.areQuestionMarksEnabled
        app.preferences.isSkipEnabled = true; app.preferences.areQuestionMarksEnabled = true
        val habit = app.modelFactory.buildHabit().apply { name = "상태 전환 검증"; app.habitList.add(this) }
        val other = app.modelFactory.buildHabit().apply { name = "선택 보존 검증"; app.habitList.add(this) }
        habit.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "보존 메모")); habit.recompute()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(android.content.Intent(context, ListHabitsActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)) as ListHabitsActivity
        try {
            await { var found = false; instrumentation.runOnMainSync { found = all(activity.findViewById(android.R.id.content)).filterIsInstance<HabitCardView>().any { it.habit?.uuid == habit.uuid } }; found && activity.hasWindowFocus() }
            listOf(Entry.YES_MANUAL, Entry.SKIP, Entry.NO, Entry.UNKNOWN).forEach { expected ->
                onView(dayCell(habit.uuid, 0)).perform(click())
                await { habit.originalEntries.get(getToday()).value == expected }
                assertEquals("보존 메모", habit.originalEntries.get(getToday()).notes)
                shot("state-$expected")
            }
            val firstCard = onView(
                allOf(isAssignableFrom(HabitCardView::class.java), hasDescendant(withText(habit.name)))
            )
            val secondCard = onView(
                allOf(isAssignableFrom(HabitCardView::class.java), hasDescendant(withText(other.name)))
            )
            val selectionTitle = onView(
                allOf(
                    withId(androidx.appcompat.R.id.action_bar_title),
                    isDescendantOfA(withId(androidx.appcompat.R.id.action_mode_bar))
                )
            )

            onView(withText(habit.name)).perform(longClick())
            selectionTitle.check(
                matches(allOf(isDisplayed(), withText(activity.getString(R.string.loop_a_selection_count, 1))))
            )
            firstCard.check(matches(isSelected()))
            secondCard.check(matches(not(isSelected())))
            shot("selection-single")

            onView(withText(other.name)).perform(click())
            selectionTitle.check(
                matches(allOf(isDisplayed(), withText(activity.getString(R.string.loop_a_selection_count, 2))))
            )
            firstCard.check(matches(isSelected()))
            secondCard.check(matches(isSelected()))
            shot("selection-multiple")

            device.pressBack()
            firstCard.check(matches(not(isSelected())))
            secondCard.check(matches(not(isSelected())))
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
            assertEquals("보존 메모", habit.originalEntries.get(getToday()).notes)
            assertEquals(Entry.UNKNOWN, other.originalEntries.get(getToday()).value)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            app.preferences.isSkipEnabled = previousSkip; app.preferences.areQuestionMarksEnabled = previousQuestions
        }
    }

    @Test fun automaticDaysAndRecordedZeroRemainDistinctFromMissingValues() {
        val automatic = app.modelFactory.buildHabit().apply {
            name = "주기 자동 반영"; frequency = org.isoron.uhabits.core.models.Frequency(1, 3); app.habitList.add(this)
            originalEntries.add(Entry(getToday().minus(2), Entry.YES_MANUAL)); recompute()
        }
        val numeric = app.modelFactory.buildHabit().apply {
            name = "0과 미기록 구분"; type = HabitType.NUMERICAL; unit = "분"; targetValue = 60.0; app.habitList.add(this)
            originalEntries.add(Entry(getToday(), 0, "실제 0분")); originalEntries.add(Entry(getToday().minus(2), 42125)); recompute()
        }
        assertEquals(Entry.YES_AUTO, automatic.computedEntries.get(getToday()).value)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        for (dark in listOf(false, true)) {
            app.preferences.theme = if (dark) ThemeSwitcher.THEME_DARK else ThemeSwitcher.THEME_LIGHT
            val activity = instrumentation.startActivitySync(android.content.Intent(context, ListHabitsActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)) as ListHabitsActivity
            try {
                await { var found = false; instrumentation.runOnMainSync { found = all(activity.findViewById(android.R.id.content)).filterIsInstance<org.isoron.uhabits.activities.habits.list.views.NumberButtonView>().any { it.contentDescription?.contains("미기록") == true } }; found && activity.hasWindowFocus() }
                assertTrue(device.hasObject(androidx.test.uiautomator.By.descContains("0.0 분")))
                shot(if (dark) "semantic-dark" else "semantic-light")
                assertEquals(0, numeric.originalEntries.get(getToday()).value)
                assertEquals("실제 0분", numeric.originalEntries.get(getToday()).notes)
                assertEquals(Entry.UNKNOWN, numeric.originalEntries.get(getToday().minus(1)).value)
                assertEquals(Entry.UNKNOWN, automatic.originalEntries.get(getToday()).value)
            } finally { instrumentation.runOnMainSync { activity.finish() } }
        }
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
    }

}
