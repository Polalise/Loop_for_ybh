/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.query
import org.isoron.platform.io.queryInt
import org.isoron.platform.io.run
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList

/** The caller owns the returned copy. No app database replacement is enabled here. */
internal class RestoredRoutines(val database: Database, val habits: HabitList)

internal fun stageRoutineRestore(
    copyBackup: () -> Database,
    copyTarget: () -> Database
): RestoredRoutines {
    val target = copyTarget()
    try {
        val source = copyBackup()
        try {
            target.historyTransaction {
                val incoming = source.validatedHabits()
                val existing = target.validatedHabits()
                for ((uuid, habit) in incoming) {
                    val local = existing[uuid] ?: continue
                    require(local.description == habit.description) { "Conflicting habit description" }
                }
                source.prepareHistoryCopy()
                target.prepareHistoryCopy()
                val repository = RoutineHistoryRepository(target)
                val before = repository.read()
                val imported = RoutineHistoryRepository(source).read()
                val merged = imported.mapValues { (uuid, history) ->
                    val result = before[uuid]?.merge(history) ?: history
                    result.model(uuid) { error("Read only") }
                    result
                }
                for (uuid in incoming.keys) {
                    // Legacy habits without history keep the model's default rules until the first edit.
                    if (uuid in before) require(uuid in imported)
                }

                val factory = SQLModelFactory(target)
                val habits = factory.buildHabitList()
                for ((uuid, data) in incoming) {
                    val id = existing[uuid]?.id
                    val model = factory.buildHabit()
                    SQLiteHabitList.copyTo(data.copy(id = id), model)
                    if (id == null) CreateHabitCommand(factory, habits, model).run()
                    else EditHabitCommand(habits, id, model).run()
                    val localId = requireNotNull(habits.getByUUID(uuid)?.id)
                    target.restoreEntries(source, requireNotNull(data.id), localId)
                }
                RoutineRepository(target).importFrom(source)
                source.query("SELECT id FROM RoutineProgramState") { row ->
                    target.run("INSERT OR IGNORE INTO RoutineProgramState(id) VALUES (?)") { bindText(1, row.getText(0)) }
                }
                for ((uuid, history) in merged) repository.append(uuid, before[uuid], history)
                require(repository.read() == before + merged)
                target.validatedHabits()
            }
        } finally {
            source.close()
        }
        val reloaded = SQLModelFactory(target).buildHabitList()
        reloaded.size()
        return RestoredRoutines(target, reloaded)
    } catch (failure: Throwable) {
        target.close()
        throw failure
    }
}

private fun Database.validatedHabits(): Map<String, HabitData> {
    require(getVersion() in 27..HISTORY_FORMAT)
    query("PRAGMA foreign_key_check") { throw IllegalArgumentException("Broken reference") }
    require(queryInt("SELECT count(*) FROM RoutineHabitMeta m LEFT JOIN Habits h ON h.uuid=m.habit_uuid WHERE h.id IS NULL") == 0)
    require(
        queryInt(
            """SELECT count(*) FROM Repetitions WHERE typeof(timestamp) != 'integer'
               OR typeof(value) != 'integer' OR value NOT BETWEEN -2147483648 AND 2147483647
               OR typeof(notes) NOT IN ('null','text')"""
        ) == 0
    )
    require(
        queryInt("SELECT EXISTS(SELECT 1 FROM Repetitions GROUP BY habit, timestamp HAVING count(*) > 1)") == 0
    ) { "Duplicate repetition timestamp for habit" }
    val habits = HabitRepository(this).findAll()
    return habits.associateBy { requireNotNull(it.uuid).also { uuid -> require(uuid.isNotBlank()) } }
        .also { require(it.size == habits.size) }
}

private fun Database.restoreEntries(source: Database, sourceId: Long, localId: Long) {
    source.query("SELECT timestamp, value, notes FROM Repetitions WHERE habit=?", sourceId.toString()) { row ->
        run(
            """INSERT INTO Repetitions(habit, timestamp, value, notes) VALUES (?, ?, ?, ?)
               ON CONFLICT(habit, timestamp) DO UPDATE SET value=excluded.value, notes=excluded.notes"""
        ) {
            bindLong(1, localId)
            bindLong(2, row.getLong(0))
            bindInt(3, row.getInt(1))
            val notes = row.getTextOrNull(2)
            if (notes == null) bindNull(4) else bindText(4, notes)
        }
    }
}
