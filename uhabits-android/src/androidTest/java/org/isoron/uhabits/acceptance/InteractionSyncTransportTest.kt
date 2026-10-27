/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.sync.PcSync
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Requires only tools/interaction_sync_fixture.py and adb reverse tcp:18766. */
class InteractionSyncTransportTest {
    @Test fun pairedTlsConflictPcChoiceAppliesComparedRecord() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
        require(context.packageName == "org.isoron.uhabits.quality")
        val app = context.component
        val sync = PcSync.get(context)
        val device = UiDevice.getInstance(instrumentation)
        val connection = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/loop-interaction-connection.json")).use { it.readBytes().toString(Charsets.UTF_8) }
        runBlocking(Dispatchers.IO) { sync.disconnect() }
        app.habitList.removeAll(); app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        val h = app.modelFactory.buildHabit().apply {
            name = "월 · 상체 A"; app.habitList.add(this)
            originalEntries.add(Entry(getToday(), Entry.UNKNOWN, "처음 메모")); recompute()
        }
        try {
            runBlocking(Dispatchers.IO) { sync.configure(connection); sync.synchronize() }
            h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "상체 운동을 마쳤어요.")); h.recompute()
            ActivityScenario.launch(PcConnectionActivity::class.java).use {
                requireNotNull(device.wait(Until.findObject(By.text("지금 동기화")), 5000)).click()
                assertTrue(device.wait(Until.hasObject(By.text("변경 내용 확인")), 10000))
                assertTrue(device.hasObject(By.text("상체 운동을 마쳤어요.")))
                assertTrue(device.hasObject(By.text("운동 시간을 저녁으로 변경")))
                requireNotNull(device.findObject(By.desc("PC 기록 선택"))).click()
                val apply = requireNotNull(device.wait(Until.findObject(By.text("선택한 기록 적용").enabled(true)), 5000))
                device.waitForIdle()
                val dir = File(context.getExternalFilesDir(null), "interaction").apply { mkdirs() }
                device.takeScreenshot(File(dir, "03-conflict-real-tls.png"))
                device.dumpWindowHierarchy(File(dir, "03-conflict-real-tls.xml"))
                apply.click()
                val end = SystemClock.uptimeMillis() + 15000
                while (h.originalEntries.get(getToday()).notes != "운동 시간을 저녁으로 변경" && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                assertEquals(Entry.NO, h.originalEntries.get(getToday()).value)
                assertEquals("운동 시간을 저녁으로 변경", h.originalEntries.get(getToday()).notes)
                assertTrue(device.wait(Until.gone(By.text("변경 내용 확인")), 5000))
            }
        } finally {
            runBlocking(Dispatchers.IO) { sync.disconnect() }
            app.habitList.remove(h)
        }
    }
}
