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
import org.isoron.uhabits.core.models.ReportCount
import org.isoron.uhabits.core.models.ReportRange
import org.isoron.uhabits.core.models.ReportRoutine
import org.isoron.uhabits.core.models.RoutineReport
import org.isoron.uhabits.utils.sres

internal class ReportDashboardView(context: Context) : LinearLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float = 14f, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = size; includeFontPadding = false
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(4), 0, dp(4))
    }
    private fun heading(value: String) = label(value, 17f).apply {
        setTypeface(typeface, Typeface.BOLD); ViewCompat.setAccessibilityHeading(this, true)
    }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun card() = column().apply {
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply { setColor(sres.getColor(R.attr.routineSurface)); cornerRadius = dp(20).toFloat() }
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
    private fun ring(count: ReportCount, tint: Int) = FrameLayout(context).apply {
        addView(object : View(context) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(5).toFloat(); strokeCap = Paint.Cap.ROUND }
            override fun onDraw(canvas: Canvas) {
                val inset = dp(7).toFloat()
                paint.color = sres.getColor(R.attr.routineCompleted)
                canvas.drawArc(inset, inset, width - inset, height - inset, -90f, 360f, false, paint)
                paint.color = tint
                count.percent?.let { canvas.drawArc(inset, inset, width - inset, height - inset, -90f, it * 3.6f, false, paint) }
            }
        }, FrameLayout.LayoutParams(-1, -1))
        addView(label(count.percent?.let { "$it%" } ?: "–", if (resources.configuration.fontScale > 1.15f) 18f else 21f).apply {
            gravity = Gravity.CENTER; setTypeface(typeface, Typeface.BOLD)
        }, FrameLayout.LayoutParams(-1, -1))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    init { orientation = VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(24)) }

    fun bind(routines: List<ReportRoutine>, range: ReportRange, today: LocalDate, gridDays: List<LocalDate>, date: (LocalDate, String) -> String, open: (String) -> Unit, manage: () -> Unit) {
        removeAllViews()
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
                    addView(ring(count, ink(index)), LayoutParams(dp(80), dp(80)))
                    addView(label(name, 14f).apply { setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER })
                    addView(label("${count.completed} / ${count.recorded}건", 12f, true).apply { gravity = Gravity.CENTER })
                    isFocusable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                    contentDescription = "$name, ${count.percent?.let { "기록 달성률 $it 퍼센트" } ?: "판정 기록 없음"}, 완료 ${count.completed}건, 판정 기록 ${count.recorded}건, 건너뜀 ${count.skipped}건"
                    descendantFocusability = FOCUS_BLOCK_DESCENDANTS
                }, LayoutParams(0, -2, 1f))
            }
            addView(rings, LayoutParams(-1, -2).apply { topMargin = dp(12) })
            if (routines.any { it.category !in listOf("exercise", "nutrition", "life", "project") })
                addView(label("전체 합계에는 미분류 루틴도 포함돼요.", 12f, true))
            addView(label("직접 남긴 판정 기록 기준이에요.\n생활은 식단·생활 루틴을 함께 집계해요.", 12f, true).apply { setPadding(0, dp(12), 0, 0) })
        }
        card().apply {
            addView(heading("최근 요일별 기록"))
            addView(label("선택 기간의 마지막 7일 · 달성한 기록 / 판정 기록", 12f, true))
            val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            header.addView(label("", 12f), LayoutParams(dp(60), -2))
            gridDays.forEach { day -> header.addView(label(date(day, "E\nd"), 11f, true).apply { gravity = Gravity.CENTER }, LayoutParams(0, -2, 1f)) }
            addView(header)
            val gridGroups = listOf(
                Triple("운동", routines.filter { it.category == "exercise" }, 0),
                Triple("식단", routines.filter { it.category == "nutrition" }, 1),
                Triple("생활", routines.filter { it.category == "life" }, 1),
                Triple("프로젝트", routines.filter { it.category == "project" }, 2)
            ) + if (routines.any { it.category !in listOf("exercise", "nutrition", "life", "project") })
                listOf(Triple("미분류", routines.filter { it.category !in listOf("exercise", "nutrition", "life", "project") }, 2)) else emptyList()
            gridGroups.forEach { (name, group, index) ->
                val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                row.addView(label(name, 12f), LayoutParams(dp(60), -2))
                gridDays.forEach { day ->
                    val count = RoutineReport.count(group, ReportRange(day, day), today)
                    row.addView(DayCell(context, count, ink(index), day > today).apply {
                        contentDescription = "$name, ${date(day, "M월 d일")}, ${if (day > today) "미래" else "완료 ${count.completed}건, 판정 기록 ${count.recorded}건, 건너뜀 ${count.skipped}건"}"
                        isFocusable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                    }, LayoutParams(0, dp(40), 1f))
                }
                addView(row)
            }
            addView(label("체크: 모두 달성 · 반원: 일부 달성 · ×: 미달\n−: 건너뜀만 기록 · 빈 원: 미기록 · 사선: 미래", 12f, true))
        }
        card().apply {
            addView(heading("루틴별 기록"))
            addView(label("달성률은 직접 남긴 판정 기록 중 목표를 달성한 비율이에요. 건너뜀·미기록·미래는 계산에서 제외해요. 수치형은 기존 반복 목표의 달성 판정을 사용해요. 사진 분석 결과는 이 루틴 통계에 포함되지 않아요.", 12f, true))
            if (routines.isEmpty()) addView(label("등록된 루틴이 없어요. 오늘 화면에서 기록을 시작해 보세요.", 14f, true))
            routines.forEach { routine ->
                val count = RoutineReport.count(listOf(routine), range, today)
                addView(MaterialButton(context).apply {
                    text = "${routine.name}${if (routine.archived) " · 보관됨" else ""}\n완료 ${count.completed} / 판정 ${count.recorded}건 · 건너뜀 ${count.skipped}건"
                    textSize = 14f; isAllCaps = false; gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    minHeight = dp(64); cornerRadius = dp(8); letterSpacing = 0f
                    elevation = 0f; stateListAnimator = null
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                    backgroundTintList = ColorStateList.valueOf(sres.getColor(R.attr.routineSurface))
                    setTextColor(sres.getColor(R.attr.routineText)); setOnClickListener { open(routine.uuid) }
                    contentDescription = "$text, 상세 기록 열기"
                }, LayoutParams(-1, -2))
            }
            addView(MaterialButton(context).apply {
                text = "전체 기록·루틴 관리"; isAllCaps = false; minHeight = dp(48)
                backgroundTintList = ColorStateList.valueOf(sres.getColor(R.attr.routineCompleted))
                setTextColor(sres.getColor(R.attr.routinePrimary)); setOnClickListener { manage() }
            }, LayoutParams(-1, -2))
        }
    }

    private class DayCell(context: Context, val count: ReportCount, val ink: Int, val future: Boolean) : View(context) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        override fun onDraw(canvas: Canvas) {
            val unit = resources.displayMetrics.density
            val radius = minOf(10 * unit, width / 2f - unit)
            canvas.save(); canvas.translate(width / 2f, height / 2f)
            paint.strokeWidth = 1.6f * unit; paint.color = ink
            paint.style = Paint.Style.STROKE
            when {
                future -> canvas.drawLine(-4 * unit, 5 * unit, 4 * unit, -5 * unit, paint)
                count.recorded == 0 && count.skipped == 0 -> { paint.color = sres.getColor(R.attr.routineHistoryOutline); canvas.drawCircle(0f, 0f, radius, paint) }
                count.recorded == 0 -> canvas.drawLine(-4 * unit, 0f, 4 * unit, 0f, paint)
                count.completed == count.recorded -> {
                    paint.style = Paint.Style.FILL; canvas.drawCircle(0f, 0f, radius, paint)
                    paint.color = if (ColorUtils.calculateLuminance(ink) < 0.4) 0xFFFFFFFF.toInt() else 0xFF17264A.toInt()
                    paint.style = Paint.Style.STROKE
                    canvas.drawLine(-4 * unit, 0f, -unit, 3 * unit, paint); canvas.drawLine(-unit, 3 * unit, 4 * unit, -3 * unit, paint)
                }
                count.completed > 0 -> {
                    canvas.drawCircle(0f, 0f, radius, paint); paint.style = Paint.Style.FILL
                    canvas.drawArc(-radius, -radius, radius, radius, -90f, 180f, true, paint)
                }
                else -> {
                    canvas.drawLine(-3 * unit, -3 * unit, 3 * unit, 3 * unit, paint)
                    canvas.drawLine(-3 * unit, 3 * unit, 3 * unit, -3 * unit, paint)
                }
            }
            canvas.restore()
        }
    }
}
