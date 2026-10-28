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
package org.isoron.uhabits.activities.habits.show.views

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.core.ui.screens.habits.show.views.StreakCardState
import org.isoron.uhabits.databinding.ShowHabitStreakBinding

class StreakCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val binding = ShowHabitStreakBinding.inflate(LayoutInflater.from(context), this)
    private val empty=org.isoron.uhabits.activities.common.views.ShowcaseScreen.text(context,"연속 완료 기록이 아직 없어요.",14f,true)
    init { addView(empty) }
    fun setState(state: StreakCardState) {
        empty.visibility=if(state.bestStreaks.isEmpty())VISIBLE else GONE
        binding.streakChart.visibility=if(state.bestStreaks.isEmpty())GONE else VISIBLE
        val androidColor = state.theme.color(state.color).toInt()
        binding.title.setTextColor(org.isoron.uhabits.utils.StyledResources(context).getColor(org.isoron.uhabits.R.attr.routineText))
        binding.title.setTypeface(binding.title.typeface,android.graphics.Typeface.BOLD)
        binding.streakChart.setColor(androidColor)
        binding.streakChart.setStreaks(state.bestStreaks)
        postInvalidate()
    }
}
