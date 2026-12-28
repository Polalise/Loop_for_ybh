/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.app.Activity
import android.app.Application
import org.isoron.uhabits.activities.today.StartupSession.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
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
                view.viewTreeObserver.dispatchOnPreDraw()
                var released = false
                view.dismiss { released = true }
                assertTrue(released)
            }
        } finally {
            setDurationScale(1f)
        }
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
