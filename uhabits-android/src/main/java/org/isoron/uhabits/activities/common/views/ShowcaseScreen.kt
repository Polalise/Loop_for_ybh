/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.sres

/** Scoped chrome for the record library, editors and statistics; no data semantics. */
object ShowcaseScreen {
    fun dp(context: Context, value: Int) = (context.resources.displayMetrics.density * value).toInt()
    fun shape(context: Context, attr: Int, radius: Int = 20) = GradientDrawable().apply {
        setColor(org.isoron.uhabits.utils.StyledResources(context).getColor(attr)); cornerRadius = dp(context, radius).toFloat()
    }
    fun toolbar(toolbar: Toolbar) {
        toolbar.setBackgroundColor(toolbar.sres.getColor(R.attr.routineBackground))
        toolbar.setTitleTextColor(toolbar.sres.getColor(R.attr.routineText))
        toolbar.setSubtitleTextColor(toolbar.sres.getColor(R.attr.routineMuted))
        toolbar.navigationIcon?.setTint(toolbar.sres.getColor(R.attr.routineText))
        toolbar.overflowIcon?.setTint(toolbar.sres.getColor(R.attr.routineText))
        toolbar.elevation = 0f
    }
    fun text(context: Context, value: String, size: Float = 16f, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = size; includeFontPadding = false
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
    }
    fun intro(context: Context, title: String, description: String): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(context, 16), dp(context, 14), dp(context, 12), dp(context, 14))
        background = shape(context, R.attr.routineCompleted)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(context, title, 20f).apply { setTypeface(typeface, Typeface.BOLD); ViewCompat.setAccessibilityHeading(this, true) })
            addView(text(context, description, 13f, true).apply { setPadding(0, dp(context, 8), 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ill_showcase_records); scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)))
    }
}
