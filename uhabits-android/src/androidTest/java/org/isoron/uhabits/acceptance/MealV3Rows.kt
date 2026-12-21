/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.database.sqlite.SQLiteDatabase
import android.util.JsonReader
import android.util.JsonToken
import java.io.StringReader
import java.time.LocalDate
import java.util.Base64
import java.util.UUID
import org.isoron.uhabits.meals.MealPayload
import org.json.JSONObject

/** All calls take place on closed-to-writers test fixtures or inside the helper transaction. */
internal object MealV3Rows {
    const val parents = "CREATE TABLE meals (id TEXT PRIMARY KEY, version INTEGER NOT NULL DEFAULT 0, " +
        "payload TEXT, dirty INTEGER NOT NULL DEFAULT 1, analysis_id TEXT NOT NULL, day TEXT)"
    const val meta = "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)"
    const val days = "CREATE INDEX meals_day ON meals(day)"
    const val children = "CREATE TABLE meal_photos (meal_id TEXT PRIMARY KEY REFERENCES meals(id) " +
        "ON DELETE CASCADE, photo TEXT NOT NULL)"

    private fun SQLiteDatabase.values(sql: String) = rawQuery(sql, null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    private fun SQLiteDatabase.count(table: String): Long =
        compileStatement("SELECT count(*) FROM $table").use { it.simpleQueryForLong() }

    private fun SQLiteDatabase.columns(table: String) = rawQuery("PRAGMA table_info($table)", null).use { c ->
        buildList {
            while (c.moveToNext()) add(listOf(c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5)))
        }
    }

    fun structure(db: SQLiteDatabase, version: Int) = with(db) {
        check(version in 1..3)
        val expected = setOf("meals", "meta") + if (version == 3) setOf("meal_photos") else emptySet()
        check(values("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' " +
            "AND name!='android_metadata'").toSet() == expected)
        check(values("SELECT name FROM sqlite_master WHERE type IN ('trigger','view')").isEmpty())
        fun key(name: String) = listOf(name, "TEXT", "0", null, "1")
        fun text(name: String, required: String = "1") = listOf(name, "TEXT", required, null, "0")
        val layout = listOf(key("id"), listOf("version","INTEGER","1","0","0"), text("payload","0"),
            listOf("dirty","INTEGER","1","1","0"), text("analysis_id"))
        check(columns("meals") == if (version == 1) layout else layout + listOf(text("day","0")))
        check(columns("meta") == listOf(key("key"), text("value")))
        val indexes = rawQuery("PRAGMA index_list(meals)", null).use { c ->
            buildSet { while (c.moveToNext()) if (c.getString(3) != "pk") {
                check(c.getInt(2) == 0 && c.getInt(4) == 0)
                add(c.getString(1))
            } }
        }
        check(indexes == if (version == 1) emptySet<String>() else setOf("meals_day"))
        if (version >= 2) rawQuery("PRAGMA index_info(meals_day)", null).use { c ->
            check(c.moveToFirst() && c.getString(2) == "day" && !c.moveToNext())
        }
        if (version == 3) {
            check(columns("meal_photos") == listOf(key("meal_id"), text("photo")))
            rawQuery("PRAGMA foreign_key_list(meal_photos)", null).use { c ->
                check(c.moveToFirst() && c.getString(2) == "meals" && c.getString(3) == "meal_id" &&
                    c.getString(4) == "id" && c.getString(6) == "CASCADE" && !c.moveToNext())
            }
            check(count("meal_photos WHERE meal_id IS NULL OR typeof(photo)!='text' OR photo=''") == 0L)
        }
        check(count("meals WHERE id IS NULL OR typeof(id)!='text' OR typeof(version)!='integer' " +
            "OR typeof(dirty)!='integer' OR typeof(analysis_id)!='text' OR typeof(payload) NOT IN ('null','text')") == 0L)
        check(count("meta WHERE key IS NULL OR typeof(key)!='text' OR typeof(value)!='text'") == 0L)
        check(values("PRAGMA integrity_check") == listOf("ok"))
        check(values("PRAGMA foreign_key_check").isEmpty())
    }

