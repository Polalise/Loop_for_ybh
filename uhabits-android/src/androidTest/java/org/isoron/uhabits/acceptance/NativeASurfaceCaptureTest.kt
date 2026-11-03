/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.about.AboutActivity
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.automation.EditSettingActivity
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Presentation capture/metrics harness with temporary automation fixtures. Disposable AVD only. */
class NativeASurfaceCaptureTest {
    @Test fun captureDestinationProfiles() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        val app = ApplicationProvider.getApplicationContext<HabitsApplication>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val device = UiDevice.getInstance(instrumentation)
        val theme = args.getString("captureTheme", "light")!!
        val scale = args.getString("captureScale", "1.0")!!.toFloat()
        val previousTheme = app.component.preferences.theme
        val previousBlack = app.component.preferences.isPureBlackEnabled
        val previousScale = device.executeShellCommand("settings get system font_scale").trim().toFloatOrNull() ?: 1f
        val directory = File(app.getExternalFilesDir(null), "a-presentation/$theme-$scale").apply { mkdirs() }
        fun metrics(activity: Activity): JSONObject {
            val values = JSONArray()
            fun visit(view: View) {
                val xy = IntArray(2); view.getLocationOnScreen(xy)
                val row = JSONObject().put("class", view.javaClass.name).put("id", if (view.id > 0) runCatching { view.resources.getResourceEntryName(view.id) }.getOrDefault("") else "")
                    .put("bounds", JSONArray(listOf(xy[0], xy[1], xy[0] + view.width, xy[1] + view.height)))
                    .put("padding", JSONArray(listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)))
                    .put("minimumHeight", view.minimumHeight).put("elevation", view.elevation).put("translationZ", view.translationZ)
                if (view is TextView) {
                    val fm = view.paint.fontMetrics
                    row.put("text", view.text.toString()).put("textSizePx", view.textSize).put("lineHeight", view.lineHeight)
                        .put("fontSpacing", view.paint.fontSpacing).put("fontAscent", fm.ascent).put("fontDescent", fm.descent)
                        .put("minLines", view.minLines).put("minHeight", view.minHeight).put("compoundPaddingTop", view.compoundPaddingTop).put("compoundPaddingBottom", view.compoundPaddingBottom)
                        .put("fontWeight", view.typeface?.weight).put("includeFontPadding", view.includeFontPadding)
                }
                values.put(row)
                if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            visit(activity.window.decorView)
            val dm = activity.resources.displayMetrics
            return JSONObject().put("density", dm.density).put("scaledDensity", dm.scaledDensity).put("fontScale", activity.resources.configuration.fontScale).put("views", values)
        }
        fun capture(activity: Activity, name: String) {
            device.waitForIdle(); SystemClock.sleep(700)
            assertTrue(device.takeScreenshot(File(directory, "$name.png")))
            device.dumpWindowHierarchy(File(directory, "$name.xml"))
            instrumentation.runOnMainSync { File(directory, "$name.metrics.json").writeText(metrics(activity).toString(2)) }
        }
        fun launch(intent: Intent, name: String, pages: Int = 0) {
            if (args.getString("captureOnly")?.let { !name.startsWith(it) } == true) return
            val activity = instrumentation.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            try {
                capture(activity, name)
                repeat(pages) { index ->
                    device.swipe(390, 1250, 390, 500, 35)
                    capture(activity, "$name-scroll-${index + 1}")
                }
            } finally { instrumentation.runOnMainSync { activity.finish() } }
        }
        try {
            app.component.preferences.theme = if (theme == "light") ThemeSwitcher.THEME_LIGHT else ThemeSwitcher.THEME_DARK
            app.component.preferences.isPureBlackEnabled = theme == "black"
            device.executeShellCommand("settings put system font_scale $scale"); device.waitForIdle(); SystemClock.sleep(500)
            launch(app.component.intentFactory.startEditActivity(app, HabitType.YES_NO.value), "boolean-form", 1)
            launch(Intent(app, SettingsActivity::class.java), "settings", 2)
            launch(Intent(app, PcConnectionActivity::class.java), "pc")
            launch(Intent(app, AboutActivity::class.java), "about", 1)
            val fixtures = listOf(
                app.component.modelFactory.buildHabit().apply { name = "월 · 상체 A" },
                app.component.modelFactory.buildHabit().apply { name = "걸음 수"; type = HabitType.NUMERICAL; unit = "걸음"; targetValue = 9000.0 }
            )
            fixtures.forEach { app.component.habitList.add(it) }
            try {
                fixtures.forEachIndexed { index, habit ->
                    val bundle = android.os.Bundle().apply { putLong("habit", habit.id!!); putInt("action", if (index == 0) 0 else 3) }
                    launch(Intent(app, EditSettingActivity::class.java).putExtra(org.isoron.uhabits.automation.EXTRA_BUNDLE, bundle), if (index == 0) "automation" else "automation-numeric")
                }
            } finally { fixtures.forEach { app.component.habitList.remove(it) } }
        } finally {
            app.component.preferences.theme = previousTheme; app.component.preferences.isPureBlackEnabled = previousBlack
            device.executeShellCommand("settings put system font_scale $previousScale")
        }
    }
}
