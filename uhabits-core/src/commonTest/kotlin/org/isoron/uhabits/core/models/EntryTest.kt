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

package org.isoron.uhabits.core.models

import org.isoron.uhabits.core.models.Entry.Companion.NO
import org.isoron.uhabits.core.models.Entry.Companion.SKIP
import org.isoron.uhabits.core.models.Entry.Companion.UNKNOWN
import org.isoron.uhabits.core.models.Entry.Companion.YES_AUTO
import org.isoron.uhabits.core.models.Entry.Companion.YES_MANUAL
import org.isoron.uhabits.core.models.Entry.Companion.nextToggleValue
import kotlin.test.Test
import kotlin.test.assertEquals

class EntryTest {
    @Test
    fun numericValuesRoundBeforeCheckingForSkip() {
        assertEquals(1063, Entry.numericValueOrNull(1.0625))
        assertEquals(2, Entry.numericValueOrNull(0.0024))
        assertEquals(null, Entry.numericValueOrNull(0.0025))
        assertEquals(null, Entry.numericValueOrNull(0.003))
        assertEquals(4, Entry.numericValueOrNull(0.0035))
        assertEquals(SKIP, Entry.pickerValueOrNull(SKIP / 1000.0))
        assertEquals(UNKNOWN, Entry.pickerValueOrNull(UNKNOWN / 1000.0))
    }

    @Test
    fun numericValuesMustFitTheStorageRange() {
        assertEquals(0, Entry.numericValueOrNull(0.0))
        assertEquals(Int.MAX_VALUE, Entry.numericValueOrNull(2147483.647))
        for (amount in listOf(-0.001, 2147483.648, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(null, Entry.numericValueOrNull(amount))
        }
    }

    @Test
    fun testNextValue() {
        check(
            mapOf(
                YES_AUTO to YES_MANUAL,
                YES_MANUAL to SKIP,
                SKIP to NO,
                NO to UNKNOWN,
                UNKNOWN to YES_MANUAL
            ),
            isSkipEnabled = true,
            areQuestionMarksEnabled = true
        )
        check(
            mapOf(
                YES_AUTO to YES_MANUAL,
                YES_MANUAL to NO,
                SKIP to NO,
                NO to UNKNOWN,
                UNKNOWN to YES_MANUAL
            ),
            isSkipEnabled = false,
            areQuestionMarksEnabled = true
        )
        check(
            mapOf(
                YES_AUTO to YES_MANUAL,
                YES_MANUAL to SKIP,
                SKIP to NO,
                NO to YES_MANUAL,
                UNKNOWN to YES_MANUAL
            ),
            isSkipEnabled = true,
            areQuestionMarksEnabled = false
        )
        check(
            mapOf(
                YES_AUTO to YES_MANUAL,
                YES_MANUAL to NO,
                SKIP to NO,
                NO to YES_MANUAL,
                UNKNOWN to YES_MANUAL
            ),
            isSkipEnabled = false,
            areQuestionMarksEnabled = false
        )
    }

    private fun check(
        map: Map<Int, Int>,
        isSkipEnabled: Boolean,
        areQuestionMarksEnabled: Boolean
    ) {
        for ((value, expected) in map) {
            assertEquals(
                nextToggleValue(
                    value = value,
                    isSkipEnabled = isSkipEnabled,
                    areQuestionMarksEnabled = areQuestionMarksEnabled
                ),
                expected
            )
        }
    }
}
