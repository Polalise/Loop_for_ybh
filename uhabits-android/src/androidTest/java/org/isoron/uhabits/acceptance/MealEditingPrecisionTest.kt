/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.ContentValues
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.hamcrest.Matchers.startsWith
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.MealActivity
import org.isoron.uhabits.meals.MealStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Dedicated test app only. Synthetic local records; no personal app or server access. */
class MealEditingPrecisionTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val store by lazy { MealStore.get(context) }
    private val created = mutableListOf<String>()
    private val day = "2045-06-17"

    @Before fun guard() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review")) { "Dedicated quality test application only" }
    }

    @After fun cleanup() {
        created.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
    }
    private fun seed(grams: Double, density: Double): String = store.create(day).also { id ->
        created.add(id)
        val payload = store.get(id)!!.payload!!
            .put("title", "정밀도 검증 식사").put("confirmed", true)
            .put(
                "items",
                JSONArray().put(
                    JSONObject().put("name", "정밀 음식")
                        .put("grams", grams).put("kcal_per_100g", density).put("source", "검증 fixture")
                )
            )
        store.save(id, payload)
        store.writableDatabase.update("meals", ContentValues().apply { put("dirty", 0) }, "id=?", arrayOf(id))
    }
    private fun launch() = ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", day))
    private fun openFood() {
        onView(withText(startsWith("정밀도 검증 식사 ·"))).perform(click())
        onView(withContentDescription(startsWith("정밀 음식 수정·삭제,"))).perform(click())
    }
    private fun shot(name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertTrue(
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(
                File(context.getExternalFilesDir(null), "quality-$name.png")
            )
        )
    }

    @Test fun fractionalInputsAndUnchangedApplyPreserveFullRecord() {
        val id = seed(123.45, 76.54)
        val before = store.get(id)!!
        launch().use {
            openFood()
            shot("fractional-editor")
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("123.45")))
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(matches(withText("76.54")))
            onView(withText("반영")).perform(click())
            assertEquals(before.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(before.dirty, store.get(id)!!.dirty)
            assertEquals(before.analysisId, store.get(id)!!.analysisId)
            assertEquals(before.version, store.get(id)!!.version)
        }
    }

    @Test fun unchangedIntegerFoodRemainsConfirmedAcrossReentry() {
        val id = seed(100.0, 165.0)
        val before = store.get(id)!!
        launch().use { scenario ->
            openFood()
            onView(withText("반영")).perform(click())
            onView(withContentDescription("목록으로 · 임시 저장 유지")).perform(click())
            shot("unchanged-diary")
            assertTrue("Unchanged food must remain confirmed", store.get(id)!!.payload!!.getBoolean("confirmed"))
            assertFalse("Unchanged food must not queue a new sync write", store.get(id)!!.dirty)
            onView(withText("확인한 식사 합계 · 약 165 kcal")).check(matches(isDisplayed()))
            scenario.recreate()
            openFood()
            onView(withText("취소")).perform(click())
            assertEquals(before.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(before.analysisId, store.get(id)!!.analysisId)
        }
    }

    @Test fun realEditsInvalidateConfirmationAndCancelPreservesState() {
        val id = seed(125.0, 75.125)
        launch().use {
            openFood()
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("150.25"))
            onView(withText("반영")).perform(click())
            val edited = store.get(id)!!
            val food = edited.payload!!.getJSONArray("items").getJSONObject(0)
            assertEquals(150.25, food.getDouble("grams"), 0.0)
            assertEquals(75.125, food.getDouble("kcal_per_100g"), 0.0)
            assertEquals("검증 fixture", food.getString("source"))
            assertFalse(edited.payload!!.getBoolean("confirmed"))
            assertTrue(edited.dirty)
            onView(withContentDescription(startsWith("정밀 음식 수정·삭제,"))).perform(click())
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("999"))
            onView(withText("취소")).perform(click())
            assertEquals(edited.payload.toString(), store.get(id)!!.payload.toString())
        }
    }
}
