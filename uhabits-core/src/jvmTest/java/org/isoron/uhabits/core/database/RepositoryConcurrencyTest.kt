/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.TestDatabaseHelper
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A background task and the main thread may write through the same repository at the same time. */
class RepositoryConcurrencyTest {
    @Test
    fun concurrentWritersNeverMixHabitsOrDates() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val habits = HabitRepository(db)
        val entries = EntryRepository(db)
        val ids = (0 until WRITERS).map { habits.insert(HabitData(name = "habit $it", uuid = "%032d".format(it))) }
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(WRITERS)
        val work = ids.mapIndexed { writer, habitId ->
            pool.submit {
                start.await()
                repeat(ROWS) { row ->
                    entries.insert(EntryData(habitId = habitId, timestamp = timestampOf(writer, row), value = writer + 1))
                    habits.update(HabitData(id = habitId, name = "habit $writer", position = row, uuid = "%032d".format(writer)))
                }
            }
        }
        start.countDown()
        work.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))

        ids.forEachIndexed { writer, habitId ->
            val saved = entries.findAllByHabitId(habitId)
            assertEquals((0 until ROWS).map { timestampOf(writer, it) }.toSet(), saved.map { it.timestamp }.toSet())
            assertTrue(saved.all { it.value == writer + 1 }, "writer $writer got another writer's value")
        }
        assertEquals(ids.indices.map { "habit $it" }, habits.findAll().sortedBy { it.id }.map { it.name })
    }

    private fun timestampOf(writer: Int, row: Int) = (row * WRITERS + writer) * DAY

    private companion object {
        const val WRITERS = 4
        const val ROWS = 150
        const val DAY = 86_400_000L
    }
}
