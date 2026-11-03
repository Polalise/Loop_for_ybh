/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.LinearLayoutCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.isoron.uhabits.R

/** Shared A popup presentation. Does not install or replace choice/save/dismiss callbacks. */
object LoopAPopup {
    fun theme(context: Context): Int = if (ColorUtils.calculateLuminance(LoopA.color(context, R.attr.routineBackground)) < .5)
        R.style.LoopAPopupDark else R.style.LoopAPopupLight

    fun register(activity: FragmentActivity) {
        val decor = activity.window.decorView
        if (decor.getTag(R.id.loop_a_popup_registered) == true) return
        decor.setTag(R.id.loop_a_popup_registered, true)
        activity.supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentViewCreated(fm: FragmentManager, fragment: Fragment, view: View, savedInstanceState: android.os.Bundle?) {
                (fragment as? DialogFragment)?.dialog?.let { install(it) }
            }
            @Suppress("DEPRECATION")
            override fun onFragmentActivityCreated(fm: FragmentManager, fragment: Fragment, savedInstanceState: android.os.Bundle?) {
                (fragment as? DialogFragment)?.dialog?.let { install(it) }
            }
            override fun onFragmentStarted(fm: FragmentManager, fragment: Fragment) {
                (fragment as? DialogFragment)?.dialog?.let { install(it) }
            }
        }, true)
    }

    fun activitySheet(activity: android.app.Activity, body: LinearLayout) {
        val surface = LoopA.color(activity, R.attr.routineSurface)
        val dark = ColorUtils.calculateLuminance(surface) < .5
        val radius = LoopA.dp(activity, 24).toFloat()
        body.background = GradientDrawable().apply { setColor(surface); cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f) }
        body.isClickable = true
        val root = object : LoopMotionScrimLayout(activity, if (dark) 0x99000000.toInt() else 0x66172135) {
            override fun onMeasure(w: Int, h: Int) {
                super.onMeasure(w, h)
                body.measure(View.MeasureSpec.makeMeasureSpec((measuredWidth - paddingLeft - paddingRight).coerceAtLeast(0), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(minOf(LoopA.dp(activity, 730), (measuredHeight - paddingTop - paddingBottom).coerceAtLeast(0)), View.MeasureSpec.AT_MOST))
            }
        }
        root.addView(body, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        root.setOnClickListener { activity.finish() }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom); insets
        }
        activity.setContentView(root)
        LoopMotionSheets.install(body, root, activity.window) { activity.onBackPressed() }
        activity.window.apply {
            decorView.setPadding(0, 0, 0, 0)
            decorView.elevation = 0f; decorView.translationZ = 0f
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(-1, -1); setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            navigationBarColor = surface; statusBarColor = Color.TRANSPARENT
            WindowCompat.getInsetsController(this, decorView).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
        LoopA.surface(body); androidx.core.view.ViewCompat.requestApplyInsets(root)
    }

    fun bindMenu(root: View, menu: android.view.Menu, title: CharSequence) {
        fun walk(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { walk(view.getChildAt(it)) } else emptyList()
        val overflow = root.context.getString(androidx.appcompat.R.string.abc_action_menu_overflow_description)
        // Framework action-mode menus can use the OS translation while AppCompat
        // uses a different string for the same overflow affordance.
        walk(root).filter { it.javaClass.simpleName == "OverflowMenuButton" || it.contentDescription == overflow }.forEach { trigger ->
            trigger.setOnClickListener {
                val actionIds = (0 until menu.size()).map { menu.getItem(it) }.filter { it.actionView != null || (it.itemId != 0 && root.findViewById<View>(it.itemId)?.isShown == true) }.map { it.itemId }.toSet()
                showMenu(root.context, menu, title, actionIds) { item -> menu.performIdentifierAction(item.itemId, 0) }
            }
        }
        for (index in 0 until menu.size()) {
            val item = menu.getItem(index)
            if (item.hasSubMenu()) root.findViewById<View>(item.itemId)?.setOnClickListener {
                showMenu(root.context, item.subMenu!!, root.context.getString(R.string.loop_a_popup_records_filter)) { selected -> menu.performIdentifierAction(selected.itemId, 0) }
            }
        }
    }

    fun showMenu(context: Context, menu: android.view.Menu, title: CharSequence, excluded: Set<Int> = emptySet(), invoke: (android.view.MenuItem) -> Boolean) {
        val visible = (0 until menu.size()).map { menu.getItem(it) }.filter { it.isVisible && it.itemId !in excluded }
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dialog: AlertDialog
        visible.forEachIndexed { index, item ->
            body.addView(CheckedTextView(context).apply {
                if (item.itemId > 0) id = item.itemId
                text = item.title; textSize = 15f; LoopA.text(this, if (item.isChecked) 600 else 400); LoopA.lineHeight(this, 1.65f)
                setTextColor(LoopA.color(context, if (item.isChecked) R.attr.routinePrimary else R.attr.routineText))
                minimumHeight = LoopA.dp(context, 56); gravity = Gravity.CENTER_VERTICAL
                setPadding(0, LoopA.dp(context, 12), 0, LoopA.dp(context, 12)); isEnabled = item.isEnabled; alpha = if (isEnabled) 1f else .45f
                if (item.isCheckable) { setCheckMarkDrawable(androidx.appcompat.R.drawable.abc_btn_check_material_anim); checkMarkTintList = ColorStateList.valueOf(LoopA.color(context, R.attr.routinePrimary)); isChecked = item.isChecked }
                else setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_loop_a_forward, 0)
                LoopA.rules(this, LoopA.color(context, R.attr.routineOutline), bottom = index != visible.lastIndex)
                setOnClickListener {
                    dialog.dismiss()
                    if (item.hasSubMenu()) showMenu(context, item.subMenu!!, when {
                        item.itemId == R.id.action_filter -> context.getString(R.string.loop_a_popup_records_filter)
                        item.title == context.getString(R.string.sort) -> context.getString(R.string.loop_a_popup_records_sort)
                        else -> item.title ?: ""
                    }, invoke = invoke)
                    else invoke(item)
                }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        dialog = LoopAAlertDialogBuilder(context).setTitle(title).setView(android.widget.ScrollView(context).apply { addView(body) }).create()
        dialog.show()
    }

    fun field(input: android.widget.EditText, label: String, multiline: Boolean = false): LinearLayout = LinearLayout(input.context).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(context).apply {
            text = label; textSize = 13f; LoopA.text(this); LoopA.lineHeight(this, 19f / 13f)
            setTextColor(LoopA.color(context, R.attr.routineMuted))
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = LoopA.dp(context, 8) })
        input.textSize = 15f; LoopA.text(input); input.minimumHeight = LoopA.dp(context, if (multiline) 92 else 52)
        input.setTextColor(LoopA.color(context, R.attr.routineText)); input.setHintTextColor(LoopA.color(context, R.attr.routineMuted))
        input.setPadding(LoopA.dp(context, 14), LoopA.dp(context, 12), LoopA.dp(context, 14), LoopA.dp(context, 12))
        input.setBackgroundResource(R.drawable.bg_loop_a_field)
        LoopMotion.field(input)
        if (multiline) input.gravity = Gravity.TOP or Gravity.START
        addView(input, LinearLayout.LayoutParams(-1, -2))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = LoopA.dp(context, 18) }
    }

    fun install(dialog: Dialog) {
        val decor = dialog.window?.decorView ?: return
        if (decor.getTag(R.id.loop_a_popup_installed) == true) return
        decor.setTag(R.id.loop_a_popup_installed, true)
        // Register the full frame without the floating decor's shadow. Its
        // surface insets otherwise offset API28 accessibility window bounds.
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            decor.setPadding(0, 0, 0, 0)
            decor.elevation = 0f; decor.translationZ = 0f
            WindowCompat.setDecorFitsSystemWindows(this, false)
        }
        fun style() {
            val window = dialog.window ?: return
            val context = dialog.context
            val surface = LoopA.color(context, R.attr.routineSurface)
            val dark = ColorUtils.calculateLuminance(surface) < .5
            val radius = LoopA.dp(context, 24).toFloat()
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            decor.setPadding(0, 0, 0, 0)
            decor.elevation = 0f; decor.translationZ = 0f
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setGravity(Gravity.BOTTOM)
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            window.navigationBarColor = surface
            window.statusBarColor = Color.TRANSPARENT
            WindowCompat.getInsetsController(window, decor).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
            val content = decor.findViewById<ViewGroup>(android.R.id.content) ?: return
            val original = content.getChildAt(0) ?: return
            content.removeView(original)
            val body = android.widget.FrameLayout(context).apply {
                background = GradientDrawable().apply { setColor(surface); cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f) }
                isClickable = true
                addView(original, android.widget.FrameLayout.LayoutParams(-1, -2))
            }
            val root = object : LoopMotionScrimLayout(context, if (dark) 0x99000000.toInt() else 0x66172135) {
                override fun onMeasure(w: Int, h: Int) {
                    super.onMeasure(w, h)
                    body.measure(View.MeasureSpec.makeMeasureSpec((measuredWidth - paddingLeft - paddingRight).coerceAtLeast(0), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(minOf(LoopA.dp(context, 730), (measuredHeight - paddingTop - paddingBottom).coerceAtLeast(0)), View.MeasureSpec.AT_MOST))
                }
            }
            root.addView(body, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            root.setOnClickListener { dialog.onBackPressed() }
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
                val safe = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.ime())
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom); insets
            }
            content.addView(root, ViewGroup.LayoutParams(-1, -1))
            androidx.core.view.ViewCompat.requestApplyInsets(root)
            LoopMotionSheets.install(body, root, window) { dialog.onBackPressed() }
            LoopA.surface(content)
            fun named(name: String): View? {
                val appId = context.resources.getIdentifier(name, "id", context.packageName)
                val systemId = context.resources.getIdentifier(name, "id", "android")
                return (if (appId != 0) content.findViewById<View>(appId) else null)
                    ?: if (systemId != 0) content.findViewById<View>(systemId) else null
            }
            fun pad(name: String, top: Int, bottom: Int) { named(name)?.setPadding(LoopA.dp(context, 24), LoopA.dp(context, top), LoopA.dp(context, 24), LoopA.dp(context, bottom)) }
            // AlertDialogLayout falls back to ordinary measurement when a handle is
            // inserted. A weighted body must shrink before the persistent action bar.
            val nativePanel = named("parentPanel") as? ViewGroup
            val parent = if (nativePanel is LinearLayoutCompat) {
                val owner = nativePanel.parent as ViewGroup
                val position = owner.indexOfChild(nativePanel)
                val column = LinearLayout(context).apply { id = nativePanel.id; orientation = LinearLayout.VERTICAL }
                while (nativePanel.childCount > 0) {
                    val child = nativePanel.getChildAt(0); nativePanel.removeView(child)
                    column.addView(child, LinearLayout.LayoutParams(-1, -2))
                }
                owner.removeView(nativePanel); owner.addView(column, position, android.widget.FrameLayout.LayoutParams(-1, -2))
                val custom = named("customPanel")
                val flexible = if (custom?.visibility == View.VISIBLE) custom else named("contentPanel")
                (flexible?.layoutParams as? LinearLayout.LayoutParams)?.let { it.weight = 1f; flexible.layoutParams = it }
                column
            } else nativePanel
            parent?.background = null
            if (parent != null && parent.getTag(R.id.loop_a_popup_handle) != true) {
                parent.setTag(R.id.loop_a_popup_handle, true)
                val handle = View(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; background = LoopA.shape(context, if (dark) 0xFF75839B.toInt() else 0xFFCAD2DF.toInt(), 3) }
                val width = LoopA.dp(context, 32); val height = LoopA.dp(context, 4)
                when (parent) {
                    is LinearLayout -> parent.addView(handle, 0, LinearLayout.LayoutParams(width, height).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = LoopA.dp(context, 10); bottomMargin = LoopA.dp(context, 10) })
                    is LinearLayoutCompat -> parent.addView(handle, 0, LinearLayoutCompat.LayoutParams(width, height).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = LoopA.dp(context, 10); bottomMargin = LoopA.dp(context, 10) })
                }
            }
            pad("topPanel", 0, 8); pad("contentPanel", 0, 12); pad("customPanel", 0, 12)
            pad("buttonPanel", if (content.findViewWithTag<View>("project-task-fields") != null) 16 else 12, 20)
            named("title_template")?.setPadding(0, 0, 0, 0)
            named("scrollView")?.setPadding(0, 0, 0, 0)
            (named("alertTitle") as? TextView)?.apply {
                minimumHeight = LoopA.dp(context, 48); gravity = Gravity.START or Gravity.CENTER_VERTICAL
                textSize = 22f; LoopA.role(this, LoopA.TypeRole.SHEET_TITLE)
                setTextColor(LoopA.color(context, R.attr.routineText))
            }
            val title = named("alertTitle") as? TextView
            if (title?.text?.toString() == "분류 변경") pad("contentPanel", 0, 6)
            val titleRow = title?.parent as? ViewGroup
            if (title != null && titleRow != null && titleRow.getTag(R.id.loop_a_popup_handle) != true) {
                titleRow.setTag(R.id.loop_a_popup_handle, true)
                // Extend the header itself: a negative child margin alone clips its real hit/a11y bounds.
                (titleRow.layoutParams as? ViewGroup.MarginLayoutParams)?.let { it.marginEnd = -LoopA.dp(context,12); titleRow.layoutParams = it }
                (titleRow.parent as? ViewGroup)?.clipToPadding = false
                val close = ImageView(context).apply {
                    setImageResource(R.drawable.ic_loop_a_close); contentDescription = context.getString(R.string.loop_a_popup_close)
                    setPadding(LoopA.dp(context, 12), LoopA.dp(context, 12), LoopA.dp(context, 12), LoopA.dp(context, 12))
                    isClickable = true; isFocusable = true
                    setOnClickListener { dialog.onBackPressed() }
                }
                val side = LoopA.dp(context, 48)
                when (titleRow) {
                    is LinearLayout -> { (title.layoutParams as? LinearLayout.LayoutParams)?.let { it.width = 0; it.weight = 1f; title.layoutParams = it }; titleRow.addView(close, LinearLayout.LayoutParams(side, side)) }
                    is LinearLayoutCompat -> { (title.layoutParams as? LinearLayoutCompat.LayoutParams)?.let { it.width = 0; it.weight = 1f; title.layoutParams = it }; titleRow.addView(close, LinearLayoutCompat.LayoutParams(side, side)) }
                }
            }
            (named("message") as? TextView)?.apply {
                textSize = 14f; LoopA.text(this); LoopA.lineHeight(this, 1.65f); setPadding(0, 0, 0, 0)
                setTextColor(LoopA.color(context, R.attr.routineMuted))
            }
            named("date_picker_header")?.setBackgroundColor(surface)
            listOf("date_picker_header_year" to 14f, "date_picker_header_date" to 20f).forEach { (id, size) ->
                (named(id) as? TextView)?.apply { textSize = size; LoopA.text(this, 600); setTextColor(LoopA.color(context, if (size < 20) R.attr.routineMuted else R.attr.routineText)); minimumHeight = LoopA.dp(context, 48) }
            }
            val list = if (dialog is AlertDialog) dialog.listView else named("select_dialog_listview") as? ListView
            list?.apply {
                divider = ColorDrawable(LoopA.color(context, R.attr.routineOutline)); dividerHeight = LoopA.dp(context, 1)
                setPadding(0, 0, 0, 0)
                // Row metrics come from the adapter's A layouts before measurement.
                // Mutating row height during ListView child attachment clips later choices.
            }
            val buttons = listOf(android.R.id.button1, android.R.id.button2, android.R.id.button3).mapNotNull { content.findViewById<Button>(it) }.filter { it.visibility != View.GONE }.sortedBy { (it.parent as? ViewGroup)?.indexOfChild(it) ?: 0 }
            buttons.forEach { it.textSize = 15f; LoopA.text(it, 600) }
            val available = (decor.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels) - LoopA.dp(context, 48)
            val gap = LoopA.dp(context, 10)
            val equalWidth = (available - gap * (buttons.size - 1).coerceAtLeast(0)) / buttons.size.coerceAtLeast(1)
            val required = buttons.associateWith { maxOf(LoopA.dp(context, 78), (it.paint.measureText(it.text.toString()) + LoopA.dp(context, 24)).toInt()) }
            val balanced = buttons.size > 1 && required.values.all { it <= equalWidth }
            val stacked = buttons.size > 1 && required.values.sum() + gap * (buttons.size - 1) > available
            val nativeBar = buttons.firstOrNull()?.parent as? LinearLayout
            val buttonBar = nativeBar?.let { old ->
                if (old.javaClass == LinearLayout::class.java) old else {
                    val owner = old.parent as ViewGroup
                    val index = owner.indexOfChild(old); val params = old.layoutParams
                    val plain = LinearLayout(context).apply { id = old.id }
                    while (old.childCount > 0) { val child = old.getChildAt(0); val lp = child.layoutParams; old.removeView(child); plain.addView(child, lp) }
                    owner.removeView(old); owner.addView(plain, index, params); plain
                }
            }
            buttonBar?.apply {
                setPadding(0, 0, 0, 0); gravity = Gravity.CENTER_VERTICAL
                orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            }
            for (button in buttons) {
                val primary = button.id == android.R.id.button1
                val destructive = button.text.toString() == context.getString(R.string.delete) || (primary && dialog is org.isoron.uhabits.activities.common.dialogs.ConfirmDeleteDialog)
                val accent = if (destructive) (if (dark) 0xFFFFAAA0.toInt() else 0xFFB33D32.toInt()) else LoopA.color(context, R.attr.routinePrimary)
                button.isAllCaps = false; button.textSize = 15f; LoopA.text(button, 600)
                button.includeFontPadding = false; button.stateListAnimator = null; button.elevation = 0f
                button.minHeight = LoopA.dp(context, 50); button.minimumHeight = LoopA.dp(context, 50)
                button.setPadding(LoopA.dp(context, 12), 0, LoopA.dp(context, 12), 0)
                button.backgroundTintList = null
                button.background = LoopA.shape(context, if (primary) accent else LoopA.color(context, R.attr.routineCompleted), 12)
                if (primary) button.backgroundTintList = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(LoopA.color(context, R.attr.routineOutline), accent))
                val textColor = if (destructive) (if (primary) (if (dark) 0xFF3A1814.toInt() else Color.WHITE) else accent) else LoopA.color(context, if (primary) R.attr.routineOnPrimary else R.attr.routinePrimary)
                button.setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(LoopA.color(context, R.attr.routineMuted), textColor)))
                LoopMotion.ripple(button)
                (button.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    lp.setMargins(0, 0, 0, 0); lp.marginStart = 0; lp.marginEnd = 0
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    lp.width = when { stacked -> -1; balanced || primary || buttons.size == 1 -> 0; else -> required.getValue(button) }
                    lp.weight = if (!stacked && (balanced || primary || buttons.size == 1)) 1f else 0f
                    if (buttons.indexOf(button) > 0) { if (stacked) lp.topMargin = gap else lp.marginStart = gap }
                    button.layoutParams = lp
                }
            }
            if (buttons.isEmpty()) body.setPadding(0, 0, 0, if (content.findViewById<View>(R.id.time_picker_dialog) != null) 0 else LoopA.dp(context, 20))
            (named("buttonPanel") as? LinearLayout)?.apply { gravity = Gravity.CENTER_VERTICAL }
            named("spacer")?.visibility = View.GONE
        }
        // Also works for builders that assign their own OnShowListener after create().
        if (decor.isAttachedToWindow) style() else decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) { view.removeOnAttachStateChangeListener(this); style() }
            override fun onViewDetachedFromWindow(view: View) = Unit
        })
    }
}

class LoopAAlertDialogBuilder(context: Context) : MaterialAlertDialogBuilder(context, LoopAPopup.theme(context)) {
    init { setBackgroundInsetStart(0); setBackgroundInsetEnd(0); setBackgroundInsetTop(0); setBackgroundInsetBottom(0) }
    override fun create(): AlertDialog = super.create().also { LoopAPopup.install(it) }
}
