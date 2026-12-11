/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.*
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.intent.IntentCallback
import androidx.test.runner.intent.IntentMonitorRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.isoron.uhabits.AndroidDirFinder
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.today.ReportActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.automation.*
import org.isoron.uhabits.core.database.RoutineRepository
import org.isoron.uhabits.core.models.*
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.meals.*
import org.isoron.uhabits.sync.PcSync
import org.isoron.uhabits.widgets.activities.*
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.not
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** Isolated synthetic native fixtures. No production package or paid analysis call. */
class BacklogUiTest {
    @get:Rule val testName = TestName()

    private val isCsvTest get() = testName.methodName in setOf(
        "todaySettingsSharesAllHabitsOnce",
        "reportSettingsSharesAllHabitsOnce",
        "allRecordsSettingsSharesAllHabitsOnce",
        "detailShareIncludesOnlyTheOpenedHabit",
        "settingsCsvShowsDirectoryFailureAndRetries",
        "detailCsvShowsDirectoryFailureAndRetries",
    )
    private val context=ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get()=context.component
    private val instrument=InstrumentationRegistry.getInstrumentation()
    private val device=UiDevice.getInstance(instrument)
    private val dir get()=File(context.getExternalFilesDir(null),"backlog-ui").apply {mkdirs()}
    private val store get()=MealStore.get(context)
    @Before fun setup() {
        require(context.packageName=="org.isoron.uhabits.quality")
        runBlocking {PcSync.get(context).disconnect()}
        app.habitList.removeAll();store.writableDatabase.delete("meals",null,null)
        app.preferences.theme=ThemeSwitcher.THEME_LIGHT;app.preferences.isFirstRun=false
        if (!isCsvTest) {
            device.executeShellCommand("settings put system font_scale 1.0")
            device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
        }
        instrument.runOnMainSync {AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ko"))}
    }
    @After fun cleanup() {
        runBlocking {PcSync.get(context).disconnect()}
        if (!isCsvTest) device.executeShellCommand("settings put system font_scale 1.0")
        app.preferences.theme=ThemeSwitcher.THEME_LIGHT;app.preferences.isDeveloper=false
        app.widgetPreferences.removeWidget(700001)
    }
    private fun shot(id:String) {
        instrument.waitForIdleSync();device.waitForIdle();SystemClock.sleep(400)
        device.dumpWindowHierarchy(File(dir,"$id.xml"));assertTrue(device.takeScreenshot(File(dir,"$id.png")))
    }
    private fun tap(text:String) {
        var target=device.wait(Until.findObject(By.text(text)),1000)
        var tries=0
        while(target==null && tries++<5) {device.swipe(540,1450,540,650,25);target=device.wait(Until.findObject(By.text(text)),600)}
        if(target!=null)target.click() else onView(withText(text)).perform(scrollTo(),click())
        device.waitForIdle()
    }
    private fun habit(name:String,numeric:Boolean=false,archived:Boolean=false)=app.modelFactory.buildHabit().apply {
        this.name=name;type=if(numeric)HabitType.NUMERICAL else HabitType.YES_NO
        unit=if(numeric)"걸음" else "";frequency=Frequency.DAILY;targetValue=if(numeric)9000.0 else 1.0
        isArchived=archived;app.habitList.add(this)
    }
    @Test fun settingsNavigationPreservesPreferenceAcrossRecreation() {
        app.preferences.isShortToggleEnabled=false
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            shot("03-settings-main")
            onView(withText(R.string.pref_toggle_title)).perform(click());assertTrue(app.preferences.isShortToggleEnabled)
            scrollToSettingsPreference(R.string.export_full_backup)
            shot("04-settings-data")
            device.swipe(540,1450,540,650,25)
            shot("settings-data-bottom")
            scenario.recreate()
            assertTrue(app.preferences.isShortToggleEnabled)
        }
        app.preferences.isDeveloper=true
        ActivityScenario.launch(SettingsActivity::class.java).use {
            onView(withId(androidx.preference.R.id.recycler_view)).perform(
                RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(hasDescendant(withText("Enable developer mode")))
            )
            shot("settings-advanced")
            repeat(3) {device.swipe(540,1450,540,650,25)};shot("settings-developer")
        }
    }

    @Test fun todaySettingsSharesAllHabitsOnce() = assertSettingsCsv(TodayActivity::class.java) {
        onView(withContentDescription("설정")).perform(click())
        onView(withText("앱 설정·백업 복원")).perform(click())
    }

