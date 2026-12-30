package com.shiguang.app

import com.shiguang.app.domain.BlockRepeat
import com.shiguang.app.domain.RepeatRule
import com.shiguang.app.domain.RepeatType
import com.shiguang.app.domain.blockRepeatOccurrenceDays
import com.shiguang.app.domain.nextCountdownTarget
import com.shiguang.app.domain.nextRepeatDate
import com.shiguang.app.domain.previewTaskRepeatDates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RecurrenceTest {

    private fun d(y: Int, m: Int, day: Int): Long = LocalDate.of(y, m, day).toEpochDay()

    @Test
    fun daily_fixedRule_advancesAfterCompletionAndSkipsPastDays() {
        val rule = RepeatRule(type = RepeatType.DAILY)
        // 2026-12-29 的实例在 12-30 才完成，下一次必须跳到 12-31，而不是生成过期副本。
        assertEquals(d(2026, 12, 31), nextRepeatDate(rule, d(2026, 12, 29), d(2026, 12, 30)))
    }

    @Test
    fun weekly_selectedWeekdays_onlyReturnsSelectedFutureDay() {
        // bit0=周一(1)、bit2=周三(4)、bit4=周五(16)；2026-12-30 是周三。
        val rule = RepeatRule(type = RepeatType.WEEKLY, daysMask = 1 or 4 or 16)
        val next = nextRepeatDate(rule, d(2026, 12, 30), d(2026, 12, 30))
        assertEquals(d(2027, 1, 1), next) // 周五
        assertEquals(5, LocalDate.ofEpochDay(next!!).dayOfWeek.value)
    }

    @Test
    fun monthly_missingDay_isSkipped() {
        val rule = RepeatRule(type = RepeatType.MONTHLY, monthDay = 31)
        // 2026 年 2 月没有 31 日，应落到 3 月 31 日。
        assertEquals(d(2026, 3, 31), nextRepeatDate(rule, d(2026, 1, 31), d(2026, 1, 31)))
    }

    @Test
    fun afterDone_waitsConfiguredDaysFromCompletion() {
        val rule = RepeatRule(type = RepeatType.AFTER_DONE, afterDays = 3)
        assertEquals(d(2027, 1, 2), nextRepeatDate(rule, d(2026, 12, 30), d(2026, 12, 30)))
    }

    @Test
    fun none_neverCreatesNextOccurrence() {
        assertNull(nextRepeatDate(RepeatRule(type = RepeatType.NONE), d(2026, 12, 30), d(2026, 12, 30)))
    }

    @Test
    fun preview_givesThreeFutureDates() {
        val preview = previewTaskRepeatDates(
            RepeatRule(type = RepeatType.DAILY),
            anchorEpochDay = d(2026, 12, 30),
            today = d(2026, 12, 30),
            count = 3
        )
        assertEquals(listOf(d(2026, 12, 31), d(2027, 1, 1), d(2027, 1, 2)), preview)
    }

    @Test
    fun blockWeekdays_excludesWeekend_butDailyDoesNot() {
        // 2027-01-01 周五起 7 个自然日（horizonDays=6）：周五、周一、周二、周三、周四。
        val weekdays = blockRepeatOccurrenceDays(BlockRepeat.WEEKDAYS, 0, d(2027, 1, 1), horizonDays = 6)
        assertEquals(listOf(d(2027, 1, 1), d(2027, 1, 4), d(2027, 1, 5), d(2027, 1, 6), d(2027, 1, 7)), weekdays)
        val daily = blockRepeatOccurrenceDays(BlockRepeat.DAILY, 0, d(2027, 1, 1), horizonDays = 3)
        assertEquals(4, daily.size)
    }

    @Test
    fun countdownYearly_movesToNextCycle() {
        assertEquals(d(2027, 1, 1), nextCountdownTarget(d(2027, 1, 1), yearly = true, today = d(2026, 12, 30)))
        assertEquals(d(2028, 1, 1), nextCountdownTarget(d(2027, 1, 1), yearly = true, today = d(2027, 1, 2)))
        assertEquals(d(2027, 1, 1), nextCountdownTarget(d(2027, 1, 1), yearly = false, today = d(2028, 5, 1)))
    }

    @Test
    fun countdownLeapDay_fallsBackToFeb28InCommonYears() {
        assertEquals(d(2027, 2, 28), nextCountdownTarget(d(2024, 2, 29), yearly = true, today = d(2026, 3, 1)))
        assertEquals(d(2028, 2, 29), nextCountdownTarget(d(2024, 2, 29), yearly = true, today = d(2027, 3, 1)))
    }
}
