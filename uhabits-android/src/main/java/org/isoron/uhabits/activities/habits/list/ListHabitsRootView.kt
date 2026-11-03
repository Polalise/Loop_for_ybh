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
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import androidx.appcompat.widget.AppCompatButton
import kotlinx.coroutines.*
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.RelativeLayout
import me.tatarka.inject.annotations.Inject
import nl.dionsegijn.konfetti.xml.KonfettiView
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.ScrollableChart
import org.isoron.uhabits.activities.common.views.TaskProgressBar
import org.isoron.uhabits.activities.habits.list.views.EmptyListView
import org.isoron.uhabits.activities.habits.list.views.HabitCardListAdapter
import org.isoron.uhabits.activities.habits.list.views.HabitCardListView
import org.isoron.uhabits.activities.habits.list.views.HabitCardListViewFactory
import org.isoron.uhabits.activities.habits.list.views.HeaderView
import org.isoron.uhabits.activities.habits.list.views.HintView
import org.isoron.uhabits.core.models.ModelObservable
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.screens.habits.list.HintListFactory
import org.isoron.uhabits.core.utils.MidnightTimer
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.inject.ActivityScope
import org.isoron.uhabits.utils.addAtBottom
import org.isoron.uhabits.utils.addAtTop
import org.isoron.uhabits.utils.addBelow
import org.isoron.uhabits.utils.buildToolbar
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dim
import org.isoron.uhabits.utils.dp
import org.isoron.uhabits.utils.setupToolbar
import org.isoron.uhabits.utils.sres
import kotlin.math.max
import kotlin.math.min

const val MAX_CHECKMARK_COUNT = 60

