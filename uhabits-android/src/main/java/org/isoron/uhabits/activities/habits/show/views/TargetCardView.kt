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
import android.content.res.Resources
import android.util.AttributeSet
import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.ShowcaseScreen as Ui
import org.isoron.uhabits.core.ui.screens.habits.show.views.TargetCardState
import org.isoron.uhabits.utils.sres
import java.text.NumberFormat

class TargetCardView(context:Context,attrs:AttributeSet):LinearLayout(context,attrs) {
    val periodDetails=LinearLayout(context).apply {
        orientation=VERTICAL;setPadding(Ui.dp(context,16),Ui.dp(context,12),Ui.dp(context,16),Ui.dp(context,12));background=Ui.shape(context,R.attr.routineSurface)
    }
    private var unit=""
    private var hasToday=true
    fun setRecordContext(unit:String,hasToday:Boolean) { this.unit=unit;this.hasToday=hasToday }
    fun setState(state:TargetCardState) {
        orientation=VERTICAL;removeAllViews();periodDetails.removeAllViews()
        if(state.values.isEmpty()) { addView(Ui.text(context,"아직 수치 기록이 없어요",16f,true));return }
        fun number(value:Double)=NumberFormat.getNumberInstance().apply { maximumFractionDigits=1 }.format(value)
        val period=intervalToLabel(resources,state.intervals.first())
        val recorded=state.intervals.first()!=1 || hasToday
        addView(Ui.text(context,"$period 합계",18f).apply { setTypeface(typeface,Typeface.BOLD) })
        addView(Ui.text(context,if(recorded) "${number(state.values.first())} $unit" else "아직 기록이 없어요",if(recorded)28f else 18f).apply {
            setTypeface(typeface,Typeface.BOLD);setPadding(0,Ui.dp(context,10),0,Ui.dp(context,6))
        })
        addView(Ui.text(context,"목표 ${number(state.targets.first())} $unit",14f,true))
        addView(ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply {
            max=1000;progress=if(state.targets.first()>0)(state.values.first()/state.targets.first()*1000).toInt().coerceIn(0,1000) else 0
            progressTintList=android.content.res.ColorStateList.valueOf(sres.getColor(R.attr.routinePrimary))
        },LayoutParams(-1,Ui.dp(context,6)).apply { topMargin=Ui.dp(context,12) })
        val details=periodDetails
        details.addView(Ui.text(context,"기간별 목표와 합계",18f).apply { setTypeface(typeface,Typeface.BOLD) })
        state.values.indices.drop(1).forEach { i ->
            details.addView(Ui.text(context,"${intervalToLabel(resources,state.intervals[i])} · ${number(state.values[i])} / ${number(state.targets[i])} $unit",14f).apply {setPadding(0,Ui.dp(context,8),0,Ui.dp(context,8))})
        }

    }
    companion object {
        fun intervalToLabel(resources:Resources,interval:Int)=when(interval) {
            1->resources.getString(R.string.today);7->resources.getString(R.string.week);30->resources.getString(R.string.month);91->resources.getString(R.string.quarter);else->resources.getString(R.string.year)
        }
    }
}
