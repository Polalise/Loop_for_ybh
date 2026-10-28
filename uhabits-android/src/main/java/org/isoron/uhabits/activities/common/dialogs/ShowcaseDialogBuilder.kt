/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.StyledResources

/** Native AlertDialog selection/callback/state semantics with the shared Showcase visual system. */
class ShowcaseDialogBuilder(context: Context) : MaterialAlertDialogBuilder(context, R.style.ShowcasePopupTheme) {
    override fun create(): AlertDialog = super.create().also { dialog ->
        dialog.setOnShowListener { ShowcasePopups.styleDialog(dialog) }
    }
}

object ShowcasePopups {
    private fun dp(context: Context, value: Int) = (context.resources.displayMetrics.density * value).toInt()

    @JvmStatic fun styleWindow(dialog: Dialog) {
        val sr = StyledResources(dialog.context)
        dialog.window?.apply {
            setBackgroundDrawable(GradientDrawable().apply {
                setColor(sr.getColor(R.attr.routineSurface)); cornerRadius = dp(dialog.context, 20).toFloat()
            })
            setDimAmount(.42f)
        }
    }

    @JvmStatic fun styleDialog(dialog: AlertDialog) {
        styleWindow(dialog)
        val context = dialog.context
        val sr = StyledResources(context)
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach { which ->
            dialog.getButton(which)?.let { styleButton(it, which == AlertDialog.BUTTON_POSITIVE, sr) }
        }
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            textSize = 15f; setTextColor(sr.getColor(R.attr.routineMuted)); setLineSpacing(dp(context, 3).toFloat(), 1f)
        }
        dialog.listView?.let { list ->
            list.divider = android.graphics.drawable.ColorDrawable(sr.getColor(R.attr.routineOutline))
            list.dividerHeight = dp(context, 1)
            list.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
            list.clipToPadding = false
            list.setSelector(R.drawable.bg_popup_choice)
            fun styleRows() {
                for (index in 0 until list.childCount) {
                    val row = list.getChildAt(index)
                    val content = (row as? TextView)?.text?.toString() ?: "row"
                    if (row.getTag(R.id.popup_choice_styled) == content) continue
                    row.setTag(R.id.popup_choice_styled, content)
                    row.minimumHeight = dp(context, 56)
                    (row as? TextView)?.apply {
                        textSize = 16f; setTextColor(sr.getColor(R.attr.routineText))
                        setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
                        if (this is CheckedTextView) checkMarkTintList = ColorStateList.valueOf(sr.getColor(R.attr.routinePrimary))
                        val icon = when (text.toString()) {
                            "사진 촬영" -> R.drawable.ic_popup_camera
                            "앨범에서 선택" -> R.drawable.ic_popup_gallery
                            else -> 0
                        }
                        if (icon != 0) {
                            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
                            compoundDrawablePadding = dp(context, 16)
                            compoundDrawableTintList = ColorStateList.valueOf(sr.getColor(R.attr.routinePrimary))
                        }
                    }
                }
            }
            list.viewTreeObserver.addOnGlobalLayoutListener { styleRows() }
            styleRows()
        }
    }

    private fun styleButton(button: Button, primary: Boolean, sr: StyledResources) {
        val context = button.context
        button.isAllCaps = false; button.textSize = 15f; button.letterSpacing = 0f
        button.minHeight = dp(context, 52); button.minimumHeight = dp(context, 52)
        button.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
        val destructive = primary && button.text.toString().let { it.contains("삭제") || it.equals("Delete", true) }
        val fill = sr.getColor(if (destructive) R.attr.routineError else if (primary) R.attr.routinePrimary else R.attr.routineCompleted)
        if (button is MaterialButton) {
            button.cornerRadius = dp(context, 12)
            button.backgroundTintList = ColorStateList.valueOf(fill)
            button.insetTop = dp(context, 4); button.insetBottom = dp(context, 4)
        } else {
            // Platform picker buttons otherwise keep the framework's white background tint.
            button.backgroundTintList = ColorStateList.valueOf(fill)
            (button as? androidx.appcompat.widget.AppCompatButton)?.supportBackgroundTintList = ColorStateList.valueOf(fill)
            button.background = GradientDrawable().apply { setColor(fill); cornerRadius = dp(context, 12).toFloat() }
            button.layoutParams = button.layoutParams.apply { height = dp(context, 52) }
        }
        button.setTextColor(sr.getColor(if (primary) R.attr.routineOnPrimary else R.attr.routineText))
    }

    fun nativePickerContext(context: Context): Context = ContextThemeWrapper(context, R.style.ShowcaseNativePicker)

    fun styleNativePicker(dialog: android.app.AlertDialog) {
        styleWindow(dialog)
        val sr = StyledResources(dialog.context)
        listOf(android.app.AlertDialog.BUTTON_POSITIVE, android.app.AlertDialog.BUTTON_NEGATIVE).forEach { which ->
            dialog.getButton(which)?.let {
                // Platform calendars retain their own button renderer. Keep an explicit
                // readable text action rather than a white foreground on that renderer.
                it.isAllCaps = false
                it.textSize = 15f
                it.setTextColor(sr.getColor(R.attr.routinePrimary))
                it.minimumHeight = dp(dialog.context, 52)
                it.layoutParams = it.layoutParams.apply { height = dp(dialog.context, 52) }
            }
        }
    }

    @JvmStatic fun styleTimePicker(root: View, context: Context) {
        val sr = StyledResources(context)
        root.background = GradientDrawable().apply {
            setColor(sr.getColor(R.attr.routineSurface)); cornerRadius = dp(context, 20).toFloat()
        }
        root.clipToOutline = true
        root.findViewById<View>(R.id.time_display_background)?.setBackgroundColor(sr.getColor(R.attr.routineSurface))
        (root.findViewById<View>(R.id.done_button) as? Button)?.let { styleButton(it, true, sr) }
        (root.findViewById<View>(R.id.clear_button) as? Button)?.let { styleButton(it, false, sr) }
    }
}
