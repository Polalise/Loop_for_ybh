/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.tasks

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.JavaUserFile
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.ZipReader
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.HabitType
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExportCSVTaskTest : BaseUnitTest() {
    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun sequentialExportsPreserveTheFirstArchive() = runTest {
        val outputDir = JavaUserFile(tempDir.root.toPath())
        val firstPath = assertNotNull(export(outputDir, "A"))
        val firstBytes = Files.readAllBytes(Paths.get(firstPath))

        val secondPath = assertNotNull(export(outputDir, "B"))

        assertNotEquals(firstPath, secondPath)
        assertContentEquals(firstBytes, Files.readAllBytes(Paths.get(firstPath)))
        assertArchive(firstPath, "A")
        assertArchive(secondPath, "B")
    }

    @Test
    fun overlappingExportsWriteDifferentArchives() = runTest {
        val outputDir = JavaUserFile(tempDir.root.toPath())
        val firstReadyToWrite = CompletableDeferred<Unit>()
        val allowFirstWrite = CompletableDeferred<Unit>()
        val delayedOutputDir = wrapWrites(outputDir) { file, bytes ->
            firstReadyToWrite.complete(Unit)
            allowFirstWrite.await()
            file.writeBytes(bytes)
        }

        val first = async(start = CoroutineStart.UNDISPATCHED) { export(delayedOutputDir, "A") }
        try {
            assertTrue(firstReadyToWrite.isCompleted)
            val second = async(start = CoroutineStart.UNDISPATCHED) { export(outputDir, "B") }
            allowFirstWrite.complete(Unit)

            val firstPath = assertNotNull(first.await())
            val secondPath = assertNotNull(second.await())
            assertNotEquals(firstPath, secondPath)
            assertArchive(firstPath, "A")
            assertArchive(secondPath, "B")
        } finally {
            allowFirstWrite.complete(Unit)
        }
    }

    @Test
    fun failedWriteRemovesOnlyThePartialArchive() = runTest {
        val outputDir = JavaUserFile(tempDir.root.toPath())
        val firstPath = assertNotNull(export(outputDir, "A"))
        val firstBytes = Files.readAllBytes(Paths.get(firstPath))
        val failingOutputDir = wrapWrites(outputDir) { file, bytes ->
            file.writeBytes(bytes.copyOf(8))
            throw IOException("Synthetic write failure")
        }

        assertNull(export(failingOutputDir, "B"))
        assertEquals(listOf(firstPath), outputDir.listFiles()?.map { it.pathString })
        assertContentEquals(firstBytes, Files.readAllBytes(Paths.get(firstPath)))

        val retryPath = assertNotNull(export(outputDir, "B"))
        assertNotEquals(firstPath, retryPath)
        assertArchive(retryPath, "B")
    }

    private suspend fun export(outputDir: UserFile, marker: String): String? {
        val habits = modelFactory.buildHabitList()
        val habit = modelFactory.buildHabit()
        habit.name = "Synthetic $marker"
        habit.type = HabitType.YES_NO
        habit.frequency = Frequency.DAILY
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "Synthetic note $marker"))
        habit.recompute()
        habits.add(habit)

        var archivePath: String? = null
        val task = ExportCSVTask(habits, listOf(habit), outputDir) { archivePath = it }
        task.doInBackground()
        task.onPostExecute()
        return archivePath
    }

    private suspend fun assertArchive(path: String, marker: String) {
        val file = Paths.get(path)
        assertTrue(file.fileName.toString().startsWith("Loop Habits CSV ${getToday().toCSVString()}"))
        assertTrue(file.fileName.toString().endsWith(".zip"))
        val entries = ZipReader(Files.readAllBytes(file)).entries()
        val checkmarks = entries.single { it.name == "001 Synthetic $marker/Checkmarks.csv" }
        assertTrue(checkmarks.content.contains("Synthetic note $marker"))
    }

    private fun wrapWrites(
        outputDir: UserFile,
        write: suspend (UserFile, ByteArray) -> Unit
    ): UserFile = object : UserFile by outputDir {
        override fun resolve(child: String): UserFile {
            val file = outputDir.resolve(child)
            return object : UserFile by file {
                override suspend fun writeBytes(bytes: ByteArray) = write(file, bytes)
            }
        }
    }
}
