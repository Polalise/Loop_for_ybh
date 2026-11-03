/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.activities.intro

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.activities.today.RoutineIcon

/** The existing three onboarding messages, presented in the approved A composition. */
class IntroActivity : AppCompatActivity(), org.isoron.uhabits.activities.common.views.LoopMotionPeer {
    private var step = 0
    private lateinit var stage: android.widget.FrameLayout
    private val titles = intArrayOf(R.string.intro_title_1, R.string.intro_title_2, R.string.intro_title_4)
    private val descriptions = intArrayOf(R.string.intro_description_1, R.string.intro_description_2, R.string.intro_description_4)
    private fun dp(value: Int) = LoopA.dp(this, value)
    private fun color(attr: Int): Int = android.util.TypedValue().also { theme.resolveAttribute(attr, it, true) }.data
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun label(value: String, size: Float, weight: Int = 400, muted: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; LoopA.text(this, weight); gravity = Gravity.CENTER
        setTextColor(color(if (muted) R.attr.routineMuted else R.attr.routineText))
        setLineSpacing(0f, 1.3f)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidThemeSwitcher(this, (application as HabitsApplication).component.preferences).apply()
        val dark = ColorUtils.calculateLuminance(color(R.attr.routineBackground)) < .5
        theme.applyStyle(if (dark) R.style.ShowcaseHomeDark else R.style.ShowcaseHomeLight, true)
        step = savedInstanceState?.getInt("intro-step", 0)?.coerceIn(0, 2) ?: 0
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = previous()
        })
        stage = android.widget.FrameLayout(this)
        setContentView(stage)
        render()
    }
    private fun previous() { if (step > 0) { step--; render() } else finish() }
    private fun render() {
        val root = column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        window.statusBarColor = color(R.attr.routineBackground); window.navigationBarColor = color(R.attr.routineBackground)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = ColorUtils.calculateLuminance(color(R.attr.routineBackground)) > .5
            isAppearanceLightNavigationBars = isAppearanceLightStatusBars
        }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0)
            addView(RoutineIcon(this@IntroActivity, "back").apply {
                contentDescription = getString(R.string.loop_a_intro_back); isClickable = true; isFocusable = true
                setOnClickListener { previous() }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(label("Loop", 18f, 600), LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.view.View(this@IntroActivity), LinearLayout.LayoutParams(dp(48), dp(48)))
        }, LinearLayout.LayoutParams(-1, dp(56)))
        val body = column().apply { setPadding(dp(24), dp(12), dp(24), dp(32)) }
        body.addView(ImageView(this).apply {
            setImageResource(if (step == 1) R.drawable.ic_showcase_goal else R.drawable.ic_showcase_lifestyle)
            scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-1, dp(200)).apply { topMargin = dp(30); bottomMargin = dp(30) })
        body.addView(label(getString(titles[step]), 27f, 700).apply { ViewCompat.setAccessibilityHeading(this, true) })
        // Short descriptions were inadvertently absent in the web extraction; retain all incumbent onboarding copy.
        body.addView(label(getString(descriptions[step]), 14f, muted = true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        body.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER; contentDescription = "${step + 1} / 3"
            repeat(3) { index -> addView(android.view.View(this@IntroActivity).apply {
                background = LoopA.shape(context, if (index == step) color(R.attr.routinePrimary) else color(R.attr.routineOutline), 3)
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginStart = dp(4); marginEnd = dp(4) }) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(36) })
        root.addView(ScrollView(this).apply { addView(body); isFillViewport = true }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(column().apply {
            setPadding(dp(24), dp(12), dp(24), dp(12))
            addView(MaterialButton(this@IntroActivity).apply {
                text = getString(if (step == 2) R.string.loop_a_intro_start else R.string.loop_a_intro_next)
                textSize = 15f; LoopA.text(this, 600); isAllCaps = false; minHeight = dp(50)
                insetTop = 0; insetBottom = 0; cornerRadius = dp(12); elevation = 0f; stateListAnimator = null
                setTextColor(color(R.attr.routineOnPrimary)); backgroundTintList = ColorStateList.valueOf(color(R.attr.routinePrimary))
                setOnClickListener { if (step == 2) finish() else { step++; render() } }
            }, LinearLayout.LayoutParams(-1, -2))
        })
        org.isoron.uhabits.activities.common.views.LoopMotion.contentChanged(stage, step, 0, 260L)
        stage.removeAllViews()
        stage.addView(root, android.widget.FrameLayout.LayoutParams(-1, -1))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        root.post {
            ViewCompat.requestApplyInsets(root)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = ColorUtils.calculateLuminance(color(R.attr.routineBackground)) > .5
                isAppearanceLightNavigationBars = isAppearanceLightStatusBars
            }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putInt("intro-step", step); super.onSaveInstanceState(outState) }
}
