/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.*
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.meals.Meal
import org.isoron.uhabits.meals.MealActivity
import org.isoron.uhabits.meals.MealConflict
import org.isoron.uhabits.meals.MealPhotos
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Own UUIDs and synthetic camera and picker results. No paid or real network analysis. */
class MealShowcaseTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app = context.component
    private val store = MealStore.get(context)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val pairingFile get() = File(context.noBackupFilesDir, "pc-sync.json")
    private var pairing: ByteArray? = null
    private lateinit var initial: Set<String>
    private val photoFile get() = File(context.getExternalFilesDir(null), "meal-showcase-test.jpg")
    private val replacementFile get() = File(context.getExternalFilesDir(null), "meal-showcase-replacement.jpg")
    private val reviewFile get() = File(context.cacheDir, "meal-photo-review.txt")
    @Before fun isolate() {
        require(android.os.Build.FINGERPRINT.contains("generic"))
        require(context.packageName.endsWith(".quality"))
        pairing = pairingFile.takeIf { it.exists() }?.readBytes()
        initial = store.all().map { it.id }.toSet()
        runBlocking { PcSync.get(context).disconnect() }
        syntheticPhoto(photoFile, Color.RED)
        syntheticPhoto(replacementFile, Color.BLUE)
    }
    @After fun cleanup() {
        if (!::initial.isInitialized) return
        photoFile.delete()
        replacementFile.delete()
        reviewFile.delete()
        store.all().filter { it.id !in initial }.forEach { store.writableDatabase.delete("meals", "id=?", arrayOf(it.id)) }
        runBlocking { PcSync.get(context).disconnect() }
        pairing?.let { pairingFile.writeBytes(it) } ?: pairingFile.delete()
    }
    private fun syntheticPhoto(file: File, color: Int) {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(color)
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        } finally { bitmap.recycle() }
    }
    private fun launch(day: String) = ActivityScenario.launch<MealActivity>(Intent(context, MealActivity::class.java).putExtra("date", day))
    private fun await(check: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 7000
        while (!check() && SystemClock.uptimeMillis() < until) SystemClock.sleep(50)
        assertTrue("Local meal state was not updated", check())
    }
    private fun shot(name: String) {
        SystemClock.sleep(1200)
        assertTrue(device.takeScreenshot(File(context.getExternalFilesDir(null), "meal-showcase-$name.png")))
    }
    private fun foods() = JSONArray().apply {
        put(JSONObject().put("name", "닭가슴살").put("grams", 100).put("kcal_per_100g", 165).put("source", "검증용 AI 추정"))
        put(JSONObject().put("name", "현미밥").put("grams", 150).put("kcal_per_100g", 150).put("source", "검증용 AI 추정"))
        put(JSONObject().put("name", "채소 샐러드").put("grams", 200).put("kcal_per_100g", 40).put("source", "검증용 AI 추정"))
    }
    private fun photoUri(file: File) = FileProvider.getUriForFile(context, context.packageName, file)
    private fun pickerResult(result: Int, file: File = photoFile, block: () -> Unit) {
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if (intent.action == Intent.ACTION_OPEN_DOCUMENT) Instrumentation.ActivityResult(result,
                    Intent().setData(photoUri(file))) else null
        }
        instrumentation.addMonitor(monitor)
        try { block() } finally { instrumentation.removeMonitor(monitor) }
    }

    private fun takeSyntheticPhoto(result: Int): File {
        var output: File? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
                @Suppress("DEPRECATION")
                val uri = requireNotNull(intent.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT))
                output = File(context.cacheDir, requireNotNull(uri.lastPathSegment))
                context.contentResolver.openOutputStream(uri)!!.use { it.write(replacementFile.readBytes()) }
                assertTrue(requireNotNull(output).length() > 0)
                return Instrumentation.ActivityResult(result, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try { onView(withText("다시 촬영")).perform(scrollTo(), click()) }
        finally { instrumentation.removeMonitor(monitor) }
        return requireNotNull(output)
    }

    @Test fun actualPhotoPickerImportCancelReviewEditAndSave() {
        val theme = app.preferences.theme
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        try {
            launch("2041-08-12").use { scenario ->
                onView(withText("식사 추가")).perform(click())
                val id = store.all().single { it.id !in initial }.id
                onView(withText("사진을 등록해 주세요")).check(matches(isDisplayed()))
                onView(withText("사진 촬영")).check(matches(isDisplayed()))
                onView(withContentDescription("사진 없이 직접 입력")).check(matches(isDisplayed()))
                onView(withText("앨범에서 선택")).check(matches(isDisplayed()))
                shot("entry")
                onView(withContentDescription(startsWith("식사 이름 변경,"))).perform(click())
                onView(withContentDescription("식사 이름")).perform(replaceText("검증용 점심"))
                onView(withText("저장")).perform(click())
                pickerResult(Activity.RESULT_OK) { onView(withText("앨범에서 선택")).perform(click()) }
                await { reviewFile.exists() }
                onView(withText("이 사진 사용")).perform(click())
                await { store.get(id)!!.payload!!.getString("photo").isNotEmpty() }
                val photo = store.get(id)!!.payload!!.getString("photo")
                val requestId = store.get(id)!!.analysisId
                assertEquals(0, store.get(id)!!.payload!!.getJSONArray("items").length())
                onView(withText("메뉴·칼로리 분석")).check(matches(isDisplayed()))
                shot("photo-ready")
                onView(withText("메뉴·칼로리 분석")).perform(click())
                onView(withText("전송하고 분석")).check(matches(isDisplayed()))
                onView(withText("취소")).perform(click())
                assertEquals(requestId, store.get(id)!!.analysisId)
                scenario.recreate()
                assertEquals(photo, store.get(id)!!.payload!!.getString("photo"))
                pickerResult(Activity.RESULT_CANCELED) {
                    onView(withText("사진 바꾸기")).perform(scrollTo(), click())
                    onView(withText("앨범에서 선택")).perform(click())
                }
                assertEquals(photo, store.get(id)!!.payload!!.getString("photo"))
                assertEquals(requestId, store.get(id)!!.analysisId)
                store.save(id, store.get(id)!!.payload!!.put("items", foods()).put("note", "검증 예시 · 실측 영양 정보 아님"))
                scenario.recreate()
                onView(withText("확인하고 식사 저장")).check(matches(isDisplayed()))
                onView(withText("한 끼 합계 · 약 470 kcal")).perform(scrollTo()).check(matches(isDisplayed()))
                shot("review")
                val beforeCancel = store.get(id)!!.payload!!.toString()
                pickerResult(Activity.RESULT_CANCELED) {
                    onView(withText("사진 바꾸기")).perform(scrollTo(), click())
                    onView(withText("앨범에서 선택")).perform(click())
                }
                assertEquals(beforeCancel, store.get(id)!!.payload!!.toString())
                onView(withContentDescription("닭가슴살 수정·삭제")).perform(scrollTo(), click())
                onView(withContentDescription("먹은 양 (g)")).perform(replaceText("200"))
                onView(withText("반영")).perform(click())
                assertEquals(635.0, MealStore.total(store.get(id)!!.payload!!), 0.01)
                assertFalse(store.get(id)!!.payload!!.getBoolean("confirmed"))
                assertEquals("검증용 AI 추정", store.get(id)!!.payload!!.getJSONArray("items").getJSONObject(0).getString("source"))
                shot("foods")
                onView(withText("확인하고 식사 저장")).perform(click())
                assertTrue(store.get(id)!!.payload!!.getBoolean("confirmed"))
                assertEquals(photo, store.get(id)!!.payload!!.getString("photo"))
                onView(withText("확인한 식사 합계 · 약 635 kcal")).check(matches(isDisplayed()))
                shot("saved")
                scenario.recreate()
                onView(withText(startsWith("검증용 점심 · 약 635 kcal"))).perform(scrollTo(), click())
                onView(withText("한 끼 합계 · 약 635 kcal")).perform(scrollTo()).check(matches(isDisplayed()))
            }
        } finally { app.preferences.theme = theme }
    }

    private fun assertMealUnchanged(before: Meal) {
        val after = store.get(before.id)!!
        assertEquals(before.payload.toString(), after.payload.toString())
        assertEquals(before.dirty, after.dirty)
        assertEquals(before.version, after.version)
        assertEquals(before.analysisId, after.analysisId)
    }

    @Test fun backDuringRetakeDiscardsOnlyCameraOutputAndPreservesMealUntilSave() {
        val day = "2041-08-14"
        val id = store.create(day)
        val original = MealPhotos.prepare(context, photoUri(photoFile))
        val replacement = MealPhotos.prepare(context, photoUri(replacementFile))
        val payload = store.get(id)!!.payload!!.put("title", "다시 촬영 검증 식사")
            .put("photo", original).put("items", foods()).put("note", "합성 분석 메모").put("confirmed", true)
        store.resolve(MealConflict(id, JSONObject().put("version", 42L).put("payload", payload)), keepLocal = false)
        val before = store.get(id)!!
        val unrelated = File.createTempFile("meal-camera-unrelated-", ".jpg", context.cacheDir)
        unrelated.writeBytes(photoFile.readBytes())
        val cameraOutputs = mutableSetOf<File>()
        try {
            launch(day).use { scenario ->
                onView(withText(startsWith("다시 촬영 검증 식사 ·"))).perform(scrollTo(), click())
                fun openOriginalPreview() {
                    pickerResult(Activity.RESULT_OK) {
                        onView(withText("사진 바꾸기")).perform(scrollTo(), click())
                        onView(withText("앨범에서 선택")).perform(click())
                    }
                    assertTrue(device.wait(Until.hasObject(By.text("이 사진 사용").enabled(true)), 7000))
                    assertEquals(original, reviewFile.readText())
                }
                openOriginalPreview()

                val cameraCancelled = takeSyntheticPhoto(Activity.RESULT_CANCELED).also { cameraOutputs.add(it) }
                onView(withText("이 사진 사용")).check(matches(isDisplayed()))
                assertFalse("Camera cancellation left its output", cameraCancelled.exists())
                assertEquals(original, reviewFile.readText())
                assertMealUnchanged(before)

                val preparationStarted = CountDownLatch(1)
                val allowPreparationToFinish = CountDownLatch(1)
                lateinit var prepare: (Uri) -> String
                scenario.onActivity { activity ->
                    prepare = activity.prepareSelectedPhoto
                    activity.prepareSelectedPhoto = { uri ->
                        prepare(uri).also {
                            preparationStarted.countDown()
                            check(allowPreparationToFinish.await(15, TimeUnit.SECONDS))
                        }
                    }
                }
                val cancelledOutput = try {
                    takeSyntheticPhoto(Activity.RESULT_OK).also { output ->
                        cameraOutputs.add(output)
                        assertTrue("Camera preparation never reached the gate", preparationStarted.await(7, TimeUnit.SECONDS))
                        assertTrue(output.exists())
                        onView(isRoot()).perform(pressBack())
                        onView(withText("이 사진 사용")).check(doesNotExist())
                    }
                } finally { allowPreparationToFinish.countDown() }

                assertTrue(device.wait(Until.hasObject(By.desc("식사 관리").enabled(true)), 7000))
                onView(withText("이 사진 사용")).check(doesNotExist())
                assertFalse(reviewFile.exists())
                assertMealUnchanged(before)
                val outputLeftAfterBack = cancelledOutput.exists()

                scenario.onActivity { it.prepareSelectedPhoto = prepare }
                openOriginalPreview()
                val acceptedOutput = takeSyntheticPhoto(Activity.RESULT_OK).also { cameraOutputs.add(it) }
                assertTrue(device.wait(Until.hasObject(By.text("이 사진 사용").enabled(true)), 7000))
                assertFalse("Successful camera import left its output", acceptedOutput.exists())
                assertEquals(replacement, reviewFile.readText())
                assertMealUnchanged(before)
                onView(withText("이 사진 사용")).perform(click())
                val saved = store.get(id)!!.payload!!
                assertEquals(replacement, saved.getString("photo"))
                assertEquals(0, saved.getJSONArray("items").length())
                assertFalse(saved.getBoolean("confirmed"))
                assertArrayEquals(photoFile.readBytes(), unrelated.readBytes())
                assertFalse("Back during retake left its camera output", outputLeftAfterBack)
                assertEquals(3, cameraOutputs.size)
            }
        } finally {
            cameraOutputs.forEach { it.delete() }
            unrelated.delete()
        }
    }

    @Test fun backDuringPhotoReplacementDiscardsLatePreviewAndPreservesMeal() {
        val theme = app.preferences.theme
        app.preferences.theme = ThemeSwitcher.THEME_LIGHT
        val day = "2041-08-13"
        val id = store.create(day)
        val original = MealPhotos.prepare(context, photoUri(photoFile))
        val replacement = MealPhotos.prepare(context, photoUri(replacementFile))
        assertNotEquals(original, replacement)
        val payload = store.get(id)!!.payload!!.put("title", "교체 검증 식사")
            .put("photo", original).put("items", foods()).put("note", "합성 분석 메모").put("confirmed", true)
        store.resolve(MealConflict(id, JSONObject().put("version", 42L).put("payload", payload)), keepLocal = false)
        val before = store.get(id)!!
        val replacementStarted = CountDownLatch(1)
        val allowReplacementToFinish = CountDownLatch(1)
        try {
            launch(day).use { scenario ->
                onView(withText(startsWith("교체 검증 식사 ·"))).perform(scrollTo(), click())
                fun openOriginalPreview() {
                    pickerResult(Activity.RESULT_OK) {
                        onView(withText("사진 바꾸기")).perform(scrollTo(), click())
                        onView(withText("앨범에서 선택")).perform(click())
                    }
                    assertTrue(device.wait(Until.hasObject(By.text("이 사진 사용").enabled(true)), 7000))
                    assertEquals(original, reviewFile.readText())
                }
                openOriginalPreview()
                pickerResult(Activity.RESULT_CANCELED) { onView(withText("다른 사진")).perform(scrollTo(), click()) }
                onView(withText("이 사진 사용")).check(matches(isDisplayed()))
                assertEquals(original, reviewFile.readText())
                assertMealUnchanged(before)

                scenario.onActivity { activity ->
                    val prepare = activity.prepareSelectedPhoto
                    activity.prepareSelectedPhoto = { uri ->
                        prepare(uri).also {
                            if (uri == photoUri(replacementFile)) {
                                replacementStarted.countDown()
                                check(allowReplacementToFinish.await(15, TimeUnit.SECONDS))
                            }
                        }
                    }
                }
                try {
                    pickerResult(Activity.RESULT_OK, replacementFile) { onView(withText("다른 사진")).perform(scrollTo(), click()) }
                    assertTrue("Replacement preparation never reached the gate", replacementStarted.await(7, TimeUnit.SECONDS))
                    onView(withText("사진을 준비하고 있어요…")).check(matches(isDisplayed()))
                    onView(isRoot()).perform(pressBack())
                    onView(withText("이 사진 사용")).check(doesNotExist())
                    assertFalse(reviewFile.exists())
                } finally { allowReplacementToFinish.countDown() }

                assertTrue(device.wait(Until.hasObject(By.desc("식사 관리").enabled(true)), 7000))
                onView(withText("이 사진 사용")).check(doesNotExist())
                onView(withText("확인하고 식사 저장")).check(matches(isDisplayed()))
                assertFalse(context.cacheDir.listFiles().orEmpty().any { it.name.startsWith("meal-photo-review") })
                assertMealUnchanged(before)

                openOriginalPreview()
                pickerResult(Activity.RESULT_OK, replacementFile) { onView(withText("다른 사진")).perform(scrollTo(), click()) }
                assertTrue(device.wait(Until.hasObject(By.text("이 사진 사용").enabled(true)), 7000))
                onView(withText("이 사진 사용")).check(matches(isDisplayed()))
                assertEquals(replacement, reviewFile.readText())
                assertMealUnchanged(before)
                onView(withText("이 사진 사용")).perform(click())
                onView(withText("이 사진 사용")).check(doesNotExist())
                val saved = store.get(id)!!
                val savedPayload = saved.payload!!
                assertEquals(replacement, savedPayload.getString("photo"))
                assertEquals(0, savedPayload.getJSONArray("items").length())
                assertFalse(savedPayload.getBoolean("confirmed"))
                assertTrue(saved.dirty)
                assertEquals(before.version, saved.version)
                assertNotEquals(before.analysisId, saved.analysisId)
                assertFalse(context.cacheDir.listFiles().orEmpty().any { it.name.startsWith("meal-photo-review") })
            }
        } finally { app.preferences.theme = theme }
    }

    @Test fun darkLargeDraftTotalsMenuAndDeletion() {
        val theme = app.preferences.theme
        val scale = device.executeShellCommand("settings get system font_scale").trim()
        val day = "2042-02-03"
        val id = store.create(day)
        store.save(id, store.get(id)!!.payload!!.put("title", "검증용 저장 식사").put("photo", Base64.encodeToString(photoFile.readBytes(), Base64.NO_WRAP)).put("items", foods()).put("confirmed", true))
        val draft = store.create(day)
        store.save(draft, store.get(draft)!!.payload!!.put("title", "검증용 임시 식사").put("items", foods()))
        try {
            app.preferences.theme = ThemeSwitcher.THEME_DARK
            device.executeShellCommand("settings put system font_scale 1.3")
            launch(day).use { scenario ->
                onView(withText("확인한 식사 합계 · 약 470 kcal")).check(matches(isDisplayed()))
                shot("dark-large-diary")
                onView(withText(startsWith("검증용 저장 식사 ·"))).perform(scrollTo(), click())
                onView(withText("확인하고 식사 저장")).check(matches(isDisplayed()))
                shot("dark-large-review")
                onView(withContentDescription("채소 샐러드 수정·삭제")).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText("확인하고 식사 저장")).check(matches(isDisplayed()))
                shot("dark-large-foods")
                onView(withContentDescription("식사 관리")).perform(click())
                onView(withText("새로 분석 요청")).check(matches(isDisplayed()))
                onView(withText("식사·사진 백업 내보내기")).check(matches(isDisplayed()))
                shot("management")
                onView(withText("이 식사 삭제")).perform(click())
                onView(withText("삭제")).perform(click())
                assertNull(store.get(id)!!.payload)
                onView(withText("확인한 식사 합계 · 약 0 kcal")).check(matches(isDisplayed()))
                assertFalse(store.get(draft)!!.payload!!.getBoolean("confirmed"))
            }
        } finally {
            app.preferences.theme = theme
            device.executeShellCommand("settings put system font_scale ${scale.toFloatOrNull() ?: 1.0f}")
        }
    }
}
