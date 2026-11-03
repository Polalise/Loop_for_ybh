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

package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View.GONE
import android.view.View.VISIBLE
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry.Companion.NO
import org.isoron.uhabits.core.models.Entry.Companion.SKIP
import org.isoron.uhabits.core.models.Entry.Companion.UNKNOWN
import org.isoron.uhabits.core.models.Entry.Companion.YES_MANUAL
import org.isoron.uhabits.databinding.CheckmarkPopupBinding
import org.isoron.uhabits.utils.InterfaceUtils.getFontAwesome
import org.isoron.uhabits.utils.sres

class CheckmarkDialog : AppCompatDialogFragment() {
    var onToggle: (Int, String) -> Unit = { value, notes ->
        val args = requireArguments()
        val app = (requireActivity().application as HabitsApplication).component
        val habit = args.getString("habit_uuid")?.let { app.habitList.getByUUID(it) }
        val day = args.getInt("recordDay", Int.MAX_VALUE)
        if (habit != null && day <= org.isoron.platform.time.getToday().daysSince2000) app.commandRunner.run(
            org.isoron.uhabits.core.commands.CreateRepetitionCommand(app.habitList, habit, org.isoron.platform.time.LocalDate(day), value, notes))
    }
    var onDismiss: () -> Unit = {}

    private var dismissedViaSaveAction = false
    private var originalNotes: String = ""
    private var originalValue: Int = 0
    private lateinit var view: CheckmarkPopupBinding

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val appComponent = (requireActivity().application as HabitsApplication).component
        val prefs = appComponent.preferences
        view = CheckmarkPopupBinding.inflate(LayoutInflater.from(android.view.ContextThemeWrapper(requireContext(), org.isoron.uhabits.activities.common.views.LoopAPopup.theme(requireContext()))))
        originalNotes = requireArguments().getString("notes")!!
        originalValue = requireArguments().getInt("value")
        view.notes.setText(savedInstanceState?.getString("draftNotes") ?: originalNotes)
        if (!prefs.isSkipEnabled) view.skipBtn.visibility = GONE
        if (!prefs.areQuestionMarksEnabled) view.unknownBtn.visibility = GONE
        view.booleanButtons.visibility = VISIBLE
        val body = android.widget.ScrollView(requireContext()).apply { addView(view.root) }
        val dialog = org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder(requireContext())
            .setTitle(requireArguments().getString("recordTitle") ?: getString(R.string.loop_a_popup_record_title))
            .setMessage(requireArguments().getString("habitName"))
            .setView(body).setNegativeButton(R.string.loop_a_popup_close, null).create()
        val states = listOf(view.yesBtn to YES_MANUAL, view.skipBtn to SKIP, view.noBtn to NO, view.unknownBtn to UNKNOWN).filter { it.first.visibility != GONE }
        states.forEachIndexed { index, (button, value) ->
            button.isChecked = value == originalValue
            org.isoron.uhabits.activities.common.views.LoopA.text(button, if (button.isChecked) 600 else 400)
            org.isoron.uhabits.activities.common.views.LoopA.rules(button, org.isoron.uhabits.activities.common.views.LoopA.color(requireContext(), R.attr.routineOutline), bottom = index != states.lastIndex)
        }
        fun onClick(v: Int) {
            dismissedViaSaveAction = true
            val notes = view.notes.text.toString().trim()
            onToggle(v, notes)
            requireDialog().dismiss()
        }
        view.yesBtn.setOnClickListener { onClick(YES_MANUAL) }
        view.noBtn.setOnClickListener { onClick(NO) }
        view.skipBtn.setOnClickListener { onClick(SKIP) }
        view.unknownBtn.setOnClickListener { onClick(UNKNOWN) }
        view.notes.setOnEditorActionListener { v, actionId, event ->
            onClick(requireArguments().getInt("value"))
            true
        }

        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("draftNotes", view.notes.text.toString())
    }
    override fun onStart() {
        super.onStart()
        org.isoron.uhabits.utils.currentDialogFragment = java.lang.ref.WeakReference(this)
    }
    override fun onDismiss(dialog: DialogInterface) {
        val changingConfiguration = activity?.isChangingConfigurations == true
        super.onDismiss(dialog)

        if (!dismissedViaSaveAction && !changingConfiguration) {
            val currentNotes = view.notes.text.toString().trim()
            if (currentNotes != originalNotes) {
                onToggle(originalValue, currentNotes)
            }
        }
        if (!changingConfiguration) onDismiss()
        if (org.isoron.uhabits.utils.currentDialogFragment.get() === this) org.isoron.uhabits.utils.currentDialogFragment = java.lang.ref.WeakReference(null)
    }
}
