/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.widget.EditText
import android.widget.RadioButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.about.AboutActivity
import org.isoron.uhabits.activities.common.dialogs.FrequencyPickerDialog
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.activities.habits.edit.formatFrequency
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.isoron.uhabits.sync.SyncConflict
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** UI state/cancellation tests use synthetic records in the isolated quality APK only. */
class CommonSurfaceInteractionTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val created = mutableListOf<Habit>()
    private var oldTheme = 0
    private var oldFirst = false
    private var oldLocales = LocaleListCompat.getEmptyLocaleList()

    @Before fun prepare() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        oldTheme = app.preferences.theme
        oldFirst = app.preferences.isFirstRun
        oldLocales = AppCompatDelegate.getApplicationLocales()
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        app.preferences.isFirstRun = false
        instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ko-KR")) }
    }

    @After fun restore() {
        created.forEach { app.habitList.remove(it) }
        app.preferences.theme = oldTheme
        app.preferences.isFirstRun = oldFirst
        instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(oldLocales) }
    }

    private fun shot(name: String) {
        instrumentation.waitForIdleSync()
        SystemClock.sleep(300)
        val stage = InstrumentationRegistry.getArguments().getString("capture_stage") ?: "interaction"
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "surface-$stage-$name.png")))
    }

    @Test fun koreanFrequencyShowsCounts() {
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java)).use { scenario ->
            scenario.onActivity {
                assertEquals("일주일에 3번", formatFrequency(3, 7, it.resources))
                assertEquals("한 달에 12번", formatFrequency(12, 30, it.resources))
            }
        }
    }

    @Test fun invalidFrequencyKeepsEditorAndValidValueSurvivesBackground() {
        var picked: Pair<Int, Int>? = null
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                FrequencyPickerDialog(1, 3).apply { onFrequencyPicked = { n, d -> picked = n to d } }
                    .showNow(activity.supportFragmentManager, "quality-frequency")
            }
            scenario.onActivity { activity ->
                val dialog = activity.supportFragmentManager.findFragmentByTag("quality-frequency")!!.let { it as FrequencyPickerDialog }.dialog as AlertDialog
                dialog.findViewById<RadioButton>(R.id.everyXDaysRadioButton)!!.performClick()
                dialog.findViewById<EditText>(R.id.everyXDaysTextView)!!.setText("0")
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                assertTrue(dialog.isShowing)
                assertNotNull((dialog.window!!.decorView as android.view.ViewGroup).findViewWithTag<android.widget.TextView>("loop-a-field-error"))
                assertNull(picked)
            }
            shot("frequency-invalid")
            scenario.onActivity { activity ->
                val dialog = (activity.supportFragmentManager.findFragmentByTag("quality-frequency") as FrequencyPickerDialog).dialog!!
                dialog.findViewById<EditText>(R.id.everyXDaysTextView)!!.setText("17")
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                val dialog = (activity.supportFragmentManager.findFragmentByTag("quality-frequency") as FrequencyPickerDialog).dialog as AlertDialog
                assertEquals("17", dialog.findViewById<EditText>(R.id.everyXDaysTextView)!!.text.toString())
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            }
            assertEquals(1 to 17, picked)
        }
    }

    @Test fun longNotesRemainVisibleAboveKeyboardAndCancelPreservesOriginal() {
        val habit = app.modelFactory.buildHabit().apply {
            name = "검증용 긴 메모 루틴"
            description = "저장된 원본 메모"
            type = HabitType.YES_NO
        }
        app.habitList.add(habit)
        created.add(habit)
        val edited = "취소 보존과 키보드 가림 확인용 긴 한국어 메모입니다.\n".repeat(8)
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java).putExtra("habitId", habit.id!!)).use { scenario ->
            onView(withId(R.id.notesInput)).perform(scrollTo(), click(), replaceText(edited))
            scenario.onActivity { activity ->
                val notes = activity.findViewById<EditText>(R.id.notesInput)
                notes.setSelection(notes.text.length)
            }
            SystemClock.sleep(600)
            scenario.onActivity { activity ->
                val notes = activity.findViewById<EditText>(R.id.notesInput)
                val swatch = activity.findViewById<android.view.View>(R.id.colorButton)
                val touchMinimum = (48 * activity.resources.displayMetrics.density).toInt()
                assertTrue("Color swatch touch width ${swatch.width} vs $touchMinimum", swatch.width >= touchMinimum)
                assertTrue("Color swatch touch height ${swatch.height} vs $touchMinimum", swatch.height >= touchMinimum)
                val visible = Rect()
                activity.window.decorView.getWindowVisibleDisplayFrame(visible)
                val saveBounds = Rect()
                assertTrue(activity.findViewById<android.view.View>(R.id.buttonSave).getGlobalVisibleRect(saveBounds))
                assertTrue(saveBounds.bottom <= visible.bottom)
                assertEquals(edited, notes.text.toString())
                val location = IntArray(2)
                notes.getLocationOnScreen(location)
                val cursorY = location[1] + notes.totalPaddingTop + notes.layout.getLineBottom(notes.layout.getLineForOffset(notes.selectionEnd)) - notes.scrollY
                assertTrue("Editing cursor must remain above keyboard: $cursorY / ${visible.bottom}", cursorY <= visible.bottom)
            }
            shot("routine-notes-ime")
            closeSoftKeyboard()
            scenario.recreate()
            scenario.onActivity { assertEquals(edited, it.findViewById<EditText>(R.id.notesInput).text.toString()) }
            device.pressBack()
        }
        assertEquals("저장된 원본 메모", app.habitList.getById(habit.id!!)!!.description)
    }

    @Test fun themeChoicePersistsAsIntegerAndCancelKeepsSelection() {
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            onView(withText("화면 테마")).perform(click())
            shot("theme-picker")
            onView(withText("어둡게")).perform(click())
            assertEquals(ThemeSwitcher.THEME_DARK, app.preferences.theme)
            scenario.onActivity { assertFalse(it.isFinishing) }
            shot("theme-applied-dark")
            onView(withText("화면 테마")).perform(click())
            device.pressBack()
            assertEquals(ThemeSwitcher.THEME_DARK, app.preferences.theme)
        }
    }

    @Test fun unpairedConnectionFileCancelKeepsRecordsAndState() {
        val sync = PcSync.get(context)
        require(!sync.isConfigured) { "No real connection may be used by this test" }
        val before = sync.exportRecords().mapValues { it.value.toString() }
        ActivityScenario.launch<PcConnectionActivity>(Intent(context, PcConnectionActivity::class.java)).use {
            assertTrue(device.wait(Until.hasObject(By.text("아직 연결하지 않았어요")), 5000))
            assertFalse(device.hasObject(By.text("지금 동기화")))
            assertFalse(device.hasObject(By.text("연결 해제")))
            onView(withText("연결 파일 열기")).perform(scrollTo(), click())
            assertTrue(device.wait(Until.hasObject(By.pkg("com.android.documentsui")), 5000))
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(By.pkg(context.packageName)), 5000))
            assertFalse(sync.isConfigured)
            assertEquals(before, sync.exportRecords().mapValues { record -> record.value.toString() })
            shot("pc-file-cancel")
        }
    }

    @Test fun connectionBusyErrorRetryAndConflictCancelKeepSyntheticRecords() {
        val sync = PcSync.get(context)
        require(!sync.isConfigured)
        val before = sync.exportRecords().mapValues { it.value.toString() }
        // Local fixture only. No request is made to this deliberately non-resolving endpoint.
        val config = JSONObject().put("url", "https://quality.invalid")
            .put("token", "q".repeat(32)).put("fingerprint", "a".repeat(64))
            .put("server_id", "c455317d-f590-47e6-bffd-dd752e07f178")
        try {
            runBlocking { sync.configure(config.toString()) }
            ActivityScenario.launch<PcConnectionActivity>(Intent(context, PcConnectionActivity::class.java)).use { scenario ->
                fun operation(block: suspend () -> Unit) {
                    scenario.onActivity { activity ->
                        activity.javaClass.getDeclaredMethod("runTask", kotlin.jvm.functions.Function1::class.java)
                            .apply { isAccessible = true }.invoke(activity, block)
                    }
                }
                val pending = CompletableDeferred<Unit>()
                operation { pending.await(); throw java.net.ConnectException("Synthetic offline fixture") }
                onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription("PC 연결 처리 중"))
                    .check(matches(androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility(androidx.test.espresso.matcher.ViewMatchers.Visibility.VISIBLE)))
                onView(withText("지금 동기화")).check(matches(not(isEnabled())))
                onView(withText("연결 해제")).check(matches(not(isEnabled())))
                onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription("PC 연결 처리 중")).perform(scrollTo())
                shot("pc-busy")
                pending.complete(Unit)
                assertTrue(device.wait(Until.hasObject(By.textContains("PC에 연결하지 못했습니다")), 5000))
                onView(withText("지금 동기화")).check(matches(isEnabled()))
                shot("pc-offline")
                operation { /* Synthetic successful transport, without a network or database write. */ }
                onView(withText("지금 동기화")).perform(scrollTo())
                assertTrue(device.wait(Until.hasObject(By.text("지금 동기화").enabled(true)), 5000))
                operation { throw SyncConflict(listOf("검증용 루틴 · 검증용 날짜")) }
                assertTrue(device.wait(Until.hasObject(By.text("양쪽에서 수정한 기록")), 5000))
                shot("pc-conflict")
                onView(withText("나중에")).perform(click())
                assertEquals(before, sync.exportRecords().mapValues { it.value.toString() })
            }
        } finally {
            runBlocking { sync.disconnect() }
        }
        assertFalse(sync.isConfigured)
    }

    @Test fun invalidNumericTargetStaysOpenAndTargetTypeSurvivesRecreation() {
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java).putExtra("habitType", HabitType.NUMERICAL.value)).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.nameInput).setText("검증용 수치 목표")
                activity.findViewById<EditText>(R.id.targetInput).setText(".")
                activity.findViewById<android.view.View>(R.id.buttonSave).performClick()
                assertFalse(activity.isFinishing)
                assertNotNull((activity.findViewById<EditText>(R.id.targetInput).parent as android.view.ViewGroup).findViewWithTag<android.widget.TextView>("loop-a-field-error"))
                activity.targetType = org.isoron.uhabits.core.models.NumericalHabitType.AT_MOST
            }
            shot("numeric-invalid")
            scenario.recreate()
            scenario.onActivity { assertEquals(org.isoron.uhabits.core.models.NumericalHabitType.AT_MOST, it.targetType) }
        }
    }

    @Test fun settingsAboutOpensInstalledActivityAndReturns() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var aboutTitle: String
            scenario.onActivity { aboutTitle = it.getString(R.string.about) }
            clickSettingsPreference(aboutTitle)

            val installedVersion = context.packageManager
                .getPackageInfo(context.packageName, 0).versionName!!
            onView(withId(R.id.tvVersion))
                .check(matches(isDisplayed()))
                .check(matches(withText(containsString(installedVersion))))
            instrumentation.runOnMainSync {
                assertTrue(
                    ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .any { it is AboutActivity && it.packageName == context.packageName }
                )
            }

            device.pressBack()
            onView(withText(aboutTitle)).check(matches(isDisplayed()))
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test fun settingsInternalLinksUseInstalledPackage() {
        val sync = PcSync.get(context)
        require(!sync.isConfigured) { "This test requires an unpaired quality app" }
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            lateinit var aboutTitle: String
            lateinit var pcTitle: String
            scenario.onActivity { activity ->
                aboutTitle = activity.getString(R.string.about)
                pcTitle = activity.getString(R.string.showcase_pc_connection)
            }
            clickSettingsPreference(aboutTitle)
            assertTrue(device.wait(Until.hasObject(By.res(java.util.regex.Pattern.compile(".*:id/tvVersion"))), 5000))
            instrumentation.runOnMainSync {
                assertTrue(
                    ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .any { it is AboutActivity && it.packageName == context.packageName }
                )
            }
            shot("settings-about-link")
            device.pressBack()
            onView(settingsPreferenceTitle(aboutTitle)).check(matches(isDisplayed()))
            assertEquals(Lifecycle.State.RESUMED, scenario.state)

            clickSettingsPreference(pcTitle)
            assertTrue(
                "The unpaired PC connection heading should appear after clicking the Settings row",
                device.wait(Until.hasObject(By.pkg(context.packageName).text("아직 연결하지 않았어요")), 5000)
            )
            instrumentation.runOnMainSync {
                val pcActivity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<PcConnectionActivity>().single()
                assertEquals(ComponentName(context, PcConnectionActivity::class.java), pcActivity.intent.component)
            }
            shot("settings-pc-unpaired")
            device.pressBack()
            onView(settingsPreferenceTitle(pcTitle)).check(matches(isDisplayed()))
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            assertFalse(sync.isConfigured)
        }
    }

    private fun settingsPreferenceTitle(title: String) = allOf(withId(android.R.id.title), withText(title))

    private fun clickSettingsPreference(title: String) {
        onView(withId(androidx.preference.R.id.recycler_view)).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(settingsPreferenceTitle(title)),
                click()
            )
        )
    }

    @Test fun frequencyOptionsFitWidthAndCustomSaveIsReachable() {
        var picked: Pair<Int, Int>? = null
        ActivityScenario.launch<EditHabitActivity>(Intent(context, EditHabitActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                FrequencyPickerDialog(3, 14).apply { onFrequencyPicked = { n, d -> picked = n to d } }
                    .showNow(activity.supportFragmentManager, "quality-fit")
            }
            scenario.onActivity { activity ->
                val dialog = (activity.supportFragmentManager.findFragmentByTag("quality-fit") as FrequencyPickerDialog).dialog!!
                listOf(R.id.everyXDaysContainer, R.id.xTimesPerWeekContainer, R.id.xTimesPerMonthContainer, R.id.xTimesPerYDaysContainer).forEach { id ->
                    val row = dialog.findViewById<android.widget.LinearLayout>(id)!!
                    for (index in 0 until row.childCount) {
                        val child = row.getChildAt(index)
                        if (child.visibility != android.view.View.GONE) {
                            assertTrue("Frequency child extends past right edge", child.right <= row.width)
                            assertTrue("Frequency child extends past left edge", child.left >= 0)
                        }
                    }
                }
            }
            onView(withId(R.id.xTimesPerYDaysYTextView)).perform(scrollTo(), click(), replaceText("999"))
            shot("frequency-custom-reachable")
            onView(withId(android.R.id.button1)).perform(click())
            assertEquals(3 to 999, picked)
            scenario.onActivity { activity ->
                FrequencyPickerDialog(3, 7).apply { onFrequencyPicked = { n, d -> picked = n to d } }
                    .showNow(activity.supportFragmentManager, "quality-fit-cancel")
            }
            onView(withId(android.R.id.button2)).perform(click())
            assertEquals(3 to 999, picked)
        }
    }
}
