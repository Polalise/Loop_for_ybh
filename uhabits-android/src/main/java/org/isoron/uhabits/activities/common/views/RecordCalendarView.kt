/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.RoutineIcon
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.core.ui.views.OnDateClickedListener
import org.isoron.uhabits.utils.sres
import java.time.YearMonth

/** A real month grid; uses the existing presenter's states and click semantics. */
class RecordCalendarView(context: Context) : LinearLayout(context) {
    private var state: HistoryCardState? = null
    private var month = YearMonth.now()
    private var monthInitialized = false
    var listener: OnDateClickedListener? = null
    var onMonthChanged: (() -> Unit)? = null
    init { orientation = VERTICAL }
    fun bind(value: HistoryCardState) { state = value; if (!monthInitialized) { month = YearMonth.of(value.today.year,value.today.month); monthInitialized = true }; render() }
    fun monthValue() = month.toString()
    fun restoreMonth(value: String) { month = YearMonth.parse(value); monthInitialized = true; render() }
    private fun dp(value: Int) = ShowcaseScreen.dp(context, value)
    private fun render() {
        val data = state ?: return
        removeAllViews()
        val title = ShowcaseScreen.text(context, "${month.year}년 ${month.monthValue}월", 17f).apply { gravity = Gravity.CENTER }
        val navigation = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        fun arrow(kind: String, label: String, move: Long) = RoutineIcon(context, "back").apply {
            if (kind == "next") rotation = 180f
            contentDescription = label; isFocusable = true
            setOnClickListener { month = month.plusMonths(move); render(); onMonthChanged?.invoke() }
        }
        navigation.addView(arrow("back", "이전 기록 월", -1), LayoutParams(dp(48), dp(48)))
        navigation.addView(title, LayoutParams(0, dp(48), 1f))
        navigation.addView(arrow("next", "다음 기록 월", 1), LayoutParams(dp(48), dp(48)))
        addView(navigation)
        val grid = LinearLayout(context).apply { orientation = VERTICAL }
        val startWeekday = (data.firstWeekday.daysSinceSunday + 6) % 7
        val names = listOf("월", "화", "수", "목", "금", "토", "일")
        val headings = LinearLayout(context)
        repeat(7) { offset -> headings.addView(ShowcaseScreen.text(context, names[(startWeekday + offset) % 7], 13f, true).apply { gravity = Gravity.CENTER }, LayoutParams(dp(48), dp(36))) }
        grid.addView(headings)
        val leading = (month.atDay(1).dayOfWeek.value - 1 - startWeekday + 7) % 7
        val rows = (leading + month.lengthOfMonth() + 6) / 7
        repeat(rows) { row ->
            val line = LinearLayout(context)
            repeat(7) { column ->
                val day = row * 7 + column - leading + 1
                val cell = ShowcaseScreen.text(context, "", 15f).apply { gravity = Gravity.CENTER }
                if (day in 1..month.lengthOfMonth()) {
                    val date = LocalDate(month.year, month.monthValue, day)
                    val offset = date.daysUntil(data.today)
                    val square = if (offset >= 0) data.series.getOrElse(offset) { data.defaultSquare } else HistoryChart.Square.HATCHED
                    val note = offset >= 0 && data.notesIndicators.getOrElse(offset) { false }
                    val value = data.values.getOrNull(offset)
                    val skip = offset >= 0 && square == HistoryChart.Square.HATCHED
                    cell.text = if (skip) "$day −" else day.toString()
                    if (note) {
                        val dot = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.OVAL
                            setColor(sres.getColor(if (square == HistoryChart.Square.ON) R.attr.routineOnPrimary else R.attr.routinePrimary)); setBounds(0, 0, dp(4), dp(4))
                        }
                        cell.setCompoundDrawables(null, null, null, dot)
                    }
                    val fill = when(square) {
                        HistoryChart.Square.ON -> R.attr.routinePrimary
                        HistoryChart.Square.DIMMED, HistoryChart.Square.GREY -> R.attr.routineCompleted
                        else -> R.attr.routineSurface
                    }
                    cell.background = ShowcaseScreen.shape(context, fill, 20).apply {
                        if (square == HistoryChart.Square.OFF) setStroke(dp(1), sres.getColor(R.attr.routineOutline))
                    }
                    cell.setTextColor(sres.getColor(if(square == HistoryChart.Square.ON) R.attr.routineOnPrimary else R.attr.routineText))
                    val label = when {
                        offset < 0 -> "미래"
                        skip -> "건너뜀"
                        value == org.isoron.uhabits.core.models.Entry.UNKNOWN -> "미기록"
                        data.numerical && value != null && value >= 0 -> "${value / 1000.0}, ${if(square == HistoryChart.Square.ON || square == HistoryChart.Square.DIMMED) "목표 달성" else "목표 미달"}"
                        value == org.isoron.uhabits.core.models.Entry.NO -> "미완료"
                        square == HistoryChart.Square.ON -> "완료"
                        square == HistoryChart.Square.DIMMED -> "자동 완료"
                        else -> "미기록 또는 목표 미달"
                    }
                    cell.contentDescription = "${date.year}년 ${date.month}월 ${date.day}일, $label${if (note) ", 메모 있음" else ""}"
                    cell.isEnabled = offset >= 0
                    cell.alpha = if (offset < 0) .45f else 1f
                    if (listener != null) {
                        cell.isFocusable = true
                        cell.setOnClickListener { listener?.onDateShortPress(date) }
                        cell.setOnLongClickListener { listener?.onDateLongPress(date); true }
                    }
                }
                line.addView(cell, LayoutParams(dp(48), dp(48)))
            }
            grid.addView(line)
        }
        addView(HorizontalScrollView(context).apply { isFillViewport = false; addView(grid) }, LayoutParams(-1, -2))
        addView(ShowcaseScreen.text(context, "진한 채움: 목표 달성 · 연한 채움: 수치/자동 기록\n−: 건너뜀 · 테두리: 미완료/미기록 · 점: 메모", 12f, true).apply { setPadding(0, dp(12), 0, 0) })
    }
}
