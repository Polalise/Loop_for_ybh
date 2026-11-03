/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ApplicationProvider
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.MealActivity
import org.isoron.uhabits.meals.MealConflict
import org.isoron.uhabits.meals.MealStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.SequenceInputStream
import java.util.UUID

/** Run in the isolated PR review package. No pairing, network, or incumbent record changes. */
class MealPr20RegressionTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val store = MealStore.get(context)
    private val ids = mutableListOf<String>()
    private val day = "2041-02-03"
    @After fun clean() { ids.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) } }
    private fun seed(): String = store.create(day).also { id ->
        ids.add(id)
        store.save(id, store.get(id)!!.payload!!.put("title", "PR20 meal").put("confirmed", true).put("items", JSONArray().put(
            JSONObject().put("name", "rice").put("grams", 150.24).put("kcal_per_100g", 123.456).put("source", "original source"))))
    }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun dialog(a: MealActivity) = MealActivity::class.java.getDeclaredField("editorDialog").apply { isAccessible = true }.get(a) as AlertDialog
    private fun fields(a: MealActivity) = views(dialog(a).findViewById(android.R.id.content)!!).filterIsInstance<EditText>()
    private fun openFood(a: MealActivity, id: String) {
        views(a.findViewById(android.R.id.content)).filterIsInstance<TextView>().first { it.text.toString().startsWith("PR20 meal") }.performClick()
        MealActivity::class.java.getDeclaredMethod("editFood", String::class.java, Integer::class.java, Bundle::class.java).apply { isAccessible = true }.invoke(a, id, 0, null)
    }
    private fun launch() = ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", day))

    @Test fun openingAndRenamingFoodPreservesExactNumbersAndNoOpConfirmation() {
        val id = seed()
        launch().use { scenario ->
            scenario.onActivity { a -> openFood(a, id) }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { a ->
                assertEquals("150.24", fields(a)[1].text.toString())
                assertEquals("123.456", fields(a)[2].text.toString())
                dialog(a).getButton(-1).performClick()
                assertTrue(store.get(id)!!.payload!!.getBoolean("confirmed"))
                MealActivity::class.java.getDeclaredMethod("editFood", String::class.java, Integer::class.java, Bundle::class.java).apply { isAccessible = true }.invoke(a, id, 0, null)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { a ->
                fields(a)[0].setText("renamed rice")
                dialog(a).getButton(-1).performClick()
                val food = store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(0)
                assertEquals("renamed rice", food.getString("name"))
                assertEquals(150.24, food.getDouble("grams"), 0.0)
                assertEquals(123.456, food.getDouble("kcal_per_100g"), 0.0)
            }
        }
    }

    @Test fun foodDraftErrorsAndSelectionSurviveActivityRecreation() {
        val id = seed()
        launch().use { scenario ->
            scenario.onActivity { a -> openFood(a, id) }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { a ->
                fields(a)[0].setText("draft food")
                fields(a)[1].setText("10001")
                dialog(a).getButton(-1).performClick()
                fields(a)[1].setSelection(1, 4)
                assertTrue(dialog(a).isShowing)
            }
            scenario.recreate()
            scenario.onActivity { a ->
                val restored = MealActivity::class.java.getDeclaredField("editorDialog").apply { isAccessible = true }.get(a)
                assertNotNull("Restored editor absent; screen=" + views(a.findViewById(android.R.id.content)).filterIsInstance<TextView>().map { it.text.toString() }, restored)
                assertEquals("draft food", fields(a)[0].text.toString())
                assertEquals("10001", fields(a)[1].text.toString())
                assertEquals(1, fields(a)[1].selectionStart)
                assertEquals(4, fields(a)[1].selectionEnd)
                assertTrue(views(dialog(a).findViewById(android.R.id.content)!!).filterIsInstance<TextView>().any { it.tag == "loop-a-field-error" && it.visibility == View.VISIBLE })
                fields(a)[1].setText("150.24")
                dialog(a).getButton(-1).performClick()
                assertEquals("draft food", store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(0).getString("name"))
            }
        }
    }

    @Test fun titleDraftSurvivesRecreationAndDismissedDraftDoesNotReturn() {
        val id = seed()
        launch().use { scenario ->
            scenario.onActivity { a ->
                openFood(a, id); dialog(a).dismiss()
                MealActivity::class.java.getDeclaredMethod("editTitle", String::class.java, Bundle::class.java).apply { isAccessible = true }.invoke(a, id, null)
                fields(a).single().setText("draft title")
            }
            scenario.recreate()
            scenario.onActivity { a ->
                assertEquals("draft title", fields(a).single().text.toString())
                dialog(a).getButton(-1).performClick()
                assertEquals("draft title", store.get(id)!!.payload!!.getString("title"))
            }
            scenario.recreate()
            scenario.onActivity { a ->
                assertNull(MealActivity::class.java.getDeclaredField("editorDialog").apply { isAccessible = true }.get(a))
            }
        }
    }

    @Test fun remotePhotoChangesRotateAnalysisIdButIdenticalPhotosAndLocalChoiceDoNot() {
        val id = seed()
        fun remote(photo: String) = JSONObject().put("id", id).put("version", 2).put("payload", JSONObject(store.get(id)!!.payload.toString()).put("photo", photo))
        val original = store.get(id)!!.analysisId
        store.resolve(MealConflict(id, remote("A")), true)
        assertEquals(original, store.get(id)!!.analysisId)
        store.resolve(MealConflict(id, remote("A")), false)
        val changed = store.get(id)!!.analysisId
        assertNotEquals(original, changed)
        store.resolve(MealConflict(id, remote("A")), false)
        assertEquals(changed, store.get(id)!!.analysisId)
        val apply = MealStore::class.java.getDeclaredMethod("applyPage", JSONObject::class.java).apply { isAccessible = true }
        fun page(photo: String) = JSONObject().put("changes", JSONArray().put(remote(photo))).put("cursor", 2)
        apply.invoke(store, page("A"))
        assertEquals(changed, store.get(id)!!.analysisId)
        apply.invoke(store, page("B"))
        assertNotEquals(changed, store.get(id)!!.analysisId)
    }

    @Test fun streamedPhotoBackupOver64MiBRoundTripsAndLateInvalidInputRollsBack() {
        val dbFile = File(context.cacheDir, "pr20-${UUID.randomUUID()}.db")
        val isolatedContext = object : ContextWrapper(context) {
            override fun getDatabasePath(name: String) = dbFile
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?) = SQLiteDatabase.openOrCreateDatabase(dbFile, factory)
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?) = SQLiteDatabase.openOrCreateDatabase(dbFile.path, factory, handler)
        }
        val isolated = MealStore::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(isolatedContext)
        val backup = File(context.cacheDir, "pr20-${UUID.randomUUID()}.json")
        try {
            val bytes = ByteArray(600000).apply { this[0] = 0xff.toByte(); this[1] = 0xd8.toByte(); this[2] = 0xff.toByte() }
            val photo = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            var first = ""
            repeat(90) {
                val id = isolated.create(day); if (first.isEmpty()) first = id
                isolated.save(id, isolated.get(id)!!.payload!!.put("photo", photo))
            }
            backup.outputStream().use { isolated.writeBackup(it) }
            assertTrue(backup.length() > 64L * 1024 * 1024)
            isolated.writableDatabase.delete("meals", null, null)
            backup.inputStream().use { isolated.readBackup(it) }
            isolated.readableDatabase.rawQuery("SELECT COUNT(*) FROM meals", null).use { it.moveToFirst(); assertEquals(90, it.getInt(0)) }
            assertEquals(photo, isolated.get(first)!!.payload!!.getString("photo"))
            isolated.save(first, isolated.get(first)!!.payload!!.put("title", "must survive rollback"))
            try {
                SequenceInputStream(backup.inputStream(), ByteArrayInputStream(" invalid trailing data".toByteArray())).use { isolated.readBackup(it) }
                fail("Invalid trailing input accepted")
            } catch (_: Exception) { }
            assertEquals("must survive rollback", isolated.get(first)!!.payload!!.getString("title"))
        } finally {
            isolated.close(); SQLiteDatabase.deleteDatabase(dbFile); backup.delete()
        }
    }
}
