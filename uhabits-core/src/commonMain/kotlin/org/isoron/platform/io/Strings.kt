/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.platform.io

expect fun format(format: String, arg: String): String
expect fun format(format: String, arg: Int): String
expect fun format(format: String, arg: Double): String

internal fun parseCsvRecords(text: String): Sequence<List<String>> = sequence {
    var start = 0
    var inQuotes = false
    for (i in text.indices) {
        when (text[i]) {
            // Escaped quotes come in pairs, so they leave the quote state unchanged.
            '"' -> inQuotes = !inQuotes
            '\r', '\n' -> if (!inQuotes) {
                if (i > start) yield(parseCsvLine(text.substring(start, i)))
                start = i + 1
            }
        }
    }
    require(!inQuotes) { "Unclosed quoted CSV field" }
    if (start < text.length) yield(parseCsvLine(text.substring(start)))
}

fun parseCsvLine(line: String): List<String> {
    val result = mutableListOf<String>()
    val sb = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        if (inQuotes) {
            if (c == '"') {
                if (i + 1 < line.length && line[i + 1] == '"') {
                    sb.append('"')
                    i++
                } else {
                    inQuotes = false
                }
            } else {
                sb.append(c)
            }
        } else {
            when (c) {
                ',' -> {
                    result.add(sb.toString())
                    sb.clear()
                }
                '"' -> inQuotes = true
                else -> sb.append(c)
            }
        }
        i++
    }
    result.add(sb.toString())
    return result
}

fun csvLine(fields: Array<String>): String {
    return fields.joinToString(",") { field ->
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"${field.replace("\"", "\"\"")}\""
        } else {
            field
        }
    } + "\n"
}
