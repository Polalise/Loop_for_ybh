/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.settings
import android.content.Context
import android.widget.FrameLayout
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.BacklogUi
class BacklogHeaderPreference(context: Context) : Preference(context) {
    var page = "main"
    init { layoutResource=R.layout.preference_backlog_header; isSelectable=false }
    fun refresh() = notifyChanged()
    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        (holder.itemView as FrameLayout).apply {
            removeAllViews()
            val ui=BacklogUi(context)
            addView(ui.hero(when(page) { "data" -> "소중한 기록을\n안전하게"; "advanced" -> "세부 동작을 조정해요"; else -> "나에게 맞는\nLoop" },
                when(page) { "data" -> "백업·내보내기와 문제 해결을 한곳에서 관리해요."; "advanced" -> "기존 고급 기능과 도움말을 모았어요."; else -> "표시 방식과 알림을 설정해요." },
                if(page=="data") R.drawable.ill_backlog_data else R.drawable.ill_backlog_settings))
        }
    }
}
