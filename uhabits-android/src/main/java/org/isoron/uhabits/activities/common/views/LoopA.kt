/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import org.isoron.uhabits.R

/** Opt-in marker: only full-screen destinations use A during phase 2. */
interface LoopAScreen

/** Approved62dp record table; scoped away from widgets/statistic cells. */
interface LoopARecordTable : LoopAScreen

/** Approved A presentation rules. Opt in per surface; does not change stored records or application behavior. */
object LoopA {
    const val GUTTER = 24
    const val SURFACE_RADIUS = 16
    const val BUTTON_RADIUS = 12
    const val TOUCH = 48

    /** Approved type roles survive recycler/surface styling and never synthesize a weight. */
    enum class TypeRole(val weight: Int, val trackingEm: Float = 0f, val leading: Float? = null) {
        DISPLAY(730, -.028f, 1.3f), DATE(400, 0f, 1.65f),
        TITLE(650, 0f, 1.4f), SHEET_TITLE(670, -.5f / 22f, 1.4f),
        METRIC(720), BUTTON(650), CARD_TITLE(650)
    }
    private val fonts = java.util.concurrent.ConcurrentHashMap<Int, Typeface>()

    fun dp(context: Context, value: Int): Int =
        (context.resources.displayMetrics.density * value).toInt()

    fun font(context: Context, weight: Int = 400): Typeface = fonts.getOrPut(weight) {
        ResourcesCompat.getFont(context, when (weight) {
            730 -> R.font.loop_a_display
            720 -> R.font.loop_a_metric
            670 -> R.font.loop_a_sheet_title
            650 -> R.font.loop_a_title
            else -> when { weight >= 700 -> R.font.loop_a_bold; weight >= 600 -> R.font.loop_a_semibold; else -> R.font.loop_a_regular }
        }) ?: if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, weight, false)
        else Typeface.create("sans-serif", if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
    }

    fun role(view: TextView, role: TypeRole) {
        view.setTag(R.id.loop_a_type_role, role)
        applyRole(view, role)
    }

    private fun applyRole(view: TextView, role: TypeRole) {
        view.typeface = font(view.context, role.weight)
        view.includeFontPadding = false
        view.letterSpacing = role.trackingEm
        role.leading?.let {
            val height = kotlin.math.round(view.textSize * it).toInt()
            androidx.core.widget.TextViewCompat.setLineHeight(view, height)
            view.minimumHeight = maxOf(view.minimumHeight, height)
        }
    }

    fun text(view: TextView, weight: Int = 400) {
        // Legacy icon fonts use private-use characters; preserve those glyphs.
        if (view.text.any { it.code in 0xE000..0xF8FF }) return
        (view.getTag(R.id.loop_a_type_role) as? TypeRole)?.let { applyRole(view, it); return }
        view.typeface = font(view.context, weight)
        view.setTag(R.id.loop_a_type_weight, weight)
        view.includeFontPadding = false
        view.letterSpacing = 0f
    }

    fun typography(root: View) {
        if (root is TextView && root.text.none { it.code in 0xE000..0xF8FF }) {
            if (root.tag == "loop-a-sheet-title") role(root,TypeRole.SHEET_TITLE)
            val role = root.getTag(R.id.loop_a_type_role) as? TypeRole
            if (role != null) applyRole(root, role)
            else if (root.getTag(R.id.loop_a_type_weight) == null)
                text(root, if (root.typeface?.isBold == true) 700 else 400)
            // XML font resources need the same metrics as programmatically styled text.
            root.includeFontPadding = false
            if (role == null) root.letterSpacing = 0f
        }
        if (root is ViewGroup) for (index in 0 until root.childCount) typography(root.getChildAt(index))
    }

    fun color(context: Context, attr: Int): Int = android.util.TypedValue().also { context.theme.resolveAttribute(attr, it, true) }.data

    fun theme(context: Context, dark: Boolean, black: Boolean = false) {
        if (context !is LoopAScreen) return
        context.theme.applyStyle(when { black -> R.style.LoopAScreenBlack; dark -> R.style.LoopAScreenDark; else -> R.style.LoopAScreenLight }, true)
    }

