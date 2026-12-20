/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.sql.DriverManager
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Reproducible pre-migration data, independent of the candidate schema and photo transform. */
internal object LegacyMeals {
    const val day = "2032-02-29"
    const val otherDay = "2032-03-01"

    data class Row(val key: Int, val payload: JSONObject?, val version: Long, val dirty: Int) {
        val id = "ABCD0000-0000-4000-8000-00000000000$key".lowercase()
        val analysis = "ABCD0000-0000-4000-8001-00000000000$key"
    }

    // Generated with ImageIO: a 64x64 grayscale square, black left half, white right half.
    private val bars = Base64.getDecoder().decode(
        "/9j/4AAQSkZJRgABAgAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIs" +
        "IxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCABAAEABAREA/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcI" +
        "CQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcY" +
        "GRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKj" +
        "pKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/9oACAEBAAA/APn+" +
        "iiivv+iiivgCiiivv+iiivgCiiivv+iiivgCiiivv+iiivgCiiivv+iiivgCiiivv+iiivgCiiivv+iiivgCiiiv" +
        "v+iiiv/Z"
    )

    // Insert legal comment segments before EOI for exact byte limits.
    fun jpeg(size: Int): ByteArray {
        val bytes = ByteArrayOutputStream(size)
        DataOutputStream(bytes).use { out ->
            out.write(bars, 0, bars.size - 2)
            var left = size - bars.size
            require(left >= 4)
            while (left > 0) {
                val length = if (left > 65537) minOf(65537, left - 4) else left
                out.writeShort(0xfffe)
                out.writeShort(length - 2)
                out.write(ByteArray(length - 4) { (it % 127).toByte() })
                left -= length
            }
            out.writeShort(0xffd9)
        }
        return bytes.toByteArray()
    }

    fun meal(photo: String = "", date: String = day) = JSONObject()
        .put("date", date).put("title", "늦은 점심").put("photo", photo)
        .put("items", JSONArray("""[
            {"name":"쌀밥","grams":112.3456789123,"kcal_per_100g":144.25,"source":"분석"},
            {"name":"국","grams":100,"kcal_per_100g":19.0625,"source":"직접 입력"}
        ]"""))
        .put("note", "한글\n🍚").put("confirmed", true)

    fun rows(size: Int = 4096) = listOf(
        Row(3, meal(Base64.getEncoder().encodeToString(jpeg(size))), 19, 0),
        Row(1, meal().put("confirmed", false), 0, 1),
        Row(4, null, 8, 1),
        Row(2, meal(Base64.getEncoder().encodeToString(jpeg(4097)), otherDay), 12, 1),
    )

    val meta = mapOf("cursor" to "21", "server_id" to "synthetic-server", "extra" to "보존")

    fun database(file: File, version: Int, rows: List<Row>, metadata: Map<String, String> = meta) {
        require(version == 1 || version == 2)
        check(file.createNewFile())
        DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
            db.createStatement().use { sql ->
                val dayColumn = if (version == 2) ", day TEXT" else ""
                sql.execute("CREATE TABLE meals (id TEXT PRIMARY KEY, version INTEGER NOT NULL DEFAULT 0, " +
                    "payload TEXT, dirty INTEGER NOT NULL DEFAULT 1, analysis_id TEXT NOT NULL$dayColumn)")
                if (version == 2) sql.execute("CREATE INDEX meals_day ON meals(day)")
                sql.execute("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
                sql.execute("PRAGMA user_version=$version")
            }
            val values = if (version == 1) "?,?,?,?,?,?" else "?,?,?,?,?,?,?"
            db.prepareStatement("INSERT INTO meals(rowid,id,version,payload,dirty,analysis_id" +
                (if (version == 2) ",day" else "") + ") VALUES ($values)").use { insert ->
                rows.forEachIndexed { index, row ->
                    insert.setInt(1, 10 + 3 * index)
                    insert.setString(2, row.id)
                    insert.setLong(3, row.version)
                    insert.setString(4, row.payload?.toString())
                    insert.setInt(5, row.dirty)
                    insert.setString(6, row.analysis)
                    if (version == 2) insert.setString(7, row.payload?.getString("date"))
                    check(insert.executeUpdate() == 1)
                }
            }
            db.prepareStatement("INSERT INTO meta VALUES(?,?)").use { insert ->
                for ((key, value) in metadata) {
                    insert.setString(1, key)
                    insert.setString(2, value)
                    check(insert.executeUpdate() == 1)
                }
            }
        }
    }

    fun backup(rows: List<Row>): ByteArray {
        val meals = JSONArray()
        for (row in rows.sortedBy { it.id }) {
            if (row.payload != null) meals.put(JSONObject().put("id", row.id).put("payload", row.payload))
        }
        return JSONObject().put("format", "loop-meals-v1").put("meals", meals).toString().toByteArray()
    }
}
