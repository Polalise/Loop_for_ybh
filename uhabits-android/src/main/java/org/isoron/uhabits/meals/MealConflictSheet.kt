/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.InteractionUi
import org.json.JSONObject
import java.math.BigDecimal

/** Compares immutable previews; no record changes until the explicit apply action. */
internal object MealConflictSheet {
    fun show(activity: AppCompatActivity, local: JSONObject?, remote: JSONObject?, choose: (Boolean) -> Unit) {
        val ui = InteractionUi(activity)
        val panel = ui.column().apply { setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(8)) }
        val dialog = ui.sheet(activity, panel)
        val title = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL }
        title.addView(ui.text("식사 기록 비교", 22f, true), LinearLayout.LayoutParams(0, -2, 1f))
        title.addView(ui.close("식사 충돌 닫기") { dialog.cancel() })
        panel.addView(title)
        val body = ui.column()
        body.addView(ui.text("어느 쪽을 남길지 내용을 확인해 주세요.", 15f).apply { setPadding(0, 0, 0, ui.dp(12)) })
        val options = mutableListOf<Pair<LinearLayout, RadioButton>>()
        var selected: Boolean? = null
        val apply = ui.button("선택한 식사 적용", true) { }.apply { isEnabled = false }
        listOf(true to local, false to remote).forEach { (app, payload) ->
            val snapshot = payload?.let { JSONObject(it.toString()) }
            val option = ui.column().apply {
                setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(12))
                setBackgroundResource(R.drawable.bg_li_version_option)
                isClickable = true; isFocusable = true
                contentDescription = if (app) "앱 식사 선택" else "PC 식사 선택"
            }
            val heading = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL }
            val radio = RadioButton(ui.context).apply {
                buttonTintList = ui.context.getColorStateList(R.color.li_radio_tint)
                isClickable = false; isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            heading.addView(radio, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
            heading.addView(ui.text(if (app) "앱 기록" else "PC 기록", 18f, true))
            option.addView(heading)
            lines(snapshot).forEach { line -> option.addView(ui.text(line, 14f).apply { setPadding(ui.dp(8), ui.dp(4), ui.dp(8), 0) }) }
            options.add(option to radio)
            option.setOnClickListener {
                selected = app
                options.forEach { (view, button) ->
                    view.isSelected = view === option; button.isChecked = view === option
                    ViewCompat.setStateDescription(view, if (view.isSelected) "선택됨" else "선택 안 됨")
                }
                apply.isEnabled = true
            }
            ViewCompat.setAccessibilityDelegate(option, object : androidx.core.view.AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = RadioButton::class.java.name; info.isCheckable = true; info.isChecked = option.isSelected
                }
            })
            body.addView(option, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(10) })
        }
        panel.addView(ScrollView(ui.context).apply { addView(body) }, LinearLayout.LayoutParams(-1, -2, 1f))
        panel.addView(ui.text("선택한 식사 전체가 반영됩니다. 다른 식사는 유지돼요.\n수정 시각 정보는 제공되지 않습니다.", 12f, muted = true).apply { setPadding(0, ui.dp(8), 0, ui.dp(8)) })
        apply.setOnClickListener { selected?.let { dialog.dismiss(); choose(it) } }
        panel.addView(apply, LinearLayout.LayoutParams(-1, -2))
        panel.addView(ui.button("나중에 결정") { dialog.cancel() }, LinearLayout.LayoutParams(-1, -2))
        dialog.show()
    }

    internal fun lines(payload: JSONObject?): List<String> {
        if (payload == null) return listOf("삭제된 식사")
        fun number(n: Double) = BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
        return buildList {
            add("${payload.optString("date")} · ${payload.optString("title")}")
            add(if (payload.optBoolean("confirmed")) "확인 후 저장됨" else "확인 전 · 임시 저장")
            add("합계 · 약 ${number(MealStore.total(payload))} kcal")
            val foods = payload.optJSONArray("items")
            for (i in 0 until (foods?.length() ?: 0)) {
                val food = foods!!.getJSONObject(i)
                add("${food.optString("name")} · ${number(food.optDouble("grams", 0.0))} g · 100g당 ${number(food.optDouble("kcal_per_100g", 0.0))} kcal")
            }
            add("메모 · ${payload.optString("note").ifBlank { "없음" }}")
            add(if (payload.optString("photo").isEmpty()) "사진 없음" else "사진 포함")
        }
    }
}
