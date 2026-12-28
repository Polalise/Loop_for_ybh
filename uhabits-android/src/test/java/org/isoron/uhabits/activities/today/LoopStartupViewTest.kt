/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.descendants
import org.isoron.uhabits.activities.today.StartupSession.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "mdpi")
class LoopStartupViewTest {
    @Test fun launcherOnlyShowsLoadingOncePerProcess() {
        val session = StartupSession()
        assertEquals(Entry.LOADING, session.enter(true, false, false))
        assertEquals(Entry.HOME, session.enter(true, false, false))
    }

    @Test fun directEntryPreservesFirstLauncherIntroAndIntroReturnSkipsLoading() {
        val session = StartupSession()
        assertEquals(Entry.HOME, session.enter(false, false, true))
        assertEquals(Entry.INTRO, session.enter(true, false, true))
        assertEquals(Entry.HOME, session.enter(true, false, false))
    }

    @Test fun restorationAndRelaunchSkipLoading() {
        val session = StartupSession()
        assertEquals(Entry.HOME, session.enter(true, true, false))
        assertEquals(Entry.HOME, session.enter(true, false, false))
    }

    @Test fun loadBeforeFirstFrameNeedsNoFade() {
        withStartup { view ->
            var released = false
            view.dismiss { released = true }
            assertTrue(released)
        }
    }

    @Test fun reducedMotionReleasesImmediatelyAfterDrawing() {
        setDurationScale(0f)
        try {
            withStartup { view ->
                val mark = view.layoutWithInsets(48, 0)
                view.alignWithSplash(null)
                assertEquals(0f, mark.translationX)
                assertEquals(0f, mark.translationY)
                var released = false
                view.dismiss { released = true }
                assertTrue(released)
            }
        } finally {
            setDurationScale(1f)
        }
    }

    @Test fun leftInsetStartsAtSystemIconAndReturnsToContentCenter() {
        withStartup { view ->
            val mark = view.layoutWithInsets(48, 0)
            val icon = View(view.context)
            view.addView(icon)
            icon.layout(256, 156, 544, 444)
            view.alignWithSplash(icon)
            assertEquals(-24f, mark.translationX)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
            assertEquals(0f, mark.translationX)
            assertEquals(0f, mark.translationY)
        }
    }

    @Test fun rightInsetUsesCenteredFallbackAndStopClearsTranslation() {
        withStartup { view ->
            val mark = view.layoutWithInsets(0, 48)
            view.alignWithSplash(null)
            assertEquals(24f, mark.translationX)
            view.dismiss(immediate = true) { (view.parent as ViewGroup).removeView(view) }
            assertEquals(0f, mark.translationX)
            assertEquals(0f, mark.translationY)
        }
    }

    @Test fun symmetricInsetsKeepCenteredFallback() {
        withStartup { view ->
            val mark = view.layoutWithInsets(24, 24)
            view.alignWithSplash(null)
            assertEquals(0f, mark.translationX)
        }
    }

    @Test fun iconCenterSurvivesRemovalBeforeFirstDraw() {
        withStartup { view ->
            val mark = view.layoutWithInsets(24, 24, preDraw = false)
            val icon = View(view.context)
            view.addView(icon)
            icon.layout(268, 156, 556, 444)
            view.alignWithSplash(icon)
            view.removeView(icon)
            view.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(12f, mark.translationX)
        }
    }

    private fun LoopStartupView.layoutWithInsets(left: Int, right: Int, preDraw: Boolean = true): ImageView {
        setPadding(left, 0, right, 0)
        measure(
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, 800, 600)
        if (preDraw) viewTreeObserver.dispatchOnPreDraw()
        return descendants.filterIsInstance<ImageView>().single()
    }

    @Test fun skipDuringFadeReleasesOnce() {
        withStartup { view ->
            setDurationScale(1f)
            view.viewTreeObserver.dispatchOnPreDraw()
            view.alignWithSplash(null)
            var releases = 0
            view.dismiss { releases++ }
            assertEquals(0, releases)
            view.dismiss(immediate = true) { releases++ }
            assertEquals(1, releases)
        }
    }

    private fun setDurationScale(scale: Float) {
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType)
            .invoke(null, scale)
    }

    private fun withStartup(test: (LoopStartupView) -> Unit) {
        Robolectric.buildActivity(Activity::class.java).setup().use { controller ->
            val activity = controller.get()
            val view = LoopStartupView(activity)
            activity.setContentView(view)
            assertTrue(view.isAttachedToWindow)
            test(view)
        }
    }
}
