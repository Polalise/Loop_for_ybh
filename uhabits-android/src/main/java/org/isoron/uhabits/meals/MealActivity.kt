/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.inject.HabitsActivityComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.sync.PcSync
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** Extends the incumbent native visual system: photo, editable foods, confirmed diary. */
class MealActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val store by lazy { MealStore.get(this) }
    private val sync by lazy { PcSync.get(this) }
    private var day = LocalDate.now().toString()
    private var activeId: String? = null
    private var busy = false
    private var message = ""
    private lateinit var body: LinearLayout
    private val cameraFile get() = File(cacheDir, "meal-camera.jpg")
    private val gallery = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPhoto(uri)
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) importPhoto(FileProvider.getUriForFile(this, packageName, cameraFile))
        else cameraFile.delete()
    }
    private val exportBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) task("식사 백업을 저장하고 있어요…") {
            withContext(Dispatchers.IO) {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(store.backup().toString().toByteArray(Charsets.UTF_8)) }
                    ?: error("백업 파일을 열지 못했습니다.")
            }
            "식사와 사진을 백업했습니다. 개인 파일이므로 안전하게 보관해 주세요."
        }
    }
    private val importBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) task("식사 백업을 복원하고 있어요…") {
            withContext(Dispatchers.IO) {
                val bytes = contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer); if (count < 0) break
                        require(out.size() + count <= 64 * 1024 * 1024) { "64MB 이하의 식사 백업을 선택해 주세요." }
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                } ?: error("백업 파일을 열지 못했습니다.")
                store.restore(JSONObject(bytes.toString(Charsets.UTF_8)))
            }
            "식사 백업을 앱에 복원했습니다. PC 동기화는 별도로 실행해 주세요."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = (application as HabitsApplication).component
        HabitsActivityComponent::class.create(parent = app, activityContext = this).themeSwitcher.apply()
        val dark = androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground)) < 0.5
        theme.applyStyle(if (dark) R.style.MealScreenDark else R.style.MealScreenLight, true)
        day = savedInstanceState?.getString("meal_day") ?: intent.getStringExtra("date") ?: day
        activeId = savedInstanceState?.getString("meal_id")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (activeId != null) { activeId = null; render() } else finish()
            }
        })
        render()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("meal_day", day); outState.putString("meal_id", activeId)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private fun color(attr: Int): Int = android.util.TypedValue().also { theme.resolveAttribute(attr, it, true) }.data
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun text(value: String, size: Float = 15f, muted: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(6), 0, dp(6))
    }
    private fun heading(value: String) {
        body.addView(text(value, 24f).apply { setTypeface(typeface, Typeface.BOLD); ViewCompat.setAccessibilityHeading(this, true) })
    }
    private fun action(label: String, primary: Boolean = false, run: () -> Unit) {
        body.addView(MaterialButton(this).apply {
            text = label; textSize = 15f; isAllCaps = false; minHeight = dp(52); cornerRadius = dp(12)
            setTextColor(color(if (primary) R.attr.routineOnPrimary else R.attr.routinePrimary))
            backgroundTintList = ColorStateList.valueOf(color(if (primary) R.attr.routinePrimary else R.attr.routineSurface))
            isEnabled = !busy
            setOnClickListener { run() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }
    private fun render() {
        val root = column().apply { setBackgroundColor(color(R.attr.routineBackground)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        window.statusBarColor = color(R.attr.routineBackground)
        window.navigationBarColor = window.statusBarColor
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground)) > 0.5
            isAppearanceLightNavigationBars = isAppearanceLightStatusBars
        }
        body = column().apply { setPadding(dp(20), dp(12), dp(20), dp(32)) }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(body) }, LinearLayout.LayoutParams(-1, -1))
        setContentView(root)
        val meal = activeId?.let { store.get(it) }
        if (meal?.payload != null) editor(meal) else { activeId = null; diary() }
        if (message.isNotEmpty()) body.addView(text(message, 14f, true).apply { accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE })
        if (busy) body.addView(text("처리 중이에요. 사진과 기록은 앱에 보관됩니다.", 14f, true))
    }
    private fun diary() {
        heading("식사 기록")
        body.addView(text("사진으로 한 끼를 기록하고, 메뉴와 양을 확인해 주세요.", muted = true))
        action("날짜 · $day") {
            val selected = LocalDate.parse(day)
            DatePickerDialog(this, { _, y, m, d -> day = LocalDate.of(y, m + 1, d).toString(); render() }, selected.year, selected.monthValue - 1, selected.dayOfMonth).show()
        }
        val meals = store.all().filter { it.payload?.optString("date") == day }
        val total = meals.filter { it.payload!!.optBoolean("confirmed") }.sumOf { MealStore.total(it.payload!!) }
        body.addView(text("확인한 식사 합계 · 약 ${kcal(total)} kcal", 19f).apply { setTypeface(typeface, Typeface.BOLD) })
        action("식사 추가", true) { activeId = store.create(day); message = ""; render() }
        if (meals.isEmpty()) body.addView(text("아직 기록한 식사가 없어요. 촬영하거나 사진을 선택해 시작해 보세요.", muted = true))
        for (meal in meals) {
            val p = meal.payload!!
            val state = if (p.optBoolean("confirmed")) "약 ${kcal(MealStore.total(p))} kcal" else "확인 전 · 임시 저장"
            action("${p.getString("title")} · $state${if (meal.dirty) " · 동기화 대기" else ""}") { activeId = meal.id; message = ""; render() }
        }
        action("식사 기록 PC 동기화") { synchronize() }
        action("식사·사진 백업 내보내기") { exportBackup.launch("Loop-meals-${LocalDate.now()}.json") }
        action("식사 백업 복원") {
            MaterialAlertDialogBuilder(this).setTitle("식사 백업 복원")
                .setMessage("선택한 파일의 식사를 앱에 합칩니다. 같은 식사 ID가 있으면 백업 내용으로 교체하며, 다른 식사와 습관 기록은 유지합니다.")
                .setNegativeButton("취소", null).setPositiveButton("백업 파일 선택") { _, _ -> importBackup.launch(arrayOf("application/json", "text/plain")) }.show()
        }
        action(if (sync.isConfigured) "PC 연결 확인" else "PC 연결 설정") { startActivity(Intent(this, PcConnectionActivity::class.java)) }
        body.addView(text("분석에는 PC 서버와 인터넷 연결이 필요해요. 사진 속 중량·조리법은 추정하므로 결과를 확인해 주세요.", 13f, true))
        action("오늘 화면으로") { finish() }
    }
    private fun editor(meal: Meal) {
        val p = meal.payload!!
        heading(p.getString("title"))
        body.addView(text("${p.getString("date")} · 변경 내용은 앱에 임시 저장돼요.", 13f, true))
        if (p.getJSONArray("items").length() > 0) {
            body.addView(text("약 ${kcal(MealStore.total(p))} kcal · ${if (p.optBoolean("confirmed")) "저장됨" else "확인 전"}", 20f).apply { setTypeface(typeface, Typeface.BOLD) })
        }
        action("식사 이름 변경") { editTitle(meal.id) }
        val photo = p.getString("photo")
        if (photo.isNotEmpty()) {
            val bytes = android.util.Base64.decode(photo, android.util.Base64.NO_WRAP)
            body.addView(ImageView(this).apply {
                setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)); adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = "등록한 식사 사진"
                background = GradientDrawable().apply { setColor(color(R.attr.routineSurface)); cornerRadius = dp(12).toFloat() }; clipToOutline = true
            }, LinearLayout.LayoutParams(-1, dp(220)))
        }
        action("사진 촬영") {
            try {
                camera.launch(FileProvider.getUriForFile(this, packageName, cameraFile))
            } catch (_: Exception) { message = "카메라를 열 수 없습니다. 사진 선택을 이용해 주세요."; render() }
        }
        action("사진 선택") { gallery.launch(arrayOf("image/*")) }
        if (photo.isNotEmpty()) {
            action("메뉴·칼로리 분석", true) { confirmAnalysis(meal.id, false) }
            action("새로 분석 요청") { confirmAnalysis(meal.id, true) }
        }
        body.addView(text("음식별 섭취량", 19f).apply { setTypeface(typeface, Typeface.BOLD) })
        val items = p.getJSONArray("items")
        for (index in 0 until items.length()) {
            val food = items.getJSONObject(index)
            body.addView(text("${food.getString("name")} · ${kcal(food.getDouble("grams"))}g · 약 ${kcal(food.getDouble("grams") * food.getDouble("kcal_per_100g") / 100)} kcal", 16f))
            body.addView(text(food.getString("source"), 12f, true))
            action("${food.getString("name")} 수정·삭제") { editFood(meal.id, index) }
        }
        action("음식 직접 추가") { editFood(meal.id, null) }
        body.addView(text("한 끼 합계 · 약 ${kcal(MealStore.total(p))} kcal", 21f).apply { setTypeface(typeface, Typeface.BOLD) })
        if (p.getString("note").isNotBlank()) body.addView(text(p.getString("note"), 13f, true))
        action("확인하고 식사 저장", true) {
            if (items.length() == 0) { message = "음식을 추가하거나 사진을 분석해 주세요."; render(); return@action }
            store.save(meal.id, p.put("confirmed", true)); activeId = null; message = "식사를 앱에 저장했습니다."
            render()
            if (sync.isConfigured) synchronize()
        }
        action("목록으로 · 임시 저장 유지") { activeId = null; message = ""; render() }
        action("이 식사 삭제") {
            MaterialAlertDialogBuilder(this).setTitle("식사 기록 삭제").setMessage("이 식사와 사진을 기록에서 삭제할까요? PC에도 다음 동기화 때 반영됩니다.")
                .setNegativeButton("취소", null).setPositiveButton("삭제") { _, _ -> store.save(meal.id, null); activeId = null; render(); if (sync.isConfigured) synchronize() }.show()
        }
    }
    private fun editTitle(id: String) {
        val p = store.get(id)?.payload ?: return
        val input = EditText(this).apply { setText(p.getString("title")); hint = "아침, 점심, 저녁, 간식" }
        val dialog = MaterialAlertDialogBuilder(this).setTitle("식사 이름").setView(input).setNegativeButton("취소", null).setPositiveButton("저장", null).create()
        dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
            val title = input.text.toString().trim()
            if (title.isEmpty() || title.length > 100) { input.error = "1~100자로 입력해 주세요."; return@setOnClickListener }
            store.save(id, p.put("title", title)); dialog.dismiss(); render()
        } }; dialog.show()
    }
    private fun editFood(id: String, index: Int?) {
        val p = store.get(id)?.payload ?: return
        val items = p.getJSONArray("items")
        if (index == null && items.length() >= 30) { message = "음식은 한 끼에 최대 30개까지 기록할 수 있어요."; render(); return }
        val old = index?.let { items.getJSONObject(it) }
        val form = column().apply { setPadding(dp(24), 0, dp(24), 0) }
        fun field(label: String, value: String, numeric: Boolean = false): EditText {
            form.addView(text(label, 14f))
            return EditText(this).apply {
                setText(value); hint = label; contentDescription = label; minHeight = dp(48)
                inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT
                form.addView(this)
            }
        }
        val name = field("음식 이름", old?.getString("name") ?: "")
        val grams = field("먹은 양 (g)", old?.getDouble("grams")?.let { kcal(it) } ?: "100", true)
        val density = field("100g당 칼로리 (kcal)", old?.getDouble("kcal_per_100g")?.let { kcal(it) } ?: "", true)
        val builder = MaterialAlertDialogBuilder(this).setTitle(if (old == null) "음식 추가" else "음식 수정")
            .setView(ScrollView(this).apply { addView(form) }).setNegativeButton("취소", null).setPositiveButton("반영", null)
        if (index != null) builder.setNeutralButton("삭제") { _, _ -> items.remove(index); store.save(id, p.put("confirmed", false)); render() }
        val dialog = builder.create()
        dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
            val n = name.text.toString().trim(); val g = grams.text.toString().toDoubleOrNull(); val k = density.text.toString().toDoubleOrNull()
            if (n.isEmpty() || n.length > 100) { name.error = "1~100자로 입력해 주세요."; return@setOnClickListener }
            if (g == null || !g.isFinite() || g !in 0.0..10000.0) { grams.error = "0~10000g으로 입력해 주세요."; return@setOnClickListener }
            if (k == null || !k.isFinite() || k !in 0.0..1000.0) { density.error = "0~1000 kcal로 입력해 주세요."; return@setOnClickListener }
            val source = if (old != null && old.getString("name") == n && old.getDouble("kcal_per_100g") == k) old.getString("source") else "사용자 입력"
            val food = JSONObject().put("name", n).put("grams", g).put("kcal_per_100g", k).put("source", source)
            if (index == null) items.put(food) else items.put(index, food)
            store.save(id, p.put("confirmed", false)); dialog.dismiss(); render()
        } }; dialog.show()
    }
    private fun importPhoto(uri: Uri) {
        val id = activeId ?: return
        task("사진을 준비하고 있어요…") {
            val encoded = withContext(Dispatchers.IO) {
                MealPhotos.prepare(this@MealActivity, uri)
            }
            val payload = store.get(id)?.payload ?: return@task "기록이 삭제되어 사진을 반영하지 않았습니다."
            store.save(id, payload.put("photo", encoded).put("confirmed", false).put("items", JSONArray()).put("note", ""), newPhoto = true)
            cameraFile.delete()
            "사진을 앱에 보관했습니다. 메뉴를 분석하거나 직접 입력해 주세요."
        }
    }
    private fun confirmAnalysis(id: String, fresh: Boolean) {
        MaterialAlertDialogBuilder(this).setTitle(if (fresh) "새 분석 요청" else "식사 사진 분석")
            .setMessage("이 식사 사진을 연결된 PC와 OpenAI API로 전송해 분석합니다. API 사용료가 발생할 수 있어요. 사진은 앱과 동기화된 PC에 보관되며, 분석 결과는 중량·조리법에 따라 오차가 있어요.${if (fresh) " 새 요청은 이전 분석과 별도로 과금될 수 있습니다." else ""}")
            .setNegativeButton("취소", null).setPositiveButton("전송하고 분석") { _, _ ->
                if (fresh) store.newAnalysis(id)
                task("메뉴와 섭취량을 분석하고 있어요…") {
                    val meal = store.get(id) ?: error("기록을 찾을 수 없습니다.")
                    val result = sync.mealRequest("/v1/meals/analyze", JSONObject().put("request_id", meal.analysisId).put("photo", meal.payload!!.getString("photo")))
                    val payload = store.get(id)?.payload ?: return@task "기록이 삭제되어 결과를 반영하지 않았습니다."
                    store.save(id, payload.put("items", result.getJSONArray("items")).put("note", result.getString("note")).put("confirmed", false))
                    if (result.getJSONArray("items").length() == 0) "음식을 식별하지 못했어요. 사진을 바꾸거나 직접 입력해 주세요." else "메뉴와 양을 확인하고 식사를 저장해 주세요."
                }
            }.show()
    }
    private fun synchronize() = task("식사 기록을 PC와 동기화하고 있어요…") {
        withContext(Dispatchers.IO) { store.synchronize(sync) }
    }
    private fun task(progress: String, block: suspend () -> String) {
        if (busy) return
        busy = true; message = progress; render()
        scope.launch {
            try { message = block() }
            catch (e: CancellationException) { throw e }
            catch (e: MealConflict) {
                message = "식사 수정 충돌 · 선택 필요"
                MaterialAlertDialogBuilder(this@MealActivity).setTitle("어떤 식사 기록을 사용할까요?")
                    .setMessage("${e.message}\n앱: ${store.get(e.mealId)?.payload?.optString("title") ?: "삭제됨"}\nPC: ${e.remote.optJSONObject("payload")?.optString("title") ?: "삭제됨"}")
                    .setNegativeButton("나중에", null).setNeutralButton("PC 기록 사용") { _, _ -> store.resolve(e, false); synchronize() }
                    .setPositiveButton("앱 기록 사용") { _, _ -> store.resolve(e, true); synchronize() }.show()
            }
            catch (e: Exception) { message = e.message ?: "처리하지 못했습니다. 앱 기록은 보관됩니다." }
            finally { busy = false; if (!isFinishing && !isDestroyed) render() }
        }
    }
    private fun kcal(value: Double) = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
}
