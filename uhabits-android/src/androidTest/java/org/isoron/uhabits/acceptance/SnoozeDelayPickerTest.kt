/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.android.datetimepicker.time.RadialPickerLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.isoron.platform.time.DateUtils
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.core.reminders.ReminderScheduler
import org.isoron.uhabits.notifications.SnoozeDelayPickerActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SnoozeDelayPickerTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val alarms = RecordingScheduler()
    private val habits = mutableListOf<Habit>()
    private val schedulerBackend = ReminderScheduler::class.java.getDeclaredField("sys").apply {
        isAccessible = true
    }
    private var originalBackend: Any? = null

    @Before fun setup() {
        require(context.packageName == "org.isoron.uhabits.quality")
        require(Build.VERSION.SDK_INT == 28 && Build.FINGERPRINT.contains("generic"))
        runBlocking { withContext(Dispatchers.Main) { app.taskRunner.await() } }
        originalBackend = schedulerBackend.get(app.reminderScheduler)
        schedulerBackend.set(app.reminderScheduler, alarms)
        DateUtils.setFixedLocalTime(DateUtils.getLocalTime())
    }

    @After fun cleanup() {
        val backend = originalBackend ?: return
        try {
            habits.forEach { habit ->
                val id = requireNotNull(habit.id)
                app.widgetPreferences.removeSnoozeTime(id)
                app.habitList.getById(id)?.let(app.habitList::remove)
            }
        } finally {
            DateUtils.setFixedLocalTime(null)
            schedulerBackend.set(app.reminderScheduler, backend)
        }
    }

    @Test fun deletedHabitClosesOnRecreationAndPreservesOtherAlarm() {
        val deleted = habit("Deleted snooze target")
        val remaining = habit("Other snooze target")
        val remainingId = requireNotNull(remaining.id)
        app.reminderScheduler.snoozeReminder(remaining, 45L)
        val existing = alarms.scheduled.single()
        assertEquals(remainingId, existing.habitId)
        val otherSnooze = app.widgetPreferences.getSnoozeTime(remainingId)

        launch(deleted).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            val observer = RecreatedPickerObserver()
            context.registerActivityLifecycleCallbacks(observer)
            try {
                scenario.onActivity {
                    app.habitList.remove(deleted)
                    assertNull(app.habitList.getById(requireNotNull(deleted.id)))
                    it.recreate()
                }
                assertTrue("The recreated picker must close", observer.closed.await(10, TimeUnit.SECONDS))
            } finally {
                context.unregisterActivityLifecycleCallbacks(observer)
            }
        }

        assertEquals(listOf(existing), alarms.scheduled)
        assertEquals(otherSnooze, app.widgetPreferences.getSnoozeTime(remainingId))
        assertEquals(0L, app.widgetPreferences.getSnoozeTime(requireNotNull(deleted.id)))
    }

    @Test fun delayChoiceSchedulesOnce() {
        val habit = habit("Delay snooze target")
        val delay = context.resources.getIntArray(R.array.snooze_picker_values).first()
        val expectedTime = DateUtils.applyTimezone(DateUtils.getLocalTime()) + delay * DateUtils.MINUTE_LENGTH

        launch(habit).use { scenario ->
            onView(withText(context.resources.getStringArray(R.array.snooze_picker_names).first())).perform(click())
            assertEquals(Lifecycle.State.DESTROYED, scenario.state)
        }

        assertEquals(listOf(ScheduledAlarm(requireNotNull(habit.id), expectedTime)), alarms.scheduled)
    }

    @Test fun customTimeChoiceSchedulesOnce() {
        val habit = habit("Custom snooze target")
        val hour = 21
        val minute = 35

        launch(habit).use { scenario ->
            onView(withText(context.resources.getStringArray(R.array.snooze_picker_names).last())).perform(click())
            onView(withId(R.id.time_picker)).check { view, error ->
                if (error != null) throw error
                (view as RadialPickerLayout).setTime(hour, minute)
            }
            onView(withId(R.id.done_button)).perform(click())
            assertEquals(Lifecycle.State.DESTROYED, scenario.state)
        }

        val expectedTime = DateUtils.getUpcomingTimeInMillis(hour, minute)
        assertEquals(listOf(ScheduledAlarm(requireNotNull(habit.id), expectedTime)), alarms.scheduled)
    }

    private fun habit(name: String): Habit = app.modelFactory.buildHabit().apply {
        this.name = name
        reminder = Reminder(8, 15, WeekdayList.EVERY_DAY)
        app.habitList.add(this)
        habits.add(this)
    }

    private fun launch(habit: Habit): ActivityScenario<SnoozeDelayPickerActivity> = ActivityScenario.launch(
        Intent(context, SnoozeDelayPickerActivity::class.java).setData(Uri.parse(habit.uriString))
    )

    private class RecreatedPickerObserver : Application.ActivityLifecycleCallbacks {
        private var recreated: Activity? = null
        val closed = CountDownLatch(1)

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is SnoozeDelayPickerActivity) recreated = activity
        }

        override fun onActivityDestroyed(activity: Activity) {
            if (activity === recreated && activity.isFinishing) closed.countDown()
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    }

    private data class ScheduledAlarm(val habitId: Long, val time: Long)

    private class RecordingScheduler : ReminderScheduler.SystemScheduler {
        val scheduled = mutableListOf<ScheduledAlarm>()

        override fun scheduleShowReminder(reminderTime: Long, habit: Habit, timestamp: Long): ReminderScheduler.SchedulerResult {
            scheduled.add(ScheduledAlarm(requireNotNull(habit.id), reminderTime))
            return ReminderScheduler.SchedulerResult.OK
        }

        override fun scheduleWidgetUpdate(updateTime: Long) = ReminderScheduler.SchedulerResult.IGNORED

        override fun log(componentName: String, msg: String) = Unit
    }
}
