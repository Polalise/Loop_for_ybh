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

package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.uhabits.R
import org.isoron.uhabits.databinding.FrequencyPickerDialogBinding

class FrequencyPickerDialog(
    var freqNumerator: Int,
    var freqDenominator: Int
) : AppCompatDialogFragment() {
    private var _binding: FrequencyPickerDialogBinding? = null
    private val binding get() = _binding!!
    private val errors = mutableMapOf<EditText, TextView>()

    var onFrequencyPicked: (num: Int, den: Int) -> Unit = { _, _ -> }

    constructor() : this(1, 1)

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        errors.clear()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = FrequencyPickerDialogBinding.inflate(LayoutInflater.from(requireActivity()))

        freqNumerator = savedInstanceState?.getInt("frequencyNumerator") ?: freqNumerator
        freqDenominator = savedInstanceState?.getInt("frequencyDenominator") ?: freqDenominator

        addBeforeAfterText(
            this.getString(R.string.every_x_days),
            binding.everyXDaysContainer
        )

        addBeforeAfterText(
            this.getString(R.string.x_times_per_week),
            binding.xTimesPerWeekContainer
        )

        addBeforeAfterText(
            this.getString(R.string.x_times_per_month),
            binding.xTimesPerMonthContainer
        )

        addBeforeAfterText(
            this.getString(R.string.x_times_per_y_days),
            binding.xTimesPerYDaysContainer
        )

        binding.everyDayRadioButton.setOnClickListener {
            check(binding.everyDayRadioButton)
        }

        binding.everyXDaysRadioButton.setOnClickListener {
            check(binding.everyXDaysRadioButton)
            val everyXDaysTextView = binding.everyXDaysTextView
            selectInputField(everyXDaysTextView)
        }

        binding.everyXDaysTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.everyXDaysRadioButton)
        }

        binding.xTimesPerWeekRadioButton.setOnClickListener {
            check(binding.xTimesPerWeekRadioButton)
            selectInputField(binding.xTimesPerWeekTextView)
        }

        binding.xTimesPerWeekTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerWeekRadioButton)
        }

        binding.xTimesPerMonthRadioButton.setOnClickListener {
            check(binding.xTimesPerMonthRadioButton)
            selectInputField(binding.xTimesPerMonthTextView)
        }

        binding.xTimesPerMonthTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerMonthRadioButton)
        }

        binding.xTimesPerYDaysRadioButton.setOnClickListener {
            check(binding.xTimesPerYDaysRadioButton)
            selectInputField(binding.xTimesPerYDaysXTextView)
        }

        binding.xTimesPerYDaysXTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerYDaysRadioButton)
        }

        binding.xTimesPerYDaysYTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerYDaysRadioButton)
        }

        org.isoron.uhabits.activities.common.views.LoopA.typography(binding.root)
        fun style(view: android.view.View) {
            if (view is RadioButton) {
                view.minimumWidth = org.isoron.uhabits.activities.common.views.LoopA.dp(requireContext(), 48)
                view.minimumHeight = org.isoron.uhabits.activities.common.views.LoopA.dp(requireContext(), 48)
                view.buttonTintList = android.content.res.ColorStateList.valueOf(org.isoron.uhabits.activities.common.views.LoopA.color(requireContext(), R.attr.routinePrimary))
            } else if (view is EditText) { view.textSize = 15f; view.setPadding(0, 0, 0, 0); view.setTextColor(org.isoron.uhabits.activities.common.views.LoopA.color(requireContext(), R.attr.routineText)) }
            else if (view is TextView) { view.textSize = 15f; view.setTextColor(org.isoron.uhabits.activities.common.views.LoopA.color(requireContext(), R.attr.routineText)) }
            if (view is android.view.ViewGroup) repeat(view.childCount) { style(view.getChildAt(it)) }
        }
        style(binding.root)
        listOf(binding.everyXDaysTextView, binding.xTimesPerWeekTextView, binding.xTimesPerMonthTextView,
            binding.xTimesPerYDaysXTextView, binding.xTimesPerYDaysYTextView).forEach { input ->
            val row = input.parent as LinearLayout
            val parent = row.parent as LinearLayout
            val caption = TextView(requireContext()).apply {
                tag = "loop-a-field-error"; textSize = 12f; visibility = android.view.View.GONE
                org.isoron.uhabits.activities.common.views.LoopA.text(this)
                setTextColor(org.isoron.uhabits.activities.common.views.LoopA.color(context, R.attr.loopAError))
                accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            // A's inputs share horizontal rows: validation belongs below the row, not inside it.
            parent.addView(caption, parent.indexOfChild(row) + 1, LinearLayout.LayoutParams(-1, -2))
            errors[input] = caption
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    org.isoron.uhabits.activities.common.views.LoopMotion.reveal(caption, false, 180, 4)
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        populateViews()
        val dialog = org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder(requireActivity())
            .setTitle(R.string.loop_a_popup_frequency)
            .setView(android.widget.ScrollView(requireContext()).apply { addView(binding.root) })
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { onSaveClicked() } }
        return dialog
    }

    private fun addBeforeAfterText(
        str: String,
        container: LinearLayout
    ) {
        val parts = str.split("%d")
        for (i in parts.indices) {
            container.addView(
                TextView(activity).apply { text = parts[i].trim(); textSize = 15f; org.isoron.uhabits.activities.common.views.LoopA.text(this); setTextColor(org.isoron.uhabits.activities.common.views.LoopA.color(context, R.attr.routineText)) },
                2 * i + 1
            )
        }
    }

    private fun onSaveClicked() {
        listOf(binding.everyXDaysTextView, binding.xTimesPerWeekTextView, binding.xTimesPerMonthTextView,
            binding.xTimesPerYDaysXTextView, binding.xTimesPerYDaysYTextView).forEach { input -> errors[input]?.let { org.isoron.uhabits.activities.common.views.LoopMotion.reveal(it, false, 180, 4) } }
        fun value(input: EditText, maximum: Int): Int? {
            val number = input.text.toString().trim().toIntOrNull()
            if (number == null || number !in 1..maximum) {
                errors[input]?.let { caption ->
                    caption.text = getString(R.string.frequency_range_error, maximum)
                    org.isoron.uhabits.activities.common.views.LoopMotion.reveal(caption, true, 180, 4)
                    org.isoron.uhabits.activities.common.views.LoopMotion.whenSettled(caption) {
                        caption.requestRectangleOnScreen(android.graphics.Rect(0, 0, caption.width, caption.height), false)
                    }
                }
                input.requestFocus()
                return null
            }
            input.error = null
            return number
        }
        val (numerator, denominator) = when {
            binding.everyDayRadioButton.isChecked -> 1 to 1
            binding.everyXDaysRadioButton.isChecked -> 1 to (value(binding.everyXDaysTextView, 999) ?: return)
            binding.xTimesPerWeekRadioButton.isChecked -> (value(binding.xTimesPerWeekTextView, 7) ?: return) to 7
            binding.xTimesPerMonthRadioButton.isChecked -> (value(binding.xTimesPerMonthTextView, 30) ?: return) to 30
            else -> {
                val denominator = value(binding.xTimesPerYDaysYTextView, 999) ?: return
                val numerator = value(binding.xTimesPerYDaysXTextView, denominator) ?: return
                numerator to denominator
            }
        }
        if (numerator == denominator) onFrequencyPicked(1, 1) else onFrequencyPicked(numerator, denominator)
        dismiss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("frequencyNumerator", freqNumerator)
        outState.putInt("frequencyDenominator", freqDenominator)
    }

    private fun check(view: RadioButton) {
        uncheckAll()
        view.isChecked = true
        view.requestFocus()
    }



    private fun populateViews() {
        uncheckAll()
        if (freqDenominator == 30 || freqDenominator == 31) {
            binding.xTimesPerMonthRadioButton.isChecked = true
            binding.xTimesPerMonthTextView.setText(freqNumerator.toString())
            selectInputField(binding.xTimesPerMonthTextView)
        } else {
            if (freqNumerator == 1) {
                if (freqDenominator == 1) {
                    binding.everyDayRadioButton.isChecked = true
                } else {
                    binding.everyXDaysRadioButton.isChecked = true
                    binding.everyXDaysTextView.setText(freqDenominator.toString())
                    selectInputField(binding.everyXDaysTextView)
                }
            } else {
                if (freqDenominator == 7) {
                    binding.xTimesPerWeekRadioButton.isChecked = true
                    binding.xTimesPerWeekTextView.setText(freqNumerator.toString())
                    selectInputField(binding.xTimesPerWeekTextView)
                } else {
                    binding.xTimesPerYDaysRadioButton.isChecked = true
                    binding.xTimesPerYDaysXTextView.setText(freqNumerator.toString())
                    binding.xTimesPerYDaysYTextView.setText(freqDenominator.toString())
                }
            }
        }
    }

    private fun selectInputField(view: EditText) {
        view.setSelection(view.text.length)
    }

    private fun uncheckAll() {
        binding.everyDayRadioButton.isChecked = false
        binding.everyXDaysRadioButton.isChecked = false
        binding.xTimesPerWeekRadioButton.isChecked = false
        binding.xTimesPerMonthRadioButton.isChecked = false
        binding.xTimesPerYDaysRadioButton.isChecked = false
    }
}
