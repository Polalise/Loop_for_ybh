/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.dialogs

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.InlineErrorEditText
import org.isoron.uhabits.activities.today.InteractionUi

/** Shared #015 input surface: context, labeled value/unit, optional fields, fixed explicit actions. */
internal class ValueInputDialog(
    activity: AppCompatActivity,
    title: String,
    subtitle: String,
    positiveLabel: String = "저장",
    neutralLabel: String? = null
) : AlertDialog(InteractionUi(activity).context, R.style.InteractionFullScreen) {
    val ui = InteractionUi(activity)
    val body = ui.column().apply { setPadding(0, ui.dp(10), 0, 0) }
    private val panel = ui.column().apply {
        setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12))
        setBackgroundResource(R.drawable.bg_li_sheet)
        isClickable = true
    }
    private val root = FrameLayout(ui.context).apply {
        isClickable = true
        addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
    }
    val positive = ui.button(positiveLabel, true) { }.apply { id = android.R.id.button1 }
    val negative = ui.button("취소") { cancel() }.apply { id = android.R.id.button2 }
    val neutral = ui.button(neutralLabel.orEmpty()) { }.apply {
        id = android.R.id.button3
        visibility = if (neutralLabel == null) android.view.View.GONE else android.view.View.VISIBLE
    }
    val alternateActions = LinearLayout(ui.context).apply { visibility = android.view.View.GONE }
    var onExplicitCancel: () -> Unit = { }
    private fun cancelEditing() { onExplicitCancel(); cancel() }

    init {
        val heading = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(ui.text(title, 22f, true).apply {
            breakStrategy = android.text.Layout.BREAK_STRATEGY_BALANCED
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(ui.close("$title 닫기") { cancelEditing() })
        panel.addView(heading)
        if (subtitle.isNotBlank()) panel.addView(ui.text(subtitle, 13f, muted = true))
        panel.addView(ScrollView(ui.context).apply { addView(body) }, LinearLayout.LayoutParams(-1, -2, 1f))
        panel.addView(alternateActions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })
        panel.addView(neutral, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })
        panel.addView(LinearLayout(ui.context).apply {
            setPadding(0, ui.dp(12), 0, 0)
            addView(negative, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(8) })
            addView(positive, LinearLayout.LayoutParams(0, -2, 1f))
        })
        setCanceledOnTouchOutside(false)
        negative.setOnClickListener { cancelEditing() }
    }

    fun input(label: String, input: EditText, unit: String = "", large: Boolean = false, optional: Boolean = false) {
        (input.parent as? ViewGroup)?.removeView(input)
        body.addView(ui.text(label, if (optional) 13f else 14f, bold = !optional, muted = optional).apply {
            setPadding(0, ui.dp(8), 0, ui.dp(4))
        })
        val row = LinearLayout(ui.context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(12), 0, ui.dp(16), 0)
            minimumHeight = ui.dp(if (optional) 48 else 56)
            setBackgroundResource(R.drawable.bg_li_input)
        }
        input.apply {
            background = null
            textSize = if (large) 30f else 16f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            textAlignment = android.view.View.TEXT_ALIGNMENT_GRAVITY
            setPadding(0, ui.dp(8), 0, ui.dp(8))
            setTextColor(ui.color(R.attr.loopInteractionText))
            setHintTextColor(ui.color(R.attr.loopInteractionMuted))
            minimumHeight = row.minimumHeight
            setOnFocusChangeListener { _, focused -> row.isActivated = focused }
            row.isActivated = hasFocus()
        }
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        if (unit.isNotBlank()) row.addView(ui.text(unit, 18f, muted = true))
        body.addView(row, LinearLayout.LayoutParams(-1, -2))
        if (input is InlineErrorEditText) {
            input.errorLabel.setTextColor(ui.color(R.attr.loopInteractionError))
            body.addView(input.errorLabel, LinearLayout.LayoutParams(-1, -2))
        }
    }

    fun field(label: String, value: String, numeric: Boolean = false, unit: String = "", description: String = label): InlineErrorEditText {
        val input = InlineErrorEditText(ui.context).apply {
            setText(value); contentDescription = description
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = if (numeric) 1 else 4
        }
        input(label, input, unit, large = numeric)
        return input
    }

    override fun getButton(whichButton: Int): Button = when (whichButton) {
        BUTTON_POSITIVE -> positive
        BUTTON_NEGATIVE -> negative
        BUTTON_NEUTRAL -> neutral
        else -> super.getButton(whichButton)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(root)
        window?.apply {
            // AlertController initially installs an empty view and otherwise blocks the real IME.
            clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.42f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    override fun onStart() {
        super.onStart()
        window?.let { window ->
            window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            window.setLayout(-1, -1)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = ui.color(R.attr.loopInteractionSurface)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !ui.dark; isAppearanceLightNavigationBars = !ui.dark
            }
            ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
                val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
            ViewCompat.requestApplyInsets(root)
        }
    }
}
