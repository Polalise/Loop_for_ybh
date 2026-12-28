package org.isoron.uhabits.core.ui.screens.habits.show.views

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.resetToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.ui.views.LightTheme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class TargetCardPresenterTest : BaseUnitTest() {
    @AfterTest
    fun tearDown() {
        resetToday()
    }

    @Test
    fun largeTotalsExcludeSkippedDaysWithoutSaturating() {
        val today = LocalDate(2025, 9, 26)
        setToday(today)
        val habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habit.originalEntries.add(Entry(today, 1_100_000_000))
        habit.originalEntries.add(Entry(today.minus(1), Entry.SKIP))
        habit.originalEntries.add(Entry(today.minus(2), 1_100_000_000))
        habit.recompute()

        val state = TargetCardPresenter.buildState(habit, firstWeekday = 2, theme = LightTheme())
        assertEquals(listOf(1_100_000.0, 2_200_000.0, 2_200_000.0, 2_200_000.0, 2_200_000.0), state.values)
    }

    @Test
    fun dailyGoalIsMetOnTheLastDayOfEachQuarter() {
        assertDailyProgress(LocalDate(2025, 3, 31), 90)
        assertDailyProgress(LocalDate(2024, 3, 31), 91)
        assertDailyProgress(LocalDate(2025, 6, 30), 91)
        assertDailyProgress(LocalDate(2025, 9, 30), 92)
        assertDailyProgress(LocalDate(2025, 12, 31), 92)
    }

    @Test
    fun thirdQuarterIsNotCompleteAfter91Days() {
        assertDailyProgress(LocalDate(2025, 9, 29), 92, daysRecorded = 91)
    }

    private fun assertDailyProgress(today: LocalDate, quarterDays: Int, daysRecorded: Int = quarterDays) {
        setToday(today)
        val habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habit.targetValue = 1.0
        repeat(daysRecorded) { habit.originalEntries.add(Entry(today.minus(it), 1000)) }
        habit.recompute()

        val state = TargetCardPresenter.buildState(habit, firstWeekday = 2, theme = LightTheme())
        assertEquals(listOf(1, 7, 30, 91, 365), state.intervals)
        assertEquals(daysRecorded.toDouble(), state.values[3], today.toString())
        assertEquals(quarterDays.toDouble(), state.targets[3], today.toString())
    }

    @Test
    fun skippedDayInJulyReducesQuarterTargetButNotSeptemberTargets() {
        setToday(LocalDate(2025, 9, 30))
        val habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habit.targetValue = 2.0
        habit.originalEntries.add(Entry(LocalDate(2025, 7, 1), Entry.SKIP))
        habit.recompute()

        val state = TargetCardPresenter.buildState(habit, firstWeekday = 2, theme = LightTheme())
        assertEquals(listOf(2.0, 14.0, 60.0, 182.0, 728.0), state.targets)
        assertEquals(0.0, state.values[3])
    }

    @Test
    fun weeklyAndMonthlyGoalsStillUseThirteenWeeksAndThreeMonths() {
        setToday(LocalDate(2025, 3, 31))
        val habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habit.targetValue = 2.0
        habit.frequency = Frequency.WEEKLY
        val weekly = TargetCardPresenter.buildState(habit, firstWeekday = 2, theme = LightTheme())
        assertEquals(listOf(2.0, 8.0, 26.0, 104.0), weekly.targets)

        habit.frequency = Frequency(1, 30)
        val monthly = TargetCardPresenter.buildState(habit, firstWeekday = 2, theme = LightTheme())
        assertEquals(listOf(2.0, 6.0, 24.0), monthly.targets)
    }
}
