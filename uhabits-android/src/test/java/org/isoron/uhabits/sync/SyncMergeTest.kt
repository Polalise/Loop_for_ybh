/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Three-way merge rules on the JVM, so CI checks them without an emulator. */
class SyncMergeTest {
    private val a = "5b424800000040008000000000000001"
    private val b = "5b424800000040008000000000000002"
    private val day = 1792540800000L

    private fun habit(name: String) = JSONObject().put("name", name).put("position", 0)
    private fun entry(value: Int, notes: String = "") = JSONObject().put("value", value).put("notes", notes)
    private fun hk(uuid: String) = "habit:$uuid"
    private fun ek(uuid: String, days: Int = 0) = "entry:$uuid:${day + days * 86_400_000L}"

    private fun same(expected: Map<String, JSONObject>, actual: Map<String, JSONObject>) =
        assertEquals(SyncMerge.canonical(SyncMerge.json(expected)), SyncMerge.canonical(SyncMerge.json(actual)))

    private fun conflictKeys(block: () -> Unit): List<String> = try {
        block()
        fail("expected a conflict")
        emptyList()
    } catch (conflict: SyncConflict) {
        conflict.items.map { it.key }
    }

    private val base = mapOf(hk(a) to habit("물"), ek(a) to entry(2), hk(b) to habit("운동"))

    @Test
    fun changesFromEitherSideAreKeptTogether() {
        val local = base + (ek(a, 1) to entry(2))
        val remote = base + (hk(b) to habit("근력"))
        same(base + (ek(a, 1) to entry(2)) + (hk(b) to habit("근력")), SyncMerge.merge(base, local, remote))
    }

    @Test
    fun absenceOnOneSideIsADeletion() {
        same(base - ek(a), SyncMerge.merge(base, base - ek(a), base))
        same(base - ek(a), SyncMerge.merge(base, base, base - ek(a)))
    }

    @Test
    fun emptyLocalWithUnchangedRemoteDeletesEverythingSoTheGuardMustStopIt() {
        // An app DB recreated from scratch looks exactly like the user deleting every record.
        val merged = SyncMerge.merge(base, emptyMap(), base)
        assertTrue(merged.isEmpty())
        assertTrue(SyncGuard.isBulk(base.keys, merged.keys))
        // "Merge both sides" forgets the base: the result is a union and nothing is deleted.
        same(base, SyncMerge.merge(emptyMap(), emptyMap(), base))
    }

    @Test
    fun differentEditsOfOneRecordAreAConflictUntilChosen() {
        val local = base + (ek(a) to entry(2, "앱"))
        val remote = base + (ek(a) to entry(3))
        assertEquals(listOf(ek(a)), conflictKeys { SyncMerge.merge(base, local, remote) })
        same(local, SyncMerge.merge(base, local, remote, ConflictChoice.APP))
        same(remote, SyncMerge.merge(base, local, remote, ConflictChoice.PC))
    }

    @Test
    fun deletedHabitWithANewEntryNeedsAFamilyChoice() {
        val local = base - hk(a) - ek(a)
        val remote = base + (ek(a, 5) to entry(2))
        assertEquals(listOf(hk(a)), conflictKeys { SyncMerge.merge(base, local, remote) })
        val keepApp = SyncMerge.merge(base, local, remote, ConflictChoice.APP)
        assertTrue(keepApp.keys.none { it.contains(a) })
        val keepPc = SyncMerge.merge(base, local, remote, ConflictChoice.PC)
        assertEquals(setOf(hk(a), ek(a), ek(a, 5)), keepPc.keys.filter { it.contains(a) }.toSet())
    }

    @Test
    fun changedKeysAreOnlyTheRecordsThatDiffer() {
        val target = base - ek(a) + (ek(a, 1) to entry(2)) + (hk(b) to habit("근력"))
        assertEquals(setOf(ek(a), ek(a, 1), hk(b)), SyncMerge.changedKeys(base, target))
        assertTrue(SyncMerge.changedKeys(base, base.mapValues { JSONObject(it.value.toString()) }).isEmpty())
    }

    @Test
    fun numbersCompareByValueNotByType() {
        val local = mapOf(hk(a) to JSONObject().put("targetValue", 1))
        val remote = mapOf(hk(a) to JSONObject().put("targetValue", 1.0))
        assertTrue(SyncMerge.changedKeys(local, remote).isEmpty())
    }
}
