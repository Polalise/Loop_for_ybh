/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.Process
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.io.query
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.io.File

/** Construct only after the real home bootstrap and project sheet have settled. */
internal class ProjectCreationFixture(private val context: HabitsApplication, label: String) {
    init {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(!PcSync.get(context).isConfigured)
    }

    private val app = context.component
    private val database = (app.modelFactory as SQLModelFactory).database
    private val repository = RoutineRepository(database)
    private val before = snapshot()
    private val ownedUuids = linkedSetOf<String>()
    private val proof = File(context.getExternalFilesDir(null), "project-$label-fixture-${Process.myPid()}.jsonl")

    init {
        record("after_bootstrap_baseline", before)
    }

    fun awaitCreated(): Habit {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        // Dialog dismissal signals completion; do not wait for the expected target value.
        val closed = device.wait(Until.gone(By.res("android", "button1")), 5000) == true
        val after = snapshot()
        val added = after.rows.keys - before.rows.keys
        ownedUuids.addAll(added)
        record("after_creation", after)
        assertTrue("Creation dialog must finish", closed)
        assertEquals("Exactly one UUID must be created by this action", 1, added.size)
        val uuid = added.single()
        val habit = app.habitList.getByUUID(uuid)
        assertNotNull("Created database UUID must exist in the model", habit)
        assertEquals("project", repository.categoryFor(uuid))
        return habit!!
    }

    fun assertPersisted(habit: Habit, name: String, type: HabitType, unit: String, target: Double) {
        val state = snapshot()
        val row = requireNotNull(state.rows[requireNotNull(habit.uuid)])
        fun field(name: String) = row[state.columns.indexOf(name)]
        assertEquals(name, field("name"))
        assertEquals(type.value, field("type")!!.toInt())
        assertEquals(unit, field("unit"))
        assertEquals(target, field("target_value")!!.toDouble(), 0.0)
        assertEquals("project", field("category_id"))
        record("persisted_fields_asserted", state)
    }

    fun close() {
        ownedUuids.forEach { uuid ->
            app.habitList.getByUUID(uuid)?.let {
                repository.assign(uuid, null)
                app.habitList.remove(it)
            }
        }
        val after = snapshot()
        record("after_owned_cleanup", after)
        assertEquals("Baseline habit fields and categories must survive", before.rows, after.rows)
        assertEquals("Bootstrap state must survive", before.programState, after.programState)
    }

    private data class Snapshot(
        val columns: List<String>,
        val rows: Map<String, List<String?>>,
        val programState: List<String>
    )

    private fun snapshot(): Snapshot {
        val columns = mutableListOf<String>()
        database.query("PRAGMA table_info(Habits)") { columns.add(it.getText(1)) }
        val uuidIndex = columns.indexOf("uuid")
        check(uuidIndex >= 0)
        val rows = linkedMapOf<String, List<String?>>()
        database.query("SELECT h.*,m.category_id FROM Habits h LEFT JOIN RoutineHabitMeta m ON h.uuid=m.habit_uuid ORDER BY h.uuid") {
            rows[it.getText(uuidIndex)] = (0..columns.size).map { index -> it.getTextOrNull(index) }
        }
        val program = mutableListOf<String>()
        database.query("SELECT id FROM RoutineProgramState ORDER BY id") { program.add(it.getText(0)) }
        return Snapshot(columns + "category_id", rows, program)
    }

    private fun record(stage: String, state: Snapshot) {
        proof.appendText(
            JSONObject().put("stage", stage).put("pid", Process.myPid()).put("uptimeMs", SystemClock.uptimeMillis())
                .put("columns", JSONArray(state.columns)).put("ownedUUIDs", JSONArray(ownedUuids.toList()))
                .put("rows", JSONObject(state.rows.mapValues { JSONArray(it.value) }))
                .put("programState", JSONArray(state.programState)).toString() + "\n"
        )
    }
}
