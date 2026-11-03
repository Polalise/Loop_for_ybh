/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.utils.sres
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Exercise-only presentation. The habit description and daily entries remain the source of truth. */
internal open class WorkoutSurface(context: Context) : RoutineDetailView(context) {
    override fun label(value: String, size: Float, muted: Boolean, bold: Boolean) = super.label(value, size, muted, bold).apply {
        setPadding(0, px(2), 0, px(2)); setLineSpacing(px(2).toFloat(), 1f)
    }
    protected fun px(n: Int) = (n * resources.displayMetrics.density).toInt()
    protected fun tone(attr: Int) = sres.getColor(attr)
    protected fun rounded(attr: Int, radius: Int = 12, outline: Boolean = false) = GradientDrawable().apply {
        setColor(tone(attr)); cornerRadius = px(radius).toFloat()
        if (outline) setStroke(px(1), tone(R.attr.routineOutline))
    }
    fun action(title: String, outlined: Boolean = false, click: () -> Unit) = MaterialButton(
        context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
    ).apply {
        text = title; textSize = 14f; isAllCaps = false; letterSpacing = 0f
        minHeight = px(48); minimumWidth = px(48); insetTop = 0; insetBottom = 0
        cornerRadius = px(12); strokeWidth = if (outlined) px(1) else 0
        strokeColor = ColorStateList.valueOf(tone(R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(tone(R.attr.routineSurface))
        setTextColor(tone(R.attr.routinePrimary)); setPadding(px(12), px(8), px(12), px(8))
        setOnClickListener { click() }
    }
    fun compactBanner(name: String) {
        val banner = FrameLayout(context).apply {
            background = rounded(R.attr.routineCompleted, 16); clipToOutline = true
            addView(ImageView(context).apply {
                setImageResource(R.drawable.bg_showcase_workout)
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                if (androidx.core.graphics.ColorUtils.calculateLuminance(tone(R.attr.routineBackground)) < .5)
                    setColorFilter(0xff586279.toInt(), android.graphics.PorterDuff.Mode.MULTIPLY)
            }, FrameLayout.LayoutParams(px(220), -1, Gravity.END))
            addView(label(name, 19f, bold = true).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(16), px(12), px(8), px(12)) },
                FrameLayout.LayoutParams(-2, -1, Gravity.START))
        }
        addView(banner, LayoutParams(-1, px(60)).apply { topMargin = px(4); bottomMargin = px(8) })
    }
    protected fun date(day: LocalDate, pattern: String) = SimpleDateFormat(pattern, Locale.KOREAN).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(day.unixTime))
}

