/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.query
import org.isoron.platform.io.run
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.RoutineHistory
import org.isoron.uhabits.core.models.RoutineHistory.Check
import org.isoron.uhabits.core.models.RoutineHistory.Exercise
import org.isoron.uhabits.core.models.RoutineHistory.Row
import org.isoron.uhabits.core.models.RoutineHistory.Section
import org.isoron.uhabits.core.models.RoutineHistory.Version

internal data class StoredCheck(val version: String, val checked: Boolean)

internal data class StoredHistory(
    val versions: List<Version>,
    val checks: Map<Check, StoredCheck>
) {
    fun model(uuid: String, newId: () -> String): RoutineHistory {
        val model = RoutineHistory(mapOf(uuid to versions), checks.mapValues { it.value.checked }, newId)
        val indices = versions.mapIndexed { index, v -> v.versionId to index }.toMap()
        for ((key, check) in checks) {
            val index = indices.getValue(check.version)
            val version = versions[index]
            require(key.uuid == uuid && version.rows.any { it.exerciseId == key.exerciseId })
            require(version.effectiveFrom?.let { it > key.day } != true)
            require(versions.getOrNull(index + 1)?.effectiveFrom?.let { it < key.day } != true)
        }
        for (version in versions) {
            for (row in version.rows) row.exercise.validateStoredCounts()
        }
        return model
    }

    fun merge(incoming: StoredHistory): StoredHistory {
        val common = minOf(versions.size, incoming.versions.size)
        require(versions.take(common) == incoming.versions.take(common))
        for ((key, value) in incoming.checks) require(key !in checks || checks[key] == value)
        return StoredHistory(versions + incoming.versions.drop(common), checks + incoming.checks)
    }
}

internal class RoutineHistoryRepository(private val db: Database) {
    /** Legacy habits need no fabricated exercise IDs. The caller supplies parsed rows on first edit. */
    fun load(uuid: String, exercises: List<Exercise>, newId: () -> String): RoutineHistory = db.historyTransaction {
        read()[uuid]?.let { return@historyTransaction it.model(uuid, newId) }
        val habit = HabitRepository(db).findAll().single { it.uuid == uuid }
        val baseline = RoutineHistory.baseline(
            uuid, Frequency(habit.freqNum, habit.freqDen), habit.description, exercises, newId = newId
        )
        RoutineHistory(mapOf(uuid to listOf(baseline)), newId = newId)
    }

    fun read(): Map<String, StoredHistory> = db.historyTransaction {
        if (db.getVersion() == 27) return@historyTransaction emptyMap()
        require(db.getVersion() == HISTORY_FORMAT)
        val rows = mutableMapOf<Pair<String, String>, MutableList<Row>>()
        db.query("SELECT uuid, version, exercise, position, source, name, prescription, guidance, rest FROM RoutineRows ORDER BY position") {
            val list = rows.getOrPut(it.getText(0) to it.getText(1)) { mutableListOf() }
            require(it.getText(3) == list.size.toString())
            val exercise = Exercise(it.getText(4), it.getText(5), it.getText(6), it.getTextOrNull(7), it.getTextOrNull(8))
            list.add(Row(it.getText(2), exercise))
        }
        val chains = mutableMapOf<String, MutableList<Version>>()
        db.query("SELECT uuid, version, sequence, parent, effective, weekdays, description, introduction, sections, rowCount FROM RoutineVersions ORDER BY sequence") {
            val uuid = it.getText(0)
            val version = it.getText(1)
            val chain = chains.getOrPut(uuid) { mutableListOf() }
            require(it.getText(2) == chain.size.toString())
            val items = rows.remove(uuid to version).orEmpty()
            require(it.getText(9) == items.size.toString())
            val days = it.getText(5)
            require(days.length == 7 && days.all { bit -> bit == '0' || bit == '1' })
            chain.add(
                Version(
                    version, it.getTextOrNull(3), it.getTextOrNull(4)?.let(::date),
                    DayOfWeek.values().filter { day -> days[day.ordinal] == '1' }.toSet(),
                    items, it.getText(6), it.getText(7), decodeSections(it.getText(8))
                )
            )
        }
        require(rows.isEmpty())
        val checks = mutableMapOf<String, MutableMap<Check, StoredCheck>>()
        db.query("SELECT uuid, day, exercise, version, checked FROM RoutineChecks") {
            val key = Check(it.getText(0), date(it.getText(1)), it.getText(2))
            val values = checks.getOrPut(key.uuid) { mutableMapOf() }
            require(key !in values && it.getText(4) in listOf("0", "1"))
            values[key] = StoredCheck(it.getText(3), it.getInt(4) == 1)
        }
        val habits = HabitRepository(db).findAll().groupBy { it.uuid }
        require(chains.keys.containsAll(checks.keys))
        chains.mapValues { (uuid, chain) ->
            require(habits[uuid]?.single()?.description == chain.first().description)
            StoredHistory(chain, checks[uuid].orEmpty()).also { it.model(uuid) { error("Read only") } }
        }
    }

