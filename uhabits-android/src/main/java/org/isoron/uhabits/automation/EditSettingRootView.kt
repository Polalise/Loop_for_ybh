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

package org.isoron.uhabits.automation

import android.R.layout.simple_spinner_dropdown_item
import android.R.layout.simple_spinner_item
import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.databinding.AutomationBinding
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.setupToolbar
import java.util.LinkedList

@SuppressLint("ViewConstructor")
class EditSettingRootView(
    context: Context,
    private val habitList: HabitList,
    private val onSave: (habit: Habit, action: Int) -> Unit,
    args: SettingUtils.Arguments?,
    state: android.os.Bundle? = null
) : FrameLayout(context) {

    private var actionTargetId: Long? = null
    private val eligible = habitList.filter { !it.isArchived }
    private var binding = AutomationBinding.inflate(LayoutInflater.from(context))

    init {
        addView(binding.root)
        setupToolbar(
            toolbar = binding.toolbar,
            title = resources.getString(R.string.loop_a_automation_title),
            color = PaletteColor(11),
            displayHomeAsUpEnabled = true,
            theme = currentTheme()
        )
        org.isoron.uhabits.activities.common.views.LoopA.surface(binding.root)
        binding.toolbar.setNavigationOnClickListener { (context as? android.app.Activity)?.finish() }
        binding.buttonSave.stateListAnimator = null; binding.buttonSave.elevation = 0f
        org.isoron.uhabits.activities.common.views.LoopA.text(binding.buttonSave, 600)
        binding.buttonSave.textSize = 15f
        binding.buttonSave.isEnabled = eligible.isNotEmpty()
        populateHabitSpinner()
        binding.habitSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {
            }

            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val target = eligible.getOrNull(position) ?: return
                if (actionTargetId != target.id) {
                    actionTargetId = target.id
                    populateActionSpinner(target.isNumerical)
                }
            }
        }
        binding.buttonSave.setOnClickListener {
            val habit = eligible.getOrNull(binding.habitSpinner.selectedItemPosition)?.takeUnless { it.isArchived } ?: return@setOnClickListener
            val action = mapSpinnerPositionToAction(
                isNumerical = habit.isNumerical,
                itemPosition = binding.actionSpinner.selectedItemPosition
            )
            onSave(habit, action)
        }
        if (state != null && eligible.isNotEmpty()) {
            val selected = eligible.indexOfFirst { it.id == state.getLong("automationHabit", -1) }.coerceAtLeast(0)
            binding.habitSpinner.setSelection(selected)
            actionTargetId = eligible[selected].id
            populateActionSpinner(eligible[selected].isNumerical)
            binding.actionSpinner.setSelection(mapActionToSpinnerPosition(state.getInt("automationAction", ACTION_CHECK)))
        } else args?.let {
            binding.habitSpinner.setSelection(eligible.indexOf(it.habit).coerceAtLeast(0))
            actionTargetId = it.habit.id
            populateActionSpinner(it.habit.isNumerical)
            binding.actionSpinner.setSelection(mapActionToSpinnerPosition(it.action))
        }
    }

    fun saveDraft(state: android.os.Bundle) {
        eligible.getOrNull(binding.habitSpinner.selectedItemPosition)?.let { habit ->
            state.putLong("automationHabit", habit.id!!)
            state.putInt("automationAction", mapSpinnerPositionToAction(habit.isNumerical, binding.actionSpinner.selectedItemPosition))
        }
    }
    private fun mapSpinnerPositionToAction(isNumerical: Boolean, itemPosition: Int): Int {
        return if (isNumerical) {
            when (itemPosition) {
                0 -> ACTION_INCREMENT
                else -> ACTION_DECREMENT
            }
        } else {
            when (itemPosition) {
                0 -> ACTION_CHECK
                1 -> ACTION_UNCHECK
                else -> ACTION_TOGGLE
            }
        }
    }

    private fun mapActionToSpinnerPosition(action: Int): Int {
        return when (action) {
            ACTION_CHECK -> 0
            ACTION_UNCHECK -> 1
            ACTION_TOGGLE -> 2
            ACTION_INCREMENT -> 0
            ACTION_DECREMENT -> 1
            else -> 0
        }
    }

    private fun populateHabitSpinner() {
        val names = eligible.mapTo(LinkedList()) { it.name }
        val adapter = ArrayAdapter(context, R.layout.loop_a_spinner_item, names)
        adapter.setDropDownViewResource(simple_spinner_dropdown_item)
        binding.habitSpinner.adapter = adapter
    }

    private fun populateActionSpinner(isNumerical: Boolean) {
        val entries = (if (isNumerical) R.array.actions_numerical else R.array.actions_yes_no)
        val adapter = ArrayAdapter.createFromResource(context, entries, R.layout.loop_a_spinner_item)
        adapter.setDropDownViewResource(simple_spinner_dropdown_item)
        binding.actionSpinner.adapter = adapter
    }
}
