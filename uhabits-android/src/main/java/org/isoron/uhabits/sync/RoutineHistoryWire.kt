/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.sync

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.database.HistoryPayload
import org.isoron.uhabits.core.database.HistoryPayload.Reference
import org.isoron.uhabits.core.models.RoutineHistory.Check
import org.isoron.uhabits.core.models.RoutineHistory.Exercise
import org.isoron.uhabits.core.models.RoutineHistory.Row
import org.isoron.uhabits.core.models.RoutineHistory.Section
import org.isoron.uhabits.core.models.RoutineHistory.Version
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

/** Inactive v2 history projection. Existing habit and entry validation stays with the transport. */
internal object RoutineHistoryWire {
    private const val LIMIT = 1024 * 1024

    // Count compact UTF-8 JSON like the PC. org.json escapes different characters on Android and JVM.
    private fun quotedSize(text: String): Long {
        var bytes = 2L
        var offset = 0
        while (offset < text.length) {
            val point = text.codePointAt(offset)
            offset += Character.charCount(point)
            bytes += when (point) {
                8, 9, 10, 12, 13, '"'.code, '\\'.code -> 2
                in 0..31 -> 6
                in 32..127 -> 1
                in 128..2047 -> 2
                in 0xd800..0xdfff -> throw IllegalArgumentException("Unpaired surrogate")
                in 2048..65535 -> 3
                else -> 4
            }
        }
        return bytes
    }

    // Python's compact JSON uses the shortest decimal round-tripping to the same binary64.
    // BigDecimal.toString() preserves input scale and older JVMs can print extra Double digits.
    private fun decimalSize(value: Double): Long {
        require(value.isFinite())
        if (value == 0.0) return if (value.toRawBits() < 0) 4L else 3L
        val magnitude = abs(value)
        val exact = BigDecimal(magnitude)
        val sign = if (value < 0) 1L else 0L
        for (digits in 1..17) {
            var rounded = exact.round(MathContext(digits, RoundingMode.HALF_EVEN))
            if (rounded.toDouble() != magnitude) {
                // At a power of two the interval above the value can be wider than below.
                if (rounded >= exact) continue
                rounded = rounded.add(rounded.ulp())
                if (rounded.toDouble() != magnitude) continue
            }
            val shortest = rounded.stripTrailingZeros()
            val exponent = shortest.precision() - shortest.scale() - 1
            if (exponent in -4..15) {
                return sign + shortest.toPlainString().length + if (shortest.scale() <= 0) 2 else 0
            }
            // One leading digit, optional fraction, 'e', sign and at least two exponent digits.
            val mantissa = if (shortest.precision() == 1) 1 else shortest.precision() + 1
            return sign + mantissa + 2 + maxOf(2, abs(exponent).toString().length)
        }
        throw IllegalArgumentException("Invalid decimal")
    }

    private fun size(value: Any, depth: Int = 0): Long {
        require(depth <= 16)
        return when (value) {
            is JSONObject -> 2L + maxOf(0, value.length() - 1) + value.keys().asSequence().sumOf {
                quotedSize(it) + 1 + size(value.get(it), depth + 1)
            }
            is JSONArray -> 2L + maxOf(0, value.length() - 1) + (0 until value.length()).sumOf {
                size(value.get(it), depth + 1)
            }
            is String -> quotedSize(value)
            is BigDecimal, is Double, is Float -> decimalSize((value as Number).toDouble())
            else -> value.toString().length.toLong()
        }
    }

    private fun JSONObject.fields(vararg names: String) = require(keys().asSequence().toSet() == names.toSet())
    private fun JSONObject.text(key: String) = get(key) as String
    private fun JSONObject.optional(key: String) = if (get(key) === JSONObject.NULL) null else text(key)
    private fun JSONObject.number(key: String): Long {
        val n = get(key)
        require(n is Int || n is Long)
        return (n as Number).toLong().also { require(it >= 0) }
    }

    private fun JSONObject.items(key: String, count: String): List<JSONObject> {
        val array = getJSONArray(key)
        require(number(count) == array.length().toLong())
        return List(array.length()) { array.getJSONObject(it) }
    }

