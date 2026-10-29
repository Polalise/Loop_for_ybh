/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import org.isoron.uhabits.R

/** Unknown-duration activity: the arc rotates, it never represents a percentage. */
class MealAnalysisRing(context:Context):View(context) {
    private val ui=BacklogUi(context)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {style=Paint.Style.STROKE;strokeWidth=ui.dp(6).toFloat();strokeCap=Paint.Cap.ROUND}
    private var angle=-90f
    private val animator=ValueAnimator.ofFloat(-90f,270f).apply {
        duration=1400;repeatCount=ValueAnimator.INFINITE;interpolator=LinearInterpolator()
        addUpdateListener {angle=it.animatedValue as Float;invalidate()}
    }
    init {contentDescription="음식 분석 중";importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES}
    override fun onAttachedToWindow() {super.onAttachedToWindow();if(ValueAnimator.areAnimatorsEnabled())animator.start()}
    override fun onDetachedFromWindow() {animator.cancel();super.onDetachedFromWindow()}
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val inset=paint.strokeWidth/2+ui.dp(2);val r=RectF(inset,inset,width-inset,height-inset)
        paint.color=ui.color(R.attr.routinePrimary);paint.alpha=28;canvas.drawArc(r,0f,360f,false,paint)
        paint.alpha=255;canvas.drawArc(r,angle,105f,false,paint)
    }
}
