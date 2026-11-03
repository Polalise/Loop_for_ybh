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
internal class InteractionUi(host: Context, private val aFullscreen: Boolean = false, private val aWorkout: Boolean = false) {
    private fun resolve(context: Context, attr: Int): Int = android.util.TypedValue().also {
        context.theme.resolveAttribute(attr, it, true)
    }.data
    val dark = ColorUtils.calculateLuminance(resolve(host, R.attr.routineBackground)) < 0.5
    val context = ContextThemeWrapper(host, when {
        aFullscreen && aWorkout && dark -> R.style.LoopAWorkoutInteractionDark
        aFullscreen && aWorkout -> R.style.LoopAWorkoutInteractionLight
        aFullscreen && dark -> R.style.LoopAInteractionDark
        aFullscreen -> R.style.LoopAInteractionLight
        dark -> R.style.LoopInteractionDark
        else -> R.style.LoopInteractionLight
    })
    fun color(attr: Int) = resolve(context, attr)
    fun dp(value: Int) = (context.resources.displayMetrics.density * value).toInt()
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun text(label: String, size: Float = 16f, bold: Boolean = false, muted: Boolean = false) = TextView(context).apply {
        text = label; textSize = size; includeFontPadding = false
        setTextColor(color(if (muted) R.attr.loopInteractionMuted else R.attr.loopInteractionText))
        org.isoron.uhabits.activities.common.views.LoopA.text(this, if (bold) 600 else 400)
        if (bold && size >= 20f) org.isoron.uhabits.activities.common.views.LoopA.role(this, org.isoron.uhabits.activities.common.views.LoopA.TypeRole.SHEET_TITLE)
        if (!aFullscreen) org.isoron.uhabits.activities.common.views.LoopA.lineHeight(this, if (size >= 20f) 1.4f else 1.65f)
    }
    fun button(label: String, primary: Boolean = false, action: () -> Unit) = AppCompatButton(context).apply {
        text = label; textSize = 15f; isAllCaps = false
        org.isoron.uhabits.activities.common.views.LoopA.text(this, 600)
        minHeight = dp(50); minimumHeight = dp(50); minimumWidth = dp(48)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        stateListAnimator = null
        backgroundTintList = null
        if (primary) setBackgroundResource(R.drawable.bg_li_button_primary)
        else background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, android.graphics.Color.TRANSPARENT, 12)
        setTextColor(context.getColorStateList(if (primary) R.color.li_primary_text else R.color.li_secondary_text))
        if (aFullscreen) {
            textSize = 15f; minHeight = dp(50); minimumHeight = dp(50)
            if (!primary) setTextColor(color(R.attr.loopInteractionMuted))
            org.isoron.uhabits.activities.common.views.LoopA.text(this, 600)
            background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, if (primary) color(R.attr.loopInteractionPrimary) else android.graphics.Color.TRANSPARENT, 12)
        }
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
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                view.removeOnAttachStateChangeListener(this)
                val row = view.parent as? LinearLayout ?: return
                (row.layoutParams as? ViewGroup.MarginLayoutParams)?.let { it.marginEnd = -dp(12); row.layoutParams = it }
                (row.parent as? ViewGroup)?.clipToPadding = false
            }
            override fun onViewDetachedFromWindow(view: View) = Unit
        })
    }
    fun failurePanel(title: String, message: String): LinearLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setBackgroundResource(R.drawable.bg_li_error_panel)
        background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, color(R.attr.loopInteractionErrorContainer), 10)
        addView(column().apply {
            addView(text(title, 13f, true).apply { org.isoron.uhabits.activities.common.views.LoopA.lineHeight(this, 1.6f); setTextColor(color(R.attr.loopInteractionOnErrorContainer)) })
            addView(text(message, 13f).apply {
                org.isoron.uhabits.activities.common.views.LoopA.lineHeight(this, 1.6f)
                setTextColor(color(R.attr.loopInteractionOnErrorContainer))
                setPadding(0, dp(6), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
    }

    /** A modal sheet above the real IME, with the host screen visible behind it. */
    fun sheet(activity: AppCompatActivity, body: LinearLayout): AppCompatDialog {
        val dialog = AppCompatDialog(context, R.style.ShowcaseFullScreen)
        body.setPadding(dp(24), 0, dp(24), dp(20))
        body.addView(View(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; background = org.isoron.uhabits.activities.common.views.LoopA.shape(context, if (dark) 0xFF75839B.toInt() else 0xFFCAD2DF.toInt(), 3) }, 0, LinearLayout.LayoutParams(dp(32), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10); bottomMargin = dp(10) })
        org.isoron.uhabits.activities.common.views.LoopA.typography(body)
        val root = object : org.isoron.uhabits.activities.common.views.LoopMotionScrimLayout(context, if (dark) 0x99000000.toInt() else 0x66172135) {
            override fun onMeasure(widthSpec: Int, heightSpec: Int) {
                super.onMeasure(widthSpec, heightSpec)
                val available = (measuredHeight - paddingTop - paddingBottom).coerceAtLeast(0)
                body.measure(View.MeasureSpec.makeMeasureSpec((measuredWidth - paddingLeft - paddingRight).coerceAtLeast(0), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(minOf(available, dp(730)), View.MeasureSpec.AT_MOST))
            }
        }
        root.addView(body, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        body.setBackgroundResource(R.drawable.bg_li_sheet)
        body.isClickable = true
        root.isClickable = true
        dialog.setCanceledOnTouchOutside(false)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0f)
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
        org.isoron.uhabits.activities.common.views.LoopMotionSheets.install(body, root, dialog.window) { dialog.onBackPressed() }
        return dialog
    }
}
