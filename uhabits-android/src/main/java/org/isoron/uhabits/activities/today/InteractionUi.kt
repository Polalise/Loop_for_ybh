/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialog
import androidx.appcompat.widget.AppCompatButton
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.isoron.uhabits.R

/** Shared, scoped interaction surfaces. The host's dashboard/theme is not replaced. */
internal class InteractionUi(host: Context) {
    private fun resolve(context: Context, attr: Int): Int = android.util.TypedValue().also {
        context.theme.resolveAttribute(attr, it, true)
    }.data
    val dark = ColorUtils.calculateLuminance(resolve(host, R.attr.routineBackground)) < 0.5
    val context = ContextThemeWrapper(host, if (dark) R.style.LoopInteractionDark else R.style.LoopInteractionLight)
    fun color(attr: Int) = resolve(context, attr)
    fun dp(value: Int) = (context.resources.displayMetrics.density * value).toInt()
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun text(label: String, size: Float = 16f, bold: Boolean = false, muted: Boolean = false) = TextView(context).apply {
        text = label; textSize = size; includeFontPadding = false
        setTextColor(color(if (muted) R.attr.loopInteractionMuted else R.attr.loopInteractionText))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    fun button(label: String, primary: Boolean = false, action: () -> Unit) = AppCompatButton(context).apply {
        text = label; textSize = 16f; isAllCaps = false
        minHeight = dp(52); minimumHeight = dp(52); minimumWidth = dp(48)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        stateListAnimator = null
        backgroundTintList = null
        setBackgroundResource(if (primary) R.drawable.bg_li_button_primary else R.drawable.bg_li_button_secondary)
        setTextColor(context.getColorStateList(if (primary) R.color.li_primary_text else R.color.li_secondary_text))
        setOnClickListener { action() }
    }
    fun close(label: String, action: () -> Unit) = ImageView(context).apply {
        setImageResource(R.drawable.ic_li_close)
        contentDescription = label; isFocusable = true; isClickable = true
        setPadding(dp(12), dp(12), dp(12), dp(12))
        val selectable = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, selectable, true)
        setBackgroundResource(selectable.resourceId)
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }
    fun failurePanel(title: String, message: String): LinearLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        setBackgroundResource(R.drawable.bg_li_error_panel)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.badge_li_error)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        addView(column().apply {
            addView(text(title, 16f, true).apply { setTextColor(color(R.attr.loopInteractionOnErrorContainer)) })
            addView(text(message, 14f).apply {
                setTextColor(color(R.attr.loopInteractionOnErrorContainer))
                setPadding(0, dp(6), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
    }

    /** A modal sheet above the real IME, with the host screen visible behind it. */
    fun sheet(activity: AppCompatActivity, body: LinearLayout): AppCompatDialog {
        val dialog = AppCompatDialog(context, R.style.InteractionFullScreen)
        val root = FrameLayout(context)
        root.addView(body, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        body.setBackgroundResource(R.drawable.bg_li_sheet)
        body.isClickable = true
        root.isClickable = true
        dialog.setCanceledOnTouchOutside(false)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.42f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.setOnShowListener {
            dialog.window?.let { window ->
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = color(R.attr.loopInteractionSurface)
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
                }
                ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
                    val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                    view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                    insets
                }
                ViewCompat.requestApplyInsets(root)
            }
        }
        return dialog
    }
}
