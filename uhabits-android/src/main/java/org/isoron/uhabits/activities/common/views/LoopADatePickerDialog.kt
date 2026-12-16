/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.app.DatePickerDialog
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.uhabits.R
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar

/** A calendar presentation around DatePickerDialog's existing date/save contract. */
class LoopADatePickerDialog(
    context: Context,
    theme: Int,
    listener: OnDateSetListener,
    year: Int,
    month: Int,
    day: Int,
    maxDate: Long? = null
) : DatePickerDialog(context, theme, listener, year, month, day) {
    private val calendar = Calendar.getInstance().apply { set(year, month, day) }
    private val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val monthLabel = TextView(context)
    private var selectedYear = year
    private var selectedMonth = month
    private var selectedDay = day

    init {
        maxDate?.let { datePicker.maxDate = it }
        setTitle(R.string.loop_a_popup_date)
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(arrow(false), LinearLayout.LayoutParams(dp(48), dp(48)))
                monthLabel.apply {
                    textSize = 17f; gravity = Gravity.CENTER; LoopA.text(this, 600)
                    setTextColor(LoopA.color(context, R.attr.routineText)); minimumHeight = dp(48)
                    isClickable = true; isFocusable = true
                    setOnClickListener { chooseYear() }
                }
                addView(monthLabel, LinearLayout.LayoutParams(0, -2, 1f))
                addView(arrow(true), LinearLayout.LayoutParams(dp(48), dp(48)))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(12) })
            addView(grid)
        }
        setView(body)
        setButton(BUTTON_POSITIVE, context.getString(R.string.loop_a_popup_select), this)
        // Close/Back cancels through the original Dialog cancellation contract.
        setButton(BUTTON_NEGATIVE, null as CharSequence?, null as android.content.DialogInterface.OnClickListener?)
        render()
        LoopAPopup.install(this)
    }

    private fun dp(value: Int) = LoopA.dp(context, value)
    private fun arrow(next: Boolean) = android.widget.ImageView(context).apply {
        setImageResource(if (next) R.drawable.ic_loop_a_forward else R.drawable.ic_loop_a_back)
        imageTintList = android.content.res.ColorStateList.valueOf(LoopA.color(context, R.attr.routineText))
        setPadding(dp(12), dp(12), dp(12), dp(12))
        contentDescription = context.getString(if (next) R.string.loop_a_popup_next_month else R.string.loop_a_popup_previous_month)
        isClickable = true; isFocusable = true
        setOnClickListener { calendar.set(Calendar.DAY_OF_MONTH, 1); calendar.add(Calendar.MONTH, if (next) 1 else -1); render() }
    }

    private fun chooseYear() {
        val start = Calendar.getInstance().apply { timeInMillis = datePicker.minDate }.get(Calendar.YEAR)
        val end = Calendar.getInstance().apply { timeInMillis = datePicker.maxDate }.get(Calendar.YEAR)
        val years = (start..end).map { it.toString() }.toTypedArray()
        LoopAAlertDialogBuilder(context).setTitle(R.string.loop_a_popup_year)
            .setSingleChoiceItems(years, calendar.get(Calendar.YEAR) - start) { dialog, index ->
                calendar.set(Calendar.DAY_OF_MONTH, 1); calendar.set(Calendar.YEAR, start + index); render(); dialog.dismiss()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun render() {
        val locale = context.resources.configuration.locales[0]
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "yyyyMMMM")
        monthLabel.text = SimpleDateFormat(pattern, locale).format(calendar.time)
        monthLabel.contentDescription = context.getString(R.string.loop_a_popup_choose_year, monthLabel.text)
        grid.removeAllViews()
        val weekdays = DateFormatSymbols(locale).shortWeekdays
        val weekStart = datePicker.firstDayOfWeek
        fun row() = LinearLayout(context).also { grid.addView(it, LinearLayout.LayoutParams(-1, -2)) }
        val heading = row()
        for (column in 0..6) heading.addView(TextView(context).apply {
            val weekday = (weekStart - 1 + column) % 7 + 1
            text = weekdays[weekday]; textSize = 12f; gravity = Gravity.CENTER; LoopA.text(this)
            setTextColor(LoopA.color(context, R.attr.routineMuted))
        }, LinearLayout.LayoutParams(0, dp(26), 1f))
        val y = calendar.get(Calendar.YEAR); val m = calendar.get(Calendar.MONTH)
        val first = calendar.clone() as Calendar
        first.set(Calendar.DAY_OF_MONTH, 1)
        val offset = (first.get(Calendar.DAY_OF_WEEK) - weekStart + 7) % 7
        val count = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        fun dayKey(value: Calendar) = value.get(Calendar.YEAR) * 10000 + (value.get(Calendar.MONTH) + 1) * 100 + value.get(Calendar.DAY_OF_MONTH)
        val minimum = dayKey(Calendar.getInstance().apply { timeInMillis = datePicker.minDate })
        val maximum = dayKey(Calendar.getInstance().apply { timeInMillis = datePicker.maxDate })
        repeat((offset + count + 6) / 7) { week ->
            val line = row()
            repeat(7) { weekday ->
                val date = week * 7 + weekday - offset + 1
                val target = android.widget.FrameLayout(context)
                val face = TextView(context).apply {
                    gravity = Gravity.CENTER; textSize = 14f; LoopA.text(this)
                    if (date in 1..count) {
                        text = date.toString()
                        val active = y == selectedYear && m == selectedMonth && date == selectedDay
                        setTextColor(LoopA.color(context, if (active) R.attr.routineOnPrimary else R.attr.routineText))
                        if (active) { background = LoopA.shape(context, LoopA.color(context, R.attr.routinePrimary), 8); LoopA.text(this, 600) }
                        val actual = (first.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, date) }
                        target.contentDescription = SimpleDateFormat("yyyy-MM-dd EEEE", locale).format(actual.time)
                        target.isSelected = active; target.isFocusable = true
                        target.isEnabled = dayKey(actual) in minimum..maximum; alpha = if (target.isEnabled) 1f else .35f
                        if (target.isEnabled) {
                            target.setOnClickListener {
                                selectedYear = y; selectedMonth = m; selectedDay = date
                                datePicker.updateDate(y, m, date); render()
                            }
                        }
                    }
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                target.addView(face, android.widget.FrameLayout.LayoutParams(dp(43), dp(43), Gravity.CENTER))
                line.addView(target, LinearLayout.LayoutParams(0, dp(48), 1f))
            }
        }
    }
}
