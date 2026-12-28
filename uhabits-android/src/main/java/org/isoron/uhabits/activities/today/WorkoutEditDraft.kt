/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import org.isoron.uhabits.activities.today.RoutineDescription.Exercise

/** Indices refer to the current order within this draft only. */
internal class WorkoutEditDraft(description: RoutineDescription) {
    private val original = description.copy(
        exercises = description.exercises.toList(),
        sections = description.sections.toList()
    )
    private val rows = original.exercises.toMutableList()

    init {
        require(rows.isNotEmpty())
    }

    val preview: RoutineDescription
        get() = original.copy(exercises = rows.toList(), sections = original.sections.toList())

    fun add(exercise: Exercise) {
        rows.add(exercise.validated())
    }

    fun remove(index: Int) {
        require(index in rows.indices && rows.size > 1)
        rows.removeAt(index)
    }

    fun replace(index: Int, exercise: Exercise) {
        require(index in rows.indices)
        rows[index] = exercise.validated()
    }

    fun edit(index: Int, sets: IntRange? = null, reps: IntRange? = null) {
        require(index in rows.indices && (sets != null || reps != null))
        val exercise = rows[index]
        val match = exercise.counts()
        val (oldSets, separator, oldReps, suffix) = match.destructured
        val prescription = (sets?.formatCount() ?: oldSets) + separator +
            (reps?.formatCount() ?: oldReps) + suffix
        rows[index] = exercise.copy(prescription = prescription)
    }

    /** The destination is the final index for both dragging and one-step moves. */
    fun move(from: Int, to: Int) {
        require(from in rows.indices && to in rows.indices)
        rows.add(to, rows.removeAt(from))
    }

    fun cancel() {
        rows.clear()
        rows.addAll(original.exercises)
    }

    private fun Exercise.validated(): Exercise {
        require(name.isNotBlank())
        counts()
        return this
    }

    // Leave unknown original prescriptions intact unless the caller explicitly replaces them.
    private fun Exercise.counts(): MatchResult {
        val match = requireNotNull(prescriptionPattern.matchEntire(prescription))
        for (group in listOf(1, 3)) {
            val count = match.groupValues[group]
            val first = count.substringBefore('~').toInt()
            val last = count.substringAfter('~').toInt()
            require(first > 0 && last >= first)
        }
        return match
    }

    private fun IntRange.formatCount(): String {
        require(first > 0 && !isEmpty())
        return if (first == last) "$first" else "$first~$last"
    }

    private companion object {
        const val COUNT = """(\d+(?:~\d+)?)"""
        val prescriptionPattern = Regex("""${COUNT}(\s*세트\s*×\s*(?:각 다리\s+)?)${COUNT}(\s*회(?:\s*\(.*\))?)""")
    }
}