    private fun date(value: String): LocalDate {
        require(value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))
        val (y, m, d) = value.split("-").map(String::toInt)
        require(y >= 1600 && m in 1..12 && d in 1..31)
        return LocalDate(y, m, d).also { require(it.toCSVString() == value) }
    }

    private fun decode(uuid: String, data: JSONObject, description: String): HistoryPayload {
        require(uuid.matches(Regex("[0-9a-fA-F]{32}")) && size(data) <= LIMIT)
        data.fields("format", "versions", "version_count", "checks", "check_count")
        require(data.number("format") == 2L)
        val versions = data.items("versions", "version_count").map { v ->
            v.fields("id", "parent", "from", "weekdays", "description", "intro", "sections", "section_count", "rows", "row_count")
            val bits = v.text("weekdays")
            require(bits.matches(Regex("[01]{7}")) && v.text("description") == description)
            val rows = v.items("rows", "row_count").map { r ->
                r.fields("id", "source", "name", "prescription", "guidance", "rest")
                Row(r.text("id"), Exercise(r.text("source"), r.text("name"), r.text("prescription"), r.optional("guidance"), r.optional("rest")))
            }
            val sections = v.items("sections", "section_count").map {
                it.fields("title", "body")
                Section(it.text("title"), it.text("body"))
            }
            Version(
                v.text("id"), v.optional("parent"), v.optional("from")?.let(::date),
                DayOfWeek.values().filter { bits[it.ordinal] == '1' }.toSet(), rows, description, v.text("intro"), sections
            )
        }
        val checks = mutableMapOf<Check, Reference>()
        for (c in data.items("checks", "check_count")) {
            c.fields("day", "exercise", "version", "checked")
            val key = Check(uuid, date(c.text("day")), c.text("exercise"))
            require(checks.put(key, Reference(c.text("version"), c.get("checked") as Boolean)) == null)
        }
        return HistoryPayload(uuid, versions, checks)
    }

    fun encode(history: HistoryPayload): JSONObject {
        val versions = JSONArray()
        for (v in history.versions) {
            val rows = JSONArray()
            for ((id, e) in v.rows) {
                rows.put(
                    JSONObject().put("id", id).put("source", e.source).put("name", e.name)
                        .put("prescription", e.prescription).put("guidance", e.guidance ?: JSONObject.NULL)
                        .put("rest", e.rest ?: JSONObject.NULL)
                )
            }
            val sections = JSONArray()
            for (s in v.sections) sections.put(JSONObject().put("title", s.title).put("body", s.body))
            versions.put(
                JSONObject().put("id", v.versionId).put("parent", v.parentId ?: JSONObject.NULL)
                    .put("from", v.effectiveFrom?.toCSVString() ?: JSONObject.NULL)
                    .put("weekdays", DayOfWeek.values().joinToString("") { if (it in v.weekdays) "1" else "0" })
                    .put("description", v.description).put("intro", v.introduction)
                    .put("sections", sections).put("section_count", sections.length())
                    .put("rows", rows).put("row_count", rows.length())
            )
        }
        val checks = JSONArray()
        for ((key, ref) in history.checks) {
            checks.put(
                JSONObject().put("day", key.day.toCSVString()).put("exercise", key.exerciseId)
                    .put("version", ref.version).put("checked", ref.checked)
            )
        }
        val data = JSONObject().put("format", 2).put("versions", versions).put("version_count", versions.length())
            .put("checks", checks).put("check_count", checks.length())
        require(decode(history.uuid, data, history.versions.first().description) == history)
        return data
    }

    private fun identity(data: JSONObject, server: String) {
        require(server.isNotBlank() && data.text("server_id") == server && data.number("protocol") == 2L)
    }

    private fun histories(frame: JSONObject, server: String): Map<String, HistoryPayload> {
        identity(frame, server)
        require(size(frame) <= 16 * LIMIT)
        val records = frame.getJSONObject("records")
        require(records.length() <= 100_000)
        val result = mutableMapOf<String, HistoryPayload>()
        for (key in records.keys()) {
            if (key.startsWith("habit:")) {
                require((records.getJSONObject(key).get("targetValue") as Number).toDouble().isFinite())
                continue
            }
            if (key.startsWith("entry:")) continue
            require(key.startsWith("history:"))
            val uuid = key.removePrefix("history:")
            val description = records.getJSONObject("habit:$uuid").text("description")
            result[uuid] = decode(uuid, records.getJSONObject(key), description)
        }
        require(frame.number("history_count") == result.size.toLong())
        return result
    }

    private fun requireExtension(base: Map<String, HistoryPayload>, next: Map<String, HistoryPayload>) {
        for ((uuid, old) in base) {
            val current = next.getValue(uuid)
            require(current.versions.take(old.versions.size) == old.versions && current.checks.keys.containsAll(old.checks.keys))
        }
    }

    /** Check before any replay. Pending is the complete v2 commit request, never a v1 cache. */
    fun compatible(server: String, capabilities: JSONObject?, base: JSONObject, pending: JSONObject?): Boolean = try {
        identity(requireNotNull(capabilities), server)
        require(capabilities.number("history_format") == 2L)
        val before = histories(base, server)
        val revision = base.number("revision")
        if (pending != null) {
            pending.fields("server_id", "protocol", "request_id", "base_revision", "records", "history_count")
            val id = pending.text("request_id")
            require(id.isNotBlank() && id.codePointCount(0, id.length) <= 80 && pending.number("base_revision") == revision)
            requireExtension(before, histories(pending, server))
        }
        true
    } catch (_: Exception) {
        false
    }

    /** A missing reply never authorizes application. */
    fun verify(
        server: String,
        capabilities: JSONObject?,
        base: JSONObject,
        reply: JSONObject?,
        pending: JSONObject? = null,
        local: JSONObject? = null
    ): Map<String, HistoryPayload>? = try {
        require(compatible(server, capabilities, base, pending))
        val before = histories(base, server)
        val revision = base.number("revision")
        val remote = histories(requireNotNull(reply), server)
        require(reply.number("revision") >= revision)
        if (reply.number("revision") == revision) require(remote == before)
        requireExtension(before, remote)
        if (pending != null) {
            require(reply.text("request_id") == pending.text("request_id"))
            require(SyncMerge.canonical(reply.getJSONObject("records")) == SyncMerge.canonical(pending.getJSONObject("records")))
        }
        if (local != null) {
            val current = histories(local, server)
            requireExtension(before, current)
            for (key in current.keys + remote.keys) {
                require(current[key] == before[key] || remote[key] == before[key] || remote[key] == current[key])
                if (key !in before) {
                    val parent = "habit:$key"
                    val other = (if (key in current) reply else local).getJSONObject("records")
                    if (base.getJSONObject("records").has(parent) || other.has(parent)) {
                        val history = current[key] ?: remote.getValue(key)
                        require(other.getJSONObject(parent).text("description") == history.versions.first().description)
                    }
                }
            }
        }
        remote
    } catch (_: Exception) {
        null
    }
}
