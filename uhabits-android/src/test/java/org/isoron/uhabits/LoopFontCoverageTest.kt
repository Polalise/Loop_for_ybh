/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The subset font must keep ASCII, every Hangul syllable and every character the default/Korean strings use. */
class LoopFontCoverageTest {
    private val res = File("src/main/res")

    // android.jar hides java.awt at compile time, but the host JDK provides it when the test runs.
    private val awtFont = Class.forName("java.awt.Font")
    private val font: Any by lazy {
        awtFont.getMethod("createFont", Int::class.javaPrimitiveType, File::class.java)
            .invoke(null, 0, File(res, "font/loop_a_variable.ttf"))!!
    }
    private val canDisplay by lazy { awtFont.getMethod("canDisplay", Int::class.javaPrimitiveType) }

    private fun missing(codePoints: Iterable<Int>): List<String> =
        codePoints.filter { !(canDisplay.invoke(font, it) as Boolean) }.map { "U+%04X(%s)".format(it, String(Character.toChars(it))) }

    @Test fun coversAscii() {
        val gone = missing(0x20..0x7E)
        assertTrue("ASCII missing: $gone", gone.isEmpty())
    }

    @Test fun coversEveryHangulSyllable() {
        val gone = missing(0xAC00..0xD7A3)
        assertTrue("Hangul syllables missing (${gone.size}): ${gone.take(50)}", gone.isEmpty())
    }

    @Test fun coversEveryCharacterUsedByDefaultAndKoreanStrings() {
        val used = sortedSetOf<Int>()
        listOf("values", "values-ko-rKR").forEach { dir ->
            File(res, dir).listFiles { f -> f.extension == "xml" }.orEmpty().forEach { file ->
                val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                val text = doc.documentElement.textContent
                    .replace(Regex("\\\\u([0-9a-fA-F]{4})")) { it.groupValues[1].toInt(16).toChar().toString() }
                    .replace("\\", "")
                text.codePoints().filter { !Character.isWhitespace(it) && !Character.isISOControl(it) && it !in PRIVATE_USE }.forEach { used.add(it) }
            }
        }
        assertTrue("no characters collected from strings", used.isNotEmpty())
        val gone = missing(used)
        assertTrue("Characters used in strings but missing from font (${gone.size}): $gone", gone.isEmpty())
    }

    private companion object {
        // Icon glyphs rendered with fontawesome-webfont.ttf; the original Loop font never had them either.
        val PRIVATE_USE = 0xE000..0xF8FF
    }
}
