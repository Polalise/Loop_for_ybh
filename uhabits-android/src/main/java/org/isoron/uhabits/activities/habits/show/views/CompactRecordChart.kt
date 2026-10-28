/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.habits.show.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.sres
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.max

/** Compact plots consume the presenter's already-aggregated values without recomputing scores. */
class CompactRecordChart @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    data class Point(val day: LocalDate, val value: Double)
    private var points = emptyList<Point>()
    private var line = true
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun dp(n: Float) = n * resources.displayMetrics.density
    fun bind(values: List<Point>, line: Boolean) {
        points = values.sortedBy { it.day }; this.line = line
        val cell = dp(if(resources.configuration.fontScale > 1.15f) 64f else 40f)
        minimumWidth = (max(7, points.size) * cell + dp(32f)).toInt()
        minimumHeight = dp(132f * max(1f, resources.configuration.fontScale)).toInt()
        contentDescription = if(points.isEmpty()) "아직 기록이 없어요" else "최근 기록 차트. 좌우로 이동해 이전 기간을 볼 수 있어요. " + points.takeLast(7).joinToString("; ") {
            "${it.day.year}년 ${it.day.month}월 ${it.day.day}일: ${if(it.value < 0) "미기록" else format(it.value, line)}"
        }
        isFocusable = true; requestLayout(); invalidate()
    }
    private fun format(value: Double, percent: Boolean = false): String = if(percent) "%.0f%%".format(value*100) else
        NumberFormat.getNumberInstance(Locale.getDefault()).apply { maximumFractionDigits = 1 }.format(value)
    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize(minimumWidth, w), resolveSize(minimumHeight, h))
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.textSize = 11 * resources.displayMetrics.scaledDensity; paint.textAlign = Paint.Align.CENTER
        if(points.isEmpty()) {
            paint.color = sres.getColor(R.attr.routineMuted); canvas.drawText("아직 기록이 없어요", width/2f,height/2f,paint);return
        }
        val top = dp(20f); val bottom = height - dp(32f)
        val chartHeight = bottom-top
        val cell = dp(if(resources.configuration.fontScale > 1.15f) 64f else 40f)
        val right = width - dp(16f)
        val highest = if(line) 1.0 else max(1.0,points.maxOf { max(0.0,it.value) })
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(.6f); paint.color = sres.getColor(R.attr.routineOutline)
        for(i in 0..2) { val y=top+chartHeight*i/2; canvas.drawLine(0f,y,width.toFloat(),y,paint) }
        val path = Path(); var started = false
        points.forEachIndexed { index, point ->
            val x = right - (points.lastIndex-index+.5f)*cell
            val ratio = (point.value/highest).coerceIn(0.0,1.0).toFloat()
            val y = bottom-chartHeight*ratio
            if(point.value >= 0) {
                paint.color=sres.getColor(R.attr.routinePrimary)
                if(line) { if(!started){path.moveTo(x,y);started=true}else path.lineTo(x,y) }
                else { paint.style=Paint.Style.FILL;canvas.drawRoundRect(x-cell*.22f,y,x+cell*.22f,bottom,dp(4f),dp(4f),paint) }
                paint.style=Paint.Style.FILL
                if(line)canvas.drawCircle(x,y,dp(3f),paint)
                if(!line) { paint.color=sres.getColor(R.attr.routineText); canvas.drawText(format(point.value),x,y-dp(6f),paint) }
            } else started=false
            paint.style=Paint.Style.FILL;paint.color=sres.getColor(R.attr.routineMuted)
            canvas.drawText("${point.day.month}/${point.day.day}",x,height-dp(8f),paint)
        }
        if(line) { paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(2.2f);paint.color=sres.getColor(R.attr.routinePrimary);canvas.drawPath(path,paint) }
    }
}

/** Score scale is a sibling of the scrolling plot so it remains visible at every date. */
class ScoreAxisView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun dp(n: Float) = n * resources.displayMetrics.density
    init { contentDescription = "점수 축: 0%, 50%, 100%"; isFocusable = true }
    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize(dp(44f).toInt(), w), resolveSize(dp(132f * max(1f, resources.configuration.fontScale)).toInt(), h))
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.textSize = 11 * resources.displayMetrics.scaledDensity
        paint.color = sres.getColor(R.attr.routineMuted)
        val top = dp(20f)
        val bottom = height - dp(32f)
        for (i in 0..2) canvas.drawText("${100-i*50}%", 0f, top + (bottom-top)*i/2 + dp(4f), paint)
    }
}