    // Read an ID only, close the cursor, then allow the callback to update that same row.
    fun forEachId(db: SQLiteDatabase, activeOnly: Boolean = false, block: (String) -> Unit) {
        var lower: String? = null
        while (true) {
            val filters = listOfNotNull(if (activeOnly) "payload IS NOT NULL" else null, lower?.let { "id>?" })
            val where = if (filters.isEmpty()) "" else filters.joinToString(" AND ", " WHERE ")
            val id = db.rawQuery("SELECT id FROM meals$where ORDER BY id LIMIT 1", lower?.let { arrayOf(it) })
                .use { if (it.moveToFirst()) it.getString(0) else null } ?: break
            check(UUID.fromString(id).toString().equals(id, ignoreCase = true))
            block(id)
            lower = id
        }
    }

    private fun SQLiteDatabase.readText(sql: String, id: String): String =
        compileStatement(sql).use { it.bindString(1, id); it.simpleQueryForString() }

    // Android's JsonReader and JSONObject both accept mixed-case literals, raw control
    // characters and unknown escapes. Validate tokens before either decoder can normalize them.
    private val literal = Regex("""true|false|null|-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

    private fun requireJsonTokens(text: String) {
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                ' ', '\t', '\r', '\n', ':', ',', '{', '}', '[', ']' -> i++
                '"' -> {
                    i++
                    while (i < text.length && text[i] != '"') {
                        val c = text[i++]
                        require(c >= ' ')
                        if (c != '\\') continue
                        require(i < text.length)
                        when (text[i++]) {
                            '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
                            'u' -> repeat(4) {
                                require(i < text.length && text[i++] in "0123456789abcdefABCDEF")
                            }
                            else -> throw IllegalArgumentException("Invalid JSON escape")
                        }
                    }
                    require(i < text.length)
                    i++
                }
                else -> {
                    val start = i
                    while (i < text.length && text[i] !in " \t\r\n,]}") i++
                    require(literal.matches(text.substring(start, i)))
                }
            }
        }
    }

    // JsonReader checks the nesting and separators, and retains the original numeric values.
    private fun strict(text: String): Any = JsonReader(StringReader(text)).use { reader ->
        fun read(depth: Int): Any {
            require(depth <= 64)
            return when (reader.peek()) {
                JsonToken.BEGIN_OBJECT -> buildMap<String, Any> {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val name = reader.nextName()
                        require(!containsKey(name))
                        put(name, read(depth + 1))
                    }
                    reader.endObject()
                }
                JsonToken.BEGIN_ARRAY -> buildList {
                    reader.beginArray()
                    while (reader.hasNext()) add(read(depth + 1))
                    reader.endArray()
                }
                JsonToken.BOOLEAN -> reader.nextBoolean()
                JsonToken.NUMBER -> reader.nextString().toBigDecimal().stripTrailingZeros()
                JsonToken.STRING -> reader.nextString()
                JsonToken.NULL -> { reader.nextNull(); JSONObject.NULL }
                else -> error("Malformed meal")
            }
        }
        read(0).also { require(it is Map<*, *> && reader.peek() == JsonToken.END_DOCUMENT) }
    }

    fun parent(db: SQLiteDatabase, id: String): JSONObject {
        val text = db.readText("SELECT payload FROM meals WHERE id=?", id)
        requireJsonTokens(text)
        val original = strict(text)
        return JSONObject(text).also { check(strict(it.toString()) == original) }
    }

    fun photo(db: SQLiteDatabase, id: String): String? {
        if (!db.rawQuery("SELECT 1 FROM meal_photos WHERE meal_id=?", arrayOf(id)).use { it.moveToFirst() }) return null
        return db.readText("SELECT photo FROM meal_photos WHERE meal_id=?", id)
    }

    fun checkPhoto(expected: String, actual: String) {
        val equalBytes = Base64.getDecoder().decode(expected).contentEquals(Base64.getDecoder().decode(actual))
        check(expected == actual && equalBytes)
    }

    fun compare(expected: JSONObject, actual: JSONObject) {
        checkPhoto(expected.get("photo") as String, actual.get("photo") as String)
        check(strict(expected.toString()) == strict(actual.toString()))
    }

    private fun validate(meal: JSONObject, largeFixture: Boolean) {
        val date = meal.get("date") as String
        require(date.length == 10 && LocalDate.parse(date).toString() == date)
        require(meal.get("title") is String && meal.get("note") is String && meal.get("confirmed") is Boolean)
        val photo = meal.get("photo") as String
        if (photo.isNotEmpty()) {
            require((largeFixture || photo.length <= 800_000) && photo.length % 4 == 0)
            val raw = Base64.getDecoder().decode(photo)
            require(raw.size >= 4 && (largeFixture || raw.size <= 600_000))
            require(raw[0] == (-1).toByte() && raw[1] == 0xd8.toByte() && raw[2] == (-1).toByte())
        }
        val foods = meal.getJSONArray("items")
        for (i in 0 until foods.length()) {
            val food = foods.getJSONObject(i)
            require(food.get("name") is String && food.get("source") is String)
            for ((key, max) in listOf("grams" to 10000.0, "kcal_per_100g" to 1000.0)) {
                val value = food.get(key)
                require(value is Number && value.toDouble() in 0.0..max)
            }
        }
    }

    private data class State(val rowid: Long, val version: Long, val dirty: Long, val analysis: String, val deleted: Boolean)
    private data class Row(val state: State, val meal: JSONObject?)

    private fun row(db: SQLiteDatabase, schema: Int, id: String, largeFixture: Boolean): Row {
        val day = if (schema == 1) "NULL" else "day"
        val (state, indexed) = db.rawQuery("SELECT rowid,version,dirty,analysis_id,payload IS NULL,$day FROM meals WHERE id=?",
            arrayOf(id)).use { c ->
            check(c.moveToFirst())
            State(c.getLong(0), c.getLong(1), c.getLong(2), c.getString(3), c.getInt(4) == 1) to c.getString(5)
        }
        check(UUID.fromString(state.analysis).toString().equals(state.analysis, ignoreCase = true))
        val child = if (schema == 3) photo(db, id) else null
        val meal = if (state.deleted) {
            check(child == null)
            null
        } else {
            val body = parent(db, id)
            if (schema == 3) check(body.opt("photo") == "")
            requireNotNull(MealPayload.join(body, child)).also { validate(it, largeFixture) }
        }
        if (schema >= 2) check(indexed == meal?.getString("date"))
        return Row(state, meal)
    }

    private fun metadata(db: SQLiteDatabase) = db.rawQuery("SELECT key,value FROM meta", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
    }

    data class Differences(val ids: Set<String>, val metaKeys: Set<String>)

    fun differences(old: SQLiteDatabase, latest: SQLiteDatabase, largeFixture: Boolean): Differences {
        val prior = old.values("SELECT id FROM meals").toSet()
        val current = latest.values("SELECT id FROM meals").toSet()
        val changed = (prior + current).filterTo(mutableSetOf()) { id ->
            if (id !in prior || id !in current) return@filterTo true
            val before = row(old, old.version, id, largeFixture)
            val after = row(latest, latest.version, id, largeFixture)
            before.state != after.state || before.meal?.let { strict(it.toString()) } != after.meal?.let { strict(it.toString()) }
        }
        val a = metadata(old)
        val b = metadata(latest)
        return Differences(changed, (a.keys + b.keys).filterTo(mutableSetOf()) { a[it] != b[it] })
    }

    fun verify(db: SQLiteDatabase, schema: Int, largeFixture: Boolean, original: SQLiteDatabase? = null) {
        structure(db, schema)
        if (original != null) {
            structure(original, original.version)
            check(metadata(original) == metadata(db) && original.count("meals") == db.count("meals"))
        }
        var photos = 0L
        var seen = 0L
        forEachId(db) { id ->
            val current = row(db, schema, id, largeFixture)
            seen++
            if (!current.meal?.getString("photo").isNullOrEmpty()) photos++
            if (original != null) {
                val saved = row(original, original.version, id, largeFixture)
                check(saved.state == current.state)
                if (saved.meal != null) compare(saved.meal, requireNotNull(current.meal))
            }
        }
        check(seen == db.count("meals"))
        if (schema == 3) check(photos == db.count("meal_photos"))
    }
}
