/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.isoron.platform.io.query
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.isoron.uhabits.utils.sres
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TodayFlowTest {
    private val app = ApplicationProvider.getApplicationContext<HabitsApplication>().component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)

    @Before fun setup() {
        require(ApplicationProvider.getApplicationContext<HabitsApplication>().packageName == "org.isoron.uhabits.quality") { "Disposable quality application only" }
        runBlocking { PcSync.get(ApplicationProvider.getApplicationContext()).disconnect() }
        repo.upgradeWorkoutProgram(app.modelFactory, app.habitList)
        clearFixtures()
    }

    @After fun clearFixtures() {
        require(ApplicationProvider.getApplicationContext<HabitsApplication>().packageName == "org.isoron.uhabits.quality") { "Disposable quality application only" }
        val fixtureIds = app.habitList.map { it.uuid!! }.toMutableSet()
        // Stable template metadata outlives removeAll and would leak changed categories to later tests.
        (app.modelFactory as SQLModelFactory).database.query("SELECT habit_uuid FROM RoutineTemplateItems WHERE template_id = 'starter'") {
            fixtureIds.add(it.getText(0))
        }
        fixtureIds.forEach { repo.assign(it, null) }
        app.habitList.removeAll()
    }
    private fun tap(label: String) {
        if (device.wait(Until.findObject(By.text(label).enabled(true)), 5000) == null) onView(withText(label)).perform(scrollTo())
        requireNotNull(device.wait(Until.findObject(By.text(label).enabled(true)), 5000)) { "Missing $label" }.click()
        device.waitForIdle()
    }
    private fun reveal(scenario: ActivityScenario<TodayActivity>, predicate: (View) -> Boolean) {
        val end = SystemClock.uptimeMillis() + 10000
        var target: View? = null
        do {
            scenario.onActivity { activity -> target = descendants(activity.findViewById(android.R.id.content)).firstOrNull(predicate) }
            if (target != null) break
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        val rendered = requireNotNull(target) { "Expected home view was not rendered" }
        onView(org.hamcrest.Matchers.sameInstance(rendered)).perform(scrollTo())
        device.waitForIdle()
    }
    private fun waitState(scenario: ActivityScenario<TodayActivity>, name: String, state: String) {
        reveal(scenario) { it.contentDescription?.startsWith("$name, 오늘 $state,") == true }
        assertTrue(device.wait(Until.hasObject(By.descStartsWith("$name, 오늘 $state,")), 5000))
        // Wait until the actual database write, rather than only its immediate optimistic feedback.
        assertTrue(device.wait(Until.gone(By.desc(java.util.regex.Pattern.compile(java.util.regex.Pattern.quote("$name, 오늘 $state,") + ".*저장 중.*"))), 5000))
    }
    private fun awaitStableState(scenario: ActivityScenario<TodayActivity>, name: String, state: String) {
        val end = SystemClock.uptimeMillis() + 10000
        do {
            var settled = false
            scenario.onActivity { activity ->
                settled = descendants(activity.findViewById(android.R.id.content)).any {
                    it.contentDescription?.startsWith("$name, 오늘 $state,") == true &&
                        !it.contentDescription.toString().contains("저장 중")
                }
            }
            if (settled) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        org.junit.Assert.fail("Entry did not settle without changing the viewport")
    }
    private fun capture(name: String) {
        device.waitForIdle()
        val directory = ApplicationProvider.getApplicationContext<HabitsApplication>().getExternalFilesDir(null)
        assertTrue(device.takeScreenshot(java.io.File(directory, "today-followup-$name.png")))
        device.dumpWindowHierarchy(java.io.File(directory, "today-followup-$name.xml"))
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
            reveal(scenario) { it is android.widget.TextView && it.text.toString() == "기본 루틴 추가" }
            tap("기본 루틴 추가"); tap("추가")
            waitState(scenario, "월 · 상체 A", "미기록")
            assertTrue(device.wait(Until.hasObject(By.text("월 · 상체 A")), 5000))
            assertEquals(4, app.habitList.count())
            tap("설정"); tap("기본 루틴"); tap("추가")
            assertEquals(4, app.habitList.count())
            val name = "월 · 상체 A"
            val selector = By.descStartsWith("$name, 오늘")
            requireNotNull(device.wait(Until.findObject(selector), 5000)).click(); waitState(scenario, name, "완료")
            val habit = app.habitList.first { it.name == name }
            assertEquals("exercise", repo.categoryFor(habit.uuid!!))
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            scenario.recreate(); waitState(scenario, name, "완료")
            requireNotNull(device.wait(Until.findObject(selector), 5000)).click(); waitState(scenario, name, "미기록")
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
            for ((label, value) in listOf("미완료" to Entry.NO, "건너뜀" to Entry.SKIP, "완료" to Entry.YES_MANUAL, "미기록" to Entry.UNKNOWN)) {
                requireNotNull(device.wait(Until.findObject(By.desc("$name, 기록과 분류 메뉴")), 5000)).click()
                tap(label); waitState(scenario, name, label)
                assertEquals(value, habit.originalEntries.get(getToday()).value)
            }
            requireNotNull(device.wait(Until.findObject(By.desc("$name, 기록과 분류 메뉴")), 5000)).click()
            assertTrue(device.wait(Until.hasObject(By.text("분류 변경")), 5000))
            capture("category-actions")
            val sheet = requireNotNull(device.findObject(By.res("org.isoron.uhabits.quality", "design_bottom_sheet")))
            val actions = requireNotNull(sheet.findObject(By.clazz(ScrollView::class.java)))
            // Scroll the actual action list; never invoke a clipped/hidden action callback.
            actions.scroll(Direction.DOWN, 0.7f)
            device.waitForIdle()
            val density = ApplicationProvider.getApplicationContext<HabitsApplication>().resources.displayMetrics.density
            val gestureEnd = SystemClock.uptimeMillis() + 5000
            do {
                if ((device.findObject(By.text("분류 변경"))?.visibleBounds?.height() ?: 0) / density >= 48f) break
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < gestureEnd)
            capture("category-actions-scrolled")
            val categoryAction = requireNotNull(device.findObject(By.text("분류 변경")))
            assertTrue("Visible category target must be at least48dp", categoryAction.visibleBounds.height() / density >= 48f)
            tap("분류 변경"); tap("생활")
            reveal(scenario) { it.contentDescription?.startsWith("생활 분류") == true }
            requireNotNull(device.wait(Until.findObject(By.descStartsWith("생활 분류")), 5000)).click()
            assertTrue(device.wait(Until.hasObject(By.text(name)), 5000))
            assertFalse(device.hasObject(By.text("화 · 하체 A")))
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
            var preservedScroll = 0
            scenario.onActivity { activity ->
                val all = descendants(activity.findViewById(android.R.id.content))
                check = all.first { it.contentDescription?.startsWith("${habit.name}, 오늘") == true }
                scroll = all.filterIsInstance<ScrollView>().first()
                scroll.scrollBy(0, 20)
                preservedScroll = scroll.scrollY
                assertTrue("Exercise a real nonzero scroll position", preservedScroll > 20)
                repeat(9) { check.performClick() }
            }
            // Observe the save without scrolling; reveal must not repair a product scroll regression.
            awaitStableState(scenario, habit.name, "완료")
            scenario.onActivity { activity ->
                assertTrue(descendants(activity.findViewById(android.R.id.content)).any { it === check })
                assertEquals(preservedScroll, scroll.scrollY)
            }
            waitState(scenario, habit.name, "완료")
            device.takeScreenshot(java.io.File(ApplicationProvider.getApplicationContext<HabitsApplication>().getExternalFilesDir(null), "redesign-many.png"))
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            assertEquals("메모 유지", habit.originalEntries.get(getToday()).notes)
            scenario.onActivity { activity ->
                assertTrue(descendants(activity.findViewById(android.R.id.content)).any { it === check })
                assertEquals(preservedScroll, scroll.scrollY)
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
            assertTrue(device.wait(Until.gone(By.descStartsWith("${h.name}, 오늘")), 5000))
            device.waitForIdle()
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
                reveal(scenario) { it is android.widget.TextView && it.text.toString() == "기본 루틴 추가" }
                assertTrue(device.wait(Until.hasObject(By.text("기본 루틴 추가")), 5000)); shot("redesign-empty")
            }
            repo.installStarter(app.modelFactory, app.habitList)
            // Workout templates no longer include a walking habit. Seed that independent fixture explicitly.
            app.modelFactory.buildHabit().apply {
                name = "식후 10분 걷기"
                app.habitList.add(this)
                repo.assign(uuid!!, "life")
            }
            app.modelFactory.buildHabit().apply { name = "저녁 식사 뒤 가볍게 걸으며 오늘 하루의 몸과 마음을 돌아보는 긴 이름의 생활 루틴"; app.habitList.add(this) }
            val h = app.habitList.first { it.name == "식후 10분 걷기" }
            h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL)); h.recompute()
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                waitState(scenario, "식후 10분 걷기", "완료")
                assertTrue(device.wait(Until.hasObject(By.text("식후 10분 걷기")), 5000))
                scenario.onActivity { activity ->
                    val all = descendants(activity.findViewById(android.R.id.content))
                    val days = all.filter { it.tag is Int }
                    assertEquals(7, days.size)
                    days.forEach { assertTrue("Date target >= 48dp", it.width / activity.resources.displayMetrics.density >= 48f) }
                    val check = all.first { it.contentDescription?.startsWith("식후 10분 걷기, 오늘") == true }
                    val node = check.createAccessibilityNodeInfo()
                    assertEquals("android.widget.CheckBox", node.className.toString())
                    assertTrue(node.isCheckable); assertTrue(node.isChecked)
                }
                shot("redesign-light")
                device.swipe(500, 1500, 500, 700, 30); device.swipe(500, 1500, 500, 700, 30); shot("redesign-long-name")
            }
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                waitState(scenario, "식후 10분 걷기", "완료")
                assertTrue(device.wait(Until.hasObject(By.text("식후 10분 걷기")), 5000)); shot("redesign-dark")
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
        for ((value, label, done) in listOf(Triple(Entry.SKIP, "건너뜀", 0), Triple(50000, "50.0 / 100.0 g", 0), Triple(120000, "120.0 / 100.0 g · 달성", 1))) {
            h.originalEntries.add(Entry(getToday(), value, "수치 메모"))
            h.recompute()
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                waitState(scenario, h.name, label)
                assertTrue(device.wait(Until.hasObject(By.descStartsWith("수치 상태, 오늘 $label,")), 5000))
                scenario.onActivity { activity -> descendants(activity.findViewById(android.R.id.content)).filterIsInstance<ScrollView>().first().scrollTo(0, 0) }
                assertTrue(device.wait(Until.hasObject(By.text("오늘 $done/1 완료")), 5000))
                capture("numeric-header-$value")
                waitState(scenario, h.name, label)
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
