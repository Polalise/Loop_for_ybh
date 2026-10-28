/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.sres
import androidx.core.graphics.ColorUtils

/** Daily tasks and manually entered focus minutes, backed by ordinary routines. */
internal class ProjectDashboardView(context: Context, addTask: () -> Unit, link: () -> Unit) : LinearLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float = 14f, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = size; includeFontPadding = false
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(4), 0, dp(4))
    }
    private fun title(value: String) = label(value, 18f).apply {
        setTypeface(typeface, Typeface.BOLD); ViewCompat.setAccessibilityHeading(this, true)
    }
    private fun action(value: String, filled: Boolean = false, run: () -> Unit) = MaterialButton(context).apply {
        text = value; isAllCaps = false; textSize = 14f; minHeight = dp(48)
        insetTop = 0; insetBottom = 0; cornerRadius = dp(12); letterSpacing = 0f
        elevation = 0f; stateListAnimator = null
        setTextColor(sres.getColor(if (filled) R.attr.routineOnPrimary else R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(sres.getColor(if (filled) R.attr.routinePrimary else R.attr.routineCompleted))
        setOnClickListener { run() }
    }
    private fun card() = LinearLayout(context).apply {
        orientation = VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply { setColor(sres.getColor(R.attr.routineSurface)); cornerRadius = dp(20).toFloat() }
        this@ProjectDashboardView.addView(this, LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }
    private val summary = label("", 15f)
    val tasks = LinearLayout(context).apply { orientation = VERTICAL }
    private val focusValue = label("", 28f).apply { setTypeface(typeface, Typeface.BOLD) }
    private val focusNote = label("", 13f, true)
    private val focusButton = action("집중 루틴 추가") { }
    private val recent = LinearLayout(context)
    init {
        orientation = VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(24))
        addView(object : FrameLayout(context) {
            init {
                background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(sres.getColor(R.attr.routineCompleted)) }
                clipToOutline = true
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.bg_showcase_project); scaleType = ImageView.ScaleType.FIT_XY
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    if (ColorUtils.calculateLuminance(sres.getColor(R.attr.routineBackground)) < 0.5)
                        setColorFilter(0xFF666078.toInt(), PorterDuff.Mode.MULTIPLY)
                }, FrameLayout.LayoutParams(-1, -1))
                addView(LinearLayout(context).apply {
                    orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(14), dp(8), dp(14))
                    addView(title("목표에 한 걸음")); addView(summary)
                }, FrameLayout.LayoutParams(-1, -2).apply { marginEnd = dp(108); gravity = Gravity.CENTER_VERTICAL })
            }
            override fun onMeasure(w: Int, h: Int) {
                val width = MeasureSpec.getSize(w)
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxOf(width / 3, dp((110 * resources.configuration.fontScale).toInt())), MeasureSpec.EXACTLY))
            }
        }, LayoutParams(-1, -2).apply { bottomMargin = dp(20) })
        card().apply {
            addView(title("매일 작업")); addView(label("체크와 메모는 선택한 날짜별로 남아요.", 13f, true))
            addView(tasks)
            addView(action("매일 작업 추가", true, addTask), LayoutParams(-1, -2).apply { topMargin = dp(12) })
            addView(action("기존 루틴 연결", run = link), LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        card().apply {
            val heading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            heading.addView(title("집중 시간"), LayoutParams(0, -2, 1f))
            heading.addView(ImageView(context).apply { setImageResource(R.drawable.ic_showcase_goal); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(dp(40), dp(40)))
            addView(heading); addView(focusValue); addView(focusNote)
            addView(focusButton, LayoutParams(-1, -2).apply { topMargin = dp(12) })
            addView(label("최근 7일 · 직접 입력한 기록", 13f, true).apply { setPadding(0, dp(18), 0, dp(4)) })
            addView(android.widget.HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled=true;isScrollbarFadingEnabled=false;addView(recent) })
        }
    }
    fun bind(done: Int, count: Int, minutes: String?, note: String, history: String, hasFocus: Boolean, editable: Boolean, focus: () -> Unit) {
        summary.text = if (count == 0) "첫 매일 작업을 시작해 보세요" else "매일 작업 $done / $count 완료"
        focusValue.textSize = if (minutes == null) 18f else 28f
        focusValue.text = minutes ?: "아직 기록이 없어요"
        focusNote.text = note
        recent.removeAllViews()
        history.split("   ").forEach { item ->
            val parts = item.split(" ", limit = 2)
            recent.addView(LinearLayout(context).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER
                addView(label(parts.first(), 12f, true)); addView(label(parts.getOrElse(1) { "–" }, 15f))
            }, LayoutParams(dp(48), -2))
        }
        focusButton.text = if (hasFocus) "집중 시간 입력" else "집중 루틴 추가"
        focusButton.isEnabled = editable || !hasFocus
        focusButton.setOnClickListener { focus() }
    }
}
