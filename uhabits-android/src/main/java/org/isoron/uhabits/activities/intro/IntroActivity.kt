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

import android.os.Bundle
import android.graphics.Typeface
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher

/** Current product identity, native scalable content, and a skip on every page. */
class IntroActivity : AppCompatActivity() {
    private var page = 0
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = android.util.TypedValue().also { theme.resolveAttribute(attr, it, true) }.data
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        val dark = androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground)) < 0.5
        theme.applyStyle(if (dark) R.style.ShowcaseHomeDark else R.style.ShowcaseHomeLight, true)
        page = savedInstanceState?.getInt("intro_page", 0)?.coerceIn(0, 2) ?: 0
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (page > 0) { page--; render() } else finish() }
        })
        render()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("intro_page", page); super.onSaveInstanceState(outState)
    }
    private fun render() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(color(R.attr.routineBackground)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom); insets
        }
        window.statusBarColor = color(R.attr.routineBackground); window.navigationBarColor = window.statusBarColor
        val light = androidx.core.graphics.ColorUtils.calculateLuminance(window.statusBarColor) > 0.5
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
        fun label(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = value; textSize = size; setTextColor(color(R.attr.routineText))
            setLineSpacing(dp(5).toFloat(), 1f)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
        fun button(value: String, primary: Boolean = false, run: () -> Unit) = MaterialButton(this).apply {
            text = value; textSize = 16f; isAllCaps = false; minHeight = dp(52); cornerRadius = dp(12)
            backgroundTintList = ColorStateList.valueOf(color(if (primary) R.attr.routinePrimary else R.attr.routineSurface))
            setTextColor(color(if (primary) R.attr.routineOnPrimary else R.attr.routineText)); setOnClickListener { run() }
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(24), dp(8), dp(24), 0) }
        top.addView(label("Loop", 24f, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(button("건너뛰기") { finish() })
        root.addView(top)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(28), dp(28), dp(28), dp(28)) }
        content.addView(ImageView(this).apply {
            setImageResource(listOf(R.drawable.ic_loop_symbol, R.drawable.bg_showcase_workout, R.drawable.ic_showcase_project)[page])
            scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-1, dp(160)).apply { bottomMargin = dp(28) })
        content.addView(label(listOf("작은 루틴부터 시작해요", "선택한 날짜에 기록해요", "쌓인 기록을 돌아봐요")[page], 28f, true).apply { ViewCompat.setAccessibilityHeading(this, true) })
        content.addView(label(listOf(
            "운동·생활·프로젝트를 나에게 맞게 정리하고, 홈에서 바로 체크해 보세요.",
            "날짜를 선택해 완료·건너뜀·수치와 메모를 남겨요. 이전 날짜의 기록도 다시 확인할 수 있어요.",
            "주간·월간 리포트에서 기록을 확인하고, 연결한 PC와 변경 내용을 합칠 수 있어요."
        )[page], 16f).apply { setPadding(0, dp(16), 0, 0) })
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        val footer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), dp(16)) }
        footer.addView(label("${page + 1} / 3", 14f).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(12)) })
        footer.addView(button(if (page == 2) "시작하기" else "다음", true) { if (page == 2) finish() else { page++; render() } }, LinearLayout.LayoutParams(-1, -2))
        if (page > 0) footer.addView(button("이전") { page--; render() }, LinearLayout.LayoutParams(-1, -2))
        root.addView(footer); setContentView(root)
    }
}
