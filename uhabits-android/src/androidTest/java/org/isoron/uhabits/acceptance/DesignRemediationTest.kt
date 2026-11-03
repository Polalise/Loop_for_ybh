/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.*
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.*
import org.isoron.uhabits.activities.intro.IntroActivity
import org.isoron.uhabits.activities.about.AboutActivity
import org.isoron.uhabits.activities.common.dialogs.FrequencyPickerDialog
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.platform.time.getToday
import org.isoron.uhabits.meals.*
import org.isoron.uhabits.sync.PcSync
import org.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.io.IOException

/** Native UI evidence on the isolated quality AVD. Failure injection never sends a paid request. */
class DesignRemediationTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val store get() = MealStore.get(context)
    private val repo get() = RoutineRepository((app.modelFactory as SQLModelFactory).database)
    private val owned = mutableListOf<String>()
    private val dir get() = File(context.getExternalFilesDir(null), "design-remediation").apply { mkdirs() }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    @Before fun setup() {
        require(context.packageName in setOf("org.isoron.uhabits.quality", "org.isoron.uhabits.ybh.pr20review"))
        require(android.os.Build.FINGERPRINT.contains("generic"))
        runBlocking { PcSync.get(context).disconnect() }
        app.habitList.removeAll(); repo.ensureProjectCategory()
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        device.executeShellCommand("settings put system font_scale 1.0")
        device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
    }
    @After fun cleanup() {
        owned.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it)) }
        app.habitList.removeAll()
        device.executeShellCommand("settings put system font_scale 1.0")
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
    }
    private fun shot(name: String) {
        device.waitForIdle(); SystemClock.sleep(350)
        assertTrue(device.takeScreenshot(File(dir, "$name.png")))
        device.dumpWindowHierarchy(File(dir, "$name.xml"))
    }
    private fun tap(label: String) {
        onView(withText(label)).perform(scrollTo(), click()); device.waitForIdle()
    }
    private fun ready(scenario: ActivityScenario<TodayActivity>) {
        val end = SystemClock.uptimeMillis() + 10000
        var ready = false
        while (!ready && SystemClock.uptimeMillis() < end) {
            scenario.onActivity { ready = it.findViewById<View>(R.id.loop_startup) == null && all(it.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().any { card -> !card.contentDescription.toString().contains("불러오는 중") } }
            if (!ready) SystemClock.sleep(50)
        }
        assertTrue(ready)
    }
    private fun project(scenario: ActivityScenario<TodayActivity>) {
        ready(scenario)
        scenario.onActivity { all(it.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().first { card -> card.area == "project" }.performClick() }
    }
    @Test fun projectValidationIsPersistentAndCorrectable() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            project(scenario); tap("매일 작업 추가"); onView(withText("추가")).perform(click())
            onView(withText("작업 이름을 입력해 주세요")).check(matches(isDisplayed()))
            shot("01-task-validation")
            onView(withContentDescription("작업 이름")).perform(replaceText("검토할 문서 정리"))
            assertFalse(device.hasObject(By.text("작업 이름을 입력해 주세요")))
            onView(withText("취소")).perform(click())
            tap("집중 루틴 추가"); onView(withContentDescription("하루 집중 목표(분)")).perform(replaceText("0"))
            onView(withText("추가")).perform(click())
            onView(withText("1~1440분 사이의 목표를 입력해 주세요")).check(matches(isDisplayed()))
            shot("02-focus-validation")
            assertTrue(app.habitList.isEmpty)
        }
    }
    private fun meal(photo: Boolean = false): String {
        val id = store.create("2026-10-28"); owned.add(id)
        val p = store.get(id)!!.payload!!.put("title", "검증용 점심").put("note", "앱에서 조정한 양")
            .put("items", JSONArray().put(JSONObject().put("name", "현미밥").put("grams", 150).put("kcal_per_100g", 150).put("source", "검증용 로컬 입력")))
        if (photo) {
            val bitmap = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(0xffc8dfd5.toInt()) }
            val bytes = java.io.ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, bytes); bitmap.recycle()
            p.put("photo", android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP))
        }
        store.save(id, p); return id
    }
    private fun openMeal(scenario: ActivityScenario<MealActivity>, id: String) {
        scenario.onActivity { activity ->
            MealActivity::class.java.getDeclaredField("activeId").apply { isAccessible = true }.set(activity, id)
            MealActivity::class.java.getDeclaredMethod("render", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(activity, false)
        }
        device.waitForIdle()
    }
    private fun failTask(scenario: ActivityScenario<MealActivity>, id: String?, error: Exception) {
        val block: suspend () -> String = { throw error }
        scenario.onActivity { activity ->
            MealActivity::class.java.declaredMethods.first { it.name == "task" }.apply { isAccessible = true }
                .invoke(activity, "검증용 실패 주입", id, block)
        }
        assertTrue(device.wait(Until.hasObject(By.textContains(if (error is MealConflict) "식사 기록 비교" else "처리 실패")), 7000))
    }
    @Test fun foodValidationAndReviewKeepRealValuesAndExposeFirstFood() {
        val id = meal(true)
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java)).use { scenario ->
            openMeal(scenario, id)
            onView(withContentDescription("현미밥 수정·삭제, 150 g")).check(matches(isDisplayed()))
            shot("03-meal-review")
            tap("식사 사진 보기"); shot("04-meal-photo-expanded"); tap("사진 접기")
            onView(withContentDescription("현미밥 수정·삭제")).perform(click())
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("10001")); onView(withText("반영")).perform(click())
            onView(withText("0~10000g으로 입력해 주세요.")).check(matches(isDisplayed())); shot("05-food-grams-validation")
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("125"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(scrollTo(), replaceText("1001")); onView(withText("반영")).perform(click())
            onView(withText("0~1000 kcal로 입력해 주세요.")).check(matches(isDisplayed())); shot("06-food-density-validation")
            assertEquals(150.0, store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(0).getDouble("grams"), 0.0)
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("150")); onView(withText("반영")).perform(click())
            assertEquals(125.0, store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(0).getDouble("grams"), 0.0)
        }
    }
    @Test fun failedAnalysisPreservesPhotoAndLabelsPreviousTotalWithoutAutomaticRetry() {
        val id = meal(true); val original = store.get(id)!!.payload!!.toString(); val request = store.get(id)!!.analysisId
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java)).use { scenario ->
            openMeal(scenario, id); failTask(scenario, id, IOException("PC에 연결하지 못했어요. 사진과 기존 기록은 보관돼요."))
            onView(withText(startsWith("새 분석에 실패해 이전 음식·합계"))).check(matches(isDisplayed()))
            shot("07-analysis-error-previous-result")
            assertEquals(original, store.get(id)!!.payload!!.toString()); assertEquals(request, store.get(id)!!.analysisId)
            tap("분석 다시 시도 · 전송 확인")
            onView(withText("전송하고 분석")).check(matches(isDisplayed())); shot("08-analysis-explicit-retry-confirmation")
            onView(withText("취소")).perform(click()); scenario.recreate()
            onView(withText(startsWith("새 분석에 실패해 이전 음식·합계"))).check(matches(isDisplayed()))
            val draft = meal(true)
            store.save(draft, store.get(draft)!!.payload!!.put("items", JSONArray()))
            openMeal(scenario, draft)
            failTask(scenario, draft, IOException("사진만 있는 식사의 연결 실패 검증"))
            // These matchers must remain unique: photo-only forms already expose both actions.
            onView(withText("PC 연결 설정")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("음식 직접 입력")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("메뉴·칼로리 분석")).check(matches(isDisplayed()))
        }
    }
    @Test fun mealConflictComparesValuesDefersAndAppliesOnlySelectedSnapshot() {
        val id = meal(); val original = store.get(id)!!.payload!!.toString()
        val pc = JSONObject(original).put("note", "PC에서 변경한 양").put("items", JSONArray().put(JSONObject().put("name", "현미밥").put("grams", 200).put("kcal_per_100g", 150).put("source", "검증용 PC 입력")))
        val conflict = MealConflict(id, JSONObject().put("id", id).put("version", 2).put("payload", pc))
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java)).use { scenario ->
            openMeal(scenario, id); failTask(scenario, null, conflict)
            onView(withText("선택한 식사 적용")).check(matches(not(isEnabled())))
            shot("09-meal-conflict-comparison")
            onView(withText("나중에 결정")).perform(click()); assertEquals(original, store.get(id)!!.payload!!.toString())
            failTask(scenario, null, conflict)
            onView(withContentDescription("PC 식사 선택")).perform(scrollTo(), click()); shot("10-meal-conflict-selected")
            onView(withText("선택한 식사 적용")).perform(click())
            assertTrue(device.wait(Until.gone(By.text("식사 기록 비교")), 5000))
            assertEquals(pc.toString(), store.get(id)!!.payload!!.toString())
        }
    }
    @Test fun workoutCopyAndMenuKeepSourceAndDateContext() {
        repo.installStarter(app.modelFactory, app.habitList)
        val habit = app.habitList.first { it.name == "목 · 상체 B" }; val source = habit.description
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            ready(scenario); tap("루틴 바로 체크")
            onView(withContentDescription(startsWith("${habit.name}, 운동,"))).perform(scrollTo(), click())
            assertTrue(device.hasObject(By.text(habit.name)))
            val exercise = requireNotNull(device.findObject(By.descContains("수행 방법")))
            exercise.click(); assertTrue(device.wait(Until.hasObject(By.text("수행 요령")), 4000)); shot("11-workout-guidance")
            assertEquals(source, habit.description)
            onView(withText("기록·메모")).perform(click())
            onView(withText("기록 범례·주기 안내 · 펼치기")).perform(scrollTo(), click())
            onView(withText(startsWith("체크: 완료 · ×:"))).perform(scrollTo()); shot("28-record-state-key")
            device.pressBack()
            onView(withContentDescription("${habit.name}, 기록과 분류 메뉴")).perform(scrollTo(), click())
            onView(withText("선택 날짜의 기록")).check(matches(isDisplayed()))
            onView(withText("루틴 관리")).check(matches(isDisplayed())); shot("12-grouped-record-menu")
        }
    }
    @Test fun reportSupportsDirectDateSelectionAndVisibleLegend() {
        val habit = app.modelFactory.buildHabit().apply { name = "검증용 기록"; app.habitList.add(this); repo.assign(uuid!!, "project"); originalEntries.add(Entry(getToday(), Entry.YES_MANUAL)); recompute() }
        ActivityScenario.launch(ReportActivity::class.java).use {
            assertTrue(device.wait(Until.hasObject(By.text("기간 요약")), 7000)); shot("13-report-period-controls")
            onView(withContentDescription(containsString("날짜를 선택해 기간 이동"))).perform(click())
            shot("14-report-direct-date-picker"); device.pressBack()
            onView(withText(startsWith("체크: 모두 달성"))).perform(scrollTo()); shot("15-report-legend")
            assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(getToday()).value)
        }
    }
    @Test fun frequencyTargetsAre48dpAndInvalidValueKeepsDialogOpen() {
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            ready(scenario)
            scenario.onActivity { FrequencyPickerDialog(2, 7).show(it.supportFragmentManager, "frequency-quality") }
            onView(withId(R.id.xTimesPerWeekTextView)).perform(replaceText("9")); onView(withId(android.R.id.button1)).perform(click())
            onView(withId(R.id.xTimesPerWeekTextView)).check(matches(hasErrorText(context.getString(R.string.frequency_range_error, 7))))
            val target = requireNotNull(device.findObject(By.res(context.packageName, "xTimesPerWeekTextView")))
            assertTrue(target.visibleBounds.height() >= (48 * context.resources.displayMetrics.density).toInt())
            shot("16-frequency-48dp"); device.pressBack()
        }
    }
    @Test fun onboardingAndAboutUseCurrentBrandAndPreserveCredits() {
        ActivityScenario.launch(IntroActivity::class.java).use { scenario ->
            onView(withText("작은 루틴부터 시작해요")).check(matches(isDisplayed())); shot("17-intro-first")
            onView(withText("다음")).perform(click()); shot("18-intro-record")
            scenario.recreate(); onView(withText("선택한 날짜에 기록해요")).check(matches(isDisplayed()))
            onView(withText("다음")).perform(click()); shot("19-intro-report"); onView(withText("시작하기")).perform(click())
        }
        ActivityScenario.launch(AboutActivity::class.java).use {
            shot("20-about-current-brand")
            onView(withText("${context.getString(R.string.developers)} · 펼치기")).perform(scrollTo(), click()); shot("21-about-expanded-credits")
            onView(withText("Álinson S. Xavier (@iSoron)")).perform(scrollTo()).check(matches(isDisplayed()))
            shot("21-about-expanded-credits")
        }
    }
    @Test fun legacyNumberHasContextAndLongDescriptionCanBeCollapsed() {
        val habit = app.modelFactory.buildHabit().apply {
            name = "집중 기록 검증"; type = HabitType.NUMERICAL; unit = "분"; targetValue = 30.0
            description = (1..18).joinToString("\n") { "검증용 원문 $it · 설명을 보존하고 통계까지 빠르게 이동합니다." }
            app.habitList.add(this); repo.assign(uuid!!, "project")
        }
        val source = habit.description
        ActivityScenario.launch<org.isoron.uhabits.activities.habits.show.ShowHabitActivity>(app.intentFactory.startShowHabitActivity(context, habit)).use { scenario ->
            assertTrue(device.wait(Until.hasObject(By.text("설명 전체 보기")), 10000)); shot("22-legacy-description-collapsed")
            onView(withText("설명 전체 보기")).perform(scrollTo(), click())
            onView(withId(R.id.habitNotes)).check(matches(withText(source)))
            onView(withText("설명 접기")).perform(scrollTo(), click())
            onView(withId(R.id.scoreCard)).perform(scrollTo()); shot("29-legacy-statistics-labels")
            scenario.onActivity { activity ->
                org.isoron.uhabits.activities.common.dialogs.NumberDialog().apply {
                    arguments = android.os.Bundle().apply { putDouble("value", 35.125); putString("notes", "보존할 메모") }
                    setRecordTarget(org.isoron.uhabits.core.ui.callbacks.NumberPickerTarget(habit.uuid!!, getToday()))
                }.show(activity.supportFragmentManager, "legacy-number-quality")
            }
            assertTrue(device.wait(Until.hasObject(By.text("집중 기록 검증")), 5000))
            shot("23-legacy-number-context")
            assertEquals(source, habit.description)
        }
    }
    @Test fun lifestyleShowsExactTrendValuesAndDarkLargeConflictActionsStayReachable() {
        val habit = app.modelFactory.buildHabit().apply {
            name = "걸음 수"; type = HabitType.NUMERICAL; unit = "걸음"; targetValue = 9000.0
            app.habitList.add(this); repo.assign(uuid!!, "life")
            originalEntries.add(Entry(getToday(), 6420000)); recompute()
        }
        ActivityScenario.launch(TodayActivity::class.java).use { scenario ->
            ready(scenario); shot("24-home-quick-check")
            scenario.onActivity { activity -> all(activity.findViewById(android.R.id.content)).filterIsInstance<ShowcaseAreaCard>().first { it.area == "life" }.performClick() }
            onView(withText("6,420")).perform(scrollTo())
            device.swipe(540, 1500, 540, 1100, 20); device.waitForIdle(); shot("25-lifestyle-exact-values")
            assertEquals(6420000, habit.originalEntries.get(getToday()).value)
        }
        app.preferences.theme = ThemeSwitcher.THEME_DARK
        device.executeShellCommand("settings put system font_scale 1.3")
        val id = meal()
        val pc = JSONObject(store.get(id)!!.payload!!.toString()).put("note", "큰 글꼴 검증용 PC 메모")
        ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java)).use { scenario ->
            openMeal(scenario, id)
            failTask(scenario, null, MealConflict(id, JSONObject().put("version", 3).put("payload", pc)))
            onView(withContentDescription("PC 식사 선택")).perform(scrollTo(), click())
            onView(withText("선택한 식사 적용")).check(matches(isDisplayed()))
            onView(withText("나중에 결정")).check(matches(isDisplayed())); shot("26-meal-conflict-dark-large")
            onView(withText("나중에 결정")).perform(click())
            assertFalse(store.get(id)!!.payload!!.optString("note") == pc.optString("note"))
        }
    }

    @Test fun connectedPcUpdatesPrimaryActionInTheSameActivity() {
        ActivityScenario.launch(PcConnectionActivity::class.java).use { scenario ->
            onView(withText("연결 파일 열기")).check(matches(isDisplayed()))
            val sync = PcSync.get(context)
            runBlocking { sync.configure(JSONObject().put("url", "https://127.0.0.1:18766")
                .put("server_id", "b342891c-5299-4000-bccb-ac5a4ec8f2e2")
                .put("token", "quality_fixture_only_0000000000000000").put("fingerprint", "a".repeat(64)).toString()) }
            try {
                scenario.onActivity { activity ->
                    PcConnectionActivity::class.java.getDeclaredMethod("update", String::class.java).apply { isAccessible = true }.invoke(activity, sync.status)
                    val button = all(activity.findViewById(android.R.id.content)).filterIsInstance<com.google.android.material.button.MaterialButton>().first { it.text == "연결 파일 다시 열기" }
                    val expected = org.isoron.uhabits.utils.StyledResources(activity).getColor(R.attr.routineCompleted)
                    assertEquals(expected, button.backgroundTintList!!.defaultColor)
                }
                onView(withText("지금 동기화")).perform(scrollTo()); shot("27-pc-configured-primary-action")
            } finally { runBlocking { sync.disconnect() } }
        }
    }

}
