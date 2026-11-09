/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.view.Gravity
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.sync.SyncBlockReason
import org.isoron.uhabits.sync.SyncBlocked
import org.isoron.uhabits.sync.SyncLoss
import org.isoron.uhabits.sync.SyncRecovery

/** Shown after a sync safety stop. Nothing was written to the app or the PC before the user chooses. */
internal object SyncSafetySheet {
    fun show(activity: AppCompatActivity, stop: SyncBlocked, onRecovery: (SyncRecovery) -> Unit) {
        val ui = InteractionUi(activity)
        val panel = ui.column().apply { setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(12)) }
        val dialog = ui.sheet(activity, panel)
        val (title, message) = copy(stop)
        panel.addView(LinearLayout(ui.context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text(title, 22f, true).apply { ViewCompat.setAccessibilityHeading(this, true) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ui.close("닫기") { dialog.cancel() })
        })
        panel.addView(ui.text(message, 15f).apply { setPadding(0, ui.dp(8), 0, ui.dp(8)) })
        val bulk = stop.reason == SyncBlockReason.BULK_DELETE
        if (bulk) {
            panel.addView(ui.text("지우려던 게 맞다면 '삭제 그대로 반영'을 눌러 주세요. 양쪽 기록을 합치면 아무것도 지우지 않아요.", 13f, muted = true).apply {
                setPadding(0, 0, 0, ui.dp(8))
            })
        }
        fun tonal(label: String, textColor: Int, action: () -> Unit) = ui.button(label) { action() }.apply {
            background = LoopA.shape(context, ui.color(R.attr.routineCompleted), 12)
            setTextColor(textColor)
        }
        val actions = buildList {
            add(ui.button("양쪽 기록 합치기", true) { dialog.dismiss(); onRecovery(SyncRecovery.MERGE_ALL) })
            if (bulk) add(tonal("삭제 그대로 반영", ui.color(R.attr.loopInteractionError)) { dialog.dismiss(); onRecovery(SyncRecovery.APPLY_DELETIONS) })
            add(tonal("나중에", ui.color(R.attr.loopInteractionPrimary)) { dialog.cancel() })
        }
        panel.addView(LinearLayout(ui.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, ui.dp(8), 0, 0)
            actions.forEachIndexed { index, button ->
                button.setPadding(ui.dp(12), 0, ui.dp(12), 0)
                addView(button, LinearLayout.LayoutParams(-1, -2).apply { if (index > 0) topMargin = ui.dp(10) })
            }
        }, LinearLayout.LayoutParams(-1, -2))
        dialog.show()
    }

    internal fun copy(stop: SyncBlocked): Pair<String, String> = when (stop.reason) {
        SyncBlockReason.PC_RESTORED -> "PC 기록이 이전 상태로 돌아갔어요" to
            "PC를 백업으로 되돌렸다면 그대로 동기화할 때 앱의 최근 기록이 지워질 수 있어요. 양쪽 기록을 합치면 아무것도 지우지 않아요."
        SyncBlockReason.APP_DB_REPLACED -> "앱 기록이 새로 만들어졌어요" to
            "그대로 동기화하면 PC 기록이 지워질 수 있어요. 양쪽 기록을 합치면 PC 기록을 다시 받아요."
        SyncBlockReason.BULK_DELETE -> "한 번에 많은 기록이 지워져요" to lossText(stop.pcLoss, stop.appLoss)
    }

    /** "PC에서 습관 2개, 앱에서 기록 6개가 지워집니다." A side, or a count, that loses nothing is left out. */
    internal fun lossText(pc: SyncLoss?, app: SyncLoss?): String {
        fun side(name: String, loss: SyncLoss?): String? {
            if (loss == null || loss.isEmpty) return null
            val counts = listOfNotNull("습관 ${loss.habits}개".takeIf { loss.habits > 0 }, "기록 ${loss.entries}개".takeIf { loss.entries > 0 })
            return "${name}에서 ${counts.joinToString("·")}"
        }
        val sides = listOfNotNull(side("PC", pc), side("앱", app))
        return if (sides.isEmpty()) "한 번에 많은 기록이 지워질 수 있어요." else sides.joinToString(", ") + "가 지워집니다."
    }
}
