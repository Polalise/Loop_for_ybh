/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.database

import android.net.Uri
import androidx.preference.PreferenceManager
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.getToday
import org.isoron.uhabits.AndroidDirFinder
import org.isoron.uhabits.BaseAndroidTest
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.tasks.ExportDBTask
import org.isoron.uhabits.utils.DatabaseUtils
import org.junit.Test
import java.io.File

class RoutineBackupTest : BaseAndroidTest() {
    @Test
    fun testInaccessibleFolderReportsFailureWithoutCrash() = runBlocking {
        val prefs = PreferenceManager.getDefaultSharedPreferences(targetContext)
        val missing = File(targetContext.cacheDir, "missing-parent/backup")
        prefs.edit().putString("publicBackupFolder", Uri.fromFile(missing).toString()).commit()
        try {
            var called = false
            var result: String? = "not called"
            val task = ExportDBTask(targetContext, AndroidDirFinder(targetContext)) {
                called = true
                result = it
            }
            task.doInBackground()
            task.onPostExecute()
            assertTrue(called)
            assertNull(result)
            assertTrue(habitList.count() > 0)
        } finally {
            prefs.edit().remove("publicBackupFolder").commit()
        }
    }

    @Test
    fun testBackupImportPreservesRoutineLinksAndNotes() = runBlocking {
        val repo = RoutineRepository((modelFactory as SQLModelFactory).database)
        repo.installStarter(modelFactory, habitList)
        val uuid = "5b424800000040008000000000000101"
        val h = habitList.getByUUID(uuid)!!
        h.name = "Renamed workout"
        habitList.update(h)
        h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "Workout B"))
        repo.assign(uuid, "life")
        val dir = File(targetContext.cacheDir, "backup-test").apply { mkdirs() }
        val backup = DatabaseUtils.saveDatabaseCopy(targetContext, dir)
        val second = DatabaseUtils.saveDatabaseCopy(targetContext, dir)
        assertTrue(backup != second)
        habitList.removeAll()
        repo.assign(uuid, null)
        val relative = File(backup).relativeTo(targetContext.filesDir).path
        val file = appComponent.fileOpener().openUserFile(relative)
        assertTrue(appComponent.genericImporter.canHandle(file))
        appComponent.genericImporter.importHabitsFromFile(file)
        val restored = habitList.getByUUID(uuid)!!
        assertEquals("Renamed workout", restored.name)
        assertEquals("Workout B", restored.originalEntries.get(getToday()).notes)
        assertEquals("life", repo.categoryFor(uuid))
        assertEquals(0, repo.installStarter(modelFactory, habitList))
    }
}
