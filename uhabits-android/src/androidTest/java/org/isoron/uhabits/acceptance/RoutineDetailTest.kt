/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.test.espresso.contrib.PickerActions
import androidx.test.espresso.matcher.ViewMatchers.withClassName
import androidx.test.espresso.matcher.ViewMatchers.withId
import org.hamcrest.Matchers.equalTo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Run only on the disposable emulator: fixtures intentionally replace its local habits. */
class RoutineDetailTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private fun tap(text: String) {
        if (text == "메모 작성·수정") {
            onView(org.hamcrest.Matchers.anyOf(withText("메모 수정"), withText("메모 쓰기"), withText(text))).perform(scrollTo(), click())
            device.waitForIdle(); return
        }
        val actual = text
        val target = device.wait(Until.findObject(By.text(actual).enabled(true)), 1000)
        if (target != null && actual !in listOf("월 · 상체 A", "화 · 하체 A", "목 · 상체 B", "토 · 하체 B"))
            onView(withText(actual)).perform(click())
        else onView(withText(actual)).perform(scrollTo(), click())
        device.waitForIdle()
    }
    private fun open(name: String) {
        scrollHomeTo(name)
        tap(name)
        val opened = device.wait(Until.hasObject(By.desc("상세 닫기")), 5000)
        if (!opened) {
            shot("open-failed")
            device.dumpWindowHierarchy(File(context.getExternalFilesDir(null), "detail-open-failed.xml"))
        }
        assertTrue("Routine detail opened", opened)
    }
    private fun scrollHomeTo(name: String) {
        if (!device.hasObject(By.text(name))) {
            assertTrue(device.wait(Until.hasObject(By.clazz("android.widget.ScrollView")), 5000))
            assertTrue(UiScrollable(UiSelector().className("android.widget.ScrollView")).setAsVerticalList().scrollTextIntoView(name))
        }
    }
    private fun shot(name: String) {
        device.waitForIdle()
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "detail-$name.png")))
    }
    private fun bottom() {
        repeat(5) { device.swipe(540, 1350, 540, 650, 25); device.waitForIdle() }
    }
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun assertMemoActionsAboveKeyboard() {
        val keyboard = requireNotNull(device.wait(Until.findObject(By.pkg("com.android.inputmethod.latin")), 5000)).visibleBounds
        listOf("저장", "취소").forEach { label ->
            val bounds = requireNotNull(device.wait(Until.findObject(By.text(label)), 5000)).visibleBounds
            assertTrue("$label must stay above the IME: $bounds vs $keyboard", bounds.height() > 0 && bounds.bottom <= keyboard.top)
        }
    }
    private fun tab(label: String) {
        if (label in listOf("동작", "휴식·강도", "점검·메모")) {
            onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription(org.hamcrest.Matchers.startsWith(label))).perform(androidx.test.espresso.action.ViewActions.scrollTo(), click())
            return
        }
        requireNotNull(device.wait(Until.findObject(By.descStartsWith(label)), 3000)).click()
        assertTrue(device.wait(Until.hasObject(By.desc("$label, 선택됨")), 3000))
    }
    private fun pickDay(day: org.isoron.platform.time.LocalDate) {
        requireNotNull(device.wait(Until.findObject(By.desc("날짜 선택")), 3000)).click()
        onView(withClassName(equalTo(android.widget.DatePicker::class.java.name))).perform(PickerActions.setDate(day.year, day.month, day.day))
        onView(withId(android.R.id.button1)).perform(click())
        device.waitForIdle()
    }
    private fun saved(name: String, state: String) {
        val prefix = java.util.regex.Pattern.quote("$name, 오늘 $state,")
        val selector = By.desc(java.util.regex.Pattern.compile("^$prefix(?!.*저장 중).*"))
        val settled = device.wait(Until.hasObject(selector), 15000)
        if (!settled) {
            shot("save-failed")
            device.dumpWindowHierarchy(File(context.getExternalFilesDir(null), "detail-save-failed.xml"))
        }
        assertTrue("$name saved as $state", settled)
    }
    @Before fun setup() {
        require(context.packageName == "org.isoron.uhabits.quality") { "Disposable quality application only" }
        require(android.os.Build.FINGERPRINT.contains("generic")) { "Emulator only" }
        runBlocking { PcSync.get(context).disconnect() }
        repo.upgradeWorkoutProgram(app.modelFactory, app.habitList)
        app.habitList.removeAll()
        repo.installStarter(app.modelFactory, app.habitList)
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
    }

    @Test fun workoutDisclosurePinnedActionsAndRecordingPreserveNotes() {
        val habit = app.habitList.first { it.name == "월 · 상체 A" }
        val source = habit.description
        habit.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "기존 운동 메모"))
        habit.recompute()
        ActivityScenario.launch(TodayActivity::class.java).use {
            open(habit.name)
            assertTrue(device.hasObject(By.desc("동작, 선택됨")))
            assertFalse(device.hasObject(By.textContains("처음에는 실패 직전")))
            val footer = requireNotNull(device.findObject(By.text("완료로 기록"))).visibleBounds
            shot("light")
            requireNotNull(device.findObject(By.descStartsWith("밴드 보조 풀업,"))).click()
            assertTrue(device.wait(Until.hasObject(By.textContains("처음에는 실패 직전")), 3000))
            assertTrue("Expanded rest guidance must enter the viewport", device.wait(Until.hasObject(By.text("세트 간 휴식 2~3분")), 5000))
            assertTrue(device.hasObject(By.text("상태")))
            shot("guidance")
            requireNotNull(device.findObject(By.descStartsWith("밴드 보조 풀업,"))).click()
            tab("점검·메모")
            assertTrue(device.wait(Until.hasObject(By.desc("상세 닫기")), 5000))
            assertEquals(footer, requireNotNull(device.findObject(By.text("완료로 기록"))).visibleBounds)
            tap("기록 양식 보기 · 펼치기")
            bottom()
            assertTrue(device.hasObject(By.textContains("입력란이 아닌 작성 예시")) || device.hasObject(By.textContains("통증·특이사항:")))
            shot("bottom")
            tab("기록·메모")
            assertTrue(device.hasObject(By.text("최근 기록")))
            assertTrue(device.hasObject(By.text("기존 운동 메모")))
            assertTrue(device.hasObject(By.descStartsWith(java.text.SimpleDateFormat("M월 d일", java.util.Locale.KOREAN).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(getToday().minus(6).unixTime)))))
            shot("records")
            tap("완료로 기록")
            assertTrue(device.wait(Until.gone(By.desc("상세 닫기")), 5000))
            scrollHomeTo(habit.name)
            saved(habit.name, "완료")
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            assertEquals("기존 운동 메모", habit.originalEntries.get(getToday()).notes)
            assertEquals(source, habit.description)
            open(habit.name)
            requireNotNull(device.wait(Until.findObject(By.desc("다른 상태로 기록")), 3000)).click()
            assertFalse(device.hasObject(By.text("분류 변경")))
            tap("건너뜀")
            scrollHomeTo(habit.name)
            saved(habit.name, "건너뜀")
            assertEquals(Entry.SKIP, habit.originalEntries.get(getToday()).value)
            open(habit.name)
            tab("기록·메모")
            lateinit var detailWindow: View
            onView(isRoot()).check { view, error -> if (error != null) throw error; detailWindow = view }
            tap("메모 작성·수정")
            val input = requireNotNull(device.wait(Until.findObject(By.desc("운동·루틴 메모")), 3000))
            input.text = "수정 메모: 풀업 3세트"
            input.click()
            assertTrue(device.wait(Until.hasObject(By.pkg("com.android.inputmethod.latin")), 5000))
            shot("memo-keyboard")
            assertMemoActionsAboveKeyboard()
            // Observe real visible feedback as it appears; later idle waits may outlive it.
            val feedbackSeen = CountDownLatch(1)
            val feedbackListener = ViewTreeObserver.OnPreDrawListener {
                if (descendants(detailWindow).filterIsInstance<TextView>().any {
                    it.text == "메모를 저장했어요" && it.isShown && it.getGlobalVisibleRect(android.graphics.Rect())
                }) feedbackSeen.countDown()
                true
            }
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.runOnMainSync { detailWindow.viewTreeObserver.addOnPreDrawListener(feedbackListener) }
            try {
                onView(withText("저장")).perform(click())
                assertTrue("Visible save feedback was announced", feedbackSeen.await(5, TimeUnit.SECONDS))
            } finally {
                instrumentation.runOnMainSync { detailWindow.viewTreeObserver.removeOnPreDrawListener(feedbackListener) }
            }
            assertTrue(device.wait(Until.gone(By.desc("운동·루틴 메모")), 15000))
            assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "detail-memo-confirmation.png")))
            assertTrue(device.wait(Until.hasObject(By.desc("상세 닫기")), 5000))
            assertTrue(device.hasObject(By.desc("기록·메모, 선택됨")))
            assertTrue(device.hasObject(By.text("수정 메모: 풀업 3세트")))
            shot("memo-saved")
            assertEquals("수정 메모: 풀업 3세트", habit.originalEntries.get(getToday()).notes)
            assertEquals(Entry.SKIP, habit.originalEntries.get(getToday()).value)
            tap("메모 작성·수정")
            requireNotNull(device.wait(Until.findObject(By.desc("운동·루틴 메모")), 3000)).text = "취소한 변경"
            tap("취소")
            assertTrue(device.wait(Until.gone(By.desc("운동·루틴 메모")), 3000))
            assertTrue(device.wait(Until.hasObject(By.desc("상세 닫기")), 5000))
            assertTrue(device.hasObject(By.desc("기록·메모, 선택됨")))
            assertTrue(device.hasObject(By.text("수정 메모: 풀업 3세트")))
            assertEquals("수정 메모: 풀업 3세트", habit.originalEntries.get(getToday()).notes)
        }
    }

    @Test fun genericNumericalAndFutureDetails() {
        val habit = app.modelFactory.buildHabit().apply {
            name = "식후 걷기와 물 마시기를 차분하게 이어가는 생활 루틴"
            description = "식사 후 편하게 걸어요.\n\n나만의 메모를 그대로 유지해요."
            type = HabitType.NUMERICAL
            targetValue = 100.0
            unit = "ml"
            app.habitList.add(this)
        }
        // Keep the long-name numerical fixture visible without changing the production home.
        app.habitList.filter { it.uuid != habit.uuid }.forEach { it.isArchived = true; app.habitList.update(it) }
        ActivityScenario.launch(TodayActivity::class.java).use {
            open(habit.name)
            assertTrue(device.hasObject(By.text("루틴 안내")))
            assertTrue(device.hasObject(By.text("나만의 메모를 그대로 유지해요.")))
            assertTrue(device.hasObject(By.text("수치·메모 입력")))
            assertFalse(device.hasObject(By.text("완료로 기록")))
            shot("generic-numeric")
            requireNotNull(device.findObject(By.desc("상세 닫기"))).click()
            assertTrue(device.wait(Until.gone(By.desc("상세 닫기")), 3000))
            val day = getToday().plus(1)
            pickDay(day)
            assertTrue(device.wait(Until.hasObject(By.descContains("미래 · 기록 전")), 5000))
            open(habit.name)
            assertTrue(device.hasObject(By.text("예정된 날짜예요. 기록은 당일부터 할 수 있어요.")))
            assertFalse(device.hasObject(By.text("수치·메모 입력")))
            tab("기록·메모")
            assertFalse(device.hasObject(By.text("메모 작성·수정")))
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(day).value)
        }
    }

    @Test fun darkAndLargeTextKeepActionsVisible() {
        val before = device.executeShellCommand("settings get system font_scale").trim()
        try {
            device.executeShellCommand("settings put system font_scale 1.3")
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            ActivityScenario.launch(TodayActivity::class.java).use {
                open("월 · 상체 A")
                assertTrue(device.hasObject(By.text("완료로 기록")))
                shot("dark-large")
                bottom()
                assertTrue(device.wait(Until.hasObject(By.desc("상세 닫기")), 5000))
                assertTrue(device.hasObject(By.text("완료로 기록")))
                shot("dark-large-bottom")
                tab("기록·메모")
                onView(withText("최근 기록")).perform(scrollTo())
                assertTrue(device.hasObject(By.text("최근 기록")))
                shot("dark-large-records")
                tap("메모 작성·수정")
                requireNotNull(device.wait(Until.findObject(By.desc("운동·루틴 메모")), 5000)).click()
                assertMemoActionsAboveKeyboard()
                shot("dark-large-memo-keyboard")
                onView(withText("취소")).perform(click())
                assertTrue(device.wait(Until.gone(By.desc("운동·루틴 메모")), 5000))
            }
        } finally {
            device.executeShellCommand("settings put system font_scale ${before.toFloatOrNull() ?: 1.0f}")
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        }
    }

    @Test fun checkedItemsAndExampleMemoShortcut() {
        val habit = app.habitList.first { it.name == "월 · 상체 A" }
        habit.description += "\n\n7. 준비 점검\n\n- [x] 물 준비\n- [ ] 운동화 준비"
        app.habitList.update(habit)
        ActivityScenario.launch(TodayActivity::class.java).use {
            open(habit.name)
            tab("점검·메모")
            tap("준비 점검 · 펼치기")
            bottom()
            assertTrue(device.hasObject(By.textContains("완료: 물 준비")))
            assertTrue(device.hasObject(By.textContains("미완료: 운동화 준비")))
            shot("checklist")
            tap("준비 점검 · 접기")
            tap("기록 양식 보기 · 펼치기")
            bottom()
            val memoLabel = java.text.SimpleDateFormat("M월 d일", java.util.Locale.KOREAN).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(getToday().unixTime)) + " 메모 쓰기"
            onView(withText(memoLabel)).perform(scrollTo())
            val exampleButton = requireNotNull(device.findObject(By.text(memoLabel))).visibleBounds
            tap(memoLabel)
            assertTrue(device.wait(Until.hasObject(By.desc("운동·루틴 메모")), 3000))
            shot("memo-editor")
            tap("취소")
            assertTrue(device.wait(Until.gone(By.desc("운동·루틴 메모")), 3000))
            assertTrue(device.hasObject(By.desc("운동 안내, 선택됨")))
            assertEquals(exampleButton, requireNotNull(device.findObject(By.text(memoLabel))).visibleBounds)
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
        }
    }

    @Test fun pastDayMemoKeepsTodayAndReturnsToSameDetail() {
        val habit = app.habitList.first { it.name == "월 · 상체 A" }
        val past = getToday().minus(1)
        habit.originalEntries.add(Entry(past, Entry.SKIP, "어제 메모"))
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "오늘 메모"))
        habit.recompute()
        ActivityScenario.launch(TodayActivity::class.java).use {
            scrollHomeTo(habit.name)
            pickDay(past)
            open(habit.name)
            tab("기록·메모")
            assertTrue(device.hasObject(By.text("어제 메모")))
            tap("메모 작성·수정")
            requireNotNull(device.wait(Until.findObject(By.desc("운동·루틴 메모")), 3000)).text = "어제 수정 메모"
            tap("저장")
            assertTrue(device.wait(Until.gone(By.desc("운동·루틴 메모")), 15000))
            val returned = device.wait(Until.hasObject(By.desc("상세 닫기")), 5000)
            if (!returned) {
                shot("past-return-failed")
                device.dumpWindowHierarchy(File(context.getExternalFilesDir(null), "detail-past-return-failed.xml"))
            }
            assertTrue("Past-day memo must return to its existing detail", returned)
            assertTrue(device.hasObject(By.desc("기록·메모, 선택됨")))
            assertTrue(device.hasObject(By.text("어제 수정 메모")))
            assertEquals(Entry.SKIP, habit.originalEntries.get(past).value)
            assertEquals("어제 수정 메모", habit.originalEntries.get(past).notes)
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
            assertEquals("오늘 메모", habit.originalEntries.get(getToday()).notes)
        }
    }

    @Test fun exerciseCardOpensScheduledWorkoutOrHonestSelection() {
        ActivityScenario.launch(TodayActivity::class.java).use {
            val card = requireNotNull(device.wait(Until.findObject(By.descStartsWith("운동, 등록된 운동 4개")), 5000))
            card.click()
            device.waitForIdle()
            if (app.habitList.any { RoutineRepository.isWorkoutDue(it.uuid, getToday()) }) {
                assertTrue(device.wait(Until.hasObject(By.desc("상세 닫기")), 5000))
                assertTrue(device.hasObject(By.desc("동작, 선택됨")))
                assertTrue(device.hasObject(By.text(java.util.regex.Pattern.compile("[월화목토] · [상하]체 [AB]"))))
                assertFalse(device.hasObject(By.textContains("50%")))
            } else {
                assertTrue(device.wait(Until.hasObject(By.text("운동 선택")), 5000))
                tap("월 · 상체 A")
                assertTrue(device.wait(Until.hasObject(By.desc("상세 닫기")), 5000))
            }
            shot("showcase-entry")
        }
    }
}
