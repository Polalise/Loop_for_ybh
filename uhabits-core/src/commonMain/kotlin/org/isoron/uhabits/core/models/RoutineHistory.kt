/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate

/** Each chain starts with an undated baseline. Daily habit entries belong to the caller. */
class RoutineHistory(
    versions: Map<String, List<Version>>,
    checks: Map<Check, Boolean> = emptyMap(),
    private val newId: () -> String
) {
    data class Exercise(
        val source: String,
        val name: String,
        val prescription: String,
        val guidance: String? = null,
        val rest: String? = null
    ) {
        private fun validatedCounts(): MatchResult {
            val match = requireNotNull(pattern.matchEntire(prescription))
            for (count in listOf(match.groupValues[1], match.groupValues[3])) {
                val low = count.substringBefore('~').toInt()
                require(low > 0 && low <= count.substringAfter('~').toInt())
            }
            return match
        }

        internal fun validateStoredCounts() {
            if (pattern.matches(prescription)) validatedCounts()
        }

        internal fun validateChangeFrom(old: Exercise) {
            if (this == old) return
            require(old.copy(prescription = prescription) == this)
            val (_, separator, _, suffix) = validatedCounts().destructured
            val (_, oldSeparator, _, oldSuffix) = old.validatedCounts().destructured
            require(separator == oldSeparator && suffix == oldSuffix)
        }

        internal fun withCounts(sets: IntRange?, reps: IntRange?): Exercise {
            val (oldSets, separator, oldReps, suffix) = validatedCounts().destructured
            return copy(
                prescription = (sets?.formatted() ?: oldSets) + separator +
                    (reps?.formatted() ?: oldReps) + suffix
            )
        }

        private fun IntRange.formatted(): String {
            require(first > 0 && first <= last)
            return if (first == last) "$first" else "$first~$last"
        }

        private companion object {
            const val COUNT = """(\d+(?:~\d+)?)"""
            val pattern = Regex("""${COUNT}(\s*세트\s*×\s*(?:각 다리\s+)?)${COUNT}(\s*회(?:\s*\(.*\))?)""")
        }
    }

    data class Row(val exerciseId: String, val exercise: Exercise)
    data class Section(val title: String, val body: String)
    data class Version(
        val versionId: String,
        val parentId: String?,
        val effectiveFrom: LocalDate?,
        val weekdays: Set<DayOfWeek>,
        val rows: List<Row>,
        val description: String,
        val introduction: String,
        val sections: List<Section>
    ) {
        fun isDue(day: LocalDate) = day.dayOfWeek in weekdays

        internal fun snapshot() = copy(weekdays = weekdays.toSet(), rows = rows.toList(), sections = sections.toList())
    }

    data class Check(val uuid: String, val day: LocalDate, val exerciseId: String)

    sealed class Operation
    data class Schedule(val days: Set<DayOfWeek>) : Operation()
    data class Move(val from: Int, val to: Int) : Operation()
    data class Counts(val index: Int, val sets: IntRange? = null, val reps: IntRange? = null) : Operation()
    data class Add(val exercise: Exercise) : Operation()
    data class Replace(val index: Int, val exercise: Exercise) : Operation()
    data class Remove(val index: Int) : Operation()
    object Cancel : Operation()

    private val chains = versions.mapValues { (uuid, chain) ->
        require(uuid.isNotBlank() && chain.isNotEmpty())
        val ids = mutableSetOf<String>()
        val seenRows = mutableSetOf<String>()
        var previous: Version? = null
        chain.map { version ->
            val parent = previous
            require(version.versionId.isNotBlank() && ids.add(version.versionId))
            require(version.parentId == parent?.versionId)
            val date = version.effectiveFrom
            if (parent == null) require(date == null)
            else require(date != null && parent.effectiveFrom?.let { it <= date } != false)
            val rows = version.rows.map { it.exerciseId }
            require(rows.none { it.isBlank() } && rows.distinct().size == rows.size)
            val active = parent?.rows.orEmpty().associate { it.exerciseId to it.exercise }
            require(active.isEmpty() || rows.isNotEmpty())
            for ((id, exercise) in version.rows) {
                val old = active[id]
                if (old == null) require(id !in seenRows)
                else exercise.validateChangeFrom(old)
            }
            seenRows.addAll(rows)
            previous = version
            version.snapshot()
        }
    }
    private val storedChecks = checks.toMap()

    init {
        for (key in storedChecks.keys) {
            // A later save on the same day can retire a previously checked row.
            val chain = requireNotNull(chains[key.uuid])
            require(chain.withIndex().any { (index, version) ->
                val end = chain.getOrNull(index + 1)?.effectiveFrom
                (version.effectiveFrom == null || version.effectiveFrom <= key.day) &&
                    (end == null || key.day <= end) && version.rows.any { it.exerciseId == key.exerciseId }
            })
        }
    }

    fun versions(uuid: String) = chains.getValue(uuid).map { it.snapshot() }

    fun resolve(uuid: String, day: LocalDate) = chains.getValue(uuid).last {
        it.effectiveFrom == null || it.effectiveFrom <= day
    }.snapshot()

    fun check(key: Check): Boolean? = storedChecks[key]

    internal fun checks(uuid: String) = storedChecks.filterKeys { it.uuid == uuid }

    fun setChecked(key: Check, checked: Boolean): RoutineHistory {
        require(resolve(key.uuid, key.day).rows.any { it.exerciseId == key.exerciseId })
        return RoutineHistory(chains, storedChecks + (key to checked), newId)
    }

    /** Null indicates a head/date conflict. Invalid operations throw before publishing a version. */
    fun edit(uuid: String, expectedHead: String, localToday: LocalDate, operations: List<Operation>): RoutineHistory? {
        val chain = chains[uuid] ?: return null
        val head = chain.last()
        if (head.versionId != expectedHead || head.effectiveFrom?.let { it > localToday } == true) return null
        if (operations.isEmpty() || Cancel in operations) return this
        var weekdays = head.weekdays
        val rows = head.rows.toMutableList()
        val used = chain.flatMap { it.rows }.mapTo(mutableSetOf()) { it.exerciseId }

        fun newRow(exercise: Exercise): Row {
            require(exercise.name.isNotBlank())
            exercise.withCounts(null, null)
            val id = newId()
            require(id.isNotBlank() && used.add(id))
            return Row(id, exercise)
        }

        for (op in operations) {
            when (op) {
                is Schedule -> weekdays = op.days.toSet()
                is Move -> {
                    require(op.from in rows.indices && op.to in rows.indices)
                    rows.add(op.to, rows.removeAt(op.from))
                }
                is Counts -> {
                    require(op.index in rows.indices && (op.sets != null || op.reps != null))
                    val row = rows[op.index]
                    rows[op.index] = row.copy(exercise = row.exercise.withCounts(op.sets, op.reps))
                }
                is Add -> rows.add(newRow(op.exercise))
                is Replace -> {
                    require(op.index in rows.indices)
                    rows[op.index] = newRow(op.exercise)
                }
                is Remove -> {
                    require(op.index in rows.indices && rows.size > 1)
                    rows.removeAt(op.index)
                }
                Cancel -> return this
            }
        }
        val next = head.copy(
            versionId = newId(), parentId = head.versionId, effectiveFrom = localToday,
            weekdays = weekdays, rows = rows
        )
        return RoutineHistory(chains + (uuid to (chain + next)), storedChecks, newId)
    }

    companion object {
        fun baseline(
            uuid: String,
            frequency: Frequency,
            description: String,
            exercises: List<Exercise>,
            introduction: String = "",
            sections: List<Section> = emptyList(),
            newId: () -> String
        ): Version {
            val days = when (uuid) {
                "5b424800000040008000000000000101" -> setOf(DayOfWeek.MONDAY)
                "5b424800000040008000000000000102" -> setOf(DayOfWeek.TUESDAY)
                "5b424800000040008000000000000103" -> setOf(DayOfWeek.THURSDAY)
                "5b424800000040008000000000000104" -> setOf(DayOfWeek.SATURDAY)
                else -> if (frequency == Frequency.DAILY) DayOfWeek.values().toSet() else emptySet()
            }
            return Version(
                newId(), null, null, days, exercises.map { Row(newId(), it) },
                description, introduction, sections.toList()
            )
        }
    }
}
