/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.sres
import org.isoron.uhabits.activities.common.views.LoopA

/** Presentation only: all counts and actions are supplied by the daily workspace. */
class ShowcaseAreaCard(context: Context, val area: String) : LinearLayout(context) {
    private lateinit var motionArt: ImageView
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (::motionArt.isInitialized && isEnabled && isClickable) org.isoron.uhabits.activities.common.views.LoopMotion.press(motionArt, event)
        return super.dispatchTouchEvent(event)
    }
    fun celebrate() { if (::motionArt.isInitialized) org.isoron.uhabits.activities.common.views.LoopMotion.milestone(motionArt) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private val dark = androidx.core.graphics.ColorUtils.calculateLuminance(sres.getColor(R.attr.routineBackground)) < 0.5
    private val accent = android.graphics.Color.parseColor(when (area) {
        "exercise" -> if (dark) "#FFB38D" else "#F48A59"
        "life" -> if (dark) "#78DCC8" else "#10B89B"
        else -> if (dark) "#BDB0FF" else "#8271F4"
    })
    private val tint = android.graphics.Color.parseColor(when (area) {
        "exercise" -> if (dark) "#352B2B" else "#FFF0E8"
        "life" -> if (dark) "#203B3C" else "#E9F6F2"
        else -> if (dark) "#312E47" else "#EFEDFF"
    })
    private val description = TextView(context).apply {
        textSize = 12f; includeFontPadding = false
        setTextColor(sres.getColor(R.attr.routineMuted))
    }
    private val count = TextView(context).apply {
        textSize = 12f; includeFontPadding = false
        setTextColor(sres.getColor(R.attr.routineMuted))
        setPadding(0, dp(4), 0, 0)
        LoopA.text(this)
    }
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        progressTintList = android.content.res.ColorStateList.valueOf(accent)
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 40))
    }
    private val arrow = ShowcaseNavIcon(context, "next", sres.getColor(R.attr.routineText))
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        minimumHeight = dp(76)
        background = GradientDrawable().apply { setColor(tint); cornerRadius = dp(16).toFloat() }
        clipToOutline = true
        val selectable = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)
        foreground = context.getDrawable(selectable.resourceId)
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(when (area) {
                "exercise" -> R.drawable.ic_showcase_exercise
                "life" -> R.drawable.ic_showcase_lifestyle
                else -> R.drawable.ic_showcase_project
            })
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        motionArt = image
        val tile = android.widget.FrameLayout(context).apply {
            addView(image, android.widget.FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER))
        }
        addView(tile, LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(13) })
        addView(View(context).apply { setBackgroundColor(sres.getColor(R.attr.routineOutline)) },
            LayoutParams(dp(1), dp(44)).apply { marginEnd = dp(14) })
        val copy = LinearLayout(context).apply { orientation = VERTICAL }
        copy.addView(TextView(context).apply {
            text = when (area) { "exercise" -> "운동"; "life" -> "생활 관리"; else -> "프로젝트" }
            textSize = 17f; includeFontPadding = false; LoopA.role(this, LoopA.TypeRole.CARD_TITLE)
            setTextColor(sres.getColor(R.attr.routineText)); setPadding(0, 0, 0, dp(2))
        })
        copy.addView(count)
        addView(copy, LayoutParams(0, -2, 1f))
        addView(arrow, LayoutParams(dp(20), dp(24)).apply { marginStart = dp(8) })
        ViewCompat.setAccessibilityHeading(this, false)
    }
    fun bind(detail: String, result: String, completed: Int, total: Int, action: (() -> Unit)?) {
        description.text = detail
        org.isoron.uhabits.activities.common.views.LoopMotion.text(count, when {
            total == 0 && area == "project" -> "매일 작업 추가하기"
            total == 0 && area == "life" -> "생활 루틴 시작하기"
            else -> result
        })
        progress.progress = if (total == 0) 0 else (1000L * completed / total).toInt().coerceIn(0, 1000)
        progress.visibility = GONE
        arrow.visibility = if (action == null) GONE else VISIBLE
        isClickable = action != null; isFocusable = action != null
        contentDescription = "${when (area) { "exercise" -> "운동"; "life" -> "생활 관리"; else -> "프로젝트" }}, $detail, $result${if (action != null) ", 루틴 보기" else ""}"
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        setOnClickListener(if (action == null) null else OnClickListener { action() })
    }
}

/** A single stroke family for navigation; decorative category art is kept separate. */
class ShowcaseNavIcon(context: Context, private val kind: String, private val ink: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save(); canvas.translate(width / 2f - 12f * resources.displayMetrics.density, height / 2f - 12f * resources.displayMetrics.density)
        canvas.scale(resources.displayMetrics.density, resources.displayMetrics.density)
        paint.color = ink; paint.strokeWidth = 1.8f; paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        when (kind) {
            "home" -> {
                paint.style = Paint.Style.FILL
                canvas.drawPath(Path().apply { moveTo(3f, 11f); lineTo(12f, 3f); lineTo(21f, 11f); lineTo(21f, 21f); lineTo(15f, 21f); lineTo(15f, 14f); lineTo(9f, 14f); lineTo(9f, 21f); lineTo(3f, 21f); close() }, paint)
            }
            "pc" -> {
                canvas.drawRect(3f, 4f, 21f, 17f, paint)
                canvas.drawLine(12f, 17f, 12f, 21f, paint)
                canvas.drawLine(8f, 21f, 16f, 21f, paint)
            }
            "records" -> { for ((x, y) in listOf(4f to 14f, 10f to 9f, 16f to 4f)) canvas.drawRoundRect(x, y, x + 4f, 21f, 1f, 1f, paint) }
            "settings" -> {
                canvas.drawPath(Path().apply {
                    moveTo(9f, 3f); lineTo(15f, 3f); lineTo(16f, 6f); lineTo(19f, 7f)
                    lineTo(21f, 12f); lineTo(19f, 17f); lineTo(16f, 18f); lineTo(15f, 21f)
                    lineTo(9f, 21f); lineTo(8f, 18f); lineTo(5f, 17f); lineTo(3f, 12f)
                    lineTo(5f, 7f); lineTo(8f, 6f); close()
                }, paint)
                canvas.drawCircle(12f, 12f, 4f, paint)
            }
            else -> { canvas.drawLine(9f, 7f, 14f, 12f, paint); canvas.drawLine(14f, 12f, 9f, 17f, paint) }
        }
        canvas.restore()
    }
}
