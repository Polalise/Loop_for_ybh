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

package org.isoron.uhabits.activities.habits.show

import android.content.Context
import android.view.LayoutInflater
import android.widget.FrameLayout
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitState
import org.isoron.uhabits.databinding.ShowHabitBinding
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyToolbarInsets
import org.isoron.uhabits.utils.setupToolbar

class ShowHabitView(context: Context) : FrameLayout(context) {
    private val binding = ShowHabitBinding.inflate(LayoutInflater.from(context))

    private val recent = org.isoron.uhabits.activities.habits.show.views.RecentRecordStrip(context)
    private val secondary = android.widget.LinearLayout(context).apply { orientation=android.widget.LinearLayout.VERTICAL;visibility=GONE }
    init {
        binding.toolbar.applyToolbarInsets()
        addView(binding.root)
        val primary = org.isoron.uhabits.utils.StyledResources(context)
        val sections = android.widget.LinearLayout(context)
        val summary = com.google.android.material.button.MaterialButton(context).apply { text="요약";isAllCaps=false }
        val calendar = com.google.android.material.button.MaterialButton(context).apply { text="달력";isAllCaps=false }
        fun select(isSummary:Boolean) {
            listOf(summary to isSummary,calendar to !isSummary).forEach { (button,active) ->
                button.setTextColor(primary.getColor(if(active)org.isoron.uhabits.R.attr.routineOnPrimary else org.isoron.uhabits.R.attr.routinePrimary))
                button.backgroundTintList=android.content.res.ColorStateList.valueOf(primary.getColor(if(active)org.isoron.uhabits.R.attr.routinePrimary else org.isoron.uhabits.R.attr.routineCompleted))
                button.cornerRadius=(12*resources.displayMetrics.density).toInt();button.elevation=0f;button.stateListAnimator=null
            }
        }
        sections.addView(summary,android.widget.LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=(8*resources.displayMetrics.density).toInt() })
        sections.addView(calendar,android.widget.LinearLayout.LayoutParams(0,-2,1f))
        binding.sectionTabs.addView(sections)
        summary.setOnClickListener { select(true);binding.scrollView.smoothScrollTo(0,0) }
        calendar.setOnClickListener { select(false);binding.scrollView.smoothScrollTo(0,binding.historyCard.top) }
        select(true)
        binding.linearLayout.removeView(binding.barCard)
        binding.linearLayout.removeView(binding.streakCard);binding.linearLayout.removeView(binding.frequencyCard)
        secondary.addView(binding.targetCard.periodDetails);secondary.addView(binding.barCard);secondary.addView(binding.streakCard);secondary.addView(binding.frequencyCard)
        binding.linearLayout.addView(com.google.android.material.button.MaterialButton(context).apply {
            text="자세한 통계 · 펼치기";isAllCaps=false
            setTextColor(primary.getColor(org.isoron.uhabits.R.attr.routinePrimary))
            backgroundTintList=android.content.res.ColorStateList.valueOf(primary.getColor(org.isoron.uhabits.R.attr.routineCompleted))
            setOnClickListener { val show=secondary.visibility!=VISIBLE;secondary.visibility=if(show)VISIBLE else GONE;text=if(show)"자세한 통계 · 접기" else "자세한 통계 · 펼치기" }
        },binding.linearLayout.indexOfChild(binding.notesCard),android.widget.LinearLayout.LayoutParams(-1,-2))
        binding.linearLayout.addView(secondary,binding.linearLayout.indexOfChild(binding.notesCard))
        binding.linearLayout.addView(recent,binding.linearLayout.indexOfChild(binding.scoreCard)+1,
            android.widget.LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=(12*resources.displayMetrics.density).toInt() })
    }

    fun setState(data: ShowHabitState) {
        setupToolbar(
            binding.toolbar,
            title = data.title,
            color = data.color,
            theme = data.theme
        )
        org.isoron.uhabits.activities.common.views.ShowcaseScreen.toolbar(binding.toolbar)
        recent.visibility=if(data.isNumerical)GONE else VISIBLE
        recent.bind(data.history)
        if(data.isNumerical && binding.barCard.parent === secondary) {
            secondary.removeView(binding.barCard)
            binding.linearLayout.addView(binding.barCard,binding.linearLayout.indexOfChild(recent)+1)
        }
        binding.subtitleCard.setState(data.subtitle)
        binding.overviewCard.setState(data.overview)
        binding.notesCard.setState(data.notes)
        binding.targetCard.setRecordContext(data.subtitle.unit,data.history.values.firstOrNull()?.let { it != org.isoron.uhabits.core.models.Entry.UNKNOWN } ?: false)
        binding.targetCard.setState(data.target)
        binding.targetCard.periodDetails.visibility=if(data.isNumerical)VISIBLE else GONE
        binding.streakCard.setState(data.streaks)
        binding.scoreCard.setState(data.scores)
        binding.scoreCard.setCurrentScore(data.overview.scoreToday)
        binding.frequencyCard.setState(data.frequency)
        binding.historyCard.setState(data.history)
        binding.barCard.setState(data.bar)
        if (data.isNumerical) {
            binding.overviewCard.visibility = GONE
        } else {
            binding.targetCard.visibility = GONE
        }
        binding.linearLayout.applyBottomInset()
    }

    fun setListener(presenter: ShowHabitPresenter) {
        binding.scoreCard.setListener(presenter.scoreCardPresenter)
        recent.listener=presenter.historyCardPresenter
        binding.historyCard.setListener(presenter.historyCardPresenter)
        binding.barCard.setListener(presenter.barCardPresenter)
    }
}
