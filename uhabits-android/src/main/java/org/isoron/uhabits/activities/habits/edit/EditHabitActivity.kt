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

package org.isoron.uhabits.activities.habits.edit

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.res.Resources
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.ConfigurationCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import com.android.datetimepicker.time.RadialPickerLayout
import com.android.datetimepicker.time.TimePickerDialog
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialogFactory
import org.isoron.uhabits.activities.common.dialogs.FrequencyPickerDialog
import org.isoron.uhabits.activities.common.dialogs.WeekdayPickerDialog
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.databinding.ActivityEditHabitBinding
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.applyToolbarInsets
import org.isoron.uhabits.utils.currentDialogFragment
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.formatTime
import org.isoron.uhabits.utils.toFormattedString
import java.lang.ref.WeakReference
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale

fun formatFrequency(freqNum: Int, freqDen: Int, resources: Resources) = when {
    freqNum == 1 && (freqDen == 30 || freqDen == 31) -> resources.getString(R.string.every_month)
    freqDen == 30 || freqDen == 31 -> resources.getString(R.string.x_times_per_month, freqNum)
    freqNum == 1 && freqDen == 1 -> resources.getString(R.string.every_day)
    freqNum == 1 && freqDen == 7 -> resources.getString(R.string.every_week)
    freqNum == 1 && freqDen > 1 -> resources.getString(R.string.every_x_days, freqDen)
    freqDen == 7 -> resources.getString(R.string.x_times_per_week, freqNum)
    else -> resources.getString(R.string.x_times_per_y_days, freqNum, freqDen)
}

class EditHabitActivity : AppCompatActivity() {

    private lateinit var themeSwitcher: AndroidThemeSwitcher
    private lateinit var binding: ActivityEditHabitBinding
    private lateinit var commandRunner: CommandRunner

