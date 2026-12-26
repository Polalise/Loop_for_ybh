/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.health

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.activities.common.views.LoopAScreen
import org.isoron.uhabits.inject.HabitsActivityComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.utils.sres

/** Same disclosure as the in-app consent explanation; never requests or reads health data. */
class HealthStepsPrivacyActivity : AppCompatActivity(), LoopAScreen {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HabitsActivityComponent::class.create(parent = (application as HabitsApplication).component,
            activityContext = this).themeSwitcher.apply()
        val padding = (24 * resources.displayMetrics.density).toInt()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(padding, padding, padding, padding)
            setBackgroundColor(sres.getColor(R.attr.routineBackground))
        }
        content.addView(TextView(this).apply {
            setText(R.string.health_steps_title); textSize = 22f; LoopA.text(this, 600)
            setTextColor(sres.getColor(R.attr.routineText)); ViewCompat.setAccessibilityHeading(this, true)
        })
        content.addView(TextView(this).apply {
            setText(R.string.health_steps_privacy); textSize = 15f; LoopA.text(this)
            setTextColor(sres.getColor(R.attr.routineText)); setPadding(0, padding, 0, padding)
        })
        content.addView(MaterialButton(this).apply {
            setText(R.string.health_steps_close); minHeight = padding * 2; LoopA.text(this, 600)
            setOnClickListener { finish() }
        })
        val root = ScrollView(this).apply { addView(content); isFillViewport = true }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        setContentView(root)
        LoopA.window(this)
    }
}
