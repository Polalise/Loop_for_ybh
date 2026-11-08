/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

import org.junit.Assert.assertEquals
import org.junit.Test

/** Boundary values are the same as BULK_VECTORS in server/test_server.py; change both together. */
class SyncGuardTest {
    private data class Vector(val before: Set<String>, val after: Set<String>, val habits: Int, val entries: Int, val bulk: Boolean)

    private fun uid(index: Int) = "5b4248000000400080000000000001%02d".format(index)
    private fun hk(index: Int) = "habit:${uid(index)}"
    private fun ek(index: Int, day: Int) = "entry:${uid(index)}:${1792540800000L + day * 86_400_000L}"

    /** habits: indexes; entries: (habit index, day count) pairs, giving entries on days 0 until count. */
    private fun keys(habits: List<Int> = emptyList(), entries: List<Pair<Int, Int>> = emptyList()): Set<String> =
        habits.map(::hk).toSet() + entries.flatMap { (habit, count) -> (0 until count).map { ek(habit, it) } }

    private val vectors = listOf(
        Vector(keys(), keys(), 0, 0, false),
        Vector(keys(), keys(listOf(1)), 0, 0, false),
        Vector(keys(listOf(1)), keys(), 1, 0, true),
        Vector(keys(listOf(1)), keys(listOf(2)), 1, 0, true),
        Vector(keys(listOf(1, 2)), keys(listOf(1)), 1, 0, false),
        Vector(keys(listOf(1, 2, 3)), keys(listOf(1)), 2, 0, true),
        Vector(keys(listOf(1, 2, 3, 4)), keys(listOf(1, 2)), 2, 0, true),
        Vector(keys(listOf(1, 2, 3, 4, 5)), keys(listOf(1, 2, 3)), 2, 0, false),
        Vector(keys(listOf(1, 2), listOf(1 to 10, 2 to 2)), keys(listOf(2), listOf(2 to 2)), 1, 0, false),
        Vector(keys(listOf(1), listOf(1 to 10)), keys(listOf(1), listOf(1 to 6)), 0, 4, false),
        Vector(keys(listOf(1), listOf(1 to 10)), keys(listOf(1), listOf(1 to 5)), 0, 5, true),
        Vector(keys(listOf(1), listOf(1 to 11)), keys(listOf(1), listOf(1 to 6)), 0, 5, false),
        Vector(keys(listOf(1, 2, 3), listOf(1 to 10)), keys(listOf(1, 2), listOf(1 to 4)), 1, 6, true),
        Vector(keys(listOf(1), listOf(1 to 2)), keys(listOf(1, 2), listOf(1 to 2)), 0, 0, false),
    )

    @Test
    fun lossAndBulkRuleMatchSharedServerBoundaries() {
        vectors.forEachIndexed { index, v ->
            assertEquals("loss #$index", SyncLoss(v.habits, v.entries), SyncGuard.loss(v.before, v.after))
            assertEquals("bulk #$index", v.bulk, SyncGuard.isBulk(v.before, v.after))
        }
    }

    @Test
    fun entriesOfADeletedHabitAreNotCountedSeparately() {
        val before = keys(listOf(1, 2), listOf(1 to 30))
        val loss = SyncGuard.loss(before, keys(listOf(2)))
        assertEquals(SyncLoss(1, 0), loss)
        assertEquals(false, SyncGuard.isBulk(before, keys(listOf(2))))
    }

    @Test
    fun emptyLossIsReportedAsEmpty() {
        assertEquals(true, SyncLoss(0, 0).isEmpty)
        assertEquals(false, SyncLoss(0, 1).isEmpty)
        assertEquals(false, SyncLoss(1, 0).isEmpty)
    }
}
