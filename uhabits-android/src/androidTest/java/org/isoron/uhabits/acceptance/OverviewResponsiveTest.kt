/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.habits.show.ShowHabitActivity
import org.isoron.uhabits.activities.habits.show.views.OverviewCardView
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.core.ui.screens.habits.show.views.OverviewCardState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/** Measures actual layout/text boundaries in the installed native route, not a resized screenshot. */
class OverviewResponsiveTest {
    @Test fun allOverviewValuesRemainWholeAndInsideTheCard() {
        val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        val app = context.component
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val oldTheme = app.preferences.theme
        val oldLocales = AppCompatDelegate.getApplicationLocales()
        val habit = app.modelFactory.buildHabit().apply { name = "검증용 요약 경계" }
        app.habitList.add(habit)
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL))
        habit.recompute()
        val stage = InstrumentationRegistry.getArguments().getString("capture_stage") ?: "overview"
        val metrics = JSONObject()
        val issues = mutableListOf<String>()
        try {
            app.preferences.theme = ThemeSwitcher.THEME_LIGHT
            instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ko-KR")) }
            ActivityScenario.launch<ShowHabitActivity>(Intent(context, ShowHabitActivity::class.java).setData(Uri.parse(habit.uriString))).use { scenario ->
                assertTrue(device.wait(Until.hasObject(By.res(Pattern.compile(".*:id/totalCountLabel"))), 5000))
                scenario.onActivity { activity ->
                    val theme = AndroidThemeSwitcher(activity, app.preferences).apply { apply() }.currentTheme
                    activity.findViewById<OverviewCardView>(R.id.overviewCard).setState(
                        OverviewCardState(color = PaletteColor(11), scoreMonthDiff = 1f, scoreYearDiff = 1f, scoreToday = 1f, totalCount = 12345L, theme = theme)
                    )
                }
                onView(withId(R.id.overviewCard)).perform(scrollTo())
                instrumentation.waitForIdleSync()
                SystemClock.sleep(300)
                scenario.onActivity { activity ->
                    val card = activity.findViewById<OverviewCardView>(R.id.overviewCard)
                    val bounds = Rect()
                    card.getGlobalVisibleRect(bounds)
                    val values = JSONArray()
                    listOf(R.id.scoreLabel, R.id.monthDiffLabel, R.id.yearDiffLabel, R.id.totalCountLabel).forEach { id ->
                        val view = activity.findViewById<TextView>(id)
                        val location = IntArray(2)
                        view.getLocationOnScreen(location)
                        val visible = Rect()
                        view.getGlobalVisibleRect(visible)
                        val detail = JSONObject().put("id", activity.resources.getResourceEntryName(id)).put("text", view.text)
                            .put("x", location[0]).put("width", view.width).put("visibleWidth", visible.width())
                            .put("lines", view.layout.lineCount).put("cardLeft", bounds.left).put("cardRight", bounds.right)
                        values.put(detail)
                        if (location[0] < bounds.left || location[0] + view.width > bounds.right || visible.width() < view.width) issues.add("${view.text}: clipped bounds")
                        if (view.layout.lineCount != 1 || view.layout.getEllipsisCount(0) != 0) issues.add("${view.text}: split or ellipsized value")
                    }
                    fun labels(view: android.view.View): List<TextView> =
                        if (view is TextView) listOf(view) else if (view is android.view.ViewGroup) (0 until view.childCount).flatMap { labels(view.getChildAt(it)) } else emptyList()
                    val labelMetrics = JSONArray()
                    labels(activity.findViewById(R.id.llOverview)).forEach { label ->
                        val visible = Rect()
                        label.getGlobalVisibleRect(visible)
                        labelMetrics.put(JSONObject().put("text", label.text).put("width", label.width).put("visibleWidth", visible.width()).put("height", label.height).put("visibleHeight", visible.height()))
                        if (visible.width() < label.width || visible.height() < label.height) issues.add("${label.text}: label bounds clipped")
                    }
                    metrics.put("labels", labelMetrics)
                    metrics.put("widthPixels", activity.resources.displayMetrics.widthPixels).put("density", activity.resources.displayMetrics.density)
                        .put("fontScale", activity.resources.configuration.fontScale).put("values", values).put("issues", JSONArray(issues))
                }
                assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "surface-$stage-overview-bounds.png")))
                File(context.getExternalFilesDir(null), "surface-$stage-overview-bounds.json").writeText(metrics.toString(2))
                assertTrue(issues.joinToString("; "), issues.isEmpty())
            }
        } finally {
            app.habitList.remove(habit)
            app.preferences.theme = oldTheme
            instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(oldLocales) }
        }
    }
}
