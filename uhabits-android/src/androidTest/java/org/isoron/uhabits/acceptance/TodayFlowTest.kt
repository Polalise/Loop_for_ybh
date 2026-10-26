/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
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
        app.habitList.removeAll()
    }
    private fun tap(label: String) {
        requireNotNull(device.wait(Until.findObject(By.text(label).enabled(true)), 5000)) { "Missing $label" }.click()
        device.waitForIdle()
    }
    private fun waitState(name: String, state: String) {
        assertTrue(device.wait(Until.hasObject(By.descStartsWith("$name, 오늘 $state,")), 5000))
        // Wait until the actual database write, rather than only its immediate optimistic feedback.
        assertTrue(device.wait(Until.gone(By.desc(java.util.regex.Pattern.compile(java.util.regex.Pattern.quote("$name, 오늘 $state,") + ".*저장 중.*"))), 5000))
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
            assertTrue(device.wait(Until.hasObject(By.text("월 · 상체 A")), 5000))
            assertEquals(4, app.habitList.count())
            tap("설정"); tap("기본 루틴"); tap("추가")
            assertEquals(4, app.habitList.count())
            val name = "월 · 상체 A"
            val selector = By.descStartsWith("$name, 오늘")
            requireNotNull(device.wait(Until.findObject(selector), 5000)).click(); waitState(name, "완료")
            val habit = app.habitList.first { it.name == name }
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            scenario.recreate(); waitState(name, "완료")
            requireNotNull(device.wait(Until.findObject(selector), 5000)).click(); waitState(name, "미기록")
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
            for ((label, value) in listOf("미완료" to Entry.NO, "건너뜀" to Entry.SKIP, "완료" to Entry.YES_MANUAL, "미기록" to Entry.UNKNOWN)) {
                requireNotNull(device.wait(Until.findObject(By.desc("$name, 기록과 분류 메뉴")), 5000)).click()
                tap(label); waitState(name, label)
                assertEquals(value, habit.originalEntries.get(getToday()).value)
            }
            requireNotNull(device.wait(Until.findObject(By.desc("$name, 기록과 분류 메뉴")), 5000)).click()
            tap("분류 변경"); tap("생활")
            tap("생활")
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
            waitState(habit.name, "미기록")
            lateinit var check: View
            lateinit var scroll: ScrollView
            scenario.onActivity { activity ->
                val all = descendants(activity.findViewById(android.R.id.content))
                check = all.first { it.contentDescription?.startsWith("${habit.name}, 오늘") == true }
                scroll = all.filterIsInstance<ScrollView>().first()
                scroll.scrollTo(0, 20)
                repeat(9) { check.performClick() }
            }
            waitState(habit.name, "완료")
            device.takeScreenshot(java.io.File(ApplicationProvider.getApplicationContext<HabitsApplication>().getExternalFilesDir(null), "redesign-many.png"))
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            assertEquals("메모 유지", habit.originalEntries.get(getToday()).notes)
            scenario.onActivity { activity ->
                assertTrue(descendants(activity.findViewById(android.R.id.content)).any { it === check })
                assertEquals(20, scroll.scrollY)
                check.performClick()
            }
            waitState(habit.name, "미기록")
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
        }
    }

    @Test fun selectedDateDoesNotChangeTodaysRecord() {
        val h = app.modelFactory.buildHabit().apply { name = "날짜 기록"; app.habitList.add(this) }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            waitState(h.name, "미기록")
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
            tap("오늘"); waitState(h.name, "미기록")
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
            ActivityScenario.launch(TodayActivity::class.java).use {
                assertTrue(device.wait(Until.hasObject(By.text("기본 루틴 추가")), 5000)); shot("redesign-empty")
            }
            repo.installStarter(app.modelFactory, app.habitList)
            app.modelFactory.buildHabit().apply { name = "저녁 식사 뒤 가볍게 걸으며 오늘 하루의 몸과 마음을 돌아보는 긴 이름의 생활 루틴"; app.habitList.add(this) }
            val h = app.habitList.first { it.name == "식후 10분 걷기" }
            h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL)); h.recompute()
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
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
            ActivityScenario.launch(TodayActivity::class.java).use {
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
                assertTrue(device.wait(Until.hasObject(By.descStartsWith("수치 상태, 오늘 $label,")), 5000))
                assertTrue(device.hasObject(By.text("오늘 $done/1 완료")))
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
