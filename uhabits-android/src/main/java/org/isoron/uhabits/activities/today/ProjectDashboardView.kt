/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.utils.sres
import androidx.core.graphics.ColorUtils

/** Daily tasks and manually entered focus minutes, backed by ordinary routines. */
internal class ProjectDashboardView(context: Context, addTask: () -> Unit, link: () -> Unit) : LinearLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float = 14f, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = size; LoopA.text(this)
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(2), 0, dp(2))
    }
    private fun title(value: String) = label(value, 20f).apply {
        LoopA.text(this, 600); ViewCompat.setAccessibilityHeading(this, true)
    }
    private fun action(value: String, filled: Boolean = false, run: () -> Unit) = MaterialButton(context).apply {
        text = value; isAllCaps = false; textSize = 14f; minHeight = dp(48)
        insetTop = 0; insetBottom = 0; cornerRadius = dp(12); letterSpacing = 0f
        elevation = 0f; stateListAnimator = null
        setTextColor(sres.getColor(if (filled) R.attr.routineOnPrimary else R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(sres.getColor(if (filled) R.attr.routinePrimary else R.attr.routineCompleted))
        LoopA.text(this, 600)
        setOnClickListener { run() }
    }
    private fun card() = LinearLayout(context).apply {
        orientation = VERTICAL; setPadding(0, dp(26), 0, 0)
        background = null
        this@ProjectDashboardView.addView(this, LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }
    private var goalArt: ImageView? = null
    fun celebrate() { goalArt?.let { org.isoron.uhabits.activities.common.views.LoopMotion.milestone(it) } }
    private val summary = label("", 12f)
    val tasks = LinearLayout(context).apply { orientation = VERTICAL }
    private val taskHeadingAdd = action("추가", run = addTask).apply { backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT); setPadding(dp(4), 0, dp(4), 0) }
    private val taskEmptyAdd = action("매일 작업 추가", true, addTask)
    private val focusValue = label("", 28f).apply { LoopA.text(this, 700) }
    private val focusNote = label("", 13f, true)
    private val focusButton = action("집중 루틴 추가") { }
    private val recent = LinearLayout(context)
    private var historyKey: List<Pair<String, Double?>>? = null
    init {
        orientation = VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(32))
        addView(object : FrameLayout(context) {
            init {
                background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(sres.getColor(R.attr.routineCompleted)) }
                clipToOutline = true
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.bg_showcase_project); scaleType = ImageView.ScaleType.FIT_XY
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    if (ColorUtils.calculateLuminance(sres.getColor(R.attr.routineBackground)) < 0.5)
                        setColorFilter(0xFF666078.toInt(), PorterDuff.Mode.MULTIPLY)
                }, FrameLayout.LayoutParams(-1, -1))
                addView(ImageView(context).apply {
                    goalArt = this
                    setImageResource(R.drawable.ic_showcase_goal); scaleType = ImageView.ScaleType.FIT_CENTER
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(20) })
                addView(LinearLayout(context).apply {
                    orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(18), dp(8), dp(18))
                    addView(label("목표에 한 걸음", 21f).apply { LoopA.text(this, 600) }); addView(summary)
                }, FrameLayout.LayoutParams(-1, -2).apply { marginStart = 0; marginEnd = dp(70); gravity = Gravity.CENTER_VERTICAL })
            }
            override fun onMeasure(w: Int, h: Int) {
                val width = MeasureSpec.getSize(w)
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxOf(dp(112), dp((112 * resources.configuration.fontScale).toInt())), MeasureSpec.EXACTLY))
            }
        }, LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        card().apply {
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(title("매일 작업"), LayoutParams(0, -2, 1f))
                addView(taskHeadingAdd, LayoutParams(-2, -2))
            })
            addView(tasks)
            val actions = LinearLayout(context)
            actions.orientation = VERTICAL
            actions.addView(taskEmptyAdd, LayoutParams(-1, dp(50)))
            actions.addView(action("기존 루틴 연결", run = link).apply { backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT); gravity = Gravity.START or Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), 0) }, LayoutParams(-1, dp(48)))
            addView(actions, LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        card().apply {
            val heading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            heading.addView(title("집중 시간"), LayoutParams(0, -2, 1f))
            heading.addView(focusButton.apply { backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT); setPadding(dp(4), 0, dp(4), 0) }, LayoutParams(-2, -2))
            addView(heading); addView(focusValue); addView(focusNote)
            addView(label("최근 7일 · 직접 입력한 기록", 13f, true).apply { setPadding(0, dp(8), 0, dp(2)) })
            addView(recent)
        }
    }
    fun bind(done: Int, count: Int, minutes: String?, note: String, history: List<Pair<String, Double?>>, hasFocus: Boolean, editable: Boolean, hasTasks: Boolean, focus: () -> Unit) {
        taskHeadingAdd.visibility = if (hasTasks) VISIBLE else GONE
        taskEmptyAdd.visibility = if (hasTasks) GONE else VISIBLE
        org.isoron.uhabits.activities.common.views.LoopMotion.text(summary, if (count == 0) "작은 실천부터 시작해요" else "매일 작업 $done / $count 완료")
        focusValue.textSize = if (minutes == null) 16f else 36f
        focusValue.text = minutes ?: "아직 기록이 없어요"
        if (minutes != null) LoopA.metric(focusValue, minutes, "분")
        focusNote.text = note
        if (historyKey != history) {
        historyKey = history.toList()
        recent.removeAllViews()
        val maximum = maxOf(history.mapNotNull { it.second }.maxOrNull() ?: 1.0, 1.0)
        history.forEach { (date, value) ->
            val formatted = value?.let { java.text.NumberFormat.getNumberInstance(java.util.Locale.KOREAN).apply { maximumFractionDigits = 1 }.format(it) }
            recent.addView(LinearLayout(context).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                val rail = FrameLayout(context)
                if (value == null) rail.addView(label("–", 12f, true).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(-1, -1))
                else rail.addView(object : View(context) {
                    private var progress = 1f
                    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = sres.getColor(R.attr.routinePrimary) }
                    override fun onAttachedToWindow() {
                        super.onAttachedToWindow()
                        org.isoron.uhabits.activities.common.views.LoopMotion.value(this,"plot",0f,1f,260L,{ progress=it; invalidate() })
                    }
                    override fun onDraw(canvas: android.graphics.Canvas) {
                        val top = height*(1-progress)
                        canvas.drawRoundRect(0f,top,width.toFloat(),height.toFloat(),dp(4).toFloat(),dp(4).toFloat(),paint)
                    }
                }, FrameLayout.LayoutParams(dp(12), maxOf(dp(2), (dp(38) * value / maximum).toInt()), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
                addView(rail, LayoutParams(-1, dp(120)))
                addView(label(date, 11f, true).apply { gravity = Gravity.CENTER })
                contentDescription = "$date, ${formatted?.let { "$it 분" } ?: "미기록 또는 건너뜀 또는 미래"}"
                isFocusable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            }, LayoutParams(0, -2, 1f))
        }
        }
        focusButton.text = if (hasFocus) "집중 시간 입력" else "집중 루틴 추가"
        focusButton.isEnabled = editable || !hasFocus
        focusButton.setOnClickListener { focus() }
    }
}
