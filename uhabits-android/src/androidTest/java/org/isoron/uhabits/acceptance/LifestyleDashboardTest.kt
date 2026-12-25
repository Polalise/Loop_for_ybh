/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.ShowcaseAreaCard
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

/** Scoped fixtures: never remove existing habits or touch the separate meals database. */
class LifestyleDashboardTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun await(scenario: ActivityScenario<TodayActivity>) {
        val end = SystemClock.uptimeMillis() + 15000
        do {
            var ready = false
            scenario.onActivity { activity ->
                ready = activity.findViewById<View>(R.id.loop_startup) == null && all(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().any { it.area == "life" && !it.contentDescription.toString().contains("불러오는 중") }
            }
            if (ready) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        fail("Home load timed out")
    }
    private fun openLife(scenario: ActivityScenario<TodayActivity>) {
        await(scenario)
        scenario.onActivity { activity -> all(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().first { it.area == "life" }.performClick() }
    }
    private fun shot(name: String) {
        // Capture the settled Material sheet, rather than a frame in its opening animation.
        device.waitForIdle(); SystemClock.sleep(400)
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "lifestyle-$name.png")))
    }
    private fun seed(name: String, category: String, unit: String? = null): Habit = app.modelFactory.buildHabit().apply {
        this.name = name
        if (unit != null) { type = HabitType.NUMERICAL; this.unit = unit; targetValue = 9000.0 }
        app.habitList.add(this); repo.assign(uuid!!, category)
    }
    private fun cleanup(habits: List<Habit>) { habits.forEach { repo.assign(it.uuid!!, null); app.habitList.remove(it) } }

    @Test fun nativeDashboardKeepsRealRecordsAndMealRoute() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        val theme = app.preferences.theme
        val food = seed("검증용 식단 루틴", "nutrition")
        val walk = seed("검증용 걸음 수", "life", "걸음")
        val weight = seed("검증용 체중", "life", "kg")
        val sleep = seed("검증용 수면", "life", "시간")
        val fixtures = listOf(food, walk, weight, sleep)
        try {
            food.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "보존할 식단 메모")); food.recompute()
            walk.originalEntries.add(Entry(getToday(), 6420000, "수동 입력"))
            walk.originalEntries.add(Entry(getToday().minus(2), 5000000)); walk.recompute()
            weight.originalEntries.add(Entry(getToday(), 70500)); weight.recompute()
            sleep.originalEntries.add(Entry(getToday(), 7500)); sleep.recompute()
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                openLife(scenario)
                onView(withText("6,420 걸음")).perform(scrollTo()).check(matches(isDisplayed()))
                shot("light")
                onView(withText("식사 사진·칼로리 기록")).perform(scrollTo(), click())
                onView(withText("식사 기록")).check(matches(isDisplayed()))
                device.pressBack()
                onView(withText("6,420 걸음")).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withContentDescription("생활 관리 닫기")).perform(click())
                // Use the real row action, rather than ambiguous text also present in a banner.
                scenario.onActivity { activity ->
                    all(activity.findViewById(android.R.id.content)).first { it.contentDescription?.startsWith("${food.name}, 오늘 미기록,") == true }.performClick()
                }
                val end = SystemClock.uptimeMillis() + 5000
                while (food.originalEntries.get(getToday()).value != Entry.YES_MANUAL && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                assertEquals(Entry.YES_MANUAL, food.originalEntries.get(getToday()).value)
                assertEquals("보존할 식단 메모", food.originalEntries.get(getToday()).notes)
                openLife(scenario)
                onView(withText("6,420 걸음")).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText("70.5 kg")).perform(androidx.test.espresso.action.ViewActions.scrollTo()).check(matches(isDisplayed()))
                onView(withText("7.5 시간")).check(matches(isDisplayed()))
                shot("additional")
            }
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            ActivityScenario.launch(TodayActivity::class.java).use { scenario -> openLife(scenario); onView(withText("6,420 걸음")).perform(scrollTo()).check(matches(isDisplayed())); shot("dark") }
        } finally { app.preferences.theme = theme; cleanup(fixtures) }
    }

    @Test fun recordedRoutineReopensWithoutAmbiguousBannerText() {
        val habit = seed("검증용 상세 재열기", "exercise")
        habit.description = "1. 테스트 동작 — 3세트 × 10회"
        app.habitList.update(habit)
        try {
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                await(scenario)
                fun open() = scenario.onActivity { activity ->
                    all(activity.findViewById(android.R.id.content)).first { it.contentDescription?.startsWith("${habit.name}, ") == true && it.contentDescription.toString().endsWith("상세 열기") }.performClick()
                }
                open()
                onView(withText("완료로 기록")).perform(click())
                val end = SystemClock.uptimeMillis() + 5000
                while (habit.originalEntries.get(getToday()).value != Entry.YES_MANUAL && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
                open()
                onView(withText("완료 취소")).check(matches(isDisplayed()))
                shot("workout-reopen")
            }
        } finally { cleanup(listOf(habit)) }
    }

    @Test fun largeTypeKeepsTheMealRouteAndAdditionalRecordsReachable() {
        val before = device.executeShellCommand("settings get system font_scale").trim()
        try {
            device.executeShellCommand("settings put system font_scale 1.3")
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                openLife(scenario)
                onView(withText("식사 사진·칼로리 기록")).check(matches(isDisplayed()))
                shot("large")
                onView(withText("체중 관리")).perform(androidx.test.espresso.action.ViewActions.scrollTo())
                onView(withText("체중 관리")).check(matches(isDisplayed()))
                onView(withText("수면 관리")).check(matches(isDisplayed()))
                shot("large-additional")
            }
        } finally { device.executeShellCommand("settings put system font_scale ${before.toFloatOrNull() ?: 1.0f}") }
    }
}
