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
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.core.ui.screens.habits.show.views.NotesCardState
import org.isoron.uhabits.databinding.ShowHabitNotesBinding

class NotesCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val binding = ShowHabitNotesBinding.inflate(LayoutInflater.from(context), this)
    private var expanded = false
    private var source = ""
    private val toggle = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = "설명 전체 보기"; isAllCaps = false
        minHeight = (48 * resources.displayMetrics.density).toInt()
        setOnClickListener { expanded = !expanded; updateDescription() }
    }
    init {
        (binding.habitNotes.parent as android.view.ViewGroup).addView(toggle)
    }
    private fun updateDescription() {
        val long = source.length > 360 || source.lines().size > 8
        binding.habitNotes.maxLines = if (long && !expanded) 5 else Int.MAX_VALUE
        binding.habitNotes.ellipsize = if (long && !expanded) android.text.TextUtils.TruncateAt.END else null
        toggle.visibility = if (long) VISIBLE else GONE
        toggle.text = if (expanded) "설명 접기" else "설명 전체 보기"
        androidx.core.view.ViewCompat.setStateDescription(toggle, if (expanded) "펼쳐짐" else "접힘")
    }
    fun setState(state: NotesCardState) {
        if (source != state.description) expanded = false
        source = state.description
        if (state.description.isEmpty()) {
            visibility = GONE
        } else {
            visibility = VISIBLE
            binding.habitNotes.text = state.description
        }
        updateDescription()
        invalidate()
    }
}
