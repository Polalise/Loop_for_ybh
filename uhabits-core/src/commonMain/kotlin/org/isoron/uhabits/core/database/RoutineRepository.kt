/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.query
import org.isoron.platform.io.querySingle
import org.isoron.platform.io.run
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.ModelFactory
import org.isoron.uhabits.core.models.PaletteColor

data class RoutineCategory(val id: String, val name: String)

class RoutineRepository(private val db: Database) {
    fun needsWorkoutUpgrade() = db.querySingle("SELECT id FROM RoutineProgramState WHERE id = 'home4-v1'") { it.getText(0) } == null

    /** Apply the approved program once. A later user deletion/archive must remain respected. */
    fun upgradeWorkoutProgram(factory: ModelFactory, habits: HabitList) {
        if (!needsWorkoutUpgrade()) return
        installStarter(factory, habits)
        for (index in 1..5) {
            habits.getByUUID("5b42480000004000800000000000000$index")?.let {
                it.isArchived = true
                habits.update(it)
            }
        }
        db.run("INSERT OR IGNORE INTO RoutineProgramState VALUES ('home4-v1')")
    }

    /** Data-only category creation; viewing the dashboard never seeds routines. */
    fun ensureProjectCategory() {
        db.run("INSERT OR IGNORE INTO RoutineCategories(id, name, position) SELECT 'project', '프로젝트', COALESCE(MAX(position), -1) + 1 FROM RoutineCategories")
    }

    fun categories(): List<RoutineCategory> {
        val result = mutableListOf<RoutineCategory>()
        db.query("SELECT id, name FROM RoutineCategories ORDER BY position, id") {
            result.add(RoutineCategory(it.getText(0), it.getText(1)))
        }
        return result
    }

    fun categoryFor(uuid: String): String? = db.querySingle(
        "SELECT category_id FROM RoutineHabitMeta WHERE habit_uuid = ?", uuid
    ) { it.getText(0) }

    fun assign(uuid: String, category: String?) {
        if (category == null) {
            db.run("DELETE FROM RoutineHabitMeta WHERE habit_uuid = ?") { bindText(1, uuid) }
        } else {
            require(categories().any { it.id == category })
            db.run("INSERT OR REPLACE INTO RoutineHabitMeta(habit_uuid, category_id) VALUES (?, ?)") {
                bindText(1, uuid)
                bindText(2, category)
            }
        }
    }

    /** Stable UUIDs make partial installs and repeated installs safe to resume. */
    fun installStarter(factory: ModelFactory, habits: HabitList): Int {
        data class Item(val uuid: String, val category: String, val name: String, val notes: String, val num: Int, val den: Int, val color: Int)
        val items = mutableListOf<Item>()
        db.query("SELECT habit_uuid, category_id, name, description, freq_num, freq_den, color FROM RoutineTemplateItems WHERE template_id = 'starter' ORDER BY position") {
            items.add(Item(it.getText(0), it.getText(1), it.getText(2), it.getText(3), it.getInt(4), it.getInt(5), it.getInt(6)))
        }
        var added = 0
        for (item in items) {
            if (habits.getByUUID(item.uuid) == null) {
                val habit = factory.buildHabit().apply {
                    uuid = item.uuid
                    name = item.name
                    description = item.notes
                    question = "계획한 운동을 수행했나요?"
                    frequency = Frequency(item.num, item.den)
                    color = PaletteColor(item.color)
                }
                habits.add(habit)
                habit.recompute()
                added++
            }
            // A repeated installation must preserve a user's chosen category.
            db.run("INSERT OR IGNORE INTO RoutineHabitMeta(habit_uuid, category_id) VALUES (?, ?)") {
                bindText(1, item.uuid)
                bindText(2, item.category)
            }
        }
        return added
    }

    /** UUID links survive the importer's habit-ID remapping. */
    fun importFrom(source: Database) {
        source.query("SELECT id, name, position FROM RoutineCategories") { row ->
            db.run("INSERT OR REPLACE INTO RoutineCategories(id, name, position) VALUES (?, ?, ?)") {
                bindText(1, row.getText(0)); bindText(2, row.getText(1)); bindInt(3, row.getInt(2))
            }
        }
        source.query("SELECT id, name FROM RoutineTemplates") { row ->
            db.run("INSERT OR REPLACE INTO RoutineTemplates(id, name) VALUES (?, ?)") {
                bindText(1, row.getText(0)); bindText(2, row.getText(1))
            }
        }
        source.query("SELECT id, template_id, habit_uuid, category_id, name, description, freq_num, freq_den, color, position FROM RoutineTemplateItems") { row ->
            db.run("INSERT OR REPLACE INTO RoutineTemplateItems VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)") {
                for (i in 0..5) bindText(i + 1, row.getText(i))
                for (i in 6..9) bindInt(i + 1, row.getInt(i))
            }
        }
        source.query("SELECT m.habit_uuid, m.category_id FROM RoutineHabitMeta m JOIN Habits h ON h.uuid = m.habit_uuid") { row ->
            assign(row.getText(0), row.getText(1))
        }
    }

    companion object {
        /** Program weekdays are advisory: make-up workouts may still be recorded on other days. */
        fun workoutDay(uuid: String?): DayOfWeek? = when (uuid) {
            "5b424800000040008000000000000101" -> DayOfWeek.MONDAY
            "5b424800000040008000000000000102" -> DayOfWeek.TUESDAY
            "5b424800000040008000000000000103" -> DayOfWeek.THURSDAY
            "5b424800000040008000000000000104" -> DayOfWeek.SATURDAY
            else -> null
        }

        fun isWorkoutDue(uuid: String?, date: LocalDate) = workoutDay(uuid) == date.dayOfWeek
    }
}
