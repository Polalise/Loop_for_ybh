package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.run
import org.isoron.platform.io.withStatement

data class EntryData(
    var id: Long? = null,
    var habitId: Long? = null,
    var timestamp: Long = 0,
    var value: Int = 0,
    var notes: String = ""
)

/** Every call uses its own statement, so a background task and the main thread never share bindings. */
class EntryRepository(private val db: Database) {
    fun findAllByHabitId(habitId: Long): List<EntryData> = db.withStatement(FIND_ALL_BY_HABIT) { stmt ->
        stmt.bindLong(1, habitId)
        val results = mutableListOf<EntryData>()
        while (stmt.step() == StepResult.ROW) {
            results.add(
                EntryData(
                    id = stmt.getLong(0),
                    habitId = stmt.getLong(1),
                    timestamp = stmt.getLong(2),
                    value = stmt.getInt(3),
                    notes = stmt.getTextOrNull(4) ?: ""
                )
            )
        }
        results
    }

    fun insert(data: EntryData): Long {
        val habitId = requireNotNull(data.habitId) { "Entry has no habit" }
        return db.insert(INSERT) { stmt ->
            stmt.bindLong(1, habitId)
            stmt.bindLong(2, data.timestamp)
            stmt.bindInt(3, data.value)
            stmt.bindText(4, data.notes)
        }
    }

    fun deleteByHabitIdAndTimestamp(habitId: Long, timestamp: Long) {
        db.withStatement(DELETE_BY_HABIT_AND_TIMESTAMP) { stmt ->
            stmt.bindLong(1, habitId)
            stmt.bindLong(2, timestamp)
            stmt.step()
        }
    }

    fun deleteByHabitId(habitId: Long) {
        db.withStatement(DELETE_BY_HABIT) { stmt ->
            stmt.bindLong(1, habitId)
            stmt.step()
        }
    }

    fun execSQL(sql: String) = db.run(sql)

    private companion object {
        const val FIND_ALL_BY_HABIT = "SELECT id, habit, timestamp, value, notes FROM Repetitions WHERE habit = ? ORDER BY timestamp DESC"
        const val INSERT = "INSERT INTO Repetitions(habit, timestamp, value, notes) VALUES (?, ?, ?, ?)"
        const val DELETE_BY_HABIT_AND_TIMESTAMP = "DELETE FROM Repetitions WHERE habit = ? AND timestamp = ?"
        const val DELETE_BY_HABIT = "DELETE FROM Repetitions WHERE habit = ?"
    }
}
