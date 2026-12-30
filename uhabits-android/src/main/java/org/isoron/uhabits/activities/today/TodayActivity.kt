/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.Lifecycle
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.computeToday
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.AndroidDirFinder
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.activities.habits.list.HabitImport
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.list.RESULT_IMPORT_DATA
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.database.RoutineCategory
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.database.AutoBackup
import org.isoron.uhabits.inject.HabitsActivityComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.isoron.uhabits.tasks.ExportDBTask
import org.isoron.uhabits.utils.ModelAccess
import org.isoron.uhabits.utils.showSendFileScreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Daily workspace. Views survive record writes; the existing command/model owns all calculations. */
class TodayActivity : AppCompatActivity(), org.isoron.uhabits.activities.common.dialogs.NumberDialog.RestoredRecordOwner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val modelLock get() = ModelAccess.lock
    private val app by lazy { (application as HabitsApplication).component }
    private val importPicker = HabitImport(this) { load() }.registerPicker()
    private val settings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_IMPORT_DATA) importPicker.launch(app.intentFactory.openDocument())
    }
    private val repository by lazy { RoutineRepository((app.modelFactory as SQLModelFactory).database) }
    private val pcSync by lazy { PcSync.get(this) }
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var heading: TextView
    private lateinit var summary: TextView
    private lateinit var syncLabel: TextView
    private lateinit var week: LinearLayout
    private lateinit var filters: LinearLayout
    private lateinit var listContent: LinearLayout
    private lateinit var homeViewport: FrameLayout
    private lateinit var stickyContext: FrameLayout
    private lateinit var stickyBackdrop: View
    private lateinit var weekSlot: FrameLayout
    private lateinit var weekRail: HorizontalScrollView
    private lateinit var routineContextSlot: FrameLayout
    private lateinit var routineContext: LinearLayout
    private val areaCards = mutableMapOf<String, ShowcaseAreaCard>()
    private var rows = emptyList<Row>()
    private var categories = emptyList<RoutineCategory>()
    private var selectedCategory: String? = null
    private var currentDay = getToday()
    private var pinnedDay: LocalDate? = null
    private val selectedDay get() = pinnedDay ?: currentDay
    private var busy = false
    private var syncJob: Job? = null
    private var syncRequested = false
    private var refreshJob: Job? = null
    private var appliedTheme = -1
    private var appliedPureBlack = false
    private val holders = mutableMapOf<String, RowView>()
    private data class Key(val uuid: String, val day: LocalDate)
    private data class Change(
        val value: Int,
        val notes: String? = null,
        val onSaved: (() -> Unit)? = null,
        val onFailure: (() -> Unit)? = null
    )
    private val pending = mutableMapOf<Key, Change>()
    private val saving = mutableSetOf<Key>()
    private val failures = mutableMapOf<Key, Change>()
    private var notificationRequested = false
    private var startup: LoopStartupView? = null
    private var refreshLifestyle: ((waitingForDate: Boolean) -> Unit)? = null
    private var refreshProject: ((waitingForDate: Boolean) -> Unit)? = null
    private val completionPresentations = mutableMapOf<String, () -> Unit>()
    private var projectDialog: android.app.Dialog? = null
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var healthStepsPanel: org.isoron.uhabits.health.HealthStepsPanel? = null
    private val stepsPermission = registerForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()
    ) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) healthStepsPanel?.refresh()
    }
    private val handler = Handler(Looper.getMainLooper())
    private val dayCheck = object : Runnable {
        override fun run() {
            if (refreshCurrentDay()) load()
            healthStepsPanel?.refreshIfDateChanged()
            handler.postDelayed(this, 60_000)
        }
    }
    private data class Row(
        val habit: Habit,
        val day: LocalDate,
        val category: String?,
        val value: Int,
        val count: Int,
        val completed: Boolean,
        val history: List<Int>
    )
    private fun color(attr: Int): Int {
        val value = android.util.TypedValue()
        theme.resolveAttribute(attr, value, true)
        return value.data
    }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun shape(fill: Int, radius: Int = 12) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat()
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun text(label: String, size: Float = 14f, muted: Boolean = false) = TextView(this).apply {
        text = label; textSize = size
        setTextColor(color(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(2), 0, dp(2))
        includeFontPadding = false
    }
    private fun button(label: String, filled: Boolean = false, action: () -> Unit) = MaterialButton(
        this,
        null,
        com.google.android.material.R.attr.materialButtonOutlinedStyle
    ).apply {
        text = label; textSize = 15f; LoopA.text(this, 600); isAllCaps = false; minHeight = dp(50); minimumWidth = dp(48)
        elevation = 0f; stateListAnimator = null
        insetTop = 0; insetBottom = 0; cornerRadius = dp(12); strokeWidth = 0
        setPadding(dp(12), dp(8), dp(12), dp(8))
        setTextColor(color(if (filled) R.attr.routineOnPrimary else R.attr.routineText))
        backgroundTintList = ColorStateList.valueOf(color(if (filled) R.attr.routinePrimary else R.attr.routineBackground))
        rippleColor = ColorStateList.valueOf(color(R.attr.routineOutline))
        setOnClickListener { action() }
    }
    private fun icon(kind: String, label: String, action: () -> Unit) = RoutineIcon(this, kind).apply {
        contentDescription = label; isFocusable = true; isClickable = true
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)
        setBackgroundResource(value.resourceId)
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HabitsActivityComponent::class.create(parent = app, activityContext = this).themeSwitcher.apply()
        val dark = androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground)) < 0.5
        theme.applyStyle(when {
            dark && app.preferences.isPureBlackEnabled -> R.style.ShowcaseHomeBlack
            dark -> R.style.ShowcaseHomeDark
            else -> R.style.ShowcaseHomeLight
        }, true)
        appliedTheme = app.preferences.theme; appliedPureBlack = app.preferences.isPureBlackEnabled
        refreshCurrentDay()
        pinnedDay = savedInstanceState?.takeIf { it.containsKey("day") }?.getInt("day")?.let { LocalDate(it) }
        selectedCategory = savedInstanceState?.getString("category")
        buildScreen()
        val launcher = intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && intent.data == null
        when (startupSession.enter(launcher, savedInstanceState != null, app.preferences.isFirstRun)) {
            StartupSession.Entry.INTRO -> showIntroOnFirstLaunch()
            StartupSession.Entry.HOME -> Unit
            StartupSession.Entry.LOADING -> showStartup()
        }
    }

    private fun showStartup() {
        root.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        startup = LoopStartupView(this).also {
            it.contentDescription = getString(R.string.loop_startup_skip)
            it.setOnClickListener { finishStartup(immediate = true) }
            addContentView(it, android.view.ViewGroup.LayoutParams(-1, -1))
        }
        window.statusBarColor = ContextCompat.getColor(this, R.color.loop_startup_background)
        window.navigationBarColor = window.statusBarColor
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        if (Build.VERSION.SDK_INT >= 31) {
            splashScreen.setOnExitAnimationListener { splash ->
                startup?.alignWithSplash(splash.iconView)
                splash.remove()
            }
        }
    }

    private fun showIntroOnFirstLaunch() {
        val preferences = app.preferences
        preferences.updateLastHint(-1, currentDay)
        preferences.isFirstRun = false
        startActivity(app.intentFactory.startIntroActivity(this))
    }

    override fun onResume() {
        super.onResume()
        refreshCurrentDay()
        if (appliedTheme != app.preferences.theme || appliedPureBlack != app.preferences.isPureBlackEnabled) {
            recreate(); return
        }
        load(maintenance = true)
        healthStepsPanel?.refresh()
        // Resume dispatch must advance Lifecycle before checking permission readiness.
        root.post { if (startup == null) requestNotificationPermission() }
        handler.postDelayed(dayCheck, 60_000)
    }

    private fun refreshCurrentDay(): Boolean {
        val today = computeToday(app.preferences.midnightDelayHours, 0)
        val changed = today != currentDay
        currentDay = today
        setToday(today)
        return changed
    }
    private fun requestNotificationPermission() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (Build.VERSION.SDK_INT >= 33 && !notificationRequested && app.reminderScheduler.hasHabitsWithReminders() &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationRequested = true; notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    private fun finishStartup(immediate: Boolean = false) {
        val view = startup ?: return
        view.dismiss(immediate) {
            startup = null
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            root.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            window.statusBarColor = color(R.attr.routineBackground)
            window.navigationBarColor = color(R.attr.routineSurface)
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground)) > 0.5
                isAppearanceLightNavigationBars = isAppearanceLightStatusBars
            }
            requestNotificationPermission()
        }
    }
    override fun onPause() {
        handler.removeCallbacks(dayCheck)
        healthStepsPanel?.stop()
        super.onPause()
    }
    override fun onStop() {
        super.onStop()
        finishStartup(immediate = true)
    }

    override fun onDestroy() {
        healthStepsPanel?.close()
        healthStepsPanel = null
        projectDialog?.dismiss()
        scope.cancel()
        super.onDestroy()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("category", selectedCategory)
        pinnedDay?.let { outState.putInt("day", it.daysSince2000) }
        super.onSaveInstanceState(outState)
    }

    private fun buildScreen() {
        root = column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        window.statusBarColor = color(R.attr.routineBackground)
        window.navigationBarColor = color(R.attr.routineSurface)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkHome()
            isAppearanceLightNavigationBars = !darkHome()
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(4), dp(24), dp(4))
            minimumHeight = dp(56)
        }
        heading = text("Loop", 25f).apply {
            typeface = LoopA.font(context, 700); paint.textSkewX = -0.20f
            setTextColor(if (darkHome()) color(R.attr.routinePrimary) else 0xFF274FD0.toInt())
        }
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(icon("calendar", "날짜 선택") { pickDate() }.apply { ink = color(R.attr.routinePrimary) })
        header.addView(icon("more", "루틴 관리 메뉴") { management() }.apply { ink = color(R.attr.routinePrimary) })
        root.addView(header)
        content = column().apply { setPadding(dp(24), dp(8), dp(24), dp(24)) }
        content.addView(text("오늘도 좋은 하루예요!", 25f).apply {
            LoopA.role(this, LoopA.TypeRole.DISPLAY)
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, 0)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        content.addView(text(dateLabel(selectedDay, "M월 d일 E"), 13f, true).apply {
            tag = "date"; LoopA.role(this, LoopA.TypeRole.DATE)
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, 0)
        })
        week = LinearLayout(this)
        week.tag = "a-selected-week"
        weekRail = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(week)
        }
        weekSlot = FrameLayout(this).apply { addView(weekRail, FrameLayout.LayoutParams(-1, -2)) }
        content.addView(weekSlot, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = -dp(6); rightMargin = -dp(6); topMargin = dp(16); bottomMargin = dp(16)
        })
        summary = text("루틴을 불러오는 중…", 12f, true)
        areaCards.clear()
        listOf("exercise", "life", "project").forEach { area ->
            val card = ShowcaseAreaCard(this, area)
            card.bind("루틴을 불러오는 중…", "", 0, 0, null)
            areaCards[area] = card
            content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        val banner = FrameLayout(this).apply {
            background = shape(color(R.attr.routineSurface), 16); clipToOutline = true
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        banner.addView(ImageView(this).apply {
            setImageResource(R.drawable.bg_loop_a_landscape)
            scaleType = ImageView.ScaleType.FIT_XY
            if (darkHome()) setColorFilter(0xFF77808E.toInt(), android.graphics.PorterDuff.Mode.MULTIPLY)
        }, FrameLayout.LayoutParams(-1, -1))
        content.addView(banner, LinearLayout.LayoutParams(-1, dp(96)).apply { topMargin = dp(4) })
        val checkHeading = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(18), 0, dp(4))
        }
        checkHeading.addView(text("바로 체크하기", 19f).apply {
            typeface = LoopA.font(context, 700); ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        checkHeading.addView(button("관리") { management() }.apply {
            textSize = 14f
            minHeight = dp(48); minimumHeight = dp(48)
            minWidth = dp(48); minimumWidth = dp(48); backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            setTextColor(color(R.attr.routinePrimary)); setPadding(0, 0, 0, 0)
        })
        routineContext = column().apply { tag = "a-routine-context"; setBackgroundColor(color(R.attr.routineBackground)); addView(checkHeading) }
        filters = LinearLayout(this)
        routineContext.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filters) },
            LinearLayout.LayoutParams(-1, -2))
        routineContext.addView(android.view.View(this).apply { setBackgroundColor(color(R.attr.routineOutline)) }, LinearLayout.LayoutParams(-1, dp(1)))
        routineContextSlot = FrameLayout(this).apply { addView(routineContext, FrameLayout.LayoutParams(-1, -2)) }
        content.addView(routineContextSlot)
        listContent = column(); content.addView(listContent, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        stickyBackdrop = View(this).apply { setBackgroundColor(color(R.attr.routineBackground)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        stickyContext = FrameLayout(this).apply { addView(stickyBackdrop, FrameLayout.LayoutParams(-1, 0)) }
        homeViewport = FrameLayout(this).apply {
            addView(scroll, FrameLayout.LayoutParams(-1, -1))
            addView(stickyContext, FrameLayout.LayoutParams(-1, -1))
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> updateStickyContext() }
        homeViewport.viewTreeObserver.addOnGlobalLayoutListener { updateStickyContext() }
        root.addView(homeViewport, LinearLayout.LayoutParams(-1, 0, 1f))
        val connection = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(24), 0, dp(24), 0)
            minimumHeight = dp(48); isFocusable = true; isClickable = true
            setOnClickListener { startActivity(Intent(this@TodayActivity, PcConnectionActivity::class.java)) }
        }
        syncLabel = text("PC 연결", 12f, true).apply { gravity = Gravity.CENTER_VERTICAL; minHeight = dp(48) }
        connection.addView(ShowcaseNavIcon(this, "pc", color(R.attr.routineMuted)), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(8) })
        connection.addView(syncLabel, LinearLayout.LayoutParams(0, -2, 1f))
        connection.addView(ShowcaseNavIcon(this, "next", color(R.attr.routineMuted)), LinearLayout.LayoutParams(dp(18), dp(18)))
        LoopA.rules(connection, color(R.attr.routineOutline), bottom = true)
        root.addView(connection)
        val nav = LinearLayout(this).apply {
            setBackgroundColor(color(R.attr.routineSurface)); setPadding(0, dp(8), 0, dp(8))
            minimumHeight = dp(66)
        }
        listOf(
            "오늘" to {
                selectedCategory = null; selectDay(currentDay); updateFilters(); reconcile()
                scroll.smoothScrollTo(0, 0)
            },
            "기록" to { startActivity(Intent(this, ReportActivity::class.java).putExtra("day", selectedDay.daysSince2000)) },
            "설정" to { management() }
        ).forEachIndexed { index, (label, action) ->
            val active = index == 0
            val ink = color(if (active) R.attr.routinePrimary else R.attr.routineMuted)
            nav.addView(column().apply {
                gravity = Gravity.CENTER; minimumHeight = dp(48)
                isClickable = true; isFocusable = true; isSelected = active
                contentDescription = "$label${if (active) ", 선택됨" else ""}"
                val selectable = android.util.TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)
                setBackgroundResource(selectable.resourceId)
                addView(ShowcaseNavIcon(this@TodayActivity, listOf("home", "records", "settings")[index], ink), LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(text(label, 12f).apply { gravity = Gravity.CENTER; setTextColor(ink); setPadding(0, dp(4), 0, 0) })
                setOnClickListener { action() }
                ViewCompat.setStateDescription(this, if (active) "선택됨" else "")
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav)
        LoopA.typography(root)
        heading.typeface = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.loop_a_wordmark)
        heading.paint.textSkewX = -0.20f
        setContentView(root)
        org.isoron.uhabits.activities.common.views.LoopMotionInsets.install(root)
    }

    /** Reuse the live controls at A's scrolled positions; slots keep content offsets stable. */
    private fun updateStickyContext() {
        if (weekSlot.width == 0 || routineContextSlot.width == 0 || weekRail.height == 0 || routineContext.height == 0) return
        val weekTop = dp(12)
        val contextTop = dp(62) + (weekRail.height - dp(56)).coerceAtLeast(0)
        val listMinimum = (homeViewport.height - contextTop - routineContext.height - content.paddingBottom).coerceAtLeast(0)
        if (listContent.minimumHeight != listMinimum) listContent.minimumHeight = listMinimum
        val pinWeek = weekSlot.top - scroll.scrollY <= weekTop
        if (pinWeek && weekRail.parent === weekSlot) {
            weekSlot.minimumHeight = weekRail.height
            weekSlot.removeView(weekRail)
            weekRail.setBackgroundColor(color(R.attr.routineBackground))
            stickyContext.addView(weekRail, FrameLayout.LayoutParams(-1, -2).apply { leftMargin = dp(18); rightMargin = dp(18); topMargin = weekTop })
        } else if (!pinWeek && weekRail.parent === stickyContext) {
            stickyContext.removeView(weekRail); weekSlot.addView(weekRail, FrameLayout.LayoutParams(-1, -2)); weekSlot.minimumHeight = 0
        }
        val pinContext = routineContextSlot.top - scroll.scrollY <= contextTop
        val backdropHeight = when { pinContext -> contextTop + routineContext.height; pinWeek -> weekTop + weekRail.height; else -> 0 }
        if (stickyBackdrop.layoutParams.height != backdropHeight) stickyBackdrop.layoutParams = FrameLayout.LayoutParams(-1, backdropHeight)
        if (pinContext && routineContext.parent === routineContextSlot) {
            routineContextSlot.minimumHeight = routineContext.height
            routineContextSlot.removeView(routineContext)
            stickyContext.addView(routineContext, FrameLayout.LayoutParams(-1, -2).apply { leftMargin = dp(24); rightMargin = dp(24); topMargin = contextTop })
            if (weekRail.parent === stickyContext) weekRail.bringToFront()
        } else if (!pinContext && routineContext.parent === stickyContext) {
            stickyContext.removeView(routineContext); routineContextSlot.addView(routineContext, FrameLayout.LayoutParams(-1, -2)); routineContextSlot.minimumHeight = 0
        }
    }

    private fun dateLabel(day: LocalDate, pattern: String = "M월 d일 EEEE") =
        SimpleDateFormat(pattern, Locale.KOREAN).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(day.unixTime))

    private fun selectDay(day: LocalDate) {
        val previous = selectedDay
        pinnedDay = day.takeUnless { it == currentDay }
        if (previous != selectedDay) load()
    }
    private fun pickDate() {
        org.isoron.uhabits.activities.common.views.LoopADatePickerDialog(
            this, org.isoron.uhabits.activities.common.views.LoopAPopup.theme(this),
            { _, y, m, d -> selectDay(LocalDate(y, m + 1, d)) },
            selectedDay.year,
            selectedDay.month - 1,
            selectedDay.day
        ).apply { org.isoron.uhabits.activities.common.views.LoopAPopup.install(this) }.show()
    }
    private fun updateHeader() {
        heading.text = "Loop"
        heading.contentDescription = dateLabel(selectedDay)
        root.findViewWithTag<TextView>("date").text = dateLabel(selectedDay, "M월 d일 E")
        val daily = rows.filter { it.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY }
        val done = daily.count { displayCompleted(it) }
        val workouts = rows.filter { RoutineRepository.workoutDay(it.habit.uuid) != null }
        val scheduled = workouts.filter { RoutineRepository.isWorkoutDue(it.habit.uuid, selectedDay) }
        summary.text = if (selectedDay.isNewerThan(currentDay)) {
            "예정된 날짜 · 기록은 당일부터"
        } else if (workouts.isNotEmpty()) {
            if (scheduled.isEmpty()) "회복일 · 수·금·일은 휴식" else "예정 운동 ${scheduled.count { displayCompleted(it) }}/${scheduled.size} 완료"
        } else {
            "${if (daily.size != rows.size) "매일 루틴" else if (selectedDay == currentDay) "오늘" else dateLabel(selectedDay, "M/d")} $done/${daily.size} 완료"
        }
        syncLabel.text = when {
            !pcSync.isConfigured -> "PC 연결 안 됨"
            saving.isNotEmpty() -> "앱에 저장 중"
            pcSync.status.contains("확인 필요") -> "PC 확인 필요"
            pcSync.status.contains("대기") -> "PC 전송 대기"
            pcSync.status.contains("충돌") -> "PC 충돌 확인"
            else -> pcSync.status
        }
        syncLabel.contentDescription = "${pcSync.status}, PC 연결 설정 열기"
        updateAreaCards()
        week.removeAllViews()
        val first = selectedDay.startOfWeek(DayOfWeek.MONDAY)
        val availableWeekWidth = resources.displayMetrics.widthPixels - dp(36) - dp(1) * 6
        repeat(7) { offset ->
            val day = first.plus(offset)
            week.addView(
                button("${dateLabel(day, "E")}\n${day.day}", day == selectedDay) { selectDay(day) }.apply {
                    setPadding(0, dp(6), 0, dp(6)); textSize = 16f; cornerRadius = dp(10); LoopA.text(this)
                    val label = android.text.SpannableString(text)
                    val split = label.indexOf('\n')
                    label.setSpan(android.text.style.RelativeSizeSpan(0.75f), 0, split, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    label.setSpan(android.text.style.ForegroundColorSpan(color(if (day == selectedDay) R.attr.routineOnPrimary else R.attr.routineMuted)), 0, split, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text = label
                    if (day != selectedDay && offset < 6) LoopA.rules(this, color(R.attr.routineOutline), end = true)
                    backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
                    setTextColor(color(if (day == selectedDay) R.attr.routineOnPrimary else R.attr.routineText))
                    isSelected = day == selectedDay
                    tag = day.daysSince2000
                    contentDescription = "${dateLabel(day)}${if (day == selectedDay) ", 선택됨" else ""}${if (day > currentDay) ", 미래" else ""}"
                },
                LinearLayout.LayoutParams(maxOf(dp(48), availableWeekWidth * (offset + 1) / 7 - availableWeekWidth * offset / 7), dp((56 * resources.configuration.fontScale.coerceAtLeast(1f)).toInt())).apply {
                    if (offset < 6) marginEnd = dp(1)
                }
            )
        }
        (0 until week.childCount).map { week.getChildAt(it) }.firstOrNull { it.isSelected }?.let {
            org.isoron.uhabits.activities.common.views.LoopMotion.indicator(week,it,color(R.attr.routinePrimary),10)
        }
    }
    private fun updateFilters() {
        if (::listContent.isInitialized) org.isoron.uhabits.activities.common.views.LoopMotion.contentChanged(listContent, selectedCategory ?: "all")
        filters.removeAllViews()
        (listOf(RoutineCategory("all", "전체")) + categories + listOf(RoutineCategory("lifestyle", "생활 전체"), RoutineCategory("none", "미분류"))).forEach { category ->
            val active = (selectedCategory ?: "all") == category.id
            val tab = FrameLayout(this)
            tab.addView(button(category.name) {
                selectedCategory = category.id.takeUnless { it == "all" }; updateFilters(); reconcile(); org.isoron.uhabits.activities.common.views.LoopMotion.contentChanged(listContent, selectedCategory ?: "all")
            }.apply {
                isSelected = active; textSize = 14f; minHeight = dp(48); minWidth = dp(48); minimumWidth = dp(48)
                setPadding(0, 0, 0, 0); LoopA.text(this, if (active) 600 else 400)
                setTextColor(color(if (active) R.attr.routinePrimary else R.attr.routineMuted))
                backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
                contentDescription = "${category.name} 분류${if (active) ", 선택됨" else ""}"
            }, FrameLayout.LayoutParams(-2, dp(48)))
            filters.addView(tab, LinearLayout.LayoutParams(-2, dp(48)).apply { marginEnd = dp(20) })
            if (active) org.isoron.uhabits.activities.common.views.LoopMotion.indicator(filters,tab,color(R.attr.routinePrimary))
        }
    }
    private fun darkHome() = androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground)) < 0.5

    private fun updateAreaCards() {
        fun reveal(category: String) {
            selectedCategory = category
            updateFilters(); reconcile()
            scroll.post { scroll.smoothScrollTo(0, (routineContextSlot.top - dp(62)).coerceAtLeast(0)) }
        }
        val exercise = rows.filter { it.category == "exercise" }
        val planned = exercise.filter {
            RoutineRepository.isWorkoutDue(it.habit.uuid, selectedDay) ||
                (RoutineRepository.workoutDay(it.habit.uuid) == null && it.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY)
        }
        val exerciseDone = planned.count { displayCompleted(it) }
        val dayName = if (selectedDay == currentDay) "오늘" else "선택일"
        areaCards["exercise"]?.bind(
            if (exercise.isEmpty()) "나의 운동 루틴" else "등록된 운동 ${exercise.size}개",
            when {
                selectedDay > currentDay -> "예정된 날짜 · 기록 전"
                exercise.isEmpty() -> "아직 등록된 루틴이 없어요"
                planned.isEmpty() -> "$dayName 예정 없음 · 보충 기록 가능"
                else -> "$dayName 예정 $exerciseDone / ${planned.size} 완료"
            }, exerciseDone, planned.size
        ) {
            val programs = exercise.filter { RoutineDescription.parse(it.habit.description).exercises.isNotEmpty() }
            val scheduled = programs.filter { RoutineRepository.isWorkoutDue(it.habit.uuid, selectedDay) }
            when {
                scheduled.size == 1 -> showDetails(scheduled.single())
                programs.isNotEmpty() -> sheet("운동 선택", "선택한 날짜에 기록할 운동을 골라 주세요.", programs.map { program -> program.habit.name to { showDetails(program) } })
                else -> reveal("exercise")
            }
        }
        for ((area, group, category) in listOf(
            Triple("life", rows.filter { it.category in listOf("nutrition", "life") }, "lifestyle"),
            Triple("project", rows.filter { it.category == "project" }, "project")
        )) {
            val daily = group.filter { it.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY && (area != "project" || !it.habit.isNumerical) }
            val done = daily.count { displayCompleted(it) }
            areaCards[area]?.bind(
                if (area == "life") "식단과 일상의 작은 습관" else "집중해서 쌓는 나의 목표",
                when {
                    area == "project" && group.isEmpty() -> "첫 매일 작업을 추가해 보세요"
                    group.isEmpty() -> "아직 등록된 루틴이 없어요"
                    selectedDay > currentDay -> "예정된 날짜 · 기록 전"
                    area == "project" -> "매일 작업 $done / ${daily.size} 완료 · 집중 시간 기록"
                    daily.isEmpty() -> "주기 목표 ${group.size}개 · 상세에서 확인"
                    else -> "매일 $done / ${daily.size} 완료${if (daily.size < group.size) " · 주기 목표 별도" else ""}"
                }, done, daily.size,
                ({ if (area == "life") showLifestyle() else showProject() })
            )
        }
    }
    private fun readRows(day: LocalDate): List<Row> = app.habitList.filter { !it.isArchived }.map { habit ->
        val history = (6 downTo 0).map { offset ->
            val date = day.minus(offset)
            when {
                date > currentDay -> FUTURE
                habit.isNumerical -> {
                    val entry = habit.originalEntries.get(date)
                    if (entry.value == Entry.UNKNOWN || entry.value == Entry.SKIP) {
                        entry.value
                    } else if (habit.isCompletedOn(date)) Entry.YES_MANUAL else Entry.NO
                }
                else -> {
                    val original = habit.originalEntries.get(date).value
                    if (original == Entry.UNKNOWN && habit.computedEntries.get(date).value == Entry.YES_AUTO) Entry.YES_AUTO else original
                }
            }
        }
        Row(
            habit,
            day,
            repository.categoryFor(habit.uuid!!),
            habit.originalEntries.get(day).value,
            habit.originalEntries.getKnown().count { it.value == Entry.YES_MANUAL && it.date >= day.minus(habit.frequency.denominator - 1) && it.date <= day },
            habit.isCompletedOn(day),
            history
        )
    }
    /**
     * Receive PC-created program UUIDs before seeding locally, so the first installation cannot race with the
     * same program added on the PC. A failed or stopped sync defers the upgrade to a later visit.
     */
    private suspend fun workoutUpgradeReady(): Boolean {
        if (!repository.needsWorkoutUpgrade()) return false
        if (!pcSync.isConfigured) return true
        return try { pcSync.synchronize(); true } catch (e: CancellationException) { throw e } catch (e: Exception) {
            android.util.Log.i("TodayActivity", "Workout upgrade awaits PC sync: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun load(maintenance: Boolean = false) {
        refreshJob?.cancel()
        val day = selectedDay
        rebindStaleRows(holders.values)
        if (rows.any { it.day != day }) {
            refreshLifestyle?.invoke(true)
            refreshProject?.invoke(true)
        }
        refreshJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    // Synced before taking the model lock: the sync takes it itself, only around model access.
                    val upgradeReady = maintenance && workoutUpgradeReady()
                    modelLock.withLock {
                        if (maintenance) {
                            if (upgradeReady && repository.needsWorkoutUpgrade()) {
                                try {
                                    repository.upgradeWorkoutProgram(app.modelFactory, app.habitList)
                                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                                    android.util.Log.i("TodayActivity", "Workout upgrade deferred: ${e.javaClass.simpleName}")
                                }
                            }
                            app.reminderScheduler.scheduleAll()
                            try { AutoBackup(this@TodayActivity).run() } catch (e: Exception) { android.util.Log.e("TodayActivity", "Automatic backup failed", e) }
                        }
                        repository.categories() to readRows(day)
                    }
                }
                if (day != selectedDay) return@launch
                categories = result.first; rows = result.second
                updateFilters(); reconcile(); updateHeader()
                finishStartup()
                if (maintenance) schedulePcSync()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                finishStartup()
                Snackbar.make(root, "루틴을 불러오지 못했어요.", Snackbar.LENGTH_INDEFINITE).setAction("재시도") { load() }.show()
            }
        }
    }
    private fun rebindStaleRows(visibleRows: Collection<RowView>) {
        visibleRows.forEach { holder ->
            if (holder.row.day != selectedDay) holder.bind(holder.row)
        }
    }

    private fun key(row: Row) = Key(row.habit.uuid!!, row.day)
    private fun displayValue(row: Row) = pending[key(row)]?.value ?: row.value
    private fun displayCompleted(row: Row) = if (row.habit.isNumerical) row.completed && row.value >= 0 && row.value != Entry.SKIP else displayValue(row) == Entry.YES_MANUAL
    private fun stateLabel(value: Int) = when (value) {
        Entry.YES_MANUAL -> "완료"
        Entry.NO -> "미완료"
        Entry.SKIP -> "건너뜀"
        Entry.YES_AUTO -> "예정 없음"
        FUTURE -> "미래"
        else -> "미기록"
    }
    private fun reconcile() {
        val visible = rows.filter { selectedCategory == null || it.category == selectedCategory || (selectedCategory == "none" && it.category == null) || (selectedCategory == "lifestyle" && it.category in listOf("nutrition", "life")) }
        val ids = visible.map { it.habit.uuid!! }
        // Reuse the same row and check views on every write, preserving focus and scroll.
        if (holders.keys.toList() != ids || listContent.childCount == 0) {
            listContent.removeAllViews(); holders.clear()
            if (visible.isEmpty()) {
                listContent.addView(text(if (rows.isEmpty()) "작은 실천부터 시작해요" else "이 분류는 아직 비어 있어요", 20f).apply { setPadding(dp(8), dp(32), 0, dp(12)) })
                listContent.addView(text(if (rows.isEmpty()) "나에게 맞는 루틴을 추가하고, 하루의 기록을 쌓아 보세요." else "다른 분류를 선택하거나 루틴의 분류를 바꿔 보세요.", 15f, true))
                listContent.addView(
                    button(if (rows.isEmpty()) "기본 루틴 추가" else "전체 보기", true) {
                        if (rows.isEmpty()) confirmTemplate() else { selectedCategory = null; updateFilters(); reconcile() }
                    }
                )
            }
            visible.forEach { row ->
                val holder = RowView(row, homePresentation = true); holders[row.habit.uuid!!] = holder
                listContent.addView(holder.container, LinearLayout.LayoutParams(-1, -2))
            }
            if (visible.isNotEmpty() && rows.size <= 8) listContent.addView(text("작은 격자는 선택한 날까지 최근 7일 · 상세에서 범례 보기", 12f, true).apply { setPadding(dp(8), dp(12), dp(8), 0) })
        }
        LoopA.typography(listContent)
        visible.forEach { holders[it.habit.uuid!!]?.bind(it) }
        refreshLifestyle?.invoke(false)
        refreshProject?.invoke(false)
    }

    private fun prepareDashboardWindow(dialog: androidx.appcompat.app.AppCompatDialog, panel: LinearLayout) {
        dialog.setOnShowListener {
            dialog.window?.let { window ->
                window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.attr.routineBackground)))
                window.statusBarColor = color(R.attr.routineBackground)
                window.navigationBarColor = color(R.attr.routineBackground)
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
                androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(panel) { view, insets ->
                    val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.ime())
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                    insets
                }
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkHome(); isAppearanceLightNavigationBars = !darkHome()
                }
                org.isoron.uhabits.activities.common.views.LoopMotionInsets.install(panel)
                androidx.core.view.ViewCompat.requestApplyInsets(panel)
            }
        }
    }

    private fun showLifestyle() {
        val day = selectedDay
        val context = android.view.ContextThemeWrapper(this,
            if (darkHome()) R.style.ShowcaseLifestyleDark else R.style.ShowcaseLifestyleLight)
        val dialog = org.isoron.uhabits.activities.common.views.LoopMotionDialog(this, R.style.ShowcaseFullScreen)
        val panel = column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0); minimumHeight = dp(56)
        }
        header.addView(icon("back", "생활 관리 닫기") { dialog.dismiss() })
        header.addView(text("생활 관리", 18f).apply {
            gravity = Gravity.CENTER; LoopA.role(this, LoopA.TypeRole.TITLE)
            contentDescription = "생활 관리, ${dateLabel(day)}"
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(text(dateLabel(day, "M/d"), 12f, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(48), -2))
        panel.addView(header)
        val dashboard = LifestyleDashboardView(context) {
            startActivity(Intent(this, org.isoron.uhabits.meals.MealActivity::class.java).putExtra("date", dateLabel(day, "yyyy-MM-dd")))
        }
        val steps = org.isoron.uhabits.health.HealthStepsPanel(context) {
            stepsPermission.launch(org.isoron.uhabits.health.HealthConnectStepsGateway.READ_PERMISSIONS)
        }
        healthStepsPanel = steps
        dashboard.healthStepsSlot.addView(steps)
        val listHolders = mutableMapOf<String, RowView>()
        val manage = { startActivity(Intent(this, ListHabitsActivity::class.java)) }
        fun value(row: Row?, date: LocalDate): Double? {
            if (row == null || date > currentDay) return null
            val v = if (date == selectedDay) displayValue(row) else row.habit.originalEntries.get(date).value
            return if (v < 0 || v == Entry.SKIP || v == Entry.UNKNOWN) null else v / 1000.0
        }
        fun metric(row: Row?): LifestyleDashboardView.Metric? = row?.let {
            LifestyleDashboardView.Metric(it.habit.name, value(it, day), it.habit.unit,
                it.habit.targetValue.takeIf { goal -> goal > 0 && it.habit.targetType == org.isoron.uhabits.core.models.NumericalHabitType.AT_LEAST },
                if (day <= currentDay) ({ editNumber(it.habit, day) }) else null)
        }
        completionPresentations["life"] = { dashboard.celebrate() }
        refreshLifestyle = { waitingForDate ->
            if (waitingForDate) {
                rebindStaleRows(listHolders.values)
            } else if (selectedDay != day) dialog.dismiss() else {
                val group = rows.filter { it.category == "nutrition" || it.category == "life" }
                val food = group.filter { it.category == "nutrition" }
                val daily = food.filter { it.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY }
                val metricRows = group + rows.filter { it.category != "nutrition" && it.category != "life" }
                val walk = metricRows.firstOrNull { it.habit.isNumerical && it.habit.unit.lowercase(Locale.ROOT) in listOf("걸음", "보", "steps") }
                val weight = metricRows.firstOrNull { it.habit.isNumerical && it.habit.name.contains("체중") && it.habit.unit.lowercase(Locale.ROOT) == "kg" }
                val sleep = metricRows.firstOrNull { it.habit.isNumerical && it.habit.name.contains("수면") }
                val description = when {
                    food.isEmpty() -> "사진으로 첫 식사를 기록해 보세요."
                    daily.isEmpty() -> "주기 목표 ${food.size}개 · 아래 루틴에서 확인해요."
                    else -> "매일 루틴 ${daily.count { displayCompleted(it) }} / ${daily.size} 완료${if (food.size > daily.size) " · 주기 목표 별도" else ""}"
                }
                val dates = (6 downTo 0).map { day.minus(it) }
                dashboard.bind(description, metric(walk), metric(weight), metric(sleep), dates.map { value(walk, it) },
                    dates.map { dateLabel(it, "d\nE") to dateLabel(it) }, manage)
                if (listHolders.keys.toList() != group.map { it.habit.uuid!! } || dashboard.routines.childCount == 0) {
                    dashboard.routines.removeAllViews(); listHolders.clear()
                    if (group.isEmpty()) {
                        dashboard.routines.addView(text("식단·생활 루틴을 등록하면 여기서 바로 체크할 수 있어요.", 14f, true))
                        dashboard.routines.addView(button("루틴 관리", action = manage))
                    }
                    group.forEach { row ->
                        val holder = RowView(row, context, homePresentation = true)
                        listHolders[row.habit.uuid!!] = holder
                        dashboard.routines.addView(holder.container, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
                    }
                }
                LoopA.typography(dashboard.routines)
                group.forEach { listHolders[it.habit.uuid!!]?.bind(it) }
            }
        }
        panel.addView(NestedScrollView(this).apply { isFillViewport = true; addView(dashboard) }, LinearLayout.LayoutParams(-1, 0, 1f))
        LoopA.typography(panel)
        dialog.setContentView(panel)
        dialog.setOnDismissListener {
            steps.close()
            if (healthStepsPanel === steps) healthStepsPanel = null
            refreshLifestyle = null
            completionPresentations.remove("life")
        }
        prepareDashboardWindow(dialog, panel)
        refreshLifestyle?.invoke(false)
        dialog.show()
        steps.refresh()
    }

    private fun showProject() {
        val day = selectedDay
        val context = android.view.ContextThemeWrapper(this,
            if (darkHome()) R.style.ShowcaseProjectDark else R.style.ShowcaseProjectLight)
        org.isoron.uhabits.activities.common.views.LoopMotion.dismissImmediately(projectDialog)
        val dialog = org.isoron.uhabits.activities.common.views.LoopMotionDialog(this, R.style.ShowcaseFullScreen).also { projectDialog = it }
        val panel = column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0); minimumHeight = dp(56)
        }
        header.addView(icon("back", "프로젝트 닫기") { dialog.dismiss() })
        header.addView(text("프로젝트", 18f).apply {
            gravity = Gravity.CENTER; LoopA.role(this, LoopA.TypeRole.TITLE)
            contentDescription = "프로젝트, ${dateLabel(day)}"
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(text(dateLabel(day, "M/d"), 12f, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(48), -2))
        panel.addView(header)
        val dashboard = ProjectDashboardView(context, { createProjectRoutine(false) }, {
            val available = rows.filter { it.category != "project" }
            sheet("기존 루틴 연결", "선택한 루틴의 분류를 프로젝트로 변경해요. 기존 기록과 주기는 유지돼요.",
                available.map { row -> row.habit.name to { work { repository.ensureProjectCategory(); repository.assign(row.habit.uuid!!, "project") } } })
        })
        completionPresentations["project"] = { dashboard.celebrate() }
        val listHolders = mutableMapOf<String, RowView>()
        var tasksBound = false
        refreshProject = { waitingForDate ->
            if (waitingForDate) {
                rebindStaleRows(listHolders.values)
            } else if (selectedDay != day) dialog.dismiss() else {
                val group = rows.filter { it.category == "project" }
                val focus = group.firstOrNull { it.habit.isNumerical && it.habit.name.contains("집중") && it.habit.unit == "분" }
                val tasks = group.filter { it != focus }
                val daily = tasks.filter { !it.habit.isNumerical && it.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY }
                fun minutes(date: LocalDate): Double? {
                    if (focus == null || date > currentDay) return null
                    val value = if (date == day) displayValue(focus) else focus.habit.originalEntries.get(date).value
                    return if (value < 0 || value == Entry.SKIP || value == Entry.UNKNOWN) null else value / 1000.0
                }
                fun number(value: Double) = java.text.NumberFormat.getNumberInstance(Locale.KOREAN).apply { maximumFractionDigits = 1 }.format(value)
                val recent = (6 downTo 0).map { offset ->
                    val date = day.minus(offset)
                    dateLabel(date, "M/d") to minutes(date)
                }
                dashboard.bind(daily.count { displayCompleted(it) }, daily.size,
                    minutes(day)?.let { "${number(it)} 분" },
                    focus?.let { "${it.habit.name} · 하루 목표 ${number(it.habit.targetValue)}분" }
                        ?: "목표를 정하고 집중한 시간을 남겨요.",
                    recent, focus != null, day <= currentDay, tasks.isNotEmpty(),
                    { if (focus == null) createProjectRoutine(true) else editProjectFocus(focus.habit, day) })
                val ids = tasks.map { it.habit.uuid!! }.toSet()
                val positions = listHolders.values.associate { it.container as View to (it.container.top + it.container.translationY) }
                listHolders.keys.filter { it !in ids }.forEach { id ->
                    listHolders.remove(id)?.let { holder ->
                        org.isoron.uhabits.activities.common.views.LoopMotion.removeRow(holder.container)
                    }
                }
                dashboard.tasks.findViewWithTag<View>("project-empty")?.let { dashboard.tasks.removeView(it) }
                if (tasks.isEmpty()) dashboard.tasks.addView(text("첫 작업을 추가해 보세요.", 14f, true).apply { tag = "project-empty" })
                tasks.forEachIndexed { index, row ->
                    val id = row.habit.uuid!!
                    val existing = listHolders[id]
                    val holder = existing ?: RowView(row, context, homePresentation = true).also { listHolders[id] = it }
                    if (dashboard.tasks.indexOfChild(holder.container) != index) {
                        (holder.container.parent as? android.view.ViewGroup)?.removeView(holder.container)
                        dashboard.tasks.addView(holder.container, index, LinearLayout.LayoutParams(-1, -2))
                    }
                    if (existing == null && tasksBound) org.isoron.uhabits.activities.common.views.LoopMotion.enterRow(holder.container)
                }
                LoopA.typography(dashboard.tasks)
                tasks.forEach { listHolders[it.habit.uuid!!]?.bind(it) }
                org.isoron.uhabits.activities.common.views.LoopMotion.moveRows(dashboard.tasks, positions)
                tasksBound = true
            }
        }
        panel.addView(NestedScrollView(this).apply { isFillViewport = true; addView(dashboard) }, LinearLayout.LayoutParams(-1, 0, 1f))
        LoopA.typography(panel)
        dialog.setContentView(panel)
        dialog.setOnDismissListener { refreshProject = null; projectDialog = null; completionPresentations.remove("project") }
        prepareDashboardWindow(dialog, panel)
        refreshProject?.invoke(false)
        dialog.show()
    }

    private fun editProjectFocus(habit: Habit, day: LocalDate) {
        editNumber(habit, day)
    }

    private fun formContext(category: String?): android.content.Context {
        val dark = darkHome()
        val base = when {
            dark && app.preferences.isPureBlackEnabled -> R.style.LoopAScreenBlack
            dark -> R.style.LoopAScreenDark
            else -> R.style.LoopAScreenLight
        }
        return android.view.ContextThemeWrapper(this, base).apply {
            val area = when (category) {
                "project" -> if (dark) R.style.ShowcaseProjectDark else R.style.ShowcaseProjectLight
                "nutrition", "life" -> if (dark) R.style.ShowcaseLifestyleDark else R.style.ShowcaseLifestyleLight
                "exercise" -> if (dark) R.style.ShowcaseWorkoutDark else R.style.ShowcaseWorkoutLight
                else -> null
            }
            area?.let { theme.applyStyle(it, true) }
            theme.applyStyle(if (dark) R.style.LoopAPopupDark else R.style.LoopAPopupLight, true)
        }
    }

    private fun createProjectRoutine(focus: Boolean) {
        val form = formContext("project")
        val fields = LinearLayout(form).apply {
            orientation = LinearLayout.VERTICAL; tag = "project-task-fields"
            setPadding(0, dp(26), 0, 0)
        }
        val name = EditText(form).apply {
            hint = if (focus) "하루 집중 목표(분)" else "작업 이름"
            contentDescription = hint
            inputType = if (focus) android.text.InputType.TYPE_CLASS_NUMBER else android.text.InputType.TYPE_CLASS_TEXT
            minHeight = dp(48); setSingleLine()
        }
        val notes = EditText(form).apply { hint = "설명 (선택)"; contentDescription = hint; minHeight = dp(48) }
        fields.addView(text(if (focus) "실제로 집중한 시간을 분 단위로 직접 기록해요." else "매일 반복하는 작업이에요. 완료와 메모는 날짜별로 저장돼요.", 14f, true))
        fields.addView(org.isoron.uhabits.activities.common.views.LoopAPopup.field(name, name.contentDescription.toString())); if (!focus) fields.addView(org.isoron.uhabits.activities.common.views.LoopAPopup.field(notes, notes.contentDescription.toString(), true))
        val dialog = LoopAAlertDialogBuilder(form).setTitle(if (focus) "집중 루틴 추가" else "매일 작업 추가")
            .setView(ScrollView(form).apply { addView(fields) }).setNegativeButton("취소", null).setPositiveButton("추가", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = name.text.toString().trim()
                val goal = value.toDoubleOrNull()
                val noteValue = notes.text.toString().trim()
                if (value.isEmpty() || (focus && (goal == null || goal < 1 || goal > 1440))) {
                    LoopA.fieldError(name, if (focus) "1~1440분 사이의 목표를 입력해 주세요" else "작업 이름을 입력해 주세요")
                } else if (!busy) {
                    busy = true
                    dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).isEnabled = false
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { modelLock.withLock {
                                repository.ensureProjectCategory()
                                val habit = app.modelFactory.buildHabit().apply {
                                    this.name = if (focus) "집중 시간" else value
                                    description = noteValue
                                    frequency = org.isoron.uhabits.core.models.Frequency.DAILY
                                    color = org.isoron.uhabits.core.models.PaletteColor(7)
                                    if (focus) { type = org.isoron.uhabits.core.models.HabitType.NUMERICAL; unit = "분"; targetValue = goal!! }
                                }
                                app.habitList.add(habit)
                                try { repository.assign(habit.uuid!!, "project"); habit.recompute() }
                                catch (error: Exception) { app.habitList.remove(habit); throw error }
                            } }
                            load(); schedulePcSync(); dialog.dismiss()
                        } catch (error: CancellationException) { throw error }
                        catch (error: Exception) { name.error = "저장하지 못했어요. 입력 내용을 확인하고 다시 시도해 주세요." }
                        finally { busy = false; dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).isEnabled = true }
                    }
                }
            }
        }
        dialog.show()
    }

    private inner class RowView(initial: Row, private val rowContext: android.content.Context = this@TodayActivity, private val homePresentation: Boolean = false) {
        var row = initial
        val container = LinearLayout(this@TodayActivity).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(if (homePresentation) 0 else 4), dp(if (homePresentation) 14 else 10), dp(if (homePresentation) 0 else 4), dp(if (homePresentation) 14 else 10)) }
        val check = RoutineIcon(rowContext, "check").apply {
            isClickable = true; isFocusable = true
            setOnClickListener {
                // A date change can leave the previous row visible until its replacement loads.
                val day = row.day
                if (day != selectedDay || day > currentDay) return@setOnClickListener
                if (row.habit.isNumerical) {
                    editNumber(row.habit, day)
                } else {
                    val value = if (displayValue(row) == Entry.YES_MANUAL) Entry.UNKNOWN else Entry.YES_MANUAL
                    saveEntry(row.habit, value, day = day)
                }
            }
            setOnLongClickListener {
                if (row.day != selectedDay) return@setOnLongClickListener false
                rowMenu(row)
                true
            }
        }
        val menu = icon("more", "${initial.habit.name}, 기록과 분류 메뉴") {
            if (row.day == selectedDay) rowMenu(row)
        }
        val title = text(initial.habit.name, 16f).apply { setTypeface(typeface, Typeface.BOLD) }
        val metadata = text("", 12f, true)
        val history = RoutineHistory(rowContext)
        val details = column().apply {
            minimumHeight = dp(48); gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(if (homePresentation) 2 else 10), dp(2), dp(4), dp(2)); isClickable = true; isFocusable = true
            addView(title); addView(metadata)
            if (rows.size <= 8) addView(history, LinearLayout.LayoutParams(-1, dp(16)))
            setOnClickListener { if (row.day == selectedDay) showDetails(row) }
        }
        init {
            if (homePresentation) {
                LoopA.text(title, 600); LoopA.text(metadata)
                LoopA.rules(container, color(R.attr.routineOutline), bottom = true)
            }
            container.addView(check, LinearLayout.LayoutParams(dp(48), dp(56)))
            container.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            container.addView(menu)
        }
        fun bind(next: Row) {
            row = next
            val previousDescription = check.contentDescription
            val value = displayValue(row)
            val complete = displayCompleted(row)
            val waitingForDate = row.day != selectedDay
            val status = when {
                waitingForDate -> "기록 불러오는 중"
                selectedDay > currentDay -> "미래 · 기록 전"
                row.habit.isNumerical -> if (value == Entry.UNKNOWN) "미기록" else if (value == Entry.SKIP) "건너뜀" else "${value / 1000.0} / ${row.habit.targetValue} ${row.habit.unit}${if (complete) " · 달성" else ""}"
                else -> stateLabel(value)
            }
            check.value = if (row.habit.isNumerical && value >= 0 && value != Entry.SKIP) { if (complete) Entry.YES_MANUAL else Entry.NO } else value
            check.kind = if (row.habit.isNumerical) "number" else "check"
            check.isEnabled = !waitingForDate && row.day <= currentDay
            check.alpha = if (waitingForDate) 0.5f else 1f
            if (waitingForDate) {
                check.cancelPendingInputEvents()
                check.cancelLongPress()
                check.isPressed = false
            }
            details.isEnabled = !waitingForDate
            menu.isEnabled = !waitingForDate
            val action = when {
                waitingForDate -> ""
                row.habit.isNumerical -> ", 수치 입력"
                complete -> ", 누르면 취소"
                else -> ", 누르면 완료"
            }
            val savingLabel = if (!waitingForDate && key(row) in saving) ", 저장 중" else ""
            check.contentDescription = "${row.habit.name}, ${if (selectedDay == currentDay) "오늘" else dateLabel(selectedDay)} $status$action$savingLabel"
            ViewCompat.setStateDescription(check, "$status$savingLabel")
            check.invalidate()
            title.text = row.habit.name
            val group = categories.firstOrNull { it.id == row.category }?.name ?: "미분류"
            val plannedDay = RoutineRepository.workoutDay(row.habit.uuid)
            val schedule = if (plannedDay == null) "" else if (RoutineRepository.isWorkoutDue(row.habit.uuid, selectedDay)) " · 오늘 예정" else " · 다른 요일 운동"
            val period = if (!row.habit.isNumerical && row.habit.frequency.denominator != 1) "\n최근 ${row.habit.frequency.denominator}일 ${row.count}회 · 목표 ${row.habit.frequency.numerator}회$schedule" else ""
            val metadataText = if (waitingForDate) status else "$group · $status${if (key(row) in saving) " · 저장 중" else if (key(row) in failures) " · 저장 실패" else ""}$period"
            org.isoron.uhabits.activities.common.views.LoopMotion.text(metadata, metadataText)
            metadata.setTextColor(color(when (row.category) { "exercise" -> R.attr.routineExercise; "nutrition" -> R.attr.routineFood; "life" -> R.attr.routineLife; else -> R.attr.routineMuted }))
            details.contentDescription = if (waitingForDate) "${row.habit.name}, $status" else "${row.habit.name}, $group, $status$period, 상세 열기"
            val accessibility = getSystemService(android.view.accessibility.AccessibilityManager::class.java)
            // Unchecked events throw on API 28 when no accessibility service is enabled.
            if (previousDescription != check.contentDescription && accessibility?.isEnabled == true) {
                // API 28 services may keep a custom checkbox node cached after its description changes.
                container.sendAccessibilityEventUnchecked(
                    android.view.accessibility.AccessibilityEvent.obtain(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply {
                        contentChangeTypes = android.view.accessibility.AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
                    }
                )
            }
            history.values = row.history.toMutableList().apply { if (!row.habit.isNumerical && pending.containsKey(key(row))) this[6] = value }
            history.invalidate()
            if (homePresentation) {
                metadata.setTextColor(color(R.attr.routineMuted))
                container.background = null
                return
            }
            val target = org.isoron.uhabits.utils.StyledResources(rowContext).getColor(if (complete) R.attr.routineCompleted else R.attr.routineSurface)
            val previous = (container.background as? GradientDrawable)?.color?.defaultColor
            if (previous != target) {
                if (previous != null && ValueAnimator.areAnimatorsEnabled()) {
                    (container.tag as? ValueAnimator)?.cancel()
                    val fill = shape(previous)
                    container.background = fill
                    container.tag = ValueAnimator.ofArgb(previous, target).apply {
                        duration = 160; addUpdateListener { fill.setColor(it.animatedValue as Int) }; start()
                    }
                } else {
                    container.background = shape(target)
                }
            }
        }
    }

    private fun editNumber(habit: Habit, day: LocalDate = selectedDay) {
        if (day > currentDay || supportFragmentManager.findFragmentByTag("aNumberEditor") != null) return
        AHomeNumberDialog().apply {
            arguments = Bundle().apply { putString("uuid", habit.uuid); putInt("day", day.daysSince2000) }
        }.show(supportFragmentManager, "aNumberEditor")
    }
    override fun onRestoredNumberPicked(target: org.isoron.uhabits.core.ui.callbacks.NumberPickerTarget, value: Double, notes: String) {
        val habit = app.habitList.getByUUID(target.habitUuid) ?: return
        val stored = Entry.pickerValueOrNull(value) ?: return
        if (habit.isNumerical && target.date <= currentDay) saveEntry(habit, stored, notes, target.date)
    }
    fun createNumberEditor(habit: Habit, day: LocalDate, restored: Bundle?): android.app.Dialog {
        val inputLocale = restored?.getString("valueLocale")?.let(Locale::forLanguageTag) ?: Locale.getDefault()
        val domain = rows.firstOrNull { it.habit.uuid == habit.uuid }?.category
        val domainContext = android.view.ContextThemeWrapper(this, when (domain) {
            "exercise" -> if (darkHome()) R.style.ShowcaseWorkoutDark else R.style.ShowcaseWorkoutLight
            "life", "nutrition" -> if (darkHome()) R.style.ShowcaseLifestyleDark else R.style.ShowcaseLifestyleLight
            "project" -> if (darkHome()) R.style.ShowcaseProjectDark else R.style.ShowcaseProjectLight
            else -> if (darkHome()) R.style.ShowcaseHomeDark else R.style.ShowcaseHomeLight
        })
        val ui = InteractionUi(domainContext)
        val key = Key(habit.uuid!!, day)
        val original = pending[key]?.value ?: habit.originalEntries.get(day).value
        val panel = ui.column().apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12)) }
        lateinit var editor: androidx.appcompat.app.AppCompatDialog
        val header = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ui.text("${habit.name} 기록", 22f, true).apply {
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val close = ui.close("수치 입력 닫기") { editor.cancel() }
        header.addView(close)
        panel.addView(header)
        panel.addView(ui.text("${dateLabel(day, "M월 d일 EEEE")} · ${habit.name}", 13f, muted = true))
        val fields = ui.column().apply { setPadding(0, ui.dp(10), 0, 0) }
        fields.addView(ui.text(if (habit.unit.isBlank()) habit.name else "${habit.name} (${habit.unit})", 13f, muted = true))
        val valueBox = LinearLayout(ui.context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(12), 0, ui.dp(16), 0)
            minimumHeight = ui.dp(52); setBackgroundResource(R.drawable.bg_li_input)
        }
        val value = EditText(ui.context).apply {
            id = R.id.value
            val number = if (original >= 0 && original != Entry.SKIP) original / 1000.0 else 0.0
            setText(restored?.getString("draftValue") ?: java.text.DecimalFormat("0.###", java.text.DecimalFormatSymbols.getInstance(inputLocale)).format(number)); selectAll()
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            val separator = java.text.DecimalFormatSymbols.getInstance(inputLocale).decimalSeparator
            keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789$separator")
            textSize = 15f; setTextColor(ui.color(R.attr.loopInteractionText))
            contentDescription = "${habit.name}, 값, ${habit.unit}"
            background = null; setPadding(0, 0, 0, 0); minHeight = ui.dp(52)
            setOnFocusChangeListener { _, focused -> valueBox.isActivated = focused }
        }
        valueBox.addView(value, LinearLayout.LayoutParams(0, -2, 1f))
        fields.addView(valueBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(4) })
        fields.addView(ui.text("메모 · 선택", 13f, muted = true).apply { setPadding(0, ui.dp(8), 0, ui.dp(4)) })
        val notes = EditText(ui.context).apply {
            id = R.id.notes; setText(restored?.getString("draftNotes") ?: pending[key]?.notes ?: habit.originalEntries.get(day).notes)
            contentDescription = "수치 기록 메모"; hint = "짧은 메모를 남겨 보세요"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            textSize = 15f; minHeight = ui.dp(92); maxLines = 3
            setTextColor(ui.color(R.attr.loopInteractionText)); setHintTextColor(ui.color(R.attr.loopInteractionMuted))
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8)); setBackgroundResource(R.drawable.bg_li_input)
        }
        fields.addView(notes)
        val validation = ui.text("", 13f).apply {
            id = R.id.numberError
            setTextColor(ui.color(R.attr.loopInteractionError)); visibility = android.view.View.GONE
            ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
        restored?.getString("validation")?.takeIf { it.isNotEmpty() }?.let {
            validation.text = it; validation.visibility = View.VISIBLE
            valueBox.setBackgroundResource(R.drawable.bg_li_input_error)
        }
        value.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                validation.visibility = View.GONE; valueBox.setBackgroundResource(R.drawable.bg_li_input)
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        fields.addView(validation)
        panel.addView(ScrollView(ui.context).apply { isFillViewport = false; addView(fields) }, LinearLayout.LayoutParams(-1, -2, 1f))
        val failure = ui.failurePanel("기록을 저장하지 못했어요", "입력한 내용은 유지돼요. 다시 저장해 주세요.").apply { visibility = android.view.View.GONE }
        panel.addView(failure, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })
        val actions = LinearLayout(ui.context).apply { setPadding(0, ui.dp(12), 0, 0) }
        val cancel = ui.button("취소") { editor.cancel() }.apply {
            background = LoopA.shape(context, ui.color(R.attr.routineCompleted), 12)
            setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(ui.color(R.attr.loopInteractionOnDisabled), ui.color(R.attr.loopInteractionPrimary))))
        }
        val save = ui.button("저장", true) { }.apply { id = R.id.saveBtn }
        val safe = ViewCompat.getRootWindowInsets(window.decorView)?.getInsets(WindowInsetsCompat.Type.systemBars())
        val equal = (resources.displayMetrics.widthPixels - (safe?.left ?: 0) - (safe?.right ?: 0) - ui.dp(58)) / 2
        val stacked = maxOf(cancel.paint.measureText(cancel.text.toString()), save.paint.measureText("저장 중…"), save.paint.measureText("다시 저장")) + ui.dp(24) > equal
        actions.orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        listOf(cancel, save).forEachIndexed { index, button ->
            button.setPadding(ui.dp(12), 0, ui.dp(12), 0)
            actions.addView(button, LinearLayout.LayoutParams(if (stacked) -1 else 0, ui.dp(50), if (stacked) 0f else 1f).apply {
                if (index > 0) { if (stacked) topMargin = ui.dp(10) else marginStart = ui.dp(10) }
            })
        }
        panel.addView(actions)
        editor = ui.sheet(this, panel)
        value.tag = inputLocale.toLanguageTag()
        save.setOnClickListener {
            val raw = value.text.toString().trim()
            val position = java.text.ParsePosition(0)
            val parser = java.text.NumberFormat.getInstance(inputLocale).apply { isGroupingUsed = false }
            val parsed = if (raw.isEmpty()) null else parser.parse(raw, position)?.toDouble()
            val stored = if (raw.isEmpty()) Entry.UNKNOWN else parsed?.let { Entry.numericValueOrNull(it) }
            if (stored == null || position.index != raw.length) {
                validation.text = "0~2,147,483.647 범위의 수치를 입력해 주세요."
                validation.visibility = android.view.View.VISIBLE; valueBox.setBackgroundResource(R.drawable.bg_li_input_error)
                return@setOnClickListener
            }
            validation.visibility = android.view.View.GONE; failure.visibility = android.view.View.GONE
            valueBox.setBackgroundResource(R.drawable.bg_li_input)
            save.isEnabled = false; cancel.isEnabled = false; value.isEnabled = false; notes.isEnabled = false
            close.isEnabled = false
            save.text = "저장 중…"; editor.setCancelable(false)
            saveEntry(habit, stored, notes.text.toString(), day,
                onSaved = {
                    editor.window?.let { window -> androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime()) }
                    editor.dismiss()
                },
                onFailure = {
                    if (editor.isShowing) {
                        failure.visibility = android.view.View.VISIBLE; editor.setCancelable(true)
                        save.isEnabled = true; cancel.isEnabled = true; value.isEnabled = true; notes.isEnabled = true
                        close.isEnabled = true
                        save.text = "다시 저장"
                    }
                })
        }
        value.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        value.setOnEditorActionListener { _, action, _ ->
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { save.performClick(); true } else false
        }
        if (restored?.getInt("focus") == R.id.notes) notes.requestFocus() else value.requestFocus()
        restored?.let {
            value.setSelection(it.getInt("valueSelection", value.length()).coerceIn(0, value.length()))
            notes.setSelection(it.getInt("notesSelection", notes.length()).coerceIn(0, notes.length()))
        }
        value.postDelayed({ if (editor.isShowing) editor.window?.let { window ->
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.ime())
        } }, 180)
        return editor
    }
    private fun completionSnapshot(area: String): Map<String, Boolean> = rows.filter { row ->
        when (area) {
            "project" -> row.category == "project" && !row.habit.isNumerical && row.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY
            "life" -> row.category in listOf("nutrition", "life") && row.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY
            else -> row.category == "exercise" && (RoutineRepository.isWorkoutDue(row.habit.uuid, selectedDay) || (RoutineRepository.workoutDay(row.habit.uuid) == null && row.habit.frequency == org.isoron.uhabits.core.models.Frequency.DAILY))
        }
    }.associate { it.habit.uuid!! to if (it.habit.isNumerical) it.completed && it.value >= 0 && it.value != Entry.SKIP else it.value == Entry.YES_MANUAL }

    private fun saveEntry(
        habit: Habit, value: Int, notes: String? = null, day: LocalDate = selectedDay,
        onSaved: (() -> Unit)? = null, onFailure: (() -> Unit)? = null
    ) {
        val key = Key(habit.uuid!!, day)
        if (key.day > currentDay) return
        val area = when (rows.firstOrNull { it.habit.uuid == habit.uuid }?.category) {
            "project" -> "project"
            "life", "nutrition" -> "life"
            "exercise" -> "exercise"
            else -> "none"
        }
        val completionBefore = completionSnapshot(area)
        val previous = pending[key]
        val change = Change(value, notes ?: previous?.notes, onSaved ?: previous?.onSaved, onFailure ?: previous?.onFailure)
        pending[key] = change; failures.remove(key)
        if (!saving.add(key)) { reconcile(); updateHeader(); return }
        reconcile(); updateHeader()
        scope.launch {
            try {
                while (pending.containsKey(key)) {
                    val desired = pending.getValue(key)
                    // The write outlives this screen: rotating or closing it while the write waits for the
                    // model lock must not drop a check the screen already shows as done.
                    ModelAccess.writes.async {
                        modelLock.withLock {
                            val command = CreateRepetitionCommand(app.habitList, habit, key.day, desired.value, desired.notes ?: habit.originalEntries.get(key.day).notes)
                            command.run()
                            withContext(Dispatchers.Main) { app.commandRunner.notifyListeners(command) }
                            try { app.widgetUpdater.updateWidgets() } catch (e: Exception) { android.util.Log.e("TodayActivity", "Widget update deferred", e) }
                        }
                    }.await()
                    val refreshed = withContext(Dispatchers.IO) { modelLock.withLock { selectedDay.let { it to readRows(it) } } }
                    if (pending[key] == desired) {
                        pending.remove(key)
                        desired.onSaved?.invoke()
                    }
                    if (refreshed.first == selectedDay) rows = refreshed.second else load()
                    reconcile(); updateHeader()
                    if (!pending.containsKey(key) && selectedDay == key.day && refreshed.first == key.day && area != "none" &&
                        org.isoron.uhabits.activities.common.views.LoopMotion.completionGate.claim(
                            "${key.day.daysSince2000}:$area", key.day == currentDay && key.day == computeToday(app.preferences.midnightDelayHours, 0), true, habit.uuid!!, completionBefore, completionSnapshot(area))) {
                        completionPresentations[area]?.invoke() ?: areaCards[area]?.celebrate()
                        if (android.animation.ValueAnimator.areAnimatorsEnabled()) root.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                failures[key] = pending.remove(key) ?: change
                // The command may have reached the database before a downstream error. Re-read truth.
                try { rows = withContext(Dispatchers.IO) { modelLock.withLock { readRows(selectedDay) } } } catch (_: Exception) { }
                val failed = failures.getValue(key)
                if (failed.onFailure != null) failed.onFailure.invoke()
                else Snackbar.make(root, "${habit.name} 저장을 확인하지 못했어요.", Snackbar.LENGTH_INDEFINITE)
                    .setAction("재시도") { val retry = failures[key]; if (retry != null) { saveEntry(habit, retry.value, retry.notes, key.day, retry.onSaved, retry.onFailure) } }.show()
            } finally {
                saving.remove(key); reconcile(); updateHeader(); schedulePcSync()
            }
        }
    }
    private fun schedulePcSync() {
        if (!pcSync.isConfigured || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        syncRequested = true
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (syncRequested) {
                delay(500)
                if (saving.isNotEmpty()) continue
                syncRequested = false
                // No model lock here: the sync locks only around model access, never during the network wait.
                try { withContext(Dispatchers.IO) { pcSync.synchronize() } } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.i("TodayActivity", "PC sync deferred: ${e.javaClass.simpleName}") }
                // Meals that failed to reach the PC are retried here too, instead of waiting for the next meal edit.
                try { withContext(Dispatchers.IO) { MealStore.get(this@TodayActivity).retryUnsent(pcSync) } } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.i("TodayActivity", "Meal sync deferred: ${e.javaClass.simpleName}") }
            }
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) load()
        }
    }
    private fun sheet(title: String, description: String? = null, actions: List<Pair<String, () -> Unit>>, selected: String? = null, radioChoices: Set<String>? = null) {
        val ui = InteractionUi(this)
        val body = ui.column()
        lateinit var dialog: androidx.appcompat.app.AppCompatDialog
        body.addView(LinearLayout(ui.context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text(title, 22f, true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(ui.close("닫기") { dialog.cancel() })
        })
        if (!description.isNullOrBlank()) body.addView(ui.text(description, 14f, muted = true).apply { setPadding(0, 0, 0, ui.dp(16)) })
        val rows = ui.column()
        actions.forEachIndexed { index, (label, action) ->
            val isChoice = selected != null && (radioChoices == null || label in radioChoices)
            val row: TextView = if (isChoice) android.widget.CheckedTextView(ui.context) else androidx.appcompat.widget.AppCompatTextView(ui.context)
            rows.addView(row.apply {
            text = label; textSize = 15f; LoopA.text(this, if (label == selected) 600 else 400); LoopA.lineHeight(this, 1.65f)
            setTextColor(ui.color(if (label == selected) R.attr.loopInteractionPrimary else R.attr.loopInteractionText))
            minimumHeight = ui.dp(56); gravity = Gravity.CENTER_VERTICAL; setPadding(0, ui.dp(12), 0, ui.dp(12))
            if (this is android.widget.CheckedTextView) { setCheckMarkDrawable(androidx.appcompat.R.drawable.abc_btn_radio_material_anim); checkMarkTintList = ColorStateList.valueOf(ui.color(R.attr.loopInteractionPrimary)); isChecked = label == selected }
            else setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_loop_a_forward, 0)
            LoopA.rules(this, ui.color(R.attr.loopInteractionOutline), bottom = index != actions.lastIndex)
            setOnClickListener { dialog.dismiss(); action() }
        }, LinearLayout.LayoutParams(-1, -2)) }
        body.addView(ScrollView(ui.context).apply { addView(rows) }, LinearLayout.LayoutParams(-1, -2, 1f))
        dialog = ui.sheet(this, body); dialog.show()
    }
    private fun rowMenu(row: Row) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (selectedDay <= currentDay) {
            if (row.habit.isNumerical) {
                actions.add("수치·메모 입력" to { editNumber(row.habit) })
            } else {
                listOf("완료" to Entry.YES_MANUAL, "미완료" to Entry.NO, "건너뜀" to Entry.SKIP, "미기록" to Entry.UNKNOWN).forEach { (label, value) -> actions.add(label to { saveEntry(row.habit, value) }) }
            }
        }
        actions.add("분류 변경" to { chooseCategory(row.habit) })
        actions.add("상세 기록·메모·반복 설정" to { openHabit(row.habit) })
        if (key(row) in failures) actions.add("저장 재시도" to { failures[key(row)]?.let { saveEntry(row.habit, it.value, it.notes) } })
        sheet(row.habit.name, dateLabel(selectedDay), actions, if (row.habit.isNumerical) null else stateLabel(displayValue(row)), setOf("완료", "미완료", "건너뜀", "미기록"))
    }
    private fun openHabit(habit: Habit) { startActivity(app.intentFactory.startShowHabitActivity(this, habit)) }
    private fun editMemo(habit: Habit, day: LocalDate, onSaved: () -> Unit) {
        if (day > currentDay) return
        val key = Key(habit.uuid!!, day)
        val editor = org.isoron.uhabits.activities.common.views.LoopMotionDialog(this, R.style.ShowcaseFullScreen)
        val ui = InteractionUi(this, aFullscreen = true, aWorkout = RoutineDescription.parse(habit.description).exercises.isNotEmpty())
        val panel = ui.column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        val heading = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), 0, dp(8), 0); minimumHeight = dp(56) }
        val back = icon("back", "메모 편집 닫기") { editor.cancel() }
        heading.addView(back)
        heading.addView(ui.text("${dateLabel(day, "M월 d일")} 메모", 18f, true).apply {
            gravity = Gravity.CENTER; ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(android.view.View(ui.context), LinearLayout.LayoutParams(dp(48), dp(48)))
        panel.addView(heading)
        panel.addView(ui.text(habit.name, 13f, muted = true).apply { setPadding(dp(24), dp(12), dp(24), dp(12)) })
        val input = EditText(ui.context).apply {
            hint = "중량·횟수·느낌 등을 남겨 보세요."
            setText(pending[key]?.notes ?: habit.originalEntries.get(day).notes)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            textSize = 17f
            gravity = Gravity.TOP
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            contentDescription = "운동·루틴 메모"
            setTextColor(color(R.attr.routineText))
            setHintTextColor(color(R.attr.routineMuted))
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            LoopA.text(this); LoopA.lineHeight(this, 1.9f)
        }
        panel.addView(input, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            marginStart = dp(24); marginEnd = dp(24); topMargin = kotlin.math.round(17.5f * resources.displayMetrics.density).toInt(); bottomMargin = dp(32)
        })
        val failure = ui.failurePanel("메모를 저장하지 못했어요", "작성한 내용은 그대로 유지돼요.\n다시 저장해 주세요.").apply {
            visibility = android.view.View.GONE
        }
        panel.addView(failure, 2, LinearLayout.LayoutParams(-1, -2).apply {
            marginStart = dp(24); marginEnd = dp(24); topMargin = dp(12); bottomMargin = dp(20)
        })
        val actions = LinearLayout(ui.context).apply { setPadding(dp(24), dp(12), dp(24), dp(12)) }
        val cancel = ui.button("취소") {
            if (failure.visibility == android.view.View.VISIBLE) {
                input.requestFocus()
                editor.window?.let { window -> androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.ime()) }
            } else editor.cancel()
        }
        cancel.setPadding(dp(4), dp(8), dp(4), dp(8))
        val save = ui.button("저장", true) { }
        actions.addView(cancel, LinearLayout.LayoutParams(dp((78 * resources.configuration.fontScale.coerceAtLeast(1f)).toInt()), -2).apply { marginEnd = dp(12) })
        actions.addView(save, LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(actions)
        LoopA.typography(panel)
        editor.setContentView(panel)
        prepareDashboardWindow(editor, panel)
        editor.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        save.setOnClickListener {
            failure.visibility = android.view.View.GONE
            input.isEnabled = false
            editor.setCancelable(false)
            save.isEnabled = false; cancel.isEnabled = false; back.isEnabled = false
            save.text = "저장 중…"
            val value = pending[key]?.value ?: habit.originalEntries.get(day).value
            saveEntry(habit, value, input.text.toString(), day,
                onSaved = {
                    editor.window?.let { window ->
                        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
                    }
                    editor.dismiss()
                    onSaved()
                },
                onFailure = {
                    if (editor.isShowing) {
                        input.isEnabled = true
                        failure.visibility = android.view.View.VISIBLE
                        editor.setCancelable(true)
                        save.isEnabled = true; cancel.isEnabled = true; back.isEnabled = true
                        save.text = "다시 저장"; cancel.text = "계속 편집"
                    }
                })
        }
        editor.show()
    }
    private fun showDetails(row: Row) {
        val parsed = RoutineDescription.parse(row.habit.description)
        val workout = parsed.exercises.isNotEmpty()
        val detailContext = if (workout) android.view.ContextThemeWrapper(this,
            if (darkHome()) R.style.ShowcaseWorkoutDark else R.style.ShowcaseWorkoutLight) else this
        val detailColors = org.isoron.uhabits.utils.StyledResources(detailContext)
        val dialog = BottomSheetDialog(this)
        val panel = column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        val day = selectedDay
        val header = column().apply { setPadding(dp(16), 0, dp(16), 0) }
        val titleRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56) }
        titleRow.addView(icon("back", "상세 닫기") { dialog.dismiss() })
        titleRow.addView(text(if (workout) "운동" else row.habit.name, 17f).apply {
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(icon("more", "루틴 설정") {
            dialog.dismiss()
            sheet(row.habit.name, actions = listOf(
                "분류 변경" to { chooseCategory(row.habit) },
                "상세 기록·메모·반복 설정" to { openHabit(row.habit) }
            ))
        })
        header.addView(titleRow)
        val status = when {
            selectedDay > currentDay -> "미래 · 기록 전"
            row.habit.isNumerical -> if (displayValue(row) == Entry.UNKNOWN || displayValue(row) == Entry.SKIP) stateLabel(displayValue(row)) else "${displayValue(row) / 1000.0} / ${row.habit.targetValue} ${row.habit.unit}"
            else -> stateLabel(displayValue(row))
        }
        if (!workout) header.addView(text("${dateLabel(day, "M월 d일 E")} · $status", 12f, true))
        panel.addView(header)
        var refreshMemo: () -> Unit = { }
        val memoAction: (() -> Unit)? = if (day <= currentDay) ({
            editMemo(row.habit, day) {
                if (dialog.isShowing) {
                    refreshMemo()
                    Snackbar.make(panel, "메모를 저장했어요", Snackbar.LENGTH_SHORT)
                        .setAnchorView(panel.findViewWithTag<android.view.View>("detail-actions")).show()
                } else Snackbar.make(root, "메모를 저장했어요", Snackbar.LENGTH_SHORT).show()
            }
        }) else null
        val body = RoutineDetailView(detailContext)
        if (workout) body.workoutBanner(row.habit.name, parsed.exercises.size, "${dateLabel(day, "M/d")} · $status")
        val plannedDay = RoutineRepository.workoutDay(row.habit.uuid)
        val summary = plannedDay?.let {
            val weekday = when (it) {
                DayOfWeek.MONDAY -> "월요일"
                DayOfWeek.TUESDAY -> "화요일"
                DayOfWeek.THURSDAY -> "목요일"
                DayOfWeek.SATURDAY -> "토요일"
                else -> ""
            }
            val introduction = row.habit.description.lineSequence().firstOrNull().orEmpty()
            val programHeading = "$weekday · ${row.habit.name.substringAfter(" · ")} · "
            // Only remove a known repeated program heading; custom introduction text remains intact.
            val durationOrIntroduction = introduction.removePrefix(programHeading)
            listOf("$weekday 계획", if (RoutineRepository.isWorkoutDue(row.habit.uuid, day)) "선택한 날 예정" else "보충 기록 가능", durationOrIntroduction)
                .filter { it.isNotBlank() }.joinToString(" · ")
        }
        body.description(row.habit.description, summary, memoAction)
        val records = RoutineDetailView(detailContext)
        records.heading("최근 기록")
        records.addView(text("${dateLabel(day.minus(6), "M/d")} – ${dateLabel(day, "M/d")} · 최근 7일", 14f))
        val datedHistory = LinearLayout(this)
        row.history.forEachIndexed { index, value ->
            val date = day.minus(6 - index)
            datedHistory.addView(column().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(text(dateLabel(date, "M/d\nE"), 12f, true).apply { gravity = Gravity.CENTER })
                addView(RoutineHistory(this@TodayActivity).apply {
                    cellSizeDp = 16; gapDp = 0
                    values = listOf(value)
                    contentDescription = "${dateLabel(date)} · ${if (value == FUTURE) "미래" else stateLabel(value)}"
                    isFocusable = true
                }, LinearLayout.LayoutParams(dp(24), dp(30)))
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        records.addView(datedHistory, LinearLayout.LayoutParams(-1, -2))
        records.addView(text("완료 ${row.history.count { it == Entry.YES_MANUAL }}일", 14f, true))
        records.heading("${dateLabel(day, "M월 d일")} 메모")
        val memoContent = RoutineDetailView(detailContext).apply { setPadding(0, 0, 0, 0) }
        refreshMemo = {
            memoContent.removeAllViews()
            memoContent.prose(row.habit.originalEntries.get(day).notes.ifBlank { "아직 남긴 메모가 없어요." })
        }
        refreshMemo()
        records.addView(memoContent)
        if (memoAction != null) records.addView(button("메모 작성·수정", action = memoAction), LinearLayout.LayoutParams(-1, -2))
        records.disclosure("기록 범례·주기 안내") {
            prose("체크: 완료 · ×: 미완료 · −: 건너뜀\n빈칸: 미기록 · 점: 예정 없음 · 사선: 미래")
            prose(if (RoutineRepository.workoutDay(row.habit.uuid) != null) "월·화·목·토 운동, 수·금·일 회복. 요일은 계획 안내이며 다른 날에도 보충 운동을 기록할 수 있어요. 주기 통계는 최근 7일 기준입니다." else "주기 목표는 지정 요일이 없는 최근 N일 기준입니다. 미기록을 실패로 바꾸지 않아요.")
        }
        records.addView(button("전체 기록·월간 히트맵") { dialog.dismiss(); openHabit(row.habit) }, LinearLayout.LayoutParams(-1, -2))
        val guideScroll = NestedScrollView(this).apply { isFillViewport = true; addView(body) }
        val recordScroll = NestedScrollView(this).apply { isFillViewport = true; addView(records); visibility = android.view.View.GONE }
        val tabs = LinearLayout(this).apply { setPadding(dp(24), 0, dp(24), 0) }
        val guideTab = button(if (RoutineDescription.parse(row.habit.description).exercises.isEmpty()) "루틴 안내" else "운동 안내") { }
        val recordTab = button("기록·메모") { }
        listOf(guideTab, recordTab).forEach {
            it.insetTop = 0; it.insetBottom = 0; it.cornerRadius = 0
            it.setPadding(0, 0, 0, 0); it.minWidth = dp(48); it.minimumWidth = dp(48); it.minHeight = dp(48)
        }
        fun selectTab(record: Boolean) {
            guideScroll.visibility = if (record) android.view.View.GONE else android.view.View.VISIBLE
            recordScroll.visibility = if (record) android.view.View.VISIBLE else android.view.View.GONE
            listOf(guideTab to !record, recordTab to record).forEach { (tab, active) ->
                LoopA.tab(tab, active, detailColors.getColor(R.attr.routinePrimary), detailColors.getColor(R.attr.routineMuted))
                tab.contentDescription = "${tab.text}${if (active) ", 선택됨" else ""}"
            }
        }
        guideTab.setOnClickListener { selectTab(false) }
        recordTab.setOnClickListener { selectTab(true) }
        tabs.addView(guideTab, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(20) })
        tabs.addView(recordTab, LinearLayout.LayoutParams(-2, -2))
        panel.addView(tabs)
        panel.addView(android.view.View(this).apply { setBackgroundColor(detailColors.getColor(R.attr.routineOutline)) }, LinearLayout.LayoutParams(-1, dp(1)))
        panel.addView(guideScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        panel.addView(recordScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        selectTab(false)
        val footer = LinearLayout(this).apply {
            tag = "detail-actions"
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }
        if (selectedDay <= currentDay) {
            val recordAction = if (row.habit.isNumerical) "수치·메모 입력" else if (displayValue(row) == Entry.YES_MANUAL) "완료 취소" else "완료로 기록"
            footer.addView(button(recordAction, true) {
                dialog.dismiss()
                if (row.habit.isNumerical) editNumber(row.habit, day) else saveEntry(row.habit, if (displayValue(row) == Entry.YES_MANUAL) Entry.UNKNOWN else Entry.YES_MANUAL, day = day)
            }.apply {
                backgroundTintList = ColorStateList.valueOf(detailColors.getColor(R.attr.routinePrimary))
                setTextColor(detailColors.getColor(R.attr.routineOnPrimary))
                cornerRadius = dp(12)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!row.habit.isNumerical) footer.addView(button("상태") {
                dialog.dismiss()
                sheet(row.habit.name, dateLabel(selectedDay), listOf(
                    "완료" to { saveEntry(row.habit, Entry.YES_MANUAL, day = day) },
                    "미완료" to { saveEntry(row.habit, Entry.NO, day = day) },
                    "건너뜀" to { saveEntry(row.habit, Entry.SKIP, day = day) },
                    "미기록" to { saveEntry(row.habit, Entry.UNKNOWN, day = day) }
                ))
            }.apply { contentDescription = "다른 상태로 기록" }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(4) })
        } else footer.addView(text("예정된 날짜예요. 기록은 당일부터 할 수 있어요.", 14f, true))
        panel.addView(footer)
        LoopA.typography(panel)
        dialog.setContentView(panel)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)!!
            sheet.setBackgroundColor(color(R.attr.routineBackground))
            sheet.layoutParams = sheet.layoutParams.apply { height = ((root.height - root.paddingTop - root.paddingBottom) * 1.0f).toInt() }
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
            dialog.window?.let { window ->
                window.navigationBarColor = color(R.attr.routineSurface)
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = !darkHome()
            }
        }
        dialog.show()
    }
    private fun management() = sheet(
        "루틴 관리",
        null,
        listOf(
            "전체 기록" to { startActivity(Intent(this, ListHabitsActivity::class.java)) },
            "기본 루틴" to { confirmTemplate() },
            "백업" to { backup() },
            "PC 연결" to { startActivity(Intent(this, PcConnectionActivity::class.java)) },
            "앱 설정·백업 복원" to { settings.launch(app.intentFactory.startSettingsActivity(this)) }
        )
    )
    private fun chooseCategory(habit: Habit) {
        val options = listOf(RoutineCategory("none", "미분류")) + categories
        val current = repository.categoryFor(habit.uuid!!)
        val selected = options.indexOfFirst { it.id == (current ?: "none") }
        val adapter = android.widget.ArrayAdapter(formContext(current), R.layout.loop_a_category_radio_item, options.map { it.name })
        LoopAAlertDialogBuilder(adapter.context).setTitle("분류 변경").setSingleChoiceItems(adapter, selected) { dialog, which ->
            dialog.dismiss()
            work { repository.assign(habit.uuid!!, options[which].id.takeUnless { it == "none" }) }
        }.show()
    }
    private fun work(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { withContext(Dispatchers.IO) { modelLock.withLock { operation() } }; load(); schedulePcSync() } catch (e: CancellationException) { throw e } catch (e: Exception) { Snackbar.make(root, "처리하지 못했어요. 관리 메뉴에서 다시 시도해 주세요.", Snackbar.LENGTH_LONG).show() } finally { busy = false }
        }
    }
    private fun confirmTemplate() {
        LoopAAlertDialogBuilder(this).setTitle("주 4일 홈트레이닝 추가")
            .setMessage("월 상체 A · 화 하체 A · 목 상체 B · 토 하체 B를 추가합니다. 종목·세트·반복·주의사항은 각 루틴 상세에서 확인하세요. 기존 기록은 유지하며 식단·생활 루틴은 추가하지 않습니다.")
            .setPositiveButton("추가") { _, _ -> work { repository.installStarter(app.modelFactory, app.habitList) } }
            .setNegativeButton("취소", null).show()
    }
    private fun backup() {
        val task = ExportDBTask(this, AndroidDirFinder(this)) { filename ->
            if (filename == null) {
                Snackbar.make(root, "백업하지 못했어요. 앱 설정에서 저장 폴더를 확인해 주세요.", Snackbar.LENGTH_LONG).show()
            } else {
                showSendFileScreen(filename)
            }
        }
        work { task.doInBackground(); withContext(Dispatchers.Main) { task.onPostExecute() } }
    }
    companion object {
        const val FUTURE = -10
        private val startupSession = StartupSession()
    }
}
