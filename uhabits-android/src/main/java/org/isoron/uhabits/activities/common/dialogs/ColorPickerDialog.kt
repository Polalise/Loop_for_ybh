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

import com.android.colorpicker.ColorPickerDialog
import org.isoron.uhabits.core.ui.callbacks.OnColorPickedCallback
import org.isoron.uhabits.utils.toPaletteColor

/**
 * Dialog that allows the user to choose a color.
 */
class ColorPickerDialog : ColorPickerDialog() {
    override fun onCreateDialog(savedInstanceState: android.os.Bundle?): android.app.Dialog {
        val context = requireContext()
        val body = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.VERTICAL }
        body.addView(android.widget.TextView(context).apply {
            setText(org.isoron.uhabits.R.string.loop_a_popup_color_lead); textSize = 14f
            org.isoron.uhabits.activities.common.views.LoopA.text(this)
            org.isoron.uhabits.activities.common.views.LoopA.lineHeight(this, 1.65f)
            setTextColor(org.isoron.uhabits.activities.common.views.LoopA.color(context, org.isoron.uhabits.R.attr.routineMuted))
        })
        val grid = android.widget.GridLayout(context).apply { columnCount = 5; setPadding(0, dp(32), 0, dp(16)) }
        (mColors ?: intArrayOf()).forEachIndexed { index, color ->
            val ordinal: Int = index + 1
            grid.addView(android.widget.FrameLayout(context).apply {
                minimumWidth = dp(48); minimumHeight = dp(48); isClickable = true; isFocusable = true
                val description = context.getString(org.isoron.uhabits.R.string.color_swatch_description, ordinal)
                val selectedDescription = if (color == mSelectedColor) context.getString(org.isoron.uhabits.R.string.color_swatch_description_selected, ordinal) else ""
                contentDescription = description + if (selectedDescription.isEmpty()) "" else ", $selectedDescription"
                isSelected = color == mSelectedColor
                if (isSelected) background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, android.graphics.Color.TRANSPARENT, 12).apply { setStroke(dp(2), org.isoron.uhabits.activities.common.views.LoopA.color(context, org.isoron.uhabits.R.attr.routinePrimary)) }
                addView(android.view.View(context).apply { background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(color) } }, android.widget.FrameLayout.LayoutParams(dp(30), dp(30), android.view.Gravity.CENTER))
                setOnClickListener { onColorSelected(color) }
            }, android.widget.GridLayout.LayoutParams(android.widget.GridLayout.spec(index / 5), android.widget.GridLayout.spec(index % 5, 1f)).apply { width = 0; height = dp(48); if (index % 5 > 0) leftMargin = dp(7); if (index % 5 < 4) rightMargin = dp(7); if (index >= 5) topMargin = dp(14) })
        }
        body.addView(grid)
        return org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder(context)
            .setTitle(org.isoron.uhabits.R.string.loop_a_popup_color_title).setView(body)
            .setNegativeButton(org.isoron.uhabits.R.string.loop_a_popup_close, null).create()
    }
    private fun dp(value: Int) = org.isoron.uhabits.activities.common.views.LoopA.dp(requireContext(), value)
    override fun onColorSelected(color: Int) {
        mSelectedColor = color
        mListener?.onColorSelected(color)
        (targetFragment as? com.android.colorpicker.ColorPickerSwatch.OnColorSelectedListener)?.onColorSelected(color)
        dismiss()
    }
    fun setListener(callback: OnColorPickedCallback) {
        super.setOnColorSelectedListener { c: Int ->
            val pc = c.toPaletteColor(requireContext())
            callback.onColorPicked(pc)
        }
    }
}
