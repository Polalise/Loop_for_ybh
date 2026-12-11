/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.core.models.ReportCount
import org.isoron.uhabits.core.models.ReportRange
import org.isoron.uhabits.core.models.ReportRoutine
import org.isoron.uhabits.core.models.RoutineReport
import org.isoron.uhabits.utils.sres

internal class ReportDashboardView(context: Context) : LinearLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float = 14f, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = size; LoopA.text(this)
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(2), 0, dp(2))
    }
    private fun heading(value: String) = label(value, 20f).apply {
        LoopA.text(this, 600); ViewCompat.setAccessibilityHeading(this, true)
    }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun card() = column().apply {
        setPadding(0, dp(26), 0, dp(12))
        background = null
        this@ReportDashboardView.addView(this, LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
    }
    private fun ink(category: Int): Int {
        val dark = ColorUtils.calculateLuminance(sres.getColor(R.attr.routineBackground)) < 0.5
        return when (category) {
            0 -> if (dark) 0xFFFFB38D.toInt() else 0xFFAC461F.toInt()
            1 -> if (dark) 0xFF78DCC8.toInt() else 0xFF087C69.toInt()
            else -> if (dark) 0xFFC3B5FF.toInt() else 0xFF6650BF.toInt()
        }
    }
    private inner class RingPlot : View(context) {
        var appearance = 0f
        private var target = 0f
        var tint = 0
        fun bind(count: ReportCount, color: Int) {
            tint = color
            val next = count.percent?.toFloat() ?: 0f
            if (target == next) return
            target = next
            if (isAttachedToWindow) animatePlot()
        }
        private fun animatePlot() {
            org.isoron.uhabits.activities.common.views.LoopMotion.value(this, "plot", appearance, target, 260L, { appearance = it; invalidate() })
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); animatePlot() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(5).toFloat(); strokeCap = Paint.Cap.ROUND }
        override fun onDraw(canvas: Canvas) {
            val inset = dp(3).toFloat()
            paint.color = sres.getColor(R.attr.routineCompleted)
            canvas.drawArc(inset, inset, width-inset, height-inset, -90f, 360f, false, paint)
            paint.color = tint
            canvas.drawArc(inset, inset, width-inset, height-inset, -90f, appearance*3.6f, false, paint)
        }
    }
    private val ringPlots = List(3) { RingPlot() }
    private var boundKey: Any? = null
    private fun ring(count: ReportCount, tint: Int, index: Int) = FrameLayout(context).apply {
        val plot = ringPlots[index]
        (plot.parent as? android.view.ViewGroup)?.removeView(plot)
        plot.bind(count, tint)
        addView(plot, FrameLayout.LayoutParams(-1, -1))
        addView(label(count.percent?.let { "$it%" } ?: "–", 22f).apply {
            gravity = Gravity.CENTER; LoopA.role(this, LoopA.TypeRole.METRIC)
        }, FrameLayout.LayoutParams(-1, -1))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    init { orientation = VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(32)) }

    fun clearContent() {
        boundKey = null
        ringPlots.forEach { org.isoron.uhabits.activities.common.views.LoopMotion.cancel(it, "plot") }
        removeAllViews()
    }

    fun bind(routines: List<ReportRoutine>, range: ReportRange, today: LocalDate, gridDays: List<LocalDate>, date: (LocalDate, String) -> String, open: (String) -> Unit, manage: () -> Unit) {
        val nextKey = listOf(range, routines, gridDays, today)
        if (boundKey == nextKey) return
        org.isoron.uhabits.activities.common.views.LoopMotion.contentChanged(this, nextKey)
        clearContent()
        val groups = listOf(
            "운동" to routines.filter { it.category == "exercise" },
            "생활" to routines.filter { it.category == "nutrition" || it.category == "life" },
            "프로젝트" to routines.filter { it.category == "project" }
        )
        val total = RoutineReport.count(routines, range, today)
        card().apply {
            addView(heading("기간 요약"))
            addView(label(if (total.recorded + total.skipped == 0) "이 기간에 남긴 기록이 없어요." else "완료 ${total.completed}건 · 판정 기록 ${total.recorded}건 · 건너뜀 ${total.skipped}건", 13f, true))
            val rings = LinearLayout(context)
            groups.forEachIndexed { index, (name, group) ->
                val count = RoutineReport.count(group, range, today)
                rings.addView(column().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    val ringSize = dp(88)
                    addView(ring(count, ink(index), index), LayoutParams(ringSize, ringSize))
                    addView(label(name, 14f).apply { LoopA.text(this, 600); gravity = Gravity.CENTER })
                    addView(label("${count.completed} / ${count.recorded}건", 12f, true).apply { gravity = Gravity.CENTER })
                    isFocusable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                    contentDescription = "$name, ${count.percent?.let { "기록 달성률 $it 퍼센트" } ?: "판정 기록 없음"}, 완료 ${count.completed}건, 판정 기록 ${count.recorded}건, 건너뜀 ${count.skipped}건"
                    descendantFocusability = FOCUS_BLOCK_DESCENDANTS
                }, LayoutParams(0, -2, 1f))
            }
            addView(rings, LayoutParams(-1, -2).apply { topMargin = dp(16) })
        }
        card().apply {
            addView(heading("최근 요일별 기록"))
            addView(label("선택 기간의 마지막 7일 · 달성한 기록 / 판정 기록", 12f, true))
            val gridGroups = listOf(
                Triple("운동", routines.filter { it.category == "exercise" }, 0),
                Triple("식단", routines.filter { it.category == "nutrition" }, 1),
                Triple("생활", routines.filter { it.category == "life" }, 1),
                Triple("프로젝트", routines.filter { it.category == "project" }, 2)
            ) + if (routines.any { it.category !in listOf("exercise", "nutrition", "life", "project") })
                listOf(Triple("미분류", routines.filter { it.category !in listOf("exercise", "nutrition", "life", "project") }, 2)) else emptyList()
            val tableWidth = maxOf(resources.displayMetrics.widthPixels - dp(48), dp((342 * resources.configuration.fontScale.coerceAtLeast(1f)).toInt()))
            val columns = gridDays.size.coerceAtLeast(1)
            val availableCells = tableWidth - dp(74) - dp(5) * columns
            val dayWidths = IntArray(columns) { index -> availableCells * (index + 1) / columns - availableCells * index / columns }
            val table = column()
            val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            header.addView(label("", 12f), LayoutParams(dp(74), -2))
            gridDays.forEachIndexed { index, day -> header.addView(label(date(day, "E"), 11f, true).apply { gravity = Gravity.CENTER }, LayoutParams(dayWidths[index], -2).apply { marginStart = dp(5) }) }
            table.addView(header, LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            gridGroups.forEachIndexed { rowIndex, (name, group, _) ->
                val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                row.addView(label(name, 12f, true), LayoutParams(dp(74), -2))
                gridDays.forEachIndexed { index, day ->
                    val count = RoutineReport.count(group, ReportRange(day, day), today)
                    row.addView(DayCell(context, count, day > today).apply {
                        contentDescription = "$name, ${date(day, "M월 d일")}, ${if (day > today) "미래" else "완료 ${count.completed}건, 판정 기록 ${count.recorded}건, 건너뜀 ${count.skipped}건"}"
                        isFocusable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                    }, LayoutParams(dayWidths[index], dp(27)).apply { marginStart = dp(5) })
                }
                table.addView(row, LayoutParams(-1, dp(27)).apply { if (rowIndex < gridGroups.lastIndex) bottomMargin = dp(5) })
            }
            addView(android.widget.HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(table, android.widget.FrameLayout.LayoutParams(tableWidth, -2)) }, LayoutParams(-1, -2).apply { topMargin = dp(20); bottomMargin = dp(16) })
            addView(label("달성/판정: 직접 남긴 기록 · 네모 안 가로선: 건너뜀만 기록\n가로선: 미기록 · 사선: 미래", 12f, true))
        }
        card().apply {
            addView(heading("루틴별 기록"))
            if (routines.any { it.category !in listOf("exercise", "nutrition", "life", "project") })
                addView(label("전체 합계에는 미분류 루틴도 포함돼요.", 12f, true))
            addView(label("직접 남긴 판정 기록 기준이에요.\n생활은 식단·생활 루틴을 함께 집계해요.", 12f, true).apply { setPadding(0, dp(12), 0, 0) })
            addView(label("달성률은 직접 남긴 판정 기록 중 목표를 달성한 비율이에요. 건너뜀·미기록·미래는 계산에서 제외해요. 수치형은 기존 반복 목표의 달성 판정을 사용해요. 사진 분석 결과는 이 루틴 통계에 포함되지 않아요.", 12f, true))
            if (routines.isEmpty()) addView(label("등록된 루틴이 없어요. 오늘 화면에서 기록을 시작해 보세요.", 14f, true))
            routines.forEach { routine ->
                val count = RoutineReport.count(listOf(routine), range, today)
                addView(androidx.appcompat.widget.AppCompatButton(context).apply {
                    text = "${routine.name}${if (routine.archived) " · 보관됨" else ""}\n완료 ${count.completed} / 판정 ${count.recorded}건 · 건너뜀 ${count.skipped}건"
                    textSize = 15f; LoopA.text(this, 600); LoopA.lineHeight(this, 1.5f); isAllCaps = false; gravity = Gravity.CENTER
                    minHeight = dp(64); minimumHeight = dp(64); letterSpacing = 0f
                    elevation = 0f; stateListAnimator = null
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    backgroundTintList = null; background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted), 12)
                    setTextColor(sres.getColor(R.attr.routinePrimary)); setOnClickListener { open(routine.uuid) }
                    contentDescription = "$text, 상세 기록 열기"
                }, LayoutParams(-1, -2))
            }
            addView(androidx.appcompat.widget.AppCompatButton(context).apply {
                text = "전체 기록·루틴 관리"; textSize = 15f; LoopA.text(this, 600); isAllCaps = false; minHeight = dp(50); minimumHeight = dp(50)
                elevation = 0f; stateListAnimator = null; backgroundTintList = null
                background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted), 12)
                setTextColor(sres.getColor(R.attr.routinePrimary)); setOnClickListener { manage() }
            }, LayoutParams(-1, -2))
        }
        LoopA.typography(this)
        boundKey = nextKey
    }

    private class DayCell(context: Context, val count: ReportCount, val future: Boolean) : View(context) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        override fun onDraw(canvas: Canvas) {
            val unit = resources.displayMetrics.density
            paint.style = Paint.Style.FILL; paint.color = sres.getColor(R.attr.routineCompleted)
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 5 * unit, 5 * unit, paint)
            canvas.save(); canvas.translate(width / 2f, height / 2f)
            paint.strokeWidth = 1.5f * unit; paint.color = sres.getColor(R.attr.routinePrimary)
            paint.style = Paint.Style.STROKE
            when {
                future -> canvas.drawLine(-4 * unit, 5 * unit, 4 * unit, -5 * unit, paint)
                count.recorded == 0 -> {
                    if (count.skipped > 0) canvas.drawRoundRect(-7 * unit, -7 * unit, 7 * unit, 7 * unit, 2 * unit, 2 * unit, paint)
                    canvas.drawLine(-3.5f * unit, 0f, 3.5f * unit, 0f, paint)
                }
                else -> {
                    paint.style = Paint.Style.FILL; paint.typeface = LoopA.font(context)
                    paint.textAlign = Paint.Align.CENTER; paint.textSize = 11 * resources.displayMetrics.scaledDensity
                    val fraction = "${count.completed}/${count.recorded}"
                    val measured = paint.measureText(fraction)
                    if (measured > width - 4 * unit) paint.textSize *= (width - 4 * unit).coerceAtLeast(1f) / measured
                    canvas.drawText(fraction, 0f, -(paint.ascent() + paint.descent()) / 2, paint)
                }
            }
            canvas.restore()
        }
    }
}
