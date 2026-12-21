/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.isoron.platform.io.JavaUserFile
import org.isoron.platform.io.UserFile
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.io.AbstractImporter
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.tasks.ImportDataTask
import org.isoron.uhabits.utils.DatabaseUtils
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Review P1-3 (meal memory) and P1-4 (partial imports). Uses the test DB and far-future meal dates only. */
class DataSafetyTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component

    @Test
    fun trialUpgradeBackfillsOnlyActiveMealsAndKeepsIndexedRowOrder() = with(MealV3Samples) {
        for (version in 1..2) {
            val trial = fixture(context, version)
            repeat(2) {
                trial.open { db ->
                    fun ids(date: String) = db.rawQuery("SELECT id FROM meals WHERE day=? ORDER BY rowid", arrayOf(date))
                        .use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }
                    assertEquals(listOf(b, a), ids(day))
                    assertEquals(listOf(d), ids(later))
                    assertTrue(ids("2032-02-28").isEmpty())
                    assertEquals(1L, db.compileStatement("SELECT count(*) FROM meals WHERE payload IS NULL AND day IS NULL")
                        .use { it.simpleQueryForLong() })
                    db.rawQuery("EXPLAIN QUERY PLAN SELECT id FROM meals WHERE day=? ORDER BY rowid", arrayOf(day)).use { plan ->
                        assertTrue(plan.moveToFirst() && plan.getString(3).contains("meals_day"))
                    }
                }
            }
        }
    }

    @Test
    fun mealDayColumnIsBackfilledOneRowAtATime() {
        val db = SQLiteDatabase.create(null)
        try {
            db.execSQL("CREATE TABLE meals (id TEXT PRIMARY KEY, version INTEGER NOT NULL DEFAULT 0, payload TEXT, dirty INTEGER NOT NULL DEFAULT 1, analysis_id TEXT NOT NULL)")
            fun insert(id: String, payload: String?) = db.execSQL("INSERT INTO meals (id, payload, analysis_id) VALUES (?, ?, 'a')", arrayOf(id, payload))
            insert("m1", JSONObject().put("date", "2031-03-01").toString())
            insert("m2", JSONObject().put("date", "2031-03-02").toString())
            insert("deleted", null)
            insert("unreadable", "{not json")
            MealStore.addDayColumn(db)
            val days = db.rawQuery("SELECT id, day FROM meals", null).use { cursor ->
                buildMap<String, String?> { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
            }
            assertEquals(mapOf("m1" to "2031-03-01", "m2" to "2031-03-02", "deleted" to null, "unreadable" to null), days)
            assertTrue(db.rawQuery("SELECT name FROM sqlite_master WHERE type='index' AND name='meals_day'", null).use { it.moveToFirst() })
        } finally { db.close() }
    }

    @Test
    fun mealScreenQueryReadsOnlyThatDaysMeals() {
        val store = MealStore.get(context)
        val first = store.create("2031-03-01")
        val second = store.create("2031-03-02")
        try {
            assertEquals(listOf(first), store.forDay("2031-03-01").map { it.id })
            store.save(first, requireNotNull(store.get(first)?.payload).put("date", "2031-03-02"))
            assertEquals(setOf(first, second), store.forDay("2031-03-02").map { it.id }.toSet())
            assertEquals(emptyList<String>(), store.forDay("2031-03-01").map { it.id })
            store.save(second, null)
            assertEquals(listOf(first), store.forDay("2031-03-02").map { it.id })
        } finally {
            listOf(first, second).forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
        }
    }

    @Test
    fun failedImportRollsBackEverythingItAdded() = runBlocking {
        val before = app.habitList.map { it.uuid }.toSet()
        var added: String? = null
        val importer = object : AbstractImporter() {
            override suspend fun canHandle(file: UserFile) = true
            override suspend fun importHabitsFromFile(file: UserFile) {
                val habit = app.modelFactory.buildHabit().apply { name = "가져오다 실패한 습관" }
                app.habitList.add(habit)
                added = habit.uuid
                habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL, "중간 기록"))
                error("The file ended early")
            }
        }
        var result = 0
        val file = JavaUserFile(File(context.cacheDir, "broken-import.db").toPath())
        ImportDataTask(importer, app.modelFactory, app.habitList, file) { result = it }.apply { doInBackground(); onPostExecute() }
        assertEquals(ImportDataTask.FAILED, result)
        assertNull(app.habitList.getByUUID(added))
        assertEquals(before, app.habitList.map { it.uuid }.toSet())
        val stored = DatabaseUtils.openDatabase().rawQuery("SELECT COUNT(*) FROM Habits WHERE uuid=?", arrayOf(added)).use { it.moveToFirst(); it.getInt(0) }
        assertEquals(0, stored)
    }
}
