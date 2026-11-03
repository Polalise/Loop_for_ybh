/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.os.Bundle
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

interface RecordPopupHost { fun prepareRecordPopup(habit: Habit, date: LocalDate) }

data class RecordPopupData(val habit: Habit, val date: LocalDate) {
    fun put(bundle: Bundle, context: Context) {
        val locale = context.resources.configuration.locales[0]
        val formatted = SimpleDateFormat(if (locale.language == "ko") "M월 d일" else "MMM d", locale).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(date.unixTime))
        bundle.putString("recordTitle", context.getString(R.string.loop_a_popup_record_date, formatted))
        bundle.putString("habitName", habit.name); bundle.putString("unit", habit.unit)
    }
}
