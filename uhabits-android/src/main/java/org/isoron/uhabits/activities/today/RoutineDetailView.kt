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
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.utils.sres

/** Readable, progressively disclosed content for long and short routine descriptions. */
internal open class RoutineDetailView(context: Context) : LinearLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    init {
        orientation = VERTICAL
        setPadding(dp(24), dp(12), dp(24), dp(32))
    }

    open fun label(value: String, size: Float = 15f, muted: Boolean = false, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        includeFontPadding = false
        setLineSpacing(dp(3).toFloat(), 1f)
        setPadding(0, dp(4), 0, dp(4))
        LoopA.text(this, if (bold) 600 else 400)
    }

    fun heading(value: String) {
        addView(label(value, 20f, bold = true).apply {
            setPadding(0, dp(24), 0, dp(8))
            ViewCompat.setAccessibilityHeading(this, true)
        })
    }

    fun workoutBanner(name: String, exerciseCount: Int, status: String) {
        val copy = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(label(name, 21f, bold = true))
            addView(label("${exerciseCount}개 동작 · 루틴 · $status", 13f, true))
        }
        val banner = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18)); minimumHeight = dp(112)
            background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted))
            addView(copy, LayoutParams(0, -2, 1f))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_showcase_exercise)
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(dp(58), dp(58)).apply { marginStart = dp(16) })
        }
        addView(banner, LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(24) })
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
        addView(label("운동 순서", 20f, bold = true).apply {
            setPadding(0, 0, 0, dp(12))
            ViewCompat.setAccessibilityHeading(this, true)
        })
        parsed.exercises.forEachIndexed { index, exercise ->
            val labels = LinearLayout(context).apply {
                orientation = VERTICAL
            }
            labels.addView(label(exercise.name, 16f, bold = true).apply { setPadding(0, 0, 0, 0); LoopA.lineHeight(this, 1.55f) })
            labels.addView(label(exercise.prescription, 13f, true).apply { setPadding(0, 0, 0, 0); LoopA.lineHeight(this, 1.7f) }, LayoutParams(-1, -2).apply { topMargin = dp(4) })
            val item = LinearLayout(context).apply {
                gravity = Gravity.TOP
                setPadding(0, dp(16), 0, dp(16))
                minimumHeight = dp(48)
                addView(label(String.format(java.util.Locale.ROOT, "%02d", index + 1), 15f, bold = true).apply {
                    gravity = Gravity.START
                    setPadding(0, 0, 0, 0); LoopA.lineHeight(this, 1.55f)
                    setTextColor(sres.getColor(R.attr.routinePrimary))
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(dp(26), -2).apply { marginEnd = dp(12) })
                addView(labels, LayoutParams(0, -2, 1f))
            }
            addView(item, LayoutParams(-1, -2))
            if (exercise.guidance != null || exercise.rest != null) {
                val arrow = RoutineIcon(context, "expand")
                item.addView(arrow, LayoutParams(dp(20), dp(20)).apply { marginStart = dp(12); topMargin = dp(2) })
                val details = RoutineDetailView(context).apply {
                    setPadding(0, 0, 0, dp(12))
                    exercise.rest?.let { heading("세트 간 휴식 · $it") }
                    exercise.guidance?.let { guidance ->
                        RoutineDescription.guidanceParagraphs(guidance).forEach { sentence -> prose("• $sentence") }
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
                    val expanded = !org.isoron.uhabits.activities.common.views.LoopMotion.isExpanded(details)
                    org.isoron.uhabits.activities.common.views.LoopMotion.reveal(details, expanded)
                    org.isoron.uhabits.activities.common.views.LoopMotion.value(arrow, "disclosure-arrow", arrow.rotation, if (expanded) 180f else 0f, 260L, { arrow.rotation = it })
                    ViewCompat.setStateDescription(item, if (expanded) "펼쳐짐" else "접힘")
                    if (expanded) org.isoron.uhabits.activities.common.views.LoopMotion.whenSettled(details) {
                        // The banner must not push newly opened guidance below the viewport.
                        details.requestRectangleOnScreen(android.graphics.Rect(0, 0, details.width, minOf(details.height, dp(160))), false)
                    }
                }
            }
            divider()
        }
        (summary ?: intro.firstOrNull())?.takeIf { it.isNotBlank() }?.let { plan ->
            disclosure("일정·운동 계획") { prose(plan) }
        }
        if (intro.drop(1).any { it.isNotBlank() }) {
            disclosure("주간 계획") { prose(intro.drop(1).joinToString("\n")) }
        }
        parsed.sections.forEach { section ->
            val isExample = section.title == "간단한 운동 기록 양식"
            disclosure(if (isExample) "메모 작성 예시" else section.title) {
                if (isExample) addView(label("입력란이 아닌 메모 작성 예시예요.", 13f, true))
                prose(section.body)
                if (isExample && onMemo != null) {
                    addView(androidx.appcompat.widget.AppCompatButton(context).apply {
                        text = "이 날짜에 메모 작성"
                        isAllCaps = false; textSize = 15f; LoopA.text(this, 600)
                        minHeight = dp(50); minimumHeight = dp(50); setPadding(dp(12), 0, dp(12), 0)
                        elevation = 0f; stateListAnimator = null; backgroundTintList = null
                        background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted), 12)
                        setTextColor(sres.getColor(R.attr.routinePrimary))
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
            setPadding(0, dp(4), 0, dp(16))
            content()
            visibility = GONE
        }
        val arrow = RoutineIcon(context, "expand")
        val toggle = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
            setPadding(0, dp(12), 0, dp(12)); isClickable = true; isFocusable = true
            addView(label(title, 15f, bold = true).apply { setPadding(0, 0, 0, 0); LoopA.lineHeight(this, 1.65f) }, LayoutParams(0, -2, 1f))
            addView(arrow, LayoutParams(dp(20), dp(20)).apply { marginStart = dp(12) })
            contentDescription = "$title · 펼치기"
            LoopA.rules(this, sres.getColor(R.attr.routineOutline), bottom = true)
            ViewCompat.setStateDescription(this, "접힘")
            setOnClickListener {
                val expanded = !org.isoron.uhabits.activities.common.views.LoopMotion.isExpanded(details)
                org.isoron.uhabits.activities.common.views.LoopMotion.reveal(details, expanded)
                contentDescription = "$title · ${if (expanded) "접기" else "펼치기"}"
                org.isoron.uhabits.activities.common.views.LoopMotion.value(arrow, "disclosure-arrow", arrow.rotation, if (expanded) 180f else 0f, 260L, { arrow.rotation = it })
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
                        addView(label(cells.joinToString(" · "), 14f, muted = true).apply { LoopA.lineHeight(this, 1.9f); setPadding(0, dp(6), 0, dp(6)) })
                    }
                }
            } else {
                val plain = paragraph.lines().joinToString("\n") { line ->
                    RoutineDescription.readableLine(line)
                }
                if (paragraph.lines().size == 1 && paragraph.trim().matches(Regex("^#{1,6}\\s+.+"))) { heading(plain); return@forEach }
                addView(label(plain, if (plain.length > 120 || plain.contains('\n')) 14f else 15f, muted = true).apply {
                    LoopA.lineHeight(this, if (plain.length > 120 || plain.contains('\n')) 1.9f else 1.85f)
                    setTextIsSelectable(true)
                    setPadding(0, dp(4), 0, dp(12))
                })
            }
        }
    }
}
