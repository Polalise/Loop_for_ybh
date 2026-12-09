/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.intro.IntroActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IntroAFlowTest {
    private val app get() = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)

    @Test fun firstLauncherEntryShowsIntroOnceAndBackReturnsToToday() = withFirstRun(true) {
        launchFromLauncher().use { today ->
            onView(withText(R.string.intro_title_1)).check(matches(isDisplayed()))
            assertFalse(app.component.preferences.isFirstRun)
            assertTrue(device.pressBack())
            assertTodayWithoutIntro()

            today.recreate()
            assertTodayWithoutIntro()

            onView(withContentDescription("루틴 관리 메뉴")).perform(click())
            onView(withText("전체 기록")).perform(click())
            assertResumed<ListHabitsActivity>()
            onView(withText(R.string.intro_title_1)).check(doesNotExist())
            assertTrue(device.pressBack())
            assertTodayWithoutIntro()
        }

        launchFromLauncher().use { assertTodayWithoutIntro() }
    }

    @Test fun finishingIntroReturnsToTodayAndKeepsItDismissed() = withFirstRun(true) {
        launchFromLauncher().use {
            repeat(2) { onView(withText(R.string.loop_a_intro_next)).perform(click()) }
            onView(withText(R.string.loop_a_intro_start)).perform(click())
            assertTodayWithoutIntro()
        }

        launchFromLauncher().use { assertTodayWithoutIntro() }
    }

    @Test fun completedInstallLaunchesDirectlyToToday() = withFirstRun(false) {
        launchFromLauncher().use { assertTodayWithoutIntro() }
    }

    @Test fun allMessagesSurviveNavigationAndRecreation() {
        ActivityScenario.launch(IntroActivity::class.java).use { scenario ->
            val titles = intArrayOf(R.string.intro_title_1, R.string.intro_title_2, R.string.intro_title_4)
            val descriptions = intArrayOf(R.string.intro_description_1, R.string.intro_description_2, R.string.intro_description_4)
            repeat(3) { step ->
                onView(withText(titles[step])).check(matches(isDisplayed()))
                onView(withText(descriptions[step])).check(matches(isDisplayed()))
                device.waitForIdle()
                android.os.SystemClock.sleep(500)
                assertTrue(device.takeScreenshot(File(app.getExternalFilesDir(null), "a-intro-${step + 1}.png")))
                if (step == 1) {
                    scenario.recreate()
                    onView(withText(titles[step])).check(matches(isDisplayed()))
                }
                onView(withText(if (step == 2) R.string.loop_a_intro_start else R.string.loop_a_intro_next)).perform(click())
            }
        }
    }

    private fun launchFromLauncher(): ActivityScenario<TodayActivity> {
        val launcherIntent = requireNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
        launcherIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return ActivityScenario.launch(launcherIntent)
    }

    private fun assertTodayWithoutIntro() {
        assertTrue(device.wait(Until.hasObject(By.text("오늘도 좋은 하루예요!")), 5_000))
        assertResumed<TodayActivity>()
        onView(withText(R.string.intro_title_1)).check(doesNotExist())
    }

    private inline fun <reified T> assertResumed() {
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            assertTrue("Expected ${T::class.java.simpleName}, got $resumed", resumed.singleOrNull() is T)
        }
    }

    private fun withFirstRun(firstRun: Boolean, test: () -> Unit) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(app)
        val keys = listOf("pref_first_run", "last_hint_number", "last_hint_timestamp")
        val previous = preferences.all.filterKeys { it in keys }
        try {
            app.component.preferences.isFirstRun = firstRun
            test()
        } finally {
            preferences.edit().apply {
                keys.forEach { remove(it) }
                previous.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        is Int -> putInt(key, value)
                        is Long -> putLong(key, value)
                    }
                }
            }.apply()
        }
    }
}
