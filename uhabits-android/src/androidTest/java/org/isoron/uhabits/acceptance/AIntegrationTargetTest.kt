/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.Bundle
import android.os.SystemClock
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.NumberDialog
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.ui.callbacks.NumberPickerTarget
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AIntegrationTargetTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val created = mutableListOf<Habit>()
    @Before fun isolate() { require(context.packageName == "org.isoron.uhabits.ybh.pr20review") }
    @After fun clean() { created.forEach { app.habitList.remove(it) } }
    private fun habit() = app.modelFactory.buildHabit().apply {
        name = "PR20 stable numeric target"; type = HabitType.NUMERICAL; unit = "kg"; targetValue = 70.0
        app.habitList.add(this); created.add(this)
        originalEntries.add(Entry(getToday(), 70125, "original")); recompute()
    }
    private fun await(check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 7000
        while (!check() && SystemClock.uptimeMillis() < end) SystemClock.sleep(40)
        assertTrue(check())
    }
    private fun sheet(a: TodayActivity, tag: String) = (a.supportFragmentManager.findFragmentByTag(tag) as DialogFragment).dialog!!
    private fun ready(s: ActivityScenario<TodayActivity>, tag: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        await {
            var shown = false
            s.onActivity { shown = (it.supportFragmentManager.findFragmentByTag(tag) as? DialogFragment)?.dialog?.isShowing == true }
            shown
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
    @Test fun homeNumericDraftValidationAndStableTargetSurviveRecreation() {
        val h = habit()
        ActivityScenario.launch(TodayActivity::class.java).use { s ->
            s.onActivity { a -> TodayActivity::class.java.getDeclaredMethod("editNumber", Habit::class.java, org.isoron.platform.time.LocalDate::class.java).apply { isAccessible = true }.invoke(a, h, getToday()) }
            ready(s, "aNumberEditor")
            s.onActivity { a ->
                val d = sheet(a, "aNumberEditor")
                d.findViewById<EditText>(R.id.value).setText("0.003")
                d.findViewById<EditText>(R.id.notes).setText("restored home draft")
                d.findViewById<android.view.View>(R.id.saveBtn).performClick()
                assertEquals(android.view.View.VISIBLE, d.findViewById<TextView>(R.id.numberError).visibility)
                assertEquals(70125, h.originalEntries.get(getToday()).value)
            }
            s.recreate(); ready(s, "aNumberEditor")
            s.onActivity { a ->
                val d = sheet(a, "aNumberEditor")
                assertEquals("0.003", d.findViewById<EditText>(R.id.value).text.toString())
                assertEquals("restored home draft", d.findViewById<EditText>(R.id.notes).text.toString())
                assertEquals(android.view.View.VISIBLE, d.findViewById<TextView>(R.id.numberError).visibility)
                d.findViewById<EditText>(R.id.value).setText("70.125")
                d.findViewById<android.view.View>(R.id.saveBtn).performClick()
            }
            await { h.originalEntries.get(getToday()).notes == "restored home draft" }
            assertEquals(70125, h.originalEntries.get(getToday()).value)
        }
    }
    @Test fun legacyNumberPopupRestoresCallbackToItsOriginalRecord() {
        val h = habit()
        var oldCallbackCalled = false
        ActivityScenario.launch(TodayActivity::class.java).use { s ->
            s.onActivity { a ->
                NumberDialog().apply {
                    arguments = Bundle().apply { putDouble("value", 70.125); putString("notes", "original"); putInt("color", 0xff087c69.toInt()) }
                    setRecordTarget(NumberPickerTarget(h.uuid!!, getToday()))
                    onToggle = { _, _ -> oldCallbackCalled = true }
                }.show(a.supportFragmentManager, "stableLegacyNumber")
            }
            ready(s, "stableLegacyNumber")
            s.onActivity { sheet(it, "stableLegacyNumber").findViewById<EditText>(R.id.notes).setText("restored legacy draft") }
            s.recreate(); ready(s, "stableLegacyNumber")
            assertFalse(oldCallbackCalled)
            s.onActivity { a ->
                val d = sheet(a, "stableLegacyNumber")
                assertEquals("restored legacy draft", d.findViewById<EditText>(R.id.notes).text.toString())
                d.findViewById<android.view.View>(R.id.saveBtn).performClick()
            }
            await { h.originalEntries.get(getToday()).notes == "restored legacy draft" }
            assertEquals(70125, h.originalEntries.get(getToday()).value)
        }
    }
    @Test fun automationRestoresSelectedTargetAndNonDefaultAction() {
        val h = habit()
        val archived = app.modelFactory.buildHabit().apply { name = "PR20 archived"; isArchived = true; app.habitList.add(this); created.add(this) }
        ActivityScenario.launchActivityForResult<org.isoron.uhabits.automation.EditSettingActivity>(android.content.Intent(context, org.isoron.uhabits.automation.EditSettingActivity::class.java)).use { scenario ->
            scenario.onActivity { a ->
                val spinner = a.findViewById<android.widget.Spinner>(R.id.habitSpinner)
                assertFalse((0 until spinner.count).any { spinner.getItemAtPosition(it).toString() == archived.name })
                spinner.setSelection((0 until spinner.count).first { spinner.getItemAtPosition(it).toString() == h.name })
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { it.findViewById<android.widget.Spinner>(R.id.actionSpinner).setSelection(1) }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.recreate()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { a ->
                assertEquals(h.name, a.findViewById<android.widget.Spinner>(R.id.habitSpinner).selectedItem.toString())
                assertEquals(1, a.findViewById<android.widget.Spinner>(R.id.actionSpinner).selectedItemPosition)
                a.findViewById<android.view.View>(R.id.buttonSave).performClick()
            }
            val result = scenario.result
            assertEquals(android.app.Activity.RESULT_OK, result.resultCode)
            val bundle = result.resultData!!.getBundleExtra(org.isoron.uhabits.automation.EXTRA_BUNDLE)!!
            assertEquals(h.id!!, bundle.getLong("habit"))
            assertEquals(org.isoron.uhabits.automation.ACTION_DECREMENT, bundle.getInt("action"))
        }
    }

}