    @Test fun reportSettingsSharesAllHabitsOnce() = assertSettingsCsv(ReportActivity::class.java) {
        onView(withContentDescription("설정")).perform(click())
    }

    @Test fun allRecordsSettingsSharesAllHabitsOnce() = assertSettingsCsv(ListHabitsActivity::class.java) {
        openActionBarOverflowOrOptionsMenu(context)
        onView(withText(R.string.action_settings)).perform(click())
    }

    @Test fun detailShareIncludesOnlyTheOpenedHabit() {
        assertDetailCsv()
    }

    @Test fun detailCsvShowsDirectoryFailureAndRetries() {
        assertDetailCsv(blockFirstExport = true)
    }

    @Test fun settingsCsvShowsDirectoryFailureAndRetries() = assertSettingsCsv(
        TodayActivity::class.java,
        blockFirstExport = true,
    ) {
        onView(withContentDescription("설정")).perform(click())
        onView(withText("앱 설정·백업 복원")).perform(click())
    }

    private fun assertDetailCsv(blockFirstExport: Boolean = false) {
        habit("Fixture B", archived = true)
        val a = habit("Fixture A")
        withZipShare(app.intentFactory.startShowHabitActivity(context, a)) { shares, origin ->
            val export: () -> Unit = {
                // Tap the toolbar button that opens the app's detail menu sheet.
                onView(
                    allOf(
                        isDescendantOfA(withId(R.id.toolbar)),
                        withClassName(endsWith("OverflowMenuButton")),
                    ),
                ).perform(click())
                assertTrue(
                    "The detail menu sheet did not display its export row",
                    device.wait(Until.hasObject(By.res(context.packageName, "export")), 5000),
                )
                device.waitForIdle()
                onView(withId(R.id.export)).check(matches(isDisplayingAtLeast(90))).perform(click())
            }
            if (blockFirstExport) assertCsvDirectoryFailure(shares, export)
            export()
            assertZipAndCancelShare(shares, origin, setOf(a.name))
        }
    }

    private fun assertSettingsCsv(
        originClass: Class<out Activity>,
        blockFirstExport: Boolean = false,
        openSettings: () -> Unit,
    ) {
        // Complete the startup migration before creating the two synthetic export rows.
        RoutineRepository(app.db).upgradeWorkoutProgram(app.modelFactory, app.habitList)
        app.habitList.removeAll()
        val b = habit("Fixture B", archived = true)
        val a = habit("Fixture A")
        withZipShare(Intent(context, originClass)) { shares, origin ->
            openSettings()
            onView(withText(R.string.pref_toggle_title)).check(matches(isDisplayed()))
            device.pressBack()
            assertResumed(origin)
            assertNull("Closing settings emitted a share", shares.poll(500, TimeUnit.MILLISECONDS))

            openSettings()
            if (blockFirstExport) {
                assertCsvDirectoryFailure(shares) { clickSettingsPreference(R.string.export_to_csv) }
            }
            clickSettingsPreference(R.string.export_to_csv)
            assertZipAndCancelShare(shares, origin, setOf(a.name, b.name))
        }
    }