@Inject
@ActivityScope
class ListHabitsRootView(
    @ActivityContext context: Context,
    hintListFactory: HintListFactory,
    preferences: Preferences,
    midnightTimer: MidnightTimer,
    runner: TaskRunner,
    private val listAdapter: HabitCardListAdapter,
    habitCardListViewFactory: HabitCardListViewFactory
) : FrameLayout(context), ModelObservable.Listener {

    val listView: HabitCardListView = habitCardListViewFactory.create()
    val llEmpty = EmptyListView(context)
    private val emptyHelper = android.widget.TextView(context).apply {
        textSize = 13f; LoopA.text(this); LoopA.lineHeight(this, 1.7f)
        setTextColor(LoopA.color(context, R.attr.routineMuted))
    }
    val tbar = buildToolbar()
    val konfettiView = KonfettiView(context).apply {
        translationZ = 10f
    }
    val progressBar = TaskProgressBar(context, runner)
    val hintView: HintView
    val header = HeaderView(context, preferences, midnightTimer)
    private val categoryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var categoryJob: Job? = null
    private var selectedCategory: String? = null
    private val categoryButtons = linkedMapOf<String?, AppCompatButton>()
    private val categoryBar = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    var onManageSelected: () -> Unit = {}
    private val addButton = AppCompatButton(context).apply {
        text = resources.getString(R.string.loop_a_record_add); textSize = 15f; LoopA.text(this, 600)
        isAllCaps = false; minimumHeight = LoopA.dp(context, 50); minHeight = minimumHeight
        gravity = Gravity.CENTER; setPadding(0, 0, 0, 0); elevation = 0f; stateListAnimator = null
        backgroundTintList = null; background = LoopA.shape(context, LoopA.color(context, R.attr.routinePrimary), 12)
        setTextColor(LoopA.color(context, R.attr.routineOnPrimary))
        setOnClickListener {
            if (listAdapter.isSelectionEmpty) tbar.menu.performIdentifierAction(R.id.actionCreateHabit, 0)
            else onManageSelected()
        }
    }
    private val addFooter = LinearLayout(context).apply {
        id = View.generateViewId(); setPadding(LoopA.dp(context, 24), LoopA.dp(context, 12), LoopA.dp(context, 24), LoopA.dp(context, 12))
        setBackgroundColor(LoopA.color(context, R.attr.routineBackground))
        addView(addButton, LinearLayout.LayoutParams(MATCH_PARENT, LoopA.dp(context, 50)))
    }

    private fun buildCategories() {
        val rail = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val labels = listOf(null to R.string.loop_a_record_all, "exercise" to R.string.loop_a_record_exercise,
            "nutrition" to R.string.loop_a_record_nutrition, "life" to R.string.loop_a_record_life, "project" to R.string.loop_a_record_project)
        labels.forEachIndexed { index, (id, label) ->
            val title = resources.getString(label)
            val tab = AppCompatButton(context).apply {
                text = title; textSize = 14f; isAllCaps = false; minWidth = LoopA.dp(context, 48); minimumWidth = minWidth
                minHeight = LoopA.dp(context, 48); minimumHeight = minHeight; gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 0); elevation = 0f; stateListAnimator = null; backgroundTintList = null
                tag = "loop-a-record-category:${id ?: "all"}"
                contentDescription = resources.getString(R.string.loop_a_record_category_filter, title)
                setOnClickListener { selectCategory(id) }
            }
            categoryButtons[id] = tab
            rail.addView(tab, LinearLayout.LayoutParams(-2, LoopA.dp(context, 48)))
        }
        categoryBar.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(rail) }, LinearLayout.LayoutParams(-1, LoopA.dp(context, 48)))
        categoryBar.addView(View(context).apply { setBackgroundColor(LoopA.color(context, R.attr.routineOutline)) }, LinearLayout.LayoutParams(-1, LoopA.dp(context, 1)))
        renderCategories()
    }

    private fun renderCategories() {
        categoryButtons.forEach { (id, tab) ->
            LoopA.tab(tab, id == selectedCategory, LoopA.color(context, R.attr.routinePrimary), LoopA.color(context, R.attr.routineMuted))
            tab.foreground = null
            tab.backgroundTintList = null
            tab.background = object : android.graphics.drawable.Drawable() {
                private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = LoopA.color(context, R.attr.routinePrimary) }
                override fun draw(canvas: android.graphics.Canvas) {
                    if (id == selectedCategory) canvas.drawRect(0f, bounds.bottom - LoopA.dp(context, 2).toFloat(), minOf(bounds.right.toFloat(), tab.paint.measureText(tab.text.toString())), bounds.bottom.toFloat(), paint)
                }
                override fun setAlpha(alpha: Int) { paint.alpha = alpha }
                override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
                @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            }
        }
    }

    private fun selectCategory(category: String?) {
        if (!listAdapter.isSelectionEmpty) return
        selectedCategory = category; renderCategories(); refreshCategory()
    }

    private fun refreshCategory() {
        categoryJob?.cancel()
        val category = selectedCategory
        if (category == null) { listAdapter.setCategoryUUIDs(null); updateEmptyView(); return }
        val component = (context.applicationContext as HabitsApplication).component
        val habits = component.habitList.toList()
        categoryJob = categoryScope.launch {
            val allowed = withContext(Dispatchers.IO) {
                val repository = RoutineRepository((component.modelFactory as SQLModelFactory).database)
                habits.filter { repository.categoryFor(it.uuid!!) == category }.mapNotNull { it.uuid }.toSet()
            }
            if (selectedCategory == category) { listAdapter.setCategoryUUIDs(allowed); updateEmptyView() }
        }
    }

    init {
        val hints = resources.getStringArray(R.array.hints)
        val hintList = hintListFactory.create(hints)
        hintView = HintView(context, hintList)

        buildCategories()
        llEmpty.apply {
            gravity = Gravity.TOP or Gravity.START
            setPadding(LoopA.dp(context, 12), LoopA.dp(context, 24), LoopA.dp(context, 12), 0)
            textTextView.apply {
                gravity = Gravity.START; setPadding(0, 0, 0, 0)
                textSize = 19f; LoopA.text(this, 600); LoopA.lineHeight(this, 1.5f)
                setTextColor(LoopA.color(context, R.attr.routineText))
                androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
            }
            addView(emptyHelper, LinearLayout.LayoutParams(-1, -2).apply { topMargin = LoopA.dp(context, 12) })
        }
        val rootView = RelativeLayout(context).apply {
            background = sres.getDrawable(R.attr.windowBackgroundColor)
            addAtTop(konfettiView)
            addAtTop(tbar)
            addBelow(categoryBar, tbar)
            (categoryBar.layoutParams as RelativeLayout.LayoutParams).apply {
                topMargin = LoopA.dp(context, 10); marginStart = LoopA.dp(context, 24); marginEnd = LoopA.dp(context, 24)
            }
            addBelow(header, categoryBar)
            (header.layoutParams as RelativeLayout.LayoutParams).topMargin = LoopA.dp(context, 16)
            addAtBottom(addFooter)
            addBelow(listView, header, height = MATCH_PARENT)
            addBelow(llEmpty, header, height = MATCH_PARENT)
            addBelow(progressBar, header) {
                it.topMargin = dp(-6.0f).toInt()
            }
            addAtBottom(hintView)
            (hintView.layoutParams as RelativeLayout.LayoutParams).apply { removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM); addRule(RelativeLayout.ABOVE, addFooter.id) }
            listOf(listView, llEmpty).forEach { (it.layoutParams as RelativeLayout.LayoutParams).addRule(RelativeLayout.ABOVE, addFooter.id) }
        }
        rootView.setupToolbar(
            toolbar = tbar,
            title = resources.getString(R.string.loop_a_all_records),
            color = PaletteColor(17),
            displayHomeAsUpEnabled = false,
            theme = currentTheme()
        )
        addView(rootView, MATCH_PARENT, MATCH_PARENT)
        listAdapter.setListView(listView)
        val gutter = org.isoron.uhabits.activities.common.views.LoopA.dp(context, 12)
        listOf(header, listView, llEmpty).forEach { view ->
            (view.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { params ->
                params.marginStart = gutter; params.marginEnd = gutter; view.layoutParams = params
            }
        }
        header.elevation = 0f
        LoopA.rules(header, LoopA.color(context, R.attr.routineOutline), bottom = true)
        org.isoron.uhabits.activities.common.views.LoopA.surface(this)
    }

    override fun onModelChange() {
        updateEmptyView()
        addButton.setText(if (listAdapter.isSelectionEmpty) R.string.loop_a_record_add else R.string.loop_a_record_manage_selected)
        addButton.isEnabled = true; addButton.alpha = 1f
        categoryButtons.values.forEach { it.isEnabled = listAdapter.isSelectionEmpty; it.alpha = if (it.isEnabled) 1f else .45f }
        if (selectedCategory != null && isAttachedToWindow && listAdapter.isSelectionEmpty) refreshCategory()
    }

    private fun setupControllers() {
        header.setScrollController(
            object : ScrollableChart.ScrollController {
                override fun onDataOffsetChanged(newDataOffset: Int) {
                    listView.dataOffset = newDataOffset
                }
            }
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        setupControllers()
        listAdapter.observable.addListener(this)
    }

    override fun onDetachedFromWindow() {
        categoryScope.cancel()
        listAdapter.observable.removeListener(this)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val count = getCheckmarkCount()
        header.buttonCount = count
        header.setMaxDataOffset(max(MAX_CHECKMARK_COUNT - count, 0))
        listView.checkmarkCount = count
        super.onSizeChanged(w, h, oldw, oldh)
    }

    private fun getCheckmarkCount(): Int {
        val nameWidth = dp(118f * resources.configuration.fontScale.coerceAtLeast(1f))
        val buttonWidth = org.isoron.uhabits.activities.common.views.LoopA.cellWidth(context)
        val available = measuredWidth - paddingLeft - paddingRight - dp(24f)
        val labelWidth = nameWidth
        val buttonCount = ((available - labelWidth) / buttonWidth).toInt()
        return min(MAX_CHECKMARK_COUNT, max(0, buttonCount))
    }

    private fun updateEmptyView() {
        val empty = listAdapter.itemCount == 0
        header.visibility = if (empty) View.GONE else View.VISIBLE
        llEmpty.iconTextView.visibility = View.GONE
        if (listAdapter.itemCount == 0) {
            val habits = (context.applicationContext as HabitsApplication).component.habitList.toList()
            val completed = listAdapter.hasOnlyCompletedFilteredHabits(habits)
            llEmpty.showEmpty()
            llEmpty.textTextView.setText(when {
                habits.isEmpty() -> R.string.loop_a_record_empty_title
                completed -> R.string.no_habits_left_to_do
                selectedCategory != null -> R.string.loop_a_record_category_empty
                else -> R.string.loop_a_record_filtered_empty_title
            })
            emptyHelper.setText(when {
                habits.isEmpty() -> R.string.loop_a_record_empty_help
                completed -> R.string.loop_a_record_completed_help
                else -> R.string.loop_a_record_filtered_empty_help
            })
        } else {
            llEmpty.hide()
        }
    }
}
