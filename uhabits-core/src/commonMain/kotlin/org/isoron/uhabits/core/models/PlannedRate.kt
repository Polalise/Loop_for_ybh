/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate

enum class PlannedPeriod { WEEK, MONTH, QUARTER }

data class PlannedCount(val completed: Int, val planned: Int) {
    val percent: Int?
        get() = if (planned == 0) null else ((100L * completed + planned / 2) / planned).toInt()
}

data class PlannedResult(val range: ReportRange, val count: PlannedCount)

data class PlannedComparison(val current: PlannedResult, val previous: PlannedResult)

/** Each set contains routine UUIDs for one local date. Only same-day matches count. */
class PlannedRate(
    private val planned: Map<LocalDate, Set<String>>,
    private val completed: Map<LocalDate, Set<String>>
) {
    fun count(range: ReportRange, today: LocalDate): PlannedCount {
        var total = 0
        var matches = 0
        for ((date, ids) in planned) {
            if (date < range.start || date > range.end || date > today) continue
            total += ids.size
            val done = completed[date] ?: continue
            matches += ids.count { it in done }
        }
        return PlannedCount(matches, total)
    }

    /** Ranges span full calendar periods. Both counts stop at today. */
    fun compare(period: PlannedPeriod, anchor: LocalDate, today: LocalDate): PlannedComparison {
        fun result(date: LocalDate): PlannedResult {
            val range = when (period) {
                PlannedPeriod.WEEK -> RoutineReport.range(ReportPeriod.WEEK, date, null)
                PlannedPeriod.MONTH -> RoutineReport.range(ReportPeriod.MONTH, date, null)
                PlannedPeriod.QUARTER -> {
                    val start = date.startOfQuarter()
                    val lastMonth = LocalDate(start.year, start.month + 2, 1)
                    ReportRange(start, lastMonth.plus(lastMonth.monthLength - 1))
                }
            }
            return PlannedResult(range, count(range, today))
        }

        val current = result(anchor)
        return PlannedComparison(current, result(current.range.start.minus(1)))
    }
}
