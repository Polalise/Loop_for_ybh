/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate

/** Immutable, read-only snapshots. UNKNOWN/automatic entries never become failures. */
data class ReportRecord(val date: LocalDate, val completed: Boolean, val skipped: Boolean)

data class ReportRoutine(
    val uuid: String,
    val name: String,
    val category: String?,
    val archived: Boolean,
    val records: List<ReportRecord>
) {
    companion object {
        fun snapshot(habit: Habit, category: String?) = ReportRoutine(
            habit.uuid!!, habit.name, category, habit.isArchived,
            habit.originalEntries.getKnown().mapNotNull { entry ->
                when (entry.value) {
                    Entry.UNKNOWN -> null
                    Entry.SKIP -> ReportRecord(entry.date, false, true)
                    else -> if (!habit.isNumerical && entry.value != Entry.YES_MANUAL && entry.value != Entry.NO) null
                    else ReportRecord(entry.date, if (habit.isNumerical) habit.isCompletedOn(entry.date) else entry.value == Entry.YES_MANUAL, false)
                }
            }
        )
    }
}

data class ReportCount(val completed: Int = 0, val recorded: Int = 0, val skipped: Int = 0) {
    val percent: Int? get() = if (recorded == 0) null else (100L * completed / recorded).toInt()
}

data class ReportRange(val start: LocalDate, val end: LocalDate)

enum class ReportPeriod { WEEK, MONTH, ALL }

object RoutineReport {
    fun range(period: ReportPeriod, anchor: LocalDate, earliest: LocalDate?): ReportRange = when (period) {
        ReportPeriod.WEEK -> anchor.minus((anchor.dayOfWeek.daysSinceSunday + 6) % 7).let { ReportRange(it, it.plus(6)) }
        ReportPeriod.MONTH -> LocalDate(anchor.year, anchor.month, 1).let { ReportRange(it, it.plus(it.monthLength - 1)) }
        ReportPeriod.ALL -> ReportRange(minOf(earliest ?: anchor, anchor), anchor)
    }

    fun count(routines: List<ReportRoutine>, range: ReportRange, today: LocalDate): ReportCount {
        var completed = 0; var recorded = 0; var skipped = 0
        routines.forEach { routine -> routine.records.forEach { entry ->
            if (entry.date >= range.start && entry.date <= range.end && entry.date <= today) {
                if (entry.skipped) skipped++ else { recorded++; if (entry.completed) completed++ }
            }
        } }
        return ReportCount(completed, recorded, skipped)
    }
}
