/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import org.isoron.uhabits.activities.today.RoutineDescription.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkoutEditDraftTest {
    private val source = """
        하체와 상체
        1. 푸쉬업 — 3세트 × 6~12회 (가슴)
        2. 런지 — 1~2세트 × 각 다리 8~12회 (하체 균형·둔근)
        3. 푸쉬업 — 자유 형식  그대로

        4. 수행 방법
        - 푸쉬업: 안내
        | 운동 | 휴식 |
        |---|---|
        | 푸쉬업 | 2분 |
    """.trimIndent()
    private val original = RoutineDescription.parse(source)
    private val draft = WorkoutEditDraft(original)
    private val pullUp = Exercise("풀업", "2세트 × 3~5회", null)

    @Test fun mixedEditsAndCancellationKeepSourceAndEarlierPreviewsIntact() {
        val (pushUp, lunge, custom) = original.exercises
        draft.replace(0, pullUp)
        assertEquals(listOf(pullUp, lunge, custom), draft.preview.exercises)
        draft.add(pushUp)
        draft.remove(2)
        draft.move(2, 0)
        draft.edit(1, sets = 3..4, reps = 6..6)
        val edited = draft.preview
        val expected = listOf(pushUp, pullUp.copy(prescription = "3~4세트 × 6회"), lunge)
        assertEquals(original.copy(exercises = expected), edited)
        assertEquals(RoutineDescription.parse(source), original)
        draft.cancel()
        assertEquals(original, draft.preview)
        assertEquals(expected, edited.exercises)
    }

    @Test fun dragAndSingleStepsDistinguishEvenIdenticalRowsByPosition() {
        val (first, second, third) = original.exercises
        draft.add(first)
        draft.move(0, 3)
        assertEquals(listOf(second, third, first, first), draft.preview.exercises)
        draft.edit(2, reps = 7..9)
        val changed = first.copy(prescription = "3세트 × 7~9회 (가슴)")
        draft.move(2, 1)
        assertEquals(listOf(second, changed, third, first), draft.preview.exercises)
        draft.move(1, 2)
        draft.move(0, 0)
        assertEquals(listOf(second, third, changed, first), draft.preview.exercises)
    }

    @Test fun partialEditsKeepOtherRangeQualifierAndMuscleNotes() {
        val lunge = original.exercises[1]
        draft.edit(1, reps = 10..15)
        assertEquals(lunge.copy(prescription = "1~2세트 × 각 다리 10~15회 (하체 균형·둔근)"), draft.preview.exercises[1])
        draft.edit(1, sets = 4..4)
        assertEquals(lunge.copy(prescription = "4세트 × 각 다리 10~15회 (하체 균형·둔근)"), draft.preview.exercises[1])
        assertEquals(original.exercises[2], draft.preview.exercises[2])
    }

    @Test fun invalidOperationsLeaveTheDraftUnchanged() {
        fun reject(action: () -> Unit) {
            assertThrows(IllegalArgumentException::class.java) { action() }
            assertEquals(original, draft.preview)
        }
        for (bad in listOf(-1, 3)) {
            reject { draft.move(0, bad) }
            reject { draft.move(bad, 0) }
            reject { draft.remove(bad) }
            reject { draft.edit(bad, sets = 1..2) }
            reject { draft.replace(bad, pullUp) }
        }
        reject { draft.add(pullUp.copy(name = " ")) }
        reject { draft.add(pullUp.copy(prescription = "")) }
        reject { draft.replace(0, pullUp.copy(prescription = "0세트 × 3회")) }
        reject { draft.add(pullUp.copy(prescription = "2세트 × 7~5회")) }
        reject { draft.edit(0, sets = 0..1) }
        reject { draft.edit(0, sets = 2..2, reps = 10..5) }
        reject { draft.edit(2, reps = 1..2) }
    }

    @Test fun emptyConfigurationIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            WorkoutEditDraft(RoutineDescription.parse("안내만 있음"))
        }
        draft.remove(2)
        draft.remove(1)
        assertThrows(IllegalArgumentException::class.java) { draft.remove(0) }
        assertEquals(original.exercises.take(1), draft.preview.exercises)
    }

    @Test fun callerOwnedListsCannotChangeTheCancelSnapshot() {
        val rows = original.exercises.toMutableList()
        val sections = original.sections.toMutableList()
        val detached = WorkoutEditDraft(original.copy(exercises = rows, sections = sections))
        rows.clear()
        sections.clear()
        detached.remove(0)
        detached.cancel()
        assertEquals(original, detached.preview)
    }
}
