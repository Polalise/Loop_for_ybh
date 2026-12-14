/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.meals.Meal
import org.isoron.uhabits.meals.MealActivity
import org.isoron.uhabits.meals.MealStore
import org.isoron.uhabits.sync.PcSync
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/** Uses tools/interaction_sync_fixture.py and its loopback connection file on a disposable AVD. */
class MealPcReturnTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val store = MealStore.get(context)
    private val sync = PcSync.get(context)
    private var draft: Meal? = null
    private var connectionFile: File? = null
    private val day = "2043-07-21"
    private val title = "검증용 사진 초안"
    private val offlineGuide = "분석에는 PC 서버와 인터넷 연결이 필요해요. 결과의 메뉴와 양을 직접 확인해 주세요."
    private val onlineGuide = "PC 연결이 설정되어 있어요. 분석하려면 PC 서버와 인터넷 연결이 필요해요. 결과의 메뉴와 양을 직접 확인해 주세요."

    @Before fun setUp() {
        require(context.packageName == "org.isoron.uhabits.quality")
        require(Build.FINGERPRINT.contains("generic"))
        require(!sync.isConfigured)
    }

    @After fun tearDown() {
        draft?.let { store.writableDatabase.delete("meals", "id=?", arrayOf(it.id)) }
        connectionFile?.let {
            runBlocking { sync.disconnect() }
            it.delete()
        }
    }

    @Test fun connectingThroughSettingsRefreshesDraftOnReturn() {
        val file = fixtureConnection()
        openDraft().use {
            onView(withText("PC 연결 설정")).perform(scrollTo(), click())
            awaitSetting("아직 연결하지 않았어요")
            selectConnectionFile(file)
            awaitSetting("PC 동기화 완료")
            assertTrue(sync.isConfigured)
            returnFromSettings()
            assertDraftPreserved()
            onView(withText("PC 연결 설정")).check(doesNotExist())
            onView(withText(onlineGuide)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("메뉴·칼로리 분석")).perform(click())
            onView(withText("전송하고 분석")).check(matches(isDisplayed()))
            onView(withText("취소")).perform(click())
            assertDraftPreserved()
        }
    }

    @Test fun disconnectingThroughSettingsRefreshesDraftOnReturn() {
        runBlocking { sync.configure(fixtureConnection().readText()) }
        openDraft().use {
            onView(withContentDescription("식사 관리")).perform(click())
            onView(withText("PC 연결 확인")).perform(click())
            awaitSetting("PC와 연결되어 있어요")
            onView(withText("연결 해제")).perform(scrollTo(), click())
            onView(withText("해제")).perform(click())
            awaitSetting("아직 연결하지 않았어요")
            assertFalse(sync.isConfigured)
            returnFromSettings()
            assertDraftPreserved()
            onView(withText("PC 연결 설정")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText(offlineGuide)).check(matches(isDisplayed()))
            onView(withText(onlineGuide)).check(doesNotExist())
        }
    }

    @Test fun leavingSettingsUnchangedKeepsDraftAndConnectionGuide() {
        openDraft().use {
            onView(withText("PC 연결 설정")).perform(scrollTo(), click())
            awaitSetting("아직 연결하지 않았어요")
            returnFromSettings()
            assertFalse(sync.isConfigured)
            assertDraftPreserved()
            onView(withText("PC 연결 설정")).check(matches(isDisplayed()))
            onView(withText(offlineGuide)).check(matches(isDisplayed()))
        }
    }

    private fun openDraft(): ActivityScenario<MealActivity> {
        val image = instrumentation.context.assets.open("backlog-meal-photo.png").use {
            requireNotNull(BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }))
        }
        val photo = ByteArrayOutputStream().use {
            check(image.compress(Bitmap.CompressFormat.JPEG, 85, it))
            Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP)
        }
        val id = store.create(day)
        draft = requireNotNull(store.get(id))
        store.save(
            id,
            requireNotNull(draft?.payload)
                .put("title", title)
                .put("photo", photo)
                .put("note", "검증용 메모")
        )
        draft = requireNotNull(store.get(id))
        val scenario = ActivityScenario.launch<MealActivity>(
            Intent(context, MealActivity::class.java).putExtra("date", day)
        )
        try {
            onView(withText("$title · 확인 전 · 임시 저장")).perform(scrollTo(), click())
            assertDraftPreserved()
            return scenario
        } catch (e: Throwable) {
            scenario.close()
            throw e
        }
    }

    private fun assertDraftPreserved() {
        onView(withContentDescription("식사 이름 변경, $title"))
            .check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withContentDescription("등록한 식사 사진")).check(matches(isDisplayed()))
        onView(withText("메뉴·칼로리 분석")).check(matches(isDisplayed()))
        val original = requireNotNull(draft)
        val current = store.forDay(day).single()
        assertEquals(original.id, current.id)
        assertEquals(original.version, current.version)
        assertEquals(original.dirty, current.dirty)
        assertEquals(original.analysisId, current.analysisId)
        assertEquals(original.payload.toString(), current.payload.toString())
        assertEquals(0, current.payload!!.getJSONArray("items").length())
    }

    private fun fixtureConnection(): File {
        val shell = instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/loop-interaction-connection.json")
        val json = ParcelFileDescriptor.AutoCloseInputStream(shell).bufferedReader().use { it.readText() }
        require(JSONObject(json).getString("url") == "https://127.0.0.1:18766")
        return File(context.cacheDir, "meal-pc-return.json").also {
            connectionFile = it
            it.writeText(json)
        }
    }

    private fun selectConnectionFile(file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName, file)
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if (intent.action == Intent.ACTION_OPEN_DOCUMENT) {
                    Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
                } else null
        }
        instrumentation.addMonitor(monitor)
        try {
            onView(withText("연결 파일 열기")).perform(scrollTo(), click())
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private fun awaitSetting(text: String) {
        assertTrue("PC 설정 상태: $text", device.wait(Until.hasObject(By.textContains(text)), 10_000))
    }

    private fun returnFromSettings() {
        onView(withText("돌아가기")).perform(scrollTo(), click())
    }
}
