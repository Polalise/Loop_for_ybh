package org.isoron.uhabits.activities.settings

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.preference.EditTextPreferenceDialogFragmentCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopAPopup

/** Presentation only; the incumbent preference dialog binds and commits its input. */
class LoopAEditTextPreferenceDialog : EditTextPreferenceDialogFragmentCompat() {
    override fun onBindDialogView(view: View) {
        super.onBindDialogView(view)
        val input = view.findViewById<EditText>(android.R.id.edit) ?: return
        val container = input.parent as? ViewGroup ?: return
        val position = container.indexOfChild(input)
        container.removeView(input)
        // Preference1.0 contributes another24dp inner margin and48dp vertical
        // margins. The shared popup already owns the approved content gutter.
        var current: View? = container
        while (current != null) {
            current.setPadding(0, 0, 0, 0)
            (current.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
                params.setMargins(0, 0, 0, 0)
                params.marginStart = 0; params.marginEnd = 0
                current.layoutParams = params
            }
            if (current === view) break
            current = current.parent as? View
        }
        container.addView(LoopAPopup.field(input, getString(R.string.loop_a_settings_input)), position)
        input.textSize = 16f
    }
}
