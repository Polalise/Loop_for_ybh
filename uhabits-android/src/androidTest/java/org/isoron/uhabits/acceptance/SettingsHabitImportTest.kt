/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.intent.IntentCallback
import androidx.test.runner.intent.IntentMonitorRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.today.ReportActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.utils.ModelAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class SettingsHabitImportTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val repository get() = RoutineRepository(app.db)

    @Test
    fun importsFromTodaySettings() = verifyImport(TodayActivity::class.java) { openTodaySettings() }

    @Test
    fun importsFromReportSettings() = verifyImport(ReportActivity::class.java) {
        onView(withContentDescription("설정")).perform(click())
    }

    @Test
    fun importsFromAllRecordsSettings() = verifyImport(
        ListHabitsActivity::class.java,
        enter = {
            onView(withContentDescription("설정")).perform(click())
            onView(withText("전체 기록")).perform(click())
        }
    ) {
        openActionBarOverflowOrOptionsMenu(context)
        onView(withText(R.string.action_settings)).perform(click())
    }

    private fun verifyImport(
        origin: Class<out Activity>,
        enter: () -> Unit = {},
        openSettings: () -> Unit
    ) {
        require(context.packageName == "org.isoron.uhabits.quality")
        val day = getToday().minus(2)
        val importedEntries = listOf(Entry(day, 1250, "fixture first"), Entry(day.minus(1), 0, "fixture zero"))
        val keptEntries = listOf(Entry(day, 2500, "fixture kept"))
        val filename = "Loop-159-${origin.simpleName}.db"
        val fixture = runBlocking {
            ModelAccess.lock.withLock {
                app.preferences.isFirstRun = false
                repository.upgradeWorkoutProgram(app.modelFactory, app.habitList)
                repository.ensureProjectCategory()
                app.habitList.removeAll()
                val imported = seed("Import fixture", "project", importedEntries)
                val directory = requireNotNull(context.getExternalFilesDir(null))
                val backup = File(directory, filename)
                val exported = File(DatabaseUtils.saveDatabaseCopy(context, directory))
                check(exported.renameTo(backup))
                repository.assign(imported, null)
                app.habitList.remove(app.habitList.getByUUID(imported)!!)
                Triple(imported, seed("Existing fixture", "life", keptEntries), backup)
            }
        }
        val (imported, kept, backup) = fixture
        val download = "/sdcard/Download/$filename"
        val pickerCalls = AtomicInteger()
        val callback = IntentCallback { if (it.action == Intent.ACTION_OPEN_DOCUMENT) pickerCalls.incrementAndGet() }
        val monitor = IntentMonitorRegistry.getInstance()
        monitor.addIntentCallback(callback)
        try {
            device.executeShellCommand("mkdir -p /sdcard/Download")
            val copy = device.executeShellCommand("cp $backup $download")
            val listing = device.executeShellCommand("ls $download")
            assertTrue("Synthetic backup copy [$copy], listing [$listing]", listing.contains(filename))
            val start = if (origin == ListHabitsActivity::class.java) TodayActivity::class.java else origin
            instrumentation.startActivitySync(Intent(context, start).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            enter()

            openSettings()
            onView(withText(R.string.pref_toggle_title)).check(matches(isDisplayed()))
            device.pressBack()
            assertResumed(origin)
            assertEquals(0, pickerCalls.get())

            openSettings()
            openImportPicker()
            assertEquals(1, pickerCalls.get())
            device.pressBack()
            assertResumed(origin)
            assertEquals(1, pickerCalls.get())
            assertEquals(1, app.habitList.size())
            assertNull(app.habitList.getByUUID(imported))
            assertHabit(kept, "life", keptEntries)

            openSettings()
            openImportPicker()
            assertEquals(2, pickerCalls.get())
            val menu = device.wait(Until.findObject(By.desc("Show roots")), 5000)
            assertNotNull("DocumentsUI navigation drawer", menu)
            menu.click()
            val downloads = device.wait(Until.findObject(By.text("Downloads")), 5000)
            assertNotNull("Downloads location", downloads)
            downloads.click()
            val file = device.wait(Until.findObject(By.text(filename)), 5000)
            assertNotNull("Synthetic backup in Downloads", file)
            file.click()
            waitForImport(imported)
            assertResumed(origin)
            assertEquals(2, pickerCalls.get())
            assertEquals(2, app.habitList.size())
            assertHabit(imported, "project", importedEntries)
            assertHabit(kept, "life", keptEntries)
        } finally {
            monitor.removeIntentCallback(callback)
            device.executeShellCommand("rm -f $download")
            backup.delete()
            instrumentation.runOnMainSync {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filter { it.packageName == context.packageName }.forEach { it.finish() }
            }
        }
    }

    private fun seed(name: String, category: String, entries: List<Entry>): String {
        val habit = app.modelFactory.buildHabit().apply {
            this.name = name
            type = HabitType.NUMERICAL
            frequency = Frequency.DAILY
            targetValue = 2.0
            app.habitList.add(this)
            entries.forEach(originalEntries::add)
            recompute()
        }
        return requireNotNull(habit.uuid).also { repository.assign(it, category) }
    }

    private fun assertHabit(uuid: String, category: String, entries: List<Entry>) = runBlocking {
        ModelAccess.lock.withLock {
            val habit = requireNotNull(app.habitList.getByUUID(uuid))
            assertEquals(uuid, habit.uuid)
            assertEquals(category, repository.categoryFor(uuid))
            entries.forEach { assertEquals(it, habit.originalEntries.get(it.date)) }
        }
    }

    private fun waitForImport(uuid: String) {
        val deadline = SystemClock.elapsedRealtime() + 10000
        while (SystemClock.elapsedRealtime() < deadline) {
            val imported = runBlocking {
                ModelAccess.lock.withLock { app.habitList.getByUUID(uuid) != null }
            }
            if (imported) return
            SystemClock.sleep(50)
        }
        throw AssertionError("Selected backup did not restore the synthetic habit")
    }

    private fun openTodaySettings() {
        onView(withContentDescription("설정")).perform(click())
        onView(withText("앱 설정·백업 복원")).perform(click())
    }

    private fun openImportPicker() {
        onView(withId(androidx.preference.R.id.recycler_view)).perform(
            RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(hasDescendant(withText(R.string.import_data)))
        )
        onView(withText(R.string.import_data)).perform(click())
        assertTrue("Android document picker did not open", device.wait(Until.hasObject(By.desc("Show roots")), 5000))
    }

    private fun assertResumed(origin: Class<out Activity>) {
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            assertTrue("Did not return to ${origin.simpleName}", resumed.any { origin.isInstance(it) })
        }
    }
}
