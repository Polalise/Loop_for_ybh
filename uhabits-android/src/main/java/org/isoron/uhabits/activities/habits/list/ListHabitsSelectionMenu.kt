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

package org.isoron.uhabits.activities.habits.list

import android.content.Context
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import me.tatarka.inject.annotations.Inject
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.views.HabitCardListAdapter
import org.isoron.uhabits.activities.habits.list.views.HabitCardListController
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.NotificationTray
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsSelectionMenuBehavior
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.inject.ActivityScope

@Inject
@ActivityScope
class ListHabitsSelectionMenu(
    @ActivityContext context: Context,
    private val listAdapter: HabitCardListAdapter,
    var commandRunner: CommandRunner,
    private val prefs: Preferences,
    private val behavior: ListHabitsSelectionMenuBehavior,
    private val listController: Lazy<HabitCardListController>,
    private val notificationTray: NotificationTray
) : ActionMode.Callback {

    val activity = (context as AppCompatActivity)

    var activeActionMode: ActionMode? = null
    private var selectionBar: android.view.View? = null
    private var originalBottomPadding = 0

    fun onSelectionStart() {
        activity.startSupportActionMode(this)
    }

    fun onSelectionChange() {
        activeActionMode?.invalidate()
    }

    fun onSelectionFinish() {
        activeActionMode?.finish()
    }

    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        activeActionMode = mode
        val host = activity as? ListHabitsActivity
        if (host != null) {
            val ui = org.isoron.uhabits.activities.today.InteractionUi(activity)
            val bar = android.widget.LinearLayout(activity).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12))
                background = org.isoron.uhabits.activities.common.views.ShowcaseScreen.shape(context, R.attr.routineSurface)
                addView(ui.button("색상 변경") { behavior.onChangeColor() }, android.widget.LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(8) })
                addView(ui.button("보관") { behavior.onArchiveHabits() }.apply { isEnabled = behavior.canArchive() }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            }
            selectionBar = bar
            host.rootView.addView(bar, android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM))
            originalBottomPadding = host.rootView.listView.paddingBottom
            host.rootView.listView.setPadding(0, 0, 0, originalBottomPadding + ui.dp(80))
        }
        activity.menuInflater.inflate(R.menu.list_habits_selection, menu)
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
        val itemEdit = menu.findItem(R.id.action_edit_habit)
        val itemColor = menu.findItem(R.id.action_color)
        val itemArchive = menu.findItem(R.id.action_archive_habit)
        val itemUnarchive = menu.findItem(R.id.action_unarchive_habit)
        val itemNotify = menu.findItem(R.id.action_notify)

        val ink = org.isoron.uhabits.utils.StyledResources(activity).getColor(R.attr.routineText)
        for (index in 0 until menu.size()) menu.getItem(index).icon?.mutate()?.setTint(ink)
        activity.window.decorView.post {
            fun tint(view:android.view.View) {
                if(view is android.widget.ImageView){view.imageTintList=android.content.res.ColorStateList.valueOf(ink);view.setColorFilter(ink)}
                if(view is android.view.ViewGroup)for(i in 0 until view.childCount)tint(view.getChildAt(i))
            }
            activity.findViewById<android.view.View>(androidx.appcompat.R.id.action_mode_bar)?.let(::tint)
        }
        (activity as? ListHabitsActivity)?.rootView?.setSelectionCount(listAdapter.selected.size)
        itemColor.isVisible = true
        itemEdit.isVisible = behavior.canEdit()
        itemArchive.isVisible = behavior.canArchive()
        itemUnarchive.isVisible = behavior.canUnarchive()
        itemNotify.isVisible = prefs.isDeveloper
        activeActionMode?.title = "${listAdapter.selected.size}개 선택"
        return true
    }
    override fun onDestroyActionMode(mode: ActionMode?) {
        selectionBar?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }; selectionBar = null
        (activity as? ListHabitsActivity)?.rootView?.listView?.setPadding(0, 0, 0, originalBottomPadding)
        (activity as? ListHabitsActivity)?.rootView?.setSelectionCount(0)
        listController.value.onSelectionFinished()
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_edit_habit -> {
                behavior.onEditHabits()
                return true
            }

            R.id.action_archive_habit -> {
                behavior.onArchiveHabits()
                return true
            }

            R.id.action_unarchive_habit -> {
                behavior.onUnarchiveHabits()
                return true
            }

            R.id.action_delete -> {
                behavior.onDeleteHabits()
                return true
            }

            R.id.action_color -> {
                behavior.onChangeColor()
                return true
            }

            R.id.action_notify -> {
                for (h in listAdapter.selected)
                    notificationTray.show(h, getToday(), 0)
                return true
            }

            else -> return false
        }
    }
}