    fun save(uuid: String, expected: StoredHistory?, next: RoutineHistory) = db.historyTransaction {
        require(db.getVersion() == HISTORY_FORMAT && read()[uuid] == expected)
        val chain = next.versions(uuid)
        val previous = expected?.checks.orEmpty()
        val checks = next.checks(uuid).mapValues { (key, value) ->
            previous[key]?.takeIf { it.checked == value } ?: StoredCheck(
                chain.last {
                    (it.effectiveFrom == null || it.effectiveFrom <= key.day) &&
                        it.rows.any { row -> row.exerciseId == key.exerciseId }
                }.versionId, value
            )
        }
        require(checks.keys.containsAll(previous.keys))
        val candidate = StoredHistory(chain, checks)
        candidate.model(uuid) { error("Read only") }
        append(uuid, expected, candidate)
        require(read()[uuid] == candidate)
    }

    /** Caller owns the transaction and has checked the expected snapshot. */
    internal fun append(uuid: String, old: StoredHistory?, next: StoredHistory) {
        val size = old?.versions?.size ?: 0
        require(next.versions.take(size) == old?.versions.orEmpty())
        for (index in size until next.versions.size) {
            val v = next.versions[index]
            val days = DayOfWeek.values().joinToString("") { if (it in v.weekdays) "1" else "0" }
            val sections = v.sections.joinToString("") { "${it.title.length}:${it.title}${it.body.length}:${it.body}" }
            insert(
                "RoutineVersions", uuid, v.versionId, index.toString(), v.parentId, v.effectiveFrom?.toCSVString(),
                days, v.description, v.introduction, sections, v.rows.size.toString()
            )
            for ((position, row) in v.rows.withIndex()) {
                val e = row.exercise
                insert(
                    "RoutineRows", uuid, v.versionId, row.exerciseId, position.toString(),
                    e.source, e.name, e.prescription, e.guidance, e.rest
                )
            }
        }
        for ((key, value) in next.checks) {
            if (old?.checks?.get(key) == value) continue
            insert("RoutineChecks", uuid, key.day.toCSVString(), key.exerciseId, value.version, if (value.checked) "1" else "0")
        }
    }

    private fun insert(table: String, vararg values: String?) {
        val verb = if (table == "RoutineChecks") "INSERT OR REPLACE" else "INSERT"
        db.run("$verb INTO $table VALUES (${values.joinToString { "?" }})") {
            values.forEachIndexed { i, value -> if (value == null) bindNull(i + 1) else bindText(i + 1, value) }
        }
    }

    private fun date(text: String): LocalDate {
        require(text.matches(Regex("""\d{4}-\d{2}-\d{2}""")))
        val (year, month, day) = text.split("-").map { it.toInt() }
        require(month in 1..12 && day in 1..31)
        return LocalDate(year, month, day).also { require(it.toCSVString() == text) }
    }

    private fun decodeSections(text: String): List<Section> {
        var offset = 0
        fun field(): String {
            val separator = text.indexOf(':', offset)
            require(separator > offset)
            val length = text.substring(offset, separator).toInt()
            offset = separator + 1
            require(length in 0..text.length - offset)
            return text.substring(offset, offset + length).also { offset += length }
        }
        return buildList {
            while (offset < text.length) add(Section(field(), field()))
        }
    }
}
