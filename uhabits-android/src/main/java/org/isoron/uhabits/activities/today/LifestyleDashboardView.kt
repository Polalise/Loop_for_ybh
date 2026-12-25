/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.utils.sres
import java.text.NumberFormat
import java.util.Locale

/** Local routine data only. Photos and their analysis stay in the existing meal flow. */
internal class LifestyleDashboardView(context: Context, onMeals: () -> Unit) : LinearLayout(context) {
    data class Metric(val name: String, val value: Double?, val unit: String, val target: Double?, val action: (() -> Unit)?)
    private var heroArt: ImageView? = null
    fun celebrate() { heroArt?.let { org.isoron.uhabits.activities.common.views.LoopMotion.milestone(it) } }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float = 14f, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = size; LoopA.text(this)
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(2), 0, dp(2))
    }
    private fun title(value: String) = label(value, 20f).apply {
        LoopA.text(this, 600); ViewCompat.setAccessibilityHeading(this, true)
    }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun card() = column().apply {
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply { setColor(sres.getColor(R.attr.routineSurface)); cornerRadius = dp(20).toFloat() }
        this@LifestyleDashboardView.addView(this, LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }
    private fun action(value: String, run: () -> Unit) = MaterialButton(context).apply {
        text = value; textSize = 14f; isAllCaps = false; minHeight = dp(48)
        insetTop = 0; insetBottom = 0; cornerRadius = dp(12)
        elevation = 0f; stateListAnimator = null; letterSpacing = 0f
        setTextColor(sres.getColor(R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(sres.getColor(R.attr.routineCompleted))
        LoopA.text(this, 600)
        setOnClickListener { run() }
    }
    private fun headingWithIcon(value: String, asset: Int): LinearLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(title(value), LayoutParams(0, -2, 1f))
        addView(ImageView(context).apply {
            setImageResource(asset); scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(32), dp(32)))
    }
    private fun metricTile(name: String, image: Int, value: TextView, button: MaterialButton) = column().apply {
        addView(headingWithIcon(name, image)); addView(value); addView(button, LayoutParams(-1, -2))
    }
    private val mealSummary = label("", 21f).apply { LoopA.text(this, 600) }
    private val walkingValue = label("", 26f).apply { LoopA.text(this, 700) }
    private val walkingInfo = label("", 12f, true)
    private val walkingProgress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        progressTintList = ColorStateList.valueOf(sres.getColor(R.attr.routinePrimary))
        progressBackgroundTintList = ColorStateList.valueOf(sres.getColor(R.attr.routineCompleted))
    }
    private val walkingAction = action("걸음 수 입력") { }
    private val trend = LinearLayout(context)
    private val trendNote = label("", 12f, true)
    private val weightValue = label("", 14f)
    private val sleepValue = label("", 14f)
    private val weightAction = action("체중 기록") { }
    private val sleepAction = action("수면 기록") { }
    val routines = column()
    val healthStepsSlot = column()
    private fun section(value: String, action: MaterialButton? = null) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(title(value), LayoutParams(0, -2, 1f))
        action?.let {
            it.backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            it.setPadding(dp(4), 0, dp(4), 0)
            addView(it)
        }
        this@LifestyleDashboardView.addView(this, LayoutParams(-1, -2).apply { topMargin = if (this@LifestyleDashboardView.childCount == 0) 0 else dp(26); bottomMargin = dp(12) })
    }
    private fun divider() = View(context).apply { setBackgroundColor(sres.getColor(R.attr.routineOutline)) }
    init {
        orientation = VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(32))
        section("식단 체크")
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(112)
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted))
            addView(column().apply {
                addView(mealSummary)
                addView(label("선택한 날짜의 식단 루틴", 13f, true).apply { setPadding(0, dp(5), 0, 0) })
            }, LayoutParams(0, -2, 1f))
            addView(ImageView(context).apply { heroArt = this; setImageResource(R.drawable.ic_showcase_lifestyle); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                LayoutParams(dp(58), dp(58)).apply { marginStart = dp(16) })
        }, LayoutParams(-1, -2).apply { bottomMargin = dp(24) })
        addView(action("식사 사진·칼로리 기록", onMeals), LayoutParams(-1, dp(50)))
        addView(healthStepsSlot, LayoutParams(-1, -2))
        section(context.getString(R.string.health_steps_manual_title), walkingAction)
        addView(walkingValue, LayoutParams(-1, -2).apply { topMargin = dp(12) })
        addView(walkingInfo)
        // The real target remains in walkingInfo; A uses the seven-day chart rather than a decorative rail.
        addView(walkingProgress, LayoutParams(-1, dp(6)))
        addView(label("최근 7일 · 직접 입력한 기록", 13f, true), LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(16) })
        addView(trend, LayoutParams(-1, -2))
        addView(trendNote)
        addView(divider(), LayoutParams(-1, dp(1)).apply { topMargin = dp(20) })
        val pair = LinearLayout(context).apply { setPadding(0, dp(20), 0, dp(20)) }
        fun metric(name: String, value: TextView, button: MaterialButton) = column().apply {
            addView(label(name, 16f).apply { LoopA.text(this, 600) }); addView(value)
            button.backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            button.gravity = Gravity.START or Gravity.CENTER_VERTICAL; button.setPadding(dp(4), 0, dp(4), 0)
            addView(button, LayoutParams(-1, dp(48)))
        }
        pair.addView(metric("체중", weightValue, weightAction), LayoutParams(0, -2, 1f).apply { marginEnd = dp(20) })
        pair.addView(metric("수면", sleepValue, sleepAction), LayoutParams(0, -2, 1f))
        addView(pair); addView(divider(), LayoutParams(-1, dp(1)))
        section("식단·생활 루틴"); addView(routines)
    }
    private fun number(value: Double) = NumberFormat.getNumberInstance(Locale.KOREAN).apply { maximumFractionDigits = 1 }.format(value)
    fun bind(foodSummary: String, walking: Metric?, weight: Metric?, sleep: Metric?, values: List<Double?>, dates: List<Pair<String, String>>, manage: () -> Unit) {
        mealSummary.text = foodSummary
        walkingValue.textSize = if (walking?.value == null) 16f else 36f
        walkingValue.text = walking?.value?.let { "${number(it)} ${walking.unit}" } ?: "아직 기록이 없어요"
        if (walking?.value != null) LoopA.metric(walkingValue, walkingValue.text.toString(), walking.unit)
        walkingInfo.text = when {
            walking == null -> "걸음 수 루틴을 연결해 직접 기록할 수 있어요."
            walking.target != null -> "${walking.name} · 목표 ${number(walking.target)} ${walking.unit}"
            else -> walking.name
        }
        walkingInfo.visibility = if (walking == null) GONE else VISIBLE
        walkingProgress.visibility = GONE
        walkingProgress.progress = if (walking?.target != null && walking.value != null) ((walking.value / walking.target) * 1000).toInt().coerceIn(0, 1000) else 0
        walkingAction.text = if (walking == null) "걷기 루틴 관리" else "걸음 수 입력"
        walkingAction.isEnabled = walking == null || walking.action != null
        walkingAction.setOnClickListener { (walking?.action ?: manage)() }
        for ((metric, value, button) in listOf(Triple(weight, weightValue, weightAction), Triple(sleep, sleepValue, sleepAction))) {
            value.text = if (metric == null) "연결된 루틴 없음" else metric.value?.let { "${number(it)} ${metric.unit}" } ?: "미기록"
            button.text = when {
                button === weightAction && metric == null -> "체중 관리"
                button === sleepAction && metric == null -> "수면 관리"
                button === weightAction -> "체중 기록"
                else -> "수면 기록"
            }
            button.isEnabled = metric == null || metric.action != null
            button.setOnClickListener { (metric?.action ?: manage)() }
        }
        trend.removeAllViews()
        val max = maxOf(values.filterNotNull().maxOrNull() ?: 1.0, 1.0)
        values.forEachIndexed { index, value ->
            trend.addView(column().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                val rail = FrameLayout(context)
                val hasValues = values.any { it != null }
                if (value == null) rail.addView(label("–", 12f, true).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(dp(16), dp(18), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
                else rail.addView(View(context).apply {
                    background = GradientDrawable().apply {
                        setColor(sres.getColor(R.attr.routinePrimary))
                        cornerRadius = dp(5).toFloat()
                    }
                }, FrameLayout.LayoutParams(dp(12), maxOf(dp(2), (dp(44) * value / max).toInt()), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
                addView(rail, LayoutParams(-1, dp(120)))
                addView(label(dates[index].first, 11f, true).apply { gravity = Gravity.CENTER })
                contentDescription = "${dates[index].second}, ${if (value == null) "미기록 또는 예정 없음" else "${number(value)} ${walking?.unit.orEmpty()}"}"
                isFocusable = true
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            }, LayoutParams(0, -2, 1f))
        }
        trendNote.visibility = if (walking == null) GONE else VISIBLE
        trendNote.text = if (walking == null) "걸음 수 루틴을 연결하면 최근 기록을 볼 수 있어요." else "선택한 날짜까지 7일 · 빈칸은 미기록·건너뜀·미래"
    }
}
