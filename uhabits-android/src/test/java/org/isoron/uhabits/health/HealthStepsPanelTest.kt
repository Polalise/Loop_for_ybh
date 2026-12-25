/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.health

import android.app.Activity
import android.app.Application
import android.content.DialogInterface
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.Dispatchers
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.LifestyleDashboardView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Render the actual dashboard without starting the app, its sync service or a health provider. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "ko-rKR")
class HealthStepsPanelTest {
    private class Fake : StepsGateway {
        var granted = false
        var count: Long? = null
        var reads = 0
        var fail = false
        override fun availability() = StepsAvailability.AVAILABLE
        override suspend fun hasReadPermission() = granted
        override suspend fun aggregate(window: StepsWindow): StepsTotal {
            reads++
            check(!fail)
            return StepsTotal(count)
        }
    }

    private fun View.labels(): List<TextView> = when (this) {
        is TextView -> listOf(this)
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).labels() }
        else -> emptyList()
    }

    private fun View.has(label: String) = labels().any { it.text.toString().contains(label) }
    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun onlyExplicitConfirmationLaunchesPermissionRequest() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val context = ContextThemeWrapper(controller.get(), R.style.ShowcaseLifestyleLight)
        val gateway = Fake()
        var requests = 0
        val panel = HealthStepsPanel(context, StepsReader(gateway), Dispatchers.Main.immediate) { requests++ }
        try {
            panel.refresh()
            settle()
            fun showExplanation(): AlertDialog {
                panel.labels().single { it.text == "걸음 수 연결" }.performClick()
                settle()
                return ShadowDialog.getLatestDialog() as AlertDialog
            }
            val dialog = showExplanation()
            assertTrue(dialog.isShowing)
            assertEquals(0, requests)
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
            settle()
            assertEquals(0, requests)
            showExplanation().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            settle()
            assertEquals(1, requests)
            assertEquals(0, gateway.reads)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun permissionRefreshAndPauseKeepManualStepsIndependent() {
        val base = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppBaseTheme)
        val context = ContextThemeWrapper(base, R.style.ShowcaseLifestyleLight)
        val gateway = Fake()
        val panel = HealthStepsPanel(context, StepsReader(gateway), Dispatchers.Main.immediate) {
            fail("Opening or refreshing the panel must never start a permission request")
        }
        var manualClicks = 0
        val dashboard = LifestyleDashboardView(context) {}
        dashboard.healthStepsSlot.addView(panel)
        val manual = LifestyleDashboardView.Metric("걷기", 6420.0, "걸음", 9000.0) { manualClicks++ }
        dashboard.bind("", manual, null, null, List(7) { null }, List(7) { "월" to "월요일" }) {}
        try {
            panel.refresh()
            settle()
            assertTrue(panel.has("걸음 수 연결"))
            assertEquals(0, gateway.reads)
            assertTrue(dashboard.has("직접 기록한 걸음 수"))
            gateway.granted = true
            panel.refresh()
            settle()
            assertTrue(panel.has("제공된 데이터 없음"))
            assertFalse(panel.has("· 0 걸음"))
            gateway.count = 0
            panel.labels().single { it.text == "걸음 수 새로고침" }.performClick()
            settle()
            assertTrue(panel.has("· 0 걸음"))
            assertTrue(panel.has("통합 합계"))
            gateway.count = 789
            panel.refresh()
            settle()
            assertTrue(panel.has("· 789 걸음"))
            assertFalse(panel.has("· 0 걸음"))
            assertTrue(dashboard.has("6,420 걸음"))
            dashboard.labels().single { it.text == "걸음 수 입력" }.performClick()
            assertEquals(1, manualClicks)
            panel.stop()
            assertFalse(panel.has("· 789 걸음"))
            panel.refresh()
            settle()
            assertTrue(panel.has("· 789 걸음"))
            gateway.granted = false
            panel.refresh()
            settle()
            assertTrue(panel.has("걸음 수 연결"))
            assertFalse(panel.has("· 789 걸음"))
            assertTrue(dashboard.has("6,420 걸음"))
        } finally {
            panel.close()
        }
    }

    @Test fun failureAndCloseDiscardResultsEvenWhenRefreshIsPending() {
        val base = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppBaseThemeDark)
        val context = ContextThemeWrapper(base, R.style.ShowcaseLifestyleDark)
        val gateway = Fake().apply { granted = true; count = 321 }
        val panel = HealthStepsPanel(context, StepsReader(gateway), Dispatchers.Main.immediate) {}
        panel.refresh()
        settle()
        assertTrue(panel.has("· 321 걸음"))
        gateway.fail = true
        panel.refresh()
        settle()
        assertTrue(panel.has("불러오지 못했어요"))
        assertFalse(panel.has("· 321 걸음"))
        gateway.fail = false
        panel.refresh()
        panel.close()
        settle()
        assertFalse(panel.has("· 321 걸음"))
        assertTrue(panel.has("아직 불러온 기록이 없어요"))
    }
}
