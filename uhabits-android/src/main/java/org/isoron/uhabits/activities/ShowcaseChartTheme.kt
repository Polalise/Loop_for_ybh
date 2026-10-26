/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities

import org.isoron.platform.gui.Color
import org.isoron.uhabits.core.ui.views.DarkTheme
import org.isoron.uhabits.core.ui.views.LightTheme

/** Native chart chrome shares Showcase colors; habit palette indices and calculations stay intact. */
internal class ShowcaseLightTheme : LightTheme() {
    override val appBackgroundColor = Color(0xF7F9FD)
    override val cardBackgroundColor = Color(0xFFFFFF)
    override val headerBackgroundColor = Color(0xF7F9FD)
    override val headerBorderColor = Color(0xD9E1EF)
    override val headerTextColor = Color(0x60708A)
    override val highContrastTextColor = Color(0x17264A)
    override val lowContrastTextColor = Color(0x75839B)
    override val mediumContrastTextColor = Color(0x60708A)
    override val statusBarBackgroundColor = Color(0xF7F9FD)
    override val toolbarBackgroundColor = Color(0xF7F9FD)
    override val toolbarColor = Color(0x17264A)
}

internal open class ShowcaseDarkTheme : DarkTheme() {
    override val appBackgroundColor = Color(0x121824)
    override val cardBackgroundColor = Color(0x1C2535)
    override val headerBackgroundColor = Color(0x121824)
    override val headerBorderColor = Color(0x4E607C)
    override val headerTextColor = Color(0xB0BED4)
    override val highContrastTextColor = Color(0xEDF2FF)
    override val lowContrastTextColor = Color(0x94A4BF)
    override val mediumContrastTextColor = Color(0xB0BED4)
    override val statusBarBackgroundColor = Color(0x121824)
    override val toolbarBackgroundColor = Color(0x121824)
    override val toolbarColor = Color(0xEDF2FF)
}

internal class ShowcaseBlackTheme : ShowcaseDarkTheme() {
    override val appBackgroundColor = Color(0x000000)
    override val cardBackgroundColor = Color(0x000000)
}
