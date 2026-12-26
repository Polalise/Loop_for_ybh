/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.health

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Calendar windows deliberately do not use the habit-day midnight delay. */
data class StepsWindow(val date: LocalDate, val start: Instant, val end: Instant, val partial: Boolean)

fun stepsWindows(now: Instant, zone: ZoneId): List<StepsWindow> {
    val today = now.atZone(zone).toLocalDate()
    return (0L..6L).map { offset ->
        val day = today.minusDays(offset)
        StepsWindow(day, day.atStartOfDay(zone).toInstant(),
            if (offset == 0L) now else day.plusDays(1).atStartOfDay(zone).toInstant(), offset == 0L)
    }
}

enum class StepsAvailability { AVAILABLE, UPDATE_REQUIRED, UNAVAILABLE }
data class StepsTotal(val count: Long?)
data class StepsDay(val window: StepsWindow, val total: StepsTotal)
data class StepsSnapshot(val days: List<StepsDay>, val zone: ZoneId, val readAt: Instant)

sealed interface StepsState {
    data object Idle : StepsState
    data object Loading : StepsState
    data object AuthorizationRequired : StepsState
    data object UpdateRequired : StepsState
    data object Unavailable : StepsState
    data object Error : StepsState
    data class Ready(val snapshot: StepsSnapshot) : StepsState
}

interface StepsGateway {
    fun availability(): StepsAvailability
    suspend fun hasReadPermission(): Boolean
    suspend fun aggregate(window: StepsWindow): StepsTotal
}

/** No database, preference, backup, sync or logging dependencies. Results live only in the panel. */
class StepsReader(private val gateway: StepsGateway, private val clock: () -> Instant = Instant::now) {
    suspend fun read(now: Instant, zone: ZoneId): StepsState = try {
        val context = currentCoroutineContext()
        context.ensureActive()
        when (gateway.availability()) {
            StepsAvailability.UNAVAILABLE -> StepsState.Unavailable
            StepsAvailability.UPDATE_REQUIRED -> StepsState.UpdateRequired
            StepsAvailability.AVAILABLE -> {
                context.ensureActive()
                if (!gateway.hasReadPermission()) StepsState.AuthorizationRequired
                else {
                    val days = stepsWindows(now, zone).map { window ->
                        // Provider calls may return synchronously after the panel was stopped.
                        context.ensureActive()
                        // At exactly midnight the current window is empty, not a measured zero.
                        StepsDay(window, if (window.start == window.end) StepsTotal(null) else gateway.aggregate(window))
                    }
                    context.ensureActive()
                    // Revocation during a multi-day read must not expose a partially read snapshot.
                    if (!gateway.hasReadPermission()) StepsState.AuthorizationRequired
                    else StepsState.Ready(StepsSnapshot(days, zone, clock()))
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: SecurityException) {
        StepsState.AuthorizationRequired
    } catch (_: Exception) {
        // Never log exceptions: provider messages may contain health data.
        StepsState.Error
    }
}