internal class WorkoutGuideView(
    context: Context,
    name: String,
    private val parsed: RoutineDescription,
    private val memoDate: () -> String,
    private val canMemo: () -> Boolean,
    private val onMemo: (() -> Unit)?
) : WorkoutSurface(context) {
    private val content = RoutineDetailView(context).apply { setPadding(0, 0, 0, px(12)) }
    private val nav = LinearLayout(context)
    private val pages = mutableMapOf<Int, RoutineDetailView>()
    private val expanded = mutableListOf<Pair<View, () -> Unit>>()
    private val labels = listOf("동작", "휴식·강도", "점검·메모")
    init {
        setPadding(px(20), px(4), px(20), px(12))
        compactBanner(name)
        labels.forEachIndexed { index, title ->
            nav.addView(action(title) { select(index) }.apply { setPadding(px(4), px(4), px(4), px(4)); textSize = 14f }, LayoutParams(0, -2, 1f))
        }
        nav.addView(action("모두 접기") { expanded.forEach { it.second() } }.apply { textSize = 12f; setPadding(0, 0, 0, 0) }, LayoutParams(px(60), -2))
        addView(nav, LayoutParams(-1, -2))
        divider(); addView(content, LayoutParams(-1, -2)); select(0)
    }
    private fun select(index: Int) {
        nav.getChildAt(3).visibility = if (index == 0) VISIBLE else GONE
        for (i in labels.indices) (nav.getChildAt(i) as MaterialButton).apply {
            isSelected = i == index
            setTextColor(tone(if (isSelected) R.attr.routinePrimary else R.attr.routineMuted))
            backgroundTintList = ColorStateList.valueOf(tone(if (isSelected) R.attr.routineCompleted else R.attr.routineSurface))
            contentDescription = "${labels[i]}${if (isSelected) ", 선택됨" else ""}"
        }
        content.removeAllViews()
        val page = pages.getOrPut(index) {
            WorkoutSurface(context).apply { setPadding(0, 0, 0, 0) }.also {
                when (index) { 0 -> exercises(it); 1 -> rest(it); else -> review(it) }
            }
        }
        content.addView(page)
        // Switching a section starts at its heading; returning from the memo editor does not switch it.
        (parent as? NestedScrollView)?.scrollTo(0, 0)
    }
    private fun exercises(page: RoutineDetailView) = with(page) {
        parsed.exercises.forEachIndexed { index, exercise ->
            val titles = LinearLayout(context).apply { orientation = VERTICAL }
            titles.addView(label(exercise.name, 16f, bold = true))
            val prescription = label(exercise.prescription, 14f, true)
            titles.addView(prescription)
            val arrow = RoutineIcon(context, "expand")
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; minimumHeight = px(64); setPadding(0, px(8), 0, px(8))
                addView(label("${index + 1}", 15f, bold = true).apply {
                    gravity = Gravity.CENTER; background = rounded(R.attr.routineCompleted)
                    setTextColor(tone(R.attr.routinePrimary)); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(px(36), px(36)).apply { marginEnd = px(12) })
                addView(titles, LayoutParams(0, -2, 1f)); addView(arrow, LayoutParams(px(40), px(48)))
                isFocusable = true; contentDescription = "${exercise.name}, ${exercise.prescription}, 수행 방법"
                ViewCompat.setStateDescription(this, "접힘")
            }
            addView(row)
            val details = WorkoutSurface(context).apply {
                setPadding(0, 0, 0, px(12))
                val sets = exercise.prescription.substringBefore(" (")
                val muscles = exercise.prescription.substringAfter(" (", "").removeSuffix(")")
                val metric = WorkoutSurface(context).apply {
                    setPadding(px(14), px(10), px(14), px(10)); background = rounded(R.attr.routineBackground)
                    addView(label(sets, 22f, bold = true)); if (muscles.isNotBlank()) addView(label(muscles, 14f, true))
                }
                addView(metric, LayoutParams(-1, -2).apply { bottomMargin = px(4) })
                exercise.rest?.let { value ->
                    val strip = LinearLayout(context).apply {
                        gravity = Gravity.CENTER_VERTICAL; setPadding(px(10), px(6), px(10), px(6)); background = rounded(R.attr.routineCompleted)
                        addView(WorkoutGlyph(context, "clock"), LayoutParams(px(24), px(28)).apply { marginEnd = px(8) })
                        addView(label("세트 간 휴식 $value", 15f, bold = true).apply { setTextColor(tone(R.attr.routinePrimary)) })
                    }
                    addView(strip, LayoutParams(-1, -2).apply { bottomMargin = px(10) })
                }
                val sentences = exercise.guidance?.let { RoutineDescription.guidanceParagraphs(it) }.orEmpty()
                val caution = Regex("통증|실패 직전|불편|어지럼|중단|과하게")
                val normal = sentences.filterNot { caution.containsMatchIn(it) }
                val warnings = sentences.filter { caution.containsMatchIn(it) }
                fun guidance(title: String, lines: List<String>) {
                    if (lines.isEmpty()) return
                    addView(label(title, 16f, bold = true).apply { setPadding(0, px(8), 0, px(4)) })
                    lines.forEach { sentence ->
                        val concise = if (sentence.startsWith("현재 보조 밴드를 사용해도") && sentence.contains("필요하면"))
                            "필요하면" + sentence.substringAfter("필요하면") else sentence
                        addView(label(concise, 14f, true).apply { setPadding(0, px(4), 0, px(12)) })
                    }
                }
                guidance("수행 요령", normal)
                if (normal.isNotEmpty() && warnings.isNotEmpty()) divider()
                guidance("주의할 점", warnings)
                visibility = GONE
            }
            addView(details)
            fun close() { details.visibility = GONE; prescription.visibility = VISIBLE; arrow.rotation = 0f; ViewCompat.setStateDescription(row, "접힘") }
            expanded.add(details to { close() })
            row.setOnClickListener {
                if (details.visibility == VISIBLE) close() else {
                    details.visibility = VISIBLE; prescription.visibility = GONE; arrow.rotation = 180f; ViewCompat.setStateDescription(row, "펼쳐짐")
                    row.doOnLayout { row.requestRectangleOnScreen(android.graphics.Rect(0, 0, row.width, row.height + minOf(details.height, px(300))), false) }
                }
            }
            divider()
        }
        disclosure("주간 계획") { prose(parsed.introduction) }
        // Preserve every source paragraph, including guidance for exercises outside this day's list.
        parsed.sections.filter { !it.title.contains("휴식") && !it.title.contains("점검") && !it.title.contains("기록 양식") }.forEach {
            disclosure(it.title) { prose(it.body) }
        }
    }
    private fun rest(page: RoutineDetailView) = with(page) {
        heading("세트 간 휴식")
        addView(label("다음 세트를 준비하는 기준", 14f, true))
        parsed.sections.filter { it.title.contains("휴식") }.forEach { section ->
            val lines = section.body.lines()
            val table = lines.filter { it.trim().startsWith("|") }.map { it.trim().trim('|').split('|').map(String::trim) }
                .filter { row -> row.size == 2 && !row.all { it.matches(Regex("[-: ]+")) } }
            val box = LinearLayout(context).apply { orientation = VERTICAL; background = rounded(R.attr.routineSurface, 12, true); clipToOutline = true }
            table.forEachIndexed { index, cells ->
                val row = LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL; setPadding(px(12), px(8), px(12), px(8))
                    if (index == 0) background = rounded(R.attr.routineCompleted, 0)
                    addView(label(cells[0], 14f, bold = index == 0), LayoutParams(0, -2, 1.65f))
                    addView(label(cells[1], if (index == 0) 14f else 17f, bold = true).apply { setPadding(px(8), 0, 0, 0) }, LayoutParams(0, -2, 1f))
                }
                box.addView(row)
                if (index < table.lastIndex) box.addView(View(context).apply { setBackgroundColor(tone(R.attr.routineOutline)) }, LayoutParams(-1, px(1)))
            }
            if (table.isNotEmpty()) addView(box, LayoutParams(-1, -2).apply { topMargin = px(12) })
            addView(label("내 루틴에서 확인하기", 18f, bold = true).apply { setPadding(0, px(16), 0, px(8)) })
            parsed.exercises.firstOrNull { it.rest != null }?.let { exercise ->
                addView(action("${exercise.name} 안내 보기") {
                    select(0)
                    // The exercise rows follow the toolbar in the retained first page.
                    val first = pages[0]?.getChildAt(0)
                    if (expanded.firstOrNull()?.first?.visibility != VISIBLE) first?.performClick()
                }, LayoutParams(-1, -2))
            }
            val remaining = lines.filterNot { it.trim().startsWith("|") }.joinToString("\n").trim()
            if (remaining.isNotBlank()) disclosure("강도·준비 운동·회복 안내") { prose(remaining) }
        }
    }
    private fun review(page: RoutineDetailView) = with(page) {
        heading("운동 후 돌아보기")
        addView(label("저장되는 체크 항목이 아닌 참고 질문이에요.", 13f, true))
        val extraSections = mutableListOf<Pair<String, String>>()
        parsed.sections.filter { it.title.contains("점검") }.forEach { section ->
            if (!section.title.contains("2~3주")) {
                extraSections.add(section.title to section.body)
                return@forEach
            }
            val questions = section.body.lines().filter { it.trim().matches(Regex("^- \\[[ xX]\\].*")) }
                .map { it.trim().replace(Regex("^- \\[[ xX]\\]\\s*"), "") }
            val bodyQuestion = questions.firstOrNull { it.contains("불편") }
            val routineQuestion = questions.firstOrNull { it.contains("주 4회") }
            listOf("몸 상태" to bodyQuestion, "루틴 유지" to routineQuestion).forEach { (title, question) ->
                if (question != null) {
                    addView(label(title, 17f, bold = true).apply { setPadding(0, px(16), 0, px(6)) })
                    addView(label(question, 14f).apply { setPadding(0, 0, 0, px(12)) }); divider()
                }
            }
            val others = questions.filterNot { it == bodyQuestion || it == routineQuestion }
            if (others.isNotEmpty()) extraSections.add("나머지 점검 질문" to others.joinToString("\n\n"))
            val principles = section.body.lines().filterNot { it.trim().matches(Regex("^- \\[[ xX]\\].*")) }.joinToString("\n").trim()
            if (principles.isNotBlank()) extraSections.add("조정 원칙" to principles)
        }
        parsed.sections.filter { it.title.contains("기록 양식") }.forEach { section ->
            val example = WorkoutSurface(context).apply {
                setPadding(px(14), px(8), px(14), px(12)); background = rounded(R.attr.routineCompleted)
                val titleRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                titleRow.addView(label("메모 예시", 17f, bold = true), LayoutParams(0, -2, 1f))
                titleRow.addView(action("예시 복사") {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("운동 메모 예시", section.body))
                    announceForAccessibility("메모 예시를 복사했어요")
                })
                addView(titleRow)
                addView(label("운동 느낌과 다음에 신경 쓸 점을 남겨보세요.", 14f, true))
            }
            addView(example, LayoutParams(-1, -2).apply { topMargin = px(16) })
            extraSections.add("기록 양식 보기" to section.body)
        }
        if (onMemo != null) addView(action("${memoDate()} 메모 쓰기", true) { onMemo.invoke() }.apply { tag = "workout-guide-memo"; isEnabled = canMemo() },
            LayoutParams(-1, -2).apply { topMargin = px(12) })
        extraSections.forEach { (title, source) -> disclosure(title) { prose(source) } }
    }
    fun refreshDate() {
        pages[2]?.findViewWithTag<MaterialButton>("workout-guide-memo")?.apply { text = "${memoDate()} 메모 쓰기"; isEnabled = canMemo() }
    }
}

