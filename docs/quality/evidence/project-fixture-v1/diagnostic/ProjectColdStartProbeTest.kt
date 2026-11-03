/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.platform.io.query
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
class ProjectColdStartProbeTest {
    private fun coldProbe(stage: String, initial: Set<String?>, selected: Habit? = null) {
        val db = (app.modelFactory as SQLModelFactory).database
        val rows = org.json.JSONArray()
        db.query("SELECT h.uuid,h.name,h.type,h.unit,h.target_value,m.category_id FROM Habits h LEFT JOIN RoutineHabitMeta m ON h.uuid=m.habit_uuid ORDER BY h.position,h.id") {
            rows.put(org.json.JSONObject().put("uuid", it.getText(0)).put("name", it.getText(1)).put("type", it.getInt(2)).put("unit", it.getText(3)).put("target", it.getReal(4)).put("category", it.getTextOrNull(5)))
        }
        val states = org.json.JSONArray()
        db.query("SELECT id FROM RoutineProgramState ORDER BY id") { states.put(it.getText(0)) }
        val proof = org.json.JSONObject().put("stage", stage).put("uptimeMs", SystemClock.uptimeMillis())
            .put("initialUUIDs", org.json.JSONArray(initial.toList())).put("rows", rows).put("programState", states)
            .put("selectedUUID", selected?.uuid).put("selectedType", selected?.type).put("selectedUnit", selected?.unit).put("selectedTarget", selected?.targetValue)
        File(context.getExternalFilesDir(null), "project-cold-fixture-probe.jsonl").appendText(proof.toString()+"\n")
    }

    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    @org.junit.Before fun guardQualityPackage() {
        require(context.packageName == "org.isoron.uhabits.quality") { "Disposable quality application only" }
    }
    private val app = context.component
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun await(scenario: ActivityScenario<TodayActivity>) {
        val end = SystemClock.uptimeMillis() + 15000
        do {
            var ready = false
            scenario.onActivity { activity ->
                ready = activity.findViewById<View>(R.id.loop_startup) == null && all(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().any { it.area == "project" && !it.contentDescription.toString().contains("불러오는 중") }
            }
            if (ready) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        fail("Home load timed out")
    }
    private fun openProject(scenario: ActivityScenario<TodayActivity>) {
        await(scenario)
        scenario.onActivity { activity -> all(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().first { it.area == "project" }.performClick() }
        val end = SystemClock.uptimeMillis() + 5000
        do {
            var expanded = false
            scenario.onActivity { activity ->
                val dialog = activity.javaClass.getDeclaredField("projectDialog").apply { isAccessible = true }
                    .get(activity) as? com.google.android.material.bottomsheet.BottomSheetDialog
                expanded = dialog?.isShowing == true && dialog.behavior.state ==
                    com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
            }
            if (expanded) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < end)
        fail("Project sheet did not settle before interaction")
    }
    private fun shot(name: String) {
        // Capture the settled Material sheet, rather than a frame in its opening animation.
        SystemClock.sleep(1200)
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "project-$name.png")))
    }
    private fun seed(name: String, category: String, unit: String? = null): Habit = app.modelFactory.buildHabit().apply {
        this.name = name
        if (unit != null) { type = HabitType.NUMERICAL; this.unit = unit; targetValue = 9000.0 }
        app.habitList.add(this); repo.assign(uuid!!, category)
    }
    private fun cleanup(habits: List<Habit>) { habits.forEach { repo.assign(it.uuid!!, null); app.habitList.remove(it) } }

