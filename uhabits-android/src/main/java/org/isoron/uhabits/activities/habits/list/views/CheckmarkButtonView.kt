/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.activities.habits.list.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Entry.Companion.NO
import org.isoron.uhabits.core.models.Entry.Companion.SKIP
import org.isoron.uhabits.core.models.Entry.Companion.UNKNOWN
import org.isoron.uhabits.core.models.Entry.Companion.YES_AUTO
import org.isoron.uhabits.core.models.Entry.Companion.YES_MANUAL
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.utils.drawNotesIndicator
import org.isoron.uhabits.utils.getFontAwesome
import org.isoron.uhabits.utils.sp
import org.isoron.uhabits.utils.sres
import org.isoron.uhabits.utils.toMeasureSpec

@Inject
class CheckmarkButtonViewFactory(
    @ActivityContext val context: Context,
    val preferences: Preferences
) {
    fun create() = CheckmarkButtonView(context, preferences)
}

class CheckmarkButtonView(
    context: Context,
    val preferences: Preferences
) : View(context),
    View.OnClickListener,
    View.OnLongClickListener {

    var color: Int = Color.BLACK
        set(value) {
            field = value
            invalidate()
        }

    var value: Int = 0
        set(value) {
            val previous = field
            field = value
            if (previous != value && isAttachedToWindow) org.isoron.uhabits.activities.common.views.LoopMotion.contentChanged(this, value)
            invalidate()
        }

    var notes = ""
        set(value) {
            field = value
            invalidate()
        }

    var onToggle: (Int, String) -> Unit = { _, _ -> }

    var onEdit: () -> Unit = { }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        org.isoron.uhabits.activities.common.views.LoopMotion.contentChanged(this, value)
    }

    private var drawer = Drawer()

    init {
        setOnClickListener(this)
        setOnLongClickListener(this)
    }

    fun performToggle() {
        value = Entry.nextToggleValue(
            value = value,
            isSkipEnabled = preferences.isSkipEnabled,
            areQuestionMarksEnabled = preferences.areQuestionMarksEnabled
        )
        onToggle(value, notes)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    override fun onClick(v: View) {
        if (preferences.isShortToggleEnabled) {
            performToggle()
        } else {
            onEdit()
        }
    }

    override fun onLongClick(v: View): Boolean {
        if (preferences.isShortToggleEnabled) {
            onEdit()
        } else {
            performToggle()
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (context is org.isoron.uhabits.activities.common.views.LoopAScreen) {
            info.className = "android.widget.CheckBox"; info.isCheckable = true
            info.isChecked = value == YES_MANUAL
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (context is org.isoron.uhabits.activities.common.views.LoopAScreen) {
            org.isoron.uhabits.activities.common.views.LoopA.recordMark(canvas, context, width / 2f, height / 2f, value, color, notes)
        } else drawer.draw(canvas)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = org.isoron.uhabits.activities.common.views.LoopA.recordRowHeight(context)
        val width = org.isoron.uhabits.activities.common.views.LoopA.cellWidth(context).toInt()
        super.onMeasure(
            width.toMeasureSpec(EXACTLY),
            height.toMeasureSpec(EXACTLY)
        )
    }

    private inner class Drawer {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fun draw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val x = width / 2f; val y = height / 2f
            val active = value == YES_MANUAL
            paint.color = sres.getColor(if (active) R.attr.routinePrimary else R.attr.routineHistoryOutline)
            paint.strokeWidth = 1.5f * d; paint.style = if (active) Paint.Style.FILL else Paint.Style.STROKE
            canvas.drawCircle(x, y, 10*d, paint)
            paint.style = Paint.Style.STROKE
            if (active) {
                paint.color = sres.getColor(R.attr.routineOnPrimary)
                canvas.drawPath(android.graphics.Path().apply { moveTo(x-5*d,y);lineTo(x-1*d,y+4*d);lineTo(x+6*d,y-4*d) },paint)
            } else when(value) {
                NO -> {canvas.drawLine(x-4*d,y-4*d,x+4*d,y+4*d,paint);canvas.drawLine(x+4*d,y-4*d,x-4*d,y+4*d,paint)}
                SKIP -> canvas.drawLine(x-4*d,y,x+4*d,y,paint)
                YES_AUTO -> {paint.style=Paint.Style.FILL;canvas.drawCircle(x,y,2*d,paint)}
            }
            if(notes.isNotBlank()) {paint.style=Paint.Style.FILL;paint.color=sres.getColor(R.attr.routinePrimary);canvas.drawCircle(x,y+17*d,2*d,paint)}
        }
    }
}