    private fun assertCsvDirectoryFailure(shares: LinkedBlockingQueue<Intent>, export: () -> Unit) {
        val externalFiles = requireNotNull(context.getExternalFilesDir(null))
        val saved = File.createTempFile("csv-fixture-", null, externalFiles.parentFile)
        check(saved.delete() && externalFiles.renameTo(saved))
        try {
            // A regular file at the app's external-files path makes CSV mkdirs fail.
            check(externalFiles.createNewFile())
            assertNull(AndroidDirFinder(context).getFilesDir("CSV"))

            lateinit var activity: Activity
            lateinit var root: View
            lateinit var listener: ViewTreeObserver.OnPreDrawListener
            val notices = mutableSetOf<TextView>()
            val noticeShown = CountDownLatch(1)
            val snackbarId = com.google.android.material.R.id.snackbar_text
            instrument.runOnMainSync {
                activity = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).single()
                root = activity.window.decorView
                val message = activity.getString(R.string.could_not_export)
                listener = ViewTreeObserver.OnPreDrawListener {
                    root.findViewById<TextView>(snackbarId)
                        ?.takeIf { it.isShown && it.text.toString() == message }
                        ?.let {
                            if (notices.add(it)) noticeShown.countDown()
                        }
                    true
                }
                root.viewTreeObserver.addOnPreDrawListener(listener)
            }
            try {
                export()
                assertTrue("CSV failure message did not appear", noticeShown.await(5, TimeUnit.SECONDS))
                assertTrue(device.wait(Until.gone(By.text(activity.getString(R.string.could_not_export))), 5000))
                assertNull("Directory failure launched a share", shares.poll(500, TimeUnit.MILLISECONDS))
                assertResumed(activity)
                instrument.runOnMainSync { assertEquals(1, notices.size) }
            } finally {
                instrument.runOnMainSync { root.viewTreeObserver.removeOnPreDrawListener(listener) }
            }
        } finally {
            check(!externalFiles.exists() || externalFiles.delete())
            check(saved.renameTo(externalFiles))
        }
    }

    private fun scrollToSettingsPreference(title: Int) {
        onView(withId(androidx.preference.R.id.recycler_view)).perform(
            RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(hasDescendant(withText(title)))
        )
    }

    private fun clickSettingsPreference(title: Int) {
        scrollToSettingsPreference(title)
        onView(withText(title)).perform(click())
    }

    private fun withZipShare(intent: Intent, verify: (LinkedBlockingQueue<Intent>, Activity) -> Unit) {
        val shares = LinkedBlockingQueue<Intent>()
        val callback = IntentCallback { outgoing ->
            if (outgoing.action == Intent.ACTION_SEND) shares.add(Intent(outgoing))
        }
        val monitor = IntentMonitorRegistry.getInstance()
        monitor.addIntentCallback(callback)
        val origin = instrument.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            verify(shares, origin)
        } finally {
            monitor.removeIntentCallback(callback)
            instrument.runOnMainSync { origin.finish() }
        }
    }

    @Suppress("DEPRECATION")
    private fun assertZipAndCancelShare(shares: LinkedBlockingQueue<Intent>, origin: Activity, names: Set<String>) {
        val share = requireNotNull(shares.poll(10, TimeUnit.SECONDS)) { "No CSV share was launched" }
        assertEquals("application/zip", share.type)
        assertTrue(share.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = requireNotNull(share.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals(context.packageName, uri.authority)
        val contents = ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri))).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        }
        val habitRows = contents.getValue("Habits.csv").lineSequence().drop(1).filter { it.isNotBlank() }.toList()
        assertEquals(names.size, habitRows.size)
        for (name in names) assertTrue("Missing habit $name", habitRows.any { name in it })
        assertEquals(names, contents.keys.filter { it.endsWith("/Checkmarks.csv") }
            .map { it.substringBefore('/').substringAfter(' ') }.toSet())

        // Bluetooth is the ZIP handler on the isolated AOSP API 28 image.
        assertTrue("Android did not show the share target", device.wait(Until.hasObject(By.pkg("com.android.bluetooth")), 5000))
        device.pressBack()
        assertResumed(origin)
        assertNull("Canceling the share launched it again", shares.poll(500, TimeUnit.MILLISECONDS))
    }

    private fun assertResumed(activity: Activity) {
        instrument.waitForIdleSync()
        instrument.runOnMainSync {
            val resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            assertTrue("Did not return to ${activity.localClassName}", activity in resumed)
        }
    }
    @Test fun automationKeepsStableTargetActionAndRotation() {
        habit("보관된 루틴",archived=true)
        val boolean=habit("Daily review");val numeric=habit("걸음 수",true)
        val args=Bundle().apply {putLong("habit",numeric.id!!);putInt("action",ACTION_DECREMENT)}
        ActivityScenario.launchActivityForResult<EditSettingActivity>(Intent(context,EditSettingActivity::class.java).putExtra(EXTRA_BUNDLE,args)).use { scenario ->
            shot("05-automation")
            val target=device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("걸음 수.*",java.util.regex.Pattern.DOTALL))),2000)
            assertNotNull(target);target.click();shot("automation-target-picker")
            tap("Daily review");onView(withId(android.R.id.button1)).perform(click())
            onView(withText(R.string.toggle)).perform(scrollTo(),click());scenario.recreate();shot("automation-boolean")
            onView(withId(R.id.buttonSave)).perform(click())
            assertEquals(Activity.RESULT_OK,scenario.result.resultCode)
            val saved=scenario.result.resultData!!.getBundleExtra(EXTRA_BUNDLE)!!
            assertEquals(boolean.id!!,saved.getLong("habit"));assertEquals(ACTION_TOGGLE,saved.getInt("action"))
        }
        assertEquals(3,app.habitList.count())
    }
    @Test fun widgetSearchStagesAndConfirmsEligibleIdOnly() {
        val boolean=habit("월 · 상체 A");val numeric=habit("걸음 수",true);habit("보관된 수치",true,true)
        ActivityScenario.launchActivityForResult<HabitPickerDialog>(Intent(context,HabitPickerDialog::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,700001)).use { scenario ->
            shot("06-routine-picker")
            tap("걸음 수")
            assertTrue(app.widgetPreferences.getHabitIdsFromWidgetId(700001).isEmpty())
            scenario.recreate();shot("picker-selected-rotation")
            onView(withId(android.R.id.button1)).perform(click())
            assertEquals(Activity.RESULT_OK,scenario.result.resultCode)
            assertArrayEquals(longArrayOf(numeric.id!!),app.widgetPreferences.getHabitIdsFromWidgetId(700001))
        }
        ActivityScenario.launch(BooleanHabitPickerDialog::class.java).use {
            assertTrue(device.hasObject(By.text(boolean.name)));assertFalse(device.hasObject(By.text(numeric.name)));shot("155-boolean-picker")
            onView(withHint("루틴 검색")).perform(click(),replaceText("없는 검색어"))
            assertTrue(device.wait(Until.hasObject(By.text("검색 결과가 없어요")),3000));shot("picker-empty-search")
            closeSoftKeyboard();onView(withId(android.R.id.button2)).perform(click())
        }
        assertArrayEquals(longArrayOf(numeric.id!!),app.widgetPreferences.getHabitIdsFromWidgetId(700001))
        ActivityScenario.launch(NumericalHabitPickerDialog::class.java).use {
            assertFalse(device.hasObject(By.text(boolean.name)));assertTrue(device.hasObject(By.text(numeric.name)));shot("155-numeric-picker")
        }
        app.habitList.removeAll()
        ActivityScenario.launch(NumericalHabitPickerDialog::class.java).use {
            assertTrue(device.wait(Until.hasObject(By.text("선택할 루틴이 없어요")),3000));shot("07-routine-picker-empty")
            assertTrue(device.hasObject(By.text("Loop 열기")))
        }
    }
    @Test fun pcUnconfiguredAndRealLocalConnectionFailurePreserveRecords() {
        habit("보존할 루틴")
        val sync=PcSync.get(context)
        val before=sync.exportRecords().mapValues {it.value.toString()}
        ActivityScenario.launch(PcConnectionActivity::class.java).use {
            shot("01-pc-unconfigured")
            assertFalse(device.hasObject(By.text("지금 동기화")))
        }
        runBlocking { sync.configure(JSONObject().put("url","https://127.0.0.1:1").put("token","a".repeat(32)).put("fingerprint","a".repeat(64)).put("server_id","00000000-0000-4000-8000-000000000001").toString()) }
        ActivityScenario.launch(PcConnectionActivity::class.java).use {
            tap("지금 동기화")
            assertTrue(device.wait(Until.hasObject(By.text(java.util.regex.Pattern.compile("PC에 연결하지\\s+못했어요"))),15000))
            shot("02-pc-error");tap("진단 상세")
            repeat(2) {device.swipe(540,1450,540,550,25)}
            shot("pc-error-diagnostics")
            assertTrue(device.hasObject(By.textContains("127.0.0.1")))
            tap("연결 해제");onView(withId(android.R.id.button1)).perform(click())
            assertTrue(device.wait(Until.hasObject(By.text("아직 연결하지 않았어요")),5000))
            repeat(3) {device.swipe(540,550,540,1450,25)}
            shot("174-pc-disconnected")
            assertFalse(sync.isConfigured)
        }
        assertEquals(before,sync.exportRecords().mapValues {it.value.toString()})
    }
    @Test fun mealAnalysisPresentationAndManualRecoveryPreserveDraft() {
        ActivityScenario.launch(MealActivity::class.java).use { shot("10-meal-pc-unconfigured") }
        val id=store.create(java.time.LocalDate.now().toString())
        // Exercise the stored-photo UI with a realistic bounded JPEG, not the full generation PNG.
        val bitmap=instrument.context.assets.open("backlog-meal-photo.png").use { android.graphics.BitmapFactory.decodeStream(it) }
        val preview=android.graphics.Bitmap.createScaledBitmap(bitmap,640,640,false)
        val bytes=java.io.ByteArrayOutputStream().use { out -> preview.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,out);out.toByteArray() }
        preview.recycle();bitmap.recycle()
        val photo = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        val title = "계측용 식사 초안"
        val draft = store.get(id)!!.payload!!.put("photo", photo).put("title", title)
        store.save(id, draft)
        val before=store.get(id)!!.payload!!.toString()
        ActivityScenario.launch(MealActivity::class.java).use { scenario ->
            tap("$title · 확인 전 · 임시 저장")
            val completion = CompletableDeferred<Unit>()
            val progress = "메뉴와 섭취량을 분석하고 있어요…"
            val noFood = "음식을 식별하지 못했어요. 사진을 바꾸거나 직접 입력해 주세요."
            val analyze: suspend () -> String = {
                completion.await()
                error(noFood)
            }
            // Exercise the running task and error rendering with a suspended synthetic response.
            scenario.onActivity {
                MealActivity::class.java.getDeclaredMethod("task", String::class.java, Function1::class.java)
                    .apply { isAccessible = true }.invoke(it, progress, analyze)
            }
            assertTrue(device.wait(Until.hasObject(By.text(progress)), 3000))
            shot("08-meal-analysis-progress")
            onView(withText("음식 직접 입력")).check(matches(not(isEnabled())))
            completion.complete(Unit)
            assertTrue(device.wait(Until.hasObject(By.text(noFood)), 3000))
            shot("09-meal-no-food")
            assertEquals(before, store.get(id)!!.payload!!.toString())
            scenario.recreate()
            onView(withContentDescription("식사 이름 변경, $title")).check(matches(isDisplayed()))
            assertEquals(before, store.get(id)!!.payload!!.toString())
            tap("음식 직접 입력")
            onView(withContentDescription("음식 이름")).perform(replaceText("취소할 음식"))
            closeSoftKeyboard()
            onView(withId(android.R.id.button2)).perform(click())
            assertEquals(before,store.get(id)!!.payload!!.toString())
            tap("메뉴·칼로리 분석")
            assertTrue(device.wait(Until.hasObject(By.text("전송하고 분석")),3000));onView(withId(android.R.id.button2)).perform(click())
            assertEquals(before,store.get(id)!!.payload!!.toString())
            tap("음식 직접 입력")
            onView(withContentDescription("음식 이름")).perform(replaceText("밥"))
            onView(withContentDescription("먹은 양 (g)")).perform(replaceText("100"))
            onView(withContentDescription("100g당 칼로리 (kcal)")).perform(replaceText("130"))
            closeSoftKeyboard();onView(withId(android.R.id.button1)).perform(click())
            val saved = store.get(id)!!.payload!!
            val items = saved.getJSONArray("items")
            assertEquals(1, items.length())
            val food = items.getJSONObject(0)
            assertEquals("밥", food.getString("name"))
            assertEquals(100.0, food.getDouble("grams"), 0.0)
            assertEquals(130.0, food.getDouble("kcal_per_100g"), 0.0)
            assertEquals(photo, saved.getString("photo"))
            assertFalse(saved.getBoolean("confirmed"))
            assertFalse(device.hasObject(By.text(noFood)))
        }
    }
    @Test fun darkLargeTextSettingsAndPickerKeepActionsReachable() {
        habit("아주 긴 이름의 수치형 매일 걷기와 스트레칭 기록",true)
        app.preferences.theme=ThemeSwitcher.THEME_DARK
        device.executeShellCommand("settings put system font_scale 1.3")
        ActivityScenario.launch(SettingsActivity::class.java).use {shot("dark-large-settings");tap("데이터·백업");shot("dark-large-settings-data")}
        ActivityScenario.launch(NumericalHabitPickerDialog::class.java).use {
            shot("dark-large-picker")
            onView(withHint("루틴 검색")).perform(click(),replaceText("걷기"))
            device.findObject(By.text("걷기")).click();assertTrue(device.wait(Until.hasObject(By.pkg("com.android.inputmethod.latin")),4000));shot("dark-large-picker-ime")
            closeSoftKeyboard();onView(withId(android.R.id.button2)).perform(click())
        }
    }
}
