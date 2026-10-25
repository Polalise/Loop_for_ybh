/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withClassName
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import org.hamcrest.CoreMatchers.allOf
import org.hamcrest.CoreMatchers.endsWith
import org.hamcrest.Matcher
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysText
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeName
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeQuestion
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeDescription
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.isoron.uhabits.activities.habits.list.views.NumberButtonView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YbhFunctionalTest : BaseUserInterfaceTest() {
    @Test
    fun shouldCreateNumericalHabitAndRecordValueWithNotes() {
        launchApp()
        clickMenu(MenuItem.ADD)
        clickText("Measurable")
        typeName("Protein target")
        typeQuestion("How much protein today?")
        typeDescription("Daily intake")
        onView(withId(R.id.unitInput)).perform(scrollTo(), replaceText("g"), closeSoftKeyboard())
        onView(withId(R.id.targetInput)).perform(scrollTo(), replaceText("100"), closeSoftKeyboard())
        clickSave()
        verifyDisplaysText("Protein target")
        onView(allOf(withClassName(endsWith("HabitCardView")), hasDescendant(withText("Protein target"))))
            .perform(object : ViewAction {
                override fun getConstraints(): Matcher<View> = isDisplayed()
                override fun getDescription() = "Open today's numerical entry"
                override fun perform(controller: UiController, view: View) {
                    fun findNumber(node: View): NumberButtonView? {
                        if (node is NumberButtonView) return node
                        if (node is ViewGroup) {
                            for (i in 0 until node.childCount) {
                                val found = findNumber(node.getChildAt(i))
                                if (found != null) return found
                            }
                        }
                        return null
                    }
                    requireNotNull(findNumber(view)).performClick()
                    controller.loopMainThreadUntilIdle()
                }
            })
        onView(withId(R.id.value)).perform(replaceText("120"), closeSoftKeyboard())
        onView(withId(R.id.notes)).perform(replaceText("Meals and supplement"), closeSoftKeyboard())
        onView(withId(R.id.saveBtn)).perform(click())
        device.waitForIdle()
        val app = ApplicationProvider.getApplicationContext<HabitsApplication>()
        val habit = app.component.habitList.first { it.name == "Protein target" }
        assertTrue(habit.isNumerical)
        assertEquals(100.0, habit.targetValue, 0.001)
        assertEquals("g", habit.unit)
        val entry = habit.originalEntries.getKnown().first()
        assertEquals(120000, entry.value)
        assertEquals("Meals and supplement", entry.notes)
        launchApp()
        verifyDisplaysText("Protein target")
    }
}
