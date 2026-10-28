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
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ProgressBar
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.ShowcaseScreen as Ui
import org.isoron.uhabits.core.ui.screens.habits.show.views.OverviewCardState
import org.isoron.uhabits.utils.sres

class OverviewCardView(context: Context, attrs: AttributeSet) : LinearLayout(context,attrs) {
    private val score=Ui.text(context,"",28f).apply { setTypeface(typeface,Typeface.BOLD) }
    private val total=Ui.text(context,"",15f)
    private val difference=Ui.text(context,"",13f,true)
    private val rail=ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply {
        max=1000;progressTintList=android.content.res.ColorStateList.valueOf(sres.getColor(R.attr.routinePrimary))
        progressBackgroundTintList=android.content.res.ColorStateList.valueOf(sres.getColor(R.attr.routineCompleted))
    }
    init {
        orientation=VERTICAL
        addView(Ui.text(context,"기록 요약",18f).apply { setTypeface(typeface,Typeface.BOLD) })
        val row=LinearLayout(context).apply { gravity=android.view.Gravity.CENTER_VERTICAL }
        row.addView(score,LayoutParams(0,-2,1f));row.addView(total)
        addView(row,LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,12);bottomMargin=Ui.dp(context,8) })
        addView(rail,LayoutParams(-1,Ui.dp(context,6)))
        addView(difference,LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,10) })
    }
    fun setState(state:OverviewCardState) {
        score.text="습관 점수 ${"%.0f".format(state.scoreToday*100)}%"
        score.setTextColor(sres.getColor(R.attr.routinePrimary))
        total.text="완료 기록 ${state.totalCount}일"
        rail.progress=(state.scoreToday*1000).toInt().coerceIn(0,1000)
        fun delta(value:Float)="%+.0f%%p".format(value*100)
        difference.text="30일 변화 ${delta(state.scoreMonthDiff)} · 365일 변화 ${delta(state.scoreYearDiff)}"
    }
}
