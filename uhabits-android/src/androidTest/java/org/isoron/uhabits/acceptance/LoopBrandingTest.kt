/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.LoopStartupView
import org.isoron.uhabits.activities.today.TodayActivity
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Non-destructive branding/lifecycle checks; never clear or replace routine records. */
class LoopBrandingTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun awaitHome(scenario: ActivityScenario<TodayActivity>) {
        val deadline = SystemClock.uptimeMillis() + 30_000
        do {
            var ready = false
            scenario.onActivity { ready = it.findViewById<View>(R.id.loop_startup) == null }
            if (ready) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Startup did not release the home screen after the initial record load")
    }

    @Test fun recordLoadAndRecreationReleaseStartup() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            awaitHome(scenario)
            scenario.recreate()
            awaitHome(scenario)
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            awaitHome(scenario)
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(android.R.id.content))
            }
        }
    }

    @Test fun brandingPreviewAndAdaptiveIconUseApprovedSymbol() {
        val icon = context.getDrawable(R.mipmap.ic_launcher)!!
        assertTrue("Launcher must supply an adaptive icon", icon is AdaptiveIconDrawable)
        val bitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 432, 432)
        icon.draw(Canvas(bitmap))
        var white = 0
        for (y in 0 until 432) for (x in 0 until 432) {
            val pixel = bitmap.getPixel(x, y)
            if (Color.alpha(pixel) > 0 && Color.red(pixel) > 240 && Color.green(pixel) > 240 && Color.blue(pixel) > 240) white++
        }
        assertTrue("White loop silhouette must survive the adaptive mask", white > 3_000)
        File(context.getExternalFilesDir(null), "loop-launcher-icon.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            awaitHome(scenario)
            lateinit var preview: LoopStartupView
            scenario.onActivity { activity ->
                // Component preview: held only in the test so screenshots need no production delay.
                preview = LoopStartupView(activity)
                activity.addContentView(preview, ViewGroup.LayoutParams(-1, -1))
                activity.window.statusBarColor = activity.getColor(R.color.loop_startup_background)
                activity.window.navigationBarColor = activity.getColor(R.color.loop_startup_background)
                androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                    isAppearanceLightStatusBars = true
                    isAppearanceLightNavigationBars = true
                }
            }
            SystemClock.sleep(900)
            device.waitForIdle()
            scenario.onActivity {
                val labels = mutableListOf<TextView>()
                fun check(view: View) {
                    if (view is TextView) {
                        labels.add(view)
                        assertTrue("Startup text must be shown: ${view.text}", view.isShown)
                        val bounds = android.graphics.Rect()
                        assertTrue("Startup text must remain visible", view.getGlobalVisibleRect(bounds))
                        assertEquals("Startup text must not be clipped", view.height, bounds.height())
                        assertEquals("Startup text must not ellipsize", 0, view.layout.getEllipsisCount(0))
                    }
                    if (view is ViewGroup) for (i in 0 until view.childCount) check(view.getChildAt(i))
                }
                check(preview)
                assertTrue("Delayed preparation label must exist and be visible", labels.any {
                    it.text.toString() == context.getString(R.string.loop_startup_loading) && it.isShown
                })
                File(context.getExternalFilesDir(null), "loop-startup-labels.txt").writeText(labels.joinToString("\n") {
                    "${it.text}: size=${it.width}x${it.height}, position=${it.x},${it.y}, alpha=${it.alpha}, color=${it.currentTextColor}"
                })
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            SystemClock.sleep(120)
            assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "loop-startup-component-preview.png")))
            scenario.onActivity { (preview.parent as ViewGroup).removeView(preview) }
        }
    }
}
