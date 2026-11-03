/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.utils.sres

/** One stroke vocabulary for controls and historical states; no color-only meanings. */
class RoutineIcon(context: Context, var kind: String) : View(context) {
    var ink: Int? = null
    private var checkProgress = 0f
    private var fillProgress = 0f
    var value = Entry.UNKNOWN
        set(value) {
            if (field == value) return
            field = value
            val target = if (value == Entry.YES_MANUAL) 1f else 0f
            org.isoron.uhabits.activities.common.views.LoopMotion.value(this, "check", checkProgress, target, if (target > checkProgress) 140L else 180L, { checkProgress = it; invalidate() })
            org.isoron.uhabits.activities.common.views.LoopMotion.value(this, "check-fill", fillProgress, target, 180L, { fillProgress = it; invalidate() })
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = if (kind == "check") "android.widget.CheckBox" else "android.widget.Button"
        info.isCheckable = kind == "check"
        info.isChecked = kind == "check" && value == Entry.YES_MANUAL
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = resources.displayMetrics.density
        canvas.save(); canvas.translate(width / 2f - 12 * scale, height / 2f - 12 * scale); canvas.scale(scale, scale)
        paint.color = ink ?: sres.getColor(R.attr.routineMuted); paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        when (kind) {
            "back" -> {
                canvas.drawLine(15f, 5f, 8f, 12f, paint)
                canvas.drawLine(8f, 12f, 15f, 19f, paint)
            }
            "expand" -> {
                canvas.drawLine(6f, 9f, 12f, 15f, paint)
                canvas.drawLine(12f, 15f, 18f, 9f, paint)
            }
            "close" -> {
                canvas.drawLine(6f, 6f, 18f, 18f, paint)
                canvas.drawLine(18f, 6f, 6f, 18f, paint)
            }
            "more" -> { paint.style = Paint.Style.FILL; for (y in listOf(5f, 12f, 19f)) canvas.drawCircle(12f, y, 1.6f, paint) }
            "calendar" -> {
                canvas.drawRoundRect(3f, 5f, 21f, 22f, 3f, 3f, paint)
                canvas.drawLine(3f, 10f, 21f, 10f, paint); canvas.drawLine(8f, 2f, 8f, 7f, paint); canvas.drawLine(16f, 2f, 16f, 7f, paint)
                paint.style = Paint.Style.FILL; canvas.drawCircle(9f, 15f, 1f, paint); canvas.drawCircle(15f, 15f, 1f, paint)
            }
            else -> {
                val complete = value == Entry.YES_MANUAL
                val primary = sres.getColor(R.attr.routinePrimary)
                val muted = sres.getColor(R.attr.routineMuted)
                paint.color = androidx.core.graphics.ColorUtils.blendARGB(muted, primary, fillProgress)
                paint.style = Paint.Style.STROKE
                canvas.drawRoundRect(1f, 1f, 23f, 23f, 6f, 6f, paint)
                if (fillProgress > 0f) {
                    paint.style = Paint.Style.FILL; paint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(primary, (255 * fillProgress).toInt())
                    canvas.drawRoundRect(1f, 1f, 23f, 23f, 6f, 6f, paint)
                }
                paint.style = Paint.Style.STROKE
                if (checkProgress > 0f) { paint.color = sres.getColor(R.attr.routineOnPrimary); run {
                    val path = Path().apply { moveTo(6f, 12f); lineTo(10f, 16f); lineTo(18f, 8f) }
                    val measure = android.graphics.PathMeasure(path, false)
                    val segment = Path()
                    measure.getSegment(0f, measure.length * checkProgress, segment, true)
                    canvas.drawPath(segment, paint)
                } }
                if (!complete) {
                    paint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(muted, (255 * (1-fillProgress)).toInt())
                    when {
                        value == Entry.SKIP -> canvas.drawLine(7f, 12f, 17f, 12f, paint)
                        kind == "number" -> { canvas.drawLine(7f, 12f, 17f, 12f, paint); canvas.drawLine(12f, 7f, 12f, 17f, paint) }
                        value == Entry.NO -> { canvas.drawLine(8f, 8f, 16f, 16f, paint); canvas.drawLine(16f, 8f, 8f, 16f, paint) }
                    }
                }
            }
        }
        canvas.restore()
    }
}
private fun check(canvas: Canvas, paint: Paint, scale: Float) {
    canvas.drawPath(Path().apply { moveTo(6 * scale, 12 * scale); lineTo(10 * scale, 16 * scale); lineTo(18 * scale, 8 * scale) }, paint)
}

class RoutineHistory(context: Context) : View(context) {
    var cellSizeDp = 10
    var gapDp = 7
    private var changed = emptySet<Int>()
    private var changeProgress = 1f
    var values = emptyList<Int>()
        set(value) {
            val previous = field
            field = value
            if (previous.isNotEmpty() && previous != value) {
                changed = value.indices.filter { previous.getOrNull(it) != value[it] }.toSet()
                org.isoron.uhabits.activities.common.views.LoopMotion.value(this, "history", 0f, 1f, 180L, { changeProgress = it; invalidate() }, { changed = emptySet() })
            }
            contentDescription = "최근 7일, 오래된 날짜부터: " + value.joinToString(", ") {
                when (it) { Entry.YES_MANUAL -> "완료"; Entry.NO -> "미완료"; Entry.SKIP -> "건너뜀"; Entry.YES_AUTO -> "예정 없음"; TodayActivity.FUTURE -> "미래"; else -> "미기록" }
            }
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val size = minOf(height * 0.75f, cellSizeDp * density)
        val gap = gapDp * density
        values.forEachIndexed { i, value ->
            paint.alpha = if (i in changed) (130 + 125 * changeProgress).toInt() else 255
            val x = i * (size + gap); val y = (height - size) / 2f
            paint.strokeWidth = density; paint.strokeCap = Paint.Cap.ROUND
            paint.color = sres.getColor(if (value == Entry.YES_MANUAL) R.attr.routinePrimary else R.attr.routineHistoryOutline)
            paint.style = if (value == Entry.YES_MANUAL) Paint.Style.FILL else Paint.Style.STROKE
            canvas.drawRoundRect(x + density, y + density, x + size - density, y + size - density, 2 * density, 2 * density, paint)
            paint.style = Paint.Style.STROKE
            paint.color = sres.getColor(if (value == Entry.YES_MANUAL) R.attr.routineOnPrimary else R.attr.routineMuted)
            val a = size * 0.32f; val b = size * 0.68f; val mid = size / 2
            when (value) {
                Entry.YES_MANUAL -> if (size > 14 * density) canvas.drawPath(Path().apply { moveTo(x + a, y + mid); lineTo(x + size * 0.45f, y + b); lineTo(x + size * 0.75f, y + a) }, paint)
                Entry.SKIP -> canvas.drawLine(x + a, y + mid, x + b, y + mid, paint)
                Entry.NO -> { canvas.drawLine(x + a, y + a, x + b, y + b, paint); canvas.drawLine(x + b, y + a, x + a, y + b, paint) }
                Entry.YES_AUTO -> { paint.style = Paint.Style.FILL; canvas.drawCircle(x + mid, y + mid, density, paint) }
                TodayActivity.FUTURE -> canvas.drawLine(x + a, y + b, x + b, y + a, paint)
            }
        }
    }
}
