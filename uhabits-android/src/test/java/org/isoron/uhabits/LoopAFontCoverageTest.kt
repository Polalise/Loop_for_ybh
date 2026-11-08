/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class LoopAFontCoverageTest {
    private val fontFile = File("src/main/res/font/loop_a_variable.ttf")
    private val mapped = readMappedCodePoints(ByteBuffer.wrap(fontFile.readBytes()))

    private fun missing(codePoints: Iterable<Int>) = codePoints.filterNot(mapped::contains)

    @Test
    fun `font covers every modern Hangul syllable`() {
        assertEquals(emptyList<Int>(), missing(0xAC00..0xD7A3))
    }

    @Test
    fun `font covers ascii and the unit symbols used by records`() {
        assertEquals(emptyList<Int>(), missing(0x20..0x7E))
        assertEquals(emptyList<Int>(), missing("·…→㎏㎝".map(Char::code)))
    }

    @Test
    fun `font covers all Korean string resources`() {
        val files = File("src/main/res/values-ko-rKR").listFiles { file -> file.extension == "xml" }.orEmpty()
        assertTrue(files.isNotEmpty())
        val printable = files.flatMap { it.readText().codePoints().toArray().toList() }.filter { it > 0x20 }
        assertEquals(emptyList<Int>(), missing(printable.distinct()))
    }

    @Test
    fun `font keeps the Han characters FreeType measures to hint Hangul`() {
        assertEquals(emptyList<Int>(), missing("田囗".map(Char::code)))
    }

    @Test
    fun `subset stays within its size budget`() {
        assertTrue("${fontFile.length()} bytes", fontFile.length() <= MAX_FONT_BYTES)
    }

    private companion object {
        const val MAX_FONT_BYTES = 6_000_000L
        const val CMAP_FORMAT_SEGMENTED = 4
        const val CMAP_FORMAT_GROUPS = 12

        fun ByteBuffer.u16(offset: Int) = getShort(offset).toInt() and 0xFFFF

        fun readMappedCodePoints(font: ByteBuffer): Set<Int> {
            val cmap = (0 until font.u16(4)).map { 12 + it * 16 }
                .first { font.getInt(it) == 0x636D6170 }
                .let { font.getInt(it + 8) }
            return (0 until font.u16(cmap + 2))
                .map { cmap + font.getInt(cmap + 8 + it * 8) }
                .flatMap { table ->
                    when (font.u16(table)) {
                        CMAP_FORMAT_SEGMENTED -> readSegments(font, table)
                        CMAP_FORMAT_GROUPS -> readGroups(font, table)
                        else -> emptyList()
                    }
                }.toSet()
        }

        fun readGroups(font: ByteBuffer, table: Int) = (0 until font.getInt(table + 12)).flatMap {
            val group = table + 16 + it * 12
            (font.getInt(group)..font.getInt(group + 4)).toList()
        }

        fun readSegments(font: ByteBuffer, table: Int): List<Int> {
            val doubledCount = font.u16(table + 6)
            val ends = table + 14
            val starts = ends + doubledCount + 2
            val deltas = starts + doubledCount
            val rangeOffsets = deltas + doubledCount
            return (0 until doubledCount step 2).flatMap { i ->
                (font.u16(starts + i)..font.u16(ends + i)).filter { code ->
                    val rangeOffset = font.u16(rangeOffsets + i)
                    val glyph = if (rangeOffset == 0) {
                        code
                    } else {
                        font.u16(rangeOffsets + i + rangeOffset + 2 * (code - font.u16(starts + i)))
                    }
                    code != 0xFFFF && glyph != 0 && (glyph + font.u16(deltas + i)) and 0xFFFF != 0
                }
            }
        }
    }
}
