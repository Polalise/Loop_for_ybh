/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

import org.json.JSONObject
import java.io.IOException
import java.util.UUID

internal class InvalidSyncResponse(
    message: String = "PC 응답이 예상과 달라 동기화를 멈췄습니다. PC를 확인한 뒤 지금 동기화를 눌러 주세요."
) : IOException(message)

/** The two org.json implementations coerce strings, doubles and even overflowing numbers in getLong. */
internal object SyncValidation {
    private fun verify(valid: Boolean) {
        if (!valid) throw InvalidSyncResponse()
    }

    private fun number(value: Any?): Long = when (value) {
        is Int -> value.toLong()
        is Long -> value
        else -> throw InvalidSyncResponse()
    }.also { verify(it >= 0) }

    fun revision(snapshot: JSONObject) = number(snapshot.opt("revision"))

    fun records(snapshot: JSONObject): JSONObject {
        val records = snapshot.optJSONObject("records") ?: throw InvalidSyncResponse()
        verify(records.keys().asSequence().all { records.opt(it) is JSONObject })
        return records
    }

    fun snapshot(response: JSONObject, serverId: String) {
        verify(number(response.opt("protocol")) == 1L && response.opt("server_id") == serverId)
        revision(response)
        records(response)
    }

    fun sameRecords(a: JSONObject, b: JSONObject) = SyncMerge.canonical(a) == SyncMerge.canonical(b)

    fun consistent(base: JSONObject, remote: JSONObject): Boolean {
        val agreed = revision(base)
        val current = revision(remote)
        return current > agreed || current == agreed && sameRecords(records(base), records(remote))
    }

    fun stage(
        captured: Map<String, JSONObject>,
        merged: Map<String, JSONObject>,
        remote: JSONObject,
        confirm: Boolean
    ): JSONObject {
        val pending = JSONObject().put("capture", SyncMerge.json(captured))
        val target = SyncMerge.json(merged)
        if (sameRecords(target, records(remote))) return pending.put("response", remote)
        val base = revision(remote)
        verify(base < Long.MAX_VALUE)
        val request = JSONObject().put("request_id", UUID.randomUUID().toString()).put("server_id", remote.getString("server_id"))
            .put("base_revision", base).put("records", target)
        if (confirm) request.put("confirm_bulk_delete", true)
        return pending.put("request", request).put("expected_revision", base + 1)
    }

    /** Invalid cached and live successes follow the same rules. Persist the original request before any retry. */
    fun commit(
        pending: JSONObject,
        serverId: String,
        manual: Boolean,
        save: () -> Unit,
        post: (JSONObject) -> JSONObject
    ): JSONObject {
        val request = pending.optJSONObject("request") ?: throw InvalidSyncResponse()
        verify(request.opt("server_id") == serverId)
        val sent = records(request)
        val base = number(request.opt("base_revision"))
        val expected = if (pending.has("expected_revision")) {
            number(pending.opt("expected_revision")).also { verify(base < Long.MAX_VALUE && it == base + 1) }
        } else null

        fun checked(result: JSONObject?): JSONObject {
            val response = result ?: throw InvalidSyncResponse()
            snapshot(response, serverId)
            val actual = revision(response)
            // A pre-upgrade journal can contain a no-op, including at the upper bound.
            verify(if (expected != null) actual == expected else actual == base || base < Long.MAX_VALUE && actual == base + 1)
            verify(sameRecords(sent, records(response)))
            return response
        }

        fun mismatch() {
            pending.remove("response")
            pending.put("invalid_responses", 1 + pending.optInt("invalid_responses").coerceIn(0, 1))
            save()
        }

        if (pending.has("response")) {
            try {
                return checked(pending.optJSONObject("response"))
            } catch (_: InvalidSyncResponse) {
                mismatch()
            }
        }
        if (!manual && pending.optInt("invalid_responses") >= 2) throw InvalidSyncResponse()
        val response = try {
            checked(post(request))
        } catch (e: InvalidSyncResponse) {
            mismatch()
            throw e
        }
        pending.put("response", response)
        save()
        return response
    }
}

/** Only a live comparison can authorize recovery. No choice survives a restart or a changed input. */
internal class Preservation(
    private val journal: JSONObject,
    private val dbId: String,
    private val app: Map<String, JSONObject>,
    private val pc: JSONObject
) {
    private val remote = SyncMerge.records(SyncValidation.records(pc))

    private fun matches(other: Preservation) =
        journal === other.journal && dbId == other.dbId &&
            SyncValidation.revision(pc) == SyncValidation.revision(other.pc) &&
            SyncMerge.changedKeys(app, other.app).isEmpty() && SyncMerge.changedKeys(remote, other.remote).isEmpty()

    fun merge(confirmed: Preservation?, choice: ConflictChoice?): Map<String, JSONObject> {
        val changed = SyncMerge.changedKeys(app, remote)
        if (changed.isNotEmpty() && (confirmed == null || !matches(confirmed) ||
                choice == null && changed.any { it in app && it in remote })) {
            val items = SyncMerge.comparison(changed, app, remote)
            throw SyncConflict(items.map { it.label }, items).also { it.preservation = this }
        }
        val merged = SyncMerge.merge(emptyMap(), app, remote, choice)
        if (!merged.keys.containsAll(app.keys) || !merged.keys.containsAll(remote.keys)) throw InvalidSyncResponse()
        return merged
    }
}
