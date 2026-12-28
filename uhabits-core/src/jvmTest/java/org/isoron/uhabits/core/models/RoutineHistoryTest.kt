/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.DayOfWeek.*
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.RoutineHistory.*
import org.isoron.uhabits.core.models.memory.MemoryModelFactory
import org.junit.Test
import kotlin.test.*

class RoutineHistoryTest {
    private val a = "5b424800000040008000000000000101"
    private val b = "5b424800000040008000000000000102"
    private val today = LocalDate(2026, 10, 14)
    private val yesterday = today.minus(1)
    private var serial = 0
    private fun id() = "id-${++serial}"
    private val source = "도입\r\n1. 런지 — 2~3세트 × 각 다리 8~12회 (대퇴)\r\n?? 미인식 문단  "
    private val lunge = Exercise(source.lines()[1], "런지", "2~3세트 × 각 다리 8~12회 (대퇴)", "천천히", "30초")
    private val zRow = Exercise("3. 기타 — 자유", "기타", "자유")
    private fun base(uuid: String, frequency: Frequency = Frequency.WEEKLY) = RoutineHistory.baseline(
        uuid, frequency, source, listOf(lunge, lunge.copy(source = "2. 런지"), zRow),
        "도입", listOf(Section("안내", "  원문  ")), ::id
    )
    private val original = base(a)
    private val history = RoutineHistory(mapOf(a to listOf(original), b to listOf(base(b))), newId = ::id)
    private val ids = original.rows.map { it.exerciseId }
    private fun RoutineHistory.save(vararg ops: Operation) =
        assertNotNull(edit(a, versions(a).last().versionId, today, ops.toList()))

    @Test fun scheduleUsesLocalDayAndUuidAcrossMidnight() {
        val changed = history.save(Schedule(setOf(WEDNESDAY, FRIDAY)))
        val next = changed.save(Move(1, 0))
        val days = listOf(12, 14, 16, 19).map { LocalDate(2026, 10, it) }
        val planned = days.associateWith { day -> setOf(a, b).filter { next.resolve(it, day).isDue(day) }.toSet() }
        assertEquals(listOf(setOf(a), setOf(a), setOf(a), emptySet()), planned.values.toList())
        assertEquals(PlannedCount(3, 3), PlannedRate(planned, planned).count(ReportRange(days.first(), days.last()), days.last()))
        assertEquals(original, next.resolve(a, yesterday))
        assertEquals(history.resolve(b, today), next.resolve(b, today))
        assertEquals(changed.resolve(a, today).versionId, next.resolve(a, today).parentId)
        assertEquals(next.resolve(a, today), next.resolve(a, today.plus(1)))
        assertEquals(listOf(ids[1], ids[0], ids[2]), next.resolve(a, today).rows.map { it.exerciseId })
        assertEquals(original, history.resolve(a, today))
    }

    @Test fun defaultsDoNotInferWeekdaysFromWeeklyFrequency() {
        listOf(MONDAY, TUESDAY, THURSDAY, SATURDAY).forEachIndexed { index, day ->
            assertEquals(setOf(day), base(a.dropLast(1) + (index + 1), Frequency.DAILY).weekdays)
        }
        assertEquals(7, base("custom101", Frequency.DAILY).weekdays.size)
        assertTrue(base("custom101", Frequency.THREE_TIMES_PER_WEEK).weekdays.isEmpty())
    }

    @Test fun sameDayMovesCountsAndReplacementPreserveOnlySurvivingChecks() {
        val (x, y, z) = ids
        val habit = MemoryModelFactory().buildHabit().apply { uuid = a }
        val entries = habit.originalEntries
        entries.add(Entry(yesterday, Entry.SKIP, "휴식"))
        val checked = ids.fold(history.setChecked(Check(a, yesterday, y), true)) { state, id ->
            state.setChecked(Check(a, today, id), true)
        }
        assertEquals(Entry.UNKNOWN, entries.get(today).value)
        entries.add(Entry(today, Entry.YES_MANUAL, "메모"))
        fun checks(state: RoutineHistory) = state.resolve(a, today).rows.associate {
            it.exerciseId to state.check(Check(a, today, it.exerciseId))
        }
        val moved = checked.save(Move(1, 0), Counts(1, 4..4, 9..13))
        assertEquals(listOf(y, x, z), checks(moved).keys.toList())
        assertEquals(ids.associateWith { true }, checks(moved))
        val version = moved.resolve(a, today)
        assertEquals(lunge.copy(prescription = "4세트 × 각 다리 9~13회 (대퇴)"), version.rows[1].exercise)
        assertEquals(original.rows[1], version.rows[0])
        assertEquals(zRow, version.rows[2].exercise)
        assertEquals(source, version.description)
        assertEquals(original.introduction, version.introduction)
        assertEquals(original.sections, version.sections)
        val replaced = moved.save(Replace(0, lunge))
        val fresh = replaced.resolve(a, today).rows.first().exerciseId
        assertFalse(fresh in ids)
        assertEquals(mapOf(fresh to null, x to true, z to true), checks(replaced))
        assertEquals(true, replaced.check(Check(a, yesterday, y)))
        assertEquals(true, replaced.check(Check(a, today, y)))
        assertEquals(Entry(today, Entry.YES_MANUAL, "메모"), entries.get(today))
        assertEquals(Entry(yesterday, Entry.SKIP, "휴식"), entries.get(yesterday))
        val report = ReportRoutine.snapshot(habit, "exercise")
        assertEquals(ReportCount(1, 1, 1), RoutineReport.count(listOf(report), ReportRange(yesterday, today), today))
    }

