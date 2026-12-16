/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.util.Base64
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import org.hamcrest.Matchers.startsWith
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.Meal
import org.isoron.uhabits.meals.MealActivity
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream

class MealDateTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val store by lazy { MealStore.get(context) }
    private var mealId: String? = null
    private val originalDate = "2045-06-17"
    private val nextDate = "2045-06-18"
    private val title = "날짜 검증 식사"

    @Before fun guard() {
        require(context.packageName == "org.isoron.uhabits.quality")
        assertFalse("This test requires a disconnected PC", PcSync.get(context).isConfigured)
    }

    @After fun cleanup() {
        mealId?.let { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
    }

    @Test fun confirmingSameDatePreservesConfirmedMealAndDailyTotal() {
        val before = seed()
        launch().use {
            openDatePicker()
            tapCalendarDay(originalDate)
            confirmDate()
            assertStored(before, originalDate, confirmed = true, dirty = false)
            returnToDiary()
            assertDailyTotal(originalDate, 165)
        }
    }

    @Test fun cancellingChangedSelectionPreservesConfirmedMealAndDailyTotal() {
        val before = seed()
        launch().use {
            openDatePicker()
            tapCalendarDay(nextDate)
            pressBack()
            assertStored(before, originalDate, confirmed = true, dirty = false)
            returnToDiary()
            assertDailyTotal(originalDate, 165)
        }
    }

    @Test fun confirmingDifferentDateMovesMealAndRequiresConfirmationForNewDailyTotal() {
        val before = seed()
        launch().use {
            openDatePicker()
            tapCalendarDay(nextDate)
            confirmDate()
            assertStored(before, nextDate, confirmed = false, dirty = true)
            returnToDiary()
            assertDailyTotal(nextDate, 0)
            onView(withContentDescription("이전 식사 날짜")).perform(click())
            assertDailyTotal(originalDate, 0)
            onView(withContentDescription("다음 식사 날짜")).perform(click())
            openMeal()
            onView(withText("확인하고 식사 저장")).perform(click())
            assertStored(before, nextDate, confirmed = true, dirty = true)
            assertDailyTotal(nextDate, 165)
        }
    }

    private fun seed(): Meal {
        val id = store.create(originalDate)
        mealId = id
        val photo = ByteArrayOutputStream().use { output ->
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            try {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
            } finally {
                bitmap.recycle()
            }
            Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        }
        val items = JSONArray().put(
            JSONObject()
                .put("name", "합성 음식")
                .put("grams", 150)
                .put("kcal_per_100g", 110)
                .put("source", "테스트")
        )
        val payload = checkNotNull(store.get(id)?.payload)
            .put("title", title)
            .put("photo", photo)
            .put("items", items)
            .put("note", "합성 메모")
            .put("confirmed", true)
        store.save(id, payload)
        val acknowledged = ContentValues().apply {
            put("dirty", 0)
            put("version", 7)
        }
        store.writableDatabase.update("meals", acknowledged, "id=?", arrayOf(id))
        return checkNotNull(store.get(id))
    }

    private fun launch() = ActivityScenario.launch<MealActivity>(
        Intent(context, MealActivity::class.java).putExtra("date", originalDate)
    )

    private fun openMeal() {
        onView(withText(startsWith("$title ·"))).perform(scrollTo(), click())
    }

    private fun openDatePicker() {
        assertDailyTotal(originalDate, 165)
        openMeal()
        onView(withText("2045년 6월 17일")).perform(click())
    }

    private fun tapCalendarDay(date: String) {
        onView(withContentDescription(startsWith("$date "))).perform(click())
    }

    private fun confirmDate() {
        onView(withId(android.R.id.button1)).perform(click())
    }

    private fun returnToDiary() {
        onView(withContentDescription("목록으로 · 임시 저장 유지")).perform(click())
    }

    private fun assertDailyTotal(date: String, kcal: Int) {
        onView(withContentDescription("식사 날짜 선택, $date")).check(matches(isDisplayed()))
        onView(withText("확인한 식사 합계 · 약 $kcal kcal")).check(matches(isDisplayed()))
    }

    private fun assertStored(before: Meal, date: String, confirmed: Boolean, dirty: Boolean) {
        val after = checkNotNull(store.get(before.id))
        val expected = JSONObject(before.payload.toString()).put("date", date).put("confirmed", confirmed)
        // MealStore.save marks even identical payloads dirty.
        assertEquals(dirty, after.dirty)
        assertEquals(before.version, after.version)
        assertEquals(before.analysisId, after.analysisId)
        assertEquals(expected.toString(), after.payload.toString())
    }
}
