package com.shiguang.app.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

const val MINUTE_MS = 60_000L
const val HOUR_MS = 3_600_000L
const val DAY_MS = 86_400_000L

object RepeatType {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val AFTER_DONE = "AFTER_DONE"
}

object BlockRepeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKDAYS = "WEEKDAYS"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
}

object ReminderKind {
    const val TASK = "TASK"
    const val TASK_FOLLOWUP = "TASK_FOLLOWUP"
    const val BLOCK_PRE = "BLOCK_PRE"
    const val BLOCK_START = "BLOCK_START"
    const val BLOCK_END = "BLOCK_END"
    const val TIMER_END = "TIMER_END"
    const val COUNTDOWN_DAY = "COUNTDOWN_DAY"
    const val TEST = "TEST"

    val taskKinds = setOf(TASK, TASK_FOLLOWUP)
    val blockKinds = setOf(BLOCK_PRE, BLOCK_START, BLOCK_END)
}

object ReminderStatus {
    const val PENDING = "PENDING"
    const val SCHEDULED = "SCHEDULED"
    const val FIRED = "FIRED"
    const val CANCELLED = "CANCELLED"
}

object TimerMode {
    const val COUNTDOWN = "COUNTDOWN"
    const val PLAN = "PLAN"
    const val POMODORO = "POMODORO"
}

object TimerStatus {
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val AWAITING_NEXT = "AWAITING_NEXT"
    const val FINISHED = "FINISHED"
    const val STOPPED = "STOPPED"
}

object PomodoroPhase {
    const val FOCUS = "FOCUS"
    const val SHORT_BREAK = "SHORT_BREAK"
    const val LONG_BREAK = "LONG_BREAK"
}

object BlockStatus {
    const val PLANNED = "PLANNED"
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val AWAITING_CONFIRM = "AWAITING_CONFIRM"
    const val FINISHED = "FINISHED"
    const val SKIPPED = "SKIPPED"
}

object Priority {
    const val NORMAL = 0
    const val IMPORTANT = 1
    const val URGENT = 2
}

object TaskFilter {
    const val ALL = "ALL"
    const val INBOX = "INBOX"
    const val TODAY = "TODAY"
    const val FUTURE = "FUTURE"
    const val OVERDUE = "OVERDUE"
    const val COMPLETED = "COMPLETED"
    const val ARCHIVED = "ARCHIVED"
}

fun defaultZone(): ZoneId = ZoneId.systemDefault()

fun epochDayOf(epochMillis: Long, zone: ZoneId = defaultZone()): Long =
    Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toEpochDay()

fun todayEpochDay(now: Long = System.currentTimeMillis(), zone: ZoneId = defaultZone()): Long =
    epochDayOf(now, zone)

fun dayStartMillis(epochDay: Long, zone: ZoneId = defaultZone()): Long =
    LocalDate.ofEpochDay(epochDay).atStartOfDay(zone).toInstant().toEpochMilli()

fun nextDayStartMillis(epochDay: Long, zone: ZoneId = defaultZone()): Long =
    LocalDate.ofEpochDay(epochDay + 1).atStartOfDay(zone).toInstant().toEpochMilli()

fun millisAtMinute(epochDay: Long, minuteOfDay: Int, zone: ZoneId = defaultZone()): Long =
    LocalDate.ofEpochDay(epochDay).atStartOfDay(zone).plusMinutes(minuteOfDay.toLong()).toInstant().toEpochMilli()

fun minuteOfDayOf(epochMillis: Long, zone: ZoneId = defaultZone()): Int {
    val time = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime()
    return time.hour * 60 + time.minute
}

fun formatHm(epochMillis: Long, zone: ZoneId = defaultZone()): String =
    Instant.ofEpochMilli(epochMillis).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))

fun formatMinuteOfDay(minute: Int): String =
    "%02d:%02d".format(Locale.ROOT, ((minute % 1440) + 1440) % 1440 / 60, ((minute % 60) + 60) % 60)

fun formatMonthDay(epochDay: Long): String {
    val date = LocalDate.ofEpochDay(epochDay)
    return "${date.monthValue}月${date.dayOfMonth}日"
}

