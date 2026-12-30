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
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.queryLong
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportTest : BaseUnitTest() {

    @Test
    fun testHabitBullCSV() = runTest {
        importFromFile("habitbull.csv")
        assertEquals(4, habitList.size())
        val habit = habitList.getByPosition(0)
        assertEquals("Breed dragons", habit.name)
        assertEquals("with love and fire", habit.description)
        assertEquals(Frequency.DAILY, habit.frequency)
        assertTrue(isChecked(habit, 2016, 3, 18))
        assertTrue(isChecked(habit, 2016, 3, 19))
        assertFalse(isChecked(habit, 2016, 3, 20))
        assertTrue(isNotesEqual(habit, 2016, 3, 18, "text"))
    }

    @Test
    fun testHabitBullCSV2() = runTest {
        val file = copyResourceToTempFile("habitbull2.csv")
        val importer = HabitBullCSVImporter(habitList, modelFactory, StandardLogging())
        try {
            val error = assertFailsWith<IllegalArgumentException> { importer.importHabitsFromFile(file) }
            assertEquals("Value out of range: -2150000000", error.message)
            assertEquals(0, habitList.size())
            file.writeString(file.readText().replace(",-2150000000,", ",0,"))
            importer.importHabitsFromFile(file)
        } finally {
            file.delete()
        }
        assertEquals(6, habitList.size())
        val habit = habitList.getByPosition(2)
        assertEquals("H3", habit.name)
        assertEquals("Habit 3", habit.description)
        assertEquals(Frequency.DAILY, habit.frequency)
        assertTrue(isChecked(habit, 2019, 4, 11))
        assertTrue(isChecked(habit, 2019, 5, 7))
        assertFalse(isChecked(habit, 2019, 6, 14))
        assertTrue(isNotesEqual(habit, 2019, 4, 11, "text"))
        assertTrue(isNotesEqual(habit, 2019, 6, 14, "Habit 3 notes"))
    }

    @Test
    fun testHabitBullCSV3() = runTest {
        importFromFile("habitbull3.csv")
        assertEquals(2, habitList.size())

        val habit = habitList.getByPosition(0)
        assertEquals("Pushups", habit.name)
        assertEquals(HabitType.NUMERICAL, habit.type)
        assertEquals("", habit.description)
        assertEquals(Frequency.DAILY, habit.frequency)
        assertEquals(30000, getValue(habit, 2021, 9, 1))
        assertEquals(100000, getValue(habit, 2022, 1, 8))

        val habit2 = habitList.getByPosition(1)
        assertEquals("run", habit2.name)
        assertEquals(HabitType.YES_NO, habit2.type)
        assertEquals("", habit2.description)
        assertEquals(Frequency.DAILY, habit2.frequency)
        assertTrue(isChecked(habit2, 2022, 1, 3))
        assertTrue(isChecked(habit2, 2022, 1, 18))
        assertTrue(isChecked(habit2, 2022, 1, 19))
    }

    @Test
    fun testHabitBullCSV4() = runTest {
        importFromFile("habitbull4.csv")
        assertEquals(1, habitList.size())

        val habit = habitList.getByPosition(0)
        assertEquals("Caffeine", habit.name)
        assertEquals(HabitType.NUMERICAL, habit.type)
        assertEquals("", habit.description)
        assertEquals(Frequency.DAILY, habit.frequency)
        assertEquals(80000, getValue(habit, 2022, 11, 21))
        assertEquals(80000, getValue(habit, 2022, 11, 22))
    }

    @Test
    fun testHabitBullNumericValues() = runTest {
        checkHabitBullValues(reverse = false)
    }

    @Test
    fun testHabitBullNumericValuesReversed() = runTest {
        checkHabitBullValues(reverse = true)
    }

    private suspend fun checkHabitBullValues(reverse: Boolean) = withHabitBullDatabase { importer, file ->
        if (reverse) {
            val lines = file.lines()
            file.writeString((lines.take(1) + lines.drop(1).reversed()).joinToString("\n"))
        }
        importer.importHabitsFromFile(file)

        val reloaded = modelFactory.buildHabitList()
        assertEquals(3, reloaded.size())
        val laps = reloaded.getByPosition(if (reverse) 2 else 1)
        assertEquals("Laps", laps.name)
        assertEquals(HabitType.NUMERICAL, laps.type, "Stored entries: ${laps.originalEntries.getKnown()}")
        val first = LocalDate(2015, 1, 20)
        val second = LocalDate(2015, 1, 21)
        assertEquals(Entry(first, 1000, "one, slow"), laps.originalEntries.get(first))
        assertEquals(Entry(second, 2000, "two"), laps.originalEntries.get(second))

        val walk = reloaded.getByPosition(if (reverse) 1 else 2)
        assertEquals("Walk", walk.name)
        assertEquals(HabitType.YES_NO, walk.type)
        assertEquals(Entry(first, Entry.NO, "rest"), walk.originalEntries.get(first))
        assertEquals(Entry(second, Entry.YES_MANUAL, "park"), walk.originalEntries.get(second))
    }

    @Test
    fun testHabitBullRecognizesPrefixedHeaders() = runTest {
        for (prefix in listOf("\uFEFF", "\r\n \t\r\n", "\uFEFF\n \n")) {
            withHabitBullDatabase { importer, file ->
                file.writeString(prefix + file.lines().first() + "\nWalk,Pool,Fitness,2015-01-20,1,park")
                assertTrue(importer.canHandle(file))
                importer.importHabitsFromFile(file)

                val reloaded = modelFactory.buildHabitList()
                assertEquals(2, reloaded.size())
                val habit = reloaded.getByPosition(1)
                assertEquals("Walk", habit.name)
                val date = LocalDate(2015, 1, 20)
                assertEquals(listOf(Entry(date, Entry.YES_MANUAL, "park")), habit.originalEntries.getKnown())
            }
        }
    }

    @Test
    fun testHabitBullRejectsCategoryCodeHeaderWithBom() = runTest {
        checkOtherCsvHeader("\uFEFF")
    }

    @Test
    fun testHabitBullRejectsCategoryCodeHeaderAfterBlankLine() = runTest {
        checkOtherCsvHeader("\n")
    }

    private suspend fun checkOtherCsvHeader(prefix: String) = withHabitBullDatabase { importer, file ->
        file.writeString(prefix + "HabitName,HabitDescription,HabitCategoryCode,Owner\nWalk,Pool,1,Alice")
        assertFalse(importer.canHandle(file))
    }

    @Test
    fun testHabitBullRejectsOtherPrefixedCsv() = runTest {
        withHabitBullDatabase { importer, file ->
            file.writeString("\uFEFF\n \t\nName,Date,Value\n" + file.lines().first())
            assertFalse(importer.canHandle(file))
        }
    }

    @Test
    fun testHabitBullImportsSingleRowWithoutHeader() = runTest {
        withHabitBullDatabase { importer, file ->
            file.writeString(" Walk ,Pool,Fitness,2015-01-20,1,ok")
            importer.importHabitsFromFile(file)

            val reloaded = modelFactory.buildHabitList()
            assertEquals(2, reloaded.size())
            val habit = reloaded.getByPosition(1)
            assertEquals(" Walk ", habit.name)
            val date = LocalDate(2015, 1, 20)
            assertEquals(Entry(date, Entry.YES_MANUAL, "ok"), habit.originalEntries.get(date))
        }
    }

    @Test
    fun testHabitBullRejectsEmptyName() = runTest {
        checkHabitBullBlankName("")
    }

    @Test
    fun testHabitBullRejectsWhitespaceName() = runTest {
        checkHabitBullBlankName(" \t ")
    }

    private suspend fun checkHabitBullBlankName(name: String) {
        val rows = listOf("$name,,,2015-01-19,1,a", "$name,,,2015-01-20,1,b", "Walk,,,2015-01-21,1,ok")
        for (order in listOf(rows, rows.reversed())) {
            withHabitBullDatabase { importer, file ->
                file.writeString(file.lines().first() + "\n" + order.joinToString("\n"))
                assertFailsWith<IllegalArgumentException> { importer.importHabitsFromFile(file) }
                assertEquals(1, modelFactory.buildHabitList().size())
                val db = (modelFactory as SQLModelFactory).database
                assertEquals(1L, db.queryLong("SELECT COUNT(*) FROM Repetitions"))
            }
        }
    }

    @Test
    fun testHabitBullImportsHabitNamedHabitName() = runTest {
        withHabitBullDatabase { importer, file ->
            file.writeString(file.lines().first() + "\nHabitName,Pool,Fitness,2015-01-20,1,ok")
            importer.importHabitsFromFile(file)

            val reloaded = modelFactory.buildHabitList()
            assertEquals(2, reloaded.size())
            val habit = reloaded.getByPosition(1)
            assertEquals("HabitName", habit.name)
            assertEquals("Pool", habit.description)
            val date = LocalDate(2015, 1, 20)
            assertEquals(listOf(Entry(date, Entry.YES_MANUAL, "ok")), habit.originalEntries.getKnown())
        }
    }

    @Test
    fun testHabitBullPreservesQuotesInsideUnquotedNotes() = runTest {
        withHabitBullDatabase { importer, file ->
            file.writeString(
                file.lines().first() + "\n" +
                    "Walk,,,2015-01-20,1,a\"b\n" +
                    "Walk,,,2015-01-21,1,c\"d"
            )
            importer.importHabitsFromFile(file)

            val walk = modelFactory.buildHabitList().getByPosition(1)
            assertEquals(2, walk.originalEntries.getKnown().size)
            assertEquals("a\"b", walk.originalEntries.get(LocalDate(2015, 1, 20)).notes)
            assertEquals("c\"d", walk.originalEntries.get(LocalDate(2015, 1, 21)).notes)
        }
    }

    @Test
    fun testHabitBullMultilineNoteLF() = runTest {
        checkHabitBullMultilineNote("\n")
    }

    @Test
    fun testHabitBullMultilineNoteCRLF() = runTest {
        checkHabitBullMultilineNote("\r\n")
    }

    private suspend fun checkHabitBullMultilineNote(newline: String) = withHabitBullDatabase { importer, file ->
        file.writeString(
            listOf(
                file.lines().first(),
                "Laps,Pool,Fitness,2015-01-20,1,\"첫 줄, \"\"천천히\"\"",
                "둘째 줄\"",
                "Laps,Pool,Fitness,2015-01-21,2,two"
            ).joinToString(newline)
        )
        importer.importHabitsFromFile(file)

        val reloaded = modelFactory.buildHabitList()
        assertEquals(2, reloaded.size())
        val laps = reloaded.getByPosition(1)
        assertEquals("Laps", laps.name)
        assertEquals(HabitType.NUMERICAL, laps.type)
        assertEquals(2, laps.originalEntries.getKnown().size)
        val first = LocalDate(2015, 1, 20)
        val second = LocalDate(2015, 1, 21)
        assertEquals(Entry(first, 1000, "첫 줄, \"천천히\"${newline}둘째 줄"), laps.originalEntries.get(first))
        assertEquals(Entry(second, 2000, "two"), laps.originalEntries.get(second))
    }

    @Test
    fun testHabitBullKeepsRowInsideFourLineNote() = runTest {
        withHabitBullDatabase { importer, file ->
            val note = "first\n\nWalk,,,2015-01-19,1,park\nlast"
            file.writeString(
                file.lines().first() + "\nLaps,Pool,Fitness,2015-01-20,1,\"$note\"\n" +
                    "Laps,Pool,Fitness,2015-01-21,2,\n"
            )
            importer.importHabitsFromFile(file)
            val reloaded = modelFactory.buildHabitList()
            assertEquals(2, reloaded.size())
            val entries = reloaded.getByPosition(1).originalEntries
            val first = LocalDate(2015, 1, 20)
            val second = LocalDate(2015, 1, 21)
            assertEquals(Entry(first, 1000, note), entries.get(first))
            assertEquals(Entry(second, 2000, ""), entries.get(second))
        }
    }

    @Test
    fun testHabitBullRejectsUnclosedQuoteInShortRow() = runTest {
        checkHabitBullUnclosedQuote("Short,\"bad")
    }

    @Test
    fun testHabitBullRejectsUnclosedQuoteInNote() = runTest {
        checkHabitBullUnclosedQuote("Laps,Pool,Fitness,2015-01-20,1,\"bad")
    }

    @Test
    fun testHabitBullRejectsUnclosedQuoteBeforeSavingEarlierRows() = runTest {
        checkHabitBullUnclosedQuote("Walk,,,2015-01-19,1,park\nShort,\"bad")
    }

    private suspend fun checkHabitBullUnclosedQuote(rows: String) = withHabitBullDatabase { importer, file ->
        file.writeString(file.lines().first() + "\n$rows\nLaps,Pool,Fitness,2015-01-21,2,two")
        val error = assertFailsWith<IllegalArgumentException> { importer.importHabitsFromFile(file) }
        assertEquals("Unclosed quoted CSV field", error.message)
        assertEquals(1, modelFactory.buildHabitList().size())
    }

    @Test
    fun testHabitBullPreservesLargestScalableValue() = runTest {
        withHabitBullDatabase { importer, file ->
            file.writeString(file.lines().first() + "\nWalk,,,2015-01-20,2147483,limit")
            importer.importHabitsFromFile(file)
            val habit = modelFactory.buildHabitList().getByPosition(1)
            assertEquals(HabitType.NUMERICAL, habit.type)
            assertEquals(2_147_483_000, getValue(habit, 2015, 1, 20))
        }
    }

    @Test
    fun testHabitBullRejectsNegativeValueAlone() = runTest {
        checkHabitBullNegativeValue("Laps,,,2015-01-20,-1,bad")
    }

    @Test
    fun testHabitBullRejectsNegativeValueInNumericalHabit() = runTest {
        val rows = listOf("Laps,,,2015-01-20,-1,bad", "Laps,,,2015-01-21,2,two", "Walk,,,2015-01-20,1,park")
        for (order in listOf(rows, rows.reversed())) {
            checkHabitBullNegativeValue(order.joinToString("\n"))
        }
    }

    private suspend fun checkHabitBullNegativeValue(rows: String) = withHabitBullDatabase { importer, file ->
        file.writeString(file.lines().first() + "\n$rows")
        val error = assertFailsWith<IllegalArgumentException> { importer.importHabitsFromFile(file) }
        assertEquals("Value out of range: -1", error.message)
        assertEquals(1, modelFactory.buildHabitList().size())
        val db = (modelFactory as SQLModelFactory).database
        assertEquals(1L, db.queryLong("SELECT COUNT(*) FROM Repetitions"))
    }

    @Test
    fun testHabitBullRejectsOverflowBeforeSavingAnyRows() = runTest {
        for (value in listOf("2147484", "-2147484", "2147483648")) {
            withHabitBullDatabase { importer, file ->
                val header = file.lines().first()
                file.writeString("$header\nWalk,,,2015-01-20,1,valid\nLaps,,,2015-01-21,$value,overflow")
                val error = assertFailsWith<IllegalArgumentException> { importer.importHabitsFromFile(file) }
                assertEquals("Value out of range: $value", error.message)
                assertEquals(1, modelFactory.buildHabitList().size())
                val db = (modelFactory as SQLModelFactory).database
                assertEquals(1L, db.queryLong("SELECT COUNT(*) FROM Repetitions"))
            }
        }
    }

    @Test
    fun testHabitBullSkipsShortRowsAndDefaultsInvalidValuesToZero() = runTest {
        withHabitBullDatabase { importer, file ->
            file.writeString(file.lines().first() + "\nShort,,,2015-01-20,2\nWalk,,,2015-01-20,invalid,rest")
            importer.importHabitsFromFile(file)
            val reloaded = modelFactory.buildHabitList()
            assertEquals(2, reloaded.size())
            val walk = reloaded.getByPosition(1)
            assertEquals("Walk", walk.name)
            assertEquals(HabitType.YES_NO, walk.type)
            val date = LocalDate(2015, 1, 20)
            assertEquals(Entry(date, Entry.NO, "rest"), walk.originalEntries.get(date))
        }
    }

    @Test
    fun testHabitBullSameDateConflict() = runTest {
        checkHabitBullConflict("1,A", "0,B")
    }

    @Test
    fun testHabitBullSameDateConflictReversed() = runTest {
        checkHabitBullConflict("0,B", "1,A")
    }

    @Test
    fun testHabitBullSameDateNotesConflict() = runTest {
        checkHabitBullConflict("1,A", "1,B")
    }

    @Test
    fun testHabitBullSameDateValueConflict() = runTest {
        checkHabitBullConflict("1,A", "0,A")
    }

    private suspend fun checkHabitBullConflict(first: String, second: String) {
        withHabitBullDatabase(existingDate = LocalDate(2025, 3, 1)) { importer, file ->
            val header = file.lines().first()
            file.writeString("$header\nRun,,,2025-03-01,1,ok\nWalk,,,2025-03-01,$first\nWalk,,,3/1/2025,$second")
            assertFailsWith<IllegalArgumentException> { importer.importHabitsFromFile(file) }
            assertEquals(1, modelFactory.buildHabitList().size())
            val db = (modelFactory as SQLModelFactory).database
            assertEquals(1L, db.queryLong("SELECT COUNT(*) FROM Repetitions"))
        }
    }

    @Test
    fun testHabitBullSameDateDuplicatesAcrossHabits() = runTest {
        withHabitBullDatabase { importer, file ->
            val walk = "Walk,,,2025-03-01,1,A"
            file.writeString(file.lines().first() + "\n$walk\nRun,,,3/1/2025,0,B\n$walk")
            importer.importHabitsFromFile(file)

            val reloaded = modelFactory.buildHabitList()
            assertEquals(3, reloaded.size())
            val date = LocalDate(2025, 3, 1)
            assertEquals("Walk", reloaded.getByPosition(1).name)
            assertEquals(listOf(Entry(date, Entry.YES_MANUAL, "A")), reloaded.getByPosition(1).originalEntries.getKnown())
            assertEquals("Run", reloaded.getByPosition(2).name)
            assertEquals(listOf(Entry(date, Entry.NO, "B")), reloaded.getByPosition(2).originalEntries.getKnown())
        }
    }

    @Test
    fun testHabitBullInvalidDate() = runTest {
        withHabitBullDatabase { importer, file ->
            file.writeString(file.lines().first() + "\nLaps,Pool,Fitness,invalid,2,two")
            val error = assertFailsWith<Exception> { importer.importHabitsFromFile(file) }
            assertEquals("Unrecognized date format: invalid", error.message)
            assertEquals(1, modelFactory.buildHabitList().size())
        }
    }

    @Test
    fun testHabitBullRejectsExtraDatePart() = runTest {
        checkHabitBullInvalidDate("2025-03-01-99", "2025-03-01")
    }

    @Test
    fun testHabitBullRejectsExtraDatePartWithSlashes() = runTest {
        checkHabitBullInvalidDate("3/1/2025/99", "3/1/2025")
    }

    @Test
    fun testHabitBullRejectsNonLeapDay() = runTest {
        checkHabitBullInvalidDate("2025-02-29", "2025-03-01")
        checkHabitBullInvalidDate("1500-02-29", "1500-03-01")
    }

    @Test
    fun testHabitBullRejectsNonLeapDayWithSlashes() = runTest {
        checkHabitBullInvalidDate("2/29/2025", "3/1/2025")
    }

    @Test
    fun testHabitBullRejectsOverflowingYear() = runTest {
        checkHabitBullInvalidDate("10000-01-01", "2025-03-01")
        checkHabitBullInvalidDate("1/1/0000", "3/1/2025")
        checkHabitBullInvalidDate("1816801652-11-31", "2025-03-01")
        checkHabitBullInvalidDate("11/30/1816801652", "3/1/2025")
    }

    @Test
    fun testHabitBullRejectsOutOfRangeMonthsAndDays() = runTest {
        checkHabitBullInvalidDate("2025-04-31", "2025-05-01")
        checkHabitBullInvalidDate("3/0/2025", "2/28/2025")
        checkHabitBullInvalidDate("2024-13-01", "2025-01-01")
        checkHabitBullInvalidDate("0/1/2025", "1/1/2025")
    }

    private suspend fun checkHabitBullInvalidDate(invalid: String, valid: String) {
        val rows = listOf("Laps,,,$valid,1,valid", "Laps,,,$invalid,0,invalid")
        for (order in listOf(rows, rows.reversed())) {
            withHabitBullDatabase(existingDate = LocalDate(2025, 3, 1)) { importer, file ->
                val header = file.lines().first()
                file.writeString((listOf(header, "Walk,,,$valid,1,park") + order).joinToString("\n"))
                val error = assertFailsWith<IllegalArgumentException> { importer.importHabitsFromFile(file) }
                assertEquals("Invalid date: $invalid", error.message)
                assertEquals(1, modelFactory.buildHabitList().size())
                val db = (modelFactory as SQLModelFactory).database
                assertEquals(1L, db.queryLong("SELECT COUNT(*) FROM Repetitions"))
            }
        }
    }

    @Test
    fun testHabitBullAcceptsLeapDay() = runTest {
        for (date in listOf("2024-02-29", "2/29/2024")) {
            withHabitBullDatabase { importer, file ->
                file.writeString(file.lines().first() + "\nLaps,,,$date,1,leap day")
                importer.importHabitsFromFile(file)
                val reloaded = modelFactory.buildHabitList()
                assertEquals(2, reloaded.size())
                val leapDay = Entry(LocalDate(2024, 2, 29), Entry.YES_MANUAL, "leap day")
                assertEquals(listOf(leapDay), reloaded.getByPosition(1).originalEntries.getKnown())
            }
        }
    }

    @Test
    fun testHabitBullAcceptsDateBefore1600() = runTest {
        checkHabitBullDateBefore1600("1599-12-31")
    }

    @Test
    fun testHabitBullAcceptsDateBefore1600WithSlashes() = runTest {
        checkHabitBullDateBefore1600("12/31/1599")
    }

    private suspend fun checkHabitBullDateBefore1600(date: String) = withHabitBullDatabase { importer, file ->
        file.writeString(file.lines().first() + "\nLaps,,,$date,1,old\nLaps,,,1600-01-01,0,new")
        importer.importHabitsFromFile(file)
        val reloaded = modelFactory.buildHabitList()
        assertEquals(2, reloaded.size())
        val entries = reloaded.getByPosition(1).originalEntries
        val nextDay = LocalDate(1600, 1, 1)
        val previousDay = nextDay.minus(1)
        assertEquals(Entry(previousDay, Entry.YES_MANUAL, "old"), entries.get(previousDay))
        assertEquals(Entry(nextDay, Entry.NO, "new"), entries.get(nextDay))
    }

    private suspend fun withHabitBullDatabase(
        existingDate: LocalDate = LocalDate(2015, 1, 20),
        block: suspend (HabitBullCSVImporter, UserFile) -> Unit
    ) {
        val db = buildMemoryDatabase()
        val file = copyResourceToTempFile("habitbull-numeric.csv")
        try {
            modelFactory = SQLModelFactory(db)
            habitList = modelFactory.buildHabitList()
            val existing = modelFactory.buildHabit().apply { name = "Laps" }
            habitList.add(existing)
            val entry = Entry(existingDate, Entry.YES_MANUAL, "original")
            existing.originalEntries.add(entry)

            val importer = HabitBullCSVImporter(habitList, modelFactory, StandardLogging())
            assertTrue(importer.canHandle(file))
            block(importer, file)

            val saved = modelFactory.buildHabitList().getById(existing.id!!)!!
            assertEquals(existing.uuid, saved.uuid)
            assertEquals(HabitType.YES_NO, saved.type)
            assertEquals(listOf(entry), saved.originalEntries.getKnown())
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun testLoopDB() = runTest {
        importFromFile("loop.db")
        assertEquals(9, habitList.size())
        val habit = habitList.getByPosition(0)
        assertEquals("Wake up early", habit.name)
        assertEquals(Frequency.THREE_TIMES_PER_WEEK, habit.frequency)
        assertTrue(isChecked(habit, 2016, 3, 14))
        assertTrue(isChecked(habit, 2016, 3, 16))
        assertFalse(isChecked(habit, 2016, 3, 17))
    }

    @Test
    fun testRewireDB() = runTest {
        importFromFile("rewire.db")
        assertEquals(3, habitList.size())
        var habit = habitList.getByPosition(1)
        assertEquals("Wake up early", habit.name)
        assertEquals(Frequency.THREE_TIMES_PER_WEEK, habit.frequency)
        assertFalse(habit.hasReminder())
        assertFalse(isChecked(habit, 2015, 12, 31))
        assertTrue(isChecked(habit, 2016, 1, 18))
        assertTrue(isChecked(habit, 2016, 1, 28))
        assertFalse(isChecked(habit, 2016, 3, 10))
        habit = habitList.getByPosition(2)
        assertEquals("brush teeth", habit.name)
        assertEquals(Frequency.THREE_TIMES_PER_WEEK, habit.frequency)
        assertEquals(true, habit.hasReminder())
        val reminder = habit.reminder
        assertEquals(8, reminder!!.hour)
        assertEquals(0, reminder.minute)
        val reminderDays = booleanArrayOf(false, true, true, true, true, true, false)
        assertEquals(reminderDays.toList(), reminder.days.toArray().toList())
    }

    @Test
    fun testTickmateDB() = runTest {
        importFromFile("tickmate.db")
        assertEquals(3, habitList.size())
        val h = habitList.getByPosition(2)
        assertEquals("Vegan", h.name)
        assertTrue(isChecked(h, 2016, 1, 24))
        assertTrue(isChecked(h, 2016, 2, 5))
        assertTrue(isChecked(h, 2016, 3, 18))
        assertFalse(isChecked(h, 2016, 3, 14))
    }

    private fun isChecked(h: Habit, year: Int, month: Int, day: Int): Boolean {
        return getValue(h, year, month, day) == Entry.YES_MANUAL
    }

    private fun getValue(h: Habit, year: Int, month: Int, day: Int): Int {
        return h.originalEntries.get(LocalDate(year, month, day)).value
    }

    private fun isNotesEqual(h: Habit, year: Int, month: Int, day: Int, notes: String): Boolean {
        return h.originalEntries.get(LocalDate(year, month, day)).notes == notes
    }

    private suspend fun importFromFile(assetFilename: String) {
        val userFile = copyResourceToTempFile(assetFilename)
        assertTrue(userFile.exists())
        val dbOpener = databaseOpener()
        val importer = GenericImporter(
            LoopDBImporter(
                habitList,
                modelFactory,
                dbOpener,
                commandRunner,
                StandardLogging(),
                fileOpener
            ),
            RewireDBImporter(habitList, modelFactory, dbOpener),
            TickmateDBImporter(habitList, modelFactory, dbOpener),
            HabitBullCSVImporter(habitList, modelFactory, StandardLogging())
        )
        assertTrue(importer.canHandle(userFile))
        importer.importHabitsFromFile(userFile)
        userFile.delete()
    }
}
