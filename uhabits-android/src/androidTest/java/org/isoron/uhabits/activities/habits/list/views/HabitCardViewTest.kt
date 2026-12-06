/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.activities.habits.list.views

import android.content.ContentUris
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.util.Log
import android.util.TypedValue
import android.view.ViewGroup
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.longClick
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseViewTest
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.habits.show.ShowHabitActivity
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.utils.StyledResources
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@MediumTest
class HabitCardViewTest : BaseViewTest() {

    val PATH = "habits/list/HabitCardView"
    private lateinit var view: HabitCardView
    private lateinit var habit1: Habit
    private lateinit var habit2: Habit
    private lateinit var today: LocalDate

    override fun setUp() {
        super.setUp()
        setTheme(R.style.AppBaseTheme)

        habit1 = fixtures.createLongHabit()
        habit2 = fixtures.createLongNumericalHabit()
        today = getToday()

        val entries = habit1
            .computedEntries
            .getByInterval(today.minus(300), today)
            .map { it.value }.toIntArray()

        view = component.getHabitCardViewFactory().create().apply {
            habit = habit1
            values = entries
            score = habit1.scores[today].value
            isSelected = false
            buttonCount = 5
        }
        latch.countDown()

        latch.await()
        measureView(view, dpToPixels(400), dpToPixels(50))
    }

    @Test
    fun testRender() {
        assertRenders(view, "$PATH/render.png")
    }

    @Test
    fun testRender_selected() {
        view.isSelected = true
        measureView(view, dpToPixels(400), dpToPixels(50))
        assertRenders(view, "$PATH/render_selected.png")
    }

    @Test
    fun testRender_numerical() {
        view.apply {
            habit = habit2
            values = habit2
                .computedEntries
                .getByInterval(today.minus(300), today)
                .map { it.value }.toIntArray()
            completed = habit2
                .computedEntries
                .getByInterval(today.minus(300), today)
                .map { it.completed }.toBooleanArray()
        }
        assertRenders(view, "$PATH/render_numerical.png")
    }

    @Test
    fun testChangeModel() {
        habit1.name = "Wake up early"
        habit1.color = PaletteColor(2)
        habit1.observable.notifyListeners()
        Thread.sleep(500)
        assertRenders(view, "$PATH/render_changed.png")
    }

