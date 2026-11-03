/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.today.ShowcaseAreaCard
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Emulator-only: the runner backs up and restores app data around this destructive fixture suite. */
class ShowcaseHomeTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private var originalTheme = 0
    @Before fun setup() {
        originalTheme = app.preferences.theme
        runBlocking { PcSync.get(context).disconnect() }
        repo.upgradeWorkoutProgram(app.modelFactory, app.habitList)
        app.habitList.removeAll()
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
    }
    @After fun restoreTheme() { app.preferences.theme = originalTheme }
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun views(activity: TodayActivity) = descendants(activity.findViewById(android.R.id.content))
    private fun await(scenario: ActivityScenario<TodayActivity>, condition: (List<View>) -> Boolean) {
        val end = SystemClock.uptimeMillis() + 6000
        do {
            var ready = false
            scenario.onActivity { ready = condition(views(it)) }
            if (ready) return
            SystemClock.sleep(60)
        } while (SystemClock.uptimeMillis() < end)
        fail("Home did not reach the expected state")
    }
    private fun seed(name: String, category: String?): Habit = app.modelFactory.buildHabit().apply {
        this.name = name; app.habitList.add(this); repo.assign(uuid!!, category)
    }
    private fun check(all: List<View>, name: String) = all.first { it.contentDescription?.startsWith("$name, 오늘") == true }
    private fun shot(name: String) {
        device.waitForIdle()
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "showcase-$name.png")))
    }

    @Test fun categoryShortcutWritesRealRecordAndPreservesMemoAndView() {
        val habit = seed("가벼운 운동", "exercise")
        seed("저녁 산책", "life")
        habit.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "보존할 메모")); habit.recompute()
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            await(scenario) { it.filterIsInstance<ShowcaseAreaCard>().any { card -> card.contentDescription.toString().contains("오늘 예정 0 / 1 완료") } }
            lateinit var original: View
            scenario.onActivity { activity ->
                val all = views(activity)
                all.filterIsInstance<ShowcaseAreaCard>().first { it.area == "exercise" }.performClick()
                original = check(views(activity), habit.name)
                original.performClick()
            }
            await(scenario) { it.any { view -> view.contentDescription?.startsWith("${habit.name}, 오늘 완료,") == true && !view.contentDescription.toString().contains("저장 중") } }
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            assertEquals("보존할 메모", habit.originalEntries.get(getToday()).notes)
            scenario.onActivity { activity ->
                assertTrue(views(activity).any { it === original })
                assertFalse(views(activity).filterIsInstance<TextView>().any { it.text.toString() == "저녁 산책" })
                assertTrue(views(activity).filterIsInstance<ShowcaseAreaCard>().first { it.area == "exercise" }.contentDescription.toString().contains("오늘 예정 1 / 1 완료"))
            }
            device.waitForIdle()
            scenario.onActivity { activity ->
                val all = views(activity)
                val visible = android.graphics.Rect()
                assertTrue("Category shortcut must bring check into the viewport", original.getGlobalVisibleRect(visible))
                assertTrue(visible.height() > 0)
                all.filterIsInstance<ScrollView>().first().scrollTo(0, 0)
            }
        }
    }

    @Test fun futureDateBlocksWritesAndNavigationKeepsExistingDestinations() {
        val habit = seed("날짜별 운동", "exercise")
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            await(scenario) { it.any { view -> view.contentDescription?.startsWith("${habit.name}, 오늘") == true } }
            scenario.onActivity { activity ->
                views(activity).first { it.contentDescription == "날짜 선택" }.performClick()
            }
            device.waitForIdle()
            val day = getToday().plus(1)
            val datePrefix = String.format(java.util.Locale.US, "%04d-%02d-%02d", day.year, day.month, day.day)
            if (!device.hasObject(androidx.test.uiautomator.By.descStartsWith(datePrefix))) {
                requireNotNull(device.findObject(androidx.test.uiautomator.By.desc("다음 달"))).click()
            }
            requireNotNull(device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.descStartsWith(datePrefix)), 5000)).click()
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(android.R.id.button1))
                .perform(androidx.test.espresso.action.ViewActions.click())
            await(scenario) { it.any { view -> view.contentDescription?.startsWith("${habit.name}, ") == true && !view.isEnabled } }
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
            scenario.onActivity { activity -> views(activity).first { it.contentDescription == "오늘, 선택됨" }.performClick() }
            await(scenario) { it.any { view -> view.contentDescription?.startsWith("${habit.name}, 오늘") == true && view.isEnabled } }
            scenario.onActivity { activity -> views(activity).first { it.contentDescription == "설정" }.performClick() }
            device.waitForIdle()
            assertNotNull(device.findObject(androidx.test.uiautomator.By.text("PC 연결")))
            device.pressBack()
        }
    }

    @Test fun scrolledWeekAndFiltersKeepGeometryAndLiveActions() {
        val habit = seed("고정 영역 운동", "exercise")
        seed("고정 영역 생활", "life")
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            await(scenario) { it.any { view -> view.contentDescription?.startsWith("${habit.name}, 오늘") == true } }
            lateinit var week: View
            lateinit var filters: View
            lateinit var original: View
            scenario.onActivity { activity ->
                val all = views(activity)
                week = all.first { it.tag == "a-selected-week" }
                filters = all.first { it.tag == "a-routine-context" }
                original = check(all, habit.name)
                all.filterIsInstance<ScrollView>().first().scrollTo(0, 10000)
            }
            device.waitForIdle()
            scenario.onActivity { activity ->
                val all = views(activity)
                assertSame(week, all.first { it.tag == "a-selected-week" })
                assertSame(filters, all.first { it.tag == "a-routine-context" })
                val weekRect = android.graphics.Rect()
                val filterRect = android.graphics.Rect()
                assertTrue(week.getGlobalVisibleRect(weekRect))
                assertTrue(filters.getGlobalVisibleRect(filterRect))
                val density = activity.resources.displayMetrics.density
                assertTrue("Week must remain fully visible", weekRect.height() >= 48 * density)
                assertEquals("Aligned horizontal gutters", weekRect.left, filterRect.left)
                val title = all.filterIsInstance<TextView>().first { it.text.toString() == "바로 체크하기" }
                val titleRect = android.graphics.Rect()
                assertTrue(title.getGlobalVisibleRect(titleRect))
                assertTrue("Week must not cover the heading", titleRect.top >= weekRect.bottom)
                assertTrue(all.any { it === original })
                original.performClick()
            }
            await(scenario) { it.any { view -> view.contentDescription?.startsWith("${habit.name}, 오늘 완료,") == true && !view.contentDescription.toString().contains("저장 중") } }
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            scenario.onActivity { activity -> views(activity).filterIsInstance<ScrollView>().first().scrollTo(0, 0) }
            device.waitForIdle()
            scenario.onActivity { activity ->
                val all = views(activity)
                assertSame(week, all.first { it.tag == "a-selected-week" })
                assertSame(filters, all.first { it.tag == "a-routine-context" })
                all.first { it.contentDescription == "날짜 선택" }.performClick()
            }
            device.waitForIdle()
            assertNotNull(device.findObject(androidx.test.uiautomator.By.desc("다음 달")))
            device.pressBack()
        }
    }

    @Test fun captureLargeTypeAndPureBlack() {
        val scale = device.executeShellCommand("settings get system font_scale").trim().toFloatOrNull() ?: 1f
        val black = app.preferences.isPureBlackEnabled
        repo.installStarter(app.modelFactory, app.habitList)
        try {
            device.executeShellCommand("settings put system font_scale 1.3")
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                await(scenario) { it.filterIsInstance<ShowcaseAreaCard>().any { card -> card.contentDescription.toString().contains("등록된 운동 4개") } }
                shot("large-top")
                scenario.onActivity { activity -> views(activity).filterIsInstance<ScrollView>().first().scrollTo(0, 600) }
                device.waitForIdle(); shot("large-list")
            }
            device.executeShellCommand("settings put system font_scale 1.0")
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            app.preferences.isPureBlackEnabled = true
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                await(scenario) { it.filterIsInstance<ShowcaseAreaCard>().any { card -> card.contentDescription.toString().contains("등록된 운동 4개") } }
                shot("black")
                scenario.onActivity { activity ->
                    val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                    assertEquals(android.graphics.Color.BLACK, (root.background as android.graphics.drawable.ColorDrawable).color)
                }
            }
        } finally {
            app.preferences.isPureBlackEnabled = black
            device.executeShellCommand("settings put system font_scale $scale")
        }
    }

    @Test fun captureLightDarkEmptyAndLongNames() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            await(scenario) { it.filterIsInstance<TextView>().any { label -> label.text.toString() == "기본 루틴 추가" } }
            shot("empty")
        }
        repo.installStarter(app.modelFactory, app.habitList)
        seed("저녁 식사 뒤 가볍게 걸으며 오늘 하루의 몸과 마음을 돌아보는 생활 루틴", "life")
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            await(scenario) { it.filterIsInstance<ShowcaseAreaCard>().any { card -> card.contentDescription.toString().contains("등록된 운동 4개") } }
            shot("light")
            scenario.onActivity { activity -> views(activity).filterIsInstance<ShowcaseAreaCard>().first { it.area == "life" }.performClick() }
            device.waitForIdle(); shot("long-name")
        }
        app.preferences.theme = ThemeSwitcher.THEME_DARK
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            await(scenario) { it.filterIsInstance<ShowcaseAreaCard>().any { card -> card.contentDescription.toString().contains("등록된 운동 4개") } }
            shot("dark")
        }
    }
}
