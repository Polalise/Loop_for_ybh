/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.models

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.resetToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.junit.Test
import kotlin.test.assertEquals

class RoutineReportTest {
    @Test fun periodsUseMondayAndCalendarMonths() {
        val sunday = LocalDate(2026, 10, 25)
        assertEquals(ReportRange(LocalDate(2026, 10, 19), sunday), RoutineReport.range(ReportPeriod.WEEK, sunday, null))
        assertEquals(ReportRange(LocalDate(2024, 2, 1), LocalDate(2024, 2, 29)), RoutineReport.range(ReportPeriod.MONTH, LocalDate(2024, 2, 5), null))
        assertEquals(ReportRange(sunday.minus(20), sunday), RoutineReport.range(ReportPeriod.ALL, sunday, sunday.minus(20)))
    }

    @Test fun missingSkippedAndFutureNeverBecomeFailures() {
        val today = LocalDate(2026, 10, 26)
        val routine = ReportRoutine("id", "test", "exercise", false, listOf(
            ReportRecord(today.minus(1), true, false),
            ReportRecord(today, false, false),
            ReportRecord(today, false, true),
            ReportRecord(today.plus(1), true, false)
        ))
        val count = RoutineReport.count(listOf(routine), ReportRange(today.minus(7), today.plus(7)), today)
        assertEquals(ReportCount(1, 2, 1), count)
        assertEquals(50, count.percent)
        assertEquals(null, RoutineReport.count(listOf(routine), ReportRange(today.minus(7), today.minus(2)), today).percent)
    }

    @Test fun snapshotsPreserveRawRecordsAndNumericalGoalSemantics() = runTest {
        val today = LocalDate(2026, 10, 26)
        setToday(today)
        val db = TestDatabaseHelper.createEmptyDatabase()
        try {
            val factory = SQLModelFactory(db)
            val habit = factory.buildHabit().apply {
                name = "Numerical maximum"; type = HabitType.NUMERICAL
                targetType = NumericalHabitType.AT_MOST; targetValue = 10.0
                frequency = Frequency.DAILY; isArchived = true
            }
            factory.buildHabitList().add(habit)
            habit.originalEntries.add(Entry(today.minus(2), 0, "zero is a real record"))
            habit.originalEntries.add(Entry(today.minus(1), Entry.SKIP, "skip"))
            habit.originalEntries.add(Entry(today, Entry.UNKNOWN, "memo only"))
            habit.recompute()
            val snapshot = ReportRoutine.snapshot(habit, "life")
            assertEquals(true, snapshot.archived)
            assertEquals(2, snapshot.records.size)
            assertEquals(ReportCount(1, 1, 1), RoutineReport.count(listOf(snapshot), ReportRange(today.minus(6), today), today))
            assertEquals("memo only", habit.originalEntries.get(today).notes)
        } finally { db.close(); resetToday() }
    }

    @Test fun emptyAllTimeRangeHasNoFabricatedProgress() {
        val today = LocalDate(2026, 10, 26)
        assertEquals(ReportRange(today, today), RoutineReport.range(ReportPeriod.ALL, today, null))
        assertEquals(null, RoutineReport.count(emptyList(), ReportRange(today, today), today).percent)
    }
}
