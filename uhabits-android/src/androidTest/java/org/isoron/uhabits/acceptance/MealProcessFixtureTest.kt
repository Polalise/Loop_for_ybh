/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.ContentValues
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** Host-driven process-death probe. Never kill the app from inside instrumentation. */
class MealProcessFixtureTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val marker get() = File(context.filesDir, "quality-meal-process-fixture.json")
    private val arguments get() = InstrumentationRegistry.getArguments()

    private fun guard() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(!PcSync.get(context).isConfigured)
    }

    @Test fun prepareFixture() {
        assumeTrue(arguments.getString("process_probe") == "prepare")
        guard()
        check(!marker.exists()) { "Remove the previous owned probe fixture before preparing another" }
        val store = MealStore.get(context)
        val id = store.create(LocalDate.now().toString())
        try {
            store.save(
                id,
                store.get(id)!!.payload!!.put("title", "프로세스 복원 검증 식사").put("confirmed", true).put(
                    "items",
                    JSONArray().put(
                        JSONObject().put("name", "프로세스 검증 음식").put("grams", 123.45).put("kcal_per_100g", 75.125).put("source", "합성 검증")
                    )
                )
            )
            store.writableDatabase.update("meals", ContentValues().apply { put("dirty", 0) }, "id=?", arrayOf(id))
            val meal = store.get(id)!!
            marker.writeText(
                JSONObject().put("id", id).put("payload", meal.payload).put("dirty", meal.dirty)
                    .put("analysis_id", meal.analysisId).put("version", meal.version).toString()
            )
        } catch (error: Throwable) {
            store.writableDatabase.delete("meals", "id=?", arrayOf(id))
            throw error
        }
    }

    @Test fun verifyAndRemoveFixture() {
        assumeTrue(arguments.getString("process_probe") == "verify")
        guard()
        val original = JSONObject(marker.readText())
        val store = MealStore.get(context)
        val id = original.getString("id")
        try {
            val actual = store.get(id)!!
            assertEquals(original.getJSONObject("payload").toString(), actual.payload.toString())
            assertEquals(original.getBoolean("dirty"), actual.dirty)
            assertEquals(original.getString("analysis_id"), actual.analysisId)
            assertEquals(original.getLong("version"), actual.version)
        } finally {
            store.writableDatabase.delete("meals", "id=?", arrayOf(id))
            check(marker.delete())
        }
    }
}
