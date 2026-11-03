/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import androidx.core.graphics.ColorUtils
import org.isoron.platform.gui.Color
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.R
import org.isoron.uhabits.core.ui.views.Theme

/** Paint-only A adapter. Series, palette selections, date geometry and widgets remain native. */
class LoopAChartTheme(context: Context, private val palette: Theme, surface: Boolean = false) : Theme() {
    override val appBackgroundColor = Color(LoopA.color(context, R.attr.routineBackground))
    override val cardBackgroundColor = Color(LoopA.color(context, if (surface) R.attr.routineSurface else R.attr.routineBackground))
    override val headerBackgroundColor = cardBackgroundColor
    override val headerBorderColor = Color(LoopA.color(context, R.attr.routineOutline))
    override val headerTextColor = Color(LoopA.color(context, R.attr.routineMuted))
    override val highContrastTextColor = Color(LoopA.color(context, R.attr.routineText))
    override val mediumContrastTextColor = Color(LoopA.color(context, R.attr.routineMuted))
    override val lowContrastTextColor = Color(LoopA.color(context, R.attr.routineCompleted))
    override fun color(paletteIndex: Int) = palette.color(paletteIndex)
    override fun historyTextColor(background: Color): Color {
        val bg = background.toInt()
        val ink = highContrastTextColor.toInt()
        val choices = listOf(ink, android.graphics.Color.WHITE, 0xFF192538.toInt())
        return Color(choices.maxBy { ColorUtils.calculateContrast(it, bg) })
    }
}
