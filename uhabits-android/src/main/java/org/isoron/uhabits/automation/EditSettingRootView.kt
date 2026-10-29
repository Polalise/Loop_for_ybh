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

package org.isoron.uhabits.automation

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.BacklogUi
import org.isoron.uhabits.activities.common.views.ShowcaseScreen
import org.isoron.uhabits.activities.common.dialogs.ValueInputDialog
import org.isoron.uhabits.activities.common.dialogs.RoutineSelectionView
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

class EditSettingRootView(
    context: Context,
    private val habitList: HabitList,
    private val onSave: (habit: Habit, action: Int) -> Unit,
    args: SettingUtils.Arguments?,
    state: Bundle? = null
) : FrameLayout(context) {
    private val ui=BacklogUi(context)
    private var selectionDialog: ValueInputDialog? = null
    private var targetId=state?.getLong("automationHabit") ?: args?.habit?.id ?: habitList.firstOrNull()?.id
    private var chosen=state?.getInt("automationAction") ?: args?.action ?: if(target()?.isNumerical==true)ACTION_INCREMENT else ACTION_CHECK
    private val body=ui.column()
    private val actions=ui.section("동작")
    private val preview=ui.section("실행 내용")
    private val targetIcon=ui.image(R.drawable.ill_showcase_records,48)
    private val targetLabel=ui.text("",17f,true)
    private val targetSubtitle=ui.text("",14f,muted=true)
    private val targetControl=LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL;minimumHeight=ui.dp(56);setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8))
        background=ShowcaseScreen.shape(context,R.attr.routineCompleted,12)
        addView(targetIcon)
        addView(ui.column().apply {setPadding(ui.dp(12),0,ui.dp(8),0);addView(targetLabel);addView(targetSubtitle)},LinearLayout.LayoutParams(0,-2,1f))
        addView(ui.image(R.drawable.ic_showcase_back,20).apply {rotation=180f})
        isFocusable=true;setOnClickListener {chooseTarget()}
    }
    private fun target()=targetId?.let { habitList.getById(it) }?.takeUnless { it.isArchived }
    private val save=ui.button("자동화 저장",true) {
        target()?.let { habit -> if(chosen in supported(habit))onSave(habit,chosen) }
    }.apply { id=R.id.buttonSave }
    init {
        val root=ui.column().apply { setBackgroundColor(ui.color(R.attr.routineBackground)) }
        root.addView(ui.toolbar("자동화 설정") { (context as AppCompatActivity).finish() })
        body.setPadding(ui.dp(20),0,ui.dp(20),ui.dp(12))
        body.addView(ui.hero("정해진 동작으로\n기록하기","대상과 실행 동작을 골라요.",R.drawable.ill_backlog_automation,112))
        body.addView(ui.section("대상 루틴").apply {addView(targetControl)})
        body.addView(actions)
        root.addView(ScrollView(context).apply { addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        root.addView(ui.column().apply { setPadding(ui.dp(20),ui.dp(4),ui.dp(20),ui.dp(12));addView(preview);addView(save) })
        addView(root);refresh()
    }
    private fun supported(habit:Habit)=if(habit.isNumerical)listOf(ACTION_INCREMENT,ACTION_DECREMENT) else listOf(ACTION_CHECK,ACTION_UNCHECK,ACTION_TOGGLE)
    private fun label(action:Int)=context.getString(when(action) { ACTION_INCREMENT->R.string.increment;ACTION_DECREMENT->R.string.decrement;ACTION_CHECK->R.string.check;ACTION_UNCHECK->R.string.uncheck;else->R.string.toggle })
    private fun refresh() {
        val habit=target();save.isEnabled=habit!=null
        targetIcon.setImageResource(if(habit?.isNumerical==true && habit.unit=="걸음")R.drawable.ic_showcase_steps else R.drawable.ill_showcase_records)
        targetLabel.text=habit?.name ?: "선택할 루틴이 없어요"
        targetSubtitle.text=habit?.let {if(it.isNumerical)"수치형 · ${it.unit}" else "예·아니요 루틴"}.orEmpty()
        actions.removeAllViews();actions.addView(ui.text("동작",18f,true))
        preview.removeAllViews();preview.addView(ui.text("실행 내용",13f,muted=true))
        if(habit==null) {
            preview.addView(ui.text("Loop에서 루틴을 만든 뒤 다시 설정해 주세요.",14f,muted=true));return
        }
        if(chosen !in supported(habit))chosen=supported(habit).first()
        supported(habit).forEach { action ->
            val row=LinearLayout(context).apply {
                gravity=Gravity.CENTER_VERTICAL;minimumHeight=ui.dp(56)
                background=ShowcaseScreen.shape(context,if(chosen==action) R.attr.routineCompleted else R.attr.routineSurface,12)
                setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8));contentDescription="${label(action)}, ${if(chosen==action)"선택됨" else "선택 안 됨"}"
                isFocusable=true;setOnClickListener { chosen=action;refresh() }
            }
            row.addView(RadioButton(context).apply { isChecked=chosen==action;isClickable=false;isFocusable=false;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO;buttonTintList=android.content.res.ColorStateList.valueOf(ui.color(R.attr.routinePrimary)) })
            row.addView(ui.column().apply {
                addView(ui.text(label(action),17f,true))
                addView(ui.text(when(action) {ACTION_INCREMENT->"실행할 때 기록 값을 늘려요.";ACTION_DECREMENT->"실행할 때 기록 값을 줄여요.";ACTION_CHECK->"오늘 기록을 완료로 바꿔요.";ACTION_UNCHECK->"오늘 기록을 미완료로 바꿔요.";else->"완료 상태를 전환해요."},13f,muted=true))
            },LinearLayout.LayoutParams(0,-2,1f))
            actions.addView(row,LinearLayout.LayoutParams(-1,-2).apply { topMargin=ui.dp(4) })
        }
        preview.addView(ui.text("${habit.name} · ${label(chosen)}",16f,true))
    }
    private fun chooseTarget() {
        val activity=context as AppCompatActivity
        val dialog=ValueInputDialog(activity,"루틴 선택","자동화할 루틴을 선택해 주세요.","선택")
        selectionDialog=dialog
        val selection=RoutineSelectionView(dialog.context,habitList.filter { !it.isArchived },targetId)
        dialog.body.addView(selection)
        dialog.positive.isEnabled=selection.selectedHabit()!=null
        selection.onSelectionChanged={ dialog.positive.isEnabled=selection.selectedHabit()!=null }
        dialog.positive.setOnClickListener { selection.selectedHabit()?.let { targetId=it.id;refresh();dialog.dismiss() } }
        dialog.show()
    }
    override fun onDetachedFromWindow() { selectionDialog?.dismiss();selectionDialog=null;super.onDetachedFromWindow() }
    fun saveDraft(state:Bundle) { targetId?.let { state.putLong("automationHabit",it) };state.putInt("automationAction",chosen) }
}
