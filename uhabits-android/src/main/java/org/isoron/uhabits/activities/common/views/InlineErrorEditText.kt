/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.widget.doAfterTextChanged

/** Keeps validation below its field instead of a focus-dependent popup over the next field. */
class InlineErrorEditText @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : AppCompatEditText(context, attrs) {
    private var validation: CharSequence? = null
    val errorLabel = TextView(context).apply {
        textSize = 13f
        val color = android.util.TypedValue()
        context.theme.resolveAttribute(com.google.android.material.R.attr.colorError, color, true)
        setTextColor(color.data)
        visibility = View.GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setPadding(0, (4 * resources.displayMetrics.density).toInt(), 0, (8 * resources.displayMetrics.density).toInt())
    }
    init { doAfterTextChanged { error = null } }
    override fun getError(): CharSequence? = validation
    override fun setError(error: CharSequence?, icon: Drawable?) {
        val wasInvalid = !validation.isNullOrEmpty()
        validation = error
        errorLabel.text = error
        errorLabel.visibility = if (error.isNullOrEmpty()) View.GONE else View.VISIBLE
        androidx.core.view.ViewCompat.setStateDescription(this, error)
        if (!error.isNullOrEmpty()) errorLabel.post {
            if (hasFocus()) errorLabel.requestRectangleOnScreen(android.graphics.Rect(0, 0, errorLabel.width, errorLabel.height), false)
        } else if (wasInvalid) post {
            if (hasFocus()) requestRectangleOnScreen(android.graphics.Rect(0, 0, width, height), false)
        }
    }
}
