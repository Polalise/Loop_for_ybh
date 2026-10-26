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

package org.isoron.uhabits.activities

import android.app.Activity
import android.content.Context
import android.content.res.Configuration.UI_MODE_NIGHT_MASK
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.os.Build.VERSION.SDK_INT
import org.isoron.uhabits.R
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.core.ui.views.Theme
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.inject.ActivityScope

@ActivityScope
class AndroidThemeSwitcher
constructor(
    @ActivityContext val context: Context,
    preferences: Preferences
) : ThemeSwitcher(preferences) {

    override var currentTheme: Theme = ShowcaseLightTheme()

    override fun getSystemTheme(): Int {
        if (SDK_INT < 29) return THEME_LIGHT
        val uiMode = context.resources.configuration.uiMode
        return if ((uiMode and UI_MODE_NIGHT_MASK) == UI_MODE_NIGHT_YES) {
            THEME_DARK
        } else {
            THEME_LIGHT
        }
    }

    override fun applyDarkTheme() {
        currentTheme = ShowcaseDarkTheme()
        context.setTheme(R.style.AppBaseThemeDark)
        context.theme.applyStyle(R.style.ShowcaseLegacyDark, true)
        applySystemBars()
    }

    override fun applyLightTheme() {
        currentTheme = ShowcaseLightTheme()
        context.setTheme(R.style.AppBaseTheme)
        context.theme.applyStyle(R.style.ShowcaseLegacyLight, true)
        applySystemBars()
    }

    override fun applyPureBlackTheme() {
        currentTheme = ShowcaseBlackTheme()
        context.setTheme(R.style.AppBaseThemeDark_PureBlack)
        context.theme.applyStyle(R.style.ShowcaseLegacyBlack, true)
        applySystemBars()
    }

    private fun applySystemBars() {
        val activity = context as? Activity ?: return
        val resources = org.isoron.uhabits.utils.StyledResources(context)
        val background = resources.getColor(R.attr.routineBackground)
        activity.window.statusBarColor = background
        activity.window.navigationBarColor = background
        androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            val light = androidx.core.graphics.ColorUtils.calculateLuminance(background) > 0.5
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    fun applyDialog() {
        context.setTheme(if (isNightMode) R.style.BaseDialogDark else R.style.BaseDialog)
        context.theme.applyStyle(if (isNightMode) R.style.ShowcaseLegacyDark else R.style.ShowcaseLegacyLight, true)
        applySystemBars()
    }
}
