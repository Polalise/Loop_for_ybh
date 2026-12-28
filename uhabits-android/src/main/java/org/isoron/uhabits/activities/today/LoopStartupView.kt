/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.os.Build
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
import androidx.core.view.doOnPreDraw
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA

// TodayActivity entries run on the main thread. A restored home also consumes the process entry.
internal class StartupSession {
    enum class Entry { INTRO, LOADING, HOME }
    private var entered = false

    fun enter(launcher: Boolean, restored: Boolean, firstRun: Boolean): Entry {
        val initial = !entered
        entered = true
        return when {
            restored || !launcher -> Entry.HOME
            firstRun -> Entry.INTRO
            initial -> Entry.LOADING
            else -> Entry.HOME
        }
    }
}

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
    private val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var drawn = false
    private var dismissing = false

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
            setOnClickListener { this@LoopStartupView.performClick() }
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(dp(24), dp(32), dp(24), dp(96))
        }
        mark = ImageView(context).apply {
            setImageResource(R.drawable.ic_loop_symbol)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        group.addView(mark, LinearLayout.LayoutParams(dp(144), dp(86)))
        words.addView(label(R.string.loop_startup_name, 34f, R.color.loop_startup_text).apply {
            LoopA.text(this, 700)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        words.addView(label(R.string.loop_startup_tagline, 14f, R.color.loop_startup_muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        group.addView(words, LinearLayout.LayoutParams(-1, -2))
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
        doOnPreDraw {
            drawn = true
            if (Build.VERSION.SDK_INT < 31) alignWithSplash(null)
        }
    }

    // Continue from the centered launch drawable on older systems, or the OS icon when supplied.
    internal fun alignWithSplash(icon: View?) {
        if (dismissing || !ValueAnimator.areAnimatorsEnabled()) return
        // The system icon is removed as soon as the splash exit callback returns.
        val source = icon?.takeIf { it.width > 0 && it.height > 0 }?.let {
            val position = IntArray(2)
            it.getLocationOnScreen(position)
            Rect(position[0], position[1], position[0] + it.width, position[1] + it.height)
        }
        if (drawn) animateMark(source) else doOnPreDraw { animateMark(source) }
    }

    private fun animateMark(source: Rect?) {
        if (dismissing || !ValueAnimator.areAnimatorsEnabled()) return
        val bounds = Rect()
        mark.getDrawingRect(bounds)
        offsetDescendantRectToMyCoords(mark, bounds)
        if (source != null) {
            val position = IntArray(2)
            getLocationOnScreen(position)
            source.offset(-position[0], -position[1])
        }
        mark.translationX = (source?.exactCenterX() ?: width / 2f) - bounds.exactCenterX()
        mark.translationY = (source?.exactCenterY() ?: height / 2f) - bounds.exactCenterY()
        val iconWidth = source?.width() ?: dp(288)
        mark.scaleX = iconWidth * (160f / 288f) / mark.width.coerceAtLeast(1)
        mark.scaleY = mark.scaleX
        mark.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(420).setInterpolator(DecelerateInterpolator()).start()
        words.alpha = 0f
        words.animate().alpha(1f).setDuration(420).setInterpolator(DecelerateInterpolator()).start()
    }

    fun dismiss(immediate: Boolean = false, onDismissed: () -> Unit) {
        if (dismissing && !immediate) return
        dismissing = true
        removeCallbacks(revealLoading)
        if (immediate || !drawn || !ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow) {
            animate().cancel()
            onDismissed()
        } else {
            animate().alpha(0f).setDuration(140).withEndAction(onDismissed).start()
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(revealLoading)
        words.animate().cancel()
        mark.animate().cancel()
        mark.translationX = 0f
        mark.translationY = 0f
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
