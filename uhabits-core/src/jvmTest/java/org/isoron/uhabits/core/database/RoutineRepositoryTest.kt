/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.queryInt
import org.isoron.platform.io.querySingle
import org.isoron.platform.io.run
import org.isoron.platform.io.setVersion
import org.isoron.platform.time.getToday
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.setToday
import org.isoron.platform.time.setFirstWeekday
import org.isoron.platform.time.resetToday
import org.isoron.platform.time.resetFirstWeekday
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.junit.Test
import org.junit.Before
import org.junit.After
import kotlin.test.assertEquals

class RoutineRepositoryTest {
    @Before
    fun initializeClock() {
        setToday(LocalDate(2026, 10, 21))
        setFirstWeekday(DayOfWeek.MONDAY)
    }

    @After
    fun resetClock() {
        resetToday()
        resetFirstWeekday()
    }

    @Test
    fun projectCategoryIsIdempotentAndPreservesRecords() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val factory = SQLModelFactory(db)
        val habits = factory.buildHabitList()
        val habit = factory.buildHabit().apply { name = "Existing project" }
        habits.add(habit)
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "Keep note"))
        val repo = RoutineRepository(db)
        repo.ensureProjectCategory(); repo.ensureProjectCategory()
        repo.assign(habit.uuid!!, "project")
        assertEquals(1, repo.categories().count { it.id == "project" })
        assertEquals("project", repo.categoryFor(habit.uuid!!))
        assertEquals("Keep note", habit.originalEntries.get(getToday()).notes)
        db.close()
    }

    @Test
    fun migrationPreservesOldRecords() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val factory = SQLModelFactory(db)
        val habits = factory.buildHabitList()
        val habit = factory.buildHabit().apply { name = "Existing" }
        habits.add(habit)
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "Keep my note"))
        listOf("RoutineHabitMeta", "RoutineTemplateItems", "RoutineTemplates", "RoutineCategories").forEach { db.run("DROP TABLE $it") }
        db.setVersion(25)
        db.migrateTo(26) { TestDatabaseHelper.loadMigrationSQL(it) }
        assertEquals(26, db.getVersion())
        assertEquals("Existing", db.querySingle("SELECT name FROM Habits") { it.getText(0) })
        assertEquals("Keep my note", db.querySingle("SELECT notes FROM Repetitions") { it.getText(0) })
        assertEquals(3, RoutineRepository(db).categories().size)
        db.close()
    }

    @Test
    fun repeatedTemplateInstallPreservesEditsAndEntries() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val factory = SQLModelFactory(db)
        val habits = factory.buildHabitList()
        val repo = RoutineRepository(db)
        assertEquals(4, repo.installStarter(factory, habits))
        val habit = habits.getByUUID("5b424800000040008000000000000101")!!
        assertEquals(1, habit.frequency.numerator)
        assertEquals(7, habit.frequency.denominator)
        habit.name = "My workout"
        habits.update(habit)
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "A"))
        repo.assign(habit.uuid!!, "life")
        assertEquals(0, repo.installStarter(factory, habits))
        assertEquals(4, db.queryInt("SELECT count(*) FROM Habits"))
        assertEquals("My workout", habit.name)
        assertEquals("life", repo.categoryFor(habit.uuid!!))
        assertEquals("A", habit.originalEntries.get(getToday()).notes)
        db.close()
    }

    @Test
    fun upgradeArchivesLegacyWithoutLosingNotesAndRunsOnlyOnce() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val factory = SQLModelFactory(db)
        val habits = factory.buildHabitList()
        val repo = RoutineRepository(db)
        val legacy = factory.buildHabit().apply {
            uuid = "5b424800000040008000000000000001"
            name = "Old workout"
        }
        habits.add(legacy)
        legacy.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "Old note"))
        val custom = factory.buildHabit().apply { name = "My own habit" }
        habits.add(custom)
        repo.upgradeWorkoutProgram(factory, habits)
        assertEquals(true, legacy.isArchived)
        assertEquals("Old note", legacy.originalEntries.get(getToday()).notes)
        assertEquals(false, custom.isArchived)
        val monday = habits.getByUUID("5b424800000040008000000000000101")!!
        assertEquals(true, monday.description.contains("3세트 × 3~5회"))
        assertEquals(true, monday.description.contains("2~3분"))
        assertEquals(true, RoutineRepository.isWorkoutDue(monday.uuid, LocalDate(2026, 10, 19)))
        assertEquals(false, RoutineRepository.isWorkoutDue(monday.uuid, getToday()))
        habits.remove(monday)
        repo.upgradeWorkoutProgram(factory, habits)
        assertEquals(null, habits.getByUUID(monday.uuid))
        db.close()
    }

    @Test
    fun categoryLinksSurviveDifferentNumericHabitIds() = runTest {
        val source = TestDatabaseHelper.createEmptyDatabase()
        val target = TestDatabaseHelper.createEmptyDatabase()
        val sf = SQLModelFactory(source)
        val tf = SQLModelFactory(target)
        val sh = sf.buildHabitList()
        val th = tf.buildHabitList()
        val repo = RoutineRepository(source)
        repo.installStarter(sf, sh)
        th.add(tf.buildHabit().apply { name = "Existing target habit" })
        for (h in sh) th.add(tf.buildHabit().apply { copyFrom(h) })
        RoutineRepository(target).importFrom(source)
        assertEquals("exercise", RoutineRepository(target).categoryFor(sh.getByPosition(0).uuid!!))
        source.close()
        target.close()
    }
}
