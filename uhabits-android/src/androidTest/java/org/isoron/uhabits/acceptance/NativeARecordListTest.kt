/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopAChartTheme
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.list.views.CheckmarkButtonView
import org.isoron.uhabits.activities.habits.list.views.HabitCardView
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.core.ui.views.DarkTheme
import org.isoron.platform.gui.toInt
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Disposable emulator fixture suite; the runner checkpoints/restores real capture data around it. */
class NativeARecordListTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    // ListHabitsActivity consumes its launch intent; ActivityScenario's null-intent matcher cannot monitor it.
    private class ListSession(val activity: ListHabitsActivity) : AutoCloseable {
        fun onActivity(block: (ListHabitsActivity) -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync { block(activity) }
        override fun close() { onActivity { it.finish() } }
    }
    private fun launchList(): ListSession {
        val intent = android.content.Intent(context, ListHabitsActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = InstrumentationRegistry.getInstrumentation().startActivitySync(intent) as ListHabitsActivity
        device.waitForIdle()
        return ListSession(activity)
    }
    private lateinit var exercise: Habit
    private lateinit var archived: Habit
    private lateinit var life: Habit
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun views(activity: ListHabitsActivity) = all(activity.findViewById(android.R.id.content))
    private fun names(activity: ListHabitsActivity) = views(activity).filterIsInstance<HabitCardView>().mapNotNull { it.habit?.name }
    private fun await(scenario: ListSession, expected: Set<String>) {
        val end = SystemClock.uptimeMillis() + 8000
        do {
            var matches = false
            scenario.onActivity { matches = names(it).toSet() == expected }
            if (matches) return
            SystemClock.sleep(60)
        } while (SystemClock.uptimeMillis() < end)
        scenario.onActivity { fail("Expected $expected; actual ${names(it)}") }
    }
    private fun category(activity: ListHabitsActivity, id: String) = views(activity).first { it.tag == "loop-a-record-category:$id" }.performClick()
    private fun seed(name: String, category: String, archived: Boolean = false) = app.modelFactory.buildHabit().apply {
        this.name = name; isArchived = archived; app.habitList.add(this); repo.assign(uuid!!, category)
    }
    @Before fun setup() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        app.habitList.removeAll(); app.preferences.isFirstRun = false
        app.preferences.showArchived = false; app.preferences.showCompleted = true
        app.preferences.isShortToggleEnabled = false
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT; app.preferences.isPureBlackEnabled = false
        exercise = seed("A Exercise Walk", "exercise")
        archived = seed("B Archived Walk", "exercise", true)
        life = seed("C Life Walk", "life")
        exercise.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "keep-exercise-note")); exercise.recompute()
    }
    @Test fun categoriesComposeWithRealSearchArchiveSortAndAllRestoration() {
        launchList().use { scenario ->
            await(scenario, setOf(exercise.name, life.name))
            scenario.onActivity { category(it, "exercise") }
            await(scenario, setOf(exercise.name))
            scenario.onActivity { it.component.listHabitsMenu.behavior.onSearchQueryChanged("Life") }
            await(scenario, emptySet())
            scenario.onActivity { it.component.listHabitsMenu.behavior.onToggleShowArchived(); category(it, "all") }
            await(scenario, setOf(life.name))
            scenario.onActivity { it.component.listHabitsMenu.behavior.onSearchQueryChanged("Walk") }
            await(scenario, setOf(exercise.name, archived.name, life.name))
            scenario.onActivity { category(it, "exercise") }
            await(scenario, setOf(exercise.name, archived.name))
            scenario.onActivity { it.component.listHabitsMenu.behavior.onSortByName() }
            await(scenario, setOf(exercise.name, archived.name))
            scenario.onActivity { assertEquals(listOf(exercise.name, archived.name), names(it)); it.component.listHabitsMenu.behavior.onSearchQueryChanged(""); category(it, "all") }
            await(scenario, setOf(exercise.name, archived.name, life.name))
            assertEquals(Entry.YES_MANUAL, exercise.originalEntries.get(getToday()).value)
            assertEquals("keep-exercise-note", exercise.originalEntries.get(getToday()).notes)
        }
    }
    @Test fun tableGeometryFooterAndDateCallbackKeepTheirNativeContracts() {
        launchList().use { scenario ->
            await(scenario, setOf(exercise.name, life.name))
            scenario.onActivity { activity ->
                val d = activity.resources.displayMetrics.density
                val xy = IntArray(2); activity.rootView.header.getLocationOnScreen(xy)
                assertEquals((12 * d).toInt(), xy[0]); assertEquals((34 * d).toInt(), activity.rootView.header.height)
                val cells = views(activity).filterIsInstance<CheckmarkButtonView>()
                assertTrue(cells.isNotEmpty())
                cells.forEach { assertEquals((62 * d).toInt(), it.width); assertEquals((62 * d).toInt(), it.height) }
                val add = views(activity).filterIsInstance<TextView>().first { it.text == activity.getString(R.string.loop_a_record_add) }
                assertEquals((50 * d).toInt(), add.height)
                add.performClick()
            }
            assertNotNull(device.wait(Until.findObject(By.res(context.packageName, "buttonYesNo")), 5000))
            device.pressBack(); device.waitForIdle()
            assertEquals(3, app.habitList.size())
            scenario.onActivity { activity ->
                val card = views(activity).filterIsInstance<HabitCardView>().first { it.habit?.uuid == exercise.uuid }
                all(card).filterIsInstance<CheckmarkButtonView>().first { it.contentDescription.toString().startsWith(getToday().toString()) }.performClick()
            }
            val note = requireNotNull(device.wait(Until.findObject(By.res(context.packageName, "notes")), 5000))
            assertEquals("keep-exercise-note", note.text)
            device.pressBack(); device.waitForIdle()
            assertEquals(Entry.YES_MANUAL, exercise.originalEntries.get(getToday()).value)
            assertEquals("keep-exercise-note", exercise.originalEntries.get(getToday()).notes)
        }
    }
    @Test fun largeDarkTableReducesColumnsAndKeepsEmptyCategoryAndFooterUsable() {
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        try {
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            device.executeShellCommand("settings put system font_scale 1.3")
            launchList().use { scenario ->
                await(scenario, setOf(exercise.name, life.name))
                scenario.onActivity { activity ->
                    assertEquals(3, activity.rootView.header.buttonCount)
                    category(activity, "nutrition")
                }
                await(scenario, emptySet()); device.waitForIdle()
                assertNotNull(device.findObject(By.text(context.getString(R.string.loop_a_record_category_empty))))
                scenario.onActivity { activity ->
                    val add = views(activity).filterIsInstance<TextView>().first { it.text == activity.getString(R.string.loop_a_record_add) }
                    val bounds = android.graphics.Rect(); assertTrue(add.getGlobalVisibleRect(bounds)); assertTrue(add.isEnabled)
                    assertEquals((50 * activity.resources.displayMetrics.density).toInt(), bounds.height())
                }
                assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "record-list-dark-large-empty.png")))
            }
        } finally { device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1f}"); app.preferences.theme = ThemeSwitcher.THEME_LIGHT }
    }
    @Test fun numericalSelectsKeepSelectedValuesAndImmediateCallbacks() {
        ActivityScenario.launch<org.isoron.uhabits.activities.habits.edit.EditHabitActivity>(
            app.intentFactory.startEditActivity(context, org.isoron.uhabits.core.models.HabitType.NUMERICAL.value)).use {
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.nameInput))
                .perform(androidx.test.espresso.action.ViewActions.replaceText("Selected numeric"), androidx.test.espresso.action.ViewActions.closeSoftKeyboard())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.unitInput))
                .perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.replaceText("min"))
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.targetInput))
                .perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.replaceText("15"), androidx.test.espresso.action.ViewActions.closeSoftKeyboard())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.targetTypePicker))
                .perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click())
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_target_condition))), 5000))
            requireNotNull(device.findObject(By.text(context.getString(R.string.target_type_at_most)))).click()
            device.waitForIdle()
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.numericalFrequencyPicker))
                .perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click())
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_aggregation_period))), 5000))
            requireNotNull(device.findObject(By.text(context.getString(R.string.every_week)))).click()
            device.waitForIdle()
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.buttonSave))
                .perform(androidx.test.espresso.action.ViewActions.click())
            val deadline = SystemClock.uptimeMillis() + 5000
            while (app.habitList.none { habit -> habit.name == "Selected numeric" } && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
            val created = app.habitList.first { habit -> habit.name == "Selected numeric" }
            assertEquals(org.isoron.uhabits.core.models.NumericalHabitType.AT_MOST, created.targetType)
            assertEquals(7, created.frequency.denominator)
            assertEquals(15.0, created.targetValue, .001)
        }
    }
    @Test fun historyCanvasUsesNotoNativeSizeAndTruthfulPrimaryClose() {
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        try {
            for (dark in listOf(false, true)) {
                app.preferences.theme = if (dark) ThemeSwitcher.THEME_DARK else ThemeSwitcher.THEME_LIGHT
                device.executeShellCommand("settings put system font_scale " + if (dark) "1.3" else "1.0")
                ActivityScenario.launch<org.isoron.uhabits.activities.habits.show.ShowHabitActivity>(app.intentFactory.startShowHabitActivity(context, exercise)).use {
                    androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.edit))
                        .perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click())
                    device.waitForIdle()
                    val dialog = requireNotNull(org.isoron.uhabits.activities.common.dialogs.HistoryEditorDialog.currentDialog)
                    InstrumentationRegistry.getInstrumentation().runOnMainSync {
                        val data = all(dialog.window!!.decorView).filterIsInstance<org.isoron.platform.gui.AndroidDataView>().single()
                        assertEquals((350 * data.resources.displayMetrics.density).toInt(), data.height)
                        assertEquals(org.isoron.uhabits.activities.common.views.LoopA.font(data.context), data.canvas.textPaint.typeface)
                        val close = dialog.findViewById<android.widget.Button>(android.R.id.button1)
                        assertEquals(context.getString(R.string.loop_a_popup_close), close.text.toString())
                        assertTrue(close.isShown)
                    }
                    assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), if (dark) "record-history-dark-large.png" else "record-history-light.png")))
                    InstrumentationRegistry.getInstrumentation().runOnMainSync { dialog.findViewById<android.widget.Button>(android.R.id.button1).performClick() }
                    assertEquals("keep-exercise-note", exercise.originalEntries.get(getToday()).notes)
                    assertEquals(Entry.YES_MANUAL, exercise.originalEntries.get(getToday()).value)
                }
            }
        } finally { device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1f}"); app.preferences.theme = ThemeSwitcher.THEME_LIGHT }
    }
    @Test fun historyDateForegroundKeepsReadableContrastAcrossBothPalettes() {
        for (base in listOf(LightTheme(), DarkTheme())) {
            val themed = LoopAChartTheme(context, base, surface = true)
            for (index in 0..19) {
                val actual = themed.color(index)
                assertEquals(base.color(index), actual)
                for (background in listOf(actual, actual.blendWith(themed.cardBackgroundColor, .5), themed.lowContrastTextColor)) {
                    val text = themed.historyTextColor(background)
                    assertTrue("Palette $index readable date", androidx.core.graphics.ColorUtils.calculateContrast(text.toInt(), background.toInt()) >= 4.5)
                }
            }
        }
    }

    @Test fun selectionFooterKeepsExactIdsThroughManagementCancelAndExit() {
        launchList().use { scenario ->
            await(scenario, setOf(exercise.name, life.name))
            requireNotNull(device.findObject(By.text(exercise.name))).longClick()
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_record_manage_selected))), 5000))
            requireNotNull(device.findObject(By.text(life.name))).click(); device.waitForIdle()
            val expected = setOf(exercise.uuid, life.uuid)
            scenario.onActivity { activity ->
                assertEquals(expected, activity.component.habitCardListAdapter.selected.map { it.uuid }.toSet())
                views(activity).filter { it.tag?.toString()?.startsWith("loop-a-record-category:") == true }.forEach { assertFalse(it.isEnabled) }
            }
            requireNotNull(device.findObject(By.text(context.getString(R.string.loop_a_record_manage_selected)))).click()
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.delete))), 5000))
            device.pressBack(); device.waitForIdle()
            scenario.onActivity { assertEquals(expected, it.component.habitCardListAdapter.selected.map { habit -> habit.uuid }.toSet()) }
            device.pressBack(); device.waitForIdle()
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_record_add))), 5000))
            scenario.onActivity { activity ->
                assertTrue(activity.component.habitCardListAdapter.isSelectionEmpty)
                views(activity).filter { it.tag?.toString()?.startsWith("loop-a-record-category:") == true }.forEach { assertTrue(it.isEnabled) }
            }
            assertEquals(3, app.habitList.size())
        }
    }

    @Test fun developerFieldKeepsBoundValueCancelCommitAndFocusedGrid() {
        val storage = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val key = "pref_sync_key"
        val saved = storage.getString(key, null)
        val wasDeveloper = app.preferences.isDeveloper
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        app.preferences.isDeveloper = true
        try {
            for (dark in listOf(false, true)) {
                storage.edit().putString(key, "preference-kept").commit()
                app.preferences.theme = if (dark) ThemeSwitcher.THEME_DARK else ThemeSwitcher.THEME_LIGHT
                device.executeShellCommand("settings put system font_scale " + if (dark) "1.3" else "1.0")
                ActivityScenario.launch<org.isoron.uhabits.activities.settings.SettingsActivity>(android.content.Intent(context, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)).use { scenario ->
                    assertTrue(androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true)).scrollTextIntoView("Sync key"))
                    requireNotNull(device.findObject(By.text("Sync key"))).click()
                    val edit = requireNotNull(device.wait(Until.findObject(By.res("android", "edit")), 5000))
                    assertEquals("preference-kept", edit.text)
                    scenario.onActivity { activity ->
                        val fragment = activity.supportFragmentManager.findFragmentByTag("androidx.preference.PreferenceFragment.DIALOG") as androidx.fragment.app.DialogFragment
                        val input = fragment.requireDialog().findViewById<android.widget.EditText>(android.R.id.edit)
                        val d = activity.resources.displayMetrics.density
                        assertEquals(activity.resources.displayMetrics.widthPixels - (48 * d).toInt(), input.width)
                        assertTrue(input.height >= (52 * d).toInt())
                    }
                    edit.click(); edit.text = "cancelled-value"
                    assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "developer-field-${if (dark) "dark-large" else "light"}-ime.png")))
                    requireNotNull(device.findObject(By.res("android", "button2"))).click(); device.wait(Until.gone(By.res("android", "edit")), 5000); device.waitForIdle()
                    assertEquals("preference-kept", storage.getString(key, null))
                    requireNotNull(device.findObject(By.text("Sync key"))).click()
                    val reopened = requireNotNull(device.wait(Until.findObject(By.res("android", "edit")), 5000))
                    reopened.text = "committed-value"
                    assertEquals("committed-value", reopened.text)
                    requireNotNull(device.findObject(By.res("android", "button1"))).click(); device.wait(Until.gone(By.res("android", "edit")), 5000); device.waitForIdle()
                    val end = SystemClock.uptimeMillis() + 5000
                    while (storage.getString(key, null) != "committed-value" && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                    assertEquals("committed-value", storage.getString(key, null))
                }
            }
        } finally {
            if (saved == null) storage.edit().remove(key).commit() else storage.edit().putString(key, saved).commit()
            app.preferences.isDeveloper = wasDeveloper
            device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1f}")
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        }
    }

    @Test fun statisticsChromeKeepsPaletteDataAndCalendarCallbackAcrossThemes() {
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        life.type = org.isoron.uhabits.core.models.HabitType.NUMERICAL
        life.unit = "min"; life.targetValue = 15.0
        life.originalEntries.add(Entry(getToday(), 12500, "keep-numeric-statistics-note")); life.recompute()
        try {
            for (dark in listOf(false, true)) {
                app.preferences.theme = if (dark) ThemeSwitcher.THEME_DARK else ThemeSwitcher.THEME_LIGHT
                device.executeShellCommand("settings put system font_scale " + if (dark) "1.3" else "1.0")
                for (habit in listOf(exercise, life)) {
                    ActivityScenario.launch<org.isoron.uhabits.activities.habits.show.ShowHabitActivity>(app.intentFactory.startShowHabitActivity(context, habit)).use { scenario ->
                        device.waitForIdle()
                        scenario.onActivity { activity ->
                            all(activity.findViewById(android.R.id.content)).filterIsInstance<TextView>().filter { it.id == R.id.title }.forEach {
                                assertEquals(org.isoron.uhabits.activities.common.views.LoopA.color(activity, R.attr.routineText), it.currentTextColor)
                            }
                        }
                        androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.edit))
                            .perform(androidx.test.espresso.action.ViewActions.scrollTo())
                        scenario.onActivity { activity ->
                            val edit = activity.findViewById<TextView>(R.id.edit)
                            val d = activity.resources.displayMetrics.density
                            assertEquals((50 * d).toInt(), edit.height)
                            assertEquals(activity.resources.displayMetrics.widthPixels - (48 * d).toInt(), edit.width)
                            assertTrue(edit.isEnabled)
                        }
                        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "statistics-${if (habit === life) "numeric" else "boolean"}-${if (dark) "dark-large" else "light"}.png")))
                        androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.edit))
                            .perform(androidx.test.espresso.action.ViewActions.click())
                        device.waitForIdle()
                        val dialog = requireNotNull(org.isoron.uhabits.activities.common.dialogs.HistoryEditorDialog.currentDialog)
                        InstrumentationRegistry.getInstrumentation().runOnMainSync { dialog.findViewById<android.widget.Button>(android.R.id.button1).performClick() }
                        assertEquals(if (habit === life) "keep-numeric-statistics-note" else "keep-exercise-note", habit.originalEntries.get(getToday()).notes)
                    }
                }
            }
        } finally { device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1f}"); app.preferences.theme = ThemeSwitcher.THEME_LIGHT }
    }

    @Test fun conflictChoiceNeedsExplicitApplyAndKeepsBothVariantsReachable() {
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        val sync = org.isoron.uhabits.sync.PcSync.get(context)
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { sync.disconnect() }
        exercise.description = "앱 원문 기록. ".repeat(100)
        val key = "habit:${exercise.uuid}"
        val appRecord = requireNotNull(sync.exportRecords()[key])
        val pcRecord = org.json.JSONObject(appRecord.toString()).put("description", "PC 원문 기록. ".repeat(100))
        val conflict = org.isoron.uhabits.sync.SyncConflict(listOf(exercise.name), listOf(
            org.isoron.uhabits.sync.SyncConflictItem(key, exercise.name, appRecord, pcRecord, appRecord)))
        try {
            for (dark in listOf(false, true)) {
                app.preferences.theme = if (dark) ThemeSwitcher.THEME_DARK else ThemeSwitcher.THEME_LIGHT
                device.executeShellCommand("settings put system font_scale " + if (dark) "1.3" else "1.0")
                ActivityScenario.launch<org.isoron.uhabits.activities.today.PcConnectionActivity>(android.content.Intent(context, org.isoron.uhabits.activities.today.PcConnectionActivity::class.java)).use { scenario ->
                    val chosen = java.util.concurrent.atomic.AtomicReference<org.isoron.uhabits.sync.ConflictChoice?>(null)
                    scenario.onActivity { org.isoron.uhabits.activities.today.SyncConflictSheet.show(it, conflict) { result -> chosen.set(result) } }
                    val apply = requireNotNull(device.wait(Until.findObject(By.text("선택한 기록 적용")), 5000))
                    val later = requireNotNull(device.findObject(By.text("나중에 결정")))
                    assertFalse(apply.isEnabled)
                    assertTrue(apply.visibleBounds.height() >= (50 * context.resources.displayMetrics.density).toInt())
                    if (!dark) {
                        val d = context.resources.displayMetrics.density
                        val gap = (10 * d).toInt(); val expected = (context.resources.displayMetrics.widthPixels - (48 * d).toInt() - gap) / 2
                        assertEquals(expected, apply.visibleBounds.width()); assertEquals(expected, later.visibleBounds.width()); assertEquals(gap, apply.visibleBounds.left - later.visibleBounds.right)
                    }
                    requireNotNull(device.findObject(By.desc("앱 기록 선택"))).click(); device.waitForIdle()
                    assertNull(chosen.get())
                    assertTrue(requireNotNull(device.findObject(By.text("선택한 기록 적용"))).isEnabled)
                    assertTrue(androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true)).scrollTextIntoView("PC 기록"))
                    requireNotNull(device.findObject(By.text("PC 기록"))).click(); device.waitForIdle()
                    assertNotNull(device.wait(Until.findObject(By.desc("PC 기록 선택").checked(true)), 5000))
                    assertNull(chosen.get())
                    assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "conflict-selected-${if (dark) "dark-large" else "light"}.png")))
                    device.takeScreenshot(File(context.getExternalFilesDir(null), "motion-conflict-before-${if (dark) "dark" else "light"}.png"))
                    val commitButton = requireNotNull(device.findObject(By.text("선택한 기록 적용")))
                    println("Motion conflict commit dark=$dark bounds=${commitButton.visibleBounds} enabled=${commitButton.isEnabled}")
                    commitButton.click()
                    val closed = device.wait(Until.gone(By.text("선택한 기록 적용")), 5000)
                    device.waitForIdle()
                    if (!closed) {
                        device.takeScreenshot(File(context.getExternalFilesDir(null), "motion-conflict-after-${if (dark) "dark" else "light"}.png"))
                        device.dumpWindowHierarchy(File(context.getExternalFilesDir(null), "motion-conflict-after-${if (dark) "dark" else "light"}.xml"))
                    }
                    assertTrue("Explicit apply closed the real conflict sheet", closed)
                    val callbackDeadline = SystemClock.uptimeMillis() + 5000
                    while (chosen.get() == null && SystemClock.uptimeMillis() < callbackDeadline) SystemClock.sleep(20)
                    assertEquals(org.isoron.uhabits.sync.ConflictChoice.PC, chosen.get())
                    chosen.set(null)
                    scenario.onActivity { org.isoron.uhabits.activities.today.SyncConflictSheet.show(it, conflict) { result -> chosen.set(result) } }
                    requireNotNull(device.wait(Until.findObject(By.text("나중에 결정")), 5000)).click(); device.waitForIdle()
                    assertNull(chosen.get())
                    assertEquals("keep-exercise-note", exercise.originalEntries.get(getToday()).notes)
                }
            }
        } finally { device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1f}"); app.preferences.theme = ThemeSwitcher.THEME_LIGHT }
    }

    @Test fun emptyRecordsDistinguishArchivedCompletedSearchAndNoHabits() {
        exercise.isArchived = true; life.isArchived = true
        app.habitList.update(listOf(exercise, life))
        launchList().use { scenario ->
            await(scenario, emptySet())
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_record_filtered_empty_title))), 5000))
            scenario.onActivity { activity ->
                assertEquals(View.GONE, activity.rootView.header.visibility)
                assertEquals(View.GONE, activity.rootView.llEmpty.iconTextView.visibility)
                assertEquals(3, app.habitList.size())
            }
            assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "empty-records-filtered.png")))
            scenario.onActivity { activity -> requireNotNull(views(activity).firstOrNull { it.javaClass.simpleName == "OverflowMenuButton" && it.isShown }).performClick() }
            requireNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.filter))), 5000)).click()
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_popup_records_filter))), 5000))
            assertTrue(requireNotNull(device.findObject(By.text(context.getString(R.string.hide_archived)))).isChecked)
            requireNotNull(device.findObject(By.text(context.getString(R.string.sort)))).click()
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_popup_records_sort))), 5000))
            device.pressBack(); device.waitForIdle(); assertFalse(app.preferences.showArchived)
            scenario.onActivity { activity ->
                views(activity).filterIsInstance<TextView>().first { it.text == activity.getString(R.string.loop_a_record_add) }.performClick()
            }
            assertNotNull(device.wait(Until.findObject(By.res(context.packageName, "buttonYesNo")), 5000))
            device.pressBack(); device.waitForIdle(); assertEquals(3, app.habitList.size())
            scenario.onActivity { activity ->
                exercise.isArchived = false; life.isArchived = false
                life.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "keep-completed-note")); life.recompute()
                app.habitList.update(listOf(exercise, life))
                activity.component.habitCardListAdapter.refresh()
            }
            await(scenario, setOf(exercise.name, life.name))
            scenario.onActivity { it.component.listHabitsMenu.behavior.onToggleShowCompleted() }
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.no_habits_left_to_do))), 5000))
            assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "empty-records-completed.png")))
            scenario.onActivity { it.component.listHabitsMenu.behavior.onSearchQueryChanged("No matching routine") }
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_record_filtered_empty_title))), 5000))
            assertEquals(3, app.habitList.size())
            scenario.onActivity { app.habitList.removeAll(); it.component.habitCardListAdapter.refresh() }
            assertNotNull(device.wait(Until.findObject(By.text(context.getString(R.string.loop_a_record_empty_title))), 5000))
            assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "empty-records-none.png")))
            scenario.onActivity { activity ->
                assertEquals(View.GONE, activity.rootView.header.visibility)
                assertEquals(0, app.habitList.size())
            }
        }
    }

    @Test fun projectFormsShowValidationAndCategoryChoiceAssignsOnlyThatHabit() {
        repo.ensureProjectCategory()
        fun closeForm() {
            requireNotNull(device.wait(Until.findObject(By.desc(context.getString(R.string.loop_a_popup_close))), 5000)).click()
            assertTrue(device.wait(Until.gone(By.res("android", "button1")), 5000)); device.waitForIdle()
        }
        ActivityScenario.launch<org.isoron.uhabits.activities.today.TodayActivity>(android.content.Intent(context, org.isoron.uhabits.activities.today.TodayActivity::class.java)).use { scenario ->
            val homeDeadline = SystemClock.uptimeMillis() + 15000
            var ready = false
            while (!ready && SystemClock.uptimeMillis() < homeDeadline) {
                scenario.onActivity { activity ->
                    ready = activity.findViewById<View>(R.id.loop_startup) == null && all(activity.findViewById(android.R.id.content)).filterIsInstance<org.isoron.uhabits.activities.today.ShowcaseAreaCard>().any { it.area == "project" && !it.contentDescription.toString().contains("불러오는 중") }
                }
                if (!ready) SystemClock.sleep(50)
            }
            assertTrue("Home finished loading", ready)
            val initialCount = app.habitList.size()
            scenario.onActivity { activity -> all(activity.findViewById(android.R.id.content)).filterIsInstance<org.isoron.uhabits.activities.today.ShowcaseAreaCard>().first { it.area == "project" }.performClick() }
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText("매일 작업 추가")).perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription("작업 이름")).check { view, missing ->
                if (missing != null) throw missing
                assertEquals(0xFF6650BF.toInt(), org.isoron.uhabits.activities.common.views.LoopA.color(view.context, R.attr.routinePrimary))
                assertEquals(0xFFCDD6E3.toInt(), org.isoron.uhabits.activities.common.views.LoopA.color(view.context, R.attr.loopAFieldOutline))
            }
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(android.R.id.button1)).perform(androidx.test.espresso.action.ViewActions.click())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText("작업 이름을 입력해 주세요")).check { view, missing ->
                if (missing != null) throw missing
                assertTrue(view.isShown); assertEquals(0xFF9C3E2C.toInt(), (view as TextView).currentTextColor)
            }
            assertEquals(initialCount, app.habitList.size()); closeForm()
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText("매일 작업 추가")).perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription("작업 이름")).perform(androidx.test.espresso.action.ViewActions.replaceText("Project choice task"), androidx.test.espresso.action.ViewActions.closeSoftKeyboard())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(android.R.id.button1)).perform(androidx.test.espresso.action.ViewActions.click())
            assertTrue(device.wait(Until.gone(By.res("android", "button1")), 5000))
            val task = requireNotNull(app.habitList.firstOrNull { habit -> habit.name == "Project choice task" })
            assertEquals("project", repo.categoryFor(task.uuid!!)); assertEquals(initialCount + 1, app.habitList.size())
            task.originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "keep-project-category-note")); task.recompute()
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText("집중 루틴 추가")).perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(android.R.id.button1)).perform(androidx.test.espresso.action.ViewActions.click())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText("1~1440분 사이의 목표를 입력해 주세요")).check(androidx.test.espresso.assertion.ViewAssertions.matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayed()))
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription("하루 집중 목표(분)"))
                .perform(androidx.test.espresso.action.ViewActions.replaceText("1441"), androidx.test.espresso.action.ViewActions.closeSoftKeyboard())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(android.R.id.button1)).perform(androidx.test.espresso.action.ViewActions.click())
            assertEquals(initialCount + 1, app.habitList.size())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription("하루 집중 목표(분)"))
                .perform(androidx.test.espresso.action.ViewActions.replaceText("60"), androidx.test.espresso.action.ViewActions.closeSoftKeyboard())
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(android.R.id.button1)).perform(androidx.test.espresso.action.ViewActions.click())
            assertTrue(device.wait(Until.gone(By.res("android", "button1")), 5000))
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText("집중 시간 입력")).perform(androidx.test.espresso.action.ViewActions.scrollTo()).check(androidx.test.espresso.assertion.ViewAssertions.matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayed()))
            val focus = requireNotNull(app.habitList.firstOrNull { habit -> habit.name == "집중 시간" })
            assertEquals(60.0, focus.targetValue, 0.0); assertEquals("project", repo.categoryFor(focus.uuid!!)); assertEquals(initialCount + 2, app.habitList.size())
            fun categoryPicker() {
                androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription("${task.name}, 기록과 분류 메뉴")).perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click())
                requireNotNull(device.wait(Until.findObject(By.text("분류 변경")), 5000)).click()
            }
            categoryPicker()
            assertTrue(requireNotNull(device.wait(Until.findObject(By.text("프로젝트").checkable(true)), 5000)).isChecked)
            device.pressBack(); device.waitForIdle(); assertEquals("project", repo.categoryFor(task.uuid!!))
            categoryPicker()
            requireNotNull(device.wait(Until.findObject(By.text("생활").checkable(true)), 5000)).click()
            assertTrue(device.wait(Until.gone(By.text("분류 변경")), 5000))
            val end = SystemClock.uptimeMillis() + 5000
            while (repo.categoryFor(task.uuid!!) != "life" && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
            assertEquals("life", repo.categoryFor(task.uuid!!)); assertEquals(initialCount + 2, app.habitList.size())
            assertEquals("keep-project-category-note", task.originalEntries.get(getToday()).notes)
        }
    }
}