    var habitId = -1L
    lateinit var habitType: HabitType
    var unit = ""
    var color = PaletteColor(11)
    var androidColor = 0
    var freqNum = 1
    var freqDen = 1
    var reminderHour = -1
    var reminderMin = -1
    var reminderDays: WeekdayList = WeekdayList.EVERY_DAY
    var targetType = NumericalHabitType.AT_LEAST

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)

        val component = (application as HabitsApplication).component
        themeSwitcher = AndroidThemeSwitcher(this, component.preferences)
        themeSwitcher.apply()

        binding = ActivityEditHabitBinding.inflate(layoutInflater)
        binding.root.applyRootViewInsets()
        binding.root.applyBottomInset()
        binding.toolbar.applyToolbarInsets()
        setContentView(binding.root)
        binding.formIntro.addView(org.isoron.uhabits.activities.common.views.ShowcaseScreen.intro(this,
            "매일 쌓는 작은 실천", "나에게 맞는 이름과 기록 기준을 정해 보세요."))
        listOf(binding.nameInput, binding.targetInput).forEach { input ->
            val parent = input.parent as android.widget.LinearLayout
            parent.addView(input.errorLabel, parent.indexOfChild(input) + 1, android.widget.LinearLayout.LayoutParams(-1, -2))
        }

        if (intent.hasExtra("habitId")) {
            binding.toolbar.title = getString(R.string.edit_habit)
            habitId = intent.getLongExtra("habitId", -1)
            val habit = component.habitList.getById(habitId)
            if (habit == null) {
                finishCanceled()
                return
            }
            habitType = habit.type
            color = habit.color
            freqNum = habit.frequency.numerator
            freqDen = habit.frequency.denominator
            targetType = habit.targetType
            habit.reminder?.let {
                reminderHour = it.hour
                reminderMin = it.minute
                reminderDays = it.days
            }
            binding.nameInput.setText(habit.name)
            binding.questionInput.setText(habit.question)
            binding.notesInput.setText(habit.description)
            binding.unitInput.setText(habit.unit)
            binding.targetInput.setText(habit.targetValue.toString().replace('.', DecimalFormatSymbols.getInstance(targetLocale()).decimalSeparator))
        } else {
            habitType = when (intent.getIntExtra("habitType", HabitType.YES_NO.value)) {
                HabitType.YES_NO.value -> HabitType.YES_NO
                HabitType.NUMERICAL.value -> HabitType.NUMERICAL
                else -> {
                    finishCanceled()
                    return
                }
            }
        }

        if (state != null) {
            habitId = state.getLong("habitId")
            habitType = HabitType.fromInt(state.getInt("habitType"))
            color = PaletteColor(state.getInt("paletteColor"))
            freqNum = state.getInt("freqNum")
            freqDen = state.getInt("freqDen")
            targetType = NumericalHabitType.fromInt(state.getInt("targetType", targetType.value))
            reminderHour = state.getInt("reminderHour")
            reminderMin = state.getInt("reminderMin")
            reminderDays = WeekdayList(state.getInt("reminderDays"))
        }

        updateColors()

        binding.nameInput.doAfterTextChanged { binding.nameInput.error = null }
        binding.targetInput.doAfterTextChanged { binding.targetInput.error = null }

        when (habitType) {
            HabitType.YES_NO -> {
                binding.unitOuterBox.visibility = View.GONE
                binding.targetOuterBox.visibility = View.GONE
                binding.targetTypeOuterBox.visibility = View.GONE
            }
            HabitType.NUMERICAL -> {
                binding.nameInput.hint = getString(R.string.measurable_short_example)
                binding.questionInput.hint = getString(R.string.measurable_question_example)
                binding.frequencyOuterBox.visibility = View.GONE
            }
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowHomeEnabled(true)
        supportActionBar?.elevation = 0.0f
        updateColors()

        val colorPickerDialogFactory = ColorPickerDialogFactory(this)
        binding.colorButton.setOnClickListener {
            val picker = colorPickerDialogFactory.create(color, themeSwitcher.currentTheme)
            picker.setListener { onColorPicked(it) }
            picker.dismissCurrentAndShow(supportFragmentManager, "colorPicker")
        }

        populateFrequency()
        binding.booleanFrequencyPicker.setOnClickListener {
            val picker = FrequencyPickerDialog(freqNum, freqDen)
            picker.onFrequencyPicked = ::onFrequencyPicked
            picker.dismissCurrentAndShow(supportFragmentManager, "frequencyPicker")
        }

        populateTargetType()
        binding.targetTypePicker.setOnClickListener {
            val builder = org.isoron.uhabits.activities.common.dialogs.ShowcaseDialogBuilder(this)
            val arrayAdapter = ArrayAdapter<String>(this, android.R.layout.select_dialog_item)
            arrayAdapter.add(getString(R.string.target_type_at_least))
            arrayAdapter.add(getString(R.string.target_type_at_most))
            builder.setAdapter(arrayAdapter) { dialog, which ->
                targetType = when (which) {
                    0 -> NumericalHabitType.AT_LEAST
                    else -> NumericalHabitType.AT_MOST
                }
                populateTargetType()
                dialog.dismiss()
            }
            val dialog = builder.create()
            dialog.dismissCurrentAndShow()
        }

        binding.numericalFrequencyPicker.setOnClickListener {
            val builder = org.isoron.uhabits.activities.common.dialogs.ShowcaseDialogBuilder(this)
            val arrayAdapter = ArrayAdapter<String>(this, android.R.layout.select_dialog_item)
            arrayAdapter.add(getString(R.string.every_day))
            arrayAdapter.add(getString(R.string.every_week))
            arrayAdapter.add(getString(R.string.every_month))
            builder.setAdapter(arrayAdapter) { dialog, which ->
                freqDen = when (which) {
                    1 -> 7
                    2 -> 30
                    else -> 1
                }
                populateFrequency()
                dialog.dismiss()
            }
            builder.show()
        }

        populateReminder()
        binding.reminderTimePicker.setOnClickListener {
            val currentHour = if (reminderHour >= 0) reminderHour else 8
            val currentMin = if (reminderMin >= 0) reminderMin else 0
            val is24HourMode = DateFormat.is24HourFormat(this)
            val dialog = TimePickerDialog.newInstance(
                timeListener(),
                currentHour,
                currentMin,
                is24HourMode,
                androidColor
            )
            dialog.dismissCurrentAndShow(supportFragmentManager, "timePicker")
        }

        binding.reminderDatePicker.setOnClickListener {
            val dialog = WeekdayPickerDialog()

            dialog.setListener { onReminderDaysPicked(it) }
            dialog.setSelectedDays(reminderDays)
            dialog.dismissCurrentAndShow(supportFragmentManager, "dayPicker")
        }

        binding.buttonSave.setOnClickListener {
            if (validate()) save()
        }

        for (fragment in supportFragmentManager.fragments) {
            val restored = when {
                fragment is ColorPickerDialog && fragment.tag == "colorPicker" -> {
                    fragment.setListener { onColorPicked(it) }; true
                }
                fragment is FrequencyPickerDialog && fragment.tag == "frequencyPicker" -> {
                    fragment.onFrequencyPicked = ::onFrequencyPicked; true
                }
                fragment is WeekdayPickerDialog && fragment.tag == "dayPicker" -> {
                    fragment.setListener { onReminderDaysPicked(it) }; true
                }
                fragment is TimePickerDialog && fragment.tag == "timePicker" -> {
                    fragment.setOnTimeSetListener(timeListener()); true
                }
                else -> false
            }
            if (restored) {
                currentDialogFragment = WeakReference(fragment as DialogFragment)
            } else {
                (fragment as? DialogFragment)?.dismiss()
            }
        }
    }

    override fun onDestroy() {
        // A configuration change destroys the old picker instance without dismiss().
        // Do not leave a detached fragment for the next dialog action to dismiss.
        if (currentDialogFragment.get()?.activity === this) currentDialogFragment = WeakReference(null)
        super.onDestroy()
    }

    private fun onColorPicked(picked: PaletteColor) {
        color = picked
        updateColors()
    }

    private fun onFrequencyPicked(num: Int, den: Int) {
        freqNum = num
        freqDen = den
        populateFrequency()
    }

    private fun onReminderDaysPicked(days: WeekdayList) {
        reminderDays = if (days.isEmpty) WeekdayList.EVERY_DAY else days
        populateReminder()
    }

    private fun timeListener() = object : TimePickerDialog.OnTimeSetListener {
        override fun onTimeSet(view: RadialPickerLayout?, hourOfDay: Int, minute: Int) {
            reminderHour = hourOfDay
            reminderMin = minute
            populateReminder()
        }

        override fun onTimeCleared(view: RadialPickerLayout?) {
            reminderHour = -1
            reminderMin = -1
            reminderDays = WeekdayList.EVERY_DAY
            populateReminder()
        }
    }

    private fun finishCanceled() {
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun targetLocale(): Locale = ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()

    private fun readTarget(): Double? {
        val text = binding.targetInput.text.toString().trim()
        val parser = NumberFormat.getNumberInstance(targetLocale()).apply { isGroupingUsed = false }
        val position = ParsePosition(0)
        val value = parser.parse(text, position)?.toDouble() ?: return null
        return value.takeIf { position.index == text.length && it.isFinite() && it >= 0 }
    }

    private fun save() {
        val target = if (habitType == HabitType.NUMERICAL) readTarget() ?: return else 0.0
        val component = (application as HabitsApplication).component
        val habit = component.modelFactory.buildHabit()

        var original: Habit? = null
        if (habitId >= 0) {
            original = component.habitList.getById(habitId)
            if (original == null) {
                finishCanceled()
                return
            }
            habit.copyFrom(original)
        }

        habit.name = binding.nameInput.text.toString().trim()
        habit.question = binding.questionInput.text.trim().toString()
        habit.description = binding.notesInput.text.trim().toString()
        habit.color = color
        if (reminderHour >= 0) {
            habit.reminder = Reminder(reminderHour, reminderMin, reminderDays)
        } else {
            habit.reminder = null
        }

        habit.frequency = Frequency(freqNum, freqDen)
        if (habitType == HabitType.NUMERICAL) {
            habit.targetValue = target
            habit.targetType = targetType
            habit.unit = binding.unitInput.text.trim().toString()
        }
        habit.type = habitType

        val command = if (habitId >= 0) {
            EditHabitCommand(
                component.habitList,
                habitId,
                habit
            )
        } else {
            CreateHabitCommand(
                component.modelFactory,
                component.habitList,
                habit
            )
        }
        component.commandRunner.run(command)
        finish()
    }

    private fun validate(): Boolean {
        var firstInvalid: EditText? = null
        if (binding.nameInput.text.toString().isBlank()) {
            binding.nameInput.error = getString(R.string.validation_cannot_be_blank)
            firstInvalid = binding.nameInput
        }
        if (habitType == HabitType.NUMERICAL) {
            if (readTarget() == null) {
                binding.targetInput.error = getString(R.string.showcase_valid_target)
                if (firstInvalid == null) firstInvalid = binding.targetInput
            }
        }
        firstInvalid?.requestFocus()
        return firstInvalid == null
    }

    private fun populateReminder() {
        if (reminderHour < 0) {
            binding.reminderTimePicker.text = getString(R.string.reminder_off)
            binding.reminderDatePicker.visibility = View.GONE
            binding.reminderDivider.visibility = View.GONE
        } else {
            val time = formatTime(this, reminderHour, reminderMin)
            binding.reminderTimePicker.text = time
            binding.reminderDatePicker.visibility = View.VISIBLE
            binding.reminderDivider.visibility = View.VISIBLE
            binding.reminderDatePicker.text = reminderDays.toFormattedString(this)
            binding.reminderDatePicker.contentDescription = getString(R.string.select_weekdays) + ": " + binding.reminderDatePicker.text
        }
    }

    @SuppressLint("StringFormatMatches")
    private fun populateFrequency() {
        binding.booleanFrequencyPicker.text = formatFrequency(freqNum, freqDen, resources)
        binding.numericalFrequencyPicker.text = when (freqDen) {
            1 -> getString(R.string.every_day)
            7 -> getString(R.string.every_week)
            30 -> getString(R.string.every_month)
            else -> "$freqNum/$freqDen"
        }
    }

    private fun populateTargetType() {
        binding.targetTypePicker.text = when (targetType) {
            NumericalHabitType.AT_MOST -> getString(R.string.target_type_at_most)
            else -> getString(R.string.target_type_at_least)
        }
    }

    private fun updateColors() {
        androidColor = themeSwitcher.currentTheme.color(color).toInt()
        binding.colorButton.backgroundTintList = ColorStateList.valueOf(androidColor)
        binding.colorButton.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(androidColor); cornerRadius = 24 * resources.displayMetrics.density
        }
        binding.colorButton.elevation = 0f; binding.colorButton.stateListAnimator = null
        binding.buttonSave.elevation = 0f; binding.buttonSave.stateListAnimator = null
        val resources = org.isoron.uhabits.utils.StyledResources(this)
        val background = resources.getColor(R.attr.routineBackground)
        val ink = resources.getColor(R.attr.routineText)
        window.statusBarColor = background
        binding.toolbar.setBackgroundColor(background)
        binding.toolbar.setTitleTextColor(ink)
        binding.toolbar.navigationIcon?.mutate()?.setTint(ink)
        binding.colorButton.contentDescription = getString(R.string.color)
        binding.buttonSave.setTextColor(resources.getColor(R.attr.routineOnPrimary))
        binding.buttonSave.backgroundTintList = ColorStateList.valueOf(resources.getColor(R.attr.routinePrimary))
        binding.buttonSave.strokeWidth = 0
        binding.buttonSave.minimumHeight = (48 * this.resources.displayMetrics.density).toInt()
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        if (!::habitType.isInitialized) return
        with(state) {
            putLong("habitId", habitId)
            putInt("habitType", habitType.value)
            putInt("paletteColor", color.paletteIndex)
            putInt("androidColor", androidColor)
            putInt("freqNum", freqNum)
            putInt("freqDen", freqDen)
            putInt("targetType", targetType.value)
            putInt("reminderHour", reminderHour)
            putInt("reminderMin", reminderMin)
            putInt("reminderDays", reminderDays.toInteger())
        }
    }
}
