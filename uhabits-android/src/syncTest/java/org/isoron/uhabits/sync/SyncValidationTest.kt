/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.UUID

/** Run the same contract against the JVM and Android versions of org.json. */
class SyncValidationTest {
    private val server = "s"
    private val habit = "habit:a"
    private val day = "entry:a:1792540800000"
    private val local = mapOf(habit to JSONObject().put("name", "물").put("targetValue", 1))
    private val both = local + (day to JSONObject().put("notes", "메모").put("value", 2))
    private fun snapshot(n: Long = 7, data: Map<String, JSONObject> = local) = JSONObject()
        .put("protocol", 1).put("server_id", server).put("revision", n).put("records", SyncMerge.json(data))
    private fun stage() = SyncValidation.stage(local, both, snapshot(), false)
    private fun invalid(block: () -> Unit) {
        try { block(); fail("accepted an invalid response") } catch (_: InvalidSyncResponse) { }
    }
    private fun preview(block: () -> Unit): SyncConflict {
        try { block() } catch (e: SyncConflict) { return e }
        error("missing comparison")
    }

    @Test fun responseLimitCountsOnlyOversizedSuccessesAndPreservesTheRequest() {
        val journal = stage()
        val original = journal.getJSONObject("request")
        val limit = 8192
        assertEquals(limit, ByteArray(limit).inputStream().readBytesLimited(limit).size)
        val offline = IOException("offline")
        try {
            SyncValidation.commit(journal, server, false, {}) { throw offline }
            fail("expected network failure")
        } catch (e: IOException) { assertSame(offline, e) }
        assertFalse(journal.has("invalid_responses"))
        var posts = 0
        repeat(3) {
            invalid {
                SyncValidation.commit(journal, server, false, {}) {
                    posts++
                    ByteArray(limit + 1).inputStream().readBytesLimited(limit)
                    error("oversize accepted")
                }
            }
        }
        assertEquals(2, posts)
        assertEquals(2, journal.getInt("invalid_responses"))
        assertSame(original, journal.getJSONObject("request"))
        assertFalse(journal.has("response"))
    }

    @Test fun strictEnvelopeAndExtraFields() {
        SyncValidation.snapshot(snapshot(0).put("other", true), server)
        SyncValidation.snapshot(snapshot(Long.MAX_VALUE), server)
        for (key in listOf("protocol", "server_id", "revision", "records")) {
            invalid { SyncValidation.snapshot(snapshot().apply { remove(key) }, server) }
        }
        for (value in listOf(JSONObject.NULL, true, "1", 1.0, 1.5, -1, JSONObject())) {
            for (key in listOf("protocol", "revision")) {
                invalid { SyncValidation.snapshot(snapshot().put(key, value), server) }
            }
            if (value !is JSONObject) invalid { SyncValidation.snapshot(snapshot().put("records", JSONObject().put(habit, value)), server) }
        }
        invalid { SyncValidation.snapshot(snapshot().put("protocol", 2), server) }
        invalid { SyncValidation.snapshot(snapshot().put("server_id", 1), "1") }
        invalid { SyncValidation.snapshot(snapshot(), "another") }
        invalid { SyncValidation.snapshot(snapshot().put("records", org.json.JSONArray()), server) }
        for (number in listOf("1.0", "1e0", "9223372036854775808", "-9223372036854775809")) {
            val input = """{"protocol":1,"server_id":"s","revision":$number,"records":{}}"""
            invalid { SyncValidation.snapshot(JSONObject(input), server) }
        }
    }

    @Test fun revisionNeverRoundsOrWraps() {
        val large = 9007199254740992L
        assertTrue(SyncValidation.consistent(snapshot(large), snapshot(large + 1, both)))
        assertFalse(SyncValidation.consistent(snapshot(large + 1), snapshot(large)))
        assertFalse(SyncValidation.consistent(snapshot(), snapshot(7, both)))
        assertTrue(SyncValidation.consistent(snapshot(), snapshot()))
        invalid { SyncValidation.stage(local, both, snapshot(Long.MAX_VALUE), false) }
        assertFalse(SyncValidation.stage(local, local, snapshot(Long.MAX_VALUE), false).has("request"))
        val last = SyncValidation.stage(local, both, snapshot(Long.MAX_VALUE - 1), false)
        assertEquals(Long.MAX_VALUE, last.getLong("expected_revision"))
        invalid { SyncValidation.commit(last, server, false, {}) { snapshot(Long.MAX_VALUE - 1, both) } }
        SyncValidation.commit(last, server, false, {}) { snapshot(Long.MAX_VALUE, both) }
    }

    @Test fun onlyA0RequestFieldsGoOnTheWire() {
        val fields = setOf("request_id", "server_id", "base_revision", "records")
        for (confirm in listOf(false, true)) {
            val pending = SyncValidation.stage(both, local, snapshot(7, both), confirm)
            val request = pending.getJSONObject("request")
            assertEquals(if (confirm) fields + "confirm_bulk_delete" else fields, request.keys().asSequence().toSet())
            if (confirm) assertEquals(true, request.get("confirm_bulk_delete"))
            UUID.fromString(request.getString("request_id"))
            assertEquals(7L, request.getLong("base_revision"))
            assertEquals(server, request.get("server_id"))
            assertEquals(8L, pending.getLong("expected_revision"))
        }
    }

