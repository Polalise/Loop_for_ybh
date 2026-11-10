package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.PreparedStatement
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.run
import org.isoron.platform.io.withStatement

data class HabitData(
    var id: Long? = null,
    var name: String = "",
    var description: String = "",
    var question: String = "",
    var freqNum: Int = 1,
    var freqDen: Int = 1,
    var color: Int = 0,
    var position: Int = 0,
    var reminderHour: Int? = null,
    var reminderMin: Int? = null,
    var reminderDays: Int = 0,
    var highlight: Int = 0,
    var archived: Int = 0,
    var type: Int = 0,
    var targetValue: Double = 0.0,
    var targetType: Int = 0,
    var unit: String = "",
    var uuid: String? = null
)

/** Every call uses its own statement, so a background task and the main thread never share bindings. */
class HabitRepository(private val db: Database) {
    fun findAll(): List<HabitData> = db.withStatement(FIND_ALL) { stmt ->
        val results = mutableListOf<HabitData>()
        while (stmt.step() == StepResult.ROW) {
            results.add(readRow(stmt))
        }
        results
    }

    fun insert(data: HabitData): Long {
        val id = data.id
        if (id != null) {
            db.withStatement(INSERT_WITH_ID) { stmt ->
                stmt.bindLong(1, id)
                bindForInsert(stmt, data, offset = 1)
                stmt.step()
            }
            return id
        }
        return db.insert(INSERT) { stmt -> bindForInsert(stmt, data) }
    }

    fun update(data: HabitData) {
        val id = requireNotNull(data.id) { "Habit has no id" }
        db.withStatement(UPDATE) { stmt ->
            bindForInsert(stmt, data)
            stmt.bindLong(18, id)
            stmt.step()
        }
    }

    fun delete(id: Long) {
        db.withStatement(DELETE) { stmt ->
            stmt.bindLong(1, id)
            stmt.step()
        }
    }

    fun execSQL(sql: String) = db.run(sql)

    fun execSQL(sql: String, bind: PreparedStatement.() -> Unit) = db.run(sql, bind)

    private fun bindForInsert(stmt: PreparedStatement, data: HabitData, offset: Int = 0) {
        val o = offset
        stmt.bindText(1 + o, data.name)
        stmt.bindText(2 + o, data.description)
        stmt.bindText(3 + o, data.question)
        stmt.bindInt(4 + o, data.freqNum)
        stmt.bindInt(5 + o, data.freqDen)
        stmt.bindInt(6 + o, data.color)
        stmt.bindInt(7 + o, data.position)
        if (data.reminderHour != null) stmt.bindInt(8 + o, data.reminderHour!!) else stmt.bindNull(8 + o)
        if (data.reminderMin != null) stmt.bindInt(9 + o, data.reminderMin!!) else stmt.bindNull(9 + o)
        stmt.bindInt(10 + o, data.reminderDays)
        stmt.bindInt(11 + o, data.highlight)
        stmt.bindInt(12 + o, data.archived)
        stmt.bindInt(13 + o, data.type)
        stmt.bindReal(14 + o, data.targetValue)
        stmt.bindInt(15 + o, data.targetType)
        stmt.bindText(16 + o, data.unit)
        if (data.uuid != null) stmt.bindText(17 + o, data.uuid!!) else stmt.bindNull(17 + o)
    }

    private fun readRow(stmt: PreparedStatement): HabitData {
        return HabitData(
            id = stmt.getLong(0),
            name = stmt.getText(1),
            description = stmt.getText(2),
            question = stmt.getText(3),
            freqNum = stmt.getInt(4),
            freqDen = stmt.getInt(5),
            color = stmt.getInt(6),
            position = stmt.getInt(7),
            reminderHour = stmt.getIntOrNull(8),
            reminderMin = stmt.getIntOrNull(9),
            reminderDays = stmt.getInt(10),
            highlight = stmt.getInt(11),
            archived = stmt.getInt(12),
            type = stmt.getInt(13),
            targetValue = stmt.getReal(14),
            targetType = stmt.getInt(15),
            unit = stmt.getText(16),
            uuid = stmt.getTextOrNull(17)
        )
    }

    private companion object {
        const val FIND_ALL = """SELECT id, name, description, question, freq_num, freq_den, color,
               position, reminder_hour, reminder_min, reminder_days, highlight,
               archived, type, target_value, target_type, unit, uuid
               FROM Habits ORDER BY position"""
        const val INSERT = """INSERT INTO Habits(name, description, question, freq_num, freq_den,
               color, position, reminder_hour, reminder_min, reminder_days,
               highlight, archived, type, target_value, target_type, unit, uuid)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""
        const val INSERT_WITH_ID = """INSERT INTO Habits(id, name, description, question, freq_num, freq_den,
               color, position, reminder_hour, reminder_min, reminder_days,
               highlight, archived, type, target_value, target_type, unit, uuid)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""
        const val UPDATE = """UPDATE Habits SET name=?, description=?, question=?, freq_num=?,
               freq_den=?, color=?, position=?, reminder_hour=?, reminder_min=?,
               reminder_days=?, highlight=?, archived=?, type=?, target_value=?,
               target_type=?, unit=?, uuid=? WHERE id=?"""
        const val DELETE = "DELETE FROM Habits WHERE id = ?"
    }
}
