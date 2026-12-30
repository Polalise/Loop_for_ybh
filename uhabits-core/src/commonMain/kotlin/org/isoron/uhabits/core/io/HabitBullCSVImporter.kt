/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.io

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.parseCsvRecords
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.daysInMonth
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.ModelFactory

/**
 * Class that imports data from HabitBull CSV files.
 */
@Inject
class HabitBullCSVImporter(
    private val habitList: HabitList,
    private val modelFactory: ModelFactory,
    logging: Logging
) : AbstractImporter() {

    private val logger = logging.getLogger("HabitBullCSVImporter")
    private val header = listOf("HabitName", "HabitDescription", "HabitCategory", "CalendarDate", "Value", "CommentText")

    private class Row(val description: String, val date: LocalDate, val value: Int, val notes: String)

    private suspend fun readCsv(file: UserFile): String {
        val text = file.readText()
        var start = if (text.startsWith('\uFEFF')) 1 else 0
        // Skip only whole blank lines, preserving spaces in the first habit name.
        for (i in start until text.length) {
            if (!text[i].isWhitespace()) break
            if (text[i] == '\r' || text[i] == '\n') start = i + 1
        }
        return text.substring(start)
    }

    private fun isHeader(cols: List<String>) = cols.take(header.size) == header

    override suspend fun canHandle(file: UserFile): Boolean {
        return try {
            val first = parseCsvRecords(readCsv(file)).firstOrNull() ?: return false
            isHeader(first)
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun importHabitsFromFile(file: UserFile) {
        val rowsByName = mutableMapOf<String, MutableMap<LocalDate, Row>>()
        for ((index, cols) in parseCsvRecords(readCsv(file)).withIndex()) {
            if (index == 0 && isHeader(cols)) continue
            if (cols.size < 6) continue
            val name = cols[0]
            require(name.isNotBlank()) { "Habit name must not be blank" }
            val row = Row(cols[1], parseDate(cols[3]), parseInt(cols[4]), cols[5])
            val rowsByDate = rowsByName.getOrPut(name) { mutableMapOf() }
            val first = rowsByDate.getOrPut(row.date) { row }
            require(first.value == row.value && first.notes == row.notes) {
                "Conflicting HabitBull entries at row ${index + 1}"
            }
        }

        for ((name, rowsByDate) in rowsByName) {
            val rows = rowsByDate.values
            val habit = modelFactory.buildHabit()
            habit.name = name
            habit.description = rows.first().description
            habit.frequency = Frequency.DAILY
            // A later value can establish that even the first 1 is a quantity.
            if (rows.any { it.value > 1 }) habit.type = HabitType.NUMERICAL
            habitList.add(habit)
            logger.info("Creating habit: $name")

            for (row in rows) {
                val value = when {
                    !habit.isNumerical && row.value == 0 -> Entry.NO
                    !habit.isNumerical && row.value == 1 -> Entry.YES_MANUAL
                    else -> row.value * 1000
                }
                habit.originalEntries.add(Entry(row.date, value, row.notes))
            }
            habit.recompute()
        }
    }

    private fun parseDate(rawValue: String): LocalDate {
        fun checkedDate(year: Int, month: Int, day: Int): LocalDate {
            require(year in 1..9999 && month in 1..12 && day in 1..daysInMonth(year, month)) {
                "Invalid date: $rawValue"
            }
            return LocalDate(year, month, day)
        }

        if (rawValue.contains("-")) {
            val parts = rawValue.split("-")
            require(parts.size == 3) { "Invalid date: $rawValue" }
            return checkedDate(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
        }
        if (rawValue.contains("/")) {
            val parts = rawValue.split("/")
            require(parts.size == 3) { "Invalid date: $rawValue" }
            return checkedDate(parts[2].toInt(), parts[0].toInt(), parts[1].toInt())
        }
        throw Exception("Unrecognized date format: $rawValue")
    }

    private fun parseInt(rawValue: String): Int {
        val value = rawValue.toIntOrNull()
        if (value == null) {
            val digits = if (rawValue.startsWith('+') || rawValue.startsWith('-')) rawValue.drop(1) else rawValue
            require(digits.isEmpty() || !digits.all { it.isDigit() }) { "Value out of range: $rawValue" }
            logger.error("Could not parse int: $rawValue. Replacing by zero.")
            return 0
        }
        require(value in 0..Int.MAX_VALUE / 1000) { "Value out of range: $rawValue" }
        return value
    }
}
