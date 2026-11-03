/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.activities.about

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.widget.FrameLayout
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.utils.sres
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.databinding.AboutBinding
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.setupToolbar

@SuppressLint("ViewConstructor")
class AboutView(
    context: Context,
    private val screen: AboutScreen
) : FrameLayout(context) {

    private var binding = AboutBinding.inflate(LayoutInflater.from(context))

    init {
        addView(binding.root)
        setupToolbar(
            toolbar = binding.toolbar,
            color = PaletteColor(11),
            title = resources.getString(R.string.about),
            theme = currentTheme()
        )
        val version = resources.getString(R.string.version_n)
        binding.tvContributors.setOnClickListener { screen.showCodeContributorsWebsite() }
        binding.tvFeedback.setOnClickListener { screen.showSendFeedbackScreen() }
        binding.tvPrivacy.setOnClickListener { screen.showPrivacyPolicyWebsite() }
        binding.tvRate.setOnClickListener { screen.showRateAppWebsite() }
        binding.tvSource.setOnClickListener { screen.showSourceCodeWebsite() }
        binding.tvTranslate.setOnClickListener { screen.showTranslationWebsite() }
        binding.tvVersion.setOnClickListener { screen.onPressDeveloperCountdown() }
        binding.tvVersion.text = String.format(version, BuildConfig.VERSION_NAME)
        val outer = binding.outerLinearLayout
        val gap = LoopA.dp(context, 24)
        outer.setPadding(gap, LoopA.dp(context, 12), gap, LoopA.dp(context, 32))
        for (index in 0 until outer.childCount) {
            val group = outer.getChildAt(index)
            group.background = null; group.elevation = 0f
            group.setPadding(0, LoopA.dp(context, 26), 0, 0)
            (group.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { params -> params.setMargins(0, 0, 0, 0); group.layoutParams = params }
            if (group is android.widget.LinearLayout) group.gravity = android.view.Gravity.START
        }
        val hero = android.widget.LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(LoopA.dp(context, 20), LoopA.dp(context, 18), LoopA.dp(context, 20), LoopA.dp(context, 18))
            minimumHeight = LoopA.dp(context, 112); background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted))
            addView(android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                addView(android.widget.TextView(context).apply { text = "Loop"; textSize = 21f; LoopA.text(this, 600); setTextColor(sres.getColor(R.attr.routineText)) })
                addView(android.widget.TextView(context).apply { setText(R.string.loop_a_about_tagline); textSize = 13f; LoopA.text(this); setTextColor(sres.getColor(R.attr.routineMuted)); setPadding(0, LoopA.dp(context, 5), 0, 0) })
            }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.widget.ImageView(context).apply { setImageResource(R.drawable.ic_showcase_project); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, android.widget.LinearLayout.LayoutParams(LoopA.dp(context, 58), LoopA.dp(context, 58)).apply { marginStart = LoopA.dp(context, 16) })
        }
        outer.addView(hero, 0, android.widget.LinearLayout.LayoutParams(-1, -2))
        val developerGroup = binding.tvContributors.parent as android.view.ViewGroup
        val translatorGroup = outer.getChildAt(outer.childCount - 1) as android.view.ViewGroup
        fun isCreditRow(node: android.widget.TextView): Boolean =
            (node.parent === developerGroup || node.parent === translatorGroup) &&
                !node.isClickable && node.text != resources.getString(R.string.developers) &&
                node.text != resources.getString(R.string.translators)
        fun style(node: android.view.View) {
            if (node is android.widget.ImageView && node.parent !== hero) node.visibility = GONE
            if (node is android.widget.TextView) {
                node.gravity = android.view.Gravity.START
                (node.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { params -> params.setMargins(0, 0, 0, 0); node.layoutParams = params }
                val heading = !node.isClickable && (node.typeface?.isBold == true || node.text == resources.getString(R.string.links) || node.text == resources.getString(R.string.developers))
                when {
                    isCreditRow(node) -> {
                        node.background = null
                        node.textSize = 19f; LoopA.text(node, 600)
                        node.setPadding(0, 0, 0, 0)
                        (node.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { params ->
                            params.topMargin = LoopA.dp(context, 24)
                            params.bottomMargin = LoopA.dp(context, 12)
                            node.layoutParams = params
                        }
                    }
                    node === binding.tvVersion -> { node.textSize = 14f; node.minimumHeight = LoopA.dp(context, 48); LoopA.text(node) }
                    node.isClickable || heading -> { node.textSize = 20f; LoopA.text(node, 600); if (node.isClickable) node.minimumHeight = LoopA.dp(context, 48) }
                    else -> { node.textSize = 15f; LoopA.text(node) }
                }
                if (heading && !isCreditRow(node)) {
                    node.setPadding(0, 0, 0, 0)
                    (node.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { params -> params.bottomMargin = LoopA.dp(context, 12); node.layoutParams = params }
                }
                LoopA.lineHeight(node, if (isCreditRow(node)) 1.5f else if (heading || node.isClickable) 1.4f else 1.7f)
                node.setTextColor(sres.getColor(if (node === binding.tvVersion) R.attr.routineMuted else R.attr.routineText))
            }
            if (node is android.view.ViewGroup) for (index in 0 until node.childCount) style(node.getChildAt(index))
        }
        for (index in 1 until outer.childCount) style(outer.getChildAt(index))
        LoopA.surface(binding.root)
        applyRootViewInsets()
    }
}