internal class WorkoutRecordsView(
    context: Context, private val name: String, private val today: LocalDate, initialDay: LocalDate,
    private val value: (LocalDate) -> Int, private val notes: (LocalDate) -> String,
    private val onDay: (LocalDate) -> Unit, private val onMemo: () -> Unit, private val onHistory: () -> Unit,
    private val periodHelp: String, private val emptyMemoPrompt: String = "운동 후 느낌을 남겨보세요.", private val workoutStyle: Boolean = true
) : WorkoutSurface(context) {
    var selectedDay = initialDay
        private set
    private val historyEnd = initialDay
    init { render() }
    private fun move(day: LocalDate) { selectedDay = day; onDay(day); render() }
    fun refresh() = render()
    private fun state(v: Int) = when (v) { Entry.YES_MANUAL -> "완료"; Entry.NO -> "미완료"; Entry.SKIP -> "건너뜀"; Entry.YES_AUTO -> "예정 없음"; TodayActivity.FUTURE -> "미래"; else -> "미기록" }
    private fun render() {
        removeAllViews(); setPadding(px(20), px(4), px(20), px(16)); if (workoutStyle) compactBanner(name)
        val currentValue = value(selectedDay)
        val dateRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        fun dateArrow(next: Boolean): View = RoutineIcon(context, "back").apply {
            rotation = if (next) 180f else 0f; isFocusable = true; isClickable = true
            contentDescription = if (next) "다음 날 기록" else "이전 날 기록"
            isEnabled = !next || selectedDay < today
            alpha = if (isEnabled) 1f else .35f
            setOnClickListener { move(if (next) selectedDay.plus(1) else selectedDay.minus(1)) }
        }
        dateRow.addView(dateArrow(false), LayoutParams(px(48), px(48)))
        dateRow.addView(label(date(selectedDay, "M월 d일 EEEE"), 18f, bold = true).apply { gravity = Gravity.CENTER }, LayoutParams(0, -2, 1f))
        dateRow.addView(dateArrow(true), LayoutParams(px(48), px(48)))
        addView(dateRow)
        val status = LinearLayout(context).apply {
            gravity = Gravity.CENTER; setPadding(px(12), px(3), px(12), px(3)); background = rounded(if (currentValue == Entry.YES_MANUAL) R.attr.routineCompleted else R.attr.routineBackground, 20)
            addView(WorkoutGlyph(context, "state", currentValue), LayoutParams(px(20), px(24)).apply { marginEnd = px(6) })
            addView(label(state(currentValue), 14f, bold = true))
        }
        addView(status, LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = px(8) })
        val memo = notes(selectedDay)
        val memoHeading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        memoHeading.addView(label("선택한 날의 메모", 17f, bold = true), LayoutParams(0, -2, 1f))
        if (memo.isNotBlank() && selectedDay <= today) memoHeading.addView(action("메모 수정") { onMemo() })
        addView(memoHeading)
        if (memo.isBlank()) {
            val blank = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(px(16), px(8), px(8), px(8)); background = rounded(R.attr.routineCompleted)
                val copy = WorkoutSurface(context).apply {
                    setPadding(0, 0, 0, 0)
                    addView(label(if (selectedDay <= today) emptyMemoPrompt else "아직 기록할 수 없는 날짜예요.", 14f, true))
                    if (selectedDay <= today) addView(action("메모 쓰기", true) { onMemo() }, LayoutParams(-2, -2).apply { topMargin = px(6) })
                }
                addView(copy, LayoutParams(0, -2, 1f))
                addView(ImageView(context).apply { setImageResource(R.drawable.ill_workout_memo); scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(px(88), px(88)))
            }
            addView(blank, LayoutParams(-1, -2).apply { topMargin = px(6); bottomMargin = px(12) })
        } else {
            val note = label(memo, 15f).apply {
                setPadding(px(14), px(12), px(14), px(12)); background = rounded(R.attr.routineSurface, 12, true); setTextIsSelectable(true)
            }
            addView(note, LayoutParams(-1, -2).apply { topMargin = px(6); bottomMargin = px(12) })
        }
        divider()
        addView(label("최근 기록", 18f, bold = true).apply { setPadding(0, px(12), 0, px(8)); ViewCompat.setAccessibilityHeading(this, true) })
        val end = if (selectedDay > historyEnd || selectedDay < historyEnd.minus(6)) selectedDay else historyEnd
        val history = LinearLayout(context)
        for (offset in 6 downTo 0) {
            val day = end.minus(offset); val v = value(day); val active = day == selectedDay
            val cell = LinearLayout(context).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER; minimumWidth = px(48)
                setPadding(px(4), px(8), px(4), px(8)); isFocusable = true; isClickable = true
                background = rounded(if (active) R.attr.routineCompleted else R.attr.routineBackground, 12).apply {
                    if (active) setStroke(px(1), tone(R.attr.routinePrimary))
                }
                addView(label(date(day, "d"), 15f, bold = true).apply { setPadding(0, 0, 0, 0) })
                addView(label(date(day, "E"), 12f, true).apply { setPadding(0, 0, 0, 0) })
                addView(WorkoutGlyph(context, "state", v), LayoutParams(px(24), px(28)))
                contentDescription = "${date(day, "M월 d일 EEEE")} · ${state(v)}${if (active) ", 선택됨" else ""}"
                setOnClickListener { move(day) }
            }
            history.addView(cell, LayoutParams(px(48), -2).apply { if (offset > 0) marginEnd = px(4) })
        }
        addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(history) }, LayoutParams(-1, -2))
        disclosure("기록 범례·주기 안내") {
            prose("체크: 완료 · ×: 미완료 · −: 건너뜀\n빈 원: 미기록 · 점: 예정 없음 · 사선: 미래")
            prose(periodHelp)
            addView(action("전체 기록·월간 히트맵") { onHistory() }, LayoutParams(-1, -2))
        }
    }
}

