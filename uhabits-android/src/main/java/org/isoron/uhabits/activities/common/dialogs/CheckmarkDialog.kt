/* Copyright (C) 2016-2025 Alinson Santos Xavier. SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.models.Entry
import org.isoron.platform.time.LocalDate

/** Contextual sheet. Status clicks commit immediately; Back saves changed notes as before. */
class CheckmarkDialog : AppCompatDialogFragment() {
    var onToggle: (Int, String) -> Unit = { value, notes ->
        val args = requireArguments()
        val app = (requireActivity().application as HabitsApplication).component
        val habit = args.getString("habit_uuid")?.let { app.habitList.getByUUID(it) }
        val parts = args.getString("record_date")?.split('-')?.map { it.toInt() }
        if (habit != null && parts != null) app.commandRunner.run(CreateRepetitionCommand(app.habitList, habit,
            LocalDate(parts[0], parts[1], parts[2]), value, notes))
    }
    var onDismiss: () -> Unit = {}
    private var committed = false
    private var originalNotes = ""
    private var originalValue = Entry.UNKNOWN
    private var input: EditText? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val app = (requireActivity().application as HabitsApplication).component
        val args = requireArguments()
        originalNotes = args.getString("notes").orEmpty(); originalValue = args.getInt("value")
        val habit = args.getString("habit_uuid")?.let { app.habitList.getByUUID(it) }
        val date = args.getString("record_date").orEmpty()
        val sheet = ValueInputDialog(requireActivity() as AppCompatActivity, habit?.name ?: "날짜별 기록",
            if (date.isBlank()) "상태와 메모를 함께 남겨요. 상태를 누르면 바로 저장돼요." else "$date · 상태를 누르면 바로 저장돼요.")
        fun commit(value: Int) { committed = true; onToggle(value, input?.text.toString().trim()); dismiss() }
        val choices = listOf("완료" to Entry.YES_MANUAL, "미완료" to Entry.NO,
            "건너뜀" to Entry.SKIP, "미기록" to Entry.UNKNOWN).filter {
            (it.second != Entry.SKIP || app.preferences.isSkipEnabled) &&
                (it.second != Entry.UNKNOWN || app.preferences.areQuestionMarksEnabled)
        }
        val row = LinearLayout(sheet.context)
        choices.forEach { (label, value) ->
            row.addView(sheet.ui.button(label, value == originalValue) { commit(value) }.apply {
                isSelected = value == originalValue; contentDescription = "$label${if (isSelected) ", 현재 상태" else ""}"
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = sheet.ui.dp(4) })
        }
        sheet.body.addView(row)
        input = sheet.field("메모", savedInstanceState?.getString("draft") ?: originalNotes).apply {
            id = org.isoron.uhabits.R.id.notes; minLines = 3; maxLines = 8
        }
        sheet.positive.setOnClickListener { commit(originalValue) }
        sheet.onExplicitCancel = { committed = true }
        return sheet
    }
    override fun onStart() {
        super.onStart()
        org.isoron.uhabits.utils.currentDialogFragment = java.lang.ref.WeakReference(this)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); outState.putString("draft", input?.text.toString())
    }
    override fun onDismiss(dialog: DialogInterface) {
        val changingConfiguration = activity?.isChangingConfigurations == true
        super.onDismiss(dialog)
        if (!committed && !changingConfiguration) {
            val notes = input?.text?.toString()?.trim() ?: originalNotes
            if (notes != originalNotes) onToggle(originalValue, notes)
        }
        if (!changingConfiguration) onDismiss()
        if (org.isoron.uhabits.utils.currentDialogFragment.get() === this)
            org.isoron.uhabits.utils.currentDialogFragment = java.lang.ref.WeakReference(null)
    }
}