    @Test fun compareEveryKeyAndValueButNotOrderOrIntegralTargetRepresentation() {
        val reordered = both + (habit to JSONObject().put("targetValue", 1.0).put("name", "물"))
        SyncValidation.commit(stage(), server, false, {}) { snapshot(8, reordered) }
        for (bad in listOf(snapshot(8), snapshot(8, both + ("habit:b" to JSONObject())),
            snapshot(8, both + (day to JSONObject().put("value", 2).put("notes", "다른 메모"))),
            snapshot(7, both), snapshot(9, both), snapshot(8, both).put("server_id", "other"))) {
            invalid { SyncValidation.commit(stage(), server, false, {}) { bad } }
        }
        val wrongServer = stage().apply { getJSONObject("request").put("server_id", "other") }
        invalid { SyncValidation.commit(wrongServer, server, false, {}) { error("wrong PC") } }
        for (n in listOf(7, 9, 8.0, "8", JSONObject.NULL)) {
            invalid { SyncValidation.commit(stage().put("expected_revision", n), server, false, {}) { error("invalid journal") } }
        }
    }

    @Test fun oldJournalsAllowOnlyAnIdenticalEchoAtBaseOrSuccessor() {
        for (n in 6L..9L) {
            val old = stage().apply { remove("expected_revision") }
            fun receive() = SyncValidation.commit(old, server, false, {}) { snapshot(n, both) }
            if (n == 7L || n == 8L) receive() else invalid { receive() }
        }
        val old = stage().apply { remove("expected_revision"); getJSONObject("request").put("base_revision", Long.MAX_VALUE) }
        SyncValidation.commit(old, server, false, {}) { snapshot(Long.MAX_VALUE, both) }
        invalid { SyncValidation.commit(stage().apply { remove("expected_revision") }, server, false, {}) { snapshot(7) } }
    }

    @Test fun badSuccessAndCacheKeepExactlyOneRequestUntilAValidRetry() {
        val pending = stage()
        val body = pending.getJSONObject("request").toString()
        val captured = pending.getJSONObject("capture").toString()
        var posts = 0
        fun post(request: JSONObject): JSONObject {
            assertEquals(body, request.toString())
            posts++
            return if (posts <= 2) snapshot(8) else snapshot(8, both)
        }
        repeat(3) { invalid { SyncValidation.commit(pending, server, false, {}, ::post) } }
        assertEquals(2, posts)
        assertFalse(pending.has("response"))
        assertEquals(captured, pending.getJSONObject("capture").toString())
        val good = SyncValidation.commit(pending, server, true, {}, ::post)
        assertSame(good, SyncValidation.commit(pending, server, false, {}, ::post))
        assertEquals(3, posts)
        for (bad in listOf(snapshot(8), "wrong", JSONObject.NULL)) {
            val journal = stage().put("response", bad)
            val original = journal.getJSONObject("request")
            SyncValidation.commit(journal, server, false, {}) {
                assertFalse(journal.has("response"))
                assertSame(original, it)
                snapshot(8, both)
            }
        }
    }

    @Test fun f1DiscardEmptyCacheAndAskBeforeRestoringToAnEmptyPc() {
        val journal = SyncValidation.stage(local, local, snapshot(8), false)
        journal.getJSONObject("response").put("records", JSONObject())
        assertEquals(local.keys, Preservation(journal, "db", local, snapshot(8)).merge(null, null).keys)
        val deleted = Preservation(journal, "db", local, snapshot(8, emptyMap()))
        val stop = preview { deleted.merge(null, ConflictChoice.PC) }
        assertNull(stop.items.single().pcRecord)
        assertEquals(local.keys, deleted.merge(stop.preservation, null).keys)
    }

    @Test fun r1ApplyThenReenterSameDateNeverSendsADeletion() {
        val seven = snapshot(7, both)
        val journal = SyncValidation.stage(both, local, snapshot(8), false)
        val nine = snapshot(9, both)
        val stop = preview { Preservation(journal, "db", local, nine).merge(null, null) }
        assertEquals(day, stop.items.single().key)
        assertNull(stop.items.single().appRecord)
        assertEquals(7L, SyncValidation.revision(seven))
        assertEquals(8L, SyncValidation.revision(journal.getJSONObject("response")))
        val merged = Preservation(journal, "db", local, nine).merge(stop.preservation, null)
        assertEquals("메모", merged.getValue(day).getString("notes"))
        assertFalse(SyncValidation.stage(local, merged, nine, false).has("request"))
        assertTrue(SyncMerge.changedKeys(both, SyncMerge.merge(both, merged, both)).isEmpty())
    }

    @Test fun staleAnswerCannotSelectNewValuesOrAnotherJournal() {
        val journal = JSONObject()
        val other = local + (habit to JSONObject().put("name", "PC"))
        val first = Preservation(journal, "db", local, snapshot(8, other))
        val answer = preview { first.merge(null, ConflictChoice.APP) }.preservation
        preview { first.merge(answer, null) }
        assertEquals("PC", first.merge(answer, ConflictChoice.PC).getValue(habit).getString("name"))
        for (changed in listOf(
            Preservation(journal, "db", both, snapshot(8, other)),
            Preservation(journal, "db", local, snapshot(9, other)),
            Preservation(journal, "db", local, snapshot(8, other + (day to both.getValue(day)))),
            Preservation(journal, "different", local, snapshot(8, other)),
            Preservation(JSONObject(), "db", local, snapshot(8, other))
        )) preview { changed.merge(answer, ConflictChoice.PC) }
    }
}
