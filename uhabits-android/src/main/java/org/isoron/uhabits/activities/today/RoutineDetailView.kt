/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.sres

/** Readable, progressively disclosed content for long and short routine descriptions. */
internal open class RoutineDetailView(context: Context) : LinearLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    init {
        orientation = VERTICAL
        setPadding(dp(20), dp(8), dp(20), dp(24))
    }

    open fun label(value: String, size: Float = 15f, muted: Boolean = false, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        includeFontPadding = false
        setLineSpacing(dp(3).toFloat(), 1f)
        setPadding(0, dp(4), 0, dp(4))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    fun heading(value: String) {
        addView(label(value, 18f, bold = true).apply {
            setPadding(0, dp(24), 0, dp(8))
            ViewCompat.setAccessibilityHeading(this, true)
        })
    }

    fun workoutBanner(name: String, exerciseCount: Int, status: String) {
        val dark = androidx.core.graphics.ColorUtils.calculateLuminance(sres.getColor(R.attr.routineBackground)) < 0.5
        val copy = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(16), dp(16), dp(4), dp(16))
            addView(label(name, 19f, bold = true))
            addView(label("${exerciseCount}개 동작", 12f, true))
            addView(label("루틴 · $status", 12f, bold = true))
        }
        val banner = object : FrameLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                copy.layoutParams.width = (MeasureSpec.getSize(widthMeasureSpec) * 0.55f).toInt()
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }.apply {
            background = GradientDrawable().apply {
                setColor(sres.getColor(R.attr.routineCompleted)); cornerRadius = dp(20).toFloat()
            }
            clipToOutline = true
            addView(ImageView(context).apply {
                setImageResource(R.drawable.bg_showcase_workout)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                if (dark) setColorFilter(android.graphics.Color.parseColor("#586279"), android.graphics.PorterDuff.Mode.MULTIPLY)
            }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            addView(copy, FrameLayout.LayoutParams(-2, -2))
        }
        addView(banner, LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }

    fun description(source: String, summary: String? = null, onMemo: (() -> Unit)? = null) {
        if (source.isBlank()) return
        val parsed = RoutineDescription.parse(source)
        if (parsed.exercises.isEmpty()) {
            heading("루틴 안내")
            prose(source)
            return
        }
        val intro = parsed.introduction.lines()
        (summary ?: intro.firstOrNull())?.takeIf { it.isNotBlank() }?.let { addView(label(it, 13f, true)) }
        addView(label("운동 순서", 16f, bold = true).apply {
            setPadding(0, dp(12), 0, dp(4))
            ViewCompat.setAccessibilityHeading(this, true)
        })
        parsed.exercises.forEachIndexed { index, exercise ->
            val labels = LinearLayout(context).apply {
                orientation = VERTICAL
            }
            labels.addView(label(exercise.name, 16f, bold = true))
            labels.addView(label(exercise.prescription))
            val item = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                addView(label("${index + 1}", 13f, bold = true).apply {
                    gravity = Gravity.CENTER
                    setTextColor(sres.getColor(R.attr.routinePrimary))
                    background = GradientDrawable().apply {
                        setColor(sres.getColor(R.attr.routineCompleted)); cornerRadius = dp(12).toFloat()
                    }
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(12) })
                addView(labels, LayoutParams(0, -2, 1f))
            }
            addView(item, LayoutParams(-1, -2))
            if (exercise.guidance != null || exercise.rest != null) {
                val arrow = RoutineIcon(context, "expand")
                item.addView(arrow, LayoutParams(dp(48), dp(48)))
                val details = RoutineDetailView(context).apply {
                    setPadding(dp(4), 0, dp(4), dp(12))
                    exercise.rest?.let { addView(label("세트 간 휴식 · $it", 14f, bold = true)) }
                    exercise.guidance?.let { guidance ->
                        addView(label("수행 방법", 15f, bold = true).apply { setPadding(0, dp(12), 0, dp(8)) })
                        RoutineDescription.guidanceParagraphs(guidance).forEach { sentence -> prose(sentence) }
                    }
                    visibility = GONE
                }
                addView(details, LayoutParams(-1, -2))
                item.isFocusable = true
                item.contentDescription = "${exercise.name}, ${exercise.prescription}, 수행 방법"
                ViewCompat.setStateDescription(item, "접힘")
                val selectable = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)
                item.setBackgroundResource(selectable.resourceId)
                item.setOnClickListener {
                    val expanded = details.visibility != VISIBLE
                    details.visibility = if (expanded) VISIBLE else GONE
                    arrow.rotation = if (expanded) 180f else 0f
                    ViewCompat.setStateDescription(item, if (expanded) "펼쳐짐" else "접힘")
                    if (expanded) details.doOnLayout {
                        // The banner must not push newly opened guidance below the viewport.
                        details.requestRectangleOnScreen(android.graphics.Rect(0, 0, details.width, minOf(details.height, dp(160))), false)
                    }
                }
            }
            divider()
        }
        heading("운동 안내")
        if (intro.drop(1).any { it.isNotBlank() }) {
            disclosure("주간 계획") { prose(intro.drop(1).joinToString("\n")) }
        }
        parsed.sections.forEach { section ->
            val isExample = section.title == "간단한 운동 기록 양식"
            disclosure(if (isExample) "메모 작성 예시" else section.title) {
                if (isExample) addView(label("입력란이 아닌 메모 작성 예시예요.", 13f, true))
                prose(section.body)
                if (isExample && onMemo != null) {
                    addView(MaterialButton(context).apply {
                        text = "이 날짜에 메모 작성"
                        isAllCaps = false
                        minHeight = dp(48)
                        setOnClickListener { onMemo() }
                    }, LayoutParams(-1, -2))
                }
            }
        }
    }

    fun divider() {
        addView(View(context).apply { setBackgroundColor(sres.getColor(R.attr.routineOutline)) }, LayoutParams(-1, dp(1)))
    }

    fun disclosure(title: String, content: RoutineDetailView.() -> Unit) {
        val details = RoutineDetailView(context).apply {
            setPadding(dp(4), dp(4), dp(4), dp(16))
            content()
            visibility = GONE
        }
        val toggle = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            strokeWidth = 0
            backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            text = "$title · 펼치기"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            insetTop = 0
            insetBottom = 0
            setPadding(0, dp(16), 0, dp(12))
            setTextColor(sres.getColor(R.attr.routinePrimary))
            ViewCompat.setStateDescription(this, "접힘")
            setOnClickListener {
                val expanded = details.visibility != VISIBLE
                details.visibility = if (expanded) VISIBLE else GONE
                text = "$title · ${if (expanded) "접기" else "펼치기"}"
                ViewCompat.setStateDescription(this, if (expanded) "펼쳐짐" else "접힘")
            }
        }
        addView(toggle, LayoutParams(-1, -2))
        addView(details, LayoutParams(-1, -2))
    }

    /** Render simple source formatting as readable native text, preserving every content row. */
    fun prose(source: String) {
        source.split(Regex("\n\\s*\n")).filter { it.isNotBlank() }.forEach { paragraph ->
            if (paragraph.trim().startsWith("|")) {
                paragraph.lines().filter { it.isNotBlank() }.forEach { line ->
                    val cells = line.trim().trim('|').split('|').map { it.trim() }
                    if (!cells.all { it.matches(Regex("[-: ]+")) }) {
                        addView(label(cells.joinToString(" · "), 14f).apply { setPadding(0, dp(6), 0, dp(6)) })
                    }
                }
            } else {
                val plain = paragraph.lines().joinToString("\n") { line ->
                    RoutineDescription.readableLine(line)
                }
                addView(label(plain).apply {
                    setTextIsSelectable(true)
                    setPadding(0, dp(4), 0, dp(12))
                })
            }
        }
    }
}
