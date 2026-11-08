/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import org.isoron.uhabits.sync.SyncBlockReason
import org.isoron.uhabits.sync.SyncBlocked
import org.isoron.uhabits.sync.SyncLoss
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncSafetySheetCopyTest {
    @Test
    fun lossTextNamesBothSidesAndLeavesOutZeros() {
        assertEquals("PC에서 습관 2개·기록 3개, 앱에서 습관 1개·기록 4개가 지워집니다.", SyncSafetySheet.lossText(SyncLoss(2, 3), SyncLoss(1, 4)))
        assertEquals("PC에서 습관 2개가 지워집니다.", SyncSafetySheet.lossText(SyncLoss(2, 0), SyncLoss(0, 0)))
        assertEquals("앱에서 기록 6개가 지워집니다.", SyncSafetySheet.lossText(null, SyncLoss(0, 6)))
        assertEquals("한 번에 많은 기록이 지워질 수 있어요.", SyncSafetySheet.lossText(null, null))
    }

    @Test
    fun eachStopHasItsOwnTitle() {
        assertEquals("PC 기록이 이전 상태로 돌아갔어요", SyncSafetySheet.copy(SyncBlocked(SyncBlockReason.PC_RESTORED)).first)
        assertEquals("앱 기록이 새로 만들어졌어요", SyncSafetySheet.copy(SyncBlocked(SyncBlockReason.APP_DB_REPLACED)).first)
        val bulk = SyncSafetySheet.copy(SyncBlocked(SyncBlockReason.BULK_DELETE, SyncLoss(0, 5), null))
        assertEquals("한 번에 많은 기록이 지워져요" to "PC에서 기록 5개가 지워집니다.", bulk)
    }
}
