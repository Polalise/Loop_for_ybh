/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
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
import org.isoron.uhabits.activities.today.*
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.*
import org.isoron.uhabits.utils.DatabaseUtils
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import java.io.File

/** Only the disposable read-only AVD; no external services or production UI switches. */
class InteractionConceptTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private val dir get() = File(context.getExternalFilesDir(null), "interaction").apply { mkdirs() }
    @Before fun setup() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        runBlocking { PcSync.get(context).disconnect() }
        app.habitList.removeAll(); repo.ensureProjectCategory()
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.0")
        device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
    }
    @After fun cleanup() {
        DatabaseUtils.openDatabase().execSQL("DROP TRIGGER IF EXISTS interaction_fail_save")
    }
    private fun tap(label: String) {
        requireNotNull(device.wait(Until.findObject(By.text(label).enabled(true)), 6000)) { "Missing $label" }.click()
        device.waitForIdle()
    }
    private fun shot(name: String) {
        device.waitForIdle(); SystemClock.sleep(300)
        assertTrue(device.takeScreenshot(File(dir, "$name.png")))
        device.dumpWindowHierarchy(File(dir, "$name.xml"))
    }
    private fun waitSaved(check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 10000
        while (!check() && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
        assertTrue("record saved", check())
    }
    private fun project(scenario: ActivityScenario<TodayActivity>) {
        val end = SystemClock.uptimeMillis() + 10000
        var clicked = false
        while (!clicked && SystemClock.uptimeMillis() < end) {
            scenario.onActivity { activity ->
                val card = all(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().firstOrNull { it.area == "project" && !it.contentDescription.toString().contains("불러오는 중") }
                if (activity.findViewById<View>(R.id.loop_startup) == null && card != null) { card.performClick(); clicked = true }
            }
            if (!clicked) SystemClock.sleep(80)
        }
        assertTrue(clicked)
    }
    @Test fun numericContextKeyboardCancelAndSave() {
        val habit = app.modelFactory.buildHabit().apply {
            name = "집중 시간"; type = HabitType.NUMERICAL; unit = "분"; targetValue = 60.0
            app.habitList.add(this); repo.assign(uuid!!, "project")
            originalEntries.add(Entry(getToday(), 35000, "기획안 초안 정리")); recompute()
        }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            project(scenario)
            tap("집중 시간 입력")
            assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "value")), 5000))
            shot("01-number-open")
            assertTrue(device.hasObject(By.text("집중 시간 기록")))
            assertTrue(device.hasObject(By.text("집중 시간 (분)")))
            assertTrue(device.wait(Until.hasObject(By.pkg("com.android.inputmethod.latin")), 5000))
            val keyboard = requireNotNull(device.findObject(By.pkg("com.android.inputmethod.latin"))).visibleBounds
            for (label in listOf("취소", "저장")) {
                val bounds = requireNotNull(device.findObject(By.text(label))).visibleBounds
                assertTrue("$label above keyboard", bounds.height() > 0 && bounds.bottom <= keyboard.top)
            }
            shot("01-number-light")
            device.findObject(By.res(context.packageName, "value")).text = "42.125"
            tap("취소")
            assertEquals(35000, habit.originalEntries.get(getToday()).value)
            tap("집중 시간 입력")
            requireNotNull(device.wait(Until.findObject(By.res(context.packageName, "value")), 5000)).text = "42.125"
            device.findObject(By.res(context.packageName, "notes")).text = "실제 저장 검증"
            tap("저장")
            waitSaved { habit.originalEntries.get(getToday()).value == 42125 }
            assertEquals("실제 저장 검증", habit.originalEntries.get(getToday()).notes)
            assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday().minus(1)).value)
            shot("01-number-saved")
        }
    }
    @Test fun memoFailureKeepsDraftAndDirectRetryPreservesSkip() {
        val darkLarge = InstrumentationRegistry.getArguments().getString("memoDarkLarge") == "true"
        if (darkLarge) { app.preferences.theme = ThemeSwitcher.THEME_DARK; device.executeShellCommand("settings put system font_scale 1.3") }
        try {
        val habit = app.modelFactory.buildHabit().apply {
            name = "Daily review"; app.habitList.add(this); repo.assign(uuid!!, "project")
            originalEntries.add(Entry(getToday(), Entry.SKIP, "기존 메모")); recompute()
        }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            project(scenario); tap("Daily review")
            requireNotNull(device.wait(Until.findObject(By.descStartsWith("기록·메모")), 5000)).click()
            tap("메모 작성·수정")
            val input = requireNotNull(device.wait(Until.findObject(By.desc("운동·루틴 메모")), 5000))
            val draft = "오늘은 집중이 잘 됐어요.\n내일은 오전에 먼저 시작하기."
            input.text = draft
            if (darkLarge) { input.click(); assertTrue(device.wait(Until.hasObject(By.pkg("com.android.inputmethod.latin")), 5000)) }
            shot(if (darkLarge) "02-memo-generic-dark-large" else "02-memo-generic-light")
            DatabaseUtils.openDatabase().execSQL("CREATE TRIGGER interaction_fail_save BEFORE INSERT ON Repetitions BEGIN SELECT RAISE(FAIL,'isolated interaction test'); END")
            tap("저장")
            assertTrue(device.wait(Until.hasObject(By.text("메모를 저장하지 못했어요")), 5000))
            assertEquals(draft, device.findObject(By.desc("운동·루틴 메모")).text)
            assertTrue(device.hasObject(By.text("다시 저장").enabled(true)))
            if (darkLarge) {
                // Saving disables the editor and Android dismisses IME; use the actual recovery action to resume typing.
                tap("계속 편집")
                val keyboard = requireNotNull(device.wait(Until.findObject(By.pkg("com.android.inputmethod.latin")), 5000)).visibleBounds
                listOf("다시 저장", "계속 편집").forEach { label -> val bounds = requireNotNull(device.findObject(By.text(label))).visibleBounds; assertTrue("$label above IME", bounds.height() > 0 && bounds.bottom <= keyboard.top) }
            }
            shot(if (darkLarge) "02-memo-failure-dark-large" else "02-memo-failure-light")
            DatabaseUtils.openDatabase().execSQL("DROP TRIGGER interaction_fail_save")
            tap("다시 저장")
            assertTrue(device.wait(Until.gone(By.desc("운동·루틴 메모")), 10000))
            assertEquals(draft, habit.originalEntries.get(getToday()).notes)
            assertEquals(Entry.SKIP, habit.originalEntries.get(getToday()).value)
            val returned = device.wait(Until.hasObject(By.desc("기록·메모, 선택됨")), 5000)
            if (!returned) shot("02-memo-return-failed")
            assertTrue(returned)
            shot("02-memo-retry-success")
        }
        } finally { if (darkLarge) device.executeShellCommand("settings put system font_scale 1.0") }
    }
    private fun conflict(): SyncConflict {
        val hkey = "habit:comparison-fixture"
        val entry = "entry:comparison-fixture:${getToday().unixTime}"
        val habit = JSONObject().put("name", "월 · 상체 A").put("type", HabitType.YES_NO.value)
        val base = mapOf(hkey to habit, entry to JSONObject().put("value", Entry.UNKNOWN).put("notes", ""))
        val local = base + (entry to JSONObject().put("value", Entry.YES_MANUAL).put("notes", "상체 운동을 마쳤어요."))
        val remote = base + (entry to JSONObject().put("value", Entry.NO).put("notes", "운동 시간을 저녁으로 변경"))
        return try { SyncMerge.merge(base, local, remote); error("must conflict") } catch (e: SyncConflict) { e }
    }
    @Test fun actualMergePayloadComparisonDeferAndExplicitChoice() {
        val e = conflict()
        assertEquals(1, e.items.size)
        assertEquals(Entry.YES_MANUAL, e.items.first().appRecord!!.getInt("value"))
        assertEquals(Entry.NO, e.items.first().pcRecord!!.getInt("value"))
        var choice: ConflictChoice? = null
        ActivityScenario.launch(PcConnectionActivity::class.java).use { scenario ->
            scenario.onActivity { SyncConflictSheet.show(it, e) { selected -> choice = selected } }
            assertTrue(device.wait(Until.hasObject(By.text("변경 내용 확인")), 5000))
            assertFalse(device.findObject(By.text("선택한 기록 적용")).isEnabled)
            assertTrue(device.hasObject(By.text("상체 운동을 마쳤어요.")))
            assertTrue(device.hasObject(By.text("운동 시간을 저녁으로 변경")))
            tap("나중에 결정"); assertNull(choice)
            assertTrue(device.wait(Until.gone(By.text("변경 내용 확인")), 5000))
            scenario.onActivity { SyncConflictSheet.show(it, e) { selected -> choice = selected } }
            requireNotNull(device.wait(Until.findObject(By.desc("앱 기록 선택")), 5000)).click()
            assertTrue(device.findObject(By.text("선택한 기록 적용")).isEnabled)
            val pcMemo = requireNotNull(device.findObject(By.text("운동 시간을 저녁으로 변경"))).visibleBounds
            val footer = requireNotNull(device.findObject(By.text("다른 변경 사항은 함께 합쳐집니다."))).visibleBounds
            assertTrue("PC memo visible before applying a choice", pcMemo.height() >= (15 * context.resources.displayMetrics.scaledDensity).toInt() && pcMemo.bottom <= footer.top)
            shot("03-conflict-light")
            tap("선택한 기록 적용"); waitSaved { choice == ConflictChoice.APP }
        }
    }
    @Test fun compactDarkLargeTypeKeepsRecoveryAndActionsVisible() {
        val density = context.resources.displayMetrics.density
        device.executeShellCommand("wm size ${(360 * density).toInt()}x${(640 * density).toInt()}")
        device.executeShellCommand("settings put system font_scale 1.3")
        app.preferences.theme = ThemeSwitcher.THEME_DARK
        try {
            ActivityScenario.launch(PcConnectionActivity::class.java).use { scenario ->
                scenario.onActivity { SyncConflictSheet.show(it, conflict()) { } }
                assertTrue(device.wait(Until.hasObject(By.text("나중에 결정")), 5000))
                val bounds = device.findObject(By.text("나중에 결정")).visibleBounds
                assertTrue(bounds.height() >= (48 * density).toInt() && bounds.bottom <= device.displayHeight)
                shot("03-conflict-dark-large-compact")
            }
        } finally {
            device.executeShellCommand("wm size reset")
            device.executeShellCommand("settings put system font_scale 1.0")
        }
    }
    @Test fun comparisonHandlesDeletionAndNumericalNotesWithoutOverwriting() {
        val deletion = SyncConflictItem("habit:h", "삭제 경합", null, JSONObject().put("name", "유지할 이름"), null)
        assertEquals(listOf("상태" to "삭제됨"), SyncConflictSheet.fields(deletion, ConflictChoice.APP))
        val record = JSONObject().put("value", 42125).put("notes", "소수 기록")
        val numerical = SyncConflictItem("entry:h:1", "수치 경합", record, record, JSONObject().put("type", HabitType.NUMERICAL.value).put("unit", "분"))
        assertEquals("42.125 분", SyncConflictSheet.fields(numerical, ConflictChoice.PC).first().second)
        assertEquals("소수 기록", SyncConflictSheet.fields(numerical, ConflictChoice.PC)[1].second)
        val orphan = mapOf("entry:h:1" to record)
        val base = mapOf("habit:h" to JSONObject().put("name", "삭제 경합"))
        try { SyncMerge.merge(base, emptyMap(), base + orphan); fail("must guard orphan") } catch (e: SyncConflict) { assertEquals("habit:h", e.items.first().key) }
        assertEquals(emptyMap<String, JSONObject>(), SyncMerge.merge(base, emptyMap(), base + orphan, ConflictChoice.APP))
        assertTrue("entry:h:1" in SyncMerge.merge(base, emptyMap(), base + orphan, ConflictChoice.PC))
    }
}
