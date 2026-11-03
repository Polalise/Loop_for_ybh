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

open class HabitPickerDialog : Activity(), org.isoron.uhabits.activities.common.views.LoopAScreen {

    private var query: android.widget.EditText? = null
    private var widgetId = INVALID_APPWIDGET_ID
    private lateinit var widgetPreferences: WidgetPreferences
    private lateinit var widgetUpdater: WidgetUpdater

    protected open fun shouldHideNumerical() = false
    protected open fun shouldHideBoolean() = false
    protected open fun getEmptyMessage() = R.string.no_habits

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component = (applicationContext as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).applyDialog()
        val habitList = component.habitList
        widgetPreferences = component.widgetPreferences
        widgetUpdater = component.widgetUpdater
        widgetId = intent.getIntExtra(EXTRA_APPWIDGET_ID, INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED)
        if (widgetId == INVALID_APPWIDGET_ID) { finish(); return }

        val habitIds = ArrayList<Long>()
        val habitNames = ArrayList<String>()
        for (h in habitList) {
            if (h.isArchived) continue
            if (h.isNumerical and shouldHideNumerical()) continue
            if (!h.isNumerical and shouldHideBoolean()) continue
            habitIds.add(h.id!!)
            habitNames.add(h.name)
        }

        val body = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(dp(24), 0, dp(24), dp(20)) }
        body.addView(android.view.View(this).apply { importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO; background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, if (component.preferences.theme == org.isoron.uhabits.core.ui.ThemeSwitcher.THEME_DARK) 0xFF75839B.toInt() else 0xFFCAD2DF.toInt(), 3) }, android.widget.LinearLayout.LayoutParams(dp(32), dp(4)).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL; topMargin = dp(10); bottomMargin = dp(12) })
        body.addView(android.widget.LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { setText(R.string.loop_a_popup_widget_title); textSize = 22f; org.isoron.uhabits.activities.common.views.LoopA.text(this, 600); setTextColor(color(R.attr.routineText)) }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.widget.ImageView(context).apply { setImageResource(R.drawable.ic_loop_a_close); contentDescription = getString(R.string.loop_a_popup_close); setPadding(dp(12), dp(12), dp(12), dp(12)); isClickable = true; isFocusable = true; setOnClickListener { finish() } }, android.widget.LinearLayout.LayoutParams(dp(48), dp(48)))
        })
        if (habitNames.isEmpty()) {
            body.addView(android.widget.ImageView(this).apply { setImageResource(R.drawable.ic_showcase_project); importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO }, android.widget.LinearLayout.LayoutParams(dp(52), dp(52)).apply { topMargin = dp(10); bottomMargin = dp(16) })
            body.addView(TextView(this).apply { id = R.id.message; setText(getEmptyMessage()); textSize = 20f; org.isoron.uhabits.activities.common.views.LoopA.text(this, 600); setTextColor(color(R.attr.routineText)) })
            body.addView(androidx.appcompat.widget.AppCompatButton(this).apply { setText(R.string.loop_a_popup_open_loop); isAllCaps = false; textSize = 15f; org.isoron.uhabits.activities.common.views.LoopA.text(this, 600); minHeight = dp(50); stateListAnimator = null; elevation = 0f; backgroundTintList = null; background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, color(R.attr.routinePrimary), 12); setTextColor(color(R.attr.routineOnPrimary)); setOnClickListener { startActivity(Intent(this@HabitPickerDialog, org.isoron.uhabits.activities.today.TodayActivity::class.java)); finish() } }, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })
            body.addView(androidx.appcompat.widget.AppCompatButton(this).apply { setText(android.R.string.cancel); isAllCaps = false; textSize = 15f; org.isoron.uhabits.activities.common.views.LoopA.text(this, 600); minimumHeight = dp(50); stateListAnimator = null; backgroundTintList = null; background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, color(R.attr.routineCompleted), 12); setTextColor(color(R.attr.routinePrimary)); setOnClickListener { finish() } }, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        } else {
            val search = android.widget.EditText(this).apply { hint = getString(R.string.search); contentDescription = getString(R.string.search); textSize = 15f; minimumHeight = dp(48); setSingleLine(); setPadding(dp(14), dp(12), dp(14), dp(12)); setBackgroundResource(R.drawable.bg_loop_a_field); setTextColor(color(R.attr.routineText)); setHintTextColor(color(R.attr.routineMuted)); org.isoron.uhabits.activities.common.views.LoopA.text(this) }
            query = search
            body.addView(search, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(12) })
            val filtered = habitNames.indices.toMutableList()
            val adapter = ArrayAdapter(this, R.layout.loop_a_popup_choice_row, habitNames.toMutableList())
            val listView = ListView(this).apply { id = R.id.listView; this.adapter = adapter; divider = android.graphics.drawable.ColorDrawable(color(R.attr.routineOutline)); dividerHeight = dp(1); setOnItemClickListener { _, _, position, _ -> confirm(mutableListOf(habitIds[filtered[position]])) } }
            body.addView(listView, android.widget.LinearLayout.LayoutParams(-1, -2, 1f))
            val empty = TextView(this).apply { setText(R.string.loop_a_popup_no_results); textSize = 15f; setTextColor(color(R.attr.routineMuted)); visibility = android.view.View.GONE; setPadding(0, dp(24), 0, dp(24)) }
            body.addView(empty)
            search.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    filtered.clear(); filtered.addAll(habitNames.indices.filter { habitNames[it].contains(s?.toString().orEmpty(), ignoreCase = true) })
                    adapter.clear(); adapter.addAll(filtered.map { habitNames[it] }); adapter.notifyDataSetChanged()
                    empty.visibility = if (filtered.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                }
            })
            search.setText(savedInstanceState?.getString("query").orEmpty())
        }
        org.isoron.uhabits.activities.common.views.LoopAPopup.activitySheet(this, body)
    }
    private fun dp(value: Int) = org.isoron.uhabits.activities.common.views.LoopA.dp(this, value)
    private fun color(attr: Int) = org.isoron.uhabits.activities.common.views.LoopA.color(this, attr)

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("query", query?.text?.toString()) }
    fun confirm(selectedIds: List<Long>) {
        if (widgetId == INVALID_APPWIDGET_ID) return
        val habits = (applicationContext as HabitsApplication).component.habitList
        if (selectedIds.any { id -> habits.getById(id)?.let { !it.isArchived && !(it.isNumerical && shouldHideNumerical()) && !(!it.isNumerical && shouldHideBoolean()) } != true }) return
        widgetPreferences.addWidget(widgetId, selectedIds.toLongArray())
        widgetUpdater.updateWidgets()
        setResult(
            RESULT_OK,
            Intent().apply {
                putExtra(EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        finish()
    }
}
