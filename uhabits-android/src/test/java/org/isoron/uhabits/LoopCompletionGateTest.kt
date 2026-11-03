/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits

import org.isoron.uhabits.activities.common.views.LoopCompletionGate
import org.junit.Assert.*
import org.junit.Test

class LoopCompletionGateTest {
    private val before = mapOf("walk" to true, "review" to false)
    private val after = mapOf("walk" to true, "review" to true)
    @Test fun onlyCommittedLastCompletionClaimsOnceAcrossUndoAndRebind() {
        val gate = LoopCompletionGate()
        assertFalse(gate.claim("today:project", true, false, "review", before, after))
        assertTrue(gate.claim("today:project", true, true, "review", before, after))
        assertFalse(gate.claim("today:project", true, true, "review", before, after))
        assertFalse(gate.claim("today:project", true, true, "review", after, after))
        assertTrue(gate.claim("tomorrow:project", true, true, "review", before, after))
    }
    @Test fun filteredEmptyArchivedChangedOrPastSetsNeverCelebrate() {
        val gate = LoopCompletionGate()
        assertFalse(gate.claim("a", true, true, "review", emptyMap(), emptyMap()))
        assertFalse(gate.claim("a", false, true, "review", before, after))
        assertFalse(gate.claim("a", true, true, "review", before, mapOf("review" to true)))
        assertFalse(gate.claim("a", true, true, "review", before, after + ("new" to true)))
        assertFalse(gate.claim("a", true, true, "unknown", before, after))
        assertFalse(gate.claim("a", true, true, "review", before, before))
        assertTrue(gate.claim("a", true, true, "review", before, after))
    }
    @Test fun areaAndDayBoundariesDoNotClaimWholeDaySuccess() {
        val gate = LoopCompletionGate()
        assertTrue(gate.claim("today:project", true, true, "review", before, after))
        assertTrue(gate.claim("today:life", true, true, "review", before, after))
        assertFalse(gate.claim("today:exercise", true, true, "review", before, before))
    }
}
