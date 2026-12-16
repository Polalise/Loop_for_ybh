/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Intent
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.isSelected
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.startsWith
import org.isoron.platform.time.DateUtils
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.ReportActivity
import org.isoron.uhabits.activities.today.TodayActivity
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.meals.MealActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale
import java.util.SimpleTimeZone
import java.util.TimeZone

class ReportDatePickerTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val preferences = context.component.preferences
    private val utcYesterday = java.time.LocalDate.now(ZoneOffset.UTC).minusDays(1)
    private val monthDay = if (utcYesterday.dayOfMonth < 13) {
        utcYesterday.minusMonths(1).withDayOfMonth(23)
    } else {
        utcYesterday.withDayOfMonth(utcYesterday.dayOfMonth.coerceAtMost(23))
    }
    private val afterDelay = LocalDate(monthDay.year, monthDay.monthValue, monthDay.dayOfMonth)
    private val beforeDelay = afterDelay.minus(1)
    private val rangeSuffix = ", 날짜를 선택해 기간 이동"
    private val pickerDate = onView(withText(R.string.loop_a_popup_date))
    private var originalToday: LocalDate? = null
    private var originalZone: TimeZone? = null
    private var originalDelayEnabled = false

    @Before fun setUp() {
        require(context.packageName.endsWith(".quality") && Build.FINGERPRINT.contains("generic"))
        originalToday = getToday()
        originalZone = TimeZone.getDefault()
        originalDelayEnabled = preferences.isMidnightDelayEnabled
        setMidnightDelay(true)
        setDelayBoundary(minutesAfter = -5)
    }

    @After fun tearDown() {
        if (originalToday != null) {
            TimeZone.setDefault(originalZone)
            setMidnightDelay(originalDelayEnabled)
            setToday(checkNotNull(originalToday))
        }
    }

    @Test fun firstGridRejectsFutureTapsAndWeeklySelectionMovesBetweenPeriods() {
        val past = beforeDelay.minus(8)
        val thisWeek = weekOf(beforeDelay)
        val lastWeek = weekOf(past)
        val fixture = context.component.modelFactory.buildHabit().apply { name = "검증용 리포트 날짜" }
        val habitList = context.component.habitList
        habitList.add(fixture)
        val entry = Entry(past, Entry.YES_MANUAL, "합성 기록")
        try {
            fixture.originalEntries.add(entry)
            fixture.recompute()
            launchReport().use {
                assertRange(thisWeek)
                openPicker()
                day(beforeDelay).check(matches(allOf(isEnabled(), isSelected())))
                val endOfMonth = LocalDate(afterDelay.year, afterDelay.month, afterDelay.monthLength)
                day(endOfMonth).check(matches(not(isEnabled())))
                tapDisabledDay(afterDelay)
                pickerDate.check(matches(isDisplayed()))
                day(beforeDelay).check(matches(isSelected()))
                day(past).perform(click()).check(matches(isSelected()))
                selectDate()
                assertRange(lastWeek)

                openPicker()
                day(past).check(matches(isSelected()))
                day(beforeDelay).perform(click())
                selectDate()
                assertRange(thisWeek)
            }
            assertEquals(entry, fixture.originalEntries.get(entry.date))
        } finally {
            habitList.remove(fixture)
        }
    }

    @Test fun monthlySelectionCommitsPastMonthAndBackCancelsDraft() {
        val first = LocalDate(beforeDelay.year, beforeDelay.month, 1)
        val lastDayOfPrevious = first.minus(1)
        launchReport().use {
            assertRange(weekOf(beforeDelay))
            onView(withText("월간")).perform(click())
            val thisMonth = rangeLabel(first, first.plus(first.monthLength - 1))
            val lastMonth = rangeLabel(lastDayOfPrevious.minus(lastDayOfPrevious.day - 1), lastDayOfPrevious)
            assertRange(thisMonth)
            openPicker()
            tapDisabledDay(afterDelay)
            onView(withContentDescription(R.string.loop_a_popup_previous_month)).perform(click())
            day(lastDayOfPrevious).perform(click())
            pressBack()
            assertRange(thisMonth)

            openPicker()
            day(beforeDelay).check(matches(isSelected()))
            onView(withContentDescription(R.string.loop_a_popup_previous_month)).perform(click())
            day(lastDayOfPrevious).perform(click())
            selectDate()
            assertRange(lastMonth)

            openPicker()
            onView(withContentDescription(R.string.loop_a_popup_next_month)).perform(click())
            day(beforeDelay).perform(click())
            selectDate()
            assertRange(thisMonth)
        }
    }

    @Test fun dateBecomesSelectableAndStaysSelectedAfterMidnightDelay() {
        setDelayBoundary(minutesAfter = 5)
        launchReport().use {
            assertRange(weekOf(beforeDelay))
            openPicker()
            day(beforeDelay).check(matches(allOf(isEnabled(), isSelected())))
            day(afterDelay).perform(click())
            tapDisabledDay(afterDelay.plus(1))
            day(afterDelay).check(matches(isSelected()))
            selectDate()

            openPicker()
            day(afterDelay).check(matches(allOf(isEnabled(), isSelected())))
            day(afterDelay.plus(1)).check(matches(not(isEnabled())))
        }
    }

    @Test fun todayAndMealPickersStillAcceptFutureDates() {
        val firstRun = preferences.isFirstRun
        try {
            preferences.isFirstRun = false
            ActivityScenario.launch(TodayActivity::class.java).use {
                onView(withContentDescription("날짜 선택")).perform(click())
                day(afterDelay).perform(click())
                selectDate()
                assertTrue(device.wait(Until.hasObject(By.text("예정된 날짜 · 기록은 당일부터")), 5000))
            }
        } finally {
            preferences.isFirstRun = firstRun
        }
        val meal = Intent(context, MealActivity::class.java).putExtra("date", isoDate(beforeDelay))
        ActivityScenario.launch<MealActivity>(meal).use {
            onView(withContentDescription("식사 날짜 선택, ${isoDate(beforeDelay)}")).perform(click())
            day(afterDelay).perform(click())
            selectDate()
            onView(withContentDescription("식사 날짜 선택, ${isoDate(afterDelay)}")).check(matches(isDisplayed()))
        }
    }

    private fun setDelayBoundary(minutesAfter: Long) {
        // Move the test process's local date while leaving the emulator clock alone.
        val delay = preferences.midnightDelayHours * DateUtils.HOUR_LENGTH
        val localTime = afterDelay.unixTime + delay + minutesAfter * DateUtils.MINUTE_LENGTH
        val offset = Math.toIntExact(localTime - System.currentTimeMillis())
        TimeZone.setDefault(SimpleTimeZone(offset, "ReportDatePickerTest"))
    }

    private fun setMidnightDelay(enabled: Boolean) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            preferences.isMidnightDelayEnabled = enabled
        }
    }

    private fun launchReport() = ActivityScenario.launch<ReportActivity>(
        Intent(context, ReportActivity::class.java).putExtra("day", beforeDelay.daysSince2000)
    )

    private fun openPicker() =
        onView(withContentDescription(endsWith(rangeSuffix))).perform(click())

    private fun isoDate(date: LocalDate) =
        String.format(Locale.ROOT, "%04d-%02d-%02d", date.year, date.month, date.day)

    private fun day(date: LocalDate) =
        onView(withContentDescription(startsWith("${isoDate(date)} ")))

    private fun tapDisabledDay(date: LocalDate) {
        day(date).check(matches(allOf(isDisplayed(), not(isEnabled()), not(isSelected()))))
        val bounds = device.findObject(By.descStartsWith("${isoDate(date)} ")).visibleBounds
        assertTrue(device.click(bounds.centerX(), bounds.centerY()))
        day(date).check(matches(allOf(not(isEnabled()), not(isSelected()))))
    }

    private fun selectDate() = onView(withText(R.string.loop_a_popup_select)).perform(click())

    private fun weekOf(day: LocalDate): String {
        val start = day.startOfWeek(DayOfWeek.MONDAY)
        return rangeLabel(start, start.plus(6))
    }

    private fun rangeLabel(start: LocalDate, end: LocalDate): String {
        val endYear = if (start.year == end.year) "" else "${end.year}."
        return "${start.year}.${start.month}.${start.day} – $endYear${end.month}.${end.day}"
    }

    private fun assertRange(range: String) {
        assertTrue(device.wait(Until.hasObject(By.desc(range + rangeSuffix)), 5000))
        onView(withText(range)).check(matches(isDisplayed()))
    }
}
