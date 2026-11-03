/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.clearText
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.NumberDialog
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.sync.PcSync
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Synthetic callbacks only; no routine record or notification is written. */
class NumberDialogPrecisionTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val prefs get() = context.component.preferences
    private var owned = false
    private var originalSkip = false
    private var originalQuestions = false
    private var originalLocale = Locale.getDefault()

    @Before fun guard() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(!PcSync.get(context).isConfigured)
        originalSkip = prefs.isSkipEnabled
        originalQuestions = prefs.areQuestionMarksEnabled
        originalLocale = Locale.getDefault()
        owned = true
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            prefs.isSkipEnabled = true
            prefs.areQuestionMarksEnabled = true
        }
    }

    @After fun cleanup() {
        if (!owned) return
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            prefs.isSkipEnabled = originalSkip
            prefs.areQuestionMarksEnabled = originalQuestions
        }
        Locale.setDefault(originalLocale)
    }

    private fun show(scenario: ActivityScenario<TodayActivity>, value: Double, notes: String = "", locale: Locale? = null, picked: (Double, String) -> Unit): NumberDialog {
        lateinit var dialog: NumberDialog
        scenario.onActivity { activity ->
            locale?.let { Locale.setDefault(it) }
            dialog = NumberDialog().apply {
                arguments = Bundle().apply { putDouble("value", value); putString("notes", notes); putInt("color", 0xff087c69.toInt()) }
                onToggle = picked
            }
            dialog.showNow(activity.supportFragmentManager, "quality-number-probe")
        }
        closeSoftKeyboard()
        return dialog
    }

    private fun saveUnchanged(value: Double, locale: Locale) {
        Locale.setDefault(locale)
        var saved: Double? = null
        ActivityScenario.launch<TodayActivity>(Intent(context, TodayActivity::class.java)).use { scenario ->
            show(scenario, value, locale = locale) { amount, _ -> saved = amount }
            onView(withId(R.id.value)).check(matches(withText(value.toString().replace('.', java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator))))
            onView(withId(R.id.saveBtn)).perform(click())
            assertEquals(value, saved!!, 0.0)
        }
    }

    @Test fun thirdDecimalSurvivesUnchangedSave() = saveUnchanged(70.125, Locale.US)

    @Test fun smallValidAmountSurvivesUnchangedSave() = saveUnchanged(0.005, Locale.US)

    @Test fun fourThousandthsSurviveUnchangedSave() = saveUnchanged(0.004, Locale.US)

    @Test fun oneThousandthSurvivesUnchangedSave() = saveUnchanged(0.001, Locale.US)

    @Test fun twoThousandthsSurviveUnchangedSave() = saveUnchanged(0.002, Locale.US)

    @Test fun commaLocalePreservesThirdDecimal() = saveUnchanged(70.125, Locale.GERMANY)

    private fun saveMalformedAmount(text: String, locale: Locale, collision: Boolean = false) {
        Locale.setDefault(locale)
        var saved: Double? = null
        ActivityScenario.launch<TodayActivity>(Intent(context, TodayActivity::class.java)).use { scenario ->
            show(scenario, 70.125, locale = locale) { amount, _ -> saved = amount }
            onView(withId(R.id.value)).perform(clearText(), typeText(text)).check(matches(withText(text)))
            onView(withId(R.id.saveBtn)).perform(click())
            assertNull("Invalid input must not invoke Save", saved)
            onView(withId(R.id.numberError)).check { view, error ->
                if (error != null) throw error
                val message = (view as android.widget.TextView).text.toString()
                val bounds = android.graphics.Rect()
                org.junit.Assert.assertTrue("Validation text must be visible", view.getGlobalVisibleRect(bounds) && bounds.height() == view.height && bounds.width() == view.width)
                if (collision) {
                    val base = context.getString(R.string.numeric_amount_unavailable_error)
                    val hint = if (prefs.isSkipEnabled) " " + context.getString(R.string.numeric_amount_skip_hint, context.getString(R.string.skip_day)) else ""
                    assertEquals(base + hint, message)
                } else {
                    org.junit.Assert.assertTrue(message, message.contains("2147483"))
                }
            }
        }
    }

    @Test fun repeatedDecimalSeparatorPreservesAmount() = saveMalformedAmount("1.2.3", Locale.US)

    @Test fun repeatedCommaSeparatorPreservesAmount() = saveMalformedAmount("1,2,3", Locale.GERMANY)

    @Test fun typedSkipCollisionPreservesOriginalAmount() {
        for (text in listOf("0.003", "0.0026", "0.0034")) saveMalformedAmount(text, Locale.US, true)
    }

    @Test fun collisionWithSkipDisabledDoesNotSuggestHiddenButton() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { prefs.isSkipEnabled = false }
        saveMalformedAmount("0.003", Locale.US, true)
    }

    @Test fun maximumRawAmountSurvivesUnchangedSave() = saveUnchanged(Int.MAX_VALUE / 1000.0, Locale.US)

    @Test fun invalidNumericRangePreservesOriginalAmount() {
        val failures = mutableListOf<String>()
        for (text in listOf("-1", "NaN", "∞", "2147483.648", "99999999999999999999")) {
            var saved: Double? = null
            ActivityScenario.launch<TodayActivity>(Intent(context, TodayActivity::class.java)).use { scenario ->
                show(scenario, 70.125, locale = Locale.US) { amount, _ -> saved = amount }
                // Defensive validation of pasted/restored text, not a claim all symbols can be typed by this IME.
                onView(withId(R.id.value)).perform(replaceText(text)).check(matches(withText(text)))
                closeSoftKeyboard()
                onView(withId(R.id.saveBtn)).perform(click())
                if (saved != null) failures.add("$text -> $saved")
                onView(withId(R.id.numberError)).check { view, error ->
                    if (error != null) throw error
                    val message = (view as android.widget.TextView).text.toString()
                    val bounds = android.graphics.Rect()
                    org.junit.Assert.assertTrue("Validation text must be visible", view.getGlobalVisibleRect(bounds) && bounds.height() == view.height && bounds.width() == view.width)
                    org.junit.Assert.assertTrue(message, message.contains("2147483"))
                }
            }
        }
        org.junit.Assert.assertTrue(failures.joinToString("; "), failures.isEmpty())
    }

    @Test fun explicitSpecialActionsKeepTheirSentinels() {
        ActivityScenario.launch<TodayActivity>(Intent(context, TodayActivity::class.java)).use { scenario ->
            for ((button, expected) in listOf(R.id.skipBtnNumber to Entry.SKIP, R.id.unknownBtnNumber to Entry.UNKNOWN)) {
                var saved: Double? = null
                show(scenario, 70.125) { amount, _ -> saved = amount }
                onView(withId(button)).perform(click())
                assertEquals(expected / 1000.0, saved!!, 0.0)
            }
        }
    }

    @Test fun notesOnlyDismissalPreservesOriginalAmount() {
        var saved: Pair<Double, String>? = null
        ActivityScenario.launch<TodayActivity>(Intent(context, TodayActivity::class.java)).use { scenario ->
            val dialog = show(scenario, 70.125, "기존 메모") { amount, notes -> saved = amount to notes }
            onView(withId(R.id.notes)).perform(replaceText("메모만 수정"))
            scenario.onActivity { dialog.dismiss() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertEquals(70.125 to "메모만 수정", saved)
        }
    }
}
