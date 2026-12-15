/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.ContentUris
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import org.hamcrest.Matchers.*
import org.isoron.platform.time.DateUtils
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.habits.show.ShowHabitActivity
import org.isoron.uhabits.activities.today.ReportActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.SimpleTimeZone
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

class ReportDashboardTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun awaitLabels(scenario: ActivityScenario<ReportActivity>, description: String, condition: (List<TextView>) -> Boolean) {
        val end = SystemClock.uptimeMillis() + 10000
        do {
            var loaded = false
            scenario.onActivity { activity ->
                val labels = all(activity.findViewById(android.R.id.content)).filterIsInstance<TextView>()
                loaded = condition(labels)
            }
            if (loaded) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        fail(description)
    }
    private fun ready(scenario: ActivityScenario<ReportActivity>) = awaitLabels(scenario, "Report did not load") { labels ->
        labels.any { it.text == "기간 요약" } &&
            labels.none { it.text == "기록을 불러오는 중이에요." && it.visibility == View.VISIBLE }
    }
    private fun assertDayGridGeometry(scenario: ActivityScenario<ReportActivity>) {
        scenario.onActivity { activity ->
            val cells = all(activity.findViewById(android.R.id.content)).filter {
                it.javaClass.simpleName == "DayCell" && it.contentDescription?.startsWith("운동,") == true
            }
            assertEquals("Seven actual day columns", 7, cells.size)
            val density = activity.resources.displayMetrics.density
            cells.forEach { cell ->
                assertTrue("Day fractions must have readable width", cell.width >= 30 * density)
                assertEquals("A day row height", (27 * density).toInt(), cell.height)
            }
            val bounds = cells.map { cell -> IntArray(2).also { cell.getLocationOnScreen(it) }.let { it[0] to (it[0] + cell.width) } }
            bounds.zipWithNext().forEach { (left, right) ->
                assertEquals("Equal five dp column gaps", (5 * density).toInt(), right.first - left.second)
            }
            assertTrue("Balanced columns", cells.maxOf { it.width } - cells.minOf { it.width } <= 1)
        }
    }
    private fun launch(day: Int = getToday().minus(1).daysSince2000): ActivityScenario<ReportActivity> =
        ActivityScenario.launch<ReportActivity>(Intent(context, ReportActivity::class.java).putExtra("day", day))
    private fun shot(name: String) {
        SystemClock.sleep(1200)
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "report-$name.png")))
    }
    private fun seed(name: String, category: String, archived: Boolean = false, numerical: Boolean = false): Habit = app.modelFactory.buildHabit().apply {
        this.name = name; isArchived = archived
        if (numerical) { type = HabitType.NUMERICAL; unit = "걸음"; targetValue = 9000.0 }
        app.habitList.add(this); repo.assign(uuid!!, category)
    }

    private fun withDateBoundary(test: (LocalDate) -> Unit) {
        val originalZone = TimeZone.getDefault()
        val originalToday = getToday()
        val localNoon = (12 + app.preferences.midnightDelayHours) * DateUtils.HOUR_LENGTH
        val daysSinceEpoch = Math.floorDiv(System.currentTimeMillis() - localNoon, DateUtils.DAY_LENGTH)
        val firstDay = LocalDate(1970, 1, 1).plus(daysSinceEpoch.toInt())
        try {
            setReportDay(firstDay)
            test(firstDay)
        } finally {
            TimeZone.setDefault(originalZone)
            setToday(originalToday)
        }
    }

    private fun setReportDay(day: LocalDate) {
        // Move the test process's local date while leaving the device clock alone.
        val localNoon = (12 + app.preferences.midnightDelayHours) * DateUtils.HOUR_LENGTH
        val offset = day.unixTime + localNoon - System.currentTimeMillis()
        TimeZone.setDefault(SimpleTimeZone(offset.toInt(), "ReportTest"))
    }

    private fun assertRange(start: LocalDate, end: LocalDate) {
        val endDate = if (start.year == end.year) "${end.month}.${end.day}" else "${end.year}.${end.month}.${end.day}"
        assertRange("${start.year}.${start.month}.${start.day} – $endDate")
    }

    private fun assertRange(label: String) {
        onView(withText(label)).check(matches(allOf(
            isDisplayed(), withContentDescription("$label, 날짜를 선택해 기간 이동")
        )))
    }

    private fun assertRecentDays(scenario: ActivityScenario<ReportActivity>, end: LocalDate, lastDayCount: Int) {
        scenario.onActivity { activity ->
            val days = all(activity.findViewById(android.R.id.content)).mapNotNull { view ->
                view.contentDescription?.toString()?.takeIf { it.startsWith("운동,") && view.javaClass.simpleName == "DayCell" }
            }
            val expected = (6 downTo 0).map { distance ->
                val day = end.minus(distance)
                val count = if (distance == 0) lastDayCount else 0
                "운동, ${day.month}월 ${day.day}일, 완료 ${count}건, 판정 기록 ${count}건, 건너뜀 0건"
            }
            assertEquals(expected, days)
        }
    }

    private fun assertAllPeriodRollover(recreate: Boolean) = withDateBoundary { firstDay ->
        val earliest = firstDay.minus(8)
        val nextDay = firstDay.plus(1)
        val routine = seed("검증용 날짜 경계 운동", "exercise")
        val uuid = routine.uuid!!
        try {
            routine.originalEntries.add(Entry(earliest, Entry.YES_MANUAL))
            routine.originalEntries.add(Entry(nextDay, Entry.YES_MANUAL, "새 날짜 기록"))
            routine.recompute()
            launch(firstDay.daysSince2000).use { scenario ->
                ready(scenario)
                onView(withText("전체")).perform(click())
                assertRange(earliest, firstDay)
                assertRecentDays(scenario, firstDay, 0)
                onView(withText("완료 1건 · 판정 기록 1건 · 건너뜀 0건")).check(matches(isDisplayed()))

                if (!recreate) scenario.moveToState(Lifecycle.State.CREATED)
                setReportDay(nextDay)
                if (recreate) scenario.recreate() else scenario.moveToState(Lifecycle.State.RESUMED)
                ready(scenario)
                onView(withContentDescription("보관된 루틴 포함")).check(matches(isChecked()))
                onView(withText("전체")).check(matches(isSelected()))
                assertRange(earliest, nextDay)
                assertRecentDays(scenario, nextDay, 1)
                onView(withText("완료 2건 · 판정 기록 2건 · 건너뜀 0건")).check(matches(isDisplayed()))
                val original = app.habitList.getByUUID(uuid)?.originalEntries?.get(nextDay)
                assertEquals(Entry(nextDay, Entry.YES_MANUAL, "새 날짜 기록"), original)
            }
        } finally {
            repo.assign(uuid, null)
            app.habitList.remove(routine)
        }
    }

    @Test fun allPeriodAdvancesOnResume() = assertAllPeriodRollover(recreate = false)

    @Test fun allPeriodAdvancesOnRecreation() = assertAllPeriodRollover(recreate = true)

    @Test fun crossYearRangesShowBothYearsAndPreserveRecords() {
        val routine = seed("연도 경계 검증 운동", "exercise")
        val uuid = routine.uuid!!
        val entries = listOf(
            Entry(LocalDate(2018, 12, 28), Entry.YES_MANUAL, "가장 오래된 기록"),
            Entry(LocalDate(2019, 12, 31), Entry.NO, "연말 기록"),
            Entry(LocalDate(2020, 1, 2), Entry.YES_MANUAL, "연초 기록"),
            Entry(LocalDate(2020, 1, 4), Entry.SKIP, "건너뜀 기록"),
            Entry(LocalDate(2020, 1, 6), Entry.YES_MANUAL, "다음 주 기록")
        )
        try {
            entries.forEach { routine.originalEntries.add(it) }
            routine.recompute()
            launch(LocalDate(2020, 1, 3).daysSince2000).use { scenario ->
                ready(scenario)
                assertRange("2019.12.30 – 2020.1.5")
                onView(withText("완료 1건 · 판정 기록 2건 · 건너뜀 1건")).check(matches(isDisplayed()))

                onView(withText("월간")).perform(click())
                assertRange("2020.1.1 – 1.31")
                onView(withText("완료 2건 · 판정 기록 2건 · 건너뜀 1건")).check(matches(isDisplayed()))

                onView(withText("전체")).perform(click())
                val today = getToday()
                assertRange("2018.12.28 – ${today.year}.${today.month}.${today.day}")
                onView(withText("완료 3건 · 판정 기록 4건 · 건너뜀 1건")).check(matches(isDisplayed()))
            }
            val stored = app.habitList.getByUUID(uuid)!!
            assertEquals(entries, stored.originalEntries.getKnown().sortedBy { it.date })
        } finally {
            repo.assign(uuid, null)
            app.habitList.remove(routine)
        }
    }

    @Test fun retryRestoresUnchangedReportAndPreservesFiltersAndRecords() = assertReportRetry(changeFilters = false)

    @Test fun filterChangesKeepFailedReportEmptyUntilRetry() = assertReportRetry(changeFilters = true)

    private fun assertReportRetry(changeFilters: Boolean) = withDateBoundary { day ->
        val routine = seed("재시도 검증 운동", "exercise")
        val archived = seed("재시도 검증 보관 운동", "exercise", archived = true)
        val first = Entry(day.minus(8), Entry.NO, "이전 기록 메모")
        val latest = Entry(day, Entry.YES_MANUAL, "최근 기록 메모")
        val archivedEntry = Entry(day, Entry.YES_MANUAL, "보관 기록 메모")
        val attempts = AtomicInteger()
        val failure = "기록을 불러오지 못했어요. 다시 시도해 주세요."
        val summary = "완료 1건 · 판정 기록 2건 · 건너뜀 0건"
        val routineRow = "${routine.name}\n완료 1 / 판정 2건 · 건너뜀 0건"
        val archivedRow = "${archived.name} · 보관됨\n완료 1 / 판정 1건 · 건너뜀 0건"
        fun assertFailure() {
            onView(withText(failure)).check(matches(isDisplayed()))
            onView(withText("다시 불러오기")).check(matches(isDisplayed()))
            onView(withText("기간 요약")).check(doesNotExist())
            onView(withText(startsWith(routine.name))).check(doesNotExist())
            onView(withText(startsWith(archived.name))).check(doesNotExist())
            onView(withContentDescription(endsWith(", 상세 기록 열기"))).check(doesNotExist())
            assertEquals(1, attempts.get())
        }
        try {
            routine.originalEntries.add(first)
            routine.originalEntries.add(latest)
            archived.originalEntries.add(archivedEntry)
            listOf(routine, archived).forEach { it.recompute() }
            launch(day.daysSince2000).use { scenario ->
                ready(scenario)
                onView(withText("전체")).perform(click())
                onView(withContentDescription("보관된 루틴 포함")).perform(click())
                onView(withText(summary)).check(matches(isDisplayed()))
                assertRecentDays(scenario, day, 1)
                onView(withText(routineRow)).check(matches(isClickable()))

                scenario.onActivity { report ->
                    val readSnapshot = report.readSnapshot
                    report.readSnapshot = {
                        if (attempts.incrementAndGet() == 1) throw IllegalStateException("Synthetic report query failure")
                        readSnapshot()
                    }
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                awaitLabels(scenario, "Report did not show the query failure") { labels ->
                    labels.any { it.text == failure && it.isShown }
                }
                assertFailure()
                if (changeFilters) {
                    onView(withText("주간")).perform(click()).check(matches(isSelected()))
                    assertFailure()
                    onView(withContentDescription("보관된 루틴 포함")).perform(click()).check(matches(isChecked()))
                    assertFailure()
                }

                onView(withText("다시 불러오기")).perform(click())
                awaitLabels(scenario, "Report did not finish the retry") { labels ->
                    attempts.get() == 2 && labels.none {
                        it.isShown && (it.text == "기록을 불러오는 중이에요." || it.text == failure)
                    }
                }
                onView(withText("다시 불러오기")).check(matches(not(isDisplayed())))
                val detailRoutine = if (changeFilters) {
                    onView(withText("주간")).check(matches(isSelected()))
                    onView(withContentDescription("보관된 루틴 포함")).check(matches(isChecked()))
                    val weekStart = day.startOfWeek(DayOfWeek.MONDAY)
                    assertRange(weekStart, weekStart.plus(6))
                    onView(withText("완료 2건 · 판정 기록 2건 · 건너뜀 0건")).check(matches(isDisplayed()))
                    onView(withText("${routine.name}\n완료 1 / 판정 1건 · 건너뜀 0건")).check(matches(isClickable()))
                    onView(withText(archivedRow)).perform(scrollTo(), click())
                    archived
                } else {
                    onView(withText("전체")).check(matches(isSelected()))
                    onView(withContentDescription("보관된 루틴 포함")).check(matches(not(isChecked())))
                    assertRange(first.date, day)
                    onView(withText(summary)).check(matches(isDisplayed()))
                    assertRecentDays(scenario, day, 1)
                    onView(withText(archivedRow)).check(doesNotExist())
                    onView(withText(routineRow)).perform(scrollTo(), click())
                    routine
                }
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    val detail = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<ShowHabitActivity>().single()
                    assertEquals(detailRoutine.id, ContentUris.parseId(detail.intent.data!!))
                }
                device.pressBack()
            }
            val stored = app.habitList.getByUUID(routine.uuid!!)!!
            assertEquals(first, stored.originalEntries.get(first.date))
            assertEquals(latest, stored.originalEntries.get(latest.date))
            val storedArchived = app.habitList.getByUUID(archived.uuid!!)!!
            assertEquals(archivedEntry, storedArchived.originalEntries.get(day))
        } finally {
            listOf(routine, archived).forEach { repo.assign(it.uuid!!, null); app.habitList.remove(it) }
        }
    }

    @Test fun pastWeekAndMonthStaySelectedAcrossRollover() = withDateBoundary { firstDay ->
        val past = LocalDate(firstDay.year, firstDay.month, 1).minus(10)
        val weekStart = past.startOfWeek(DayOfWeek.MONDAY)
        val monthStart = LocalDate(past.year, past.month, 1)
        launch(past.daysSince2000).use { scenario ->
            ready(scenario)
            assertRange(weekStart, weekStart.plus(6))
            scenario.moveToState(Lifecycle.State.CREATED)
            setReportDay(firstDay.plus(1))
            scenario.moveToState(Lifecycle.State.RESUMED)
            ready(scenario)
            onView(withText("주간")).check(matches(isSelected()))
            assertRange(weekStart, weekStart.plus(6))
        }
        setReportDay(firstDay)
        launch(past.daysSince2000).use { scenario ->
            ready(scenario)
            onView(withText("월간")).perform(click())
            assertRange(monthStart, monthStart.plus(monthStart.monthLength - 1))
            setReportDay(firstDay.plus(1))
            scenario.recreate()
            ready(scenario)
            onView(withText("월간")).check(matches(isSelected()))
            assertRange(monthStart, monthStart.plus(monthStart.monthLength - 1))
        }
    }

    @Test fun reportReadsRealRecordsAndPreservesThemAcrossPeriods() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        repo.ensureProjectCategory()
        val theme = app.preferences.theme
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        val exercise = seed("검증용 운동 기록", "exercise")
        val food = seed("검증용 식단 기록", "nutrition")
        val steps = seed("검증용 걸음 기록", "life", numerical = true)
        val project = seed("검증용 프로젝트 기록", "project")
        val archived = seed("검증용 보관 프로젝트", "project", archived = true)
        val fixtures = listOf(exercise, food, steps, project, archived)
        // A full past week makes the fixture independent of the weekday the suite runs on.
        val today = getToday().startOfWeek(org.isoron.platform.time.DayOfWeek.MONDAY).minus(1)
        exercise.originalEntries.add(Entry(today.minus(4), Entry.YES_MANUAL, "보존할 메모"))
        exercise.originalEntries.add(Entry(today.minus(3), Entry.NO))
        food.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL)); food.originalEntries.add(Entry(today.minus(1), Entry.SKIP))
        steps.originalEntries.add(Entry(today.minus(2), 6420000))
        project.originalEntries.add(Entry(today.minus(4), Entry.YES_MANUAL))
        archived.originalEntries.add(Entry(today.minus(5), Entry.YES_MANUAL))
        fixtures.forEach { it.recompute() }
        try {
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
            launch(today.daysSince2000).use { scenario ->
                ready(scenario)
                onView(withContentDescription(startsWith("프로젝트, 기록 달성률 100 퍼센트, 완료 2건, 판정 기록 2건"))).check(matches(isDisplayed()))
                shot("light")
                onView(withText(startsWith("달성/판정:"))).perform(scrollTo())
                assertDayGridGeometry(scenario)
                shot("grid")
                onView(withText("기간 요약")).perform(scrollTo())
                onView(withContentDescription("보관된 루틴 포함")).perform(click())
                onView(withContentDescription(startsWith("프로젝트, 기록 달성률 100 퍼센트, 완료 1건, 판정 기록 1건"))).check(matches(isDisplayed()))
                onView(withContentDescription("보관된 루틴 포함")).perform(click())
                onView(withContentDescription("이전 기간")).perform(click())
                onView(withContentDescription(startsWith("프로젝트, 판정 기록 없음"))).check(matches(isDisplayed()))
                onView(withContentDescription("다음 기간")).perform(click())
                onView(withText("월간")).perform(click())
                shot("month")
                onView(withText("전체")).perform(click())
                onView(withContentDescription("다음 기간")).check(matches(not(isEnabled())))
                onView(withText(startsWith("검증용 운동 기록\n완료 1 / 판정 2건"))).perform(scrollTo()).check(matches(isDisplayed()))
                shot("routines")
                onView(withText(startsWith("검증용 운동 기록\n완료 1 / 판정 2건"))).perform(click())
                onView(withText("검증용 운동 기록")).check(matches(isDisplayed()))
                device.pressBack()
            }
            assertEquals("보존할 메모", exercise.originalEntries.get(today.minus(4)).notes)
            assertEquals(Entry.NO, exercise.originalEntries.get(today.minus(3)).value)
            assertEquals(Entry.SKIP, food.originalEntries.get(today.minus(1)).value)
            assertEquals(6420000, steps.originalEntries.get(today.minus(2)).value)
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            launch(today.daysSince2000).use { ready(it); shot("dark") }
            device.executeShellCommand("settings put system font_scale 1.3")
            launch(today.daysSince2000).use { scenario ->
                ready(scenario); shot("large")
                onView(withText(startsWith("달성/판정:"))).perform(scrollTo())
                assertDayGridGeometry(scenario)
                shot("large-grid")
                onView(withText("전체 기록·루틴 관리")).perform(scrollTo()).check(matches(isDisplayed()))
                shot("large-routines")
            }
        } finally {
            device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1.0f}")
            app.preferences.theme = theme
            fixtures.forEach { repo.assign(it.uuid!!, null); app.habitList.remove(it) }
        }
    }

    @Test fun homeRecordNavigationAndEmptyPeriod() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            val end = SystemClock.uptimeMillis() + 15000
            var action: View? = null
            do {
                scenario.onActivity { activity -> action = all(activity.findViewById(android.R.id.content)).firstOrNull { it.contentDescription == "기록" } }
                if (action != null) break
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < end)
            scenario.onActivity { action!!.performClick() }
            onView(withText("리포트")).check(matches(isDisplayed()))
            onView(withText("주간")).check(matches(isDisplayed()))
            device.pressBack()
        }
        launch(0).use { scenario ->
            ready(scenario)
            onView(withText("이 기간에 남긴 기록이 없어요.")).check(matches(isDisplayed()))
            onView(withContentDescription(startsWith("프로젝트, 판정 기록 없음"))).check(matches(isDisplayed()))
            shot("empty")
            scenario.recreate(); ready(scenario)
            onView(withText("이 기간에 남긴 기록이 없어요.")).check(matches(isDisplayed()))
        }
    }
}
