/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatSpinner
import org.isoron.uhabits.R

/** Keeps the original Spinner selection/listener contract while presenting A's modal select. */
class LoopASelectSpinner(context: Context, attrs: AttributeSet? = null) : AppCompatSpinner(context, attrs) {
    override fun performClick(): Boolean {
        val entries = (0 until (adapter?.count ?: 0)).map { adapter.getItem(it).toString() }.toTypedArray()
        val builder = LoopAAlertDialogBuilder(context).setTitle(contentDescription)
        if (entries.isEmpty()) builder.setMessage(R.string.no_habits).setPositiveButton(android.R.string.ok, null)
        else builder.setSingleChoiceItems(entries, selectedItemPosition) { dialog, which -> setSelection(which); dialog.dismiss() }
        builder.setNegativeButton(android.R.string.cancel, null).show()
        return true
    }
}