    fun window(activity: android.app.Activity) {
        fun apply() {
            val bg = color(activity, R.attr.routineBackground)
            activity.window.statusBarColor = bg; activity.window.navigationBarColor = bg
            androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = androidx.core.graphics.ColorUtils.calculateLuminance(bg) > .5
                isAppearanceLightNavigationBars = isAppearanceLightStatusBars
            }
        }
        val decor = activity.window.decorView
        apply()
        decor.post { apply() }
        if (decor.getTag(R.id.loop_a_window_listener) != true) {
            decor.setTag(R.id.loop_a_window_listener, true)
            decor.viewTreeObserver.addOnWindowFocusChangeListener { focused -> if (focused) apply() }
        }
    }

    fun menu(toolbar: androidx.appcompat.widget.Toolbar) {
        val ink = color(toolbar.context, R.attr.routineText)
        for (index in 0 until toolbar.menu.size()) toolbar.menu.getItem(index).icon?.mutate()?.setTint(ink)
        toolbar.overflowIcon?.mutate()?.setTint(ink)
        LoopAPopup.bindMenu(toolbar, toolbar.menu, toolbar.context.getString(if (toolbar.menu.findItem(R.id.actionCreateHabit) != null) R.string.loop_a_popup_records_more else R.string.loop_a_popup_detail_more))
    }

    fun toolbar(toolbar: androidx.appcompat.widget.Toolbar) {
        toolbar.elevation = 0f
        toolbar.setBackgroundColor(color(toolbar.context, R.attr.routineBackground))
        toolbar.setTitleTextColor(color(toolbar.context, R.attr.routineText))
        toolbar.navigationIcon?.mutate()?.setTint(color(toolbar.context, R.attr.routineText))
        toolbar.overflowIcon?.mutate()?.setTint(color(toolbar.context, R.attr.routineText))
        if (toolbar is com.google.android.material.appbar.MaterialToolbar) toolbar.isTitleCentered = true
        toolbar.post {
            menu(toolbar)
            typography(toolbar)
            for (index in 0 until toolbar.childCount) {
                val child = toolbar.getChildAt(index)
                if (child is TextView && child.text == toolbar.title) { child.textSize = 18f; role(child, TypeRole.TITLE) }
            }
        }
        (toolbar.context as? android.app.Activity)?.let { window(it) }
    }

    fun surface(root: View) {
        if (root is android.widget.EditText) LoopMotion.field(root)
        LoopMotion.ripple(root)
        typography(root)
        if (root is androidx.recyclerview.widget.RecyclerView && root.getTag(R.id.loop_a_font_listener) != true) {
            root.setTag(R.id.loop_a_font_listener, true)
            root.addOnChildAttachStateChangeListener(object : androidx.recyclerview.widget.RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) { typography(view) }
                override fun onChildViewDetachedFromWindow(view: View) = Unit
            })
        }
        if (root is ViewGroup) for (index in 0 until root.childCount) surface(root.getChildAt(index))
    }

    fun tab(view: TextView, selected: Boolean, primary: Int, muted: Int) {
        view.isSelected = selected
        view.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
        view.setTextColor(if (selected) primary else muted)
        text(view, if (selected) 600 else 400)
        view.foreground = null
        if (selected) (view.parent as? ViewGroup)?.let { LoopMotion.indicator(it,view,primary) }
    }

    fun lineHeight(view: TextView, multiple: Float) {
        val height = (view.textSize * multiple).toInt()
        androidx.core.widget.TextViewCompat.setLineHeight(view, height)
        view.minimumHeight = maxOf(view.minimumHeight, height)
    }

    fun metric(view: TextView, value: String, unit: String) {
        role(view,TypeRole.METRIC)
        val styled = android.text.SpannableString(value)
        val start = value.lastIndexOf(unit)
        if (start >= 0 && unit.isNotEmpty()) {
            styled.setSpan(android.text.style.RelativeSizeSpan(16f / 36f), start, value.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            styled.setSpan(android.text.style.TypefaceSpan(font(view.context)), start, value.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        view.text = styled
    }

    /** Semantic record marks for A record grids; keeps the original entry values intact. */
    fun recordMark(canvas: android.graphics.Canvas, context: Context, cx: Float, cy: Float, value: Int, tint: Int, notes: String) {
        val unit = context.resources.displayMetrics.density
        val side = 16 * unit
        val box = android.graphics.RectF(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.7f * unit; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND }
        val entry = org.isoron.uhabits.core.models.Entry
        val manual = value == entry.YES_MANUAL
        val automatic = value == entry.YES_AUTO
        if (manual || automatic || value == entry.SKIP) {
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = if (manual) tint else color(context, R.attr.routineCompleted)
            canvas.drawRoundRect(box, 4 * unit, 4 * unit, paint)
            paint.style = android.graphics.Paint.Style.STROKE
            paint.color = if (manual) tint else color(context, R.attr.routineHistoryOutline)
            canvas.drawRoundRect(box, 4 * unit, 4 * unit, paint)
        }
        paint.style = android.graphics.Paint.Style.STROKE
        paint.color = if (manual) color(context, R.attr.routineOnPrimary) else if (automatic) tint else color(context, R.attr.routineMuted)
        when (value) {
            entry.YES_MANUAL, entry.YES_AUTO -> {
                if (automatic) paint.strokeWidth = unit
                canvas.drawPath(android.graphics.Path().apply { moveTo(cx - 4 * unit, cy); lineTo(cx - unit, cy + 3 * unit); lineTo(cx + 5 * unit, cy - 4 * unit) }, paint)
            }
            entry.SKIP -> canvas.drawLine(cx - 4 * unit, cy, cx + 4 * unit, cy, paint)
            entry.NO -> { canvas.drawLine(cx - 3 * unit, cy - 3 * unit, cx + 3 * unit, cy + 3 * unit, paint); canvas.drawLine(cx + 3 * unit, cy - 3 * unit, cx - 3 * unit, cy + 3 * unit, paint) }
            else -> canvas.drawLine(cx - 3 * unit, cy, cx + 3 * unit, cy, paint)
        }
        if (notes.isNotBlank()) { paint.style = android.graphics.Paint.Style.FILL; paint.color = tint; canvas.drawCircle(box.right + 3 * unit, if (context is LoopARecordTable) cy - 21 * unit else box.top, 2 * unit, paint) }
    }

    fun fieldError(input: android.widget.EditText, message: CharSequence) {
        val parent = input.parent as? android.widget.LinearLayout ?: return
        var caption = parent.findViewWithTag<TextView>("loop-a-field-error")
        if (caption == null) {
            caption = TextView(input.context).apply {
                visibility = View.GONE; tag = "loop-a-field-error"; textSize = 12f; text(this); lineHeight(this, 1.6f)
                setTextColor(color(context, R.attr.loopAError))
                androidx.core.view.ViewCompat.setAccessibilityLiveRegion(this, androidx.core.view.ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
            }
            parent.addView(caption, parent.indexOfChild(input) + 1, android.widget.LinearLayout.LayoutParams(-1, -2))
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { LoopMotion.reveal(caption, false, LoopMotion.STATE, 4); LoopMotion.cancel(input, "field"); input.setBackgroundResource(R.drawable.bg_loop_a_field) }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        caption.text = message.toString(); LoopMotion.cancel(input, "field"); LoopMotion.reveal(caption, true, LoopMotion.STATE, 4); LoopMotion.error(caption)
        val stroke = shape(input.context, color(input.context, R.attr.routineSurface), 10)
        input.background = stroke
        val from = color(input.context, if (input.hasFocus()) R.attr.routinePrimary else R.attr.loopAFieldOutline)
        val to = color(input.context, R.attr.loopAError)
        LoopMotion.value(input, "error-stroke", 0f, 1f, LoopMotion.STATE, { t -> stroke.setStroke(dp(input.context, 1), androidx.core.graphics.ColorUtils.blendARGB(from, to, t)) })
        input.requestFocus()
    }

    fun isScreenContext(context: Context): Boolean = context is LoopAScreen ||
        (context is android.content.ContextWrapper && context.baseContext !== context && isScreenContext(context.baseContext))

    fun recordRowHeight(context: Context): Int = if (context is LoopARecordTable) dp(context, 62)
        else context.resources.getDimensionPixelSize(R.dimen.checkmarkHeight)

    fun cellWidth(context: Context): Float = when (context) {
        is LoopARecordTable -> dp(context, 62).toFloat()
        is LoopAScreen -> dp(context, 56).toFloat()
        else -> context.resources.getDimension(R.dimen.checkmarkWidth)
    }

    /** Hairline rules drawn after children, so wrapping parents cannot measure them to zero. */
    fun rules(view: View, color: Int, top: Boolean = false, bottom: Boolean = false, end: Boolean = false, thickness: Int = 1) {
        view.foreground = object : android.graphics.drawable.Drawable() {
            private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            override fun draw(canvas: android.graphics.Canvas) {
                val line = dp(view.context, thickness).toFloat()
                if (top) canvas.drawRect(0f, 0f, bounds.width().toFloat(), line, paint)
                if (bottom) canvas.drawRect(0f, bounds.height() - line, bounds.width().toFloat(), bounds.height().toFloat(), paint)
                if (end) canvas.drawRect(bounds.width() - line, dp(view.context, 6).toFloat(), bounds.width().toFloat(), (bounds.height() - dp(view.context, 6)).toFloat(), paint)
            }
            override fun setAlpha(alpha: Int) { paint.alpha = alpha }
            override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
            @Deprecated("Drawable API") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
        }
    }

    fun shape(context: Context, fill: Int, radius: Int = SURFACE_RADIUS) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(context, radius).toFloat()
    }
}
