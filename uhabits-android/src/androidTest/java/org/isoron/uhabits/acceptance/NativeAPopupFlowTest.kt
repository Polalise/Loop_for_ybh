/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.hamcrest.Matchers.anything
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.list.views.*
import org.isoron.uhabits.automation.*
import org.isoron.uhabits.core.models.*
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.widgets.activities.HabitPickerDialog
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/** Real picker gestures, exact-date storage, cancellation and returned IDs. Disposable AVD only. */
class NativeAPopupFlowTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun await(check: () -> Boolean) { val end = SystemClock.uptimeMillis() + 10000; while (!check() && SystemClock.uptimeMillis() < end) SystemClock.sleep(60); assertTrue("State did not settle", check()) }
    private fun shot(name: String) {
        device.waitForIdle(); SystemClock.sleep(650)
        val profile = InstrumentationRegistry.getArguments().getString("captureProfile")
        val dir = File(context.getExternalFilesDir(null), "a-popups" + if (profile == null) "" else "/$profile").apply { mkdirs() }
        assertTrue(device.takeScreenshot(File(dir, "$name.png"))); device.dumpWindowHierarchy(File(dir, "$name.xml"))
    }
    private fun geometry(name: String, matcher: org.hamcrest.Matcher<View>) {
        onView(matcher).check { view, error ->
            if (error != null) throw error
            val rows = org.json.JSONArray()
            var current: View? = view
            while (current != null) {
                val rect = android.graphics.Rect(); current.getGlobalVisibleRect(rect)
                val xy = IntArray(2); current.getLocationOnScreen(xy)
                val node = current.createAccessibilityNodeInfo(); val accessible = android.graphics.Rect(); node.getBoundsInScreen(accessible)
                rows.put(org.json.JSONObject().put("class", current.javaClass.name).put("width", current.width).put("height", current.height).put("xy", org.json.JSONArray(xy.toList())).put("visible", rect.toShortString()).put("accessibility", accessible.toShortString()).put("padding", org.json.JSONArray(listOf(current.paddingLeft,current.paddingTop,current.paddingRight,current.paddingBottom))))
                current = current.parent as? View
            }
            val windows = org.json.JSONArray()
            instrumentation.uiAutomation.windows.forEach { window -> val rect = android.graphics.Rect(); window.getBoundsInScreen(rect); windows.put(org.json.JSONObject().put("bounds",rect.toShortString()).put("type",window.type)) }
            File(context.getExternalFilesDir(null), "$name-geometry.json").writeText(org.json.JSONObject().put("views",rows).put("windows",windows).put("deviceWidth",device.displayWidth).put("deviceHeight",device.displayHeight).toString(2))
        }
    }
    @Before fun setup() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        val profile = InstrumentationRegistry.getArguments().getString("captureProfile", "light")!!
        app.habitList.removeAll(); app.preferences.isFirstRun = false; app.preferences.theme = if (profile.startsWith("dark")) ThemeSwitcher.THEME_DARK else ThemeSwitcher.THEME_LIGHT; app.preferences.isPureBlackEnabled = false
        app.preferences.isShortToggleEnabled = false; app.preferences.isSkipEnabled = true; app.preferences.areQuestionMarksEnabled = true
        device.executeShellCommand("settings put system font_scale " + if (profile.endsWith("large")) "1.3" else "1.0"); device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
    }
    @After fun restoreScale() { device.executeShellCommand("settings put system font_scale 1.0") }
    private fun launchList(): ListHabitsActivity {
        val activity = instrumentation.startActivitySync(Intent(context, ListHabitsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as ListHabitsActivity
        await { var ready = false; instrumentation.runOnMainSync { ready = all(activity.findViewById(android.R.id.content)).filterIsInstance<HabitCardView>().isNotEmpty() }; ready && activity.hasWindowFocus() }
        return activity
    }
    private fun cell(habit: Habit, index: Int, number: Boolean) = object : org.hamcrest.TypeSafeMatcher<View>() {
        override fun describeTo(description: org.hamcrest.Description) { description.appendText("record cell $index for ${habit.uuid}") }
        override fun matchesSafely(view: View): Boolean {
            val parent = view.parent
            val matching = if (number) view is NumberButtonView && parent is NumberPanelView && parent.buttons.getOrNull(index) === view else view is CheckmarkButtonView && parent is CheckmarkPanelView && parent.buttons.getOrNull(index) === view
            if (!matching) return false
            var ancestor: android.view.ViewParent? = parent
            while (ancestor != null && ancestor !is HabitCardView) ancestor = ancestor.parent
            return (ancestor as? HabitCardView)?.habit?.uuid == habit.uuid
        }
    }
    @Test fun typePickerCancelDoesNotCreateARoutine() {
        val habit = app.modelFactory.buildHabit().apply { name = "취소 보존"; app.habitList.add(this); originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "보존")); recompute() }
        val activity = launchList()
        try {
            onView(withText(R.string.loop_a_record_add)).perform(click()); onView(withId(R.id.buttonMeasurable)).check(matches(isDisplayed())); shot("01-type")
            onView(withId(R.id.buttonMeasurable)).perform(click()); onView(withId(R.id.targetInput)).check(matches(isDisplayed()))
            onView(withId(R.id.buttonCancel)).perform(click())
            assertEquals(1, app.habitList.count()); assertEquals("보존", habit.originalEntries.get(getToday()).notes)
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }
    @Test fun editorColorFrequencyClockAndWeekdaySaveRealValues() {
        val previousClock = device.executeShellCommand("settings get system time_12_24").trim()
        device.executeShellCommand("settings put system time_12_24 12")
        try {
            ActivityScenario.launch<EditHabitActivity>(app.intentFactory.startEditActivity(context, HabitType.YES_NO.value)).use {
                onView(withId(R.id.nameInput)).perform(replaceText("선택 저장 검증"), closeSoftKeyboard())
                onView(withId(R.id.colorButton)).perform(scrollTo(), click()); shot("02-color")
                val description = context.getString(R.string.color_swatch_description, 2)
                requireNotNull(device.wait(Until.findObject(By.desc(Pattern.compile("^" + Pattern.quote(description) + "(?:,.*)?$"))), 5000)).click()
                onView(withId(R.id.boolean_frequency_picker)).perform(scrollTo(), click())
                onView(withId(R.id.everyXDaysRadioButton)).perform(click()); onView(withId(R.id.everyXDaysTextView)).perform(replaceText("3"), closeSoftKeyboard()); shot("03-frequency")
                onView(withText(R.string.save)).perform(click())
                onView(withId(R.id.reminderTimePicker)).perform(scrollTo(), click())
                val clock = requireNotNull(device.wait(Until.findObject(By.res(context.packageName, "time_picker")), 5000)).visibleBounds
                shot("04-clock-hours")
                val density = context.resources.displayMetrics.density
                device.click(clock.centerX() - (101 * density).toInt(), clock.top + (125 * density).toInt())
                assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "hours").text(Pattern.compile("0?9"))), 5000))
                requireNotNull(device.findObject(By.res(context.packageName, "minutes"))).click(); SystemClock.sleep(650)
                device.click(clock.centerX(), clock.top + (226 * density).toInt())
                assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "minutes").text("30")), 5000)); shot("05-clock-minutes")
                device.click(clock.centerX() + (45 * density).toInt(), clock.top + (288 * density).toInt())
                assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "ampm_label").text("오후")), 5000))
                requireNotNull(device.findObject(By.res(context.packageName, "done_button"))).click()
                onView(withId(R.id.reminderDatePicker)).perform(scrollTo(), click())
                val weekday = org.isoron.platform.time.JavaLocalDateFormatter(java.util.Locale.getDefault()).longWeekdayNames(org.isoron.platform.time.DayOfWeek.SATURDAY)[0]
                onView(withText(weekday)).perform(click()); shot("06-weekdays")
                onView(withText(android.R.string.cancel)).perform(click())
                onView(withId(R.id.reminderDatePicker)).perform(scrollTo(), click()); onView(withText(weekday)).perform(click())
                requireNotNull(device.wait(Until.findObject(By.res("android", "button1")), 5000)).click()
                onView(withId(R.id.buttonSave)).perform(click())
            }
            await { app.habitList.any { it.name == "선택 저장 검증" } }
            val habit = app.habitList.first { it.name == "선택 저장 검증" }
            assertEquals(PaletteColor(1), habit.color); assertEquals(Frequency(1, 3), habit.frequency)
            assertEquals(21, habit.reminder!!.hour); assertEquals(30, habit.reminder!!.minute); assertEquals(6, habit.reminder!!.days.toArray().count { it })
        } finally { if (previousClock == "null") device.executeShellCommand("settings delete system time_12_24") else device.executeShellCommand("settings put system time_12_24 $previousClock") }
    }
    @Test fun recordPopupsKeepExactDatePrecisionAndDismissNotesContract() {
        val numeric = app.modelFactory.buildHabit().apply { name = "정밀 수치"; type = HabitType.NUMERICAL; unit = "분"; targetValue = 60.0; app.habitList.add(this); originalEntries.add(Entry(getToday(), 42125, "기존 메모")); originalEntries.add(Entry(getToday().minus(1), 12000, "어제 메모")); recompute() }
        val boolean = app.modelFactory.buildHabit().apply { name = "상태 선택"; app.habitList.add(this); originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "보존")); recompute() }
        val activity = launchList()
        try {
            onView(cell(numeric, 0, true)).perform(click()); onView(withId(R.id.value)).check(matches(withText("42.125"))); shot("07-number")
            assertTrue(device.wait(Until.hasObject(By.pkg("com.android.inputmethod.latin")), 5000))
            val save = requireNotNull(device.findObject(By.res(context.packageName, "saveBtn"))).visibleBounds
            val close = requireNotNull(device.findObject(By.res("android", "button2"))).visibleBounds
            val ime = requireNotNull(device.findObject(By.pkg("com.android.inputmethod.latin"))).visibleBounds
            geometry("number-save",withId(R.id.saveBtn))
            assertTrue("Entire 50dp save target must remain above IME: $save / $ime", save.height() >= (50 * context.resources.displayMetrics.density).toInt() && save.bottom <= ime.top)
            assertTrue("Short-label footer columns must share the approved width", kotlin.math.abs(save.width() - close.width()) <= 2)
            onView(withId(R.id.notes)).perform(scrollTo(), replaceText("닫기 메모"), closeSoftKeyboard()); device.pressBack()
            await { numeric.originalEntries.get(getToday()).notes == "닫기 메모" }; assertEquals(42125, numeric.originalEntries.get(getToday()).value)
            await { var ready = false; instrumentation.runOnMainSync { val recycler = all(activity.window.decorView).filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first(); ready = activity.hasWindowFocus() && !recycler.isComputingLayout && recycler.itemAnimator?.isRunning != true && activity.supportFragmentManager.fragments.none { it is androidx.fragment.app.DialogFragment && it.dialog?.isShowing == true } }; ready }
            // The command/model can settle before the system finishes removing
            // the old input window. Wait for native UI quiescence before a new gesture.
            device.waitForIdle()
            onView(cell(numeric, 1, true)).perform(click())
            assertTrue("Yesterday's numeric popup must open after the list settles", device.wait(Until.hasObject(By.res(context.packageName, "value")), 5000))
            onView(withId(R.id.value)).perform(replaceText("15.375")); onView(withId(R.id.notes)).perform(scrollTo(), replaceText("어제 수정"), closeSoftKeyboard()); onView(withId(R.id.saveBtn)).perform(click())
            await { numeric.originalEntries.get(getToday().minus(1)).value == 15375 }; assertEquals(42125, numeric.originalEntries.get(getToday()).value); assertEquals("닫기 메모", numeric.originalEntries.get(getToday()).notes)
            onView(cell(boolean, 0, false)).perform(click()); shot("08-checkmark")
            onView(withId(R.id.notes)).perform(scrollTo(), replaceText("건너뜀 메모"), closeSoftKeyboard()); onView(withId(R.id.skipBtn)).perform(scrollTo(), click())
            await { boolean.originalEntries.get(getToday()).value == Entry.SKIP }; assertEquals("건너뜀 메모", boolean.originalEntries.get(getToday()).notes)
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }
    @Test fun widgetSearchAndAutomationReturnTheSelectedIds() {
        val habits = listOf("Alpha", "Beta", "Beta").map { name -> app.modelFactory.buildHabit().apply { this.name = name; app.habitList.add(this) } }
        val widgetId = 90318
        try {
            ActivityScenario.launchActivityForResult<HabitPickerDialog>(Intent(context, HabitPickerDialog::class.java).putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)).use { scenario ->
                onView(withClassName(org.hamcrest.Matchers.endsWith("EditText"))).perform(replaceText("Beta"), closeSoftKeyboard()); shot("09-widget-search")
                onData(anything()).inAdapterView(withId(R.id.listView)).atPosition(1).perform(click())
                assertEquals(android.app.Activity.RESULT_OK, scenario.result.resultCode)
            }
            assertArrayEquals(longArrayOf(habits[2].id!!), app.widgetPreferences.getHabitIdsFromWidgetId(widgetId))
        } finally { app.widgetPreferences.removeWidget(widgetId) }
        val numeric = app.modelFactory.buildHabit().apply { name = "자동화 수치"; type = HabitType.NUMERICAL; unit = "분"; app.habitList.add(this) }
        ActivityScenario.launchActivityForResult<EditSettingActivity>(Intent(context, EditSettingActivity::class.java)).use { scenario ->
            onView(withId(R.id.habitSpinner)).perform(click()); shot("10-automation-habits")
            onView(withText(numeric.name)).perform(click()); assertTrue(device.wait(Until.gone(By.res(context.packageName, "alertTitle")), 5000))
            onView(withId(R.id.actionSpinner)).perform(click()); shot("11-automation-actions")
            onView(withText(context.resources.getStringArray(R.array.actions_numerical)[1])).perform(click())
            onView(withId(R.id.buttonSave)).perform(click())
            val result = scenario.result; assertEquals(android.app.Activity.RESULT_OK, result.resultCode)
            val bundle = result.resultData!!.getBundleExtra(EXTRA_BUNDLE)!!
            assertEquals(numeric.id!!, bundle.getLong("habit")); assertEquals(ACTION_DECREMENT, bundle.getInt("action"))
        }
    }

    @Test fun menusPeriodsAndDeleteCancelKeepTheRoutine() {
        val habit = app.modelFactory.buildHabit().apply { name = "팝업 보존"; app.habitList.add(this); originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "원본")); recompute() }
        val activity = launchList()
        try {
            val rootMore = android.graphics.Rect()
            instrumentation.runOnMainSync { requireNotNull(all(activity.window.decorView).firstOrNull { it.javaClass.simpleName == "OverflowMenuButton" && it.isShown }).getGlobalVisibleRect(rootMore) }
            device.click(rootMore.centerX(), rootMore.centerY()); onView(withText(R.string.filter)).perform(click()); onView(withText(R.string.sort)).check(matches(isDisplayed())); shot("12-filter")
            onView(withText(R.string.sort)).perform(click()); shot("13-sort"); onView(withText(R.string.by_name)).perform(click())
            assertTrue(device.wait(Until.gone(By.res(context.packageName, "alertTitle")), 5000))
            onView(withText(habit.name)).perform(longClick()); onView(withText("1개 선택")).check(matches(isDisplayed())); shot("14-selection-before-overflow")
            val bounds = android.graphics.Rect()
            instrumentation.runOnMainSync { requireNotNull(all(activity.window.decorView).firstOrNull { it.javaClass.simpleName == "OverflowMenuButton" && it.isShown }).getGlobalVisibleRect(bounds) }
            device.click(bounds.centerX(), bounds.centerY()); shot("14-selection-menu")
            assertTrue(device.hasObject(By.res(context.packageName, "alertTitle")))
            onView(withText(R.string.delete)).perform(click()); shot("15-delete")
            onView(withText(R.string.no)).perform(click()); assertEquals(1, app.habitList.count()); assertEquals("원본", habit.originalEntries.get(getToday()).notes)
        } finally { instrumentation.runOnMainSync { activity.finish() } }
        ActivityScenario.launch<org.isoron.uhabits.activities.habits.show.ShowHabitActivity>(app.intentFactory.startShowHabitActivity(context, habit)).use {
            onView(withId(R.id.spinner)).perform(scrollTo(), click()); shot("16-score-period")
            val list = requireNotNull(device.wait(Until.findObject(By.clazz("android.widget.ListView")), 5000))
            val rows = list.findObjects(By.clazz("android.widget.CheckedTextView")); assertTrue(rows.size >= 3); val selected = rows[2].text
            onData(anything()).inAdapterView(withId(R.id.select_dialog_listview)).atPosition(2).perform(click())
            assertTrue("Period choice must dismiss its popup", device.wait(Until.gone(By.res(context.packageName, "alertTitle")), 5000))
            onView(withId(R.id.spinner)).check(matches(withSpinnerText(selected)))
            onView(withId(R.id.boolSpinner)).perform(scrollTo(), click()); shot("17-history-period"); device.pressBack()
            onView(withId(R.id.edit)).perform(scrollTo(), click()); shot("18-history-editor"); device.pressBack()
        }
        assertEquals(1, app.habitList.count()); assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
    }

    @Test fun calendarYearMonthCancelAndSaveUseTheChosenDate() {
        ActivityScenario.launch<org.isoron.uhabits.activities.today.TodayActivity>(Intent(context, org.isoron.uhabits.activities.today.TodayActivity::class.java)).use { scenario ->
            onView(withContentDescription("날짜 선택")).perform(click()); shot("19-calendar")
            val originalIds = app.habitList.map { it.uuid }
            device.pressBack()
            onView(withContentDescription("날짜 선택")).perform(click())
            onView(withContentDescription(R.string.loop_a_popup_next_month)).perform(click())
            requireNotNull(device.wait(Until.findObject(By.descContains(", 연도 선택")), 5000)).click(); shot("20-calendar-year")
            val targetYear = getToday().year + 1
            requireNotNull(device.wait(Until.findObject(By.text(targetYear.toString())), 5000)).click()
            assertTrue(device.wait(Until.gone(By.text("연도 선택")), 5000))
            val month = getToday().month % 12 + 1
            val selectedPrefix = String.format(java.util.Locale.US, "%04d-%02d-15", targetYear, month)
            val dateCells = device.findObjects(By.descStartsWith(selectedPrefix.take(7) + "-"))
            geometry("calendar-day",withContentDescription(dateCells.last().contentDescription))
            assertTrue(dateCells.isNotEmpty())
            dateCells.forEach { cell -> val bounds = cell.visibleBounds; val minimum = (48 * context.resources.displayMetrics.density).toInt(); assertTrue("Calendar edge/day target must be at least48dp: $bounds", bounds.width() >= minimum && bounds.height() >= minimum) }
            requireNotNull(device.wait(Until.findObject(By.descStartsWith(selectedPrefix)), 5000)).click(); shot("21-calendar-chosen")
            onView(withId(android.R.id.button1)).perform(click())
            val actualDate = java.util.Calendar.getInstance().apply { set(targetYear, month - 1, 15) }.time
            val expected = java.text.SimpleDateFormat("M월 d일 EEEE", java.util.Locale.KOREAN).format(actualDate)
            var selected = false
            await { scenario.onActivity { selected = all(it.window.decorView).filterIsInstance<android.widget.TextView>().any { view -> view.contentDescription?.toString() == expected } }; selected }
            assertEquals(originalIds, app.habitList.map { it.uuid })
        }
    }

    @Test fun clock24HourRingsAndClearKeepTheReminderContract() {
        val previous = device.executeShellCommand("settings get system time_12_24").trim()
        device.executeShellCommand("settings put system time_12_24 24")
        try {
            ActivityScenario.launch<EditHabitActivity>(app.intentFactory.startEditActivity(context, HabitType.YES_NO.value)).use {
                onView(withId(R.id.nameInput)).perform(replaceText("24시간 검증"), closeSoftKeyboard())
                onView(withId(R.id.reminderTimePicker)).perform(scrollTo(), click())
                val bounds = requireNotNull(device.wait(Until.findObject(By.res(context.packageName, "time_picker")), 5000)).visibleBounds
                val scale = context.resources.displayMetrics.density
                device.click(bounds.centerX() - (75 * scale).toInt(), bounds.top + (125 * scale).toInt())
                assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "hours").text(Pattern.compile("0?9"))), 5000))
                onView(withId(R.id.hours)).perform(click())
                device.click(bounds.centerX() - (104 * scale).toInt(), bounds.top + (125 * scale).toInt())
                assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "hours").text("21")), 5000))
                onView(withId(R.id.minutes)).perform(click()); SystemClock.sleep(600)
                device.click(bounds.centerX(), bounds.top + (226 * scale).toInt()); shot("23-clock-24")
                onView(withId(R.id.done_button)).perform(click()); onView(withId(R.id.buttonSave)).perform(click())
            }
            val habit = app.habitList.first { it.name == "24시간 검증" }
            assertEquals(21, habit.reminder!!.hour); assertEquals(30, habit.reminder!!.minute)
            ActivityScenario.launch<EditHabitActivity>(app.intentFactory.startEditActivity(context, habit)).use {
                onView(withId(R.id.reminderTimePicker)).perform(scrollTo(), click())
                onView(withId(R.id.clear_button)).perform(click()); onView(withId(R.id.buttonSave)).perform(click())
            }
            await { habit.reminder == null }
        } finally { if (previous == "null") device.executeShellCommand("settings delete system time_12_24") else device.executeShellCommand("settings put system time_12_24 $previous") }
    }
}

