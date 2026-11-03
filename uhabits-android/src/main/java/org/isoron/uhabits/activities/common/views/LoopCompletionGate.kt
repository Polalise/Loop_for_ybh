/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

/** Eligibility comes from the existing unfiltered repository snapshot, never the visible list. */
class LoopCompletionGate {
    private val played = linkedSetOf<String>()
    fun claim(dayArea: String, today: Boolean, committed: Boolean, changedId: String, before: Map<String, Boolean>, after: Map<String, Boolean>): Boolean {
        if (!today || !committed || before.isEmpty() || before.keys != after.keys || before[changedId] != false || after[changedId] != true || !after.values.all { it } || dayArea in played) return false
        played.add(dayArea)
        if (played.size > 64) played.remove(played.first())
        return true
    }
}
