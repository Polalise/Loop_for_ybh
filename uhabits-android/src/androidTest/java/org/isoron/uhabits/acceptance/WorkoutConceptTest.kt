/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Real emulator UI evidence; disposable .quality package only. */
class WorkoutConceptTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val dir get() = File(context.getExternalFilesDir(null), "workout-concepts").apply { mkdirs() }
    @Before fun setup() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(android.os.Build.FINGERPRINT.contains("generic"))
        runBlocking { PcSync.get(context).disconnect() }
        app.habitList.removeAll(); repo.installStarter(app.modelFactory, app.habitList)
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.0")
    }
    @After fun cleanup() { device.executeShellCommand("settings put system font_scale 1.0"); app.preferences.theme = ThemeSwitcher.THEME_LIGHT }
    private fun shot(name: String) {
        device.waitForIdle(); SystemClock.sleep(250)
        assertTrue(device.takeScreenshot(File(dir, "$name.png")))
        device.dumpWindowHierarchy(File(dir, "$name.xml"))
    }
    private fun tap(label: String) { requireNotNull(device.wait(Until.findObject(By.text(label)), 5000)) { label }.click(); device.waitForIdle() }
    private fun tab(label: String) {
        if (label in listOf("동작", "휴식·강도", "점검·메모"))
            onView(withContentDescription(org.hamcrest.Matchers.startsWith(label))).perform(scrollTo(), click())
        else requireNotNull(device.wait(Until.findObject(By.descStartsWith(label)), 5000)) { label }.click()
        device.waitForIdle()
    }
    private fun open(name: String) {
        if (!device.wait(Until.hasObject(By.text(name)), 5000))
            assertTrue(UiScrollable(UiSelector().className("android.widget.ScrollView")).setAsVerticalList().scrollTextIntoView(name))
        tap(name); assertTrue(device.wait(Until.hasObject(By.desc("상세 닫기")), 5000))
    }
    @Test fun recordsDatesMemoAndFiveConceptScreens() {
        val lower = app.habitList.first { it.name == "화 · 하체 A" }
        val upper = app.habitList.first { it.name == "목 · 상체 B" }
        val original = lower.description
        val yesterday = getToday().minus(1)
        lower.originalEntries.add(Entry(yesterday, Entry.YES_MANUAL, "스쿼트 자세를 천천히 확인했어요.\n다음에는 동작 속도를 일정하게 유지하기.")); lower.recompute()
        ActivityScenario.launch(TodayActivity::class.java).use {
            open(lower.name); tab("기록·메모")
            assertTrue(device.hasObject(By.text("선택한 날의 메모"))); assertTrue(device.hasObject(By.text("메모 쓰기")))
            shot("01-records-empty")
            requireNotNull(device.findObject(By.desc("이전 날 기록"))).click(); device.waitForIdle()
            assertTrue(device.hasObject(By.textContains("스쿼트 자세를")))
            assertTrue(device.hasObject(By.text("완료 취소")))
            shot("02-records-filled")
            tap("메모 수정")
            val input = requireNotNull(device.wait(Until.findObject(By.desc("운동·루틴 메모")), 5000))
            input.text = "날짜 선택 후 수정한 메모"
            tap("저장")
            assertTrue(device.wait(Until.gone(By.desc("운동·루틴 메모")), 10000))
            assertTrue(device.wait(Until.hasObject(By.text("날짜 선택 후 수정한 메모")), 5000))
            assertEquals("날짜 선택 후 수정한 메모", lower.originalEntries.get(yesterday).notes)
            assertEquals(Entry.UNKNOWN, lower.originalEntries.get(getToday()).value)
            assertEquals(Entry.YES_MANUAL, lower.originalEntries.get(yesterday).value)
            tap("메모 수정"); requireNotNull(device.wait(Until.findObject(By.desc("운동·루틴 메모")), 5000)).text = "취소할 메모"; tap("취소")
            assertTrue(device.wait(Until.hasObject(By.text("날짜 선택 후 수정한 메모")), 5000))
            requireNotNull(device.findObject(By.desc("상세 닫기"))).click(); device.waitForIdle()
            open(upper.name)
            requireNotNull(device.findObject(By.descStartsWith("밴드 보조 풀업,"))).click(); device.waitForIdle()
            shot("03-exercise-expanded")
            assertTrue(device.hasObject(By.textContains("3세트 × 3~5회")))
            // Scroll back to the section navigation after a long exercise is expanded.
            tab("휴식·강도"); shot("04-rest-guide")
            assertTrue(device.hasObject(By.text("세트 간 휴식")))
            tab("점검·메모"); shot("05-review-memo-example")
            assertFalse(device.hasObject(By.textStartsWith("미완료:")))
            assertTrue(device.hasObject(By.text("운동 후 돌아보기")))
            onView(withText("예시 복사")).perform(scrollTo(), click())
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            assertTrue(clipboard.primaryClip!!.getItemAt(0).text.contains("통증·특이사항:"))
            onView(withText("나머지 점검 질문 · 펼치기")).perform(scrollTo(), click())
            assertEquals(original, lower.description)
            assertEquals("날짜 선택 후 수정한 메모", lower.originalEntries.get(yesterday).notes)
        }
    }
    @Test fun allRoutinesDarkAndLargeTextPreserveFixedActions() {
        app.preferences.theme = ThemeSwitcher.THEME_DARK
        ActivityScenario.launch(TodayActivity::class.java).use {
            listOf("월 · 상체 A", "화 · 하체 A", "목 · 상체 B", "토 · 하체 B").forEachIndexed { index, name ->
                open(name); tab("기록·메모"); shot("dark-$index-records")
                assertTrue(device.hasObject(By.text("상태")))
                requireNotNull(device.findObject(By.desc("상세 닫기"))).click(); device.waitForIdle()
            }
        }
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.3")
        ActivityScenario.launch(TodayActivity::class.java).use {
            open("화 · 하체 A"); tab("기록·메모"); shot("large-records")
            assertTrue(device.hasObject(By.text("완료로 기록")))
            onView(withText("메모 쓰기")).perform(scrollTo(), click()); shot("large-memo")
            tap("취소"); tab("운동 안내"); tab("점검·메모"); shot("large-review")
            assertTrue(device.hasObject(By.text("완료로 기록")))
        }
    }
}