    @Test fun addAndDeleteDoNotReuseChecksAndUncheckedIsExplicit() {
        val key = Check(a, today, ids.first())
        val checked = history.setChecked(key, true)
        val unchecked = checked.setChecked(key, false)
        assertEquals(true, checked.check(key))
        assertEquals(false, unchecked.check(key))
        assertNull(unchecked.check(key.copy(day = yesterday)))
        val changed = checked.save(Remove(0), Add(lunge))
        val last = changed.resolve(a, today).rows.last()
        assertFalse(last.exerciseId in ids)
        assertNull(changed.check(key.copy(exerciseId = last.exerciseId)))
        assertFailsWith<IllegalArgumentException> { changed.setChecked(key, false) }
        assertEquals(true, changed.check(key))
    }

    @Test fun cancelDiscardsEveryOperationWithoutAllocatingIds() {
        val before = serial
        assertSame(history, history.save(Move(0, 1), Add(lunge), Replace(0, lunge), Remove(1), Cancel))
        assertEquals(before, serial)
        assertEquals(listOf(original), history.versions(a))
    }

    @Test fun invalidEditsNeverPublishPartialChanges() {
        val key = Check(a, today, "X")
        val x = Exercise("X — 2세트 × 8회", "X", "2세트 × 8회")
        val baseline = original.copy(versionId = "v0", rows = listOf(Row("X", x)))
        fun restore(prescription: String): RoutineHistory {
            val child = baseline.copy(
                versionId = "v1", parentId = "v0", effectiveFrom = today,
                rows = listOf(Row("X", x.copy(prescription = prescription)))
            )
            return RoutineHistory(mapOf(a to listOf(baseline, child)), mapOf(key to true), ::id)
        }
        for (invalid in listOf("3~2세트 × 8회", "2세트 × 9~8회", "0세트 × 8회", "자유", "2세트 × 각 다리 8회")) {
            assertFailsWith<IllegalArgumentException>(invalid) { restore(invalid) }
        }
        val loaded = restore("3~4세트 × 10회")
        assertEquals("3~4세트 × 10회", loaded.resolve(a, today).rows.single().exercise.prescription)
        assertEquals(true, loaded.check(key))
        assertEquals(baseline, loaded.resolve(a, yesterday))

        for (invalid in listOf(
            Counts(0, 3..2), Counts(0, reps = 0..1), Counts(2, 1..2), Counts(0),
            Move(-1, 0), Move(0, 3), Remove(3), Add(zRow), Replace(1, lunge.copy(name = " "))
        )) {
            assertFailsWith<IllegalArgumentException> { history.save(Schedule(setOf(FRIDAY)), invalid) }
        }
        assertFailsWith<IllegalArgumentException> { history.save(Remove(0), Remove(0), Remove(0)) }
        assertEquals(listOf(original), history.versions(a))
        val partial = history.save(Counts(0, reps = 10..10))
        assertEquals("2~3세트 × 각 다리 10회 (대퇴)", partial.resolve(a, today).rows[0].exercise.prescription)
    }

    @Test fun staleHeadsBackdatingForksAndRetiredIdsAreRejected() {
        val next = history.save(Remove(0))
        val head = next.resolve(a, today)
        val ops = listOf(Move(0, 1))
        assertNull(next.edit(a, original.versionId, today, ops))
        assertNull(next.edit(a, head.versionId, yesterday, ops))
        val chain = next.versions(a)
        for (invalid in listOf(
            head.copy(versionId = "fork"),
            head.copy(versionId = "past", parentId = head.versionId, effectiveFrom = yesterday),
            original.copy(versionId = "reuse", parentId = head.versionId, effectiveFrom = today)
        )) {
            assertFailsWith<IllegalArgumentException> { RoutineHistory(mapOf(a to chain + invalid), newId = ::id) }
        }
        assertEquals(chain, next.versions(a))
    }

    @Test fun snapshotsDetachFromCallerCollections() {
        val days = mutableSetOf(MONDAY, FRIDAY)
        val rows = original.rows.toMutableList()
        val versions = mutableListOf(original.copy(rows = rows, weekdays = days))
        val state = RoutineHistory(mapOf(a to versions), newId = ::id)
        days.clear()
        rows.clear()
        versions.clear()
        assertEquals(original.copy(weekdays = setOf(MONDAY, FRIDAY)), state.resolve(a, today))
    }
}
