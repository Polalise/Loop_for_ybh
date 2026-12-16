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
import android.os.LocaleList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import org.isoron.uhabits.activities.common.views.LoopAScreen
import org.isoron.uhabits.activities.common.views.LoopA
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/** Extends the incumbent native visual system: photo, editable foods, confirmed diary. */
class MealActivity : AppCompatActivity(), LoopAScreen {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val photoCache = object : android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.byteCount
    }
    private val store by lazy { MealStore.get(this) }
    private val sync by lazy { PcSync.get(this) }
    private var day = LocalDate.now().toString()
    private var activeId: String? = null
    private var pendingReviewId: String? = null
    private val reviewPhotoFile get() = File(cacheDir, "meal-photo-review.txt")
    internal var prepareSelectedPhoto: (Uri) -> String = { MealPhotos.prepare(this, it) }
    private var busy = false
    private var message = ""
    private var messageIsError = false
    private lateinit var body: LinearLayout
    private lateinit var footer: LinearLayout
    private var contentScroll: ScrollView? = null
    private var restoreScroll = 0
    private var appliedTheme = -1
    private var appliedBlack = false
    private var renderedPcConfigured = false
    private var editorDialog: androidx.appcompat.app.AlertDialog? = null
    private var editorSnapshot: (() -> Bundle)? = null
    private var pendingCameraFile: File? = null
    private val gallery = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPhoto(uri)
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val output = pendingCameraFile ?: return@registerForActivityResult
        pendingCameraFile = null
        if (success) importPhoto(FileProvider.getUriForFile(this, packageName, output), output)
        else output.delete()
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
        // Message severity uses the same explicit interaction roles as native sheets.
        theme.applyStyle(if (dark) R.style.LoopAInteractionDark else R.style.LoopAInteractionLight, true)
        appliedTheme = app.preferences.theme; appliedBlack = app.preferences.isPureBlackEnabled
        day = savedInstanceState?.getString("meal_day") ?: intent.getStringExtra("date") ?: day
        activeId = savedInstanceState?.getString("meal_id")
        restoreScroll = savedInstanceState?.getInt("meal_scroll") ?: 0
        pendingReviewId = savedInstanceState?.getString("photo_review_id")
        pendingCameraFile = savedInstanceState?.getString("camera_file")?.let { File(cacheDir, it) }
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
        else if (sync.isConfigured != renderedPcConfigured) render(preservePosition = true)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("photo_review_id", pendingReviewId)
        outState.putString("camera_file", pendingCameraFile?.name)
        outState.putString("meal_day", day); outState.putString("meal_id", activeId)
        outState.putInt("meal_scroll", contentScroll?.scrollY ?: 0)
        if (editorDialog?.isShowing == true) editorSnapshot?.invoke()?.let { outState.putBundle("meal_editor", it) }
        else outState.remove("meal_editor")
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        editorDialog?.setOnDismissListener(null)
        editorDialog?.dismiss()
        editorDialog = null; editorSnapshot = null
        scope.cancel(); photoCache.evictAll(); super.onDestroy()
    }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private fun color(attr: Int): Int = android.util.TypedValue().also { theme.resolveAttribute(attr, it, true) }.data
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun text(value: String, size: Float = 15f, muted: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; LoopA.text(this); setTextColor(color(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(6), 0, dp(6))
    }
    private fun heading(value: String, parent: LinearLayout = body) {
        parent.addView(text(value, 20f).apply { LoopA.text(this, 600); ViewCompat.setAccessibilityHeading(this, true) })
    }
    private fun card(): LinearLayout = column().apply {
        setPadding(0, dp(12), 0, dp(12))
        background = null
        body.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(8) })
    }
    private fun makeAction(label: String, primary: Boolean = false, run: () -> Unit) = MaterialButton(this).apply {
        text = label; textSize = 15f; LoopA.text(this, 600); isAllCaps = false; minHeight = dp(50); cornerRadius = dp(12)
        insetTop = 0; insetBottom = 0; elevation = 0f; stateListAnimator = null; letterSpacing = 0f
        setTextColor(color(if (primary) R.attr.routineOnPrimary else R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(color(if (primary) R.attr.routinePrimary else R.attr.routineCompleted))
        isEnabled = !busy; alpha = if (busy) 0.5f else 1f
        setOnClickListener { if (!busy) run() }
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
    private fun dismissPhotoReview() {
        pendingReviewId = null
        reviewPhotoFile.delete()
        message = ""
        render()
    }
    private fun goBack() {
        when {
            pendingReviewId != null -> dismissPhotoReview()
            activeId != null -> {
                activeId = null
                message = ""
                render()
            }
            else -> finish()
        }
    }
    private var motionPresentationKey: String? = null
    private fun render(preservePosition: Boolean = false) {
        renderedPcConfigured = sync.isConfigured
        val previousBody = if (::body.isInitialized) body else null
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
        if (meal == null) activeId = null
        val hasItems = (meal?.payload?.getJSONArray("items")?.length() ?: 0) > 0
        val title = if (meal == null) "식사 기록" else if (hasItems) "음식과 양 확인" else "식사 추가"
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0); minimumHeight = dp(56) }
        header.addView(control("back", if (meal == null) "식사 기록 닫기" else "목록으로 · 임시 저장 유지") { goBack() })
        header.addView(text(title, 18f).apply { gravity = Gravity.CENTER; LoopA.role(this, LoopA.TypeRole.TITLE); ViewCompat.setAccessibilityHeading(this, true) }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(control("more", "식사 관리") { if (!busy) management() }.apply { isEnabled = !busy; alpha = if (busy) 0.4f else 1f })
        root.addView(header)
        if (message.isNotEmpty()) root.addView(text(message, 13f, true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            if (messageIsError) {
                // Match the approved13sp/1.6 CSS line box, including its outer
                // half-leading, while retaining Android's real text layout.
                val boxHeight = (textSize * 1.6f).roundToInt()
                val leading = (boxHeight - lineHeight).coerceAtLeast(0)
                androidx.core.widget.TextViewCompat.setLineHeight(this, boxHeight)
                setPadding(dp(14), dp(12) + leading / 2, dp(14), dp(12) + leading - leading / 2)
                setTextColor(color(R.attr.loopInteractionOnErrorContainer))
                background = LoopA.shape(context, color(R.attr.loopInteractionErrorContainer), 10)
            } else {
                setPadding(dp(24), dp(8), dp(24), dp(8))
                setTextColor(color(R.attr.routinePrimary)); setBackgroundColor(color(R.attr.routineCompleted))
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { if (messageIsError) setMargins(dp(24), dp(12), dp(24), 0) })
        if (busy) root.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true; indeterminateTintList = ColorStateList.valueOf(color(R.attr.routinePrimary))
            contentDescription = "식사 처리 중"
        }, LinearLayout.LayoutParams(-1, dp(4)))
        body = column().apply { setPadding(dp(24), dp(12), dp(24), dp(32)) }
        contentScroll = ScrollView(this).apply { isFillViewport = true; addView(body) }
        root.addView(contentScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        footer = column().apply { setPadding(dp(24), dp(12), dp(24), dp(12)); setBackgroundColor(color(R.attr.routineBackground)) }
        root.addView(footer)
        if (meal != null && pendingReviewId == meal.id && reviewPhotoFile.exists()) photoReview(meal)
        else if (meal != null) editor(meal) else diary()
        LoopA.surface(root)
        val motionKey = "$activeId|$day"
        val previousMotionKey = motionPresentationKey
        motionPresentationKey = motionKey
        if (previousMotionKey != null && previousMotionKey != motionKey && previousBody != null) {
            body.setTag(R.id.loop_motion_content_key, previousMotionKey)
            org.isoron.uhabits.activities.common.views.LoopMotion.contentChanged(body,motionKey,-12,240L,previousBody)
        }
        setContentView(root)
        org.isoron.uhabits.activities.common.views.LoopMotionInsets.install(root)
        ViewCompat.requestApplyInsets(root)
        contentScroll?.post { contentScroll?.scrollTo(0, oldY) }
    }
    private fun chooseDate(id: String? = null) {
        if (busy) return
        val selected = LocalDate.parse(if (id == null) day else store.get(id)!!.payload!!.getString("date"))
        org.isoron.uhabits.activities.common.views.LoopADatePickerDialog(this, org.isoron.uhabits.activities.common.views.LoopAPopup.theme(this), { _, y, m, d ->
            day = LocalDate.of(y, m + 1, d).toString()
            if (id != null) {
                val payload = store.get(id)?.payload
                if (payload != null && payload.getString("date") != day) {
                    store.save(id, payload.put("date", day).put("confirmed", false))
                }
            }
            message = ""; render()
        }, selected.year, selected.monthValue - 1, selected.dayOfMonth).apply { org.isoron.uhabits.activities.common.views.LoopAPopup.install(this) }.show()
    }
    private fun dateName(value: String): String {
        val date = LocalDate.parse(value)
        val format = if (date.year == LocalDate.now().year) "M월 d일 EEEE" else "yyyy년 M월 d일"
        return date.format(java.time.format.DateTimeFormatter.ofPattern(format, Locale.KOREAN))
    }
    private fun diary() {
        val dates = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        dates.addView(control("back", "이전 식사 날짜") { if (!busy) { day = LocalDate.parse(day).minusDays(1).toString(); message = ""; render() } })
        dates.addView(makeAction(dateName(day)) { chooseDate() }.apply { backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT); setTextColor(color(R.attr.routineText)); textSize = 18f; minHeight = dp(48); minimumHeight = dp(48); contentDescription = "식사 날짜 선택, $day" }, LinearLayout.LayoutParams(0, -2, 1f))
        dates.addView(control("next", "다음 식사 날짜") { if (!busy) { day = LocalDate.parse(day).plusDays(1).toString(); message = ""; render() } })
        body.addView(dates)
        val meals = store.forDay(day)
        val total = meals.filter { it.payload!!.optBoolean("confirmed") }.sumOf { MealStore.total(it.payload!!) }
        if (meals.isNotEmpty()) body.addView(text("확인한 식사", 20f).apply {
            LoopA.text(this, 600); ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24); bottomMargin = dp(12) })
        if (meals.isEmpty()) card().apply {
            addView(ImageView(this@MealActivity).apply { setImageResource(R.drawable.ill_showcase_meal_photo); scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(dp(58), dp(58)).apply { bottomMargin = dp(10) })
            addView(text("오늘의 식사를 남겨 보세요", 20f).apply { LoopA.text(this, 600) })
            addView(text("사진을 등록하거나 음식과 양을 직접 입력할 수 있어요.", 14f, true))
        }
        body.addView(text("확인한 식사 합계 · 약 ${kcal(total)} kcal", 13f, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        body.addView(text("확인하고 저장한 식사만 합산해요.", 12f, true))
        meals.forEach { meal ->
            val p = meal.payload!!
            val saved = p.optBoolean("confirmed")
            val state = if (saved) "약 ${kcal(MealStore.total(p))} kcal" else "확인 전 · 임시 저장"
            val syncState = if (renderedPcConfigured && meal.dirty) "PC 동기화 대기" else "앱에 저장됨"
            val openMeal = { if (!busy) { activeId = meal.id; message = ""; render() } }
            card().apply {
                setPadding(dp(18), dp(18), dp(18), dp(28))
                background = LoopA.shape(context, color(R.attr.routineSurface), 16)
                isClickable = true; isFocusable = true
                contentDescription = "${p.getString("title")} · $state, 음식 ${p.getJSONArray("items").length()}개, $syncState"
                setOnClickListener { openMeal() }
                if (p.getString("photo").isNotEmpty()) addView(photoView(p.getString("photo"), true).apply {
                    setOnClickListener { openMeal() }
                }, LinearLayout.LayoutParams(-1, dp(186)).apply { topMargin = dp(10); bottomMargin = dp(28) })
                addView(text("${p.getString("title")} · $state", 20f).apply {
                    LoopA.text(this, 600); minimumHeight = dp(48); gravity = Gravity.CENTER_VERTICAL
                    isClickable = true; isFocusable = true; setOnClickListener { openMeal() }
                }, LinearLayout.LayoutParams(-1, -2))
                addView(text("음식 ${p.getJSONArray("items").length()}개 · ${if (saved) syncState else "임시 저장 · 합계 제외"}", 12f, true),
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            }
        }
        action("식사 추가", true, footer) { activeId = store.create(day); message = ""; render() }
    }
    private fun photoView(encoded: String, thumbnail: Boolean = false) = ImageView(this).apply {
        val image = this
        val cached = photoCache.get(encoded)
        if (cached != null) setImageBitmap(cached) else scope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    photoCache.get(encoded) ?: run {
                        val bytes = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { photoCache.put(encoded, it) }
                    }
                }
                // A new photo/render owns a new ImageView. Late results never paint over it.
                if (image.isAttachedToWindow && !isFinishing && bitmap != null) {
                    image.setImageBitmap(bitmap)
                    org.isoron.uhabits.activities.common.views.LoopMotion.value(image, "photo", .6f, 1f, 180L, { image.alpha = it })
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                android.util.Log.w("MealActivity", "Photo display unavailable", e)
                if (image.isAttachedToWindow) image.contentDescription = "사진을 표시하지 못했어요"
            }
        }
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = if (thumbnail) "저장한 식사 사진" else "등록한 식사 사진"
        background = GradientDrawable().apply { setColor(color(R.attr.routineSurface)); cornerRadius = dp(16).toFloat() }; clipToOutline = true
        if (thumbnail) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun takePhoto() {
        if (busy || pendingCameraFile != null) return
        try {
            val output = File.createTempFile("meal-camera-", ".jpg", cacheDir)
            pendingCameraFile = output
            camera.launch(FileProvider.getUriForFile(this, packageName, output))
        } catch (_: Exception) {
            pendingCameraFile?.delete()
            pendingCameraFile = null
            messageIsError = true
            message = "카메라를 열 수 없습니다. 앨범 선택을 이용해 주세요."
            render()
        }
    }
    private fun choosePhoto() {
        if (busy) return
        LoopAAlertDialogBuilder(this).setTitle("사진 바꾸기").setItems(arrayOf("사진 촬영", "앨범에서 선택")) { _, index ->
            if (index == 0) takePhoto() else gallery.launch(arrayOf("image/*"))
        }.setNegativeButton("취소", null).show()
    }
    private fun editor(meal: Meal) {
        val p = meal.payload!!
        val items = p.getJSONArray("items")
        val hasFoods = items.length() > 0
        val photo = p.getString("photo")
        body.addView(makeAction(dateName(p.getString("date"))) { chooseDate(meal.id) }.apply { backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT); setTextColor(color(R.attr.routineText)); textSize = 18f; minHeight = dp(48); minimumHeight = dp(48) }, LinearLayout.LayoutParams(-1, -2))
        body.addView(text("식사 이름", 12f, true))
        body.addView(makeAction(p.getString("title")) { editTitle(meal.id) }.apply {
            contentDescription = "식사 이름 변경, ${p.getString("title")}"; gravity = Gravity.START or Gravity.CENTER_VERTICAL
            backgroundTintList = ColorStateList.valueOf(color(R.attr.routineSurface)); strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(color(R.attr.loopAFieldOutline)); cornerRadius = dp(10)
            setTextColor(color(R.attr.routineText)); LoopA.text(this); minHeight = dp(52)
            icon = getDrawable(R.drawable.ic_loop_a_select); iconGravity = MaterialButton.ICON_GRAVITY_END
            iconTint = ColorStateList.valueOf(color(R.attr.routineText))
        }, LinearLayout.LayoutParams(-1, -2))
        if (photo.isNotEmpty()) {
            body.addView(photoView(photo), LinearLayout.LayoutParams(-1, dp(208)).apply { topMargin = dp(12) })
            if (!hasFoods) action("사진 바꾸기") { choosePhoto() }
        } else if (!hasFoods) {
            card().apply {
                addView(ImageView(this@MealActivity).apply { setImageResource(R.drawable.ill_showcase_meal_photo); scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(dp(58), dp(58)).apply { bottomMargin = dp(10) })
                addView(text("사진을 등록해 주세요", 20f).apply { LoopA.text(this, 600) })
                addView(text("사진은 선택 후 앱에 임시 저장돼요.", 14f, true))
            }
        } else action("사진 추가") { choosePhoto() }
        if (hasFoods) {
            body.addView(text("음식과 양", 20f).apply { LoopA.text(this, 600); ViewCompat.setAccessibilityHeading(this, true) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })
            items.let { foods ->
                val list = card()
                for (index in 0 until foods.length()) {
                    val food = foods.getJSONObject(index)
                    val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                    row.addView(makeAction("${food.getString("name")} ${kcal(food.getDouble("grams"))} g · 약 ${kcal(food.getDouble("grams") * food.getDouble("kcal_per_100g") / 100)} kcal") { editFood(meal.id, index) }.apply {
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                        backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT); setTextColor(color(R.attr.routineText)); LoopA.text(this); minHeight = dp(64); setPadding(0, dp(12), 0, dp(12))
                        contentDescription = "${food.getString("name")} 수정·삭제, ${kcal(food.getDouble("grams"))} g"
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(control("next", "${food.getString("name")} 수정·삭제") { if (!busy) editFood(meal.id, index) })
                    list.addView(row)
                    list.addView(text(food.getString("source"), 12f, true))
                    LoopA.rules(row, color(R.attr.routineOutline), bottom = true)
                }
            }
            body.addView(text("한 끼 합계 · 약 ${kcal(MealStore.total(p))} kcal", 20f).apply { LoopA.text(this, 600) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            val inlineActions = LinearLayout(this)
            fun inlineAction(label: String, run: () -> Unit) = text(label, 14f).apply {
                LoopA.text(this, 600); setTextColor(color(R.attr.routinePrimary)); minimumHeight = dp(48)
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), 0)
                isClickable = true; isFocusable = true; isEnabled = !busy; setOnClickListener { if (!busy) run() }
            }
            inlineActions.addView(inlineAction("음식 직접 입력") { editFood(meal.id, null) })
            inlineActions.addView(inlineAction(if (photo.isEmpty()) "사진 추가" else "사진 바꾸기") { choosePhoto() })
            body.addView(inlineActions)
            body.addView(text(if (p.optBoolean("confirmed")) "저장된 식사 · 수정 후 다시 확인해 주세요" else "확인 전 · 메뉴와 양을 확인해 주세요", 12f, true),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            body.addView(text("사진 속 중량·조리법은 추정하므로 확인해 주세요.", 12f, true))
            if (p.getString("note").isNotBlank()) body.addView(text(p.getString("note"), 13f, true))
            action("확인하고 식사 저장", true, footer) { confirmSave(meal.id) }
        } else if (photo.isNotEmpty()) {
            val guide = if (renderedPcConfigured) {
                "PC 연결이 설정되어 있어요. 분석하려면 PC 서버와 인터넷 연결이 필요해요."
            } else {
                "분석에는 PC 서버와 인터넷 연결이 필요해요."
            }
            body.addView(text("$guide 결과의 메뉴와 양을 직접 확인해 주세요.", 13f, true))
            if (!renderedPcConfigured) action("PC 연결 설정") { startActivity(Intent(this, PcConnectionActivity::class.java)) }
            action("음식 직접 입력") { editFood(meal.id, null) }
            action("메뉴·칼로리 분석", true, footer) { confirmAnalysis(meal.id, false) }
        } else {
            action("사진 촬영", true, footer) { takePhoto() }
            val alternatives = LinearLayout(this)
            alternatives.addView(makeAction("앨범에서 선택") { gallery.launch(arrayOf("image/*")) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            alternatives.addView(makeAction("직접 입력") { editFood(meal.id, null) }.apply { contentDescription = "사진 없이 직접 입력" }, LinearLayout.LayoutParams(0, -2, 1f))
            footer.addView(alternatives, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
    }
    private fun confirmSave(id: String) {
        val p = store.get(id)?.payload ?: return
        if (p.getJSONArray("items").length() == 0) { messageIsError = true; message = "음식을 추가하거나 사진을 분석해 주세요."; render(); return }
        store.save(id, p.put("confirmed", true)); day = p.getString("date"); activeId = null
        messageIsError = false; message = "식사를 앱에 저장했어요."; render()
        if (sync.isConfigured) synchronize()
    }
    private fun management() {
        val meal = activeId?.let { store.get(it) }?.takeIf { it.payload != null }
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (meal != null) {
            if (meal.payload!!.getString("photo").isNotEmpty()) actions.add("새로 분석 요청" to { confirmAnalysis(meal.id, true) })
            actions.add("목록으로 · 임시 저장 유지" to { goBack() })
            actions.add("이 식사 삭제" to {
                LoopAAlertDialogBuilder(this).setTitle("식사 기록 삭제").setMessage("이 식사와 사진을 삭제할까요? PC에는 다음 동기화 때 반영됩니다.")
                    .setNegativeButton("취소", null).setPositiveButton("삭제") { _, _ -> store.save(meal.id, null); activeId = null; messageIsError = false; message = "식사를 삭제했어요."; render(); if (sync.isConfigured) synchronize() }.show()
            })
        }
        actions.add("식사 기록 PC 동기화" to { synchronize() })
        actions.add("식사·사진 백업 내보내기" to { exportBackup.launch("Loop-meals-${LocalDate.now()}.json") })
        actions.add("식사 백업 복원" to {
            LoopAAlertDialogBuilder(this).setTitle("식사 백업 복원").setMessage("같은 식사 ID만 백업 내용으로 교체하고, 다른 식사와 습관은 유지합니다.")
                .setNegativeButton("취소", null).setPositiveButton("백업 파일 선택") { _, _ -> importBackup.launch(arrayOf("application/json", "text/plain")) }.show()
        })
        actions.add((if (sync.isConfigured) "PC 연결 확인" else "PC 연결 설정") to { startActivity(Intent(this, PcConnectionActivity::class.java)) })
        LoopAAlertDialogBuilder(this).setTitle("식사 관리").setItems(actions.map { it.first }.toTypedArray()) { _, index -> actions[index].second() }.setNegativeButton("닫기", null).show()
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
                fields.forEach { (key, field) -> putString(key, field.text.toString()); putString("$key.error", (field.parent as? ViewGroup)?.findViewWithTag<TextView>("loop-a-field-error")?.takeIf { it.visibility == View.VISIBLE }?.text?.toString()) }
                fields.entries.firstOrNull { it.value.hasFocus() }?.let { (key, field) ->
                    putString("focused_field", key); putInt("selection_start", field.selectionStart); putInt("selection_end", field.selectionEnd)
                }
            }
        }
        dialog.setOnDismissListener { if (editorDialog === dialog) { editorDialog = null; editorSnapshot = null } }
        dialog.show()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (restored != null) {
            fields.forEach { (key, field) -> restored.getString("$key.error")?.let { LoopA.fieldError(field, it) } }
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
        val input = EditText(this).apply { setText(restored?.getString("title") ?: p.getString("title")); hint = "아침, 점심, 저녁, 간식"; contentDescription = "식사 이름"; minHeight = dp(48) }
        val dialog = LoopAAlertDialogBuilder(this).setTitle("식사 이름").setView(org.isoron.uhabits.activities.common.views.LoopAPopup.field(input, "식사 이름")).setNegativeButton("취소", null).setPositiveButton("저장", null).create()
        dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
            if (!dialog.isShowing) return@setOnClickListener
            val title = input.text.toString().trim()
            if (title.isEmpty() || title.length > 100) { LoopA.fieldError(input, "1~100자로 입력해 주세요."); return@setOnClickListener }
            if (p.getString("title") != title) store.save(id, p.put("title", title))
            dialog.dismiss(); render(true)
        } }
        showEditor(dialog, "title", id, null, mapOf("title" to input), restored, originalTitle = p.getString("title"))
    }
    private fun editFood(id: String, index: Int?, restored: Bundle? = null) {
        val p = store.get(id)?.payload ?: return
        val items = p.getJSONArray("items")
        if (index == null && items.length() >= 30) { messageIsError = true; message = "음식은 한 끼에 최대 30개까지 기록할 수 있어요."; render(); return }
        val old = index?.let { items.optJSONObject(it) ?: return }
        val inputLocale = resources.configuration.locales[0]
        val separator = DecimalFormatSymbols.getInstance(inputLocale).decimalSeparator
        val form = column()
        fun field(label: String, value: String, numeric: Boolean = false): EditText {
            return EditText(this).apply {
                inputType = InputType.TYPE_CLASS_TEXT
                if (numeric) {
                    setSingleLine()
                    imeHintLocales = LocaleList(inputLocale)
                    // Keep the decimal keyboard and validate the entire input on apply.
                    setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                }
                setText(value); hint = label; contentDescription = label; minHeight = dp(48)
                form.addView(org.isoron.uhabits.activities.common.views.LoopAPopup.field(this, label))
            }
        }
        val name = field("음식 이름", restored?.getString("name") ?: old?.getString("name") ?: "")
        val grams = field("먹은 양 (g)", restored?.getString("grams") ?: old?.getDouble("grams")?.let { inputNumber(it, separator) } ?: "100", true)
        val density = field("100g당 칼로리 (kcal)", restored?.getString("density") ?: old?.getDouble("kcal_per_100g")?.let { inputNumber(it, separator) } ?: "", true)
        val builder = LoopAAlertDialogBuilder(this).setTitle(if (old == null) "음식 추가" else "음식 수정")
            .setView(ScrollView(this).apply { addView(form) }).setNegativeButton("취소", null).setPositiveButton("반영", null)
        // Wired after show like "반영": a builder listener runs once per queued click, so a double tap removed two foods.
        if (index != null) builder.setNeutralButton("삭제", null)
        val dialog = builder.create()
        dialog.setOnShowListener { if (index != null) dialog.getButton(-3)?.setOnClickListener {
            if (!dialog.isShowing) return@setOnClickListener
            items.remove(index); store.save(id, p.put("confirmed", false)); dialog.dismiss(); render(true)
        }; dialog.getButton(-1).setOnClickListener {
            if (!dialog.isShowing) return@setOnClickListener
            val n = name.text.toString().trim()
            val g = parseInputNumber(grams.text, separator)
            val k = parseInputNumber(density.text, separator)
            if (n.isEmpty() || n.length > 100) { LoopA.fieldError(name, "1~100자로 입력해 주세요."); return@setOnClickListener }
            if (g == null || !g.isFinite() || g !in 0.0..10000.0) { LoopA.fieldError(grams, "0~10000g으로 입력해 주세요."); return@setOnClickListener }
            if (k == null || !k.isFinite() || k !in 0.0..1000.0) { LoopA.fieldError(density, "0~1000 kcal로 입력해 주세요."); return@setOnClickListener }
            if (old != null && old.getString("name") == n && old.getDouble("grams") == g && old.getDouble("kcal_per_100g") == k) {
                dialog.dismiss(); render(true); return@setOnClickListener
            }
            val source = if (old != null && old.getString("name") == n && old.getDouble("kcal_per_100g") == k) old.getString("source") else "사용자 입력"
            val food = JSONObject().put("name", n).put("grams", g).put("kcal_per_100g", k).put("source", source)
            if (index == null) items.put(food) else items.put(index, food)
            store.save(id, p.put("confirmed", false)); dialog.dismiss(); render(true)
        } }
        showEditor(dialog, "food", id, index, mapOf("name" to name, "grams" to grams, "density" to density), restored, old,
            ambiguousItem = old != null && foodMatches(items, old) > 1)
    }
    private fun importPhoto(uri: Uri, cameraOutput: File? = null) {
        val id = activeId
        if (id == null) {
            cameraOutput?.delete()
            return
        }
        val previousReviewId = pendingReviewId
        fun isCurrentSelection() = activeId == id && pendingReviewId == previousReviewId
        val importJob = task("사진을 준비하고 있어요…") {
            val stagedPhoto = File(cacheDir, "meal-photo-review-${UUID.randomUUID()}.tmp")
            try {
                val encoded = withContext(Dispatchers.IO) { prepareSelectedPhoto(uri) }
                if (!isCurrentSelection()) return@task ""
                withContext(Dispatchers.IO) { stagedPhoto.writeText(encoded) }
                // Back can dismiss the previous review while the replacement file is being written.
                if (!isCurrentSelection()) return@task ""
                if (store.get(id)?.payload == null) return@task "기록이 삭제되어 사진을 반영하지 않았습니다."
                check(stagedPhoto.renameTo(reviewPhotoFile)) { "사진 미리보기를 저장하지 못했어요." }
                pendingReviewId = id
                "사진을 확인한 뒤 사용해 주세요. 기존 음식은 아직 바뀌지 않았어요."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isCurrentSelection()) throw e
                ""
            } finally {
                stagedPhoto.delete()
            }
        }
        if (cameraOutput != null) {
            if (importJob == null) cameraOutput.delete()
            else importJob.invokeOnCompletion { cameraOutput.delete() }
        }
    }
    private fun photoReview(meal: Meal) {
        body.addView(photoView(reviewPhotoFile.readText()), LinearLayout.LayoutParams(-1, dp(260)).apply { topMargin = dp(16) })
        body.addView(text("음식과 양이 잘 보이는지 확인해 주세요. 사진을 사용하면 기존 분석 내용은 초기화돼요.", 14f, true))
        action("이 사진 사용", true, footer) {
            val current = store.get(meal.id)?.payload
            if (current == null) { pendingReviewId = null; render(); return@action }
            store.save(meal.id, current.put("photo", reviewPhotoFile.readText()).put("confirmed", false).put("items", JSONArray()).put("note", ""), newPhoto = true)
            pendingReviewId = null; reviewPhotoFile.delete(); message = "사진을 앱에 보관했어요. 음식을 직접 입력하거나 분석할 수 있어요."; render()
        }
        action("다시 촬영", false, body) { takePhoto() }
        action("다른 사진", false, body) { gallery.launch(arrayOf("image/*")) }
        action("취소", false, footer) { dismissPhotoReview() }
    }

    private fun confirmAnalysis(id: String, fresh: Boolean) {
        LoopAAlertDialogBuilder(this).setTitle(if (fresh) "새 분석 요청" else "식사 사진 분석")
            .setMessage("이 식사 사진을 연결된 PC와 OpenAI API로 전송해 분석합니다. API 사용료가 발생할 수 있어요. 사진은 앱과 동기화된 PC에 보관되며, 분석 결과는 중량·조리법에 따라 오차가 있어요.${if (fresh) " 새 요청은 이전 분석과 별도로 과금될 수 있습니다." else ""}")
            .setNegativeButton("취소", null).setPositiveButton("전송하고 분석") { _, _ ->
                if (busy) return@setPositiveButton
                if (fresh) store.newAnalysis(id)
                task("메뉴와 섭취량을 분석하고 있어요…") {
                    val meal = store.get(id) ?: error("기록을 찾을 수 없습니다.")
                    val result = sync.mealRequest("/v1/meals/analyze", JSONObject().put("request_id", meal.analysisId).put("photo", meal.payload!!.getString("photo")))
                    val payload = store.get(id)?.payload ?: return@task "기록이 삭제되어 결과를 반영하지 않았습니다."
                    store.save(id, payload.put("items", result.getJSONArray("items")).put("note", result.getString("note")).put("confirmed", false))
                    messageIsError = result.getJSONArray("items").length() == 0
                    if (messageIsError) "음식을 식별하지 못했어요. 사진을 바꾸거나 직접 입력해 주세요." else "메뉴와 양을 확인하고 식사를 저장해 주세요."
                }
            }.show()
    }
    private fun synchronize() = task("식사 기록을 PC와 동기화하고 있어요…") {
        withContext(Dispatchers.IO) { store.synchronize(sync) }
    }
    private fun task(progress: String, block: suspend () -> String): Job? {
        if (busy) return null
        busy = true; messageIsError = false; message = progress; render()
        return scope.launch {
            try { message = block() }
            catch (e: CancellationException) { throw e }
            catch (e: MealConflict) {
                messageIsError = true
                message = "식사 수정 충돌 · 선택 필요"
                if (!isFinishing && !isDestroyed) MealConflictSheet.show(this@MealActivity,
                    store.get(e.mealId)?.payload, e.remote.optJSONObject("payload")) { keepLocal ->
                    store.resolve(e, keepLocal); synchronize()
                }
            }
            catch (e: Exception) { messageIsError = true; message = e.message ?: "처리하지 못했습니다. 앱 기록은 보관됩니다." }
            finally { busy = false; if (!isFinishing && !isDestroyed) render() }
        }
    }
    private fun inputNumber(value: Double, separator: Char) =
        java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('.', separator)

    private fun parseInputNumber(value: CharSequence, separator: Char): Double? {
        val normalized = buildString {
            for (character in value.trim()) {
                if (character == separator) {
                    append('.')
                } else {
                    val digit = Character.digit(character, 10)
                    if (digit < 0) return null
                    append(digit.digitToChar())
                }
            }
        }
        return normalized.toDoubleOrNull()
    }
    private fun kcal(value: Double) = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
}
