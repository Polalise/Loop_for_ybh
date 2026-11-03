/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.MealPhotos
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.isoron.uhabits.sync.SyncMerge
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Opt-in real API acceptance test. Requires explicit image/HTTPS fixture provisioning. */
class MealUploadedImagesTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private fun isolated(file: File): MealStore {
        val wrapper = object : ContextWrapper(context) {
            override fun getDatabasePath(name: String) = file
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(file, factory)
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?): SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(file.path, factory, handler)
        }
        return MealStore::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(wrapper)
    }

    @Test fun suppliedPhotosAnalyzeCorrectSaveRoundTripAndDelete() {
        val folder = File(context.getExternalFilesDir(null), "meal-user-tests")
        val manifest = File(folder, "manifest.json")
        val pairing = File(context.getExternalFilesDir(null), "meal-test-connection.json")
        assumeTrue("User-image live API fixture not provisioned", manifest.exists() && pairing.exists())
        val cases = JSONArray(manifest.readText())
        val results = JSONArray()
        val report = File(folder, "results.json")
        val pairingFile = File(context.noBackupFilesDir, "pc-sync.json")
        val original = if (pairingFile.exists()) pairingFile.readBytes() else null
        val firstFile = File(context.cacheDir, "meal-user-first.db")
        val secondFile = File(context.cacheDir, "meal-user-second.db")
        val first = isolated(firstFile)
        val second = isolated(secondFile)
        val ids = mutableListOf<String>()
        val sync = PcSync.get(context)
        var passed = 0
        try {
            runBlocking {
                sync.disconnect(); sync.configure(pairing.readText())
                for (index in 0 until cases.length()) {
                    val case = cases.getJSONObject(index)
                    val result = JSONObject().put("case", case.getInt("case")).put("source_file", case.getString("original"))
                    val start = SystemClock.elapsedRealtime()
                    try {
                        val file = File(folder, case.getString("file"))
                        val uri = FileProvider.getUriForFile(context, context.packageName, file)
                        val photo = MealPhotos.prepare(context, uri)
                        val raw = Base64.decode(photo, Base64.NO_WRAP)
                        val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                        assertTrue(raw.size <= 600000)
                        assertTrue(bitmap.width <= 1024 && bitmap.height <= 1024)
                        result.put("jpeg_bytes", raw.size).put("width", bitmap.width).put("height", bitmap.height)
                        bitmap.recycle()
                        val request = JSONObject().put("request_id", case.getString("request_id")).put("photo", photo)
                        val analysis = sync.mealRequest("/v1/meals/analyze", request)
                        result.put("analysis", analysis)
                        // Preserve progress before subsequent checks; a later run reuses this request ID.
                        File(folder, "analysis-${case.getInt("case")}.json").writeText(analysis.toString())
                        File(folder, "photo-${case.getInt("case")}.b64").writeText(photo)
                        assertTrue(analysis.getJSONArray("items").length() > 0)
                        val id = first.create("2026-10-26"); ids.add(id)
                        val payload = first.get(id)!!.payload!!.put("title", "첨부 이미지 ${case.getInt("case")}")
                            .put("photo", photo).put("items", JSONArray(analysis.getJSONArray("items").toString())).put("note", analysis.getString("note"))
                        MealStore.validate(payload)
                        assertEquals(analysis.getDouble("total_kcal"), MealStore.total(payload), 0.11)
                        val half = JSONObject(payload.toString())
                        val foods = half.getJSONArray("items")
                        for (i in 0 until foods.length()) foods.getJSONObject(i).let { it.put("grams", it.getDouble("grams") / 2) }
                        assertEquals(MealStore.total(payload) / 2, MealStore.total(half), 0.001)
                        first.save(id, half)
                        assertFalse(first.get(id)!!.payload!!.getBoolean("confirmed"))
                        first.save(id, payload.put("confirmed", true))
                        first.synchronize(sync)
                        assertFalse(first.get(id)!!.dirty)
                        second.synchronize(sync)
                        val restored = second.get(id)!!.payload!!
                        assertEquals(photo, restored.getString("photo"))
                        assertEquals(MealStore.total(payload), MealStore.total(restored), 0.001)
                        assertTrue(restored.getBoolean("confirmed"))
                        val cached = sync.mealRequest("/v1/meals/analyze", request)
                        assertEquals(SyncMerge.canonical(analysis), SyncMerge.canonical(cached))
                        result.put("status", "passed").put("checks", "preprocess, live analysis, numeric validation, half-portion recalculation, draft/confirmation, upload, second-client download/photo equality, request-id cache")
                        passed++
                    } catch (error: Throwable) {
                        result.put("status", "failed").put("error", (error.javaClass.simpleName + ": " + error.message).take(500))
                    }
                    result.put("elapsed_ms", SystemClock.elapsedRealtime() - start)
                    results.put(result); report.writeText(results.toString(2))
                }
                ids.forEach { first.save(it, null) }
                first.synchronize(sync); second.synchronize(sync)
                ids.forEach { assertNull(second.get(it)!!.payload) }
                File(folder, "deletion-check.json").writeText(JSONObject().put("deleted_records", ids.size).put("second_client_tombstones", true).toString())
            }
            assertEquals("See meal-user-tests/results.json for per-photo results", cases.length(), passed)
        } finally {
            first.close(); second.close()
            SQLiteDatabase.deleteDatabase(firstFile); SQLiteDatabase.deleteDatabase(secondFile)
            runBlocking { sync.disconnect() }
            if (original == null) pairingFile.delete() else pairingFile.writeBytes(original)
        }
    }
}
