/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.isoron.uhabits.activities.about.AboutActivity
import org.isoron.uhabits.activities.common.views.*
import org.junit.Assert.*
import org.junit.Test

/** Real-window mechanism tests on the disposable emulator, not visual design fixtures. */
class NativeAMotionTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun await(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5000
        while (SystemClock.uptimeMillis() < deadline) { if (condition()) return; SystemClock.sleep(30) }
        assertTrue(message, condition())
    }
    private fun harness(block: (ActivityScenario<AboutActivity>, LinearLayout, TextView, TextView) -> Unit) {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        ActivityScenario.launch(AboutActivity::class.java).use { scenario ->
            lateinit var root: LinearLayout; lateinit var panel: TextView; lateinit var tail: TextView
            scenario.onActivity { a ->
                root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
                panel = TextView(a).apply { text = "Full preserved disclosure\nSecond line\nThird line"; textSize = 18f; visibility = View.GONE }
                tail = TextView(a).apply { text = "Stable following content"; textSize = 18f }
                root.addView(panel, LinearLayout.LayoutParams(-1, -2)); root.addView(tail, LinearLayout.LayoutParams(-1, -2))
                a.setContentView(root)
            }
            device.waitForIdle()
            block(scenario, root, panel, tail)
        }
    }
    @Test fun reversedDisclosureSettlesAtNaturalGridAndNeverScalesText() = harness { scenario, root, panel, tail ->
        scenario.onActivity { LoopMotion.reveal(panel, true) }
        SystemClock.sleep(80)
        scenario.onActivity { LoopMotion.reveal(panel, false) }
        SystemClock.sleep(40)
        scenario.onActivity { LoopMotion.reveal(panel, true) }
        await("expanded at natural height") { var done = false; scenario.onActivity { done = panel.visibility == View.VISIBLE && panel.layoutParams.height == -2 && panel.height > 0 }; done }
        scenario.onActivity {
            assertEquals(root.paddingLeft, panel.left); assertEquals(panel.bottom, tail.top)
            assertEquals(1f, panel.scaleX, 0f); assertEquals(1f, panel.scaleY, 0f)
            LoopMotion.reveal(panel, false)
        }
        await("collapsed leaves no residual height") { var done = false; scenario.onActivity { done = panel.visibility == View.GONE && tail.top == root.paddingTop }; done }
    }
    @Test fun rapidContentReplacementSettlesAndDetachRestoresPresentation() = harness { scenario, root, _, tail ->
        scenario.onActivity { LoopMotion.contentChanged(tail, "initial") }
        repeat(5) { i -> scenario.onActivity { LoopMotion.text(tail, "Actual final value $i") }; SystemClock.sleep(25) }
        await("last actual value visible") { var done = false; scenario.onActivity { done = tail.text == "Actual final value 4" && tail.alpha == 1f }; done }
        scenario.onActivity { LoopMotion.arrive(tail); }
        SystemClock.sleep(70)
        scenario.onActivity { root.removeView(tail); assertEquals(1f, tail.alpha, 0f); assertEquals(0f, tail.translationX, 0f); root.addView(tail) }
    }
    @Test fun disabledSystemMotionHasImmediateReadableStateAndRestoresSetting() {
        val old = device.executeShellCommand("settings get global animator_duration_scale").trim()
        try {
            device.executeShellCommand("settings put global animator_duration_scale 0")
            await("system duration scale disabled") { !android.animation.ValueAnimator.areAnimatorsEnabled() }
            harness { scenario, _, panel, tail ->
                scenario.onActivity {
                    LoopMotion.reveal(panel, true); LoopMotion.arrive(tail)
                    assertEquals(View.VISIBLE, panel.visibility); assertEquals(-2, panel.layoutParams.height)
                    val down = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 0f, 0f, 0)
                    LoopMotion.press(tail, down); down.recycle()
                    assertEquals(1f, tail.scaleX, 0f); assertEquals(1f, tail.scaleY, 0f)
                    LoopMotion.text(tail, "Committed result"); assertEquals("Committed result", tail.text.toString()); assertEquals(1f, tail.alpha, 0f)
                }
            }
        } finally { device.executeShellCommand("settings put global animator_duration_scale ${old.toFloatOrNull() ?: 1f}") }
    }
    @Test fun dialogInterruptionDismissesExactlyOnceWithoutWaitingForDomainWork() = harness { scenario, _, _, _ ->
        lateinit var dialog: LoopMotionDialog
        var dismissals = 0
        scenario.onActivity { a ->
            dialog = LoopMotionDialog(a, org.isoron.uhabits.R.style.ShowcaseFullScreen)
            dialog.setContentView(TextView(a).apply { text = "Motion destination" })
            dialog.setOnDismissListener { dismissals++ }; dialog.show()
        }
        SystemClock.sleep(100)
        scenario.onActivity { dialog.dismiss(); LoopMotion.dismissImmediately(dialog) }
        scenario.onActivity { assertFalse(dialog.isShowing); assertEquals(1, dismissals) }
        SystemClock.sleep(350)
        scenario.onActivity { assertEquals(1, dismissals) }
    }
    @Test fun sheetChoiceUsesRealCurrentSelectionAndCallsImmediateCallbackOnce() = harness { scenario, _, _, _ ->
        lateinit var dialog: androidx.appcompat.app.AlertDialog
        var choice = -1; var callbacks = 0
        scenario.onActivity { a ->
            dialog = LoopAAlertDialogBuilder(a).setTitle("Motion category")
                .setSingleChoiceItems(arrayOf("Unclassified", "Exercise", "Food", "Life", "Project"), 4) { d, index -> choice = index; callbacks++; d.dismiss() }.create()
            dialog.show()
        }
        SystemClock.sleep(650)
        scenario.onActivity {
            assertTrue(dialog.listView.isItemChecked(4))
            val row = dialog.listView.getChildAt(3)
            assertNotNull(row)
            dialog.listView.performItemClick(row, 3, dialog.listView.adapter.getItemId(3))
            assertEquals(3, choice); assertEquals(1, callbacks); assertFalse(dialog.isShowing)
        }
    }

    @Test fun sheetDismissCallbackDoesNotWaitForDeparturePresentation() = harness { scenario, _, _, _ ->
        lateinit var dialog: androidx.appcompat.app.AlertDialog
        var dismissed = 0
        scenario.onActivity { a ->
            dialog = LoopAAlertDialogBuilder(a).setTitle("Immediate close contract").setPositiveButton("Done", null).create()
            dialog.setOnDismissListener { dismissed++ }; dialog.show()
        }
        device.waitForIdle()
        scenario.onActivity { a ->
            fun closeIn(view: View): View? {
                if (view.contentDescription == a.getString(org.isoron.uhabits.R.string.loop_a_popup_close)) return view
                if (view is ViewGroup) for (i in 0 until view.childCount) closeIn(view.getChildAt(i))?.let { return it }
                return null
            }
            val close = requireNotNull(closeIn(dialog.window!!.decorView))
            val visible = android.graphics.Rect()
            assertTrue(close.getGlobalVisibleRect(visible))
            assertEquals("full close hit bounds survive parent clipping",LoopA.dp(a,48),visible.width())
            assertEquals(LoopA.dp(a,48),visible.height())
            dialog.dismiss(); assertFalse(dialog.isShowing)
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertEquals(1, dismissed)
        SystemClock.sleep(350)
        assertEquals(1, dismissed)
    }

    @Test fun clearingValidationDuringExpansionRestoresFollowingGrid() = harness { scenario, root, _, tail ->
        lateinit var input: android.widget.EditText
        lateinit var field: LinearLayout
        scenario.onActivity { a ->
            input = android.widget.EditText(a)
            field = LoopAPopup.field(input, "Name")
            root.addView(field, 0)
        }
        device.waitForIdle()
        var initialTail = 0
        scenario.onActivity { initialTail = tail.top; LoopA.fieldError(input,"A name is required") }
        SystemClock.sleep(60)
        scenario.onActivity { input.setText("Actual valid value") }
        await("cleared error has no residual margin or height") {
            var ready = false
            scenario.onActivity {
                val caption = field.findViewWithTag<TextView>("loop-a-field-error")
                ready = caption.visibility == View.GONE && tail.top == initialTail && (caption.layoutParams as ViewGroup.MarginLayoutParams).topMargin == 0
            }
            ready
        }
        scenario.onActivity { assertEquals("Actual valid value",input.text.toString()); assertEquals(1f,input.scaleX,0f) }
    }

    @Test fun scrolledContentFadeCannotPaintOverStationaryHeaderAndFooter() {
        val setting = device.executeShellCommand("settings get global animator_duration_scale").trim()
        try {
            // Slow just this presentation so the screenshot proves a live intermediate frame.
            device.executeShellCommand("settings put global animator_duration_scale 1")
            SystemClock.sleep(150)
            harness { scenario, root, _, _ ->
                lateinit var scroll: android.widget.ScrollView
                lateinit var old: View
                lateinit var header: View
                lateinit var footer: View
                lateinit var nextBody: View
                var preconditions = ""
                val headerPoint = IntArray(2); val footerPoint = IntArray(2); val contentPoint = IntArray(2)
                scenario.onActivity { a ->
                    root.removeAllViews()
                    header = View(a).apply { setBackgroundColor(android.graphics.Color.BLUE) }
                    footer = View(a).apply { setBackgroundColor(android.graphics.Color.BLUE) }
                    old = View(a).apply { setBackgroundColor(android.graphics.Color.RED);minimumHeight=LoopA.dp(a,240) }
                    scroll = android.widget.ScrollView(a).apply { addView(old,android.widget.FrameLayout.LayoutParams(-1,LoopA.dp(a,240))) }
                    root.addView(header,LinearLayout.LayoutParams(-1,LoopA.dp(a,50)))
                    root.addView(scroll,LinearLayout.LayoutParams(-1,LoopA.dp(a,80)))
                    root.addView(footer,LinearLayout.LayoutParams(-1,LoopA.dp(a,50)))
                }
                device.waitForIdle()
                scenario.onActivity { a ->
                    scroll.scrollTo(0,LoopA.dp(a,80))
                    assertTrue("fixture has real scrollable content",old.height>=LoopA.dp(a,240))
                    header.getLocationOnScreen(headerPoint);footer.getLocationOnScreen(footerPoint);scroll.getLocationOnScreen(contentPoint)
                    headerPoint[0]+=header.width/2;headerPoint[1]+=header.height/2
                    footerPoint[0]+=footer.width/2;footerPoint[1]+=footer.height/2
                    contentPoint[0]+=scroll.width/2;contentPoint[1]+=scroll.height/2
                    val next = View(a).apply { setBackgroundColor(android.graphics.Color.GREEN);minimumHeight=LoopA.dp(a,240);setTag(org.isoron.uhabits.R.id.loop_motion_content_key,"before") }
                    nextBody = next
                    val visible = android.graphics.Rect();old.getGlobalVisibleRect(visible)
                    preconditions = "enabled=${LoopMotion.enabled(old)},shown=${old.isShown},bounds=$visible,size=${old.width}x${old.height}"
                    LoopMotion.contentChanged(next,"after",-12,5000L,old)
                    scroll.removeView(old);scroll.addView(next,android.widget.FrameLayout.LayoutParams(-1,LoopA.dp(a,240)))
                }
                SystemClock.sleep(100)
                val screenshot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                try {
                    assertEquals("stationary header remains blue",android.graphics.Color.BLUE,screenshot.getPixel(headerPoint[0],headerPoint[1]))
                    assertEquals("stationary footer remains blue",android.graphics.Color.BLUE,screenshot.getPixel(footerPoint[0],footerPoint[1]))
                    val content = screenshot.getPixel(contentPoint[0],contentPoint[1])
                    var alpha = 0f;scenario.onActivity { alpha=nextBody.alpha }
                    java.io.FileOutputStream(java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),"motion-viewport-clip.png")).use {
                        screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
                    }
                    assertTrue("old red is fading: pixel=${Integer.toHexString(content)},newAlpha=$alpha,$preconditions",android.graphics.Color.red(content)>android.graphics.Color.green(content))
                } finally { screenshot.recycle() }
            }
        } finally { device.executeShellCommand("settings put global animator_duration_scale ${setting.toFloatOrNull() ?: 1f}") }
    }
}
