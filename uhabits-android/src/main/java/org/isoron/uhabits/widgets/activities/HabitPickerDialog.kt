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

package org.isoron.uhabits.widgets.activities

import android.app.Activity
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID
import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.core.preferences.WidgetPreferences
import org.isoron.uhabits.widgets.WidgetUpdater

class BooleanHabitPickerDialog : HabitPickerDialog() {
    override fun shouldHideNumerical() = true
    override fun getEmptyMessage() = R.string.no_boolean_habits
}

class NumericalHabitPickerDialog : HabitPickerDialog() {
    override fun shouldHideBoolean() = true
    override fun getEmptyMessage() = R.string.no_numerical_habits
}

open class HabitPickerDialog : androidx.appcompat.app.AppCompatActivity() {
    private var widgetId = INVALID_APPWIDGET_ID
    private lateinit var widgetPreferences: WidgetPreferences
    private lateinit var widgetUpdater: WidgetUpdater
    private var selection: org.isoron.uhabits.activities.common.dialogs.RoutineSelectionView? = null
    private var dialog: org.isoron.uhabits.activities.common.dialogs.ValueInputDialog? = null
    protected open fun shouldHideNumerical() = false
    protected open fun shouldHideBoolean() = false
    protected open fun getEmptyMessage() = R.string.no_habits
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component=(applicationContext as HabitsApplication).component
        AndroidThemeSwitcher(this,component.preferences).apply()
        widgetPreferences=component.widgetPreferences;widgetUpdater=component.widgetUpdater
        widgetId=intent.getIntExtra(EXTRA_APPWIDGET_ID,INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED)
        setContentView(org.isoron.uhabits.activities.common.views.BacklogUi(this).column().apply {
            setBackgroundColor(org.isoron.uhabits.activities.common.views.BacklogUi(this@HabitPickerDialog).color(R.attr.routineBackground))
            addView(org.isoron.uhabits.activities.common.views.BacklogUi(this@HabitPickerDialog).toolbar("Loop") { finish() })
        })
        val eligible=component.habitList.filter { !it.isArchived && !(it.isNumerical && shouldHideNumerical()) && !(!it.isNumerical && shouldHideBoolean()) }
        val sheet=org.isoron.uhabits.activities.common.dialogs.ValueInputDialog(this,"루틴 선택","위젯에 표시할 루틴을 골라 주세요.","선택")
        selection=org.isoron.uhabits.activities.common.dialogs.RoutineSelectionView(sheet.context,eligible,savedInstanceState?.getLong("selectedId")?.takeIf { it>=0 },!shouldHideNumerical() && !shouldHideBoolean()) {
            startActivity(Intent(this,org.isoron.uhabits.activities.today.TodayActivity::class.java));finish()
        }
        selection!!.search.setText(savedInstanceState?.getString("query").orEmpty())
        sheet.body.addView(selection)
        sheet.positive.isEnabled=selection!!.selectedHabit()!=null
        selection!!.onSelectionChanged={ sheet.positive.isEnabled=selection!!.selectedHabit()!=null }
        sheet.positive.setOnClickListener {
            val id=selection!!.selectedHabit()?.id
            if(id!=null && eligible.any { it.id==id && !it.isArchived }) confirm(listOf(id))
        }
        if(eligible.isEmpty())sheet.positive.visibility=android.view.View.GONE
        sheet.setOnDismissListener { if(!isChangingConfigurations && !isFinishing)finish() }
        dialog=sheet;sheet.show()
    }
    override fun onSaveInstanceState(outState:Bundle) {
        super.onSaveInstanceState(outState);outState.putLong("selectedId",selection?.selectedId ?: -1);outState.putString("query",selection?.search?.text?.toString())
    }
    override fun onDestroy() { dialog?.setOnDismissListener(null);dialog?.dismiss();super.onDestroy() }
    fun confirm(selectedIds:List<Long>) {
        if(widgetId==INVALID_APPWIDGET_ID)return
        widgetPreferences.addWidget(widgetId,selectedIds.toLongArray());widgetUpdater.updateWidgets()
        setResult(RESULT_OK,Intent().putExtra(EXTRA_APPWIDGET_ID,widgetId));finish()
    }
}
