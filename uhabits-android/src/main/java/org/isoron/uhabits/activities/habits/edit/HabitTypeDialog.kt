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

import android.app.Dialog
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.ShowcaseDialogBuilder
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.utils.StyledResources

class HabitTypeDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val styled = StyledResources(context)
        fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
        val choices = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, dp(16), 0) }
        listOf(Triple(R.string.yes_or_no, R.string.yes_or_no_example, HabitType.YES_NO),
            Triple(R.string.measurable, R.string.measurable_example, HabitType.NUMERICAL)).forEachIndexed { index, (title, example, type) ->
            choices.addView(LinearLayout(context).apply {
                id = if (index == 0) R.id.buttonYesNo else R.id.buttonMeasurable
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16)); minimumHeight = dp(80)
                setBackgroundResource(R.drawable.bg_popup_choice); isFocusable = true
                addView(TextView(context).apply { setText(title); textSize = 18f; setTypeface(typeface, Typeface.BOLD); setTextColor(styled.getColor(R.attr.routineText)) })
                addView(TextView(context).apply { setText(example); textSize = 14f; setTextColor(styled.getColor(R.attr.routineMuted)); setPadding(0, dp(6), 0, 0) })
                setOnClickListener {
                    startActivity(IntentFactory().startEditActivity(requireActivity(), type.value)); dismiss()
                }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        return ShowcaseDialogBuilder(context).setTitle("습관 종류 선택").setView(choices)
            .setNegativeButton(android.R.string.cancel, null).create()
    }
}
