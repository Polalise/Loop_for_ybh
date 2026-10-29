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
import android.view.View
import android.widget.ProgressBar
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.activities.common.dialogs.ShowcaseDialogBuilder as MaterialAlertDialogBuilder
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
    private var pendingReviewId: String? = null
    private val reviewPhotoFile get() = File(cacheDir, "meal-photo-review.txt")
    private var busy = false
    private var message = ""
    private var taskFailed = false
    private var failedAnalysisId: String? = null
    private var analysisInProgressId: String? = null
    private var noFoodAnalysisId: String? = null
    private val expandedPhotos = mutableSetOf<String>()
    private lateinit var body: LinearLayout
    private lateinit var footer: LinearLayout
    private var contentScroll: ScrollView? = null
    private var restoreScroll = 0
    private var appliedTheme = -1
    private var appliedBlack = false
    private var editorDialog: androidx.appcompat.app.AlertDialog? = null
    private var editorSnapshot: (() -> Bundle)? = null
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
                contentResolver.openOutputStream(uri, "wt")?.use { store.writeBackup(it) }
                    ?: error("백업 파일을 열지 못했습니다.")
            }
            "식사와 사진을 백업했습니다. 개인 파일이므로 안전하게 보관해 주세요."
        }
    }
    private val importBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) task("식사 백업을 복원하고 있어요…") {
            withContext(Dispatchers.IO) {
                contentResolver.openInputStream(uri)?.use { store.readBackup(it) }
                    ?: error("백업 파일을 열지 못했습니다.")
            }
            "식사 백업을 앱에 복원했습니다. PC 동기화는 별도로 실행해 주세요."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = (application as HabitsApplication).component
        HabitsActivityComponent::class.create(parent = app, activityContext = this).themeSwitcher.apply()
        val dark = androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground)) < 0.5
        theme.applyStyle(when {
            dark && app.preferences.isPureBlackEnabled -> R.style.ShowcaseHomeBlack
            dark -> R.style.ShowcaseHomeDark
            else -> R.style.ShowcaseHomeLight
        }, true)
        theme.applyStyle(if (dark) R.style.ShowcaseLifestyleDark else R.style.ShowcaseLifestyleLight, true)
        theme.applyStyle(if(dark && app.preferences.isPureBlackEnabled) R.style.MealReviewGroundBlack else if(dark) R.style.MealReviewGroundDark else R.style.MealReviewGroundLight,true)
        appliedTheme = app.preferences.theme; appliedBlack = app.preferences.isPureBlackEnabled
        day = savedInstanceState?.getString("meal_day") ?: intent.getStringExtra("date") ?: day
        activeId = savedInstanceState?.getString("meal_id")
        pendingReviewId = savedInstanceState?.getString("photo_review_id")?.takeIf { reviewPhotoFile.isFile }
        taskFailed = savedInstanceState?.getBoolean("task_failed") ?: false
        message = savedInstanceState?.getString("task_message").orEmpty()
        failedAnalysisId = savedInstanceState?.getString("failed_analysis")
        noFoodAnalysisId = savedInstanceState?.getString("no_food_analysis")
        savedInstanceState?.getStringArrayList("expanded_photos")?.let { expandedPhotos.addAll(it) }
        restoreScroll = savedInstanceState?.getInt("meal_scroll") ?: 0
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goBack()
            }
        })
        render()
        savedInstanceState?.getBundle("meal_editor")?.let { restoreEditor(it) }
    }
    override fun onResume() {
        super.onResume()
        val prefs = (application as HabitsApplication).component.preferences
        if (prefs.theme != appliedTheme || prefs.isPureBlackEnabled != appliedBlack) recreate()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("task_failed", taskFailed)
        outState.putString("task_message", message)
        outState.putString("failed_analysis", failedAnalysisId)
        outState.putStringArrayList("expanded_photos", ArrayList(expandedPhotos))
        outState.putString("photo_review_id", pendingReviewId)
        outState.putString("meal_day", day); outState.putString("meal_id", activeId)
        outState.putInt("meal_scroll", contentScroll?.scrollY ?: 0)
        if (editorDialog?.isShowing == true) editorSnapshot?.invoke()?.let { outState.putBundle("meal_editor", it) }
        else outState.remove("meal_editor")
        super.onSaveInstanceState(outState)
        outState.putString("no_food_analysis",noFoodAnalysisId)
    }
    override fun onDestroy() {
        editorDialog?.setOnDismissListener(null)
        editorDialog?.dismiss()
        editorDialog = null; editorSnapshot = null
        scope.cancel(); super.onDestroy()
    }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private fun color(attr: Int): Int = android.util.TypedValue().also { theme.resolveAttribute(attr, it, true) }.data
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun text(value: String, size: Float = 15f, muted: Boolean = false) = TextView(this).apply {
        text = org.isoron.uhabits.activities.common.views.BacklogUi(this@MealActivity).phrases(value); textSize = size; setTextColor(color(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(6), 0, dp(6))
    }
    private fun heading(value: String, parent: LinearLayout = body) {
        parent.addView(text(value, 18f).apply { setTypeface(typeface, Typeface.BOLD); ViewCompat.setAccessibilityHeading(this, true) })
    }
    private fun card(): LinearLayout = column().apply {
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = GradientDrawable().apply { setColor(color(R.attr.routineSurface)); cornerRadius = dp(20).toFloat() }
        body.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(8) })
    }
    private fun makeAction(label: String, primary: Boolean = false, run: () -> Unit) = MaterialButton(this).apply {
        text = label;letterSpacing=0f;setTypeface(typeface,Typeface.BOLD); textSize = 15f; isAllCaps = false; minHeight = dp(48); cornerRadius = dp(12)
        insetTop = 0; insetBottom = 0; elevation = 0f; stateListAnimator = null; letterSpacing = 0f
        setTextColor(color(if (primary) R.attr.routineOnPrimary else R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(color(if (primary) R.attr.routinePrimary else R.attr.routineCompleted))
        isEnabled = !busy; alpha = if (busy) 0.5f else 1f
        setOnClickListener { if (!busy) run() }
    }
    private fun quietAction(label:String,run:()->Unit) = MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text=label;isAllCaps=false;textSize=15f;letterSpacing=0f;minHeight=dp(48);strokeWidth=0
        insetTop=0;insetBottom=0;elevation=0f;stateListAnimator=null
        backgroundTintList=ColorStateList.valueOf(android.graphics.Color.TRANSPARENT);setTextColor(color(R.attr.routinePrimary))
        isEnabled=!busy;alpha=if(busy)0.5f else 1f
        setOnClickListener { if(!busy)run() }
    }
    private fun mealMetadata(meal:Meal,editable:Boolean=true) {
        val payload=meal.payload!!
        card().apply {
            listOf("날짜" to dateName(payload.getString("date")),"식사 이름" to payload.getString("title")).forEachIndexed { index,(label,value) ->
                val row=LinearLayout(this@MealActivity).apply { gravity=Gravity.CENTER_VERTICAL }
                row.addView(text(label,13f,true),LinearLayout.LayoutParams(dp(80),-2))
                val valueView=if(editable)quietAction(value) { if(index==0)chooseDate(meal.id)else editTitle(meal.id) }.apply {
                    gravity=Gravity.START or Gravity.CENTER_VERTICAL
                    contentDescription=if(index==0)"식사 날짜 변경, $value" else "식사 이름 변경, $value"
                } else text(value,16f)
                row.addView(valueView,LinearLayout.LayoutParams(0,-2,1f));addView(row)
            }
        }
    }
    private fun action(label: String, primary: Boolean = false, parent: LinearLayout = body, run: () -> Unit) {
        parent.addView(makeAction(label, primary, run), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }
    private fun control(kind: String, description: String, run: () -> Unit) = MealActionIcon(this, kind).apply {
        contentDescription = description; isClickable = true; isFocusable = true
        val selectable = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, selectable, true)
        setBackgroundResource(selectable.resourceId)
        setOnClickListener { run() }; layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }
    private fun goBack() { if (pendingReviewId != null) { pendingReviewId = null; reviewPhotoFile.delete(); render(); return }; if (activeId != null) { activeId = null; message = ""; taskFailed = false; render() } else finish() }
    private fun render(preservePosition: Boolean = false) {
        val oldY = if (preservePosition) contentScroll?.scrollY ?: 0 else restoreScroll
        restoreScroll = 0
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
        val meal = activeId?.let { store.get(it) }?.takeIf { it.payload != null }
        if (meal == null) { activeId = null; pendingReviewId = null; reviewPhotoFile.delete() }
        if (pendingReviewId != null && !reviewPhotoFile.isFile) { pendingReviewId = null; message = "사진 임시 파일이 없어 다시 선택해 주세요." }
        val hasItems = (meal?.payload?.getJSONArray("items")?.length() ?: 0) > 0
        val title = if (pendingReviewId != null) "사진 확인" else if (meal == null) "식사 기록" else if (hasItems) "음식과 양 확인" else if (meal.payload!!.optString("photo").isNotEmpty()) "식사 편집" else "식사 추가"
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(4)) }
        header.addView(control("back", if (meal == null) "식사 기록 닫기" else "목록으로 · 임시 저장 유지") { goBack() })
        header.addView(text(title, 22f).apply { setTypeface(typeface, Typeface.BOLD); ViewCompat.setAccessibilityHeading(this, true) }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(control("more", "식사 관리") { if (!busy) management() }.apply { isEnabled = !busy; alpha = if (busy) 0.4f else 1f })
        root.addView(header)
        if (message.isNotEmpty() && analysisInProgressId == null && !(activeId != null && activeId == noFoodAnalysisId)) root.addView(text("${if (busy) "처리 중 · " else if (taskFailed) "처리 실패 · " else ""}$message", 14f, true).apply {
            setPadding(dp(20), dp(8), dp(20), dp(8)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setTextColor(color(if (taskFailed) com.google.android.material.R.attr.colorError else R.attr.routineMuted))
            if(busy || taskFailed)setBackgroundColor(color(R.attr.routineCompleted))
        })
        if (busy && analysisInProgressId == null) root.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true; indeterminateTintList = ColorStateList.valueOf(color(R.attr.routinePrimary))
            contentDescription = "식사 처리 중"
        }, LinearLayout.LayoutParams(-1, dp(4)))
        body = column().apply { setPadding(dp(20), dp(8), dp(20), dp(20)) }
        contentScroll = ScrollView(this).apply { isFillViewport = true; addView(body) }
        root.addView(contentScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        footer = column().apply { setPadding(dp(20), dp(8), dp(20), dp(12)); setBackgroundColor(color(R.attr.routineSurface)) }
        root.addView(footer)
        if (pendingReviewId != null && meal != null) photoReview(meal) else if (meal != null) editor(meal) else diary()
        footer.visibility=if(footer.childCount==0) View.GONE else View.VISIBLE
        setContentView(root)
        contentScroll?.post { contentScroll?.scrollTo(0, oldY) }
    }
    private fun chooseDate(id: String? = null) {
        if (busy) return
        val selected = LocalDate.parse(if (id == null) day else store.get(id)!!.payload!!.getString("date"))
        org.isoron.uhabits.activities.common.dialogs.ShowcaseDatePickerDialog(this, { _, y, m, d ->
            day = LocalDate.of(y, m + 1, d).toString()
            if (id != null) store.get(id)?.payload?.let { store.save(id, it.put("date", day).put("confirmed", false)) }
            message = ""; render()
        }, selected.year, selected.monthValue - 1, selected.dayOfMonth).show()
    }
    private fun dateName(value: String): String {
        val date = LocalDate.parse(value)
        val format = if (date.year == LocalDate.now().year) "M월 d일 EEEE" else "yyyy년 M월 d일"
        return date.format(java.time.format.DateTimeFormatter.ofPattern(format, Locale.KOREAN))
    }
    private fun diary() {
        if (!sync.isConfigured) {
            val ui=org.isoron.uhabits.activities.common.views.BacklogUi(this)
            val panel=card()
            panel.addView(LinearLayout(this).apply {
                gravity=Gravity.CENTER_VERTICAL
                addView(column().apply {
                    addView(text("PC 연결이 필요해요",20f).apply {setTypeface(typeface,Typeface.BOLD)})
                },LinearLayout.LayoutParams(0,-2,1f))
                addView(ui.image(R.drawable.ill_showcase_pc_pair,128).apply {layoutParams=LinearLayout.LayoutParams(dp(128),dp(96))})
            })
            panel.addView(text("사진 분석을 사용하려면 PC를 연결해 주세요.",14f,true))
            val dark=androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground))<0.5
            val blue=org.isoron.uhabits.activities.common.views.BacklogUi(android.view.ContextThemeWrapper(this,if(dark)R.style.ShowcaseLegacyDark else R.style.ShowcaseLegacyLight))
            panel.addView(blue.button("PC 연결 설정",true) {if(!busy)startActivity(Intent(this,PcConnectionActivity::class.java))}.apply {isEnabled=!busy})
        }
        val dates = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        dates.addView(control("back", "이전 식사 날짜") { if (!busy) { day = LocalDate.parse(day).minusDays(1).toString(); message = ""; render() } })
        dates.addView(makeAction(dateName(day)) { chooseDate() }.apply { contentDescription = "식사 날짜 선택, $day" }, LinearLayout.LayoutParams(0, -2, 1f))
        dates.addView(control("next", "다음 식사 날짜") { if (!busy) { day = LocalDate.parse(day).plusDays(1).toString(); message = ""; render() } })
        body.addView(dates)
        val meals = store.all().filter { it.payload?.optString("date") == day }
        val total = meals.filter { it.payload!!.optBoolean("confirmed") }.sumOf { MealStore.total(it.payload!!) }
        if (meals.isNotEmpty()) card().apply {
            addView(text("확인한 식사 합계 · 약 ${kcal(total)} kcal", 20f).apply { setTypeface(typeface, Typeface.BOLD) })
            addView(text("확인하고 저장한 식사만 합산해요.", 13f, true))
        }
        if (meals.isEmpty()) card().apply {
            addView(text("오늘의 식사",20f).apply {setTypeface(typeface,Typeface.BOLD)})
            addView(ImageView(this@MealActivity).apply {setImageResource(R.drawable.ill_backlog_empty_meal);scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO},LinearLayout.LayoutParams(-1,dp(96)))
            addView(text("아직 기록한 식사가 없어요.",18f).apply {gravity=Gravity.CENTER;setTypeface(typeface,Typeface.BOLD)})
            addView(text("오늘 먹은 음식을 기록해 보세요.",14f,true).apply {gravity=Gravity.CENTER})
            action("음식 직접 입력",true,this) {activeId=store.create(day);message="";render();editFood(activeId!!,null)}
            addView(quietAction("사진으로 식사 추가") {activeId=store.create(day);message="";render()})
            addView(text("PC 연결 없이도 직접 기록할 수 있어요.",13f,true).apply {gravity=Gravity.CENTER})
        }
        meals.forEach { meal ->
            val p = meal.payload!!
            val saved = p.optBoolean("confirmed")
            val state = if (saved) "약 ${kcal(MealStore.total(p))} kcal" else "확인 전 · 임시 저장"
            val syncState = if (sync.isConfigured && meal.dirty) "PC 동기화 대기" else "앱에 저장됨"
            card().apply {
                val row = LinearLayout(this@MealActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                if (p.getString("photo").isNotEmpty()) row.addView(photoView(p.getString("photo"), true),
                    LinearLayout.LayoutParams(dp(80), dp(80)).apply { marginEnd = dp(12) })
                val details = column().apply {
                    addView(text(p.getString("title"), 18f).apply { setTypeface(typeface, Typeface.BOLD) })
                    addView(text("음식 ${p.getJSONArray("items").length()}개 · $state", 14f))
                    addView(text(if (saved) syncState else "임시 저장 · 합계 제외", 12f, true))
                }
                row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(control("next", "${p.getString("title")} 식사 수정") { activeId = meal.id; message = ""; render() })
                addView(row)
                addView(quietAction("식사 수정") { activeId = meal.id; message = ""; render() }.apply { gravity=Gravity.END or Gravity.CENTER_VERTICAL }, LinearLayout.LayoutParams(-1, -2))
            }
        }
        if(meals.isNotEmpty())action("식사 추가",true,footer) {activeId=store.create(day);message="";render()}
    }
    private fun photoView(encoded: String, thumbnail: Boolean = false) = ImageView(this).apply {
        val bytes = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
        setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        scaleType = if (thumbnail) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        contentDescription = if (thumbnail) "저장한 식사 사진" else "등록한 식사 사진"
        background = GradientDrawable().apply { setColor(color(R.attr.routineSurface)); cornerRadius = dp(16).toFloat() }; clipToOutline = true
        if (thumbnail) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun takePhoto() {
        if (busy) return
        try { camera.launch(FileProvider.getUriForFile(this, packageName, cameraFile)) }
        catch (_: Exception) { message = "카메라를 열 수 없습니다. 앨범 선택을 이용해 주세요."; render() }
    }
    private fun choosePhoto() {
        if (busy) return
        MaterialAlertDialogBuilder(this).setTitle("사진 바꾸기").setItems(arrayOf("사진 촬영", "앨범에서 선택")) { _, index ->
            if (index == 0) takePhoto() else gallery.launch(arrayOf("image/*"))
        }.setNegativeButton("취소", null).show()
    }
    private fun editor(meal: Meal) {
        val p = meal.payload!!
        val items = p.getJSONArray("items")
        val hasFoods = items.length() > 0
        val photo = p.getString("photo")
        if (analysisInProgressId==meal.id || (noFoodAnalysisId==meal.id && !hasFoods)) {
            analysisState(meal,analysisInProgressId==meal.id)
            return
        }
        mealMetadata(meal)
        if (photo.isNotEmpty()) {
            if (!hasFoods || meal.id in expandedPhotos) {
                body.addView(photoView(photo), LinearLayout.LayoutParams(-1, dp(if (hasFoods) 180 else 220)).apply { topMargin = dp(12) })
                body.addView(quietAction("사진 바꾸기") { choosePhoto() },LinearLayout.LayoutParams(-1,-2))
            }
            if (hasFoods) action(if (meal.id in expandedPhotos) "사진 접기" else "식사 사진 보기") {
                if (!expandedPhotos.add(meal.id)) expandedPhotos.remove(meal.id)
                render(true)
            }
        } else if (!hasFoods) {
            card().apply {
                addView(ImageView(this@MealActivity).apply { setImageResource(R.drawable.ill_showcase_meal_photo); scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-1, dp(128)))
                addView(text("먹은 식사를 사진으로 남겨요", 18f).apply { gravity = Gravity.CENTER; setTypeface(typeface, Typeface.BOLD) })
                addView(text("사진은 선택 후 앱에 임시 저장돼요.", 12f, true).apply { gravity = Gravity.CENTER })
            }
        } else action("사진 추가") { choosePhoto() }
        if (hasFoods) {
            body.addView(text(if (p.optBoolean("confirmed")) "저장된 식사 · 수정 후 다시 확인해 주세요" else "확인 전 · 메뉴와 양을 확인해 주세요", 13f, true).apply { setTextColor(color(R.attr.routinePrimary)); setPadding(0, dp(14), 0, dp(4)) })
            heading("음식별 섭취량")
            items.let { foods ->
                val list = card()
                for (index in 0 until foods.length()) {
                    val food = foods.getJSONObject(index)
                    val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                    row.addView(makeAction("${food.getString("name")}\n${kcal(food.getDouble("grams"))} g · 약 ${kcal(food.getDouble("grams") * food.getDouble("kcal_per_100g") / 100)} kcal") { editFood(meal.id, index) }.apply {
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                        backgroundTintList = ColorStateList.valueOf(color(R.attr.routineSurface)); setTextColor(color(R.attr.routineText))
                        contentDescription = "${food.getString("name")} 수정·삭제, ${kcal(food.getDouble("grams"))} g"
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(control("edit", "${food.getString("name")} 수정·삭제") { if (!busy) editFood(meal.id, index) })
                    list.addView(row)
                    list.addView(text(food.getString("source"), 12f, true))
                }
            }
            action("음식 직접 추가") { editFood(meal.id, null) }
            if (p.getString("note").isNotBlank()) body.addView(text(p.getString("note"), 13f, true))
            footer.addView(text("한 끼 합계 · 약 ${kcal(MealStore.total(p))} kcal", 20f).apply { setTypeface(typeface, Typeface.BOLD) })
            if (failedAnalysisId == meal.id) footer.addView(text("새 분석에 실패해 이전 음식·합계를 유지하고 있어요. 검토·수정한 뒤 저장해 주세요.", 13f).apply {
                setTextColor(color(com.google.android.material.R.attr.colorError))
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            })
            footer.addView(text("사진 속 중량·조리법은 추정하므로 확인해 주세요.", 12f, true))
            action("확인하고 식사 저장", true, footer) { confirmSave(meal.id) }
        } else if (photo.isNotEmpty()) {
            heading("아직 음식이 없어요")
            body.addView(text("음식을 직접 입력하거나 사진에서 분석해 보세요. 분석에는 PC 연결이 필요해요.", 14f, true))
            action("음식 직접 입력", true, footer) { editFood(meal.id, null) }
            body.addView(quietAction("메뉴·칼로리 분석") { confirmAnalysis(meal.id,false) },LinearLayout.LayoutParams(-1,-2))
            if (!sync.isConfigured) body.addView(quietAction("PC 연결 설정") { startActivity(Intent(this,PcConnectionActivity::class.java)) },LinearLayout.LayoutParams(-1,-2))
        } else {
            action("사진 촬영", true, footer) { takePhoto() }
            val alternatives = LinearLayout(this)
            alternatives.addView(makeAction("앨범에서 선택") { gallery.launch(arrayOf("image/*")) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            alternatives.addView(makeAction("직접 입력") { editFood(meal.id, null) }.apply { contentDescription = "사진 없이 직접 입력" }, LinearLayout.LayoutParams(0, -2, 1f))
            footer.addView(alternatives, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        // Photo-only drafts already have connection/direct-entry actions and a confirmed analysis button.
        if (taskFailed && failedAnalysisId == meal.id && hasFoods) {
            if (!sync.isConfigured) body.addView(quietAction("PC 연결 설정") { startActivity(Intent(this,PcConnectionActivity::class.java)) },LinearLayout.LayoutParams(-1,-2))
            if (photo.isNotEmpty()) action("분석 다시 시도 · 전송 확인") { confirmAnalysis(meal.id, false) }
            action("분석 대신 음식 직접 입력") { editFood(meal.id, null) }
        }
    }
    private fun analysisState(meal:Meal,processing:Boolean) {
        val p=meal.payload!!
        val ui=org.isoron.uhabits.activities.common.views.BacklogUi(this)
        if(processing) {
            body.addView(ui.hero("메뉴와 양을\n살펴보고 있어요","잠시만 기다려 주세요.",R.drawable.ill_backlog_analysis,128))
            card().apply {
                val row=LinearLayout(this@MealActivity).apply {gravity=Gravity.CENTER_VERTICAL}
                if(p.getString("photo").isNotEmpty())row.addView(photoView(p.getString("photo"),true),LinearLayout.LayoutParams(dp(100),dp(100)).apply {marginEnd=dp(12)})
                row.addView(column().apply {
                    addView(text(p.getString("title"),18f).apply {setTypeface(typeface,Typeface.BOLD)})
                    addView(text(dateName(p.getString("date")),14f,true))
                    addView(text("선택한 사진은 그대로 유지돼요.",14f,true))
                },LinearLayout.LayoutParams(0,-2,1f))
                addView(row)
            }
            card().apply {
                background=org.isoron.uhabits.activities.common.views.ShowcaseScreen.shape(this@MealActivity,R.attr.routineCompleted)
                val row=LinearLayout(this@MealActivity).apply {gravity=Gravity.CENTER_VERTICAL}
                val ring=android.widget.FrameLayout(this@MealActivity)
                ring.addView(org.isoron.uhabits.activities.common.views.MealAnalysisRing(this@MealActivity),android.widget.FrameLayout.LayoutParams(dp(80),dp(80),Gravity.CENTER))
                ring.addView(ui.image(R.drawable.ill_backlog_bowl,40),android.widget.FrameLayout.LayoutParams(dp(40),dp(40),Gravity.CENTER))
                row.addView(ring,LinearLayout.LayoutParams(dp(88),dp(88)).apply {marginEnd=dp(12)})
                row.addView(column().apply {addView(text("분석 중",20f).apply {setTypeface(typeface,Typeface.BOLD)});addView(text("메뉴와 양을 확인하고 있어요.\n잠시만 기다려 주세요.",14f,true))},LinearLayout.LayoutParams(0,-2,1f))
                addView(row);action("분석 중",true,this) {}
            }
            body.addView(quietAction("음식 직접 입력") {editFood(meal.id,null)})
        } else {
            if(p.getString("photo").isNotEmpty())body.addView(photoView(p.getString("photo")),LinearLayout.LayoutParams(-1,dp(190)).apply {bottomMargin=dp(12)})
            card().apply {
                addView(ui.image(R.drawable.ic_backlog_search,40).apply {setColorFilter(android.graphics.Color.rgb(218,157,45));layoutParams=(layoutParams as LinearLayout.LayoutParams).apply {gravity=Gravity.CENTER_HORIZONTAL}})
                addView(text("음식을 찾지 못했어요",22f).apply {gravity=Gravity.CENTER;setTypeface(typeface,Typeface.BOLD)})
                addView(text("음식이 잘 보이는 사진으로 바꾸거나 직접 입력해 주세요.",15f,true).apply {gravity=Gravity.CENTER})
                action("음식 직접 입력",true,this) {editFood(meal.id,null)}
                val dark=androidx.core.graphics.ColorUtils.calculateLuminance(color(R.attr.routineBackground))<0.5
                val blue=org.isoron.uhabits.activities.common.views.BacklogUi(android.view.ContextThemeWrapper(this@MealActivity,if(dark)R.style.ShowcaseLegacyDark else R.style.ShowcaseLegacyLight))
                addView(blue.button("사진 다시 선택") {choosePhoto()}.apply {backgroundTintList=ColorStateList.valueOf(android.graphics.Color.TRANSPARENT);strokeWidth=dp(1);strokeColor=ColorStateList.valueOf(blue.color(R.attr.routinePrimary))})
                addView(quietAction("다시 분석 · 전송 확인") {confirmAnalysis(meal.id,false)})
                addView(ui.hint("사진은 그대로 보관돼요."))
            }
        }
    }
    private fun confirmSave(id: String) {
        val p = store.get(id)?.payload ?: return
        if (p.getJSONArray("items").length() == 0) { message = "음식을 추가하거나 사진을 분석해 주세요."; render(); return }
        store.save(id, p.put("confirmed", true)); day = p.getString("date"); activeId = null
        taskFailed = false; message = "식사를 앱에 저장했어요."; render()
        if (sync.isConfigured) synchronize()
    }
    private fun management() {
        val meal = activeId?.let { store.get(it) }?.takeIf { it.payload != null }
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (meal != null) {
            if (meal.payload!!.getString("photo").isNotEmpty()) actions.add("새로 분석 요청" to { confirmAnalysis(meal.id, true) })
            actions.add("목록으로 · 임시 저장 유지" to { goBack() })
            actions.add("이 식사 삭제" to {
                MaterialAlertDialogBuilder(this).setTitle("식사 기록 삭제").setMessage("이 식사와 사진을 삭제할까요? PC에는 다음 동기화 때 반영됩니다.")
                    .setNegativeButton("취소", null).setPositiveButton("삭제") { _, _ -> store.save(meal.id, null); activeId = null; message = "식사를 삭제했어요."; render(); if (sync.isConfigured) synchronize() }.show()
            })
        }
        actions.add("식사 기록 PC 동기화" to { synchronize() })
        actions.add("식사·사진 백업 내보내기" to { exportBackup.launch("Loop-meals-${LocalDate.now()}.json") })
        actions.add("식사 백업 복원" to {
            MaterialAlertDialogBuilder(this).setTitle("식사 백업 복원").setMessage("같은 식사 ID만 백업 내용으로 교체하고, 다른 식사와 습관은 유지합니다.")
                .setNegativeButton("취소", null).setPositiveButton("백업 파일 선택") { _, _ -> importBackup.launch(arrayOf("application/json", "text/plain")) }.show()
        })
        actions.add((if (sync.isConfigured) "PC 연결 확인" else "PC 연결 설정") to { startActivity(Intent(this, PcConnectionActivity::class.java)) })
        org.isoron.uhabits.activities.common.dialogs.showShowcaseActionSheet(this, "식사 관리", actions = actions)
    }
    private fun showEditor(
        dialog: androidx.appcompat.app.AlertDialog, kind: String, id: String, index: Int?,
        fields: Map<String, EditText>, restored: Bundle?, originalItem: JSONObject? = null, originalTitle: String? = null,
        ambiguousItem: Boolean = false
    ) {
        editorDialog?.dismiss()
        editorDialog = dialog
        editorSnapshot = {
            Bundle().apply {
                putString("kind", kind); putString("id", id); putInt("index", index ?: -1)
                originalItem?.let { putString("original_item", it.toString()) }
                putBoolean("ambiguous_item", ambiguousItem)
                originalTitle?.let { putString("original_title", it) }
                fields.forEach { (key, field) -> putString(key, field.text.toString()); putString("$key.error", field.error?.toString()) }
                fields.entries.firstOrNull { it.value.hasFocus() }?.let { (key, field) ->
                    putString("focused_field", key); putInt("selection_start", field.selectionStart); putInt("selection_end", field.selectionEnd)
                }
            }
        }
        dialog.setOnDismissListener { if (editorDialog === dialog) { editorDialog = null; editorSnapshot = null } }
        dialog.show()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (restored != null) {
            fields.forEach { (key, field) -> field.error = restored.getString("$key.error") }
            restored.getString("focused_field")?.let { key -> fields[key]?.let { field ->
                field.requestFocus()
                val start = restored.getInt("selection_start").coerceIn(0, field.length())
                val end = restored.getInt("selection_end").coerceIn(start, field.length())
                field.setSelection(start, end)
            } }
        }
    }
    private fun restoreEditor(state: Bundle) {
        val id = state.getString("id") ?: return
        if (id != activeId) return
        when (state.getString("kind")) {
            "title" -> {
                if (state.containsKey("original_title") && store.get(id)?.payload?.optString("title") != state.getString("original_title")) {
                    message = "식사 이름이 변경되어 편집창을 닫았어요. 현재 기록을 확인해 주세요."
                    render(true); return
                }
                editTitle(id, state)
            }
            "food" -> {
                val index = state.getInt("index", -1).takeIf { it >= 0 }
                if (index != null) {
                    val items = store.get(id)?.payload?.optJSONArray("items")
                    val current = items?.optJSONObject(index)
                    val original = state.getString("original_item")?.let { runCatching { JSONObject(it) }.getOrNull() }
                    if (original == null || !sameFood(current, original)) {
                        message = "음식 정보가 변경되어 편집창을 닫았어요. 현재 기록을 확인해 주세요."
                        render(true); return
                    }
                    if (state.getBoolean("ambiguous_item") || foodMatches(items, original) > 1) {
                        message = "같은 내용의 음식이 여러 개 있어 편집창을 닫았어요. 항목을 다시 선택해 주세요."
                        render(true); return
                    }
                }
                editFood(id, index, state)
            }
        }
    }
    private fun sameFood(left: JSONObject?, right: JSONObject): Boolean = left != null &&
        left.optString("name") == right.optString("name") &&
        left.optDouble("grams") == right.optDouble("grams") &&
        left.optDouble("kcal_per_100g") == right.optDouble("kcal_per_100g") &&
        left.optString("source") == right.optString("source")
    private fun foodMatches(items: JSONArray?, food: JSONObject): Int =
        (0 until (items?.length() ?: 0)).count { sameFood(items?.optJSONObject(it), food) }
    private fun editTitle(id: String, restored: Bundle? = null) {
        val p = store.get(id)?.payload ?: return
        val dialog = org.isoron.uhabits.activities.common.dialogs.ValueInputDialog(this, "식사 이름",
            "${dateName(p.getString("date"))} · ${p.getString("title")}")
        val input = dialog.field("식사 이름", restored?.getString("title") ?: p.getString("title"))
        dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
            if (!dialog.isShowing) return@setOnClickListener
            val title = input.text.toString().trim()
            input.error = null
            if (title.isEmpty() || title.length > 100) { input.error = "1~100자로 입력해 주세요."; input.requestFocus(); return@setOnClickListener }
            if (p.getString("title") != title) store.save(id, p.put("title", title))
            dialog.dismiss(); render(true)
        } }
        showEditor(dialog, "title", id, null, mapOf("title" to input), restored, originalTitle = p.getString("title"))
    }
    private fun editFood(id: String, index: Int?, restored: Bundle? = null) {
        val p = store.get(id)?.payload ?: return
        val items = p.getJSONArray("items")
        if (index == null && items.length() >= 30) { message = "음식은 한 끼에 최대 30개까지 기록할 수 있어요."; render(); return }
        val old = index?.let { items.optJSONObject(it) ?: return }
        val dialog = org.isoron.uhabits.activities.common.dialogs.ValueInputDialog(this,
            if (old == null) "음식 추가" else "음식 수정", "${dateName(p.getString("date"))} · ${p.getString("title")}",
            "반영", if (index == null) null else "삭제")
        val name = dialog.field("음식 이름", restored?.getString("name") ?: old?.getString("name") ?: "")
        val grams = dialog.field("먹은 양", restored?.getString("grams") ?: old?.getDouble("grams")?.let { inputNumber(it) } ?: "100", true, "g", "먹은 양 (g)")
        val density = dialog.field("100g당 칼로리", restored?.getString("density") ?: old?.getDouble("kcal_per_100g")?.let { inputNumber(it) } ?: "", true, "kcal", "100g당 칼로리 (kcal)")
        dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
            if (!dialog.isShowing) return@setOnClickListener
            val n = name.text.toString().trim(); val g = grams.text.toString().toDoubleOrNull(); val k = density.text.toString().toDoubleOrNull()
            listOf(name, grams, density).forEach { it.error = null }
            if (n.isEmpty() || n.length > 100) { name.error = "1~100자로 입력해 주세요."; name.requestFocus(); return@setOnClickListener }
            if (g == null || !g.isFinite() || g !in 0.0..10000.0) { grams.error = "0~10000g으로 입력해 주세요."; grams.requestFocus(); return@setOnClickListener }
            if (k == null || !k.isFinite() || k !in 0.0..1000.0) { density.error = "0~1000 kcal로 입력해 주세요."; density.requestFocus(); return@setOnClickListener }
            if (old != null &&
                old.getString("name") == n &&
                old.getDouble("grams") == g &&
                old.getDouble("kcal_per_100g") == k
            ) {
                dialog.dismiss()
                render(true)
                return@setOnClickListener
            }
            val source = if (old != null && old.getString("name") == n && old.getDouble("kcal_per_100g") == k) old.getString("source") else "사용자 입력"
            val food = JSONObject().put("name", n).put("grams", g).put("kcal_per_100g", k).put("source", source)
            if (index == null) items.put(food) else items.put(index, food)
            store.save(id, p.put("confirmed", false))
            if(noFoodAnalysisId==id) {noFoodAnalysisId=null;message=""}
            dialog.dismiss(); render(true)
        } }
        showEditor(dialog, "food", id, index, mapOf("name" to name, "grams" to grams, "density" to density), restored, old,
            ambiguousItem = old != null && foodMatches(items, old) > 1)
        if (index != null) dialog.getButton(-3).setOnClickListener {
            if (!dialog.isShowing) return@setOnClickListener
            items.remove(index)
            store.save(id, p.put("confirmed", false))
            dialog.dismiss()
            render(true)
        }
    }
    private fun importPhoto(uri: Uri) {
        val id = activeId ?: return
        task("사진을 준비하고 있어요…") {
            val encoded = withContext(Dispatchers.IO) {
                MealPhotos.prepare(this@MealActivity, uri)
            }
            val payload = store.get(id)?.payload ?: return@task "기록이 삭제되어 사진을 반영하지 않았습니다."
            if (activeId != id) return@task "사진 선택을 취소했어요."
            withContext(Dispatchers.IO) { reviewPhotoFile.writeText(encoded) }
            pendingReviewId = id
            cameraFile.delete()
            "사진을 확인한 뒤 사용해 주세요. 기존 음식은 아직 바뀌지 않았어요."
        }
    }
    private fun photoReview(meal: Meal) {
        mealMetadata(meal,false)
        body.addView(photoView(reviewPhotoFile.readText()), LinearLayout.LayoutParams(-1, dp(260)).apply { topMargin = dp(16) })
        val choices = LinearLayout(this)
        choices.addView(quietAction("다시 촬영") { takePhoto() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        choices.addView(quietAction("다른 사진") { gallery.launch(arrayOf("image/*")) }, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(choices, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        body.addView(text("음식과 양이 잘 보이는지 확인해 주세요. 사진을 사용하면 기존 분석 내용은 초기화돼요.", 14f, true))
        action("이 사진 사용", true, footer) {
            val current = store.get(meal.id)?.payload
            if (current == null) { pendingReviewId = null; render(); return@action }
            store.save(meal.id, current.put("photo", reviewPhotoFile.readText()).put("confirmed", false)
                .put("items", JSONArray()).put("note", ""), newPhoto = true)
            noFoodAnalysisId=null; pendingReviewId = null; reviewPhotoFile.delete(); message = "사진을 앱에 보관했어요. 음식을 직접 입력하거나 분석할 수 있어요."; render()
        }
        action("취소", false, footer) { pendingReviewId = null; reviewPhotoFile.delete(); message = ""; render() }
    }
    private fun confirmAnalysis(id: String, fresh: Boolean) {
        MaterialAlertDialogBuilder(this).setTitle(if (fresh) "새 분석 요청" else "식사 사진 분석")
            .setMessage("이 식사 사진을 연결된 PC와 OpenAI API로 전송해 분석합니다. API 사용료가 발생할 수 있어요. 사진은 앱과 동기화된 PC에 보관되며, 분석 결과는 중량·조리법에 따라 오차가 있어요.${if (fresh) " 새 요청은 이전 분석과 별도로 과금될 수 있습니다." else ""}")
            .setNegativeButton("취소", null).setPositiveButton("전송하고 분석") { _, _ ->
                if (busy) return@setPositiveButton
                if (fresh) store.newAnalysis(id)
                task("메뉴와 섭취량을 분석하고 있어요…", id) {
                    val meal = store.get(id) ?: error("기록을 찾을 수 없습니다.")
                    val result = sync.mealRequest("/v1/meals/analyze", JSONObject().put("request_id", meal.analysisId).put("photo", meal.payload!!.getString("photo")))
                    val payload = store.get(id)?.payload ?: return@task "기록이 삭제되어 결과를 반영하지 않았습니다."
                    store.save(id, payload.put("items", result.getJSONArray("items")).put("note", result.getString("note")).put("confirmed", false))
                    noFoodAnalysisId=if(result.getJSONArray("items").length()==0) id else null
                    if (result.getJSONArray("items").length() == 0) "음식을 식별하지 못했어요. 사진을 바꾸거나 직접 입력해 주세요." else "메뉴와 양을 확인하고 식사를 저장해 주세요."
                }
            }.show()
    }
    private fun synchronize() = task("식사 기록을 PC와 동기화하고 있어요…") {
        withContext(Dispatchers.IO) { store.synchronize(sync) }
    }
    private fun task(progress: String, analysisId: String? = null, block: suspend () -> String) {
        if (busy) return
        busy = true; analysisInProgressId=analysisId; if(analysisId!=null)noFoodAnalysisId=null; taskFailed = false; message = progress; render()
        scope.launch {
            try { message = block(); if (analysisId != null) failedAnalysisId = null }
            catch (e: CancellationException) { throw e }
            catch (e: MealConflict) {
                message = "식사 수정 충돌 · 선택 필요"
                if (!isFinishing && !isDestroyed) MealConflictSheet.show(this@MealActivity,
                    store.get(e.mealId)?.payload, e.remote.optJSONObject("payload")) { keepLocal ->
                    store.resolve(e, keepLocal); synchronize()
                }
            }
            catch (e: Exception) {
                taskFailed = true
                if (analysisId != null) failedAnalysisId = analysisId
                message = e.message ?: "처리하지 못했습니다. 앱 기록은 보관됩니다."
            }
            finally { busy = false; analysisInProgressId=null; if (!isFinishing && !isDestroyed) render() }
        }
    }
    // Display rounding must never become an implicit edit when a form is submitted.
    private fun inputNumber(value: Double) =
        java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    private fun kcal(value: Double) = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
}
