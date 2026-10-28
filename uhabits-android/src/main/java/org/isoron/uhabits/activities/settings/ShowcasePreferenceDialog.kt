/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.settings

import android.app.Dialog
import android.os.Bundle
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import org.isoron.uhabits.activities.common.dialogs.ShowcaseDialogBuilder
import org.isoron.uhabits.activities.common.dialogs.ValueInputDialog

/** Preference persistence/change listeners are preserved; text drafts survive configuration changes. */
class ShowcasePreferenceDialog : AppCompatDialogFragment() {
    private var input: EditText? = null
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val key = requireArguments().getString("key")!!
        val owner = requireNotNull(targetFragment as? PreferenceFragmentCompat)
        val preference = requireNotNull(owner.findPreference(key))
        return when (preference) {
            is EditTextPreference -> {
                val dialog = ValueInputDialog(requireActivity() as AppCompatActivity,
                    preference.dialogTitle?.toString() ?: preference.title.toString(), preference.dialogMessage?.toString().orEmpty())
                val field = dialog.field(preference.title.toString(), savedInstanceState?.getString("draft") ?: preference.text.orEmpty())
                input = field
                field.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    if (key == "pref_sync_base_url") android.text.InputType.TYPE_TEXT_VARIATION_URI else android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                field.maxLines = 1
                field.setSelection((savedInstanceState?.getInt("selection") ?: field.length()).coerceIn(0, field.length()))
                dialog.positive.setOnClickListener {
                    val value = field.text.toString()
                    if (preference.callChangeListener(value)) { preference.text = value; dismiss() }
                }
                dialog
            }
            is ListPreference -> ShowcaseDialogBuilder(requireContext())
                .setTitle(preference.dialogTitle ?: preference.title)
                .setSingleChoiceItems(preference.entries, preference.findIndexOfValue(preference.value)) { dialog, index ->
                    val value = preference.entryValues[index].toString()
                    if (preference.callChangeListener(value)) preference.value = value
                    dialog.dismiss()
                }.setNegativeButton(android.R.string.cancel, null).create()
            else -> error("Unsupported preference: $key")
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        input?.let { outState.putString("draft", it.text.toString()); outState.putInt("selection", it.selectionStart) }
    }
}
