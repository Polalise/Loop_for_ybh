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
import org.isoron.uhabits.utils.sres
import java.text.NumberFormat
import java.util.Locale

/** Local routine data only. Photos and their analysis stay in the existing meal flow. */
internal class LifestyleDashboardView(context: Context, onMeals: () -> Unit) : LinearLayout(context) {
    data class Metric(val name: String, val value: Double?, val unit: String, val target: Double?, val action: (() -> Unit)?)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float = 14f, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = size; includeFontPadding = false
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(3), 0, dp(3))
    }
    private fun title(value: String) = label(value, 16f).apply {
        setTypeface(typeface, Typeface.BOLD); ViewCompat.setAccessibilityHeading(this, true)
    }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun card() = column().apply {
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply { setColor(sres.getColor(R.attr.routineSurface)); cornerRadius = dp(20).toFloat() }
        this@LifestyleDashboardView.addView(this, LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }
    private fun action(value: String, run: () -> Unit) = MaterialButton(context).apply {
        text = value; textSize = 14f; isAllCaps = false; minHeight = dp(48)
        insetTop = 0; insetBottom = 0; cornerRadius = dp(12)
        elevation = 0f; stateListAnimator = null; letterSpacing = 0f
        setTextColor(sres.getColor(R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(sres.getColor(R.attr.routineCompleted))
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
    private val mealSummary = label("", 14f, true)
    private val walkingValue = label("", 26f).apply { setTypeface(typeface, Typeface.BOLD) }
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
    init {
        orientation = VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(24))
        card().apply {
            addView(headingWithIcon("식단 체크", R.drawable.ic_showcase_lifestyle))
            addView(mealSummary)
            addView(action("식사 사진·칼로리 기록", onMeals), LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        card().apply {
            addView(headingWithIcon("걸음 수", R.drawable.ic_showcase_steps))
            addView(walkingValue); addView(walkingInfo)
            addView(walkingProgress, LayoutParams(-1, dp(6)).apply { topMargin = dp(10); bottomMargin = dp(8) })
            addView(walkingAction, LayoutParams(-1, -2))
        }
        card().apply {
            addView(title("최근 7일 걸음 수"))
            addView(trend, LayoutParams(-1, -2).apply { topMargin = dp(12) })
            addView(trendNote)
        }
        card().apply {
            addView(title("추가 기록"))
            val pair = LinearLayout(context)
            pair.addView(metricTile("체중", R.drawable.ic_showcase_weight, weightValue, weightAction), LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
            pair.addView(metricTile("수면", R.drawable.ic_showcase_sleep, sleepValue, sleepAction), LayoutParams(0, -2, 1f))
            addView(pair)
        }
        addView(title("식단·생활 루틴").apply { setPadding(dp(4), dp(12), 0, dp(12)) })
        addView(routines)
    }
    private fun number(value: Double) = NumberFormat.getNumberInstance(Locale.KOREAN).apply { maximumFractionDigits = 1 }.format(value)
    fun bind(foodSummary: String, walking: Metric?, weight: Metric?, sleep: Metric?, values: List<Double?>, dates: List<Pair<String, String>>, manage: () -> Unit) {
        mealSummary.text = foodSummary
        walkingValue.textSize = if (walking?.value == null) 18f else 26f
        walkingValue.text = walking?.value?.let { "${number(it)} ${walking.unit}" } ?: "아직 기록이 없어요"
        walkingInfo.text = when {
            walking == null -> "걸음 수 루틴을 연결해 직접 기록할 수 있어요."
            walking.target != null -> "${walking.name} · 목표 ${number(walking.target)} ${walking.unit}"
            else -> walking.name
        }
        walkingProgress.visibility = if (walking?.target != null && walking.value != null) VISIBLE else GONE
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
                if (value == null) rail.addView(label("–", 12f, true).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(dp(16), dp(18), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
                else rail.addView(View(context).apply {
                    background = GradientDrawable().apply {
                        setColor(sres.getColor(R.attr.routinePrimary))
                        cornerRadius = dp(5).toFloat()
                    }
                }, FrameLayout.LayoutParams(dp(12), maxOf(dp(2), (dp(62) * value / max).toInt()), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
                addView(rail, LayoutParams(-1, dp(64)))
                addView(label(value?.let { number(it) } ?: "–", 12f).apply { gravity = Gravity.CENTER })
                addView(label(dates[index].first, 12f, true).apply { gravity = Gravity.CENTER })
                contentDescription = "${dates[index].second}, ${if (value == null) "미기록 또는 예정 없음" else "${number(value)} ${walking?.unit.orEmpty()}"}"
                isFocusable = true
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            }, LayoutParams(0, -2, 1f))
        }
        trendNote.text = if (walking == null) "걸음 수 루틴을 연결하면 최근 기록을 볼 수 있어요." else "선택한 날짜까지 7일 · 빈칸은 미기록·건너뜀·미래"
    }
}