/** Small geometric symbols; daily states use shape as well as color. */
internal class WorkoutGlyph(context: Context, private val kind: String, private val state: Int = Entry.UNKNOWN) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        canvas.save(); canvas.translate(width / 2f - 12 * d, height / 2f - 12 * d); canvas.scale(d, d)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.6f; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        paint.color = sres.getColor(if (kind == "clock" || state == Entry.YES_MANUAL) R.attr.routinePrimary else R.attr.routineHistoryOutline)
        if (state == Entry.YES_MANUAL && kind != "clock") paint.style = Paint.Style.FILL
        canvas.drawCircle(12f, 12f, 9f, paint); paint.style = Paint.Style.STROKE
        when {
            kind == "clock" -> { canvas.drawLine(12f, 6f, 12f, 12f, paint); canvas.drawLine(12f, 12f, 16f, 14f, paint) }
            state == Entry.YES_MANUAL -> {
                paint.color = sres.getColor(R.attr.routineOnPrimary)
                canvas.drawPath(Path().apply { moveTo(7f, 12f); lineTo(10f, 15f); lineTo(17f, 8f) }, paint)
            }
            state == Entry.NO -> { canvas.drawLine(8f, 8f, 16f, 16f, paint); canvas.drawLine(16f, 8f, 8f, 16f, paint) }
            state == Entry.SKIP -> canvas.drawLine(8f, 12f, 16f, 12f, paint)
            state == Entry.YES_AUTO -> { paint.style = Paint.Style.FILL; canvas.drawCircle(12f, 12f, 2f, paint) }
            state == TodayActivity.FUTURE -> canvas.drawLine(8f, 16f, 16f, 8f, paint)
        }
        canvas.restore()
    }
}