    @Test
    @SdkSuppress(minSdkVersion = 28, maxSdkVersion = 28)
    fun testApi28RippleContentNeedsThemeAtLoad() {
        val themed = (view.getChildAt(0) as ViewGroup).background as RippleDrawable
        val child = themed.getDrawable(0) as ColorDrawable
        val value = TypedValue()
        assertTrue(view.context.theme.resolveAttribute(R.attr.cardBgColor, value, true))
        assertEquals(value.data, child.color)

        val unthemed = view.resources.getDrawable(R.drawable.ripple, null) as RippleDrawable
        assertEquals(1, unthemed.numberOfLayers)
        assertNull(unthemed.getDrawable(0))
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try {
            unthemed.setBounds(0, 0, bitmap.width, bitmap.height)
            val failure = runCatching { unthemed.draw(Canvas(bitmap)) }.exceptionOrNull()
            assertTrue(failure is NullPointerException)
            assertEquals("drawContent", failure!!.stackTrace.first().methodName)
            Log.i(LOG_TAG, "target=${view.context.javaClass.name} child=${child.javaClass.simpleName} " +
                "color=${child.color.toUInt().toString(16)}; no theme: ${failure.stackTrace.first()}")
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun testActivityUnselectedCardDrawsAndOpensHabit() {
        withHabitList { activity, habit ->
            onMain { assertActivityCardDraw(activity, habit, selected = false) }
            withOpenedHabit(habit) { shown ->
                assertEquals(habit.id, ContentUris.parseId(shown.intent.data!!))
            }
        }
    }

    @Test
    fun testActivityUnselectedCardClosesWhenHabitIdAssertionFails() {
        withHabitList { _, habit ->
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            val destroyed = CountDownLatch(1)
            var opened: ShowHabitActivity? = null
            val callback = ActivityLifecycleCallback { activity, stage ->
                if (activity === opened && stage == Stage.DESTROYED) destroyed.countDown()
            }
            try {
                var assertionFailure: AssertionError? = null
                val propagatedFailure = runCatching {
                    withOpenedHabit(habit) { shown ->
                        onMain {
                            opened = shown
                            monitor.addLifecycleCallback(callback)
                        }
                        val wrongId = requireNotNull(habit.id) + 1
                        val shownId = ContentUris.parseId(shown.intent.data!!)
                        try {
                            assertEquals(wrongId, shownId)
                        } catch (failure: AssertionError) {
                            assertionFailure = failure
                            throw failure
                        }
                    }
                }.exceptionOrNull()

                assertNotNull("The incorrect habit ID must fail its assertion", assertionFailure)
                assertSame(assertionFailure, propagatedFailure)
                assertTrue("The opened ShowHabitActivity reached DESTROYED", destroyed.await(8, TimeUnit.SECONDS))
            } finally {
                onMain {
                    monitor.removeLifecycleCallback(callback)
                    opened?.takeUnless { it.isFinishing }?.finish()
                }
            }
        }
    }

    @Test
    fun testActivitySelectedCardDrawsAndClickClearsSelection() {
        withHabitList { activity, habit ->
            onView(withText(habit.name)).perform(longClick())
            onMain {
                assertEquals(listOf(habit.id), activity.component.habitCardListAdapter.getSelected().map { it.id })
                assertActivityCardDraw(activity, habit, selected = true)
            }
            onView(withText(habit.name)).perform(click())
            onMain {
                assertTrue(activity.component.habitCardListAdapter.getSelected().isEmpty())
                assertFalse(findCard(activity, habit).isSelected)
            }
        }
    }

    private fun withHabitList(action: (ListHabitsActivity, Habit) -> Unit) {
        val habit = fixtures.createEmptyHabit().apply { name = "Ripple theme fixture" }
        habitList.update(habit)
        prefs.isFirstRun = false
        StyledResources.setFixedTheme(null)
        try {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val intent = Intent(targetContext, ListHabitsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            // ListHabitsActivity consumes its launch intent during onResume.
            val activity = instrumentation.startActivitySync(intent) as ListHabitsActivity
            try {
                val device = UiDevice.getInstance(instrumentation)
                assertTrue("Fixture card is visible", device.wait(Until.hasObject(By.text(habit.name)), 8_000))
                action(activity, habit)
            } finally {
                onMain { activity.finish() }
                instrumentation.waitForIdleSync()
            }
        } finally {
            StyledResources.setFixedTheme(R.style.AppBaseTheme)
        }
    }

    private fun withOpenedHabit(habit: Habit, assertion: (ShowHabitActivity) -> Unit) {
        onView(withText(habit.name)).perform(click())
        val shown = onMain {
            ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED).filterIsInstance<ShowHabitActivity>().single()
        }
        try {
            assertion(shown)
        } finally {
            onMain { shown.finish() }
        }
    }

    private fun <T> onMain(action: () -> T): T {
        val task = FutureTask<T> { action() }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task)
        return task.get()
    }

    private fun findCard(activity: ListHabitsActivity, habit: Habit): HabitCardView {
        val list = activity.component.listHabitsRootView.listView
        return (0 until list.childCount).map { list.getChildAt(it) }
            .filterIsInstance<HabitCardView>().single { it.habit?.id == habit.id }
    }

    private fun assertActivityCardDraw(activity: ListHabitsActivity, habit: Habit, selected: Boolean) {
        val card = findCard(activity, habit)
        assertSame(activity, card.context)
        assertTrue(card.isAttachedToWindow)
        assertEquals(selected, card.isSelected)
        val frame = card.getChildAt(0)
        val background = frame.background
        val color = if (selected) {
            (background as ColorDrawable).color
        } else {
            val ripple = background as RippleDrawable
            assertEquals(1, ripple.numberOfLayers)
            (ripple.getDrawable(0) as ColorDrawable).color
        }
        val attr = if (selected) R.attr.routineCompleted else R.attr.cardBgColor
        val resolved = TypedValue()
        assertTrue(activity.theme.resolveAttribute(attr, resolved, true))
        assertEquals(resolved.data, color)

        val bitmap = Bitmap.createBitmap(card.width, card.height, Bitmap.Config.ARGB_8888)
        try {
            card.draw(Canvas(bitmap))
            assertEquals(color, bitmap.getPixel(frame.left + 1, frame.top + frame.height / 2))
            val state = if (selected) "selected" else "unselected"
            File(activity.filesDir, "habit-card-$state.png").outputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            Log.i(LOG_TAG, "$state ${background.javaClass.simpleName} color=${color.toUInt().toString(16)}")
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val LOG_TAG = "HabitCardRippleTest"
    }
}
