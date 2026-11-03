/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.app.Dialog
import android.os.Bundle
import android.widget.EditText
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R

/** The A numeric sheet keeps a stable record target and drafts across host recreation. */
class AHomeNumberDialog : AppCompatDialogFragment() {
    private var restoredValidation: String? = null
    override fun onCreateDialog(state: Bundle?): Dialog {
        restoredValidation = state?.getString("validation")
        val host = requireActivity() as TodayActivity
        val app = (host.application as HabitsApplication).component
        val habit = app.habitList.getByUUID(requireArguments().getString("uuid").orEmpty())
        val day = LocalDate(requireArguments().getInt("day"))
        if (habit == null || !habit.isNumerical || day > org.isoron.platform.time.getToday()) {
            return org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder(host)
                .setMessage("현재 기록을 확인한 뒤 다시 입력해 주세요.").setPositiveButton(android.R.string.ok, null).create()
        }
        return host.createNumberEditor(habit, day, state)
    }
    override fun onStart() {
        super.onStart()
        // DialogFragment restores EditText hierarchy after onCreateDialog; only then restore its error.
        restoredValidation?.takeIf { it.isNotEmpty() }?.let { message ->
            dialog?.findViewById<android.widget.TextView>(R.id.numberError)?.let {
                it.text = message; it.visibility = android.view.View.VISIBLE
            }
            (dialog?.findViewById<EditText>(R.id.value)?.parent as? android.view.View)?.setBackgroundResource(R.drawable.bg_li_input_error)
        }
        restoredValidation = null
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        val value = dialog?.findViewById<EditText>(R.id.value)
        val notes = dialog?.findViewById<EditText>(R.id.notes)
        dialog?.findViewById<android.widget.TextView>(R.id.numberError)?.takeIf { it.visibility == android.view.View.VISIBLE }?.let { out.putString("validation", it.text.toString()) }
        out.putString("valueLocale", value?.tag as? String)
        out.putString("draftValue", value?.text?.toString())
        out.putString("draftNotes", notes?.text?.toString())
        out.putInt("focus", dialog?.currentFocus?.id ?: -1)
        out.putInt("valueSelection", value?.selectionStart ?: 0)
        out.putInt("notesSelection", notes?.selectionStart ?: 0)
    }
}
