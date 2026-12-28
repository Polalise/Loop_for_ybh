/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlannedRateTest {
    private val monday = LocalDate(2026, 10, 12)
    private val sunday = monday.plus(6)
    private val routine = setOf("a")
    private val schedule = mapOf(monday to routine, monday.plus(2) to routine, monday.plus(4) to routine)

    @Test fun weeklyRateExcludesMakeupWithoutChangingCompletions() {
        val done = mutableMapOf(monday.plus(2) to routine, monday.plus(4) to routine)
        val original = PlannedRate(schedule, done).compare(PlannedPeriod.WEEK, sunday, sunday)
        assertEquals(ReportRange(monday, sunday), original.current.range)
        assertEquals(PlannedCount(2, 3), original.current.count)
        assertEquals(67, original.current.count.percent)
        assertNull(original.previous.count.percent)

        done[monday.plus(1)] = routine
        assertEquals(original, PlannedRate(schedule, done).compare(PlannedPeriod.WEEK, monday, sunday))
        assertEquals(routine, done[monday.plus(1)])
    }

    @Test fun todayIsInclusiveAndFuturePlansAndCompletionsAreIgnored() {
        val today = monday.plus(2)
        val rate = PlannedRate(schedule, mapOf(today to routine, monday.plus(4) to routine))
        assertEquals(PlannedCount(1, 2), rate.compare(PlannedPeriod.WEEK, sunday, today).current.count)
        assertEquals(0, rate.count(ReportRange(monday, monday), today).percent)
        assertNull(rate.compare(PlannedPeriod.WEEK, sunday, monday.minus(1)).current.count.percent)
    }

    @Test fun uniqueDateAndUuidPairsArePooledBeforeRounding() {
        val planned = mapOf(monday to setOf("a", "a", "b"), sunday to routine)
        val done = mapOf(monday to setOf("a", "a", "c"), sunday to routine)
        val result = PlannedRate(planned, done).count(ReportRange(monday, sunday), sunday)
        assertEquals(PlannedCount(2, 3), result)
        assertEquals(67, result.percent)
        assertEquals(13, PlannedCount(1, 8).percent)
    }

    @Test fun previousMonthIncludesLeapDay() {
        val leap = LocalDate(2024, 2, 29)
        val march = leap.plus(1)
        val rate = PlannedRate(mapOf(leap to routine, march to routine), mapOf(leap to routine))
        val comparison = rate.compare(PlannedPeriod.MONTH, march, march)
        assertEquals(ReportRange(LocalDate(2024, 2, 1), leap), comparison.previous.range)
        assertEquals(100, comparison.previous.count.percent)
        assertEquals(ReportRange(march, LocalDate(2024, 3, 31)), comparison.current.range)
        assertEquals(0, comparison.current.count.percent)
    }

    @Test fun newYearSeparatesQuartersButBelongsToOneMondayWeek() {
        val jan = LocalDate(2025, 1, 1)
        val dec = jan.minus(1)
        val rate = PlannedRate(mapOf(dec to routine, jan to routine, jan.minus(3) to routine), mapOf(dec to routine))
        val quarter = rate.compare(PlannedPeriod.QUARTER, jan, jan)
        assertEquals(ReportRange(LocalDate(2024, 10, 1), dec), quarter.previous.range)
        assertEquals(PlannedCount(1, 2), quarter.previous.count)
        assertEquals(ReportRange(jan, LocalDate(2025, 3, 31)), quarter.current.range)
        assertEquals(PlannedCount(0, 1), quarter.current.count)

        val week = rate.compare(PlannedPeriod.WEEK, jan, jan)
        assertEquals(ReportRange(jan.minus(2), jan.plus(4)), week.current.range)
        assertEquals(PlannedCount(1, 2), week.current.count)
        assertEquals(PlannedCount(0, 1), week.previous.count)
    }
}
