package com.shiguang.app

import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.data.db.TimerSessionEntity
import com.shiguang.app.domain.PomodoroPhase
import com.shiguang.app.domain.Priority
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.advancePomodoro
import com.shiguang.app.domain.computeTodayProgress
import com.shiguang.app.domain.formatDurationHms
import com.shiguang.app.domain.pomodoroPendingNext
import com.shiguang.app.domain.overdueTasks
import com.shiguang.app.domain.sortTodayTasks
import com.shiguang.app.domain.timerRemainingMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class TodayLogicTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 30).toEpochDay()
    private val todayStart = LocalDate.of(2026, 12, 30).atStartOfDay(zone).toInstant().toEpochMilli()
    private val now = todayStart + 15 * 3_600_000L // 15:00

    private fun task(
        id: String,
        planned: Long? = null,
        deadline: Long? = null,
        completed: Boolean = false,
        completedAt: Long? = null,
        priority: Int = 0,
        pinned: Boolean = false,
        created: Long = 0
    ) = TaskEntity(
        id = id,
        title = id,
        priority = priority,
        pinned = pinned,
        plannedDate = planned,
        deadlineAt = deadline,
        completed = completed,
        completedAt = completedAt,
        createdAt = created,
        updatedAt = created
    )

    private fun reminder(
        id: String,
        taskId: String,
        triggerAt: Long,
        kind: String = ReminderKind.TASK,
        status: String = ReminderStatus.SCHEDULED
    ) = ReminderEntity(id = id, kind = kind, entityId = taskId, triggerAt = triggerAt, status = status)

    @Test
    fun progress_deduplicatesAndExcludesHistoricalOverdue() {
        val tasks = listOf(
            task("planned", planned = today),
            task("deadline", deadline = todayStart + 17 * 3_600_000L),
            task("reminded", planned = today - 1),
            task("done", completed = true, completedAt = todayStart + 3_600_000L),
            task("doneAgain", planned = today + 2, completed = true, completedAt = todayStart + 4 * 3_600_000L),
            task("oldOverdue", deadline = todayStart - 3_600_000L)
        )
        val reminders = listOf(
            reminder("r1", "reminded", todayStart + 9 * 3_600_000L),
            reminder("r2", "planned", todayStart + 10 * 3_600_000L),
            reminder("r3", "planned", todayStart + 11 * 3_600_000L), // 同实例多个提醒只计一次
            reminder("r4", "reminded", todayStart + 12 * 3_600_000L, status = ReminderStatus.CANCELLED)
        )
        val progress = computeTodayProgress(tasks, reminders, today, now, zone)
        assertEquals(5, progress.total) // planned, deadline, reminded, done, doneAgain
        assertEquals(2, progress.completed)
        assertFalse("oldOverdue" in progress.totalIds)
    }

    @Test
    fun overdue_requiresUncompletedDeadlineInPast() {
        val overdue = task("overdue", deadline = now - 60_000L)
        val missedReminderNoDeadline = task("noDeadline", planned = today - 1)
        val futureDeadline = task("future", deadline = now + 60_000L)
        val done = task("done", deadline = now - 60_000L, completed = true, completedAt = now - 30_000L)
        val result = overdueTasks(listOf(overdue, missedReminderNoDeadline, futureDeadline, done), now)
        assertEquals(listOf("overdue"), result.map { it.id })
    }

    @Test
    fun todaySorting_timelessPinnedFirst_thenTimed_sameTimePinnedThenUrgent() {
        val a = task("aTimed", planned = today, created = 1)
        val b = task("bPinnedTimeless", planned = today, pinned = true, priority = Priority.NORMAL, created = 2)
        val c = task("cTimedPinned", planned = today, pinned = true, priority = Priority.NORMAL, created = 3)
        val d = task("dTimedUrgent", planned = today, priority = Priority.URGENT, created = 4)
        val e = task("ePlainTimeless", planned = today, created = 5)
        val reminders = listOf(
            reminder("ra", "aTimed", now + 3_600_000L),
            reminder("rc", "cTimedPinned", now + 3_600_000L),
            reminder("rd", "dTimedUrgent", now + 3_600_000L)
        )
        val sorted = sortTodayTasks(listOf(e, a, d, b, c), reminders, now)
        assertEquals(listOf("bPinnedTimeless", "cTimedPinned", "dTimedUrgent", "aTimed", "ePlainTimeless"), sorted.map { it.id })
    }

    @Test
    fun pomodoro_fourthFocusGoesToLongBreak_thenBackToFocus() {
        val focus = 25 * 60_000L
        val short = 5 * 60_000L
        val long = 15 * 60_000L
        val first = advancePomodoro(PomodoroPhase.FOCUS, 0, focus, short, long)
        assertEquals(1, first.round)
        assertEquals(PomodoroPhase.SHORT_BREAK, first.nextPhase)
        assertEquals(short, first.nextDurationMs)
        val fourth = advancePomodoro(PomodoroPhase.FOCUS, 3, focus, short, long)
        assertEquals(4, fourth.round)
        assertEquals(PomodoroPhase.LONG_BREAK, fourth.nextPhase)
        assertEquals(long, fourth.nextDurationMs)
        val afterBreak = advancePomodoro(PomodoroPhase.LONG_BREAK, 4, focus, short, long)
        assertEquals(PomodoroPhase.FOCUS, afterBreak.nextPhase)
        assertEquals(4, afterBreak.round)
        assertEquals(focus, afterBreak.nextDurationMs)
    }

    @Test
    fun timerRemaining_usesMonotonicWithinSameBoot_andEpochAfterReboot() {
        val session = TimerSessionEntity(
            id = "s",
            mode = "COUNTDOWN",
            title = "测试",
            status = TimerStatus.RUNNING,
            durationMs = 600_000,
            remainingMs = 600_000,
            endAtEpochMs = 1_000_000_000L,
            endAtElapsedMs = 500_000L,
            startedElapsedMs = 100_000L,
            bootId = 7
        )
        // 同次开机：即使墙钟被改动，仍按单调时钟剩余 300 秒。
        assertEquals(300_000L, timerRemainingMs(session, nowEpochMs = 999_000_000L, nowElapsedMs = 200_000L, currentBootId = 7))
        // 重启后 bootId 变化：使用持久化目标时间戳，剩余 100 秒。
        assertEquals(100_000L, timerRemainingMs(session, nowEpochMs = 999_900_000L, nowElapsedMs = 10_000L, currentBootId = 8))
        assertTrue(timerRemainingMs(session.copy(status = TimerStatus.PAUSED, remainingMs = 42_000), currentBootId = 8) == 42_000L)
        assertEquals("00:45:00", formatDurationHms(45 * 60_000L))
    }

    @Test
    fun pomodoroPendingNext_doesNotDoubleCountRoundAfterAwaiting() {
        val focus = 25 * 60_000L
        val short = 5 * 60_000L
        val long = 15 * 60_000L
        // 第一轮专注结束后处于等待确认：round 已经是 1，不能再次推进成 2。
        val toShort = pomodoroPendingNext(PomodoroPhase.FOCUS, 1, focus, short, long)
        assertEquals(1, toShort.round)
        assertEquals(PomodoroPhase.SHORT_BREAK, toShort.nextPhase)
        assertEquals(short, toShort.nextDurationMs)
        // 第四轮专注后应进入长休并保持 round=4。
        val toLong = pomodoroPendingNext(PomodoroPhase.FOCUS, 4, focus, short, long)
        assertEquals(4, toLong.round)
        assertEquals(PomodoroPhase.LONG_BREAK, toLong.nextPhase)
        assertEquals(long, toLong.nextDurationMs)
        // 短休结束后回到同一轮的专注。
        val backToFocus = pomodoroPendingNext(PomodoroPhase.SHORT_BREAK, 1, focus, short, long)
        assertEquals(1, backToFocus.round)
        assertEquals(PomodoroPhase.FOCUS, backToFocus.nextPhase)
        assertEquals(focus, backToFocus.nextDurationMs)
    }
}
