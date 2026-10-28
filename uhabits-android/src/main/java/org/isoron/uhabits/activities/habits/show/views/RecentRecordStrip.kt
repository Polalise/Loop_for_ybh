/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.habits.show.views

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.ShowcaseScreen as Ui
import org.isoron.uhabits.activities.today.RoutineHistory
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.OnDateClickedListener

class RecentRecordStrip(context:Context):LinearLayout(context) {
    var listener:OnDateClickedListener?=null
    init { orientation=VERTICAL;setPadding(Ui.dp(context,16),Ui.dp(context,12),Ui.dp(context,16),Ui.dp(context,12));background=Ui.shape(context,R.attr.routineSurface) }
    fun bind(data:HistoryCardState) {
        removeAllViews()
        addView(Ui.text(context,"최근 7일 기록",18f).apply { setTypeface(typeface,Typeface.BOLD) })
        val row=LinearLayout(context)
        for(offset in 6 downTo 0) {
            val day=data.today.minus(offset);val value=data.values.getOrElse(offset){Entry.UNKNOWN}
            row.addView(LinearLayout(context).apply {
                orientation=VERTICAL;gravity=Gravity.CENTER;minimumHeight=Ui.dp(context,72)
                addView(Ui.text(context,"${day.month}/${day.day}",12f,true))
                addView(RoutineHistory(context).apply { values=listOf(value) },LayoutParams(Ui.dp(context,24),Ui.dp(context,32)))
                contentDescription="${day.year}년 ${day.month}월 ${day.day}일, ${when(value){Entry.YES_MANUAL->"완료";Entry.NO->"미완료";Entry.SKIP->"건너뜀";Entry.YES_AUTO->"자동 완료";else->"미기록"}}"
                isFocusable=true;setOnClickListener { listener?.onDateShortPress(day) };setOnLongClickListener { listener?.onDateLongPress(day);true }
            },LayoutParams(Ui.dp(context,48),-2))
        }
        addView(HorizontalScrollView(context).apply { addView(row) },LayoutParams(-1,-2))
    }
}
