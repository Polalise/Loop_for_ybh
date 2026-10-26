/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.content.res.ColorStateList
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.StyledResources

/** Equal-priority conflict choices scroll with the message; deferral stays in the fixed button bar. */
fun showShowcaseConflictDialog(
    context: Context,
    title: String,
    message: String,
    appLabel: String,
    pcLabel: String,
    onApp: () -> Unit,
    onPc: () -> Unit
) {
    val colors = StyledResources(context)
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(8), dp(24), dp(8))
    }
    body.addView(
        TextView(context).apply {
            text = message
            textSize = 15f
            setTextColor(colors.getColor(R.attr.routineMuted))
            setPadding(0, 0, 0, dp(16))
        }
    )
    val dialog = MaterialAlertDialogBuilder(context).setTitle(title)
        .setView(ScrollView(context).apply { addView(body) })
        .setNegativeButton("나중에", null).create()
    listOf(appLabel to onApp, pcLabel to onPc).forEach { (label, action) ->
        body.addView(
            MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = label
                textSize = 16f
                isAllCaps = false
                maxLines = 3
                minHeight = dp(56)
                cornerRadius = dp(12)
                strokeColor = ColorStateList.valueOf(colors.getColor(R.attr.routineOutline))
                setTextColor(colors.getColor(R.attr.routineText))
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setOnClickListener { dialog.dismiss(); action() }
            },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
        )
    }
    dialog.show()
}
