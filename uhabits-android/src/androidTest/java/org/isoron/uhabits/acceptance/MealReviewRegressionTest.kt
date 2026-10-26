/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.isoron.uhabits.meals.MealConflict
import org.isoron.uhabits.meals.MealStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

/** Uses private temporary databases; never changes the user's meals or PC pairing. */
class MealReviewRegressionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun isolated(block: (MealStore) -> Unit) {
        val file = File(context.cacheDir, "review-${UUID.randomUUID()}.db")
        val wrapper = object : ContextWrapper(context) {
            override fun getDatabasePath(name: String) = file
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase =
                SQLiteDatabase.openOrCreateDatabase(file, factory)
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?): SQLiteDatabase =
                SQLiteDatabase.openOrCreateDatabase(file.path, factory, handler)
        }
        val constructor = MealStore::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
        val store = constructor.newInstance(wrapper)
        try { block(store) } finally { store.close(); SQLiteDatabase.deleteDatabase(file) }
    }

    @Test fun backupLargerThan64MiBRoundTripsWithoutLoadingTheWholeFile() {
        val backup = File(context.cacheDir, "large-backup-${UUID.randomUUID()}.json")
        try {
            isolated { source ->
                val bytes = ByteArray(600000).apply { this[0] = 0xff.toByte(); this[1] = 0xd8.toByte(); this[2] = 0xff.toByte() }
                val photo = Base64.encodeToString(bytes, Base64.NO_WRAP)
                var lastId = ""
                repeat(84) {
                    lastId = source.create("2026-10-26")
                    source.save(lastId, source.get(lastId)!!.payload!!.put("photo", photo).put("title", "식사 $it"))
                }
                backup.outputStream().use { source.writeBackup(it) }
                assertTrue(backup.length() > 64L * 1024 * 1024)
                isolated { target ->
                    backup.inputStream().use { target.readBackup(it) }
                    target.readableDatabase.rawQuery("SELECT COUNT(*) FROM meals", null).use {
                        assertTrue(it.moveToFirst()); assertEquals(84, it.getInt(0))
                    }
                    assertEquals(photo, target.get(lastId)!!.payload!!.getString("photo"))
                    assertEquals("식사 83", target.get(lastId)!!.payload!!.getString("title"))
                    assertTrue(target.get(lastId)!!.dirty)
                }
            }
        } finally { backup.delete() }
    }

    @Test fun malformedOrTruncatedBackupRollsBackEarlierRecordsAndPreservesLegacyFormat() = isolated { store ->
        val id = store.create("2026-10-26")
        val original = store.get(id)!!.payload!!.toString()
        val legacy = store.backup()
        val changed = JSONObject(original).put("title", "changed")
        val row = JSONObject().put("id", id).put("payload", changed)
        val invalid = JSONObject(original).put("date", "invalid")
        val bad = JSONObject().put("format", "loop-meals-v1").put("meals", JSONArray().put(row)
            .put(JSONObject().put("id", UUID.randomUUID().toString()).put("payload", invalid)))
        val validText = JSONObject().put("format", "loop-meals-v1").put("meals", JSONArray().put(row)).toString()
        for (text in listOf(bad.toString(), validText.dropLast(1), validText + " trailing", validText.replace("loop-meals-v1", "unknown"))) {
            try {
                store.readBackup(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
                fail("Invalid backup accepted")
            } catch (_: Exception) { }
            assertEquals(original, store.get(id)!!.payload!!.toString())
        }
        store.save(id, null)
        store.readBackup(ByteArrayInputStream(legacy.toString().toByteArray(Charsets.UTF_8)))
        assertEquals(original, store.get(id)!!.payload!!.toString())
    }

    @Test fun receivingChangedPhotoRefreshesAnalysisIdButUnchangedPhotoKeepsIt() = isolated { store ->
        val id = store.create("2026-10-26")
        val method = MealStore::class.java.getDeclaredMethod("applyPage", JSONObject::class.java).apply { isAccessible = true }
        fun page(photo: String) {
            store.writableDatabase.execSQL("UPDATE meals SET dirty=0 WHERE id=?", arrayOf(id))
            val remote = JSONObject().put("id", id).put("version", 1)
                .put("payload", store.get(id)!!.payload!!.put("photo", photo))
            method.invoke(store, JSONObject().put("changes", JSONArray().put(remote)).put("cursor", 1))
        }
        val original = store.get(id)!!.analysisId
        page("first-photo")
        val first = store.get(id)!!.analysisId
        assertNotEquals(original, first)
        page("first-photo")
        assertEquals(first, store.get(id)!!.analysisId)
        page("second-photo")
        assertNotEquals(first, store.get(id)!!.analysisId)
    }

    @Test fun conflictResolutionRefreshesAnalysisIdOnlyWhenChoosingADifferentPhoto() = isolated { store ->
        val id = store.create("2026-10-26")
        val original = store.get(id)!!.analysisId
        val remote = JSONObject().put("version", 4).put("payload", store.get(id)!!.payload!!.put("photo", "remote-photo"))
        store.resolve(MealConflict(id, remote), true)
        assertEquals(original, store.get(id)!!.analysisId)
        store.resolve(MealConflict(id, remote), false)
        val updated = store.get(id)!!.analysisId
        assertNotEquals(original, updated)
        assertEquals("remote-photo", store.get(id)!!.payload!!.getString("photo"))
        store.resolve(MealConflict(id, remote), false)
        assertEquals(updated, store.get(id)!!.analysisId)
    }
}
