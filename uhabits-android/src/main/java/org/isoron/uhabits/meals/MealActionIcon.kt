/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.sres

/** Stroke icons match the native controls used throughout Showcase. */
internal class MealActionIcon(context: Context, private val kind: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.Button"
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = resources.displayMetrics.density
        canvas.save(); canvas.translate(width / 2f - 12 * scale, height / 2f - 12 * scale); canvas.scale(scale, scale)
        paint.color = sres.getColor(R.attr.routineMuted); paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.8f
        when (kind) {
            "back" -> {
                canvas.drawLine(19f, 12f, 5f, 12f, paint)
                canvas.drawLine(5f, 12f, 11f, 6f, paint); canvas.drawLine(5f, 12f, 11f, 18f, paint)
            }
            "more" -> { paint.style = Paint.Style.FILL; for (y in listOf(5f, 12f, 19f)) canvas.drawCircle(12f, y, 1.6f, paint) }
            "edit" -> {
                canvas.drawLine(6f, 16f, 16f, 6f, paint); canvas.drawLine(16f, 6f, 19f, 9f, paint)
                canvas.drawLine(19f, 9f, 9f, 19f, paint); canvas.drawLine(9f, 19f, 5f, 20f, paint)
                canvas.drawLine(5f, 20f, 6f, 16f, paint)
            }
            else -> { canvas.drawLine(9f, 6f, 15f, 12f, paint); canvas.drawLine(15f, 12f, 9f, 18f, paint) }
        }
        canvas.restore()
    }
}
