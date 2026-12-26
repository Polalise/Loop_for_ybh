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

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.ZipReader
import org.isoron.platform.io.parseCsvLine
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HabitsCSVExporterTest : BaseUnitTest() {

    @BeforeTest
    override fun setUp() {
        super.setUp()
        habitList.add(fixtures.createShortHabit())
        habitList.add(fixtures.createEmptyHabit())
    }

    @Test
    fun testExportCSV() = runTest {
        val selected: MutableList<Habit> = mutableListOf()
        for (h in habitList) selected.add(h)
        val exporter = HabitsCSVExporter(habitList, selected)
        val bytes = exporter.writeArchive()
        assertTrue(bytes.isNotEmpty())

        val entries = ZipReader(bytes).entries()

        val filesToCheck = arrayOf(
            "001 Meditate/Checkmarks.csv",
            "001 Meditate/Scores.csv",
            "002 Wake up early/Checkmarks.csv",
            "002 Wake up early/Scores.csv",
            "Checkmarks.csv",
            "Habits.csv",
            "Scores.csv"
        )

        for (file in filesToCheck) {
            val entry = entries.find { it.name == file }
            assertNotNull(entry, "$file should exist in zip")
            val expected = fileOpener.openResourceFile("csv_export/$file").lines()
            assertEquals(expected, entry.content.trimEnd().lines(), "content mismatch for $file")
        }
    }

    @Test
    fun testArchivePreservesHangulAndRemovesUnsafeFolderCharacters() = runTest {
        val (first, second) = habitList.toList()
        second.name = "물마시기"
        first.name = " Walk/\\:*?\"<>| 1._- "

        val bytes = HabitsCSVExporter(habitList, listOf(second, first)).writeArchive()
        assertEquals(
            setOf(
                "001 물마시기/Checkmarks.csv", "001 물마시기/Scores.csv",
                "002 Walk 1._-/Checkmarks.csv", "002 Walk 1._-/Scores.csv"
            ),
            ZipReader(bytes).entries().map { it.name }.filter { '/' in it }.toSet()
        )
    }

    @Test
    fun testArchiveUsesSelectedHabitsForMetadataColumnsAndFolders() = runTest {
        val habits = modelFactory.buildHabitList()
        habits.primaryOrder = HabitList.Order.BY_NAME_DESC
        val habitA = modelFactory.buildHabit().apply {
            name = "Fixture A"
            question = "Question A"
            description = "Description A"
            originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "Note A"))
            recompute()
        }
        val habitB = modelFactory.buildHabit().apply {
            name = "Fixture B"
            question = "Question B"
            description = "Description B"
            originalEntries.add(Entry(getToday(), Entry.NO, "Note B"))
            recompute()
        }
        habits.add(habitB)
        habits.add(habitA)

        val detail = ZipReader(HabitsCSVExporter(habits, listOf(habitA)).writeArchive())
            .entries().associate { it.name to it.content.trimEnd('\n').lines().map(::parseCsvLine) }
        val full = ZipReader(HabitsCSVExporter(habits, habits.toList()).writeArchive())
            .entries().associate { it.name to it.content.trimEnd('\n').lines().map(::parseCsvLine) }

        val rootFiles = setOf("Habits.csv", "Scores.csv", "Checkmarks.csv")
        assertEquals(rootFiles + setOf("001 Fixture A/Scores.csv", "001 Fixture A/Checkmarks.csv"), detail.keys)
        assertEquals(
            rootFiles + setOf(
                "001 Fixture B/Scores.csv", "001 Fixture B/Checkmarks.csv",
                "002 Fixture A/Scores.csv", "002 Fixture A/Checkmarks.csv"
            ),
            full.keys
        )

        val metadataA = listOf("001", "Fixture A", "YES_NO", "Question A", "Description A")
        val metadataB = listOf("001", "Fixture B", "YES_NO", "Question B", "Description B")
        assertEquals(listOf(metadataA), detail.getValue("Habits.csv").drop(1).map { it.take(5) })
        assertEquals(
            listOf(metadataB, listOf("002") + metadataA.drop(1)),
            full.getValue("Habits.csv").drop(1).map { it.take(5) }
        )

        for (file in listOf("Scores.csv", "Checkmarks.csv")) {
            val detailHabitRow = detail.getValue("001 Fixture A/$file")[1]
            val fullHabitBRow = full.getValue("001 Fixture B/$file")[1]
            val fullHabitARow = full.getValue("002 Fixture A/$file")[1]
            assertEquals(detailHabitRow, fullHabitARow)
            assertEquals(
                listOf(listOf("Date", "Fixture A", ""), detailHabitRow.take(2) + ""),
                detail.getValue(file)
            )
            assertEquals(
                listOf(
                    listOf("Date", "Fixture B", "Fixture A", ""),
                    listOf(fullHabitARow.first(), fullHabitBRow[1], fullHabitARow[1], "")
                ),
                full.getValue(file)
            )
        }
        assertEquals(listOf("YES_MANUAL", "Note A"), detail.getValue("001 Fixture A/Checkmarks.csv")[1].drop(1))
        assertEquals(listOf("NO", "Note B"), full.getValue("001 Fixture B/Checkmarks.csv")[1].drop(1))
    }

    @Test
    fun testArchiveDistinguishesNumericalValuesFromCheckmarkStates() = runTest {
        val database = buildMemoryDatabase()
        try {
            val factory = SQLModelFactory(database)
            val habits = factory.buildHabitList()
            val numerical = factory.buildHabit().apply {
                name = "Amount"
                type = HabitType.NUMERICAL
            }
            val binary = factory.buildHabit().apply {
                name = "Routine"
                frequency = Frequency(1, 2)
            }
            val excluded = factory.buildHabit().apply { name = "Excluded" }
            listOf(numerical, binary, excluded).forEach { habits.add(it) }

            val today = getToday()
            val measurements = listOf(
                Entry(today, 12500, "Regular value"),
                Entry(today.minus(2), Entry.SKIP, "Skipped"),
                Entry(today.minus(3), 2, "Tiny value"),
                Entry(today.minus(4), 1),
                Entry(today.minus(5), 0, "Zero, \"recorded\"")
            )
            measurements.forEach { numerical.originalEntries.add(it) }
            binary.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL, "Manual check"))
            binary.originalEntries.add(Entry(today.minus(3), Entry.SKIP))
            binary.originalEntries.add(Entry(today.minus(5), Entry.NO))
            excluded.originalEntries.add(Entry(today.minus(6), Entry.YES_MANUAL))
            listOf(numerical, binary, excluded).forEach { it.recompute() }

            val numericalId = assertNotNull(numerical.id)
            val storedBefore = factory.entryRepository.findAllByHabitId(numericalId)
                .associate { it.timestamp to (it.value to it.notes) }
            assertEquals(measurements.associate { it.date.unixTime to (it.value to it.notes) }, storedBefore)
            assertEquals(
                listOf(12500, Entry.UNKNOWN, Entry.SKIP, 2, 1, 0),
                numerical.computedEntries.getByInterval(today.minus(5), today).map { it.value }
            )

            val bytes = HabitsCSVExporter(habits, listOf(binary, numerical)).writeArchive()
            val files = ZipReader(bytes).entries().associate {
                it.name to it.content.trimEnd('\n').lines().map(::parseCsvLine)
            }
            val dates = (0..5).map { today.minus(it).toCSVString() }
            assertEquals(
                setOf(
                    "Habits.csv", "Scores.csv", "Checkmarks.csv",
                    "001 Routine/Scores.csv", "001 Routine/Checkmarks.csv",
                    "002 Amount/Scores.csv", "002 Amount/Checkmarks.csv"
                ),
                files.keys
            )
            assertEquals(
                listOf(listOf("001", "Routine", "YES_NO"), listOf("002", "Amount", "NUMERICAL")),
                files.getValue("Habits.csv").drop(1).map { it.take(3) }
            )
            assertEquals(listOf("Date", "Routine", "Amount", ""), files.getValue("Scores.csv").first())
            assertEquals(
                listOf(
                    listOf("Date", "Value", "Notes"),
                    listOf(dates[1], "YES_AUTO", ""),
                    listOf(dates[2], "YES_MANUAL", "Manual check"),
                    listOf(dates[3], "SKIP", ""),
                    listOf(dates[5], "NO", "")
                ),
                files.getValue("001 Routine/Checkmarks.csv")
            )
            assertEquals(
                listOf(
                    listOf("Date", "Value", "Notes"),
                    listOf(dates[0], "12500", "Regular value"),
                    listOf(dates[1], "UNKNOWN", ""),
                    listOf(dates[2], "SKIP", "Skipped"),
                    listOf(dates[3], "2", "Tiny value"),
                    listOf(dates[4], "1", ""),
                    listOf(dates[5], "0", "Zero, \"recorded\"")
                ),
                files.getValue("002 Amount/Checkmarks.csv")
            )
            assertEquals(
                listOf(
                    listOf("Date", "Routine", "Amount", ""),
                    listOf(dates[0], "UNKNOWN", "12500", ""),
                    listOf(dates[1], "YES_AUTO", "UNKNOWN", ""),
                    listOf(dates[2], "YES_MANUAL", "SKIP", ""),
                    listOf(dates[3], "SKIP", "2", ""),
                    listOf(dates[4], "UNKNOWN", "1", ""),
                    listOf(dates[5], "NO", "0", "")
                ),
                files.getValue("Checkmarks.csv")
            )
            assertEquals(
                storedBefore,
                factory.entryRepository.findAllByHabitId(numericalId)
                    .associate { it.timestamp to (it.value to it.notes) }
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun testWideCheckmarksIncludeOldestComputedEntry() = runTest {
        val habit = modelFactory.buildHabit()
        habit.name = "Non daily"
        habit.frequency = Frequency(1, 3)
        habit.type = HabitType.YES_NO
        val today = getToday()
        habit.originalEntries.add(Entry(today.minus(4), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(9), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(10), Entry.YES_MANUAL))
        habit.recompute()

        val oldestComputed = habit.computedEntries.getKnown().last().date
        assertEquals(LocalDate(2015, 1, 13), oldestComputed)

        habitList.add(habit)
        val exporter = HabitsCSVExporter(habitList, listOf(habit))
        val bytes = exporter.writeArchive()

        val entries = ZipReader(bytes).entries()

        val perHabit = entries.find { it.name.endsWith("Checkmarks.csv") && it.name != "Checkmarks.csv" }
        assertNotNull(perHabit, "per-habit Checkmarks.csv should exist in zip")
        assertTrue(
            perHabit.content.lines().any { it.startsWith(oldestComputed.toCSVString() + ",") },
            "per-habit Checkmarks.csv should contain $oldestComputed"
        )

        val wide = entries.find { it.name == "Checkmarks.csv" }
        assertNotNull(wide, "wide Checkmarks.csv should exist in zip")
        val wideDates = wide.content.trimEnd().lines().drop(1).map { it.substringBefore(",") }
        assertTrue(
            wideDates.contains(oldestComputed.toCSVString()),
            "wide Checkmarks.csv should contain the oldest computed date $oldestComputed"
        )
    }

    @Test
    fun testWideCheckmarksAlignColumnsWhenHabitNameHasComma() = runTest {
        val habitA = modelFactory.buildHabit()
        habitA.name = "Foo, Bar"
        habitA.type = HabitType.YES_NO
        habitA.frequency = Frequency.DAILY
        habitA.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL))
        habitA.recompute()

        val habitB = modelFactory.buildHabit()
        habitB.name = "Target"
        habitB.type = HabitType.YES_NO
        habitB.frequency = Frequency.DAILY
        habitB.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL))
        habitB.recompute()

        habitList.add(habitA)
        habitList.add(habitB)

        val exporter = HabitsCSVExporter(habitList, listOf(habitA, habitB))
        val bytes = exporter.writeArchive()

        val entries = ZipReader(bytes).entries()
        val wide = entries.find { it.name == "Checkmarks.csv" }
        assertNotNull(wide, "wide Checkmarks.csv should exist in zip")

        val lines = wide.content.trimEnd().lines()
        val header = parseCsvLine(lines[0])
        assertEquals(listOf("Date", "Foo, Bar", "Target", ""), header)

        val data = parseCsvLine(lines[1])
        val targetIndex = header.indexOf("Target")
        assertEquals("YES_MANUAL", data[targetIndex])
    }
}
