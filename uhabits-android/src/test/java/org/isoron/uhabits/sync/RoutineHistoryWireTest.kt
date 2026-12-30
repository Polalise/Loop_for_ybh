/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoutineHistoryWireTest {
    private val server = "synthetic"
    private val key = "history:5b424800000040008000000000000101"
    private val folder = File("../server/fixtures")
    private val source = folder.resolve("history_v2.json").readText()
    private val reply = JSONObject(source)
    private val caps = JSONObject().put("server_id", server).put("protocol", 2).put("history_format", 2)
    private val base = JSONObject(source).put("revision", 7).put("history_count", 0).put("records", JSONObject())
    private val pending = JSONObject(source).apply {
        remove("revision")
        put("base_revision", base.getInt("revision"))
    }
    private val wire = RoutineHistoryWire
    private val habit = key.replace("history:", "habit:")

    @Test
    fun firstHistoryNeedsAnUnchangedParentOnBothSides() {
        val start = JSONObject(source).put("revision", 7).put("history_count", 0)
        start.getJSONObject("records").remove(key)
        val same = JSONObject(start.toString()).put("revision", 8)
        val edited = JSONObject(same.toString())
        edited.getJSONObject("records").getJSONObject(habit).put("description", "changed")
        val deleted = JSONObject(same.toString()).put("records", JSONObject())
        for (other in listOf(same, edited, deleted)) {
            val inputs = listOf(start, reply, other, pending)
            val before = inputs.toString()
            val forward = wire.verify(server, caps, start, reply, local = other)
            val reverse = wire.verify(server, caps, start, other, local = reply)
            assertEquals(before, inputs.toString())
            assertEquals(other === same, forward != null)
            assertEquals(other === same, reverse != null)
        }
    }

    @Test
    fun dateBounds() {
        for (day in listOf("1599-12-31", "1600-01-01", "1600-02-29")) {
            val frame = JSONObject(source.replace("2026-10-13", day))
            assertEquals(day >= "1600-01-01", wire.verify(server, caps, base, frame) != null)
        }
    }

    @Test
    fun requestLengthCountsUnicodeCodePoints() {
        for (count in listOf(41, 80, 81)) {
            val id = "🏃".repeat(count)
            val request = JSONObject(pending.toString()).put("request_id", id)
            val response = JSONObject(source).put("request_id", id)
            assertEquals(count <= 80, wire.compatible(server, caps, base, request))
            assertEquals(count <= 80, wire.verify(server, caps, base, response, request) != null)
        }
    }

    @Test
    fun fullFrameNumericBoundary() {
        val notes = "a".repeat(100000)
        val frame = JSONObject(source)
        val records = frame.getJSONObject("records")
        val prefix = "entry:" + key.substringAfter(':') + ":"
        for (day in 0..167) {
            records.put(prefix + day * 86400000L, JSONObject().put("value", 2).put("notes", notes))
        }
        val last = records.getJSONObject(prefix + 167 * 86400000L)
        val numbers = JSONArray(folder.resolve("history_v2_numbers.json").readText())
        for (i in 0 until numbers.length()) {
            val vector = numbers.getJSONArray(i)
            val literal = vector.getString(0)
            val canonical = vector.getString(1)
            records.getJSONObject(habit).put("targetValue", JSONArray("[$literal]").get(0))
            // 62425 ASCII bytes exactly fill the frame with the five-byte 1e-07.
            for (extra in 0..1) {
                last.put("notes", notes.take(62425 + 5 - canonical.length + extra))
                assertEquals("$literal +$extra", extra == 0, wire.verify(server, caps, base, frame) != null)
            }
        }
    }

    @Test
    fun compactUtf8HistorySize() {
        // This fixture occupies 1646 bytes with the first intro empty.
        val intro = "\u2028".repeat(180000)
        val limit = intro + "a".repeat(1024 * 1024 - 1646 - intro.toByteArray().size)
        for (text in listOf(intro, limit, limit + "a")) {
            val frame = JSONObject(source)
            frame.getJSONObject("records").getJSONObject(key).getJSONArray("versions").getJSONObject(0).put("intro", text)
            assertEquals(text.length <= limit.length, wire.verify(server, caps, base, frame) != null)
        }
    }

    @Test
    fun overflowingTargetIsRejected() {
        val bad = JSONObject(source.replace("\"targetValue\": 0", "\"targetValue\": 1" + "0".repeat(400)))
        val before = bad.toString()
        assertFalse(wire.compatible(server, caps, bad, null))
        assertNull(wire.verify(server, caps, base, bad))
        assertEquals(before, bad.toString())
    }

    @Test
    fun fullHistoryRoundTrip() {
        val history = requireNotNull(wire.verify(server, caps, base, reply, pending)).values.single()
        assertEquals(listOf("a", "b", "c"), history.versions.map { it.versionId })
        assertEquals(listOf("z", "x"), history.versions.last().rows.map { it.exerciseId })
        assertEquals(listOf(true, true, false), history.checks.values.map { it.checked })
        val records = reply.getJSONObject("records")
        val encoded = wire.encode(history)
        assertEquals(SyncMerge.canonical(records.getJSONObject(key)), SyncMerge.canonical(encoded))
        records.put(key, encoded)
        // Optional local integration run. Regular Android CI needs no Python installation.
        val python = System.getenv("LOOP_HISTORY_TEST_PYTHON")
        if (python != null) {
            val pc = ProcessBuilder(python, "-B", "test_routine_history_wire.py", "--echo")
                .directory(folder.parentFile).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            pc.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(reply.toString()) }
            val result = pc.inputStream.bufferedReader(Charsets.UTF_8).readText()
            assertEquals(0, pc.waitFor())
            assertEquals(SyncMerge.canonical(records), SyncMerge.canonical(JSONObject(result)))
            reply.put("records", JSONObject(result))
        }
        repeat(2) {
            assertEquals(history, requireNotNull(wire.verify(server, caps, base, reply, pending)).values.single())
        }
        val prefix = JSONObject(source).put("revision", 7)
        prefix.getJSONObject("records").getJSONObject(key).apply {
            getJSONArray("versions").remove(2)
            getJSONArray("checks").remove(2)
            put("version_count", 2).put("check_count", 2)
        }
        assertEquals(history, requireNotNull(wire.verify(server, caps, prefix, reply, pending)).values.single())
    }

    @Test
    fun sharedRejectionsLeaveInputsIntact() {
        val vectors = JSONArray(folder.resolve("history_v2_reject.json").readText())
        for (i in 0 until vectors.length()) {
            val vector = vectors.getJSONArray(i)
            val replacement = vector.getString(2).let { if (it == "@oversize") "가".repeat(350000) else it }
            val bad = JSONObject(source.replaceFirst(vector.getString(1), replacement))
            val before = listOf(base, caps, bad).toString()
            assertNull(vector.getString(0), wire.verify(server, caps, base, bad))
            assertEquals(before, listOf(base, caps, bad).toString())
        }
    }

    @Test
    fun stopBeforeReplayAndRejectIncompleteOrConflictingResponses() {
        val before = listOf(base, caps, reply, pending).toString()
        assertTrue(wire.compatible(server, caps, base, pending))
        for (old in listOf(null, JSONObject(), JSONObject(caps.toString()).put("protocol", 1),
            JSONObject(caps.toString()).put("history_format", 1), JSONObject(caps.toString()).put("server_id", "other"))) {
            assertFalse(wire.compatible(server, old, base, pending))
        }
        assertFalse(wire.compatible(server, caps, base, JSONObject(pending.toString()).put("protocol", 1)))
        assertFalse(wire.compatible(server, caps, base, JSONObject(pending.toString()).put("base_revision", 6)))
        assertNull(wire.verify(server, caps, base, null, pending))
        assertNull(wire.verify(server, caps, base, JSONObject(source).put("request_id", "other"), pending))
        val lostEntry = JSONObject(source)
        lostEntry.getJSONObject("records").remove("entry:5b424800000040008000000000000101:1791936000000")
        assertNull(wire.verify(server, caps, base, lostEntry, pending))
        val cut = JSONObject(source)
        cut.getJSONObject("records").getJSONObject(key).apply {
            getJSONArray("checks").remove(2)
            put("check_count", 2)
        }
        assertNull(wire.verify(server, caps, base, cut, pending))
        assertNull(wire.verify(server, caps, reply, cut.put("revision", 9)))
        assertNull(wire.verify(server, caps, reply, JSONObject(base.toString()).put("revision", 9)))
        val fork = JSONObject(source.replace("도입", "다른 도입")).put("revision", 9)
        assertNull(wire.verify(server, caps, reply, fork))
        assertNull(wire.verify(server, caps, base, reply, local = fork))
        assertEquals(before, listOf(base, caps, reply, pending).toString())
    }
}
