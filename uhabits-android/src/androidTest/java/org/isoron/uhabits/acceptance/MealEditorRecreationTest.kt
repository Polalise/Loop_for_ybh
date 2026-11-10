/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.ContentValues
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.hamcrest.Matchers.startsWith
import org.isoron.uhabits.HabitsApplication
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
import java.io.File

class MealEditorRecreationTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val store by lazy { MealStore.get(context) }
    private val created = mutableListOf<String>()
    private val day = "2046-08-09"
    private var initialTheme = 0
    private var owned = false

    @Before fun isolate() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(!PcSync.get(context).isConfigured) { "Local editor regression must not use a server" }
        initialTheme = context.component.preferences.theme
        owned = true
        context.component.preferences.theme = when (InstrumentationRegistry.getArguments().getString("ui_theme")) {
            "dark" -> org.isoron.uhabits.core.ui.ThemeSwitcher.THEME_DARK
            "light" -> org.isoron.uhabits.core.ui.ThemeSwitcher.THEME_LIGHT
            else -> initialTheme
        }
    }

    @After fun cleanup() {
        if (!owned) return
        context.component.preferences.theme = initialTheme
        created.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
    }

    private fun seed(): String = store.create(day).also { id ->
        created.add(id)
        store.save(
            id,
            store.get(id)!!.payload!!.put("title", "회전 검증 식사").put("confirmed", true).put(
                "items",
                JSONArray().put(
                    JSONObject().put("name", "회전 음식").put("grams", 123.45).put("kcal_per_100g", 75.125).put("source", "검증용 원본")
                )
            )
        )
        store.writableDatabase.update("meals", ContentValues().apply { put("dirty", 0) }, "id=?", arrayOf(id))
    }

    /** LoopA shows a field error as a visible caption under the field (LoopA.fieldError), not EditText.setError. */
    private fun hasFieldError(message: String) = object : org.hamcrest.TypeSafeMatcher<android.view.View>() {
        override fun describeTo(description: org.hamcrest.Description) {
            description.appendText("a visible field error caption \"$message\"")
        }
        override fun matchesSafely(view: android.view.View): Boolean {
            val caption = (view.parent as? android.view.ViewGroup)?.findViewWithTag<android.widget.TextView>("loop-a-field-error")
            return caption != null && caption.visibility == android.view.View.VISIBLE && caption.text.toString() == message
        }
    }

    /**
     * A dialog restored by recreation can still be animating in when Espresso looks at it; clicks need the
     * button at least 90% on screen. Waits for that instead of turning animations off on the device.
     */
    private fun awaitFullyShown(text: String) {
        val end = android.os.SystemClock.uptimeMillis() + 3000
        while (true) {
            try {
                onView(withText(text)).check(matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayingAtLeast(90)))
                return
            } catch (e: Throwable) {
                if (e !is AssertionError && e !is androidx.test.espresso.NoMatchingViewException) throw e
                if (android.os.SystemClock.uptimeMillis() > end) throw e
                android.os.SystemClock.sleep(50)
            }
        }
    }

    private fun launch() = ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", day))
    private fun openMeal() = onView(withText(startsWith("회전 검증 식사 ·"))).perform(click())
    private fun openFood() = onView(withContentDescription(startsWith("회전 음식 수정·삭제,"))).perform(scrollTo(), click())
    private fun openTitle() = onView(withContentDescription(startsWith("식사 이름 변경,"))).perform(scrollTo(), click())
    private fun openFirstMatchingFoodIcon(scenario: ActivityScenario<MealActivity>) {
        fun descendants(view: android.view.View): List<android.view.View> = listOf(view) +
            if (view is android.view.ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
        var first: android.view.View? = null
        scenario.onActivity { activity ->
            first = descendants(activity.findViewById(android.R.id.content)).first {
                it.contentDescription == "회전 음식 수정·삭제"
            }
        }
        // Rendered traversal order follows items[index]; accessibility searches only see visible twins.
        onView(org.hamcrest.Matchers.sameInstance(first!!)).perform(scrollTo(), click())
    }
    private fun assertTouchSize(label: String) {
        onView(withText(label)).check { view, missing ->
            if (missing != null) throw missing
            val minimum = (48 * view.resources.displayMetrics.density).toInt()
            assertTrue("$label touch height", view.height >= minimum)
            assertTrue("$label touch width", view.width >= minimum)
        }
    }
    private fun assertInputTouchSize(description: String) {
        onView(withContentDescription(description)).check { view, missing ->
            if (missing != null) throw missing
            val minimum = (48 * view.resources.displayMetrics.density).toInt()
            assertTrue("$description touch height", view.height >= minimum)
            assertTrue("$description touch width", view.width >= minimum)
        }
    }
    private fun shot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val stage = InstrumentationRegistry.getArguments().getString("capture_stage") ?: "recreation"
        assertTrue(UiDevice.getInstance(instrumentation).takeScreenshot(File(context.getExternalFilesDir(null), "meal-editor-$stage-$name.png")))
    }

    @Test fun foodDraftSurvivesRecreationAndCancelKeepsConfirmedRecord() {
        val id = seed()
        val original = store.get(id)!!
        launch().use { scenario ->
            openMeal(); openFood()
            listOf("음식 이름", "먹은 양 (g)", "100g당 칼로리 (kcal)").forEach(::assertInputTouchSize)
            onView(withContentDescription("음식 이름")).perform(replaceText("입력 중인 음식 이름"))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("150.250"))
            shot("food-before-recreate")
            scenario.recreate()
            shot("food-after-recreate")
            onView(withContentDescription("음식 이름")).check(matches(withText("입력 중인 음식 이름")))
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("150.250")))
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(matches(withText("75.125")))
            shot("food-restored")
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            val autoRotate = android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.ACCELEROMETER_ROTATION,
                0
            )
            try {
                device.setOrientationLeft()
                assertTrue("Physical display must enter landscape", device.displayWidth > device.displayHeight)
                onView(withContentDescription("먹은 양 (g)")).check(matches(withText("150.250")))
                onView(withContentDescription("100g당 칼로리 (kcal)")).perform(scrollTo()).check(matches(withText("75.125")))
                listOf("삭제", "취소", "반영").forEach(::assertTouchSize)
                shot("food-landscape")
            } finally {
                device.setOrientationNatural()
                if (autoRotate == 1) device.unfreezeRotation() else device.freezeRotation()
            }
            assertTrue("Physical display must return to portrait", device.displayHeight > device.displayWidth)
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("150.250")))
            shot("food-portrait-after-rotation")
            onView(withText("취소")).perform(click())
            assertEquals(original.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(original.dirty, store.get(id)!!.dirty)
            assertEquals(original.analysisId, store.get(id)!!.analysisId)
            assertEquals(original.version, store.get(id)!!.version)
            scenario.recreate()
            onView(withContentDescription("먹은 양 (g)")).check(doesNotExist())
            openFood()
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("123.45")))
            onView(withText("반영")).perform(click())
            assertEquals(original.payload.toString(), store.get(id)!!.payload.toString())
            assertFalse(store.get(id)!!.dirty)
        }
    }

    @Test fun titleDraftSurvivesRecreationAndUnchangedSaveIsNoOp() {
        val id = seed()
        val original = store.get(id)!!
        launch().use { scenario ->
            openMeal(); openTitle()
            onView(withContentDescription("식사 이름")).perform(replaceText("작성 중인 저녁 식사 이름"))
            shot("title-before-recreate")
            scenario.recreate()
            shot("title-after-recreate")
            onView(withContentDescription("식사 이름")).check(matches(withText("작성 중인 저녁 식사 이름")))
            onView(withText("취소")).perform(click())
            assertEquals(original.payload.toString(), store.get(id)!!.payload.toString())
            openTitle()
            onView(withText("저장")).perform(click())
            assertEquals(original.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(original.dirty, store.get(id)!!.dirty)
            assertEquals(original.analysisId, store.get(id)!!.analysisId)
            assertEquals(original.version, store.get(id)!!.version)
        }
    }

    @Test fun restoredApplyPreservesUntouchedDensityAndInvalidatesConfirmation() {
        val id = seed()
        launch().use { scenario ->
            openMeal(); openFood()
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("150.250"))
            scenario.recreate()
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("150.250")))
            awaitFullyShown("반영")
            onView(withText("반영")).perform(click())
            val meal = store.get(id)!!
            val food = meal.payload!!.getJSONArray("items").getJSONObject(0)
            assertEquals(150.25, food.getDouble("grams"), 0.0)
            assertEquals(75.125, food.getDouble("kcal_per_100g"), 0.0)
            assertEquals("검증용 원본", food.getString("source"))
            assertFalse(meal.payload!!.getBoolean("confirmed"))
            assertTrue(meal.dirty)
        }
    }

    @Test fun newFoodDraftRetainsValidationAndOnlySavesOnExplicitApply() {
        val id = seed()
        launch().use { scenario ->
            openMeal()
            onView(withText("음식 직접 입력")).perform(scrollTo(), click())
            onView(withContentDescription("음식 이름")).perform(replaceText("새로 추가할 음식"))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("10001"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("150.750"))
            onView(withText("반영")).perform(click())
            onView(withContentDescription("먹은 양 (g)")).check(matches(hasFieldError("0~10000g으로 입력해 주세요.")))
            scenario.recreate()
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("10001")))
            onView(withContentDescription("먹은 양 (g)")).check(matches(hasFieldError("0~10000g으로 입력해 주세요.")))
            assertEquals(1, store.get(id)!!.payload!!.getJSONArray("items").length())
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("80.50"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("1001"))
            onView(withText("반영")).perform(click())
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(matches(hasFieldError("0~1000 kcal로 입력해 주세요.")))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("150.750"))
            onView(withContentDescription("음식 이름")).check(matches(withText("새로 추가할 음식")))
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("80.50")))
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(matches(withText("150.750")))
            shot("new-food-valid")
            onView(withText("반영")).perform(click())
            shot("new-food-after-apply")
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(doesNotExist())
            val payload = store.get(id)!!.payload!!
            assertEquals(2, payload.getJSONArray("items").length())
            val food = payload.getJSONArray("items").getJSONObject(1)
            assertEquals(80.5, food.getDouble("grams"), 0.0)
            assertEquals(150.75, food.getDouble("kcal_per_100g"), 0.0)
            assertFalse(payload.getBoolean("confirmed"))
        }
    }

    @Test fun changedFoodTargetIsNotOverwrittenByRestoredDraft() {
        val id = seed()
        launch().use { scenario ->
            openMeal(); openFood()
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("300.500"))
            val replacement = store.get(id)!!.payload!!.put(
                "items",
                JSONArray().put(
                    JSONObject()
                        .put("name", "교체된 검증 음식").put("grams", 99).put("kcal_per_100g", 99).put("source", "검증용 외부 변경")
                )
            )
            store.save(id, replacement)
            val original = store.get(id)!!
            scenario.recreate()
            onView(withContentDescription("먹은 양 (g)")).check(doesNotExist())
            onView(withText("음식 정보가 변경되어 편집창을 닫았어요. 현재 기록을 확인해 주세요.")).check(matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayed()))
            assertEquals(original.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(original.dirty, store.get(id)!!.dirty)
            assertEquals(original.analysisId, store.get(id)!!.analysisId)
        }
    }

    @Test fun backDismissesRestoredDraftWithoutWriting() {
        val id = seed()
        val original = store.get(id)!!
        launch().use { scenario ->
            openMeal(); openFood()
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("222.500"))
            scenario.recreate()
            androidx.test.espresso.Espresso.pressBack()
            onView(withContentDescription("먹은 양 (g)")).check(doesNotExist())
            val actual = store.get(id)!!
            assertEquals(original.payload.toString(), actual.payload.toString())
            assertEquals(original.dirty, actual.dirty)
            assertEquals(original.analysisId, actual.analysisId)
            assertEquals(original.version, actual.version)
            scenario.recreate()
            onView(withContentDescription("먹은 양 (g)")).check(doesNotExist())
        }
    }

    @Test fun deletedMealIsNotResurrectedByRestoredDraft() {
        val id = seed()
        launch().use { scenario ->
            openMeal(); openFood()
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("222.500"))
            store.save(id, null)
            val tombstone = store.get(id)!!
            scenario.recreate()
            onView(withContentDescription("먹은 양 (g)")).check(doesNotExist())
            val actual = store.get(id)!!
            org.junit.Assert.assertNull(actual.payload)
            assertEquals(tombstone.dirty, actual.dirty)
            assertEquals(tombstone.analysisId, actual.analysisId)
            assertEquals(tombstone.version, actual.version)
        }
    }

    @Test fun repeatedApplyCallbackAddsFoodOnlyOnce() {
        val id = seed()
        launch().use {
            openMeal()
            onView(withText("음식 직접 입력")).perform(scrollTo(), click())
            onView(withContentDescription("음식 이름")).perform(replaceText("중복 반영 검증"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("50.125"))
            onView(withText("반영")).perform(object : androidx.test.espresso.ViewAction {
                override fun getConstraints() = androidx.test.espresso.matcher.ViewMatchers.isDisplayed()
                override fun getDescription() = "Deliver two queued Apply callbacks to the same editor button"
                override fun perform(controller: androidx.test.espresso.UiController, view: android.view.View) {
                    view.performClick()
                    view.performClick()
                    controller.loopMainThreadUntilIdle()
                }
            })
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(doesNotExist())
            val meal = store.get(id)!!
            assertEquals(2, meal.payload!!.getJSONArray("items").length())
            assertEquals("중복 반영 검증", meal.payload!!.getJSONArray("items").getJSONObject(1).getString("name"))
            assertFalse(meal.payload!!.getBoolean("confirmed"))
        }
    }

    @Test fun repeatedDeleteCallbackRemovesOnlySelectedFood() {
        val id = seed()
        val payload = store.get(id)!!.payload!!
        payload.getJSONArray("items").put(
            JSONObject().put("name", "보존할 두 번째 음식").put("grams", 80.5)
                .put("kcal_per_100g", 50.125).put("source", "보존용 합성 검증")
        )
        store.save(id, payload)
        launch().use { scenario ->
            openMeal(); openFood()
            scenario.recreate()
            onView(withText("삭제")).perform(object : androidx.test.espresso.ViewAction {
                override fun getConstraints() = androidx.test.espresso.matcher.ViewMatchers.isDisplayed()
                override fun getDescription() = "Deliver two queued Delete callbacks to the same editor button"
                override fun perform(controller: androidx.test.espresso.UiController, view: android.view.View) {
                    view.performClick()
                    view.performClick()
                    controller.loopMainThreadUntilIdle()
                }
            })
            onView(withContentDescription("먹은 양 (g)")).check(doesNotExist())
            val items = store.get(id)!!.payload!!.getJSONArray("items")
            assertEquals(1, items.length())
            assertEquals("보존할 두 번째 음식", items.getJSONObject(0).getString("name"))
            assertEquals(80.5, items.getJSONObject(0).getDouble("grams"), 0.0)
            assertEquals(50.125, items.getJSONObject(0).getDouble("kcal_per_100g"), 0.0)
        }
    }

    @Test fun titleValidationAndChangedTargetKeepOriginalRecord() {
        val id = seed()
        launch().use { scenario ->
            openMeal(); openTitle()
            assertTouchSize("저장")
            assertTouchSize("취소")
            assertInputTouchSize("식사 이름")
            onView(withContentDescription("식사 이름")).perform(replaceText(""))
            onView(withText("저장")).perform(click())
            onView(withContentDescription("식사 이름")).check(matches(hasFieldError("1~100자로 입력해 주세요.")))
            scenario.recreate()
            onView(withContentDescription("식사 이름")).check(matches(withText("")))
            onView(withContentDescription("식사 이름")).check(matches(hasFieldError("1~100자로 입력해 주세요.")))
            onView(withContentDescription("식사 이름")).perform(replaceText("가".repeat(101)))
            onView(withText("저장")).perform(click())
            onView(withContentDescription("식사 이름")).check(matches(hasFieldError("1~100자로 입력해 주세요.")))
            onView(withContentDescription("식사 이름")).perform(replaceText("저장할 새 식사 이름"))
            onView(withText("저장")).perform(click())
            assertEquals("저장할 새 식사 이름", store.get(id)!!.payload!!.getString("title"))
            openTitle()
            onView(withContentDescription("식사 이름")).perform(replaceText("덮어쓰면 안 되는 편집 초안"))
            store.save(id, store.get(id)!!.payload!!.put("title", "다른 경로에서 바꾼 이름"))
            val original = store.get(id)!!
            scenario.recreate()
            onView(withContentDescription("식사 이름")).check(doesNotExist())
            assertEquals(original.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(original.analysisId, store.get(id)!!.analysisId)
        }
    }

    @Test fun keyboardKeepsFoodFieldAndActionsReachable() {
        val id = seed()
        launch().use { scenario ->
            openMeal(); openFood()
            scenario.recreate()
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(matches(withText("75.125")))
            try {
                onView(withContentDescription("100g당 칼로리 (kcal)")).perform(scrollTo(), click(), replaceText("90.125"))
                onView(withContentDescription("100g당 칼로리 (kcal)")).perform(object : androidx.test.espresso.ViewAction {
                    override fun getConstraints() = androidx.test.espresso.matcher.ViewMatchers.isDisplayed()
                    override fun getDescription() = "Request the test IME for the focused food field without changing settings"
                    override fun perform(controller: androidx.test.espresso.UiController, view: android.view.View) {
                        view.requestFocus()
                        val input = view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                        val request = input.showSoftInput(view, android.view.inputmethod.InputMethodManager.SHOW_FORCED)
                        File(context.getExternalFilesDir(null), "meal-keyboard-request.json").writeText(
                            JSONObject().put("accepted", request).put("active", input.isActive(view))
                                .put("window_focus", view.hasWindowFocus()).put("focused", view.hasFocus()).toString(2)
                        )
                        controller.loopMainThreadUntilIdle()
                    }
                })
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                val device = UiDevice.getInstance(instrumentation)
                instrumentation.uiAutomation.waitForIdle(200, 3000)
                device.dumpWindowHierarchy(File(context.getExternalFilesDir(null), "meal-keyboard-windows.xml"))
                shot("keyboard-visibility-probe")
                val service = instrumentation.uiAutomation.executeShellCommand("dumpsys input_method").use { descriptor ->
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                        input.bufferedReader().readText()
                    }
                }
                File(context.getExternalFilesDir(null), "meal-keyboard-service.txt").writeText(service)
                // API28's IME window is rendered but can be absent from accessibility roots.
                assertTrue(
                    "IME service must confirm the input view is shown",
                    service.contains("mInputShown=true") && service.contains("mIsInputViewShown=true")
                )
                // scrollTo accepts 90% visibility; swipe so the complete 48dp field is tested.
                onView(
                    org.hamcrest.Matchers.allOf(
                        androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom(android.widget.ScrollView::class.java),
                        androidx.test.espresso.matcher.ViewMatchers.hasDescendant(withContentDescription("100g당 칼로리 (kcal)"))
                    )
                )
                    .perform(androidx.test.espresso.action.ViewActions.swipeUp())
                onView(withContentDescription("100g당 칼로리 (kcal)")).check { view, missing ->
                    if (missing != null) throw missing
                    val visible = android.graphics.Rect()
                    view.getWindowVisibleDisplayFrame(visible)
                    val bounds = android.graphics.Rect()
                    assertTrue(view.getGlobalVisibleRect(bounds))
                    val probe = JSONObject().put("view_height", view.height).put("visible_height", bounds.height())
                        .put("visible_bounds", bounds.toShortString()).put("window", visible.toShortString())
                    val ancestors = JSONArray()
                    var parent: android.view.View? = view
                    while (parent != null) {
                        ancestors.put(
                            JSONObject().put("class", parent.javaClass.name).put("height", parent.height)
                                .put("minimum_height", parent.minimumHeight).put("layout_height", parent.layoutParams?.height)
                                .put("padding_top", parent.paddingTop).put("padding_bottom", parent.paddingBottom)
                                .put("margin_top", (parent.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.topMargin)
                                .put("margin_bottom", (parent.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.bottomMargin)
                        )
                        parent = parent.parent as? android.view.View
                    }
                    probe.put("ancestors", ancestors)
                    File(context.getExternalFilesDir(null), "meal-keyboard-bounds.json").writeText(probe.toString(2))
                    assertTrue("Food input touch height", view.height >= (48 * view.resources.displayMetrics.density).toInt())
                    assertEquals("Entire food field must be readable", view.height, bounds.height())
                    assertTrue("Food field must remain above the keyboard", bounds.bottom <= visible.bottom)
                }
                onView(withText("반영")).check { view, missing ->
                    if (missing != null) throw missing
                    val visible = android.graphics.Rect()
                    view.getWindowVisibleDisplayFrame(visible)
                    val bounds = android.graphics.Rect()
                    assertTrue(view.getGlobalVisibleRect(bounds))
                    val minimum = (48 * view.resources.displayMetrics.density).toInt()
                    assertTrue("Apply touch height", view.height >= minimum)
                    assertTrue("Apply touch width", view.width >= minimum)
                    assertTrue("Apply must remain above the keyboard", bounds.bottom <= visible.bottom)
                }
                assertTouchSize("삭제")
                assertTouchSize("취소")
                shot("food-keyboard")
            } finally {
                androidx.test.espresso.Espresso.closeSoftKeyboard()
            }
            onView(withText("반영")).perform(click())
            assertEquals(90.125, store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(0).getDouble("kcal_per_100g"), 0.0)
        }
    }

    @Test fun emptyAndLongNamesRejectBeforeZeroBoundaryCanBeSaved() {
        val id = seed()
        launch().use {
            openMeal()
            onView(withText("음식 직접 입력")).perform(scrollTo(), click())
            onView(withText("반영")).perform(click())
            onView(withContentDescription("음식 이름")).check(matches(hasFieldError("1~100자로 입력해 주세요.")))
            onView(withContentDescription("음식 이름")).perform(replaceText("가".repeat(101)))
            onView(withText("반영")).perform(click())
            onView(withContentDescription("음식 이름")).check(matches(hasFieldError("1~100자로 입력해 주세요.")))
            onView(withContentDescription("음식 이름")).perform(replaceText("0 경계값 검증"))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText(""))
            onView(withText("반영")).perform(click())
            onView(withContentDescription("먹은 양 (g)")).check(matches(hasFieldError("0~10000g으로 입력해 주세요.")))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("0"))
            onView(withText("반영")).perform(click())
            onView(withContentDescription("100g당 칼로리 (kcal)")).check(matches(hasFieldError("0~1000 kcal로 입력해 주세요.")))
            assertEquals(1, store.get(id)!!.payload!!.getJSONArray("items").length())
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("0"))
            onView(withText("반영")).perform(click())
            val item = store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(1)
            assertEquals(0.0, item.getDouble("grams"), 0.0)
            assertEquals(0.0, item.getDouble("kcal_per_100g"), 0.0)
        }
    }

    @Test fun thirtyFoodLimitDoesNotOpenEditorOrMutateRecord() {
        val id = seed()
        val payload = store.get(id)!!.payload!!
        repeat(29) { index ->
            payload.getJSONArray("items").put(
                JSONObject().put("name", "한도 검증 음식 $index")
                    .put("grams", 10).put("kcal_per_100g", 10).put("source", "합성 검증")
            )
        }
        store.save(id, payload)
        val original = store.get(id)!!
        launch().use {
            openMeal()
            onView(withText("음식 직접 입력")).perform(scrollTo(), click())
            onView(withContentDescription("음식 이름")).check(doesNotExist())
            onView(withText("음식은 한 끼에 최대 30개까지 기록할 수 있어요.")).check(matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayed()))
            assertEquals(original.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(original.dirty, store.get(id)!!.dirty)
            assertEquals(original.analysisId, store.get(id)!!.analysisId)
        }
    }

    @Test fun rapidTapAfterValidationAndRecreationPreservesNeighborFood() {
        val id = seed()
        val payload = store.get(id)!!.payload!!
        val neighbor = JSONObject().put("name", "보존할 인접 음식").put("grams", 80.5)
            .put("kcal_per_100g", 50.125).put("source", "인접 음식 합성 검증")
        payload.getJSONArray("items").put(neighbor)
        store.save(id, payload)
        launch().use { scenario ->
            openMeal(); openFood()
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("10001"))
            onView(withText("반영")).perform(click())
            onView(withContentDescription("먹은 양 (g)")).check(matches(hasFieldError("0~10000g으로 입력해 주세요.")))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("150.250"))
            scenario.recreate()
            awaitFullyShown("반영")
            onView(withText("반영")).perform(androidx.test.espresso.action.ViewActions.doubleClick())
            val items = store.get(id)!!.payload!!.getJSONArray("items")
            assertEquals(2, items.length())
            assertEquals("회전 음식", items.getJSONObject(0).getString("name"))
            assertEquals(150.25, items.getJSONObject(0).getDouble("grams"), 0.0)
            assertEquals(75.125, items.getJSONObject(0).getDouble("kcal_per_100g"), 0.0)
            assertEquals("검증용 원본", items.getJSONObject(0).getString("source"))
            assertEquals(neighbor.toString(), items.getJSONObject(1).toString())
        }
    }

    @Test fun indistinguishableFoodTargetCannotOverwriteRemainingTwinAfterRecreation() {
        val id = seed()
        val payload = store.get(id)!!.payload!!
        val items = payload.getJSONArray("items")
        items.put(JSONObject(items.getJSONObject(0).toString()))
        store.save(id, payload)
        launch().use { scenario ->
            openMeal()
            openFirstMatchingFoodIcon(scenario)
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("300.500"))
            // Removing the selected first twin shifts an identical neighbor into its old index.
            items.remove(0)
            store.save(id, payload)
            val remaining = store.get(id)!!
            scenario.recreate()
            onView(withContentDescription("먹은 양 (g)")).check(doesNotExist())
            onView(withText("같은 내용의 음식이 여러 개 있어 편집창을 닫았어요. 항목을 다시 선택해 주세요."))
                .check(matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayed()))
            openFirstMatchingFoodIcon(scenario)
            onView(withContentDescription("먹은 양 (g)")).check(matches(withText("123.45")))
            onView(withText("취소")).perform(click())
            assertEquals(remaining.payload.toString(), store.get(id)!!.payload.toString())
            assertEquals(remaining.dirty, store.get(id)!!.dirty)
            assertEquals(remaining.analysisId, store.get(id)!!.analysisId)
            assertEquals(remaining.version, store.get(id)!!.version)
        }
    }

    @Test fun queuedDeletionPreservesAnIdenticalNeighbor() {
        val id = seed()
        val payload = store.get(id)!!.payload!!
        val original = payload.getJSONArray("items").getJSONObject(0).toString()
        payload.getJSONArray("items").put(JSONObject(original))
        store.save(id, payload)
        launch().use { scenario ->
            openMeal()
            openFirstMatchingFoodIcon(scenario)
            onView(withText("삭제")).perform(object : androidx.test.espresso.ViewAction {
                override fun getConstraints() = androidx.test.espresso.matcher.ViewMatchers.isDisplayed()
                override fun getDescription() = "Deliver two queued Delete callbacks with identical neighboring foods"
                override fun perform(controller: androidx.test.espresso.UiController, view: android.view.View) {
                    view.performClick()
                    view.performClick()
                    controller.loopMainThreadUntilIdle()
                }
            })
            val items = store.get(id)!!.payload!!.getJSONArray("items")
            assertEquals(1, items.length())
            assertEquals(original, items.getJSONObject(0).toString())
        }
    }

    @Test fun deletingLastFoodLeavesEmptyReviewAndAllowsNewFood() {
        val id = seed()
        launch().use {
            openMeal(); openFood()
            onView(withText("삭제")).perform(click())
            assertEquals(0, store.get(id)!!.payload!!.getJSONArray("items").length())
            assertFalse(store.get(id)!!.payload!!.getBoolean("confirmed"))
            onView(withContentDescription("사진 없이 직접 입력")).perform(click())
            onView(withContentDescription("음식 이름")).perform(replaceText("삭제 후 새 음식"))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("80.50"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("50.125"))
            onView(withText("반영")).perform(click())
            val items = store.get(id)!!.payload!!.getJSONArray("items")
            assertEquals(1, items.length())
            assertEquals("삭제 후 새 음식", items.getJSONObject(0).getString("name"))
            assertEquals(80.5, items.getJSONObject(0).getDouble("grams"), 0.0)
            assertEquals(50.125, items.getJSONObject(0).getDouble("kcal_per_100g"), 0.0)
        }
    }
}