fun formatFullDate(epochDay: Long): String {
    val date = LocalDate.ofEpochDay(epochDay)
    return "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
}

fun weekdayShort(epochDay: Long): String = when (LocalDate.ofEpochDay(epochDay).dayOfWeek) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}

fun weekdayLong(epochDay: Long): String = when (LocalDate.ofEpochDay(epochDay).dayOfWeek) {
    DayOfWeek.MONDAY -> "星期一"
    DayOfWeek.TUESDAY -> "星期二"
    DayOfWeek.WEDNESDAY -> "星期三"
    DayOfWeek.THURSDAY -> "星期四"
    DayOfWeek.FRIDAY -> "星期五"
    DayOfWeek.SATURDAY -> "星期六"
    DayOfWeek.SUNDAY -> "星期日"
}

fun relativeDayLabel(epochDay: Long, today: Long): String? = when (epochDay) {
    today -> "今天"
    today + 1 -> "明天"
    today - 1 -> "昨天"
    else -> null
}

/** 将时间格式化为适合列表的标签，例如「今天 15:00」「明天 09:30」「12月30日 15:00」。 */
fun formatFriendlyDateTime(epochMillis: Long, today: Long = todayEpochDay()): String {
    val day = epochDayOf(epochMillis)
    val rel = relativeDayLabel(day, today)
    val base = rel ?: formatMonthDay(day)
    return "$base ${formatHm(epochMillis)}"
}

fun formatShortDateTime(epochMillis: Long): String {
    val z = Instant.ofEpochMilli(epochMillis).atZone(defaultZone())
    return "%02d-%02d %02d:%02d".format(
        Locale.ROOT, z.monthValue, z.dayOfMonth, z.hour, z.minute
    )
}

fun formatDateTimeSeconds(epochMillis: Long): String {
    val z = Instant.ofEpochMilli(epochMillis).atZone(defaultZone())
    return "%02d-%02d %02d:%02d:%02d".format(
        Locale.ROOT, z.monthValue, z.dayOfMonth, z.hour, z.minute, z.second
    )
}

fun roundUpToQuarter(epochMillis: Long, zone: ZoneId = defaultZone()): Long {
    val z = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val base = z.toLocalDate().atStartOfDay(zone)
    val minute = z.hour * 60 + z.minute + if (z.second > 0 || z.nano > 0) 1 else 0
    val rounded = ((minute + 14) / 15) * 15
    return base.plusMinutes(rounded.toLong()).toInstant().toEpochMilli()
}

fun snapToQuarterMinutes(minutes: Int): Int = ((minutes + 7) / 15) * 15

fun maskForWeekday(day: DayOfWeek): Int = 1 shl (day.value - 1) // 周一 = bit0 … 周日 = bit6
fun weekdayMaskOf(epochDay: Long): Int = maskForWeekday(LocalDate.ofEpochDay(epochDay).dayOfWeek)

fun formatDurationHms(ms: Long): String {
    val total = ((ms.coerceAtLeast(0) + 999) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return "%02d:%02d:%02d".format(Locale.ROOT, h, m, s)
}

fun formatDurationMs(ms: Long): String {
    val total = (ms.coerceAtLeast(0) + 999) / 1000
    val m = total / 60
    val s = total % 60
    return "%02d:%02d".format(Locale.ROOT, m, s)
}

fun formatDurationHuman(ms: Long): String {
    val totalMinutes = ((ms.coerceAtLeast(0) + 59_999) / 60_000)
    if (totalMinutes <= 0) return "不到 1 分钟"
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return when {
        h > 0 && m > 0 -> "${h} 小时 ${m} 分钟"
        h > 0 -> "${h} 小时"
        else -> "${m} 分钟"
    }
}

fun formatRemainingCompact(ms: Long): String {
    val totalSeconds = ((ms.coerceAtLeast(0) + 999) / 1000)
    return if (totalSeconds >= 3600) {
        "%02d:%02d:%02d".format(Locale.ROOT, totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60)
    } else {
        "%02d:%02d".format(Locale.ROOT, totalSeconds / 60, totalSeconds % 60)
    }
}

fun formatBytesNoop(): Unit = Unit
