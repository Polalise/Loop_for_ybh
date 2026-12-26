/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.health

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class StepsReaderTest {
    private val now = Instant.parse("2026-11-25T03:00:00Z")
    private val seoul = ZoneId.of("Asia/Seoul")
    private class Fake : StepsGateway {
        var available = StepsAvailability.AVAILABLE
        var allowed = true
        var permissionChecks = 0
        var revokeAfterRead = false
        var failure: Exception? = null
        var total = StepsTotal(0)
        val calls = mutableListOf<StepsWindow>()
        override fun availability() = available
        override suspend fun hasReadPermission(): Boolean { permissionChecks++; return allowed }
        override suspend fun aggregate(window: StepsWindow): StepsTotal {
            calls.add(window)
            failure?.let { throw it }
            if (revokeAfterRead) allowed = false
            return total
        }
    }

    @Test fun cancelDuringBlockingPermissionCheckPreventsReads() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val fake = Fake()
        val gateway = object : StepsGateway by fake {
            override suspend fun hasReadPermission(): Boolean {
                entered.countDown()
                return release.await(10, TimeUnit.SECONDS)
            }
        }
        val job = launch(Dispatchers.IO) { StepsReader(gateway).read(now, seoul) }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
        } finally {
            job.cancel()
            release.countDown()
            job.join()
        }
        assertEquals(0, fake.calls.size)
    }

    @Test fun sevenLocalCalendarDaysEndAtNowAndIgnoreHabitDayDelay() {
        val windows = stepsWindows(Instant.parse("2026-11-24T15:30:00Z"), seoul)
        assertEquals(7, windows.size)
        assertEquals(LocalDate.of(2026, 11, 25), windows.first().date)
        assertEquals(Instant.parse("2026-11-24T15:00:00Z"), windows.first().start)
        assertEquals(Instant.parse("2026-11-24T15:30:00Z"), windows.first().end)
        assertTrue(windows.first().partial)
        assertEquals(LocalDate.of(2026, 11, 19), windows.last().date)
        windows.zipWithNext().forEach { (newer, older) -> assertEquals(newer.start, older.end) }
        assertTrue(windows.drop(1).none { it.partial })
    }

    @Test fun calendarDaysRespectBothDstTransitions() {
        val zone = ZoneId.of("America/New_York")
        val spring = stepsWindows(Instant.parse("2026-03-09T16:00:00Z"), zone)
        val fall = stepsWindows(Instant.parse("2026-11-02T17:00:00Z"), zone)
        assertEquals(23, Duration.between(spring[1].start, spring[1].end).toHours())
        assertEquals(25, Duration.between(fall[1].start, fall[1].end).toHours())
    }

    @Test fun zoneChangeRecomputesDatesAndBoundaries() {
        val instant = Instant.parse("2026-11-24T16:00:00Z")
        assertEquals(LocalDate.of(2026, 11, 25), stepsWindows(instant, seoul).first().date)
        val utc = stepsWindows(instant, ZoneId.of("UTC"))
        assertEquals(LocalDate.of(2026, 11, 24), utc.first().date)
        assertEquals(Instant.parse("2026-11-24T00:00:00Z"), utc.first().start)
    }

    @Test fun unavailableAndMissingConsentNeverReadTotals() = runTest {
        val fake = Fake()
        val reader = StepsReader(fake)
        fake.available = StepsAvailability.UNAVAILABLE
        assertEquals(StepsState.Unavailable, reader.read(now, seoul))
        fake.available = StepsAvailability.UPDATE_REQUIRED
        assertEquals(StepsState.UpdateRequired, reader.read(now, seoul))
        assertEquals(0, fake.permissionChecks)
        fake.available = StepsAvailability.AVAILABLE
        fake.allowed = false
        assertEquals(StepsState.AuthorizationRequired, reader.read(now, seoul))
        assertTrue(fake.calls.isEmpty())
    }

    @Test fun nullDataIsDifferentFromMeasuredZeroAndSuccessIsTimestamped() = runTest {
        val fake = Fake()
        val readAt = now.plusSeconds(2)
        val reader = StepsReader(fake) { readAt }
        val zero = reader.read(now, seoul) as StepsState.Ready
        assertEquals(0L, zero.snapshot.days.first().total.count)
        assertEquals(readAt, zero.snapshot.readAt)
        assertEquals(seoul, zero.snapshot.zone)
        fake.total = StepsTotal(null)
        val empty = reader.read(now, seoul) as StepsState.Ready
        assertTrue(empty.snapshot.days.all { it.total.count == null })
    }

    @Test fun refreshReplacesCorrectedTotalsRatherThanAccumulating() = runTest {
        val fake = Fake()
        val reader = StepsReader(fake)
        fake.total = StepsTotal(100)
        assertEquals(100L, (reader.read(now, seoul) as StepsState.Ready).snapshot.days.first().total.count)
        fake.total = StepsTotal(60)
        assertEquals(60L, (reader.read(now, seoul) as StepsState.Ready).snapshot.days.first().total.count)
    }

    @Test fun errorsAndRevocationDiscardPartialResults() = runTest {
        val fake = Fake()
        val reader = StepsReader(fake)
        fake.failure = IllegalStateException("synthetic failure")
        assertEquals(StepsState.Error, reader.read(now, seoul))
        fake.failure = SecurityException()
        assertEquals(StepsState.AuthorizationRequired, reader.read(now, seoul))
        fake.failure = null
        fake.revokeAfterRead = true
        assertEquals(StepsState.AuthorizationRequired, reader.read(now, seoul))
    }

    @Test fun midnightDoesNotQueryEmptyWindowOrInventZero() = runTest {
        val fake = Fake()
        val midnight = Instant.parse("2026-11-24T15:00:00Z")
        val result = StepsReader(fake).read(midnight, seoul) as StepsState.Ready
        assertNull(result.snapshot.days.first().total.count)
        assertEquals(6, fake.calls.size)
        assertTrue(fake.calls.all { it.start < it.end })
    }

    @Test(expected = CancellationException::class)
    fun cancellationPropagatesRatherThanBecomingAnError() = runTest {
        val fake = Fake().apply { failure = CancellationException() }
        StepsReader(fake).read(now, seoul)
        Unit
    }
}
