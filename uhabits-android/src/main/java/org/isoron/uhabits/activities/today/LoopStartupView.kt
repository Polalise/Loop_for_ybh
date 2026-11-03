/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA

/**
 * User-approved continuous-loop identity: blue symbol, navy wordmark, cool white surface.
 * The first record load owns visibility; animation never adds a minimum startup delay.
 * Native system splash and this in-content loading state share the same vector silhouette.
 * Insets, scalable text and disabled system animations are honored.
 */
class LoopStartupView(context: Context) : FrameLayout(context) {
    private val loading = TextView(context)
    private val revealLoading = Runnable { loading.visibility = View.VISIBLE }
    private val mark: ImageView

    init {
        id = R.id.loop_startup
        setBackgroundColor(ContextCompat.getColor(context, R.color.loop_startup_background))
        isClickable = true
        isFocusable = true
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val group = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(32), dp(24), dp(96))
        }
        mark = ImageView(context).apply {
            setImageResource(R.drawable.ic_loop_symbol)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        group.addView(mark, LinearLayout.LayoutParams(dp(144), dp(86)))
        group.addView(label(R.string.loop_startup_name, 34f, R.color.loop_startup_text).apply {
            LoopA.text(this, 700)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        group.addView(label(R.string.loop_startup_tagline, 14f, R.color.loop_startup_muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        addView(ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(group, FrameLayout.LayoutParams(-1, -1))
        }, LayoutParams(-1, -1))
        loading.apply {
            setText(R.string.loop_startup_loading)
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.loop_startup_muted))
            setPadding(dp(24), dp(12), dp(24), dp(24))
            visibility = View.INVISIBLE
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        }
        LoopA.text(loading)
        addView(loading, LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
        postDelayed(revealLoading, 700)
        if (ValueAnimator.areAnimatorsEnabled()) {
            mark.alpha = 0.45f
            mark.animate().alpha(1f).setDuration(420).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    fun dismiss(onDismissed: () -> Unit) {
        removeCallbacks(revealLoading)
        if (!ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow) {
            onDismissed()
        } else {
            animate().alpha(0f).setDuration(140).withEndAction(onDismissed).start()
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(revealLoading)
        mark.animate().cancel()
        animate().cancel()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    private fun label(text: Int, size: Float, color: Int) = TextView(context).apply {
        setText(text)
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(ContextCompat.getColor(context, color))
        includeFontPadding = false
        LoopA.text(this)
    }
}
