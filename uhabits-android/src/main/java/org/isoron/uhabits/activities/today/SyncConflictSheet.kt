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
    fun show(activity: AppCompatActivity, conflict: SyncConflict, onChoice: (ConflictChoice) -> Unit) {
        val ui = InteractionUi(activity)
        val panel = ui.column().apply { setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(12)) }
        val dialog = ui.sheet(activity, panel)
        panel.addView(ui.text("변경 내용 확인", 26f, true).apply { ViewCompat.setAccessibilityHeading(this, true) })
        panel.addView(ui.text(if (conflict.labels.size == 1) conflict.labels.first() else "서로 다른 기록 ${conflict.labels.size}개", 14f, muted = true).apply {
            setPadding(0, ui.dp(6), 0, ui.dp(12))
        })
        val body = ui.column()
        body.addView(ui.text("앱과 PC에서 수정한 기록이 달라요.", 16f).apply { setPadding(0, 0, 0, ui.dp(8)) })
        val choices = mutableMapOf<ConflictChoice, Pair<LinearLayout, RadioButton>>()
        var selected: ConflictChoice? = null
        val apply = ui.button("선택한 기록 적용", true) { }.apply { isEnabled = false }
        for ((choice, title) in listOf(ConflictChoice.APP to "앱 기록", ConflictChoice.PC to "PC 기록")) {
            val option = ui.column().apply {
                setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
                setBackgroundResource(R.drawable.bg_li_version_option)
                isFocusable = true; isClickable = true
                contentDescription = "$title 선택"
            }
            val heading = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL }
            val radio = RadioButton(ui.context).apply {
                buttonTintList = ui.context.getColorStateList(R.color.li_radio_tint)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isClickable = false; isFocusable = false
                minWidth = ui.dp(48); minHeight = ui.dp(48)
            }
            heading.addView(radio, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
            heading.addView(ui.column().apply {
                addView(ui.text(title, 18f, true))
                addView(ui.text("수정 시각 정보 없음", 12f, muted = true).apply { setPadding(0, ui.dp(4), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            option.addView(heading)
            val values = ui.column().apply {
                setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(ui.color(R.attr.loopInteractionSurface)); cornerRadius = ui.dp(12).toFloat()
                }
            }
            option.addView(values, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(4) })
            if (conflict.items.isEmpty()) values.addView(ui.text("비교 내용을 불러오지 못했습니다. 나중에 다시 동기화해 주세요.", 14f))
            conflict.items.forEach { item ->
                if (conflict.items.size > 1) values.addView(ui.text(item.label, 14f, true).apply { setPadding(0, ui.dp(12), 0, ui.dp(6)) })
                fields(item, choice).forEach { (label, value) ->
                    val line = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, ui.dp(4), 0, 0) }
                    line.addView(ui.text(label, 14f, muted = true), LinearLayout.LayoutParams(ui.dp(44), -2))
                    if (label == "상태" && value in listOf("완료", "미완료")) {
                        val done = value == "완료"
                        line.addView(ui.text(value, 14f, true).apply {
                            setTextColor(android.graphics.Color.parseColor(if (ui.dark) { if (done) "#78DCC8" else "#FFB38D" } else { if (done) "#087C69" else "#A64720" }))
                            setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4))
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(android.graphics.Color.parseColor(if (ui.dark) { if (done) "#1B3337" else "#352B2B" } else { if (done) "#EAF7F4" else "#FFF1E9" })); cornerRadius = ui.dp(16).toFloat()
                            }
                        })
                    } else line.addView(ui.text(value, 15f), LinearLayout.LayoutParams(0, -2, 1f))
                    values.addView(line)
                }
            }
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
            body.addView(option, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(8) })
        }
        panel.addView(ScrollView(ui.context).apply { addView(body) }, LinearLayout.LayoutParams(-1, -2, 1f))
        val info = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, ui.dp(4), 0, ui.dp(8)) }
        info.addView(ImageView(ui.context).apply {
            setImageResource(R.drawable.badge_li_info); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)).apply { marginEnd = ui.dp(8) })
        info.addView(ui.text("다른 변경 사항은 함께 합쳐집니다.", 13f, muted = true), LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(info)
        apply.minHeight = ui.dp(48); apply.minimumHeight = ui.dp(48)
        apply.setOnClickListener { selected?.let { dialog.dismiss(); onChoice(it) } }
        panel.addView(apply, LinearLayout.LayoutParams(-1, -2))
        panel.addView(ui.button("나중에 결정") { dialog.cancel() }.apply {
            minHeight = ui.dp(48); minimumHeight = ui.dp(48)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setTextColor(ui.color(R.attr.loopInteractionPrimary))
        }, LinearLayout.LayoutParams(-1, -2))
        dialog.show()
    }

    internal fun fields(item: SyncConflictItem, choice: ConflictChoice): List<Pair<String, String>> {
        val record = if (choice == ConflictChoice.APP) item.appRecord else item.pcRecord
        if (record == null) return listOf("상태" to "삭제됨")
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
