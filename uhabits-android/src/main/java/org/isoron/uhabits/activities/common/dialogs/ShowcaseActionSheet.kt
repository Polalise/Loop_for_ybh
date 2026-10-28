/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.StyledResources

/** Scrollable native action list shared by routine and meal management. */
fun showShowcaseActionSheet(
    context: Context,
    title: String,
    description: String? = null,
    actions: List<Pair<String, () -> Unit>>,
    sections: Map<String, String> = emptyMap()
) {
    val dialog = BottomSheetDialog(context)
    val styled = StyledResources(context)
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(12), dp(20), dp(16))
    }
    body.addView(
        View(context).apply {
            setBackgroundColor(styled.getColor(R.attr.routineOutline))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },
        LinearLayout.LayoutParams(dp(32), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(16) }
    )
    body.addView(
        TextView(context).apply {
            text = title
            textSize = 21f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(styled.getColor(R.attr.routineText))
            setPadding(0, 0, 0, dp(12))
            ViewCompat.setAccessibilityHeading(this, true)
        }
    )
    if (!description.isNullOrBlank()) {
        body.addView(
            TextView(context).apply {
                text = description
                textSize = 14f
                setTextColor(styled.getColor(R.attr.routineMuted))
                setPadding(0, 0, 0, dp(12))
            }
        )
    }
    var previousSection: String? = null
    var recordRow: LinearLayout? = null
    var recordCount = 0
    actions.forEach { (label, action) ->
        sections[label]?.takeIf { it != previousSection }?.let { section ->
            previousSection = section
            body.addView(TextView(context).apply {
                text = section; textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(styled.getColor(R.attr.routineMuted))
                setPadding(dp(12), dp(16), dp(12), dp(6))
                ViewCompat.setAccessibilityHeading(this, true)
            })
        }
        val button = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = label
                isAllCaps = false
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                minHeight = dp(56)
                strokeWidth = 0
                cornerRadius = dp(12)
                backgroundTintList = android.content.res.ColorStateList.valueOf(styled.getColor(R.attr.routineSurface))
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setTextColor(styled.getColor(R.attr.routineText))
                setOnClickListener { dialog.dismiss(); action() }
            }
        if (sections[label] == "선택 날짜의 기록" && label != "수치·메모 입력") {
            if (recordCount % 2 == 0) {
                recordRow = LinearLayout(context)
                body.addView(recordRow, LinearLayout.LayoutParams(-1, -2))
            }
            recordRow!!.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
            recordCount++
        } else body.addView(button, LinearLayout.LayoutParams(-1, -2))
    }
    body.addView(
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setText(R.string.showcase_close)
            strokeWidth = 0
            backgroundTintList = android.content.res.ColorStateList.valueOf(styled.getColor(R.attr.routineCompleted))
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(styled.getColor(R.attr.routineMuted))
            setOnClickListener { dialog.dismiss() }
        },
        LinearLayout.LayoutParams(-1, -2)
    )
    ViewCompat.setOnApplyWindowInsetsListener(body) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        view.setPadding(dp(20), dp(12), dp(20), dp(16) + bars.bottom)
        insets
    }
    dialog.setContentView(ScrollView(context).apply { addView(body) })
    dialog.show()
    if (sections.isNotEmpty()) dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
    dialog.window?.let { window ->
        val surface = styled.getColor(R.attr.routineSurface)
        window.navigationBarColor = surface
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars =
            androidx.core.graphics.ColorUtils.calculateLuminance(surface) > 0.5
    }
}
