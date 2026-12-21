/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.sync.ConflictChoice
import org.isoron.uhabits.sync.SyncConflict
import org.isoron.uhabits.sync.SyncConflictItem
import org.json.JSONObject
import java.text.DecimalFormat

/** Uses snapshots from the actual merge, never a fabricated comparison or timestamp. */
internal object SyncConflictSheet {
    fun show(activity: AppCompatActivity, conflict: SyncConflict, onChoice: (ConflictChoice?) -> Unit) {
        val preserving = conflict.preservation != null
        val choose = !preserving || conflict.items.any { it.appRecord != null && it.pcRecord != null }
        val ui = InteractionUi(activity)
        val panel = ui.column().apply { setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(12)) }
        val dialog = ui.sheet(activity, panel)
        panel.addView(LinearLayout(ui.context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text(if (preserving) "중단된 동기화 확인" else "변경 내용 확인", 22f, true).apply { ViewCompat.setAccessibilityHeading(this, true) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ui.close("닫기") { dialog.cancel() })
        })
        panel.addView(ui.text(if (conflict.labels.size == 1) conflict.labels.first() else "서로 다른 기록 ${conflict.labels.size}개", 14f, muted = true).apply {
            setPadding(0, ui.dp(6), 0, ui.dp(12))
        })
        val body = ui.column()
        val message = when {
            !preserving -> "앱과 PC에서 수정한 기록이 달라요."
            choose -> "한쪽에만 있는 기록은 모두 살립니다. 양쪽에 값이 다른 기록만 어느 쪽을 쓸지 선택해 주세요."
            else -> "동기화가 중단되어 삭제 여부를 알 수 없어요. 한쪽에만 있는 기록을 양쪽에 모두 복원할까요?"
        }
        body.addView(ui.text(message, 14f, muted = true).apply { setPadding(0, 0, 0, ui.dp(8)) })
        val choices = mutableMapOf<ConflictChoice, Pair<LinearLayout, RadioButton>>()
        var selected: ConflictChoice? = null
        val apply = ui.button(if (preserving) "기록 보존하고 합치기" else "선택한 기록 적용", true) { }.apply { isEnabled = !choose }
        for ((choice, title) in listOf(ConflictChoice.APP to "앱 기록", ConflictChoice.PC to "PC 기록")) {
            val option = ui.column().apply {
                setPadding(0, ui.dp(12), 0, ui.dp(12))
                org.isoron.uhabits.activities.common.views.LoopA.rules(this, ui.color(R.attr.loopInteractionOutline), bottom = true)
                isFocusable = choose; isClickable = choose
                if (choose) contentDescription = "$title 선택"
            }
            val heading = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL }
            val radio = RadioButton(ui.context).apply {
                buttonTintList = ui.context.getColorStateList(R.color.li_radio_tint)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isClickable = false; isFocusable = false
                minWidth = ui.dp(48); minHeight = ui.dp(48)
            }
            if (choose) heading.addView(radio, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
            heading.addView(ui.column().apply {
                addView(ui.text(title, 15f, true))
                addView(ui.text("수정 시각 정보 없음", 12f, muted = true).apply { setPadding(0, ui.dp(4), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            option.addView(heading)
            val values = ui.column().apply {
                setPadding(0, ui.dp(4), 0, ui.dp(8))
            }
            option.addView(values, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(4) })
            if (conflict.items.isEmpty()) values.addView(ui.text("비교 내용을 불러오지 못했습니다. 나중에 다시 동기화해 주세요.", 14f))
            conflict.items.forEach { item ->
                if (conflict.items.size > 1) values.addView(ui.text(item.label, 14f, true).apply { setPadding(0, ui.dp(12), 0, ui.dp(6)) })
                fields(item, choice, preserving).forEach { (label, value) ->
                    val line = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, ui.dp(4), 0, 0) }
                    line.addView(ui.text(label, 13f, muted = true), LinearLayout.LayoutParams(ui.dp(60), -2))
                    line.addView(ui.text(value, 15f), LinearLayout.LayoutParams(0, -2, 1f))
                    values.addView(line)
                }
            }
            body.addView(option, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(8) })
            if (!choose) continue
            choices[choice] = option to radio
            option.setOnClickListener {
                selected = choice
                choices.forEach { (key, views) ->
                    views.first.isSelected = key == choice; views.second.isChecked = key == choice
                    ViewCompat.setStateDescription(views.first, if (key == choice) "선택됨" else "선택 안 됨")
                }
                apply.isEnabled = conflict.items.isNotEmpty()
            }
            ViewCompat.setAccessibilityDelegate(option, object : androidx.core.view.AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = RadioButton::class.java.name; info.isCheckable = true; info.isChecked = option.isSelected
                }
            })
        }
        panel.addView(ScrollView(ui.context).apply { addView(body) }, LinearLayout.LayoutParams(-1, -2, 1f))
        val info = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, ui.dp(4), 0, ui.dp(8)) }
        info.addView(ui.text(if (preserving) "삭제하려면 복구 후 따로 편집해 주세요." else "다른 변경 사항은 함께 합쳐집니다.", 13f, muted = true), LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(info)
        apply.minHeight = ui.dp(50); apply.minimumHeight = ui.dp(50)
        apply.setOnClickListener { dialog.dismiss(); onChoice(selected) }
        val later = ui.button("나중에 결정") { dialog.cancel() }.apply {
            minHeight = ui.dp(50); minimumHeight = ui.dp(50)
            background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, ui.color(R.attr.routineCompleted), 12)
            setTextColor(ui.color(R.attr.loopInteractionPrimary))
        }
        val bars = ViewCompat.getRootWindowInsets(activity.window.decorView)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        val width = activity.resources.displayMetrics.widthPixels - (bars?.left ?: 0) - (bars?.right ?: 0) - ui.dp(48)
        val gap = ui.dp(10)
        val equal = (width - gap) / 2
        val stacked = listOf(later, apply).any { it.paint.measureText(it.text.toString()) + ui.dp(24) > equal }
        panel.addView(LinearLayout(ui.context).apply {
            orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            listOf(later, apply).forEachIndexed { index, button ->
                button.setPadding(ui.dp(12), 0, ui.dp(12), 0)
                addView(button, LinearLayout.LayoutParams(if (stacked) -1 else 0, ui.dp(50), if (stacked) 0f else 1f).apply {
                    if (index > 0) { if (stacked) topMargin = gap else marginStart = gap }
                })
            }
        }, LinearLayout.LayoutParams(-1, -2))
        dialog.show()
    }

    internal fun fields(item: SyncConflictItem, choice: ConflictChoice, preserving: Boolean = false): List<Pair<String, String>> {
        val record = if (choice == ConflictChoice.APP) item.appRecord else item.pcRecord
        if (record == null) return listOf("상태" to if (preserving) "기록 없음" else "삭제됨")
        if (item.key.startsWith("entry:")) {
            val value = record.optInt("value", Entry.UNKNOWN)
            val status = when {
                value == Entry.UNKNOWN -> "미기록"
                value == Entry.SKIP -> "건너뜀"
                item.habit?.optInt("type") == HabitType.NUMERICAL.value -> "${DecimalFormat("0.###").format(value / 1000.0)} ${item.habit.optString("unit")}".trim()
                value == Entry.YES_MANUAL -> "완료"
                value == Entry.YES_AUTO -> "자동 완료"
                else -> "미완료"
            }
            return listOf("상태" to status, "메모" to record.optString("notes").ifBlank { "메모 없음" })
        }
        val labels = linkedMapOf("name" to "이름", "description" to "설명", "question" to "질문", "freqNum" to "반복 횟수", "freqDen" to "반복 기간", "targetType" to "목표 조건", "targetValue" to "목표", "unit" to "단위", "category" to "분류", "archived" to "보관", "reminder" to "알림", "type" to "유형", "color" to "색상", "position" to "순서")
        val other = if (choice == ConflictChoice.APP) item.pcRecord else item.appRecord
        val changed = labels.keys.filter { org.isoron.uhabits.sync.SyncMerge.canonical(record.opt(it)) != org.isoron.uhabits.sync.SyncMerge.canonical(other?.opt(it)) }
        return (listOf("name") + changed).distinct().filter { record.has(it) || other?.has(it) == true }.map { key ->
            val value = record.opt(key)
            labels.getValue(key) to when {
                value == null || value == JSONObject.NULL -> "없음"
                key == "archived" -> if (record.optBoolean(key)) "보관됨" else "활성"
                else -> value.toString().ifBlank { "없음" }
            }
        }
    }
}
