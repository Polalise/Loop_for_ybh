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
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.ImageView
import android.widget.StackView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.platform.utils.StringUtils.Companion.joinLongs
import org.isoron.uhabits.BaseAndroidTest
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.core.commands.DeleteHabitsCommand
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.receivers.WidgetReceiver
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StackWidgetDeletionTest : BaseAndroidTest() {
    @Test
    fun deletedRowDoesNotShiftTheNextRowUntilRefresh() {
        val (a, b, c) = listOf("A", "B", "C").map(::createHabit)
        val ids = longArrayOf(a.id!!, b.id!!, c.id!!)
        val factory = StackRemoteViewsFactory(
            targetContext,
            Intent()
                .putExtra(StackWidgetService.WIDGET_TYPE, StackWidgetType.CHECKMARK.value)
                .putExtra(StackWidgetService.HABIT_IDS, joinLongs(ids))
        )
        factory.onCreate()
        assertEquals(3, factory.getCount())
        habitList.remove(b)

        assertEquals(b.id, factory.getItemId(1))
        assertNull(factory.getViewAt(1))
        assertEquals(c.id, factory.getItemId(2))
        assertNotNull(factory.getViewAt(2))

        factory.onDataSetChanged()
        assertEquals(listOf(a.id, c.id), (0 until factory.getCount()).map(factory::getItemId))
        assertNotNull(factory.getViewAt(1))
        assertNull(factory.getViewAt(2))
    }

    @Test
    fun installedStackKeepsRemainingRowsAndTheirClickTargets() {
        assumeTrue(targetContext.packageName == "org.isoron.uhabits.quality")
        val (a, b, c) = listOf("A", "B", "C").map(::createHabit)
        val priorEntry = Entry(day(1), Entry.YES_MANUAL, "original note")
        a.originalEntries.add(priorEntry)
        val widgetPrefs = appComponent.widgetPreferences
        val manager = AppWidgetManager.getInstance(targetContext)
        val host = AppWidgetHost(targetContext, 119)
        val widgetId = host.allocateAppWidgetId()
        val separateWidgetId = host.allocateAppWidgetId()
        val ids = longArrayOf(a.id!!, b.id!!, c.id!!)
        val separateIds = longArrayOf(a.id!!)
        val providerName = ComponentName(targetContext, CheckmarkWidgetProvider::class.java)
        val updater = appComponent.widgetUpdater
        try {
            widgetPrefs.addWidget(widgetId, ids)
            widgetPrefs.addWidget(separateWidgetId, separateIds)
            assumeTrue(
                "Grant app widget binding to the disposable .quality test app",
                manager.bindAppWidgetIdIfAllowed(widgetId, providerName) &&
                    manager.bindAppWidgetIdIfAllowed(separateWidgetId, providerName)
            )
            val info = manager.getAppWidgetInfo(widgetId)
            updater.startListening()
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                lateinit var widget: View
                scenario.onActivity { activity ->
                    host.startListening()
                    // Use the framework inflater, as a launcher does.
                    val hostContext = ContextThemeWrapper(targetContext, android.R.style.Theme_Material_Light)
                    widget = host.createView(hostContext, widgetId, info).apply {
                        updateAppWidgetSize(null, 180, 180, 180, 180)
                    }
                    activity.setContentView(widget)
                }
                fun delete(habit: Habit) {
                    scenario.onActivity {
                        appComponent.commandRunner.run(DeleteHabitsCommand(habitList, listOf(habit)))
                    }
                }
                fun awaitStack(count: Int) = awaitOnMain("stack with $count rows") {
                    val stack = widget.findViewById<StackView>(R.id.checkmarkStackWidgetView)
                    stack?.adapter?.count == count
                }
                fun clickRow(position: Int, habit: Habit) {
                    scenario.onActivity {
                        widget.findViewById<StackView>(R.id.checkmarkStackWidgetView)
                            .displayedChild = position
                    }
                    awaitOnMain("rendered row for ${habit.name}") {
                        val stack = widget.findViewById<StackView>(R.id.checkmarkStackWidgetView)
                        stack.displayedChild == position &&
                            stack.currentView?.findViewById<ImageView>(R.id.imageView)?.drawable != null &&
                            stack.adapter.getItemId(position) == habit.id
                    }
                    val center = IntArray(2)
                    scenario.onActivity {
                        WidgetReceiver.clearLastReceivedIntent()
                        val stack = widget.findViewById<StackView>(R.id.checkmarkStackWidgetView)
                        val button = stack.currentView.findViewById<View>(R.id.button)
                        button.getLocationOnScreen(center)
                        center[0] += button.width / 2
                        center[1] += button.height / 2
                    }
                    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                    assertTrue(device.click(center[0], center[1]))
                    awaitOnMain("click for ${habit.name}") {
                        val intent = WidgetReceiver.lastReceivedIntent
                        intent?.action == WidgetReceiver.ACTION_TOGGLE_REPETITION &&
                            appComponent.intentParser.parseCheckmarkIntent(intent).habit.uuid == habit.uuid
                    }
                    awaitOnMain("record for ${habit.name}") {
                        habit.originalEntries.get(day(0)).value == Entry.YES_MANUAL
                    }
                }

                updater.updateWidgets()
                awaitStack(3)
                delete(b)
                awaitStack(2)
                clickRow(0, a)
                clickRow(1, c)
                assertEquals(priorEntry, a.originalEntries.get(priorEntry.date))
                assertTrue(ids.contentEquals(widgetPrefs.getHabitIdsFromWidgetId(widgetId)))
                assertTrue(separateIds.contentEquals(widgetPrefs.getHabitIdsFromWidgetId(separateWidgetId)))

                delete(c)
                awaitOnMain("single checkmark widget") {
                    widget.findViewById<StackView>(R.id.checkmarkStackWidgetView) == null &&
                        widget.findViewById<ImageView>(R.id.imageView)?.drawable != null
                }
                delete(a)
                awaitOnMain("missing habit error") {
                    widget.findViewById<TextView>(R.id.label)?.text ==
                        targetContext.getString(R.string.habit_not_found)
                }
                assertTrue(separateIds.contentEquals(widgetPrefs.getHabitIdsFromWidgetId(separateWidgetId)))
            }
        } finally {
            updater.stopListening()
            host.stopListening()
            host.deleteAppWidgetId(widgetId)
            host.deleteAppWidgetId(separateWidgetId)
        }
    }

    private fun createHabit(name: String) = fixtures.createEmptyHabit().apply {
        this.name = name
    }

    private fun awaitOnMain(description: String, condition: () -> Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            var matches = false
            instrumentation.runOnMainSync { matches = condition() }
            if (matches) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Timed out waiting for $description")
    }
}
