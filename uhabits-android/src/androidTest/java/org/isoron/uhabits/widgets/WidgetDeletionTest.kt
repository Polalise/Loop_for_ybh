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
package org.isoron.uhabits.widgets

import android.appwidget.AppWidgetManager
import android.content.Intent
import androidx.preference.PreferenceManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.isoron.uhabits.BaseAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetDeletionTest : BaseAndroidTest() {
    @Test
    fun deletesOnlyTheOrphanedWidgetOnRepeatedNotifications() {
        val orphanedWidgetId = 123
        val linkedWidgetId = 124
        val unknownWidgetId = 125
        val orphanedKey = "widget-000123-habit"
        val linkedKey = "widget-000124-habit"
        val orphanedHabit = fixtures.createEmptyHabit()
        val linkedHabit = fixtures.createEmptyHabit()
        val orphanedHabitId = requireNotNull(orphanedHabit.id)
        val linkedHabitId = requireNotNull(linkedHabit.id)
        val widgetPrefs = appComponent.widgetPreferences
        widgetPrefs.addWidget(orphanedWidgetId, longArrayOf(orphanedHabitId))
        widgetPrefs.addWidget(linkedWidgetId, longArrayOf(linkedHabitId))
        habitList.remove(orphanedHabit)
        assertNull(habitList.getById(orphanedHabitId))

        val sharedPrefs = PreferenceManager.getDefaultSharedPreferences(targetContext)
        assertTrue(sharedPrefs.contains(orphanedKey))
        val linkedValue = requireNotNull(sharedPrefs.all[linkedKey])
        val provider = CheckmarkWidgetProvider()
        val deleted = Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, orphanedWidgetId)

        provider.onReceive(targetContext, deleted)
        assertFalse(sharedPrefs.contains(orphanedKey))
        assertEquals(linkedValue, sharedPrefs.all[linkedKey])

        provider.onReceive(targetContext, deleted)
        provider.onReceive(
            targetContext,
            Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, unknownWidgetId)
        )
        assertFalse(sharedPrefs.contains(orphanedKey))
        assertEquals(linkedValue, sharedPrefs.all[linkedKey])
    }
}
