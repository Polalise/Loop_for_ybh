/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.BacklogUi
import org.isoron.uhabits.activities.common.views.ShowcaseScreen
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory

/** Eligible inventory is supplied by the caller; search never broadens widget restrictions. */
class RoutineSelectionView(
    baseContext: Context,
    private val habits: List<Habit>,
    initialId: Long? = null,
    showTypeFilters: Boolean = true,
    private val openLoop: (() -> Unit)? = null
) : LinearLayout(selectionContext(baseContext)) {
    companion object {
        private fun selectionContext(base:Context):Context {
            val dark=androidx.core.graphics.ColorUtils.calculateLuminance(BacklogUi(base).color(R.attr.loopInteractionBackground))<0.5
            return android.view.ContextThemeWrapper(base,if(dark)R.style.ShowcaseLegacyDark else R.style.ShowcaseLegacyLight)
        }
    }
    private val ui = BacklogUi(context)
    var selectedId: Long? = initialId
        private set
    var onSelectionChanged: (Long?) -> Unit = {}
    private val rows = ui.column()
    private var typeFilter = 0
    private val filters=mutableListOf<com.google.android.material.button.MaterialButton>()
    val search = EditText(context).apply {
        hint = "루틴 검색"; contentDescription = "루틴 검색"; textSize = 16f
        isSingleLine = true; minimumHeight = ui.dp(52)
        setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
        setTextColor(ui.color(R.attr.routineText));setHintTextColor(ui.color(R.attr.routineMuted))
        background = ShowcaseScreen.shape(context, R.attr.routineCompleted, 12)
        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_backlog_search,0,0,0);compoundDrawablePadding=ui.dp(8)
    }
    init {
        orientation = VERTICAL
        if (habits.isNotEmpty()) {
            addView(search)
            if (showTypeFilters) addView(LinearLayout(context).apply {
                listOf("전체", "예·아니요", "수치형").forEachIndexed { index, label ->
                    val button=ui.button(label) { typeFilter=index; renderRows() }
                    filters.add(button)
                    addView(button, LayoutParams(0,-2,1f).apply { marginEnd=ui.dp(4) })
                }
            })
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderRows() }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        addView(ScrollView(context).apply { addView(rows) }, LayoutParams(-1,ui.dp(if(habits.isEmpty()) 300 else 280)))
        renderRows()
    }
    fun selectedHabit(): Habit? = habits.firstOrNull { it.id == selectedId && !it.isArchived }
    private fun renderRows() {
        rows.removeAllViews()
        filters.forEachIndexed { i,button ->
            button.isSelected=i==typeFilter
            button.setTextColor(ui.color(if(i==typeFilter)R.attr.routineOnPrimary else R.attr.routinePrimary))
            button.backgroundTintList=android.content.res.ColorStateList.valueOf(ui.color(if(i==typeFilter)R.attr.routinePrimary else R.attr.routineCompleted))
        }
        val query=search.text.toString().trim()
        val visible=habits.filter { !it.isArchived && (typeFilter==0 || it.isNumerical==(typeFilter==2)) && it.name.contains(query,ignoreCase=true) }
        if (visible.isEmpty()) {
            rows.gravity=Gravity.CENTER
            if (habits.isEmpty()) rows.addView(ui.image(R.drawable.ill_backlog_empty_checklist,160))
            rows.addView(ui.text(if(habits.isEmpty()) "선택할 루틴이 없어요" else "검색 결과가 없어요",18f,true).apply { gravity=Gravity.CENTER;setPadding(0,ui.dp(12),0,ui.dp(12)) })
            rows.addView(ui.text(if(habits.isEmpty()) "Loop에서 대상 루틴을 만든 뒤 다시 선택해 주세요." else "검색어 또는 분류를 바꿔 보세요.",14f,muted=true).apply { gravity=Gravity.CENTER })
            if(habits.isEmpty() && openLoop!=null)rows.addView(ui.button("Loop 열기",true) { openLoop.invoke() })
            return
        }
        rows.gravity=Gravity.TOP
        val application=context.applicationContext as HabitsApplication
        val database=(application.component.modelFactory as SQLModelFactory).database
        val repo=RoutineRepository(database)
        visible.forEach { habit ->
            val selected=habit.id==selectedId
            val row=LinearLayout(context).apply {
                gravity=Gravity.CENTER_VERTICAL;minimumHeight=ui.dp(76);setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8))
                background=ShowcaseScreen.shape(context,if(selected)R.attr.routineCompleted else R.attr.routineBackground,12)
                isFocusable=true;contentDescription="${habit.name}, ${if(selected)"선택됨" else "선택 안 됨"}"
            }
            val category=habit.uuid?.let { repo.categoryFor(it) }
            row.addView(ui.image(when(category) { "exercise"->R.drawable.ic_showcase_exercise;"food","life"->R.drawable.ic_showcase_lifestyle;"project"->R.drawable.ic_showcase_project;else->R.drawable.ill_showcase_records },48))
            row.addView(ui.column().apply {
                setPadding(ui.dp(12),0,ui.dp(8),0)
                addView(ui.text(habit.name,16f,true))
                addView(ui.text(if(habit.isNumerical)"수치형 · ${habit.unit}" else "예·아니요 · ${habit.frequency.denominator}일 중 ${habit.frequency.numerator}회",13f,muted=true))
            },LayoutParams(0,-2,1f))
            row.addView(RadioButton(context).apply { isChecked=selected;isClickable=false;isFocusable=false;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO;buttonTintList=android.content.res.ColorStateList.valueOf(ui.color(R.attr.routinePrimary)) })
            row.setOnClickListener { selectedId=habit.id;renderRows();onSelectionChanged(selectedId) }
            rows.addView(row,LayoutParams(-1,-2).apply { topMargin=ui.dp(8) })
        }
    }
}
