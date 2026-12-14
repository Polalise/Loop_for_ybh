/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.ContentValues
import android.content.Intent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.hamcrest.Matcher
import org.hamcrest.Matchers.startsWith
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.Meal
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
    private val originalLocales = AppCompatDelegate.getApplicationLocales()

    @Before fun guard() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review")) { "Dedicated quality test application only" }
        setLocales(LocaleListCompat.forLanguageTags("en-US"))
    }

    @After fun cleanup() {
        created.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
        if (AppCompatDelegate.getApplicationLocales() != originalLocales) setLocales(originalLocales)
    }

    private fun setLocales(locales: LocaleListCompat) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { AppCompatDelegate.setApplicationLocales(locales) }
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
        store.writableDatabase.update("meals", ContentValues().apply { put("dirty", 0); put("version", 7) }, "id=?", arrayOf(id))
    }
    private fun launch() = ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", day))
    private fun openFood() {
        onView(withText(startsWith("정밀도 검증 식사 ·"))).perform(click())
        onView(withContentDescription(startsWith("정밀 음식 수정·삭제,"))).perform(click())
    }
    private fun enterNumber(label: String, value: String) {
        onView(withContentDescription(label)).perform(object : ViewAction {
            override fun getConstraints(): Matcher<View> = isAssignableFrom(EditText::class.java)
            override fun getDescription() = "Enter a number through the editor input connection"
            override fun perform(uiController: UiController, view: View) {
                val field = view as EditText
                val connection = checkNotNull(field.onCreateInputConnection(EditorInfo()))
                field.selectAll()
                assertTrue(connection.commitText(value, 1))
            }
        })
        onView(withContentDescription(label)).check(matches(withText(value)))
    }

    private fun assertRecordPreserved(before: Meal) {
        val after = store.get(before.id)!!
        assertEquals(before.payload.toString(), after.payload.toString())
        assertEquals(before.dirty, after.dirty)
        assertEquals(before.analysisId, after.analysisId)
        assertEquals(before.version, after.version)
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
            assertRecordPreserved(before)
        }
    }

    @Test fun germanFieldsDisplayFullPrecisionAndUnchangedApplyPreservesRecord() {
        setLocales(LocaleListCompat.forLanguageTags("de-DE"))
        val before = store.get(seed(123.45, 76.54321))!!
        launch().use {
            openFood()
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("123,45")))
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(matches(withText("76,54321")))
            enterNumber("먹은 양 (g)", "123,450")
            onView(withText("반영")).perform(click())
            assertRecordPreserved(before)
        }
    }

    @Test fun germanCommaAndUsDotInputsSaveBothValuesAndUpdateTotal() {
        for ((locale, separator) in listOf("de-DE" to ',', "en-US" to '.')) {
            setLocales(LocaleListCompat.forLanguageTags(locale))
            val id = seed(100.0, 50.0)
            launch().use {
                openFood()
                enterNumber("먹은 양 (g)", "123${separator}45")
                enterNumber("100g당 칼로리 (kcal)", "76${separator}54")
                onView(withText("반영")).perform(click())
                val edited = store.get(id)!!
                val food = edited.payload!!.getJSONArray("items").getJSONObject(0)
                assertEquals(123.45, food.getDouble("grams"), 0.0)
                assertEquals(76.54, food.getDouble("kcal_per_100g"), 0.0)
                assertEquals(94.48863, MealStore.total(edited.payload!!), 0.000001)
                assertFalse(edited.payload!!.getBoolean("confirmed"))
                assertTrue(edited.dirty)
                onView(withText("한 끼 합계 · 약 94.5 kcal")).check(matches(isDisplayed()))
            }
            store.writableDatabase.delete("meals", "id=?", arrayOf(id))
        }
    }

    @Test fun wrongSeparatorsAndOutOfRangeInputsDoNotSave() {
        setLocales(LocaleListCompat.forLanguageTags("de-DE"))
        val before = store.get(seed(100.0, 50.0))!!
        launch().use {
            openFood()
            for (value in listOf("1.234", "1,2,3", "10000,01", "-0,01")) {
                enterNumber("먹은 양 (g)", value)
                onView(withText("반영")).perform(click())
                onView(withText("0~10000g으로 입력해 주세요.")).check(matches(isDisplayed()))
                assertRecordPreserved(before)
            }
            enterNumber("먹은 양 (g)", "10000")
            for (value in listOf("76.54", "1000,01")) {
                enterNumber("100g당 칼로리 (kcal)", value)
                onView(withText("반영")).perform(click())
                onView(withText("0~1000 kcal로 입력해 주세요.")).check(matches(isDisplayed()))
                assertRecordPreserved(before)
            }
            enterNumber("100g당 칼로리 (kcal)", "0")
            onView(withText("반영")).perform(click())
            val food = store.get(before.id)!!.payload!!.getJSONArray("items").getJSONObject(0)
            assertEquals(10000.0, food.getDouble("grams"), 0.0)
            assertEquals(0.0, food.getDouble("kcal_per_100g"), 0.0)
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
