/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

/** Records one side would lose. Entries of a removed habit are counted with that habit, not separately. */
data class SyncLoss(val habits: Int, val entries: Int) {
    val isEmpty get() = habits == 0 && entries == 0
}

/**
 * Detects saves that would remove a large share of records, as after a replaced app DB or a restored PC DB.
 * Must stay identical to server/loop_server.py `is_bulk`; both test suites share the same boundary values.
 */
object SyncGuard {
    const val MIN_HABITS = 2
    const val MIN_ENTRIES = 5

    private fun isHabit(key: String) = key.startsWith("habit:")
    private fun isEntry(key: String) = key.startsWith("entry:")
    private fun habitOf(key: String) = "habit:" + key.split(':')[1]

    fun loss(before: Set<String>, after: Set<String>): SyncLoss = SyncLoss(
        habits = before.count { isHabit(it) && it !in after },
        entries = before.count { isEntry(it) && it !in after && habitOf(it) in after },
    )

    fun isBulk(before: Set<String>, after: Set<String>): Boolean {
        val habits = before.filter(::isHabit)
        if (habits.isNotEmpty() && habits.none { it in after }) return true
        val loss = loss(before, after)
        if (loss.habits >= MIN_HABITS && loss.habits * 2 >= habits.size) return true
        val keptEntries = before.count { isEntry(it) && habitOf(it) in after }
        return loss.entries >= MIN_ENTRIES && loss.entries * 2 >= keptEntries
    }
}
