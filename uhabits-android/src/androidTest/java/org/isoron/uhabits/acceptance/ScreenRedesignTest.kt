/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.*
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.show.ShowHabitActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.activities.common.dialogs.HistoryEditorDialog
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.*
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.core.ui.views.OnDateClickedListener
import org.isoron.uhabits.meals.*
import org.isoron.uhabits.sync.PcSync
import org.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Synthetic records in disposable quality APK. Native evidence per requested route. */
class ScreenRedesignTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val dir get() = File(context.getExternalFilesDir(null), "screen-redesign").apply { mkdirs() }
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val store get() = MealStore.get(context)
    private val meals = mutableListOf<String>()
    @Before fun setup() {
        require(context.packageName == "org.isoron.uhabits.quality")
        runBlocking { PcSync.get(context).disconnect() }
        store.writableDatabase.delete("meals", null, null)
        app.habitList.removeAll(); repo.ensureProjectCategory()
        app.preferences.isShortToggleEnabled = true
        app.preferences.isFirstRun = false; app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        instrument.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ko")) }
        device.executeShellCommand("settings put system font_scale 1.0")
        device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
    }
    @After fun cleanup() {
        meals.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
        device.executeShellCommand("settings put system font_scale 1.0")
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
    }
    private fun all(v: View): List<View> = listOf(v) + if(v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun shot(name: String) {
        instrument.waitForIdleSync(); device.waitForIdle(); SystemClock.sleep(450)
        device.dumpWindowHierarchy(File(dir, "$name.xml")); SystemClock.sleep(200)
        assertTrue(device.takeScreenshot(File(dir, "$name.png")))
    }
    private fun tap(label: String) {
        val visible=device.wait(Until.findObject(By.text(label)),1500)
        if(visible!=null)visible.click() else onView(withText(label)).perform(scrollTo(),click())
        device.waitForIdle()
    }
    private fun habit(name: String, numeric: Boolean = false): Habit = app.modelFactory.buildHabit().apply {
        this.name = name; description = "실제 기록을 보존하며 확인하는 검증용 설명입니다.\n".repeat(25)
        frequency = Frequency.DAILY; type = if(numeric) HabitType.NUMERICAL else HabitType.YES_NO
        color = PaletteColor(11); unit = if(numeric) "걸음" else ""; targetValue = if(numeric) 9000.0 else 1.0
        app.habitList.add(this)
        for(i in 0..20) originalEntries.add(Entry(getToday().minus(i), if(numeric) (5000 + i * 137) * 1000 else if(i%3==0) Entry.YES_MANUAL else Entry.UNKNOWN, if(i==0) "오늘 계획을 정리했어요." else ""))
        recompute()
    }
    @Test fun formsValidateKeepDraftAndSave() {
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java).putExtra("habitType", HabitType.YES_NO.value)).use {
            shot("092-habit-new-boolean")
            onView(withId(R.id.buttonSave)).perform(click())
            onView(withText(R.string.validation_cannot_be_blank)).check { view,error ->
                if(error!=null)throw error
                val rect=android.graphics.Rect();assertTrue(view.getGlobalVisibleRect(rect))
                assertTrue("The validation line must be fully visible, not only its padding",rect.height()>=(view as android.widget.TextView).textSize.toInt())
            }
            shot("093-habit-name-validation")
            onView(withId(R.id.nameInput)).perform(click(), replaceText("오늘의 작은 실천")); shot("094-habit-name-keyboard")
            closeSoftKeyboard()
            onView(withId(R.id.notesInput)).perform(scrollTo(), click(), replaceText("하루의 계획을 돌아봐요.")); shot("101-habit-description-keyboard")
            closeSoftKeyboard(); shot("102-habit-form-bottom")
            onView(withId(R.id.buttonSave)).perform(click())
        }
        assertTrue(app.habitList.any { it.name == "오늘의 작은 실천" })
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java).putExtra("habitType", HabitType.NUMERICAL.value)).use { scenario ->
            shot("103-habit-new-numeric")
            onView(withId(R.id.nameInput)).perform(replaceText("걷기 검증")); closeSoftKeyboard()
            onView(withId(R.id.unitInput)).perform(scrollTo(), replaceText("걸음")); closeSoftKeyboard()
            onView(withId(R.id.targetInput)).perform(scrollTo(), replaceText("9000")); closeSoftKeyboard(); shot("106-habit-numeric-filled")
            scenario.recreate(); onView(withId(R.id.targetInput)).check { view, error -> if(error!=null)throw error; assertEquals("9000", (view as android.widget.EditText).text.toString()) }
            onView(withId(R.id.buttonSave)).perform(click())
        }
        val saved = app.habitList.first { it.name == "걷기 검증" }
        assertEquals(9000.0, saved.targetValue, .001)
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java).putExtra("habitId", saved.id!!)).use { shot("112-habit-existing-edit") }
    }
    @Test fun recordLibrarySelectionAndDateNotesKeepTargets() {
        val first = habit("월 · 상체 A"); val second=habit("화 · 하체 A"); habit("Daily review"); habit("걸음 수", true)
        if(repo.categories().any { it.id=="exercise" }) { repo.assign(first.uuid!!,"exercise");repo.assign(second.uuid!!,"exercise") }
        repeat(8) { habit("매일 작업 ${it+1}") }
        ActivityScenario.launch(ListHabitsActivity::class.java).use { scenario ->
            SystemClock.sleep(1000); shot("090-legacy-list"); shot("107-legacy-list-top")
            device.swipe(510,1450,510,650,25); shot("107-legacy-list-page-01")
            scenario.onActivity { it.rootView.listView.scrollToPosition(0) };SystemClock.sleep(400)
            val name = device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("월 · 상체 A.*", java.util.regex.Pattern.DOTALL))),5000)
            assertNotNull(name); name.longClick(); shot("119-selection-single")
            val second = device.findObject(By.text(java.util.regex.Pattern.compile("화 · 하체 A.*", java.util.regex.Pattern.DOTALL)))
            assertNotNull(second); second.click(); shot("119b-selection-multiple")
            scenario.onActivity { assertEquals(2,it.adapter.selected.size) }
            device.pressBack(); scenario.onActivity { assertEquals(0,it.adapter.selected.size) }
            scenario.onActivity { it.component.listHabitsBehavior.onEdit(first,getToday(),0f,0f) }
            shot("108-checkmark-popup")
            onView(withId(R.id.notes)).perform(click(), replaceText("날짜별 메모 검증"))
            // Real second tap after the sheet has window focus; capture the named IME state.
            device.findObject(By.res(context.packageName,"notes")).click()
            assertTrue("109 must show the real IME", device.wait(Until.hasObject(By.pkg("com.android.inputmethod.latin")),4000))
            shot("109-checkmark-notes-keyboard")
            closeSoftKeyboard(); scenario.recreate()
            onView(withId(R.id.notes)).check { view,error -> if(error!=null)throw error;assertEquals("날짜별 메모 검증",(view as android.widget.EditText).text.toString()) }
            shot("110-checkmark-notes-filled")
            onView(withId(android.R.id.button1)).perform(click())
            SystemClock.sleep(500)
            assertEquals("날짜별 메모 검증",first.originalEntries.get(getToday()).notes)
        }
    }
    @Test fun statisticsAndCalendarKeepOriginalEntries() {
        val boolean = habit("월 · 상체 A"); val numeric = habit("걸음 수",true)
        boolean.originalEntries.add(Entry(getToday().minus(2),Entry.SKIP,"건너뜀 상태 검증"));boolean.recompute()
        for((habit,prefix) in listOf(boolean to "111-habit-statistics",numeric to "118n-numeric-statistics")) {
            ActivityScenario.launch<ShowHabitActivity>(Intent(context,ShowHabitActivity::class.java).setData(Uri.parse(habit.uriString))).use { scenario ->
                SystemClock.sleep(800)
                onView(withId(R.id.scoreAxis)).check(androidx.test.espresso.assertion.ViewAssertions.matches(isDisplayed()))
                onView(withText(org.hamcrest.Matchers.startsWith("오늘 점수 "))).check(androidx.test.espresso.assertion.ViewAssertions.matches(isDisplayed()))
                shot(prefix)
                scenario.onActivity {
                    val axis = it.findViewById<View>(R.id.scoreAxis)
                    ((axis.parent as ViewGroup).getChildAt(1) as android.widget.HorizontalScrollView).scrollTo(0,0)
                }
                onView(withId(R.id.scoreAxis)).check(androidx.test.espresso.assertion.ViewAssertions.matches(isDisplayed()))
                shot("$prefix-score-earlier")
                scenario.onActivity {
                    val axis = it.findViewById<View>(R.id.scoreAxis)
                    ((axis.parent as ViewGroup).getChildAt(1) as android.widget.HorizontalScrollView).fullScroll(View.FOCUS_RIGHT)
                }
                for(i in 1..5) {
                    scenario.onActivity { val scroll=all(it.findViewById(android.R.id.content)).filterIsInstance<ScrollView>().first();scroll.scrollBy(0,scroll.height*3/4) }
                    shot("$prefix-page-0$i")
                }
                tap("자세한 통계 · 펼치기")
                shot("$prefix-secondary")
                tap("자세한 통계 · 접기")
                onView(withText("요약")).perform(click())
                scenario.onActivity { it.findViewById<android.widget.Spinner>(R.id.spinner).setSelection(0) }
                SystemClock.sleep(250)
                assertEquals(0,app.preferences.scoreCardSpinnerPosition)
                onView(withText("달력")).perform(click())
                shot("$prefix-calendar-navigation")
                val before=habit.originalEntries.get(getToday())
                scenario.onActivity {
                    HistoryEditorDialog().apply { arguments=android.os.Bundle().apply { putLong("habit",habit.id!!) }; setOnDateClickedListener(it.recordHistoryListener()) }.show(it.supportFragmentManager,"historyEditor")
                }
                shot(if(habit.isNumerical) "118n-history-editor" else "117-history-editor")
                if(!habit.isNumerical)assertTrue(device.hasObject(By.descContains("건너뜀")))
                val today=getToday()
                val cell=device.findObject(By.descContains("${today.year}년 ${today.month}월 ${today.day}일"))
                assertNotNull(cell)
                if(habit.isNumerical) cell.click() else cell.longClick()
                shot(if(habit.isNumerical) "118n-day-number-regression" else "117b-calendar-day-notes")
                onView(withId(android.R.id.button2)).perform(click())
                device.pressBack(); assertEquals(before,habit.originalEntries.get(getToday()))
                if(!habit.isNumerical) {
                    requireNotNull(device.findObject(By.desc("옵션 더보기"))).click()
                    val export=device.wait(Until.findObject(By.text("내보내기")),2000)
                    if(export!=null)export.click() else onView(withText(R.string.export)).perform(click())
                    assertTrue(device.wait(Until.hasObject(By.text("공유 앱 선택")),7000));shot("118-habit-export-app")
                    device.pressBack()
                }
            }
        }
    }
    @Test fun darkLargeTextRecordsAndFormRemainReachable() {
        habit("아주 긴 이름의 매일 반복하는 산책과 스트레칭 기록",true)
        app.preferences.theme=ThemeSwitcher.THEME_DARK; device.executeShellCommand("settings put system font_scale 1.3")
        ActivityScenario.launch(ListHabitsActivity::class.java).use { SystemClock.sleep(600);shot("dark-large-library") }
        ActivityScenario.launch<EditHabitActivity>(Intent(context,EditHabitActivity::class.java)).use { scenario ->
            shot("dark-large-form");onView(withId(R.id.notesInput)).perform(scrollTo(),click(),replaceText("큰 글씨 메모"));shot("dark-large-form-keyboard");closeSoftKeyboard()
            onView(withId(R.id.buttonSave)).check { view,error -> if(error!=null)throw error;assertTrue(view.isShown) }
        }
    }
    @Test fun projectDetailsAndMemoKeepDayContext() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            SystemClock.sleep(1400)
            scenario.onActivity { TodayActivity::class.java.getDeclaredMethod("showProject").apply { isAccessible=true }.invoke(it) }
            shot("007-project-empty");device.pressBack()
        }
        val task=habit("Daily review");repo.assign(task.uuid!!,"project")
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            SystemClock.sleep(1400)
            scenario.onActivity { TodayActivity::class.java.getDeclaredMethod("showProject").apply { isAccessible=true }.invoke(it) }
            shot("010-project-task-created");device.swipe(540,1450,540,800,22);shot("011-project-bottom")
            device.swipe(540,800,540,1450,22)
            tap("Daily review");shot("021-task-detail");tap("기록·메모")
            tap("메모 수정")
            onView(isAssignableFrom(android.widget.EditText::class.java)).perform(replaceText("오늘의 작업 메모를 정리했어요."))
            closeSoftKeyboard();tap("저장");shot("025-task-memo-saved")
            assertEquals("오늘의 작업 메모를 정리했어요.",task.originalEntries.get(getToday()).notes)
        }
    }
    private fun openMeal(scenario:ActivityScenario<MealActivity>,id:String) = scenario.onActivity {
        MealActivity::class.java.getDeclaredField("activeId").apply { isAccessible=true }.set(it,id)
        MealActivity::class.java.getDeclaredMethod("render",Boolean::class.javaPrimitiveType).apply { isAccessible=true }.invoke(it,false)
    }
    @Test fun photoReviewCancelAndUseAndFoodEditsKeepTotals() {
        val id=store.create(java.time.LocalDate.now().toString());meals.add(id)
        val source=File(context.getExternalFilesDir(null),"review-fixture.jpg")
        val bitmap=android.graphics.BitmapFactory.decodeResource(context.resources,R.drawable.ill_showcase_meal_photo)
        source.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it) };bitmap.recycle()
        val old=store.get(id)!!.payload!!.put("title","점심")
        val food=JSONObject().put("name","밥").put("grams",250).put("kcal_per_100g",130).put("source","사용자 입력")
        old.put("items",JSONArray().put(food));store.save(id,old)
        ActivityScenario.launch(MealActivity::class.java).use { scenario ->
            openMeal(scenario,id)
            scenario.onActivity {
                MealActivity::class.java.getDeclaredMethod("importPhoto",Uri::class.java).apply { isAccessible=true }.invoke(it,Uri.fromFile(source))
            }
            assertTrue(device.wait(Until.hasObject(By.text("이 사진 사용")),6000));shot("085-camera-review-app")
            val before=store.get(id)!!.payload!!.toString()
            tap("취소");assertEquals(before,store.get(id)!!.payload!!.toString())
            scenario.onActivity { MealActivity::class.java.getDeclaredMethod("importPhoto",Uri::class.java).apply { isAccessible=true }.invoke(it,Uri.fromFile(source)) }
            assertTrue(device.wait(Until.hasObject(By.text("이 사진 사용")),6000));scenario.recreate()
            assertTrue(device.wait(Until.hasObject(By.text("이 사진 사용")),6000));tap("이 사진 사용");shot("068-meal-photo-added")
            assertEquals(0,store.get(id)!!.payload!!.getJSONArray("items").length())
            tap("음식 직접 입력")
            onView(withContentDescription("음식 이름")).perform(replaceText("밥"))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("250"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("130"))
            closeSoftKeyboard();tap("반영");shot("078-meal-food-edited")
            assertEquals(325.0,MealStore.total(store.get(id)!!.payload!!),.001)
            tap("확인하고 식사 저장");shot("081-meal-saved-diary")
            tap("식사 수정");shot("082-meal-saved-page-01")
            device.swipe(540,1400,540,700,22);shot("082-meal-saved-page-02")
            val edit=device.findObject(By.desc("밥 수정·삭제"));assertNotNull(edit);edit.click()
            onView(withId(android.R.id.button3)).perform(click());shot("084-food-deleted")
            assertEquals(0,store.get(id)!!.payload!!.getJSONArray("items").length())
            assertFalse(store.get(id)!!.payload!!.optBoolean("confirmed"))
        }
        source.delete()
    }

}