    @Test fun projectRecordsAndDisplayModes() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        val theme = app.preferences.theme
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        repo.ensureProjectCategory()
        val task = seed("검증용 기획안 정리", "project")
        val focus = seed("검증용 집중 시간", "project", "분")
        focus.targetValue = 60.0; app.habitList.update(focus)
        task.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "보존할 프로젝트 메모")); task.recompute()
        focus.originalEntries.add(Entry(getToday(), 45000, "실제 입력")); focus.recompute()
        try {
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                openProject(scenario)
                onView(withText("매일 작업 0 / 1 완료")).check(matches(isDisplayed()))
                onView(withContentDescription(org.hamcrest.Matchers.startsWith("${task.name}, 오늘 미기록,"))).perform(click())
                val end = SystemClock.uptimeMillis() + 5000
                while (task.originalEntries.get(getToday()).value != Entry.YES_MANUAL && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                val persisted = (task.originalEntries as org.isoron.uhabits.core.models.sqlite.SQLiteEntryList)
                    .repository.findAllByHabitId(task.id!!)
                val probe = org.json.JSONObject().put("cached", task.originalEntries.get(getToday()).value)
                    .put("today", getToday().daysSince2000).put("entries", org.json.JSONArray().apply {
                        persisted.forEach { put(org.json.JSONObject().put("timestamp", it.timestamp).put("value", it.value).put("notes", it.notes)) }
                    })
                scenario.onActivity { activity ->
                    listOf("selectedDay", "currentDay").forEach { name ->
                        probe.put(name, activity.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(activity).toString())
                    }
                    probe.put("visible_text", all(activity.findViewById(android.R.id.content)).filterIsInstance<android.widget.TextView>().map { it.text.toString() }.joinToString(" | "))
                }
                File(context.getExternalFilesDir(null), "project-persisted-probe.json").writeText(probe.toString(2))
                device.takeScreenshot(File(context.getExternalFilesDir(null), "project-persisted-probe.png"))
                val saved = persisted.firstOrNull { it.timestamp == getToday().unixTime }
                assertNotNull("Actual database row must exist", saved)
                assertEquals(Entry.YES_MANUAL, saved!!.value)
                assertEquals("보존할 프로젝트 메모", saved.notes)
                assertEquals(Entry.YES_MANUAL, task.originalEntries.get(getToday()).value)
                assertEquals("보존할 프로젝트 메모", task.originalEntries.get(getToday()).notes)
                assertEquals(Entry.UNKNOWN, task.originalEntries.get(getToday().minus(1)).value)
                onView(withText("매일 작업 1 / 1 완료")).check(matches(isDisplayed()))
                shot("light")
                onView(withText("집중 시간 입력")).perform(androidx.test.espresso.action.ViewActions.scrollTo())
                onView(withText("45 분")).check(matches(isDisplayed()))
                shot("focus")
                onView(withContentDescription("프로젝트 닫기")).perform(click())
                openProject(scenario)
                onView(withText("매일 작업 1 / 1 완료")).check(matches(isDisplayed()))
            }
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            ActivityScenario.launch(TodayActivity::class.java).use { scenario -> openProject(scenario); shot("dark") }
            device.executeShellCommand("settings put system font_scale 1.3")
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                openProject(scenario); shot("large")
                onView(withText("집중 시간 입력")).perform(androidx.test.espresso.action.ViewActions.scrollTo()).check(matches(isDisplayed()))
                shot("large-focus")
            }
        } finally {
            device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1.0f}")
            app.preferences.theme = theme; cleanup(listOf(task, focus))
        }
    }

    @Test fun focusCreationAndNativeNumericEntry() {
        val initial = app.habitList.map { it.uuid }.toSet()
        require(!org.isoron.uhabits.sync.PcSync.get(context).isConfigured)
        coldProbe("before_launch", initial)
        try {
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                openProject(scenario)
                coldProbe("after_bootstrap", initial)
                onView(withText("집중 루틴 추가")).perform(androidx.test.espresso.action.ViewActions.scrollTo(), click())
                onView(withContentDescription("하루 집중 목표(분)")).perform(androidx.test.espresso.action.ViewActions.replaceText("0"))
                onView(withId(android.R.id.button1)).perform(click())
                onView(withContentDescription("하루 집중 목표(분)")).check(matches(hasErrorText("1~1440분 사이의 목표를 입력해 주세요")))
                onView(withContentDescription("하루 집중 목표(분)")).perform(androidx.test.espresso.action.ViewActions.replaceText("60"))
                onView(withId(android.R.id.button1)).perform(click())
                val end = SystemClock.uptimeMillis() + 5000
                while (app.habitList.none { it.uuid !in initial } && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                val created = app.habitList.first { it.uuid !in initial }
                coldProbe("original_selected_candidate", initial, created)
                val diagnosticEnd = SystemClock.uptimeMillis() + 5000
                while (app.habitList.none { it.uuid !in initial && it.isNumerical && repo.categoryFor(it.uuid!!) == "project" } && SystemClock.uptimeMillis() < diagnosticEnd) SystemClock.sleep(50)
                coldProbe("creation_settled", initial, created)
                assertEquals(60.0, created.targetValue, 0.0)
                assertEquals("분", created.unit)
                onView(withText("집중 시간 입력")).perform(androidx.test.espresso.action.ViewActions.scrollTo(), click())
                onView(withId(R.id.value)).perform(androidx.test.espresso.action.ViewActions.replaceText("35"))
                onView(withId(R.id.notes)).perform(androidx.test.espresso.action.ViewActions.replaceText("실제 집중 기록"))
                onView(withId(R.id.saveBtn)).perform(click())
                val saved = SystemClock.uptimeMillis() + 5000
                while (created.originalEntries.get(getToday()).value != 35000 && SystemClock.uptimeMillis() < saved) SystemClock.sleep(50)
                assertEquals(35000, created.originalEntries.get(getToday()).value)
                assertEquals("실제 집중 기록", created.originalEntries.get(getToday()).notes)
                onView(withText("35 분")).check(matches(isDisplayed()))
                shot("numeric-saved")
            }
        } finally { cleanup(app.habitList.filter { it.uuid !in initial }); coldProbe("after_original_cleanup", initial) }
    }

    @Test fun creationValidatesAndPersistsDailyRoutine() {
        val initial = app.habitList.map { it.uuid }.toSet()
        try {
            ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
                openProject(scenario)
                onView(withText("매일 작업 추가")).perform(click())
                onView(withId(android.R.id.button1)).perform(click())
                onView(withContentDescription("작업 이름")).check(matches(hasErrorText("작업 이름을 입력해 주세요")))
                onView(withContentDescription("작업 이름")).perform(androidx.test.espresso.action.ViewActions.replaceText("검증용 새 매일 작업"))
                onView(withContentDescription("설명 (선택)")).perform(androidx.test.espresso.action.ViewActions.replaceText("유지할 설명"))
                onView(withId(android.R.id.button1)).perform(click())
                val end = SystemClock.uptimeMillis() + 5000
                while (app.habitList.none { it.name == "검증용 새 매일 작업" } && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                val created = app.habitList.first { it.name == "검증용 새 매일 작업" }
                assertEquals("project", repo.categoryFor(created.uuid!!))
                assertEquals("유지할 설명", created.description)
                assertEquals(org.isoron.uhabits.core.models.Frequency.DAILY, created.frequency)
                onView(withText("검증용 새 매일 작업")).check(matches(isDisplayed()))
                shot("created")
            }
        } finally { cleanup(app.habitList.filter { it.uuid !in initial }) }
    }
}
