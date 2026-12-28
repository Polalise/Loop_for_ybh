/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.JavaDatabase
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.queryInt
import org.isoron.platform.io.run
import org.isoron.platform.io.setVersion
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.resetFirstWeekday
import org.isoron.platform.time.resetToday
import org.isoron.platform.time.setFirstWeekday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.RoutineHistory
import org.isoron.uhabits.core.models.RoutineHistory.Check
import org.isoron.uhabits.core.models.RoutineHistory.Exercise
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.sqlite.SQLiteConnection
import java.sql.DriverManager
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RoutineHistoryRepositoryTest {
    private val a = "5b424800000040008000000000000101"
    private val b = "5b424800000040008000000000000102"
    private val today = LocalDate(2026, 10, 14)
    private val original = "원문:\n줄바꿈 🌱"
    private val exercise = Exercise("원본", "동명", "2~3세트 × 각 다리 8~12회", "안내", "휴식")
    private val connections = mutableMapOf<Database, SQLiteConnection>()
    private var counter = 0
    private fun id() = "id-${counter++}"

    @Before
    fun clock() {
        setToday(today)
        setFirstWeekday(DayOfWeek.MONDAY)
    }

    @After
    fun close() {
        for (connection in connections.values) if (!connection.isClosed) connection.close()
        resetToday()
        resetFirstWeekday()
    }

    // Each in-memory connection is registered before use and individually closed, including failed copies.
    private fun memory(bytes: ByteArray? = null): Database {
        val connection = DriverManager.getConnection("jdbc:sqlite::memory:") as SQLiteConnection
        val db = JavaDatabase(connection)
        connections[db] = connection
        if (bytes != null) connection.database.deserialize("main", bytes)
        return db
    }

    private fun Database.backup() = connections.getValue(this).database.serialize("main")

    private suspend fun legacy(vararg uuids: String): Database {
        val db = memory()
        db.setVersion(8)
        db.migrateTo(27) { TestDatabaseHelper.loadMigrationSQL(it) }
        for ((index, uuid) in uuids.withIndex()) {
            val number = HabitRepository(db).insert(HabitData(name = "동명", description = original, position = index, uuid = uuid))
            EntryRepository(db).insert(EntryData(null, number, 1791936000000L, 2, "메모 $uuid"))
            RoutineRepository(db).assign(uuid, "exercise")
        }
        return db
    }

    private fun edited(uuid: String): RoutineHistory {
        val base = RoutineHistory.baseline(
            uuid, Frequency.WEEKLY, original, listOf(exercise, exercise), "도입부",
            listOf(RoutineHistory.Section("절:1", "내용\n😄"), RoutineHistory.Section("", "")), ::id
        )
        val x = Check(uuid, today, base.rows[0].exerciseId)
        val y = Check(uuid, today, base.rows[1].exerciseId)
        val model = RoutineHistory(mapOf(uuid to listOf(base)), mapOf(x to false, y to true), ::id)
        val first = model.edit(
            uuid, base.versionId, today,
            listOf(
                RoutineHistory.Schedule(setOf(DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)),
                RoutineHistory.Move(1, 0), RoutineHistory.Counts(1, 3..4, 9..11)
            )
        )!!
        return first.edit(uuid, first.resolve(uuid, today).versionId, today, listOf(RoutineHistory.Replace(0, exercise)))!!
    }

    private suspend fun populated(): Database {
        val db = legacy(a, b)
        assertEquals(27, db.getVersion())
        val repo = RoutineHistoryRepository(db)
        assertTrue(repo.read().isEmpty())
        db.prepareHistoryCopy()
        for (uuid in listOf(a, b)) {
            val model = edited(uuid)
            repo.save(uuid, null, model)
            val stored = repo.read().getValue(uuid)
            assertEquals(model.versions(uuid), stored.versions)
            assertEquals(model.checks(uuid), stored.model(uuid, ::id).checks(uuid))
        }
        return db
    }

    @Test
    fun roundTripTwiceAcrossNumericIds() = runTest {
        val source = populated()
        source.run("UPDATE Habits SET archived=1 WHERE id=1")
        source.run("INSERT INTO Repetitions(habit,timestamp,value,notes) VALUES(2,1791849600001,13000,'수치')")
        val backup = source.backup()
        var target = legacy("other", a)
        repeat(2) {
            val restored = stageRoutineRestore({ memory(backup) }, { memory(target.backup()) })
            target = restored.database
            assertEquals(HISTORY_FORMAT, target.getVersion())
            assertEquals(RoutineHistoryRepository(source).read(), RoutineHistoryRepository(target).read())
            assertEquals(3, target.queryInt("SELECT count(*) FROM Habits"))
            assertTrue(restored.habits.getByUUID(a)!!.isArchived)
            for (uuid in listOf(a, b)) {
                val old = HabitRepository(source).findAll().single { it.uuid == uuid }.id!!
                val new = restored.habits.getByUUID(uuid)!!.id!!
                assertNotEquals(old, new)
                assertEquals("exercise", RoutineRepository(target).categoryFor(uuid))
                fun entries(db: Database, id: Long) = EntryRepository(db).findAllByHabitId(id)
                    .map { Triple(it.timestamp, it.value, it.notes) }
                assertEquals(entries(source, old), entries(target, new))
            }
        }
        assertContentEquals(backup, source.backup())
    }

    @Test
    fun legacyImportUsesDefaultRulesAndCannotReplaceHistory() = runTest {
        val old = legacy(a)
        val target = legacy()
        val result = stageRoutineRestore({ memory(old.backup()) }, { memory(target.backup()) })
        assertTrue(RoutineHistoryRepository(result.database).read().isEmpty())
        val habit = result.habits.getByUUID(a)!!
        assertEquals(original, habit.description)
        val default = RoutineHistoryRepository(result.database).load(a, emptyList(), ::id)
        assertEquals(setOf(DayOfWeek.MONDAY), default.resolve(a, today).weekdays)
        assertEquals(27, old.getVersion())
        reject(populated()) { memory(old.backup()) }
    }

    @Test
    fun rejectsDifferentLegacyDescriptionBeforeImport() = runTest {
        val target = legacy(a).apply { run("UPDATE Habits SET description='local'") }
        val source = legacy(a).apply { run("UPDATE Habits SET description='old'") }
        val bytes = source.backup()
        assertEquals("Conflicting habit description", reject(target) { memory(bytes) }.message)
        assertContentEquals(bytes, source.backup())
    }

    @Test
    fun rejectsDuplicateRepetitionsBeforeImport() = runTest {
        val target = legacy(a)
        val source = legacy(a).apply {
            run("DROP INDEX idx_repetitions_habit_timestamp")
            run("INSERT INTO Repetitions(habit,timestamp,value,notes) SELECT habit,timestamp,77,'duplicate' FROM Repetitions")
        }
        val bytes = source.backup()
        assertEquals("Duplicate repetition timestamp for habit", reject(target) { memory(bytes) }.message)
        assertContentEquals(bytes, source.backup())
    }

    @Test
    fun restoresNewAndMatchingLegacyHabitsTwice() = runTest {
        val bytes = legacy(a, b).backup()
        var target = legacy(a)
        repeat(2) {
            val result = stageRoutineRestore({ memory(bytes) }, { memory(target.backup()) })
            target = result.database
            assertEquals(2, result.habits.size())
            for (uuid in listOf(a, b)) {
                val habit = result.habits.getByUUID(uuid)!!
                assertEquals(original, habit.description)
                val entry = EntryRepository(target).findAllByHabitId(habit.id!!).single()
                assertEquals(2, entry.value)
                assertEquals("메모 $uuid", entry.notes)
            }
        }
    }

    private fun reject(target: Database, source: () -> Database): Throwable {
        val live = SQLModelFactory(target).buildHabitList()
        val habit = live.getByUUID(a)!!
        val name = habit.name
        val description = habit.description
        val entry = habit.originalEntries.get(today)
        val bytes = target.backup()
        val failure = assertFails { stageRoutineRestore(source) { memory(bytes) } }
        assertContentEquals(bytes, target.backup())
        assertEquals(name, live.getByUUID(a)!!.name)
        assertEquals(description, live.getByUUID(a)!!.description)
        assertEquals(entry, habit.originalEntries.get(today))
        return failure
    }

    @Test
    fun rejectsInvalidReferencesConflictingSnapshotsAndCopyFailure() = runTest {
        val target = populated()
        val bytes = target.backup()
        for (sql in listOf(
            "PRAGMA user_version=29",
            "UPDATE RoutineVersions SET parent='missing' WHERE sequence=2",
            "UPDATE RoutineVersions SET introduction='conflict' WHERE sequence=2",
            "UPDATE RoutineChecks SET checked=1-checked",
            "UPDATE RoutineChecks SET version='orphan'",
            "UPDATE RoutineRows SET position=9 WHERE position=1",
            "UPDATE RoutineRows SET prescription='5~2세트 × 8회' WHERE position=0",
            "DELETE FROM RoutineRows WHERE rowid=(SELECT max(rowid) FROM RoutineRows)"
        )) {
            reject(target) { memory(bytes).apply { run("UPDATE Habits SET name='변경'"); run(sql) } }
        }
        reject(target) { error("copy failed") }
    }

    @Test
    fun lastWriteFailsWithoutPublishingEarlierChanges() = runTest {
        val source = populated()
        val target = legacy(a, b)
        target.run("UPDATE Habits SET name='기존'")
        target.prepareHistoryCopy()
        target.run(
            """CREATE TRIGGER fail BEFORE INSERT ON RoutineRows WHEN NEW.uuid='$b' AND NEW.position=1
               AND (SELECT sequence FROM RoutineVersions WHERE uuid=NEW.uuid AND version=NEW.version)=2
               BEGIN SELECT RAISE(ABORT,'late'); END"""
        )
        assertTrue(reject(target) { memory(source.backup()) }.message.orEmpty().contains("late"))
        val repo = RoutineHistoryRepository(target)
        assertFails { repo.save(b, null, edited(b)) }
        assertTrue(repo.read().isEmpty())
    }

    @Test
    fun restoresOnlyCompatibleExtensions() = runTest {
        val target = populated()
        val base = RoutineHistoryRepository(target).read().getValue(a)
        fun branch(): Database {
            val db = memory(target.backup())
            val next = base.model(a, ::id).edit(
                a, base.versions.last().versionId, today, listOf(RoutineHistory.Move(0, 1))
            )!!
            RoutineHistoryRepository(db).save(a, base, next)
            return db
        }
        val first = branch()
        val second = branch()
        val result = stageRoutineRestore({ memory(first.backup()) }, { memory(target.backup()) })
        assertEquals(RoutineHistoryRepository(first).read(), RoutineHistoryRepository(result.database).read())
        assertFailsWith<IllegalArgumentException> {
            stageRoutineRestore({ memory(second.backup()) }, { memory(first.backup()) })
        }
    }

    @Test
    fun appendOnlyAndOptimisticCheckUpdates() = runTest {
        val target = populated()
        val repository = RoutineHistoryRepository(target)
        val old = repository.read().getValue(a)
        val history = old.model(a, ::id)
        val key = old.checks.keys.first { history.check(it) == false }
        val checked = history.setChecked(key, true)
        repository.save(a, old, checked)
        assertFailsWith<IllegalArgumentException> { repository.save(a, old, history) }
        val current = repository.read().getValue(a)
        assertTrue(current.checks.getValue(key).checked)
        val head = current.versions.last().versionId
        val extended = checked.edit(a, head, today, listOf(RoutineHistory.Move(0, 1)))!!
        repository.save(a, current, extended)
        val latest = repository.read().getValue(a)
        assertEquals(latest, current.merge(latest))
        assertFailsWith<IllegalArgumentException> { repository.save(a, latest, checked) }
        assertEquals(latest, repository.read().getValue(a))
    }
}
