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
 * Loop Habit Tracker is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.io

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.ZipReader
import org.isoron.platform.io.parseCsvLine
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class HabitsCSVExporterLocaleTest : BaseUnitTest() {
    @Test
    fun scoresWithDecimalComma() = runTest {
        verifyScores(Locale.GERMANY, ',')
    }

    @Test
    fun scoresWithDecimalPoint() = runTest {
        verifyScores(Locale.US, '.')
    }

    private suspend fun verifyScores(locale: Locale, decimalSeparator: Char) {
        val today = LocalDate(2015, 1, 25)
        val yesterday = today.minus(1)
        val habitA = modelFactory.buildHabit().apply {
            name = "A"
            originalEntries.add(Entry(yesterday, Entry.YES_MANUAL))
            originalEntries.add(Entry(today, Entry.YES_MANUAL))
            recompute()
        }
        val habitB = modelFactory.buildHabit().apply {
            name = "B"
            originalEntries.add(Entry(yesterday, Entry.NO))
            originalEntries.add(Entry(today, Entry.YES_MANUAL))
            recompute()
        }
        habitList.add(habitA)
        habitList.add(habitB)

        val originalLocale = Locale.getDefault(Locale.Category.FORMAT)
        val bytes = try {
            Locale.setDefault(Locale.Category.FORMAT, locale)
            HabitsCSVExporter(habitList, listOf(habitB, habitA)).writeArchive()
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, originalLocale)
        }
        val files = ZipReader(bytes).entries().associate {
            it.name to it.content.trimEnd('\n').lines().map(::parseCsvLine)
        }
        val twoCompletions = "0${decimalSeparator}1011"
        val oneCompletion = "0${decimalSeparator}0519"
        val noCompletions = "0${decimalSeparator}0000"

        assertEquals(
            listOf(
                listOf("Date", "B", "A", ""),
                listOf("2015-01-25", oneCompletion, twoCompletions, ""),
                listOf("2015-01-24", noCompletions, oneCompletion, "")
            ),
            files.getValue("Scores.csv")
        )
        assertEquals(
            listOf(listOf("Date", "Score"), listOf("2015-01-25", twoCompletions), listOf("2015-01-24", oneCompletion)),
            files.getValue("001 A/Scores.csv")
        )
        assertEquals(
            listOf(listOf("Date", "Score"), listOf("2015-01-25", oneCompletion), listOf("2015-01-24", noCompletions)),
            files.getValue("002 B/Scores.csv")
        )
    }
}
