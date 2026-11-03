/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.intro.IntroActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IntroAFlowTest {
    @Test fun allMessagesSurviveNavigationAndRecreation() {
        val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        ActivityScenario.launch(IntroActivity::class.java).use { scenario ->
            val titles = intArrayOf(R.string.intro_title_1, R.string.intro_title_2, R.string.intro_title_4)
            val descriptions = intArrayOf(R.string.intro_description_1, R.string.intro_description_2, R.string.intro_description_4)
            repeat(3) { step ->
                onView(withText(titles[step])).check(matches(isDisplayed()))
                onView(withText(descriptions[step])).check(matches(isDisplayed()))
                device.waitForIdle()
                android.os.SystemClock.sleep(500)
                assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "a-intro-${step + 1}.png")))
                if (step == 1) {
                    scenario.recreate()
                    onView(withText(titles[step])).check(matches(isDisplayed()))
                }
                onView(withText(if (step == 2) R.string.loop_a_intro_start else R.string.loop_a_intro_next)).perform(click())
            }
        }
    }
}
