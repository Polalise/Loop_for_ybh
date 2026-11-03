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

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.databinding.SelectHabitTypeBinding
import org.isoron.uhabits.intents.IntentFactory

class HabitTypeDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): android.app.Dialog {
        val context = requireContext()
        val body = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.VERTICAL }
        fun option(id: Int, title: Int, detail: Int, type: HabitType) {
            body.addView(android.widget.LinearLayout(context).apply {
                this.id = id; orientation = android.widget.LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12)); minimumHeight = dp(56); isClickable = true; isFocusable = true
                addView(android.widget.LinearLayout(context).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    addView(android.widget.TextView(context).apply { setText(title); textSize = 15f; org.isoron.uhabits.activities.common.views.LoopA.text(this, 600); org.isoron.uhabits.activities.common.views.LoopA.lineHeight(this, 1.5f); setTextColor(org.isoron.uhabits.activities.common.views.LoopA.color(context, R.attr.routineText)) })
                    addView(android.widget.TextView(context).apply { setText(detail); textSize = 13f; org.isoron.uhabits.activities.common.views.LoopA.text(this); org.isoron.uhabits.activities.common.views.LoopA.lineHeight(this, 1.7f); setPadding(0, dp(3), 0, 0); setTextColor(org.isoron.uhabits.activities.common.views.LoopA.color(context, R.attr.routineMuted)) })
                }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
                addView(android.widget.ImageView(context).apply { setImageResource(R.drawable.ic_loop_a_forward); imageTintList = android.content.res.ColorStateList.valueOf(org.isoron.uhabits.activities.common.views.LoopA.color(context, R.attr.routineMuted)); importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO }, android.widget.LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(12) })
                org.isoron.uhabits.activities.common.views.LoopA.rules(this, org.isoron.uhabits.activities.common.views.LoopA.color(context, R.attr.routineOutline), bottom = id == R.id.buttonYesNo)
                setOnClickListener { startActivity(IntentFactory().startEditActivity(requireActivity(), type.value)); dismiss() }
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
        }
        option(R.id.buttonYesNo, R.string.yes_or_no, R.string.loop_a_popup_type_boolean, HabitType.YES_NO)
        option(R.id.buttonMeasurable, R.string.measurable, R.string.loop_a_popup_type_numeric, HabitType.NUMERICAL)
        return org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder(context).setTitle(R.string.loop_a_popup_type_title).setView(body).create()
    }
    private fun dp(value: Int) = org.isoron.uhabits.activities.common.views.LoopA.dp(requireContext(), value)
}
