/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.health

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.health.connect.client.HealthConnectClient
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder
import org.isoron.uhabits.utils.sres
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Foreground, read-only panel. Never saved in a Bundle, database or preferences. */
internal class HealthStepsPanel(
    context: Context,
    private val reader: StepsReader = StepsReader(HealthConnectStepsGateway(context)),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Instant = Instant::now,
    private val currentZone: () -> ZoneId = ZoneId::systemDefault,
    private val requestPermission: () -> Unit
) : LinearLayout(context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var lastSuccessfulRead: Instant? = null
    private var state: StepsState = StepsState.Idle
    private val status = label("")
    private val source = label(context.getString(R.string.health_steps_source), true)
    private val updated = label("", true)
    private val days = LinearLayout(context).apply { orientation = VERTICAL }
    private val primary = action("") { }
    private val permissions = action(context.getString(R.string.health_steps_permissions)) {
        open(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
    }

    init {
        orientation = VERTICAL
        setPadding(0, dp(26), 0, dp(20))
        addView(label(context.getString(R.string.health_steps_title)).apply {
            textSize = 20f; LoopA.text(this, 600); ViewCompat.setAccessibilityHeading(this, true)
        })
        addView(label(context.getString(R.string.health_steps_period), true))
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        addView(status, LayoutParams(-1, -2).apply { topMargin = dp(12) })
        addView(days)
        addView(source, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        addView(updated)
        addView(label(context.getString(R.string.health_steps_local_only), true),
            LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(12) })
        addView(primary, LayoutParams(-1, -2))
        addView(permissions, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        render(StepsState.Idle)
    }

    fun refresh() {
        job?.cancel()
        render(StepsState.Loading)
        job = scope.launch {
            while (true) {
                val result = try {
                    withContext(io) { reader.read(now(), currentZone()) }
                } catch (_: CancellationException) {
                    // A provider can cancel its own request while this screen is still active.
                    ensureActive()
                    StepsState.Error
                }
                ensureActive()
                if (result is StepsState.Ready) {
                    // Never publish yesterday's result, even between the minute checks.
                    if (calendarChanged(result.snapshot)) continue
                    lastSuccessfulRead = result.snapshot.readAt
                }
                render(result)
                break
            }
        }
    }

    private fun calendarChanged(snapshot: StepsSnapshot): Boolean {
        val zone = currentZone()
        return snapshot.zone != zone || snapshot.days.first().window.date != now().atZone(zone).toLocalDate()
    }

    fun refreshIfDateChanged() {
        val snapshot = (state as? StepsState.Ready)?.snapshot ?: return
        if (calendarChanged(snapshot)) refresh()
    }

    /** Clear visible readings whenever the host leaves the foreground, including permission UI. */
    fun stop() {
        job?.cancel()
        job = null
        lastSuccessfulRead = null
        render(StepsState.Idle)
    }

    fun close() {
        stop()
        scope.cancel()
    }

    private fun consent() {
        LoopAAlertDialogBuilder(context)
            .setTitle(R.string.health_steps_connect)
            .setMessage(R.string.health_steps_privacy)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.health_steps_allow_read) { _, _ ->
                try { requestPermission() } catch (_: Exception) { render(StepsState.Error) }
            }.show()
    }

    private fun open(intent: Intent) {
        try { context.startActivity(intent) }
        catch (_: ActivityNotFoundException) { render(StepsState.Error) }
        catch (_: SecurityException) { render(StepsState.Error) }
    }

    private fun render(next: StepsState) {
        state = next
        days.removeAllViews()
        status.text = context.getString(when (next) {
            StepsState.Idle -> R.string.health_steps_intro
            StepsState.Loading -> R.string.health_steps_loading
            StepsState.AuthorizationRequired -> R.string.health_steps_authorization
            StepsState.UpdateRequired -> R.string.health_steps_update_required
            StepsState.Unavailable -> R.string.health_steps_unavailable
            StepsState.Error -> R.string.health_steps_error
            is StepsState.Ready -> if (next.snapshot.days.all { it.total.count == null })
                R.string.health_steps_no_data else R.string.health_steps_partial
        })
        primary.isEnabled = next != StepsState.Loading
        primary.text = context.getString(when (next) {
            StepsState.AuthorizationRequired -> R.string.health_steps_connect
            StepsState.UpdateRequired -> R.string.health_steps_install
            else -> R.string.health_steps_refresh
        })
        primary.setOnClickListener {
            when (state) {
                StepsState.AuthorizationRequired -> consent()
                StepsState.UpdateRequired -> open(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")))
                else -> refresh()
            }
        }
        permissions.visibility = if (next is StepsState.Ready || next == StepsState.AuthorizationRequired) VISIBLE else GONE
        source.text = context.getString(R.string.health_steps_source)
        updated.text = lastSuccessfulRead?.let {
            context.getString(R.string.health_steps_updated, DateTimeFormatter.ofPattern("M/d HH:mm:ss", Locale.getDefault())
                .withZone(currentZone()).format(it))
        } ?: context.getString(R.string.health_steps_never_read)
        if (next is StepsState.Ready) {
            val snapshot = next.snapshot
            source.text = context.getString(R.string.health_steps_source_zone, snapshot.zone.id)
            val number = NumberFormat.getIntegerInstance()
            snapshot.days.forEach { day ->
                val date = DateTimeFormatter.ofPattern("M/d (EEE)", Locale.getDefault()).format(day.window.date)
                val dateLabel = if (day.window.partial) context.getString(R.string.health_steps_today, date) else date
                val value = day.total.count?.let { context.getString(R.string.health_steps_count, number.format(it)) }
                    ?: context.getString(R.string.health_steps_empty_day)
                // One wrapping text node keeps the date/value understandable at large font scales.
                days.addView(label("$dateLabel · $value").apply { minimumHeight = dp(40); gravity = Gravity.CENTER_VERTICAL })
            }
        }
        LoopA.typography(this)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, muted: Boolean = false) = TextView(context).apply {
        text = value; textSize = if (muted) 13f else 15f
        LoopA.text(this)
        setTextColor(sres.getColor(if (muted) R.attr.routineMuted else R.attr.routineText))
        setPadding(0, dp(4), 0, dp(4))
    }
    private fun action(value: String, run: () -> Unit) = MaterialButton(context).apply {
        text = value; textSize = 15f; isAllCaps = false; minHeight = dp(50); minimumWidth = dp(48)
        insetTop = 0; insetBottom = 0; cornerRadius = dp(12)
        elevation = 0f; stateListAnimator = null; LoopA.text(this, 600)
        setTextColor(sres.getColor(R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(sres.getColor(R.attr.routineCompleted))
        setOnClickListener { run() }
    }
}
