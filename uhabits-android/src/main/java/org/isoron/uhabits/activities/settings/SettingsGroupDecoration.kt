/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.settings

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.BacklogUi

/** A single rounded surface joins each real Preference category and its rows. */
class SettingsGroupDecoration : RecyclerView.ItemDecoration() {
    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val adapter = parent.adapter as? PreferenceGroup.PreferencePositionCallback ?: return
        val fragment = runCatching { FragmentManager.findFragment<PreferenceFragmentCompat>(parent) }.getOrNull() ?: return
        fun preferenceAt(group: PreferenceGroup, position: Int): Preference? {
            for (i in 0 until group.preferenceCount) {
                val item = group.getPreference(i)
                if (adapter.getPreferenceAdapterPosition(item) == position) return item
                if (item is PreferenceGroup) preferenceAt(item, position)?.let { return it }
            }
            return null
        }
        val ui=BacklogUi(parent.context)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=ui.color(R.attr.routineSurface) }
        val groups=linkedMapOf<String,RectF>()
        val dividers=mutableListOf<Float>()
        var previous:String?=null
        for(i in 0 until parent.childCount) {
            val child=parent.getChildAt(i)
            val position=parent.getChildAdapterPosition(child)
            if(position==RecyclerView.NO_POSITION)continue
            val pref=preferenceAt(fragment.preferenceScreen, position) ?: continue
            if(pref.key=="backlogIntro") { previous=null;continue }
            val group=if(pref is PreferenceCategory)pref.key else (pref.parent as? PreferenceCategory)?.key ?: pref.key ?: continue
            val top=child.top+child.translationY
            val bottom=child.bottom+child.translationY
            val rect=groups[group]
            if(rect==null)groups[group]=RectF(ui.dp(20).toFloat(),top+ui.dp(6),parent.width-ui.dp(20).toFloat(),bottom-ui.dp(2))
            else rect.bottom=bottom-ui.dp(2)
            if(previous==group && pref !is PreferenceCategory)dividers.add(top)
            previous=group
        }
        groups.values.forEach {canvas.drawRoundRect(it,ui.dp(20).toFloat(),ui.dp(20).toFloat(),paint)}
        paint.color=ui.color(R.attr.routineOutline);paint.strokeWidth=ui.dp(1).toFloat();paint.alpha=110
        dividers.forEach {canvas.drawLine(ui.dp(88).toFloat(),it,parent.width-ui.dp(36).toFloat(),it,paint)}
    }
}
