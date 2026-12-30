package com.shiguang.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.max

/** 与具体存储解耦的重复规则。 */
data class RepeatRule(
    val type: String = RepeatType.NONE,
    val daysMask: Int = 0,
    val afterDays: Int = 1,
    val monthDay: Int = 0
)

private fun normalizedMask(rule: RepeatRule, anchor: LocalDate): Int {
    if (rule.daysMask and 0x7F != 0) return rule.daysMask and 0x7F
    return maskForWeekday(anchor.dayOfWeek)
}

/**
 * 计算某个待办实例完成（或跳过）后，下一次实例的计划日。
 *
 * - 固定周期按日历推进，并跳到完成日之后的下一次，避免生成已经过期的实例。
 * - 每月不存在的日期（例如 31 日遇到 2 月）默认跳过。
 * - AFTER_DONE 从完成当天起算 N 天。
 */
fun nextRepeatDate(
    rule: RepeatRule,
    anchorEpochDay: Long?,
    completionEpochDay: Long
): Long? {
    when (rule.type) {
        RepeatType.NONE -> return null
        RepeatType.AFTER_DONE -> return completionEpochDay + max(1, rule.afterDays).toLong()
        RepeatType.DAILY -> {
            val base = max(anchorEpochDay ?: completionEpochDay, completionEpochDay)
            return base + 1
        }
        RepeatType.WEEKLY -> {
            val anchor = LocalDate.ofEpochDay(anchorEpochDay ?: completionEpochDay)
            val mask = normalizedMask(rule, anchor)
            val firstCandidate = LocalDate.ofEpochDay(max(anchorEpochDay ?: completionEpochDay, completionEpochDay) + 1)
            for (i in 0L..370L) {
                val d = firstCandidate.plusDays(i)
                if ((mask and maskForWeekday(d.dayOfWeek)) != 0) return d.toEpochDay()
            }
            return null
        }
        RepeatType.MONTHLY -> {
            val anchor = LocalDate.ofEpochDay(anchorEpochDay ?: completionEpochDay)
            val day = if (rule.monthDay in 1..31) rule.monthDay else anchor.dayOfMonth
            var ym = YearMonth.from(anchor).plusMonths(1)
            val minDay = LocalDate.ofEpochDay(max(anchorEpochDay ?: completionEpochDay, completionEpochDay))
            for (i in 0 until 48) {
                if (day <= ym.lengthOfMonth()) {
                    val candidate = LocalDate.of(ym.year, ym.monthValue, day)
                    if (candidate.toEpochDay() > completionEpochDay) return candidate.toEpochDay()
                }
                ym = ym.plusMonths(1)
            }
            return null
        }
        else -> return null
    }
}

/** 预览从 [fromEpochDay] 开始按固定周期规则得到的未来 [count] 次日期。 */
fun previewRepeatDates(
    rule: RepeatRule,
    anchorEpochDay: Long?,
    fromEpochDay: Long,
    count: Int = 3
): List<Long> {
    if (count <= 0 || rule.type == RepeatType.NONE) return emptyList()
    if (rule.type == RepeatType.AFTER_DONE) {
        val base = fromEpochDay
        return (1..count).map { base + max(1, rule.afterDays).toLong() * it }
    }
    val result = mutableListOf<Long>()
    var cursorDay = fromEpochDay - 1
    var anchor = anchorEpochDay ?: fromEpochDay
    repeat(count) {
        val next = nextRepeatDate(rule, anchor, cursorDay) ?: return result
        result.add(next)
        cursorDay = next
        anchor = next
    }
    return result
}

/** 预览待办未来 [count] 次重复日期（相对今天）。 */
fun previewTaskRepeatDates(
    rule: RepeatRule,
    anchorEpochDay: Long?,
    today: Long,
    count: Int = 3
): List<Long> {
    return previewRepeatDates(rule, anchorEpochDay, today, count)
}

/** 规划重复类型 → 未来日期列表（最多生成 [horizonDays] 天内的实例）。 */
fun blockRepeatOccurrenceDays(
    type: String,
    daysMask: Int,
    firstEpochDay: Long,
    horizonDays: Int = 30
): List<Long> {
    if (type == BlockRepeat.NONE) return listOf(firstEpochDay)
    val firstDate = LocalDate.ofEpochDay(firstEpochDay)
    val mask = if (daysMask and 0x7F != 0) daysMask and 0x7F else 31
    val result = mutableListOf<Long>()
    for (i in 0..horizonDays) {
        val d = firstDate.plusDays(i.toLong())
        val matches = when (type) {
            BlockRepeat.DAILY -> true
            BlockRepeat.WEEKDAYS -> d.dayOfWeek.value <= 5
            BlockRepeat.WEEKLY -> (mask and maskForWeekday(d.dayOfWeek)) != 0
            BlockRepeat.MONTHLY -> d.dayOfMonth == firstDate.dayOfMonth
            else -> false
        }
        if (matches) result.add(d.toEpochDay())
    }
    return result.distinct()
}

/** 倒数日按自然日计算下一次目标日期；每年重复时自动进入下一周期。 */
fun nextCountdownTarget(targetEpochDay: Long, yearly: Boolean, today: Long): Long {
    if (!yearly) return targetEpochDay
    val target = LocalDate.ofEpochDay(targetEpochDay)
    val now = LocalDate.ofEpochDay(today)
    fun anniversary(year: Int): LocalDate {
        // 2 月 29 日：平年落到 2 月 28 日，保证每年都有可用的纪念日。
        return if (target.monthValue == 2 && target.dayOfMonth == 29 && !java.time.Year.isLeap(year.toLong())) {
            LocalDate.of(year, 2, 28)
        } else {
            LocalDate.of(year, target.monthValue, target.dayOfMonth)
        }
    }
    var candidate = anniversary(now.year)
    if (candidate.isBefore(now)) candidate = anniversary(now.year + 1)
    return candidate.toEpochDay()
}

fun weekdayMaskContains(mask: Int, day: DayOfWeek): Boolean = (mask and maskForWeekday(day)) != 0
