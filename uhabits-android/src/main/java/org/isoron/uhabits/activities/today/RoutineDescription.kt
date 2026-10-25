/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

/** A presentation of the description, never a replacement for its stored source. */
internal data class RoutineDescription(
    val introduction: String,
    val exercises: List<Exercise>,
    val sections: List<Section>
) {
    data class Exercise(val name: String, val prescription: String, val guidance: String?, val rest: String? = null)
    data class Section(val title: String, val body: String)

    companion object {
        fun readableLine(line: String): String = line.trim()
            .replace(Regex("^#{1,6}\\s+"), "")
            .replace(Regex("^- \\[[xX]\\]\\s*"), "완료: ")
            .replace(Regex("^- \\[ \\]\\s*"), "미완료: ")
            .replace(Regex("^- "), "• ")
            .removePrefix("> ")

        fun guidanceParagraphs(source: String): List<String> =
            source.split(Regex("(?<=[.!?。])\\s+")).filter { it.isNotBlank() }

        private val exerciseLine = Regex("^\\d+\\.\\s+(.+?)\\s+—\\s+(.+)$")
        private val sectionLine = Regex("^\\d+\\.\\s+(.+)$")
        private fun normalized(name: String) = name.replace("덤벨", "").replace(" ", "")

        fun parse(source: String): RoutineDescription {
            val lines = source.lines()
            val start = lines.indexOfFirst { exerciseLine.matches(it.trim()) }
            // Unknown/custom descriptions remain complete and in their original order.
            if (start < 0) return RoutineDescription(source, emptyList(), emptyList())
            var end = start
            while (end < lines.size && exerciseLine.matches(lines[end].trim())) end++
            val guides = lines.drop(end).mapNotNull { line ->
                val value = line.trim().removePrefix("- ")
                val split = value.indexOf(": ")
                if (line.trim().startsWith("- ") && split > 0) value.substring(0, split) to value.substring(split + 2) else null
            }
            // Reuse only rest times explicitly supplied in the description's rest table.
            val rests = mutableListOf<Pair<String, String>>()
            var inRestTable = false
            lines.drop(end).forEach { line ->
                if (!line.trim().startsWith("|")) {
                    inRestTable = false
                } else {
                    val cells = line.trim().trim('|').split('|').map { it.trim() }
                    if (cells.size == 2 && cells[1].contains("휴식")) inRestTable = true
                    else if (inRestTable && cells.size == 2 && !cells[0].matches(Regex("[-: ]+"))) {
                        cells[0].split(',').forEach { name ->
                            val token = normalized(name.trim().replace(Regex("\\s*등$"), ""))
                            if (token.isNotBlank()) rests.add(token to cells[1])
                        }
                    }
                }
            }
            val exercises = lines.subList(start, end).map { line ->
                val match = exerciseLine.matchEntire(line.trim())!!
                val name = match.groupValues[1]
                Exercise(
                    name, match.groupValues[2],
                    guides.firstOrNull { normalized(it.first) == normalized(name) }?.second,
                    rests.filter { normalized(name).contains(it.first) }.maxByOrNull { it.first.length }?.second
                )
            }
            val sections = mutableListOf<Section>()
            var title = "추가 안내"
            val body = mutableListOf<String>()
            fun flush() {
                if (body.any { it.isNotBlank() }) sections.add(Section(title, body.joinToString("\n").trim()))
                body.clear()
            }
            lines.drop(end).forEach { line ->
                val heading = sectionLine.matchEntire(line.trim())
                if (heading != null) {
                    flush()
                    title = heading.groupValues[1]
                } else body.add(line)
            }
            flush()
            return RoutineDescription(lines.take(start).joinToString("\n").trim(), exercises, sections)
        }
    }
}
