/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.content.Intent
import android.util.Log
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
import org.isoron.uhabits.core.tasks.Task
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.tasks.ImportDataTask
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.utils.ModelAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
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
        val unsupported = File(backup.parentFile, "Loop-159-${origin.simpleName}-unsupported.txt")
        unsupported.writeText("Unsupported synthetic import fixture\n")
        val pickerCalls = AtomicInteger()
        val callback = IntentCallback { if (it.action == Intent.ACTION_OPEN_DOCUMENT) pickerCalls.incrementAndGet() }
        val monitor = IntentMonitorRegistry.getInstance()
        val importStarts = AtomicInteger()
        val importFinishes = Semaphore(0)
        val taskListener = object : TaskRunner.Listener {
            override fun onTaskStarted(task: Task) {
                if (task is ImportDataTask) {
                    importStarts.incrementAndGet()
                    Log.i("Loop159Trace", "${origin.simpleName} import task started")
                }
            }

            override fun onTaskFinished(task: Task) {
                if (task is ImportDataTask) {
                    Log.i("Loop159Trace", "${origin.simpleName} import task finished")
                    importFinishes.release()
                }
            }
        }
        var rootActivity: Activity? = null
        monitor.addIntentCallback(callback)
        instrumentation.runOnMainSync { app.taskRunner.addListener(taskListener) }
        try {
            device.executeShellCommand("mkdir -p /sdcard/Download")
            copyToDownloads(backup)
            copyToDownloads(unsupported)
            val start = if (origin == ListHabitsActivity::class.java) TodayActivity::class.java else origin
            val launch = Intent(context, start).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            rootActivity = instrumentation.startActivitySync(launch)
            enter()
            assertResumed(origin)
            capture(origin, "start")

            openSettings()
            onView(withText(R.string.pref_toggle_title)).check(matches(isDisplayed()))
            capture(origin, "settings")
            device.pressBack()
            assertResumed(origin)
            assertEquals(0, pickerCalls.get())

            openSettings()
            openImportPicker()
            assertEquals(1, pickerCalls.get())
            capture(origin, "picker")
            device.pressBack()
            assertResumed(origin)
            assertEquals(1, pickerCalls.get())
            assertEquals(0, importStarts.get())
            assertEquals(1, app.habitList.size())
            assertNull(app.habitList.getByUUID(imported))
            assertHabit(kept, "life", keptEntries)

            openSettings()
            openImportPicker()
            assertEquals(2, pickerCalls.get())
            selectNativeDocument(unsupported.name)
            val errorMessage = By.text(context.getString(R.string.file_not_recognized))
            assertTrue(
                "Expected unsupported document message",
                device.wait(Until.hasObject(errorMessage), 5000)
            )
            capture(origin, "unsupported-file")
            assertResumed(origin)
            assertTrue("Unsupported import task did not finish", importFinishes.tryAcquire(10, TimeUnit.SECONDS))
            assertEquals(1, importStarts.get())
            assertEquals(1, app.habitList.size())
            assertNull(app.habitList.getByUUID(imported))
            assertHabit(kept, "life", keptEntries)
            assertTrue("The error snackbar still covers navigation", device.wait(Until.gone(errorMessage), 5000))

            openSettings()
            openImportPicker()
            assertEquals(3, pickerCalls.get())
            selectNativeDocument(filename)
            assertTrue(
                "DocumentsUI did not return to the app after selection",
                device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 5000)
            )
            assertTrue("Selected import task did not finish", importFinishes.tryAcquire(10, TimeUnit.SECONDS))
            assertResumed(origin)
            assertEquals(3, pickerCalls.get())
            assertEquals(2, importStarts.get())
            assertEquals(2, app.habitList.size())
            assertHabit(imported, "project", importedEntries)
            assertHabit(kept, "life", keptEntries)
            capture(origin, "restored")
        } catch (error: Throwable) {
            capture(origin, "failure")
            throw error
        } finally {
            monitor.removeIntentCallback(callback)
            if (device.currentPackageName == DOCUMENTS_UI) device.pressBack()
            instrumentation.runOnMainSync {
                app.taskRunner.removeListener(taskListener)
                rootActivity?.finishAndRemoveTask()
            }
            listOf(backup, unsupported).forEach {
                device.executeShellCommand("rm -f /sdcard/Download/${it.name}")
                it.delete()
            }
        }
    }

    private fun copyToDownloads(file: File) {
        val download = "/sdcard/Download/${file.name}"
        val copy = device.executeShellCommand("cp $file $download")
        val listing = device.executeShellCommand("ls $download")
        assertTrue("Synthetic document copy [$copy], listing [$listing]", listing.contains(file.name))
    }

    private fun selectNativeDocument(filename: String) {
        val drawerSelector = By.res(DOCUMENTS_UI, "drawer_roots")
        val downloadsToolbar = By.res(DOCUMENTS_UI, "toolbar").hasDescendant(By.text("Downloads"))
        if (!device.hasObject(downloadsToolbar) || device.hasObject(drawerSelector)) {
            if (!device.hasObject(drawerSelector)) {
                val menu = device.wait(Until.findObject(By.desc("Show roots")), 5000)
                assertNotNull("DocumentsUI navigation drawer", menu)
                menu.click()
            }
            val drawer = device.wait(Until.findObject(drawerSelector), 5000)
            assertNotNull("DocumentsUI roots", drawer)
            // The toolbar and the drawer can both contain a Downloads label.
            val downloads = drawer.findObject(By.text("Downloads"))
            assertNotNull("Downloads location in DocumentsUI roots", downloads)
            downloads.click()
            assertTrue("DocumentsUI drawer did not close", device.wait(Until.gone(drawerSelector), 5000))
        }
        assertTrue("DocumentsUI did not reach Downloads", device.wait(Until.hasObject(downloadsToolbar), 5000))
        val file = device.wait(Until.findObject(By.text(filename)), 5000)
        assertNotNull("Synthetic document in Downloads", file)
        Log.i("Loop159Trace", "Selecting $filename in DocumentsUI at ${file.visibleBounds}")
        file.click()
    }

    private fun capture(origin: Class<out Activity>, phase: String) {
        if (InstrumentationRegistry.getArguments().getString("loop159Evidence") != "true") return
        val directory = File(context.getExternalFilesDir(null), "loop159-evidence")
        directory.mkdirs()
        val name = "${origin.simpleName}-$phase"
        runCatching { device.takeScreenshot(File(directory, "$name.png")) }
        runCatching { device.dumpWindowHierarchy(File(directory, "$name.xml")) }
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
            assertEquals(entries.sortedBy { it.date }, habit.originalEntries.getKnown().sortedBy { it.date })
        }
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

    companion object {
        private const val DOCUMENTS_UI = "com.android.documentsui"
    }
}
