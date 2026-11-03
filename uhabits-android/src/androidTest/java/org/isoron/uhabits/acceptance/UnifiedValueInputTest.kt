/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.*
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.FrequencyPickerDialog
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.today.*
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.*
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.meals.*
import org.isoron.uhabits.sync.PcSync
import org.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Real routes and IME on an isolated AVD; all values belong to this fixture. */
class UnifiedValueInputTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val store get() = MealStore.get(context)
    private val meals = mutableListOf<String>()
    private val dir get() = File(context.getExternalFilesDir(null), "unified-input").apply { mkdirs() }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    @Before fun setup() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(android.os.Build.FINGERPRINT.contains("generic"))
        runBlocking { PcSync.get(context).disconnect() }
        app.habitList.removeAll(); repo.ensureProjectCategory()
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.0")
        device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
    }
    @After fun cleanup() {
        meals.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
        app.habitList.removeAll()
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.0")
    }
    private fun shot(name: String) {
        device.waitForIdle(); SystemClock.sleep(250)
        assertTrue(device.takeScreenshot(File(dir, "$name.png")))
        device.dumpWindowHierarchy(File(dir, "$name.xml"))
    }
    private fun seed(name: String, unit: String, value: Int): Habit = app.modelFactory.buildHabit().apply {
        this.name = name; type = HabitType.NUMERICAL; this.unit = unit; targetValue = 10.0
        app.habitList.add(this); repo.assign(uuid!!, "life")
        originalEntries.add(Entry(getToday(), value, "보존할 메모")); recompute()
    }
    private fun area(scenario: ActivityScenario<TodayActivity>, name: String) {
        val end = SystemClock.uptimeMillis() + 10000
        var opened = false
        while (!opened && SystemClock.uptimeMillis() < end) {
            scenario.onActivity { activity ->
                val card = all(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().firstOrNull { it.area == name }
                if (activity.findViewById<View>(R.id.loop_startup) == null && card != null && !card.contentDescription.toString().contains("불러오는 중")) {
                    card.performClick(); opened = true
                }
            }
            if (!opened) SystemClock.sleep(50)
        }
        assertTrue(opened)
    }
    private fun actionsAboveIme(primary: String) {
        val ime = requireNotNull(device.wait(Until.findObject(By.pkg("com.android.inputmethod.latin")), 5000)).visibleBounds
        for (label in listOf("취소", primary)) {
            val button = requireNotNull(device.findObject(By.text(label))).visibleBounds
            assertTrue("$label must stay above keyboard", button.height() > 0 && button.bottom <= ime.top)
        }
    }
    @Test fun lifestyleValuesAndMemoUseTheReferenceWithoutWritingOnCancel() {
        val habits = listOf(seed("걸음 수", "걸음", 6420000), seed("체중", "kg", 67250), seed("수면", "시간", 7500))
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            area(scenario, "life")
            for ((index, action) in listOf("걸음 수 입력", "체중 기록", "수면 기록").withIndex()) {
                onView(withText(action)).perform(scrollTo(), click())
                onView(withId(R.id.value)).perform(click())
                actionsAboveIme("저장"); shot("0${index + 1}-${listOf("steps", "weight", "sleep")[index]}")
                if (index == 2) {
                    onView(withId(R.id.notes)).perform(scrollTo(), click(), replaceText("취소할 수면 메모"))
                    actionsAboveIme("저장"); shot("04-sleep-memo-keyboard")
                }
                onView(withText("취소")).perform(click())
                assertEquals("보존할 메모", habits[index].originalEntries.get(getToday()).notes)
            }
            assertEquals(6420000, habits[0].originalEntries.get(getToday()).value)
            assertEquals(67250, habits[1].originalEntries.get(getToday()).value)
            assertEquals(7500, habits[2].originalEntries.get(getToday()).value)
        }
    }
    @Test fun legacyWidgetRouteUsesSameSheetAndExplicitCancelKeepsNotes() {
        val habit = seed("집중 시간", "분", 35125)
        val intent = Intent(context, ListHabitsActivity::class.java).apply {
            action = ListHabitsActivity.ACTION_EDIT; putExtra("habit", habit.id!!); putExtra("timestamp", getToday().unixTime)
        }
        ActivityScenario.launch<ListHabitsActivity>(intent).use {
            assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "value")), 7000))
            onView(withId(R.id.value)).perform(click()); actionsAboveIme("저장"); shot("05-legacy-record-keyboard")
            closeSoftKeyboard(); shot("23-legacy-record-no-keyboard")
            onView(withId(R.id.notes)).perform(scrollTo(), replaceText("명시적으로 취소할 메모"))
            onView(withText("취소")).perform(click())
            assertEquals("보존할 메모", habit.originalEntries.get(getToday()).notes)
            assertEquals(35125, habit.originalEntries.get(getToday()).value)
        }
    }
    private fun meal(): String {
        val id = store.create("2026-10-28"); meals.add(id)
        store.save(id, store.get(id)!!.payload!!.put("title", "입력 통일 검증").put("items", JSONArray().put(JSONObject()
            .put("name", "현미밥").put("grams", 150.125).put("kcal_per_100g", 150.25).put("source", "검증용 입력"))))
        return id
    }
    private fun openFood(id: String) = ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", "2026-10-28")).also {
        onView(withText(startsWith("입력 통일 검증 ·"))).perform(scrollTo(), click())
        onView(withContentDescription("현미밥 수정·삭제")).perform(scrollTo(), click())
    }
    @Test fun projectFoodAndFrequencyShareLabeledFieldsAndFixedActions() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            area(scenario, "project")
            onView(withText("집중 루틴 추가")).perform(scrollTo(), click())
            onView(withContentDescription("하루 집중 목표(분)")).perform(click(), replaceText("60"))
            actionsAboveIme("추가"); shot("06-focus-goal-keyboard")
            onView(withContentDescription("하루 집중 목표(분)")).perform(replaceText("0"))
            onView(withText("추가")).perform(click()); shot("21-focus-goal-error")
            onView(withText("취소")).perform(click()); device.pressBack()
            scenario.onActivity { FrequencyPickerDialog(2, 7).show(it.supportFragmentManager, "uniform-frequency") }
            closeSoftKeyboard(); shot("10-frequency")
            onView(withId(R.id.xTimesPerWeekTextView)).perform(replaceText("9"))
            onView(withId(android.R.id.button1)).perform(click()); shot("11-frequency-inline-error")
            assertEquals(0, app.habitList.size())
        }
        val id = meal(); val original = store.get(id)!!.payload!!.toString()
        openFood(id).use {
            closeSoftKeyboard(); shot("07-food-values")
            onView(withContentDescription("먹은 양 (g)")).perform(scrollTo(), click())
            actionsAboveIme("반영"); shot("08-food-keyboard")
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("10001"))
            onView(withText("반영")).perform(click())
            onView(withText("0~10000g으로 입력해 주세요.")).perform(scrollTo()); shot("09-food-inline-error")
            onView(withContentDescription("먹은 양 (g)")).perform(scrollTo(), replaceText("150.125"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(scrollTo(), replaceText("1001"))
            onView(withText("반영")).perform(click())
            onView(withText("0~1000 kcal로 입력해 주세요.")).perform(scrollTo()); shot("22-food-density-error")
            onView(withText("취소")).perform(click()); assertEquals(original, store.get(id)!!.payload!!.toString())
        }
    }
    @Test fun darkLargeValueAndMultiFieldInputsKeepActionsAboveIme() {
        seed("수면", "시간", 7500)
        app.preferences.theme = ThemeSwitcher.THEME_DARK
        device.executeShellCommand("settings put system font_scale 1.3")
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            area(scenario, "life")
            onView(withText("수면 기록")).perform(scrollTo(), click())
            onView(withId(R.id.value)).perform(click()); actionsAboveIme("저장"); shot("12-sleep-dark-large")
            onView(withText("취소")).perform(click())
        }
        val id = meal()
        openFood(id).use {
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(scrollTo(), click())
            actionsAboveIme("반영"); shot("13-food-dark-large")
            onView(withText("취소")).perform(click())
            assertEquals(150.125, store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(0).getDouble("grams"), 0.0)
        }
    }
    @Test fun focusReferenceAndTextFieldsKeepTheSameDesignLanguage() {
        val habit = seed("집중 시간", "분", 35125); repo.assign(habit.uuid!!, "project")
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            area(scenario, "project")
            onView(withText("집중 시간 입력")).perform(scrollTo(), click())
            onView(withId(R.id.value)).perform(click()); actionsAboveIme("저장"); shot("14-focus-value")
            onView(withId(R.id.value)).perform(replaceText("42.125")); shot("24-focus-filled")
            onView(withId(R.id.notes)).perform(scrollTo(), click(), replaceText("저장하지 않은 기획 메모"))
            actionsAboveIme("저장"); shot("15-focus-memo-keyboard")
            onView(withText("취소")).perform(click())
            assertEquals("보존할 메모", habit.originalEntries.get(getToday()).notes)
            onView(withText("매일 작업 추가")).perform(scrollTo(), click())
            onView(withContentDescription("작업 이름")).perform(click()); actionsAboveIme("추가"); shot("16-task-name")
            onView(withText("추가")).perform(click()); shot("20-task-name-error")
            onView(withText("취소")).perform(click())
        }
        val id = meal(); val original = store.get(id)!!.payload!!.toString()
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", "2026-10-28")).use {
            onView(withText(startsWith("입력 통일 검증 ·"))).perform(scrollTo(), click())
            onView(withContentDescription(startsWith("식사 이름 변경,"))).perform(scrollTo(), click())
            onView(withContentDescription("식사 이름")).perform(click()); actionsAboveIme("저장"); shot("17-meal-title")
            onView(withContentDescription("식사 이름")).perform(replaceText(""))
            onView(withText("저장")).perform(click()); shot("19-meal-title-error")
            onView(withText("취소")).perform(click()); assertEquals(original, store.get(id)!!.payload!!.toString())
        }
        app.preferences.theme = ThemeSwitcher.THEME_DARK
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            area(scenario, "project")
            onView(withText("집중 시간 입력")).perform(scrollTo(), click())
            onView(withId(R.id.value)).perform(click()); actionsAboveIme("저장"); shot("18-focus-dark")
            onView(withText("취소")).perform(click())
        }
    }

    @Test fun foodCreationAndMissingNameUseSameSheetWithoutChangingTheMeal() {
        val id = meal(); val original = store.get(id)!!.payload!!.toString()
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", "2026-10-28")).use {
            onView(withText(startsWith("입력 통일 검증 ·"))).perform(scrollTo(), click())
            onView(withText("음식 직접 추가")).perform(scrollTo(), click())
            onView(withContentDescription("음식 이름")).perform(click())
            actionsAboveIme("반영"); shot("25-food-add")
            onView(withText("반영")).perform(click())
            onView(withText("1~100자로 입력해 주세요.")).check(matches(isDisplayed())); shot("26-food-name-error")
            onView(withText("취소")).perform(click()); assertEquals(original, store.get(id)!!.payload!!.toString())
        }
    }

}
