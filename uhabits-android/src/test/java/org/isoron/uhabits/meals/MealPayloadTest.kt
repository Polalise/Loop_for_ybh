/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import java.io.File
import java.sql.DriverManager
import java.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MealPayloadTest {
    @get:Rule val temp = TemporaryFolder()

    private fun sameJson(expected: Any, actual: Any?): Boolean = when (expected) {
        is JSONObject -> actual is JSONObject && expected.length() == actual.length() &&
            expected.keys().asSequence().all { actual.has(it) && sameJson(expected.get(it), actual.get(it)) }
        is JSONArray -> actual is JSONArray && expected.length() == actual.length() &&
            (0 until expected.length()).all { sameJson(expected.get(it), actual.get(it)) }
        is Number -> actual is Number && expected.toString().toBigDecimal().compareTo(actual.toString().toBigDecimal()) == 0
        else -> actual != null && actual == expected
    }

    private fun roundTrip(original: JSONObject): MealPayload.Parts {
        val before = original.toString()
        val parts = MealPayload.split(original)
        assertTrue(before == original.toString())
        val parent = requireNotNull(parts.payload)
        val stored = parent.toString()
        val result = MealPayload.join(JSONObject(stored), parts.photo)
        assertTrue(sameJson(original, result))
        assertTrue(stored == parent.toString())
        return parts
    }

    @Test
    fun emptyPhotoAndTombstoneNeedNoChild() {
        val empty = roundTrip(LegacyMeals.meal())
        assertNull(empty.photo)
        assertEquals("", empty.payload!!.get("photo"))
        val deleted = MealPayload.split(null)
        assertNull(deleted.payload)
        assertNull(deleted.photo)
        assertNull(MealPayload.join(deleted.payload, deleted.photo))
    }

    @Test
    fun jpegAtLimitAndBeyondCursorWindowKeepsExactTextAndBytes() {
        for (size in listOf(600_000, 600_001, 1_600_000)) {
            val bytes = LegacyMeals.jpeg(size)
            assertEquals(size, bytes.size)
            val photo = Base64.getEncoder().encodeToString(bytes)
            if (size == 1_600_000) assertTrue(photo.length > 2 * 1024 * 1024)
            val parts = roundTrip(LegacyMeals.meal(photo))
            assertEquals("", parts.payload!!.get("photo"))
            assertTrue(parts.photo == photo)
            val joined = MealPayload.join(parts.payload, parts.photo)!!.getString("photo")
            assertTrue(photo == joined)
            assertArrayEquals(bytes, Base64.getDecoder().decode(joined))
        }
    }

    @Test
    fun decimalsKoreanAndUnknownNestedValuesAreIndependentCopies() {
        val meal = LegacyMeals.meal("원문")
            .put("extra", JSONArray("""[null, false, {"photo":"inner","n":9007199254740993}, "100"]"""))
        val (parent, photo) = roundTrip(meal)
        val joined = MealPayload.join(parent, photo)!!
        assertEquals("원문", photo)
        assertEquals("", parent!!.get("photo"))
        assertEquals("한글\n🍚", joined.get("note"))
        assertEquals(9007199254740993L, joined.getJSONArray("extra").getJSONObject(2).getLong("n"))
        joined.getJSONArray("items").getJSONObject(0).put("name", "changed")
        parent.getJSONArray("extra").getJSONObject(2).put("photo", "changed")
        assertEquals("쌀밥", meal.getJSONArray("items").getJSONObject(0).get("name"))
        assertEquals("쌀밥", parent.getJSONArray("items").getJSONObject(0).get("name"))
        assertEquals("inner", meal.getJSONArray("extra").getJSONObject(2).get("photo"))
        assertEquals("inner", joined.getJSONArray("extra").getJSONObject(2).get("photo"))
    }

    @Test
    fun malformedFieldsAreNeverCoercedIntoPhotos() {
        val missing = LegacyMeals.meal().apply { remove("photo") }
        assertFalse(roundTrip(missing).payload!!.has("photo"))
        for (invalid in listOf(JSONObject.NULL, 100, false, JSONArray(), JSONObject())) {
            val parts = roundTrip(LegacyMeals.meal().put("photo", invalid))
            assertNull(parts.photo)
            assertThrows(IllegalArgumentException::class.java) { MealPayload.join(parts.payload, "x") }
        }
        assertThrows(JSONException::class.java) { MealPayload.split(JSONObject("{\"photo\":")) }
    }

    @Test
    fun joinRejectsOrphansEmptyChildrenAndConflictingPhotos() {
        for (parent in listOf(null, JSONObject(), LegacyMeals.meal("original"))) {
            assertThrows(IllegalArgumentException::class.java) { MealPayload.join(parent, "x") }
        }
        assertThrows(IllegalArgumentException::class.java) { MealPayload.join(LegacyMeals.meal(), "") }
    }

    @Test
    fun v1AndV2SqliteMatchLegacyUtf8BackupById() {
        val rows = LegacyMeals.rows()
        val backup = JSONObject(LegacyMeals.backup(rows).toString(Charsets.UTF_8))
        assertEquals("loop-meals-v1", backup.get("format"))
        val meals = backup.getJSONArray("meals")
        assertEquals(3, meals.length())
        val ids = (0 until meals.length()).map { meals.getJSONObject(it).getString("id") }
        assertEquals(rows.filter { it.payload != null }.map { it.id }.sorted(), ids)
        for (version in 1..2) {
            val file = File(temp.root, "v$version.db")
            LegacyMeals.database(file, version, rows)
            DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
                db.createStatement().use { sql ->
                    sql.executeQuery("PRAGMA user_version").use { assertTrue(it.next()); assertEquals(version, it.getInt(1)) }
                    sql.executeQuery("SELECT rowid, * FROM meals ORDER BY rowid").use { result ->
                        assertEquals(if (version == 1) 6 else 7, result.metaData.columnCount)
                        for ((index, row) in rows.withIndex()) {
                            assertTrue(result.next())
                            assertEquals(10 + 3 * index, result.getInt("rowid"))
                            assertEquals(row.id, result.getString("id"))
                            assertEquals(row.version, result.getLong("version"))
                            assertEquals(row.dirty, result.getInt("dirty"))
                            assertEquals(row.analysis, result.getString("analysis_id"))
                            if (version == 2) assertEquals(row.payload?.getString("date"), result.getString("day"))
                            if (row.payload == null) {
                                assertNull(result.getString("payload"))
                            } else {
                                val saved = JSONObject(result.getString("payload"))
                                assertTrue(sameJson(saved, meals.getJSONObject(ids.indexOf(row.id)).getJSONObject("payload")))
                                roundTrip(saved)
                            }
                        }
                        assertFalse(result.next())
                    }
                    sql.executeQuery("SELECT key,value FROM meta").use {
                        assertEquals(LegacyMeals.meta, buildMap { while (it.next()) put(it.getString(1), it.getString(2)) })
                    }
                }
            }
        }
    }
}
