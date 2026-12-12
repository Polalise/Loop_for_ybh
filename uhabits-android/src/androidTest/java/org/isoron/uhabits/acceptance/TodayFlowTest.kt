/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.isoron.platform.time.DateUtils
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.RoutineIcon
import org.isoron.uhabits.activities.today.ShowcaseAreaCard
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.isoron.uhabits.utils.ModelAccess
import org.isoron.uhabits.utils.sres
import org.hamcrest.Matchers.startsWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.SimpleTimeZone
import java.util.TimeZone

class TodayFlowTest {
    private val app = ApplicationProvider.getApplicationContext<HabitsApplication>().component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)

    @Before fun setup() {
        runBlocking { PcSync.get(ApplicationProvider.getApplicationContext()).disconnect() }
        app.preferences.isFirstRun = false
        repo.upgradeWorkoutProgram(app.modelFactory, app.habitList)
        app.habitList.removeAll()
    }
    private fun visible(selector: androidx.test.uiautomator.BySelector): androidx.test.uiautomator.UiObject2 {
        device.waitForIdle()
        device.wait(Until.findObject(selector), 5000)?.let { return it }
        // A keeps the main summary above the routine list; reach its real scroll content.
        androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().className("android.widget.ScrollView").scrollable(true))
            .setAsVerticalList().scrollToBeginning(8)
        repeat(8) {
            device.findObject(selector)?.let { return it }
            val scroller = androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().className("android.widget.ScrollView").scrollable(true)).setAsVerticalList()
            if (!scroller.scrollForward()) return@repeat
        }
        return requireNotNull(device.wait(Until.findObject(selector), 5000)) { "Missing $selector" }
    }
    private fun tap(label: String) {
        visible(By.text(label).enabled(true)).click()
        device.waitForIdle()
    }
    private fun awaitViews(scenario: ActivityScenario<TodayActivity>, condition: (List<View>) -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + 6000
        do {
            var ready = false
            scenario.onActivity { ready = condition(descendants(it.findViewById(android.R.id.content))) }
            if (ready) return
            android.os.SystemClock.sleep(60)
        } while (android.os.SystemClock.uptimeMillis() < end)
        org.junit.Assert.fail("Home did not reach expected model-backed state")
    }
    private fun waitState(scenario: ActivityScenario<TodayActivity>, name: String, state: String) {
        awaitViews(scenario) { all -> all.any { view ->
            view.contentDescription?.startsWith("$name, 오늘 $state,") == true &&
                !view.contentDescription.toString().contains("저장 중")
        } }
    }

    @Test fun themeChangeIsAppliedOnReturn() {
        val old = app.preferences.theme
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        try {
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                assertTrue(device.wait(Until.hasObject(By.text("기록")), 5000))
                scenario.moveToState(Lifecycle.State.CREATED)
                app.preferences.theme = ThemeSwitcher.THEME_DARK
                scenario.moveToState(Lifecycle.State.RESUMED)
                assertTrue(device.wait(Until.hasObject(By.text("기록")), 5000))
                scenario.onActivity { activity ->
                    val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                    assertEquals(root.sres.getColor(R.attr.routineBackground), (root.background as ColorDrawable).color)
                }
            }
        } finally { app.preferences.theme = old }
    }

    @Test fun templateCheckStatesCategoryAndRecreation() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            tap("기본 루틴 추가"); tap("추가")
            visible(By.text("월 · 상체 A"))
            assertEquals(4, app.habitList.count())
            tap("설정"); tap("기본 루틴"); tap("추가")
            assertEquals(4, app.habitList.count())
            val name = "월 · 상체 A"
            val selector = By.descStartsWith("$name, 오늘")
            visible(selector).click(); waitState(scenario, name, "완료")
            val habit = app.habitList.first { it.name == name }
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            scenario.recreate(); waitState(scenario, name, "완료")
            visible(selector).click(); waitState(scenario, name, "미기록")
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
            for ((label, value) in listOf("미완료" to Entry.NO, "건너뜀" to Entry.SKIP, "완료" to Entry.YES_MANUAL, "미기록" to Entry.UNKNOWN)) {
                visible(By.desc("$name, 기록과 분류 메뉴")).click()
                tap(label); waitState(scenario, name, label)
                assertEquals(value, habit.originalEntries.get(getToday()).value)
            }
            visible(By.desc("$name, 기록과 분류 메뉴")).click()
            tap("분류 변경"); tap("생활")
            tap("생활")
            visible(By.text(name))
            scenario.onActivity { activity -> assertFalse(descendants(activity.findViewById(android.R.id.content)).any { it is android.widget.TextView && it.text.toString() == "화 · 하체 A" }) }
            assertEquals("life", repo.categoryFor(habit.uuid!!))
        }
    }
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    @Test fun rapidToggleKeepsSameViewScrollAndNotesAndDateIsolation() {
        val habit = app.modelFactory.buildHabit().apply { name = "빠른 기록"; app.habitList.add(this) }
        habit.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "메모 유지")); habit.recompute()
        repeat(20) { i -> app.modelFactory.buildHabit().apply { name = "긴 루틴 이름 $i 운동과 식단을 차분하게 기록하는 하루의 생활 습관"; app.habitList.add(this) } }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            waitState(scenario, habit.name, "미기록")
            lateinit var check: View
            lateinit var scroll: ScrollView
            scenario.onActivity { activity ->
                val all = descendants(activity.findViewById(android.R.id.content))
                check = all.first { it.contentDescription?.startsWith("${habit.name}, 오늘") == true }
                scroll = all.filterIsInstance<ScrollView>().first()
                scroll.scrollTo(0, 20)
                repeat(9) { check.performClick() }
            }
            waitState(scenario, habit.name, "완료")
            device.takeScreenshot(java.io.File(ApplicationProvider.getApplicationContext<HabitsApplication>().getExternalFilesDir(null), "redesign-many.png"))
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            assertEquals("메모 유지", habit.originalEntries.get(getToday()).notes)
            scenario.onActivity { activity ->
                assertTrue(descendants(activity.findViewById(android.R.id.content)).any { it === check })
                assertEquals(20, scroll.scrollY)
                check.performClick()
            }
            waitState(scenario, habit.name, "미기록")
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
        }
    }

    @Test fun selectedDateDoesNotChangeTodaysRecord() {
        val h = app.modelFactory.buildHabit().apply { name = "날짜 기록"; app.habitList.add(this) }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            waitState(scenario, h.name, "미기록")
            val day = if (getToday().dayOfWeek == org.isoron.platform.time.DayOfWeek.MONDAY) getToday().plus(1) else getToday().minus(1)
            scenario.onActivity { activity ->
                descendants(activity.findViewById(android.R.id.content)).first { it.tag == day.daysSince2000 }.performClick()
            }
            waitForDate(scenario, day)
            scenario.onActivity { activity ->
                val check = descendants(activity.findViewById(android.R.id.content)).first { it.contentDescription?.startsWith("${h.name}, ") == true }
                if (day > getToday()) assertFalse(check.isEnabled) else check.performClick()
            }
            device.waitForIdle()
            assertEquals(Entry.UNKNOWN, h.originalEntries.get(getToday()).value)
            if (day < getToday()) {
                assertTrue(device.wait(Until.gone(By.descContains("저장 중")), 5000))
                assertEquals(Entry.YES_MANUAL, h.originalEntries.get(day).value)
            }
            tap("오늘"); waitState(scenario, h.name, "미기록")
        }
    }

    private fun withDateBoundary(test: (LocalDate, LocalDate) -> Unit) {
        val originalZone = TimeZone.getDefault()
        val originalToday = getToday()
        val localNoon = (12 + app.preferences.midnightDelayHours) * DateUtils.HOUR_LENGTH
        val elapsedDays = Math.floorDiv(System.currentTimeMillis() - localNoon, DateUtils.DAY_LENGTH)
        val day = LocalDate(1970, 1, 1).plus(elapsedDays.toInt())
        // Keep the previous day in the visible week for the explicit selection test.
        val firstDay = if (day.dayOfWeek == DayOfWeek.MONDAY) day.plus(1) else day
        try {
            setProcessDay(firstDay)
            test(firstDay, firstDay.plus(1))
        } finally {
            TimeZone.setDefault(originalZone)
            setToday(originalToday)
        }
    }

    private fun setProcessDay(day: LocalDate) {
        val localNoon = (12 + app.preferences.midnightDelayHours) * DateUtils.HOUR_LENGTH
        val offset = day.unixTime + localNoon - System.currentTimeMillis()
        TimeZone.setDefault(SimpleTimeZone(offset.toInt(), "TodayFlowTest"))
    }

    private fun seedBoolean(name: String, category: String) = app.modelFactory.buildHabit().apply {
        this.name = name
        type = HabitType.YES_NO
        frequency = Frequency.DAILY
        app.habitList.add(this)
        repo.assign(uuid!!, category)
    }

    private fun waitForDate(scenario: ActivityScenario<TodayActivity>, day: LocalDate) {
        awaitViews(scenario) { all ->
            all.any { it.tag == day.daysSince2000 && it.isSelected } &&
                all.filterIsInstance<android.widget.TextView>().any {
                    it.tag == "date" && it.text.startsWith("${day.month}월 ${day.day}일 ")
                }
        }
    }

    private fun assertFirstCheckAfterRollover(recreate: Boolean) = withDateBoundary { firstDay, nextDay ->
        val routine = seedBoolean("날짜 경계 검사", "life")
        val other = seedBoolean("비교 루틴", "life")
        val previous = Entry(firstDay, Entry.YES_MANUAL, "전날 완료 메모")
        val unrelated = Entry(nextDay, Entry.SKIP, "다른 루틴 메모")
        routine.originalEntries.add(previous)
        other.originalEntries.add(unrelated)
        routine.recompute()
        other.recompute()

        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            waitState(scenario, routine.name, "완료")
            waitForDate(scenario, firstDay)

            if (!recreate) scenario.moveToState(Lifecycle.State.CREATED)
            setProcessDay(nextDay)
            if (recreate) scenario.recreate() else scenario.moveToState(Lifecycle.State.RESUMED)

            waitForDate(scenario, nextDay)
            waitState(scenario, routine.name, "미기록")
            scenario.onActivity { activity ->
                val check = descendants(activity.findViewById(android.R.id.content)).first {
                    it.contentDescription?.startsWith("${routine.name}, 오늘 미기록,") == true
                }
                assertTrue(check.isEnabled)
                assertTrue(check.performClick())
            }
            waitState(scenario, routine.name, "완료")

            val records = checkNotNull(app.habitList.getByUUID(routine.uuid!!)).originalEntries
            val otherRecords = checkNotNull(app.habitList.getByUUID(other.uuid!!)).originalEntries
            assertEquals(setOf(previous, Entry(nextDay, Entry.YES_MANUAL)), records.getKnown().toSet())
            assertEquals(listOf(unrelated), otherRecords.getKnown())
        }
    }

    @Test fun firstCheckUsesNewDateAfterResume() = assertFirstCheckAfterRollover(recreate = false)

    @Test fun firstCheckUsesNewDateAfterRecreation() = assertFirstCheckAfterRollover(recreate = true)

    private fun <T> withDelayedDateQuery(test: () -> T): T {
        // Hold the same lock as the real query, leaving the UI thread free for touch.
        runBlocking { withTimeout(5000) { ModelAccess.lock.lock() } }
        try {
            return test()
        } finally {
            ModelAccess.lock.unlock()
        }
    }

    private fun touchDuringDateQuery(check: View): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        fun touch(action: Int) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                check.width / 2f, check.height / 2f, 0)
            try { check.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        instrumentation.runOnMainSync { touch(MotionEvent.ACTION_DOWN) }
        // Android defers the pressed state for controls inside a scrolling container.
        SystemClock.sleep(ViewConfiguration.getTapTimeout().toLong())
        var feedback = ""
        instrumentation.runOnMainSync {
            val loadingLabel = descendants(check.parent as View).filterIsInstance<android.widget.TextView>()
                .any { it.text == "기록 불러오는 중" }
            feedback = "enabled=${check.isEnabled}, pressed=${check.isPressed}, alpha=${check.alpha}, label=$loadingLabel, ${check.contentDescription}"
            touch(MotionEvent.ACTION_UP)
        }
        instrumentation.waitForIdleSync()
        return feedback
    }

    private fun assertLoadingFeedback(feedback: String) {
        assertTrue(feedback, feedback.startsWith("enabled=false, pressed=false, alpha=0."))
        assertTrue(feedback, feedback.contains("label=true"))
        assertTrue(feedback, feedback.contains("기록 불러오는 중"))
    }

    @Test fun checkShowsLoadingAndIgnoresTapUntilNewDateLoads() = withDateBoundary { firstDay, nextDay ->
        val routine = seedBoolean("지연 조회 검사", "life")
        val previous = Entry(firstDay, Entry.YES_MANUAL, "전날 메모")
        routine.originalEntries.add(previous)
        routine.recompute()

        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            waitState(scenario, routine.name, "완료")
            scenario.moveToState(Lifecycle.State.CREATED)
            setProcessDay(nextDay)
            val loadingFeedback = withDelayedDateQuery {
                scenario.moveToState(Lifecycle.State.RESUMED)
                lateinit var check: View
                scenario.onActivity { activity ->
                    check = descendants(activity.findViewById(android.R.id.content)).first {
                        it.contentDescription?.startsWith("${routine.name}, ") == true
                    }
                }
                touchDuringDateQuery(check)
            }

            waitForDate(scenario, nextDay)
            waitState(scenario, routine.name, "미기록")
            val records = checkNotNull(app.habitList.getByUUID(routine.uuid!!)).originalEntries
            assertEquals(listOf(previous), records.getKnown())
            scenario.onActivity { activity ->
                val check = descendants(activity.findViewById(android.R.id.content)).first {
                    it.contentDescription?.startsWith("${routine.name}, 오늘 미기록,") == true
                }
                assertTrue(check.isEnabled)
                assertEquals(1f, check.alpha, 0f)
                assertTrue(check.performClick())
            }
            waitState(scenario, routine.name, "완료")
            assertEquals(setOf(previous, Entry(nextDay, Entry.YES_MANUAL)), records.getKnown().toSet())
            assertLoadingFeedback(loadingFeedback)
        }
    }

    private fun assertPanelCheckAcrossRollover(area: String, closeLabel: String) = withDateBoundary { firstDay, nextDay ->
        repo.ensureProjectCategory()
        val routine = seedBoolean("패널 날짜 경계 검사", area)
        val other = seedBoolean("패널 비교 루틴", area)
        val previous = Entry(firstDay, Entry.YES_MANUAL, "전날 완료 메모")
        val unrelated = Entry(nextDay, Entry.SKIP, "다른 루틴 메모")
        routine.originalEntries.add(previous)
        other.originalEntries.add(unrelated)
        routine.recompute()
        other.recompute()

        fun records() = checkNotNull(app.habitList.getByUUID(routine.uuid!!)).originalEntries.getKnown()
        fun otherRecords() = checkNotNull(app.habitList.getByUUID(other.uuid!!)).originalEntries.getKnown()
        fun panelCheck(state: String, inspect: (RoutineIcon) -> Unit) {
            onView(withContentDescription(startsWith("${routine.name}, 오늘 $state,")))
                .inRoot(isDialog())
                .check { view, missing ->
                    if (missing != null) throw missing
                    inspect(view as RoutineIcon)
                }
        }

        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            fun openPanel() = scenario.onActivity { activity ->
                val card = descendants(activity.findViewById(android.R.id.content))
                    .filterIsInstance<ShowcaseAreaCard>().single { it.area == area }
                assertTrue(card.performClick())
            }

            waitState(scenario, routine.name, "완료")
            waitForDate(scenario, firstDay)
            openPanel()
            lateinit var previousCheck: RoutineIcon
            panelCheck("완료") {
                assertTrue(it.isEnabled)
                assertEquals(Entry.YES_MANUAL, it.value)
                previousCheck = it
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            setProcessDay(nextDay)
            val loadingFeedback = withDelayedDateQuery {
                scenario.moveToState(Lifecycle.State.RESUMED)
                val feedback = touchDuringDateQuery(previousCheck)
                assertEquals(listOf(previous), records())
                assertEquals(listOf(unrelated), otherRecords())
                feedback
            }

            waitForDate(scenario, nextDay)
            waitState(scenario, routine.name, "미기록")
            assertTrue(device.wait(Until.gone(By.desc(closeLabel)), 5000))
            assertEquals(listOf(previous), records())
            assertEquals(listOf(unrelated), otherRecords())
            openPanel()
            panelCheck("미기록") {
                assertTrue(it.isEnabled)
                assertEquals(1f, it.alpha, 0f)
                assertTrue(it.performClick())
            }
            waitState(scenario, routine.name, "완료")
            panelCheck("완료") { assertEquals(Entry.YES_MANUAL, it.value) }
            assertEquals(setOf(previous, Entry(nextDay, Entry.YES_MANUAL)), records().toSet())
            assertEquals(listOf(unrelated), otherRecords())
            assertLoadingFeedback(loadingFeedback)
        }
    }

    @Test fun lifestylePanelCheckShowsLoadingUntilNewDateLoads() =
        assertPanelCheckAcrossRollover("life", "생활 관리 닫기")

    @Test fun projectPanelCheckShowsLoadingUntilNewDateLoads() =
        assertPanelCheckAcrossRollover("project", "프로젝트 닫기")

    @Test fun pastDateAndCategorySurviveRollover() = withDateBoundary { firstDay, nextDay ->
        val pastDay = firstDay.minus(1)
        repo.ensureProjectCategory()
        val routine = seedBoolean("과거 날짜 검사", "project")
        val other = seedBoolean("다른 분류 루틴", "life")
        val previous = Entry(pastDay, Entry.NO, "과거 메모")
        routine.originalEntries.add(previous)
        routine.recompute()

        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            waitState(scenario, routine.name, "미기록")
            scenario.onActivity { activity ->
                val all = descendants(activity.findViewById(android.R.id.content))
                all.first { it.contentDescription == "프로젝트 분류" }.performClick()
                all.first { it.tag == pastDay.daysSince2000 }.performClick()
            }
            fun assertSelection() {
                waitForDate(scenario, pastDay)
                awaitViews(scenario) { all ->
                    all.any { it.contentDescription == "프로젝트 분류, 선택됨" && it.isSelected } &&
                        all.any {
                            val description = it.contentDescription?.toString().orEmpty()
                            description.startsWith("${routine.name}, ${pastDay.month}월 ${pastDay.day}일 ") &&
                                description.contains(" 미완료,")
                        } &&
                        all.none { it.contentDescription?.startsWith("${other.name}, ") == true }
                }
            }
            assertSelection()

            scenario.moveToState(Lifecycle.State.CREATED)
            setProcessDay(nextDay)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertSelection()
            scenario.recreate()
            assertSelection()
            assertEquals(listOf(previous), routine.originalEntries.getKnown())
            scenario.onActivity { activity ->
                val check = descendants(activity.findViewById(android.R.id.content)).first {
                    it.contentDescription?.startsWith("${routine.name}, ") == true
                }
                assertTrue(check.isEnabled)
                assertTrue(check.performClick())
            }
            awaitViews(scenario) { all -> all.any {
                val description = it.contentDescription?.toString().orEmpty()
                description.startsWith("${routine.name}, ${pastDay.month}월 ${pastDay.day}일 ") &&
                    description.contains(" 완료,") && !description.contains("저장 중")
            } }
            assertEquals(listOf(Entry(pastDay, Entry.YES_MANUAL, previous.notes)), routine.originalEntries.getKnown())
        }
    }

    @Test fun captureEmptyLongNamesLightDarkAndLargeType() {
        val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
        val originalTheme = app.preferences.theme
        fun shot(name: String) {
            device.waitForIdle()
            assertTrue(device.takeScreenshot(java.io.File(context.getExternalFilesDir(null), "$name.png")))
        }
        try {
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                awaitViews(scenario) { all -> all.any { it is android.widget.TextView && it.text.toString() == "기본 루틴 추가" } }; shot("redesign-empty")
            }
            repo.installStarter(app.modelFactory, app.habitList)
            app.modelFactory.buildHabit().apply { name = "저녁 식사 뒤 가볍게 걸으며 오늘 하루의 몸과 마음을 돌아보는 긴 이름의 생활 루틴"; app.habitList.add(this) }
            val h = app.habitList.first { it.name == "월 · 상체 A" }
            h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL)); h.recompute()
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                awaitViews(scenario) { all -> all.any { it is android.widget.TextView && it.text.toString() == "월 · 상체 A" } }
                scenario.onActivity { activity ->
                    val all = descendants(activity.findViewById(android.R.id.content))
                    val days = all.filter { it.tag is Int }
                    assertEquals(7, days.size)
                    days.forEach { assertTrue("Date target >= 48dp", it.width / activity.resources.displayMetrics.density >= 48f) }
                    val check = all.first { it.contentDescription?.startsWith("월 · 상체 A, 오늘") == true }
                    val node = check.createAccessibilityNodeInfo()
                    assertEquals("android.widget.CheckBox", node.className.toString())
                    assertTrue(node.isCheckable); assertTrue(node.isChecked)
                }
                shot("redesign-light")
                device.swipe(500, 1500, 500, 700, 30); device.swipe(500, 1500, 500, 700, 30); shot("redesign-long-name")
            }
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                awaitViews(scenario) { all -> all.any { it is android.widget.TextView && it.text.toString() == "월 · 상체 A" } }; shot("redesign-dark")
            }
        } finally { app.preferences.theme = originalTheme }
    }

    @Test fun numericalSkipAndPartialValuesRemainDistinct() {
        val h = app.modelFactory.buildHabit().apply {
            name = "수치 상태"
            type = org.isoron.uhabits.core.models.HabitType.NUMERICAL
            targetValue = 100.0
            unit = "g"
            app.habitList.add(this)
        }
        repo.assign(h.uuid!!, "exercise")
        for ((value, label, done) in listOf(Triple(Entry.SKIP, "건너뜀", 0), Triple(50000, "50.0 / 100.0 g", 0), Triple(120000, "120.0 / 100.0 g · 달성", 1))) {
            h.originalEntries.add(Entry(getToday(), value, "수치 메모"))
            h.recompute()
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                awaitViews(scenario) { all -> all.any { it.contentDescription?.startsWith("수치 상태, 오늘 $label,") == true } }
                scenario.onActivity { activity -> assertTrue(descendants(activity.findViewById(android.R.id.content)).any {
                    it is org.isoron.uhabits.activities.today.ShowcaseAreaCard && it.contentDescription.toString().contains("오늘 예정 $done / 1 완료")
                }) }
                scenario.onActivity { activity ->
                    val view = descendants(activity.findViewById(android.R.id.content)).first { it.contentDescription?.startsWith("수치 상태, 오늘") == true }
                    val node = view.createAccessibilityNodeInfo()
                    assertEquals("android.widget.Button", node.className.toString())
                    assertFalse(node.isCheckable)
                }
                assertEquals(value, h.originalEntries.get(getToday()).value)
                assertEquals("수치 메모", h.originalEntries.get(getToday()).notes)
                device.takeScreenshot(java.io.File(ApplicationProvider.getApplicationContext<HabitsApplication>().getExternalFilesDir(null), "redesign-numeric-$value.png"))
            }
        }
    }
}
