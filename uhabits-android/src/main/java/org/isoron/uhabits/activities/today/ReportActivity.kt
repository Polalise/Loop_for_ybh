/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.computeToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.activities.common.views.LoopADatePickerDialog
import org.isoron.uhabits.activities.common.views.LoopAPopup
import org.isoron.uhabits.activities.habits.list.HabitImport
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.list.RESULT_IMPORT_DATA
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.ReportPeriod
import org.isoron.uhabits.core.models.ReportRoutine
import org.isoron.uhabits.core.models.RoutineReport
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.inject.HabitsActivityComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.utils.sres
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class ReportActivity : AppCompatActivity(), org.isoron.uhabits.activities.common.views.LoopMotionPeer {
    private val app by lazy { (application as HabitsApplication).component }
    private val importPicker = HabitImport(this) { load() }.registerPicker()
    private val settings = registerForActivityResult(StartActivityForResult()) {
        if (it.resultCode == RESULT_IMPORT_DATA) importPicker.launch(app.intentFactory.openDocument())
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loadJob: Job? = null
    private lateinit var anchor: LocalDate
    private lateinit var today: LocalDate
    private var period = ReportPeriod.WEEK
    private var includeArchived = true
    private var snapshot: List<ReportRoutine>? = null
    internal var readSnapshot: () -> List<ReportRoutine> = ::querySnapshot
    private lateinit var dashboard: ReportDashboardView
    private lateinit var message: TextView
    private lateinit var retry: MaterialButton
    private lateinit var rangeLabel: TextView
    private lateinit var previous: MaterialButton
    private lateinit var next: MaterialButton
    private val tabs = mutableListOf<MaterialButton>()
    private var appliedTheme = -1
    private var appliedBlack = false
    private fun color(attr: Int): Int {
        val value = android.util.TypedValue()
        theme.resolveAttribute(attr, value, true)
        return value.data
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun text(value: String, size: Float = 14f) = TextView(this).apply {
        text = value; textSize = size; LoopA.text(this)
        setTextColor(color(R.attr.routineText)); setPadding(0, dp(5), 0, dp(5))
    }
    private fun button(value: String, run: () -> Unit) = MaterialButton(this).apply {
        text = value; isAllCaps = false; minHeight = dp(48); minimumWidth = dp(48)
        insetTop = 0; insetBottom = 0; cornerRadius = dp(12); letterSpacing = 0f
        setTextColor(color(R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(color(R.attr.routineCompleted))
        elevation = 0f; stateListAnimator = null; setOnClickListener { run() }
    }
    private fun date(day: LocalDate, format: String) = SimpleDateFormat(format, Locale.KOREAN).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(day.unixTime))

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        HabitsActivityComponent::class.create(parent = app, activityContext = this).themeSwitcher.apply()
        val dark = ColorUtils.calculateLuminance(color(R.attr.routineBackground)) < 0.5
        theme.applyStyle(when {
            dark && app.preferences.isPureBlackEnabled -> R.style.ShowcaseHomeBlack
            dark -> R.style.ShowcaseHomeDark
            else -> R.style.ShowcaseHomeLight
        }, true)
        appliedTheme = app.preferences.theme; appliedBlack = app.preferences.isPureBlackEnabled
        today = computeToday(app.preferences.midnightDelayHours, 0); setToday(today)
        anchor = LocalDate(state?.getInt("anchor") ?: intent.getIntExtra("day", today.daysSince2000)).coerceAtMost(today)
        period = ReportPeriod.entries[state?.getInt("period")?.coerceIn(0, 2) ?: 0]
        includeArchived = state?.getBoolean("archived", true) ?: true
        val root = column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        window.statusBarColor = color(R.attr.routineBackground)
        window.navigationBarColor = color(R.attr.routineSurface)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
        }
        val top = column().apply { setPadding(dp(24), 0, dp(24), 0) }
        val heading = android.widget.FrameLayout(this).apply { minimumHeight = dp(56) }
        heading.addView(text("리포트", 18f).apply { gravity = Gravity.CENTER; LoopA.role(this, LoopA.TypeRole.TITLE); ViewCompat.setAccessibilityHeading(this, true) }, android.widget.FrameLayout.LayoutParams(-1, dp(56)))
        val archiveToggle = CheckBox(this).apply {
            text = "보관 포함"; contentDescription = "보관된 루틴 포함"; textSize = 12f; minHeight = dp(48)
            setTextColor(color(R.attr.routineMuted)); isChecked = includeArchived
            buttonTintList = ColorStateList.valueOf(color(R.attr.routinePrimary))
            setOnCheckedChangeListener { _, checked -> includeArchived = checked; render() }
        }
        heading.addView(archiveToggle, android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL)); top.addView(heading)
        val periods = LinearLayout(this)
        listOf("주간", "월간", "전체").forEachIndexed { index, name ->
            val tab = button(name) {
                period = ReportPeriod.entries[index]
                if (period == ReportPeriod.ALL) anchor = today
                render()
            }
            tab.insetTop = 0; tab.insetBottom = 0; tab.cornerRadius = 0; tab.setPadding(0, 0, 0, 0); tab.minWidth = dp(48); tab.minimumWidth = dp(48)
            tabs.add(tab); periods.addView(tab, LinearLayout.LayoutParams(-2, -2).apply { if (index > 0) marginStart = dp(20) })
        }
        top.addView(periods, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 0 })
        val dates = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        previous = button("") { shift(false) }.apply { contentDescription = "이전 기간"; icon = getDrawable(R.drawable.ic_report_previous); iconTint = ColorStateList.valueOf(color(R.attr.routinePrimary)); setPadding(dp(12), 0, dp(12), 0); iconPadding = 0 }
        next = button("") { shift(true) }.apply { contentDescription = "다음 기간"; icon = getDrawable(R.drawable.ic_report_next); iconTint = ColorStateList.valueOf(color(R.attr.routinePrimary)); setPadding(dp(12), 0, dp(12), 0); iconPadding = 0 }
        listOf(previous, next).forEach { it.backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT) }
        rangeLabel = text("").apply {
            gravity = Gravity.CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            minimumHeight = dp(48); isClickable = true; isFocusable = true
            setOnClickListener {
                val latestDay = today
                val maxDate = Calendar.getInstance().apply {
                    clear()
                    set(latestDay.year, latestDay.month - 1, latestDay.day)
                }.timeInMillis
                LoopADatePickerDialog(this@ReportActivity,
                    LoopAPopup.theme(this@ReportActivity), { _, y, m, d ->
                        anchor = LocalDate(y, m + 1, d).coerceAtMost(latestDay)
                        if (period == ReportPeriod.ALL) period = ReportPeriod.WEEK
                        render()
                    }, anchor.year, anchor.month - 1, anchor.day, maxDate = maxDate).show()
            }
        }
        dates.addView(previous, LinearLayout.LayoutParams(dp(48), dp(48)))
        dates.addView(rangeLabel, LinearLayout.LayoutParams(0, -2, 1f))
        dates.addView(next, LinearLayout.LayoutParams(dp(48), dp(48)))
        top.addView(dates, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 0 })
        root.addView(top)
        val content = column()
        message = text("기록을 불러오는 중이에요.").apply { setPadding(dp(20), dp(12), dp(20), dp(12)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        retry = button("다시 불러오기") { load() }.apply { visibility = View.GONE }
        dashboard = ReportDashboardView(this)
        content.addView(message); content.addView(retry); content.addView(dashboard)
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        val nav = LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), dp(8)); setBackgroundColor(color(R.attr.routineSurface)) }
        listOf("오늘", "기록", "설정").forEachIndexed { index, name ->
            val ink = color(if (index == 1) R.attr.routinePrimary else R.attr.routineMuted)
            nav.addView(column().apply {
                gravity = Gravity.CENTER; minimumHeight = dp(50); isClickable = true; isFocusable = true; isSelected = index == 1
                val selectable = android.util.TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)
                setBackgroundResource(selectable.resourceId)
                contentDescription = "$name${if (index == 1) ", 선택됨" else ""}"
                ViewCompat.setStateDescription(this, if (index == 1) "선택됨" else "")
                addView(ShowcaseNavIcon(this@ReportActivity, listOf("home", "records", "settings")[index], ink), LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(text(name, 12f).apply { setTextColor(ink); gravity = Gravity.CENTER })
                setOnClickListener { when (index) {
                    0 -> { if (isTaskRoot) startActivity(Intent(this@ReportActivity, TodayActivity::class.java)); finish() }
                    1 -> { anchor = today; period = ReportPeriod.WEEK; render() }
                    else -> settings.launch(app.intentFactory.startSettingsActivity(this@ReportActivity))
                } }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav); LoopA.typography(root); setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (appliedTheme != app.preferences.theme || appliedBlack != app.preferences.isPureBlackEnabled) { recreate(); return }
        today = computeToday(app.preferences.midnightDelayHours, 0); setToday(today)
        if (period == ReportPeriod.ALL) anchor = today
        load()
    }
    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("anchor", anchor.daysSince2000); out.putInt("period", period.ordinal); out.putBoolean("archived", includeArchived)
        super.onSaveInstanceState(out)
    }
    override fun onDestroy() { loadJob?.cancel(); scope.cancel(); super.onDestroy() }

    private fun querySnapshot(): List<ReportRoutine> {
        val repo = RoutineRepository((app.modelFactory as SQLModelFactory).database)
        return app.habitList.map { habit -> ReportRoutine.snapshot(habit, repo.categoryFor(habit.uuid!!)) }
    }

    private fun load() {
        loadJob?.cancel()
        message.text = "기록을 불러오는 중이에요."; message.visibility = View.VISIBLE; retry.visibility = View.GONE
        loadJob = scope.launch {
            try {
                snapshot = withContext(Dispatchers.IO) { readSnapshot() }
                render(); message.visibility = View.GONE
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                snapshot = null
                dashboard.clearContent()
                message.text = "기록을 불러오지 못했어요. 다시 시도해 주세요."
                retry.visibility = View.VISIBLE
            }
        }
    }
    private fun render() {
        val routines = snapshot?.filter { includeArchived || !it.archived }
        val earliest = routines?.flatMap { it.records }?.filter { it.date <= today }?.minOfOrNull { it.date }
        val range = RoutineReport.range(period, anchor, earliest)
        tabs.forEachIndexed { index, tab ->
            LoopA.tab(tab, index == period.ordinal, color(R.attr.routinePrimary), color(R.attr.routineMuted))
            ViewCompat.setStateDescription(tab, if (tab.isSelected) "선택됨" else "")
        }
        previous.isEnabled = period != ReportPeriod.ALL
        next.isEnabled = period != ReportPeriod.ALL && range.end < today
        previous.alpha = if (previous.isEnabled) 1f else 0.38f
        next.alpha = if (next.isEnabled) 1f else 0.38f
        val endFormat = if (range.start.year == range.end.year) "M.d" else "yyyy.M.d"
        val rangeText = "${date(range.start, "yyyy.M.d")} – ${date(range.end, endFormat)}"
        rangeLabel.text = rangeText
        rangeLabel.contentDescription = "$rangeText, 날짜를 선택해 기간 이동"
        if (routines == null) return
        val gridEnd = if (period == ReportPeriod.WEEK) range.end else minOf(range.end, today)
        val days = (6 downTo 0).map { gridEnd.minus(it) }.filter { it >= range.start }
        dashboard.bind(routines, range, today, days, ::date, { uuid ->
            app.habitList.getByUUID(uuid)?.let { startActivity(app.intentFactory.startShowHabitActivity(this, it)) }
        }, { startActivity(Intent(this, ListHabitsActivity::class.java)) })
    }
    private fun shift(forward: Boolean) {
        val range = RoutineReport.range(period, anchor, null)
        anchor = if (forward) minOf(range.end.plus(1), today) else range.start.minus(1)
        render()
    }
}
