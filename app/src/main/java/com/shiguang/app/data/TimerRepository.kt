package com.shiguang.app.data

import androidx.room.withTransaction
import com.shiguang.app.data.db.CountdownDayEntity
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TimerSessionEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.MINUTE_MS
import com.shiguang.app.domain.PomodoroAdvance
import com.shiguang.app.domain.PomodoroPhase
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.advancePomodoro
import com.shiguang.app.domain.dayStartMillis
import com.shiguang.app.domain.millisAtMinute
import com.shiguang.app.domain.nextCountdownTarget
import com.shiguang.app.domain.phaseLabel
import com.shiguang.app.domain.pomodoroPendingNext
import com.shiguang.app.domain.timerRemainingMs
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.reminder.NotifyOutcome
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.Year
import kotlin.math.max

class TimerRepository(private val core: RepoCore) {
    private val dao get() = core.dao
    private val db get() = core.db

    private suspend fun uniqueUpdated(previous: Long): Long = max(core.now(), previous + 1)

    private suspend fun privacy(): Boolean = core.settings.flow.first().lockScreenPrivate

    private suspend fun cancelTimerRemindersInTx(sessionId: String, reason: String, cancelNotifications: Boolean = false) {
        val reminders = dao.getRemindersForEntity(sessionId)
        for (rem in reminders) {
            if (rem.kind != ReminderKind.TIMER_END) continue
            if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                core.cancelReminder(rem, reason, cancelNotifications)
            } else if (cancelNotifications) {
                core.notifier.cancelReminderNotification(rem.id)
            }
        }
    }

    private suspend fun createTimerEndReminderInTx(sessionId: String, triggerAt: Long, now: Long): ReminderEntity {
        val reminder = ReminderEntity(
            id = core.newId(),
            kind = ReminderKind.TIMER_END,
            entityId = sessionId,
            triggerAt = triggerAt,
            originalTriggerAt = triggerAt,
            status = ReminderStatus.PENDING,
            label = "计时结束",
            createdAt = now,
            updatedAt = now
        )
        dao.upsertReminder(reminder)
        return reminder
    }

    private fun liveRemaining(session: TimerSessionEntity, now: Long = core.now(), elapsed: Long = core.elapsedNow(), bootId: Int = core.bootCount()): Long =
        timerRemainingMs(session, now, elapsed, bootId)

    // ---------------- 普通倒计时 ----------------

    suspend fun startCountdown(
        title: String,
        durationMs: Long,
        linkedTaskId: String? = null
    ): TimerStartResult {
        val trimmed = title.trim().ifBlank { "倒计时" }
        if (durationMs <= 0) return TimerStartResult(false, error = "时长必须大于零")
        val now = core.now()
        val elapsed = core.elapsedNow()
        val session = TimerSessionEntity(
            id = core.newId(),
            mode = TimerMode.COUNTDOWN,
            title = trimmed,
            linkedTaskId = linkedTaskId,
            status = TimerStatus.RUNNING,
            durationMs = durationMs,
            remainingMs = durationMs,
            endAtEpochMs = now + durationMs,
            endAtElapsedMs = elapsed + durationMs,
            startedElapsedMs = elapsed,
            bootId = core.bootCount(),
            createdAt = now,
            updatedAt = now
        )
        var reminder: ReminderEntity? = null
        db.withTransaction {
            dao.upsertTimerSession(session)
            reminder = createTimerEndReminderInTx(session.id, session.endAtEpochMs!!, now)
            core.logExecution("TIMER", session.id, session.title, "START", now, plannedMs = durationMs, detail = "开始普通倒计时")
        }
        reminder?.let { core.registerReminder(it) }
        core.notifier.notifyOngoingTimer(session, session.endAtEpochMs!!, privacy())
        return TimerStartResult(true, session.id)
    }

    suspend fun repeatCountdown(oldSessionId: String): TimerStartResult {
        val old = dao.getTimerSession(oldSessionId) ?: return TimerStartResult(false, error = "找不到原计时")
        if (old.mode != TimerMode.COUNTDOWN) return TimerStartResult(false, error = "只有普通倒计时可以再来一次")
        return startCountdown(old.title, old.durationMs, old.linkedTaskId)
    }

    /**
     * 暂停/继续普通倒计时或番茄钟。传入 [expectedUpdatedAt] 时校验通知动作是否来自当前版本。
     */
    suspend fun toggleTimerPause(sessionId: String, expectedUpdatedAt: Long? = null): Boolean {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val boot = core.bootCount()
        var changed = false
        var newReminder: ReminderEntity? = null
        var updatedSession: TimerSessionEntity? = null
        db.withTransaction {
            val session = dao.getTimerSession(sessionId) ?: return@withTransaction
            if (expectedUpdatedAt != null && session.updatedAt != expectedUpdatedAt) return@withTransaction
            if (session.mode == TimerMode.PLAN) return@withTransaction
            val updatedAt = uniqueUpdated(session.updatedAt)
            when (session.status) {
                TimerStatus.RUNNING -> {
                    val remaining = liveRemaining(session, now, elapsed, boot)
                    cancelTimerRemindersInTx(sessionId, "PAUSE")
                    val paused = session.copy(
                        status = TimerStatus.PAUSED,
                        remainingMs = remaining,
                        updatedAt = updatedAt
                    )
                    dao.upsertTimerSession(paused)
                    core.logExecution("TIMER", sessionId, session.title, "PAUSE", now, plannedMs = session.durationMs, actualMs = session.durationMs - remaining, detail = "暂停并冻结余量")
                    updatedSession = paused
                    changed = true
                }
                TimerStatus.PAUSED -> {
                    val remaining = session.remainingMs
                    if (remaining <= 0) return@withTransaction
                    val resumed = session.copy(
                        status = TimerStatus.RUNNING,
                        remainingMs = remaining,
                        endAtEpochMs = now + remaining,
                        endAtElapsedMs = elapsed + remaining,
                        startedElapsedMs = elapsed,
                        bootId = boot,
                        updatedAt = updatedAt
                    )
                    dao.upsertTimerSession(resumed)
                    newReminder = createTimerEndReminderInTx(sessionId, now + remaining, now)
                    core.logExecution("TIMER", sessionId, session.title, "RESUME", now, plannedMs = session.durationMs, actualMs = session.durationMs - remaining, detail = "继续计时并重新排期")
                    updatedSession = resumed
                    changed = true
                }
            }
        }
        val reminder = newReminder
        val session = updatedSession
        if (changed && session != null) {
            if (session.status == TimerStatus.RUNNING && reminder != null) {
                core.registerReminder(reminder)
                core.notifier.notifyOngoingTimer(session, session.endAtEpochMs ?: now, privacy())
            } else {
                core.notifier.cancelOngoingNotification(sessionId)
            }
        }
        return changed
    }

    suspend fun stopTimer(sessionId: String): Boolean {
        val now = core.now()
        var changed = false
        db.withTransaction {
            val session = dao.getTimerSession(sessionId) ?: return@withTransaction
            if (session.mode == TimerMode.PLAN) return@withTransaction
            if (session.status == TimerStatus.FINISHED || session.status == TimerStatus.STOPPED) return@withTransaction
            val remaining = liveRemaining(session, now)
            cancelTimerRemindersInTx(sessionId, "STOP", cancelNotifications = true)
            dao.upsertTimerSession(
                session.copy(
                    status = TimerStatus.STOPPED,
                    remainingMs = 0,
                    updatedAt = uniqueUpdated(session.updatedAt),
                    finishedAt = now
                )
            )
            core.notifier.cancelOngoingNotification(sessionId)
            core.logExecution(
                "TIMER", sessionId, session.title, "STOP", now,
                plannedMs = session.durationMs,
                actualMs = (session.durationMs - remaining).coerceAtLeast(0),
                detail = if (session.mode == TimerMode.POMODORO) "停止番茄钟并取消后续阶段" else "停止倒计时并取消结束提醒"
            )
            changed = true
        }
        return changed
    }

    suspend fun resetCountdown(sessionId: String): Boolean {
        val now = core.now()
        val elapsed = core.elapsedNow()
        var newReminder: ReminderEntity? = null
        var updated: TimerSessionEntity? = null
        db.withTransaction {
            val session = dao.getTimerSession(sessionId) ?: return@withTransaction
            if (session.mode != TimerMode.COUNTDOWN) return@withTransaction
            if (session.status == TimerStatus.FINISHED || session.status == TimerStatus.STOPPED) return@withTransaction
            cancelTimerRemindersInTx(sessionId, "RESET", cancelNotifications = true)
            val reset = session.copy(
                status = TimerStatus.RUNNING,
                remainingMs = session.durationMs,
                endAtEpochMs = now + session.durationMs,
                endAtElapsedMs = elapsed + session.durationMs,
                startedElapsedMs = elapsed,
                bootId = core.bootCount(),
                updatedAt = uniqueUpdated(session.updatedAt),
                finishedAt = null
            )
            dao.upsertTimerSession(reset)
            newReminder = createTimerEndReminderInTx(sessionId, now + session.durationMs, now)
            updated = reset
            core.logExecution("TIMER", sessionId, session.title, "RESET", now, plannedMs = session.durationMs, detail = "重置倒计时到初始时长")
        }
        val reminder = newReminder
        val session = updated
        if (session != null && reminder != null) {
            core.registerReminder(reminder)
            core.notifier.notifyOngoingTimer(session, session.endAtEpochMs!!, privacy())
            return true
        }
        return false
    }

    suspend fun extendCountdown(sessionId: String, minutes: Int = 5): Boolean {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val add = minutes.coerceAtLeast(1) * MINUTE_MS
        var newReminder: ReminderEntity? = null
        var updated: TimerSessionEntity? = null
        db.withTransaction {
            val session = dao.getTimerSession(sessionId) ?: return@withTransaction
            if (session.mode != TimerMode.COUNTDOWN) return@withTransaction
            if (session.status != TimerStatus.RUNNING && session.status != TimerStatus.PAUSED) return@withTransaction
            val updatedAt = uniqueUpdated(session.updatedAt)
            val extended = if (session.status == TimerStatus.RUNNING) {
                val remaining = liveRemaining(session, now, elapsed) + add
                val end = now + remaining
                cancelTimerRemindersInTx(sessionId, "RESCHEDULE")
                newReminder = createTimerEndReminderInTx(sessionId, end, now)
                session.copy(
                    status = TimerStatus.RUNNING,
                    durationMs = session.durationMs + add,
                    remainingMs = remaining,
                    endAtEpochMs = end,
                    endAtElapsedMs = elapsed + remaining,
                    startedElapsedMs = elapsed,
                    bootId = core.bootCount(),
                    updatedAt = updatedAt
                )
            } else {
                session.copy(
                    durationMs = session.durationMs + add,
                    remainingMs = session.remainingMs + add,
                    updatedAt = updatedAt
                )
            }
            dao.upsertTimerSession(extended)
            updated = extended
            core.logExecution("TIMER", sessionId, session.title, "EXTEND", now, plannedMs = extended.durationMs, detail = "延长 $minutes 分钟")
        }
        val reminder = newReminder
        val session = updated
        if (session != null && reminder != null) {
            core.registerReminder(reminder)
            core.notifier.notifyOngoingTimer(session, session.endAtEpochMs ?: now, privacy())
        }
        return session != null
    }

    // ---------------- 番茄钟 ----------------

    suspend fun startPomodoro(autoContinue: Boolean): TimerStartResult {
        val latest = dao.getLatestPomodoro()
        if (latest != null && latest.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED, TimerStatus.AWAITING_NEXT)) {
            return TimerStartResult(false, error = "已有一个进行中的番茄钟")
        }
        val settings = core.settings.flow.first()
        val duration = settings.focusMinutes * MINUTE_MS
        val now = core.now()
        val elapsed = core.elapsedNow()
        val session = TimerSessionEntity(
            id = core.newId(),
            mode = TimerMode.POMODORO,
            title = "番茄专注",
            status = TimerStatus.RUNNING,
            durationMs = duration,
            remainingMs = duration,
            endAtEpochMs = now + duration,
            endAtElapsedMs = elapsed + duration,
            startedElapsedMs = elapsed,
            bootId = core.bootCount(),
            phase = PomodoroPhase.FOCUS,
            round = 0,
            autoContinue = autoContinue,
            createdAt = now,
            updatedAt = now
        )
        var reminder: ReminderEntity? = null
        db.withTransaction {
            dao.upsertTimerSession(session)
            reminder = createTimerEndReminderInTx(session.id, now + duration, now)
            core.logExecution("TIMER", session.id, session.title, "START_POMODORO", now, plannedMs = duration, detail = "开始第 1 轮专注；每 4 轮长休；自动继续=${if (autoContinue) "开" else "关"}")
        }
        reminder?.let { core.registerReminder(it) }
        core.notifier.notifyOngoingTimer(session, session.endAtEpochMs!!, privacy())
        return TimerStartResult(true, session.id)
    }

    suspend fun setPomodoroAutoContinue(sessionId: String?, enabled: Boolean): Boolean {
        core.settings.setAutoContinuePomodoro(enabled)
        if (sessionId == null) return true
        var updated: TimerSessionEntity? = null
        db.withTransaction {
            val session = dao.getTimerSession(sessionId) ?: return@withTransaction
            if (session.mode != TimerMode.POMODORO) return@withTransaction
            if (session.status !in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED, TimerStatus.AWAITING_NEXT)) return@withTransaction
            val next = session.copy(autoContinue = enabled, updatedAt = uniqueUpdated(session.updatedAt))
            dao.upsertTimerSession(next)
            updated = next
        }
        updated?.takeIf { it.status == TimerStatus.RUNNING }?.let {
            core.notifier.notifyOngoingTimer(it, it.endAtEpochMs ?: core.now(), privacy())
        }
        return true
    }

    /**
     * 手动开启下一阶段；自动继续时由 [handleTimerEnd] 内部调用同一套阶段推进逻辑。
     * 返回 false 表示已不是 AWAITING_NEXT（例如重复点击），不会重复切换。
     */
    suspend fun startNextPomodoroPhase(sessionId: String, expectedUpdatedAt: Long? = null): Boolean {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val settings = core.settings.flow.first()
        var updated: TimerSessionEntity? = null
        var reminder: ReminderEntity? = null
        db.withTransaction {
            val session = dao.getTimerSession(sessionId) ?: return@withTransaction
            if (session.mode != TimerMode.POMODORO) return@withTransaction
            if (expectedUpdatedAt != null && session.updatedAt != expectedUpdatedAt) return@withTransaction
            if (session.status != TimerStatus.AWAITING_NEXT) return@withTransaction
            val advance = pomodoroPendingNext(
                session.phase, session.round,
                settings.focusMinutes * MINUTE_MS,
                settings.shortBreakMinutes * MINUTE_MS,
                settings.longBreakMinutes * MINUTE_MS
            )
            val started = session.copy(
                phase = advance.nextPhase,
                round = advance.round,
                status = TimerStatus.RUNNING,
                durationMs = advance.nextDurationMs,
                remainingMs = advance.nextDurationMs,
                endAtEpochMs = now + advance.nextDurationMs,
                endAtElapsedMs = elapsed + advance.nextDurationMs,
                startedElapsedMs = elapsed,
                bootId = core.bootCount(),
                updatedAt = uniqueUpdated(session.updatedAt),
                finishedAt = null
            )
            dao.upsertTimerSession(started)
            reminder = createTimerEndReminderInTx(sessionId, started.endAtEpochMs!!, now)
            updated = started
            core.logExecution("TIMER", sessionId, session.title, "POMODORO_NEXT", now, plannedMs = advance.nextDurationMs, detail = "进入${phaseLabel(advance.nextPhase)}阶段")
        }
        val started = updated
        val rem = reminder
        if (started != null && rem != null) {
            core.registerReminder(rem)
            core.notifier.notifyOngoingTimer(started, started.endAtEpochMs!!, privacy())
            return true
        }
        return false
    }

    suspend fun updatePomodoroDurations(focus: Int, shortBreak: Int, longBreak: Int) {
        core.settings.setPomodoroDurations(focus, shortBreak, longBreak)
    }

    suspend fun removeSession(sessionId: String): Boolean {
        val session = dao.getTimerSession(sessionId) ?: return false
        if (session.status != TimerStatus.FINISHED && session.status != TimerStatus.STOPPED) return false
        core.notifier.cancelOngoingNotification(sessionId)
        core.notifier.cancelReminderNotification(sessionId)
        // 保留日志与提醒历史记录，仅从计时列表移除终态表盘。
        val reminders = dao.getRemindersForEntity(sessionId)
        for (rem in reminders) {
            if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                core.scheduler.cancel(rem)
            }
            core.notifier.cancelReminderNotification(rem.id)
            if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                dao.upsertReminder(rem.copy(status = ReminderStatus.CANCELLED, cancelReason = "REMOVE_RECORD", version = rem.version + 1, updatedAt = core.now()))
            }
        }
        dao.deleteTimerSession(sessionId)
        return true
    }

    /**
     * 处理 TIMER_END 事件（提醒本身已由通知引擎校验并标记为 FIRED）。
     * 规划计时共用 BLOCK_END 事件，不会进入这里重复通知。
     */
    suspend fun handleTimerEnd(reminder: ReminderEntity, now: Long, privacy: Boolean): NotifyOutcome {
        val session = dao.getTimerSession(reminder.entityId)
            ?: return NotifyOutcome("session_missing", "", 0)
        if (session.mode == TimerMode.POMODORO) return handlePomodoroPhaseEnd(reminder, session, now, privacy)
        if (session.mode != TimerMode.COUNTDOWN) return NotifyOutcome("unsupported_mode", "", 0)
        if (session.status != TimerStatus.RUNNING) return NotifyOutcome("stale_timer", "", 0)
        val finished = session.copy(
            status = TimerStatus.FINISHED,
            remainingMs = 0,
            updatedAt = uniqueUpdated(session.updatedAt),
            finishedAt = now
        )
        dao.upsertTimerSession(finished)
        core.notifier.cancelOngoingNotification(session.id)
        core.logExecution("TIMER", session.id, session.title, "FINISH", now, plannedMs = session.durationMs, actualMs = session.durationMs, detail = "倒计时归零，不自动完成关联待办")
        return core.notifier.notifyCountdownEnd(reminder, finished, privacy)
    }

    private suspend fun handlePomodoroPhaseEnd(
        reminder: ReminderEntity,
        session: TimerSessionEntity,
        now: Long,
        privacy: Boolean
    ): NotifyOutcome {
        if (session.status != TimerStatus.RUNNING) return NotifyOutcome("stale_timer", "", 0)
        val settings = core.settings.flow.first()
        val focusMs = settings.focusMinutes * MINUTE_MS
        val shortMs = settings.shortBreakMinutes * MINUTE_MS
        val longMs = settings.longBreakMinutes * MINUTE_MS
        val advance: PomodoroAdvance = advancePomodoro(session.phase, session.round, focusMs, shortMs, longMs)
        val auto = session.autoContinue
        val elapsed = core.elapsedNow()
        var newReminder: ReminderEntity? = null
        val notificationSession: TimerSessionEntity
        if (auto) {
            val next = session.copy(
                phase = advance.nextPhase,
                round = advance.round,
                status = TimerStatus.RUNNING,
                durationMs = advance.nextDurationMs,
                remainingMs = advance.nextDurationMs,
                endAtEpochMs = now + advance.nextDurationMs,
                endAtElapsedMs = elapsed + advance.nextDurationMs,
                startedElapsedMs = elapsed,
                bootId = core.bootCount(),
                updatedAt = uniqueUpdated(session.updatedAt)
            )
            dao.upsertTimerSession(next)
            newReminder = createTimerEndReminderInTx(session.id, next.endAtEpochMs!!, now)
            notificationSession = next
            core.notifier.cancelOngoingNotification(session.id)
        } else {
            val awaiting = session.copy(
                phase = advance.completedPhase,
                round = advance.round,
                status = TimerStatus.AWAITING_NEXT,
                remainingMs = 0,
                updatedAt = uniqueUpdated(session.updatedAt)
            )
            dao.upsertTimerSession(awaiting)
            notificationSession = awaiting
            core.notifier.cancelOngoingNotification(session.id)
        }
        core.logExecution(
            "TIMER", session.id, session.title, "POMODORO_PHASE_END", now,
            plannedMs = session.durationMs, actualMs = session.durationMs,
            detail = "${phaseLabel(advance.completedPhase)}阶段结束，累计完成 ${advance.round} 轮专注；下一阶段 ${phaseLabel(advance.nextPhase)}；自动继续=${if (auto) "是" else "否"}"
        )
        val notifyReminder = if (auto) reminder else reminder
        val outcome = core.notifier.notifyPomodoroPhase(
            reminder = notifyReminder,
            session = notificationSession,
            advance = advance,
            autoContinuing = auto,
            focusMinutes = settings.focusMinutes,
            shortBreakMinutes = settings.shortBreakMinutes,
            longBreakMinutes = settings.longBreakMinutes,
            privacy = privacy
        )
        val rem = newReminder
        if (rem != null && auto) {
            core.registerReminder(rem)
            core.notifier.notifyOngoingTimer(notificationSession, notificationSession.endAtEpochMs!!, privacy)
        }
        return outcome
    }

    // ---------------- 倒数日 ----------------

    private fun anniversaryDate(target: LocalDate, year: Int): LocalDate {
        return if (target.monthValue == 2 && target.dayOfMonth == 29 && !Year.isLeap(year.toLong())) {
            LocalDate.of(year, 2, 28)
        } else {
            LocalDate.of(year, target.monthValue, target.dayOfMonth)
        }
    }

    fun reminderAtForDay(day: CountdownDayEntity, today: Long, now: Long): Long? {
        val target = LocalDate.ofEpochDay(day.targetDate)
        if (!day.yearlyRepeat) {
            val trigger = millisAtMinute(day.targetDate - day.remindDaysBefore, day.reminderMinute)
            return trigger.takeIf { it > now + 300L }
        }
        val currentYear = LocalDate.ofEpochDay(today).year
        for (offset in 0..3) {
            val occ = anniversaryDate(target, currentYear + offset).toEpochDay()
            val trigger = millisAtMinute(occ - day.remindDaysBefore, day.reminderMinute)
            if (trigger > now + 300L) return trigger
        }
        return null
    }

    fun infoFor(day: CountdownDayEntity, today: Long, now: Long): CountdownDayInfo {
        val nextTarget = if (day.archived) day.targetDate else nextCountdownTarget(day.targetDate, day.yearlyRepeat, today)
        val daysLeft = nextTarget - today
        val expired = !day.yearlyRepeat && nextTarget < today
        return CountdownDayInfo(
            entity = day,
            nextTargetDate = nextTarget,
            daysLeft = daysLeft,
            expired = expired,
            reminderAt = reminderAtForDay(day, today, now)
        )
    }

    suspend fun saveCountdownDay(draft: CountdownDayDraft): TimerStartResult {
        val title = draft.title.trim()
        if (title.isEmpty()) return TimerStartResult(false, error = "名称不能为空")
        val now = core.now()
        val id = draft.id ?: core.newId()
        val existing = draft.id?.let { dao.getCountdownDay(it) }
        val day = CountdownDayEntity(
            id = id,
            title = title,
            targetDate = draft.targetDate,
            yearlyRepeat = draft.yearlyRepeat,
            remindDaysBefore = draft.remindDaysBefore.coerceIn(0, 365),
            reminderMinute = draft.reminderMinute.coerceIn(0, 1439),
            archived = false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        var reminder: ReminderEntity? = null
        db.withTransaction {
            core.cancelActiveForEntity(id, "EDIT", setOf(ReminderKind.COUNTDOWN_DAY), cancelNotifications = true)
            dao.upsertCountdownDay(day)
            val trigger = reminderAtForDay(day, todayEpochDay(now), now)
            if (trigger != null) {
                reminder = ReminderEntity(
                    id = core.newId(),
                    kind = ReminderKind.COUNTDOWN_DAY,
                    entityId = id,
                    triggerAt = trigger,
                    originalTriggerAt = trigger,
                    status = ReminderStatus.PENDING,
                    label = title,
                    createdAt = now,
                    updatedAt = now
                )
                dao.upsertReminder(reminder!!)
            }
            core.logExecution("COUNTDOWN_DAY", id, title, if (existing == null) "CREATE" else "EDIT", now, detail = "目标 ${LocalDate.ofEpochDay(draft.targetDate)}；每年重复=${if (draft.yearlyRepeat) "是" else "否"}；提前 ${draft.remindDaysBefore} 天")
        }
        reminder?.let { core.registerReminder(it) }
        return TimerStartResult(true, id)
    }

    suspend fun archiveCountdownDay(id: String): Boolean {
        val now = core.now()
        var ok = false
        db.withTransaction {
            val day = dao.getCountdownDay(id) ?: return@withTransaction
            core.cancelActiveForEntity(id, "ARCHIVE", setOf(ReminderKind.COUNTDOWN_DAY), cancelNotifications = true)
            dao.upsertCountdownDay(day.copy(archived = true, updatedAt = now))
            core.logExecution("COUNTDOWN_DAY", id, day.title, "ARCHIVE", now, detail = "归档倒数日并取消提醒")
            ok = true
        }
        return ok
    }

    suspend fun deleteCountdownDay(id: String): Boolean {
        val now = core.now()
        var ok = false
        db.withTransaction {
            val day = dao.getCountdownDay(id) ?: return@withTransaction
            core.cancelActiveForEntity(id, "DELETE", setOf(ReminderKind.COUNTDOWN_DAY), cancelNotifications = true)
            dao.deleteRemindersForEntity(id)
            dao.deleteCountdownDay(id)
            core.logExecution("COUNTDOWN_DAY", id, day.title, "DELETE", now, detail = "删除倒数日并撤销提醒")
            ok = true
        }
        return ok
    }

    suspend fun handleCountdownDayReminder(reminder: ReminderEntity, now: Long, privacy: Boolean): NotifyOutcome? {
        val day = dao.getCountdownDay(reminder.entityId) ?: return null
        if (day.archived) return null
        val today = todayEpochDay(now)
        val info = infoFor(day, today, now)
        var nextReminder: ReminderEntity? = null
        if (day.yearlyRepeat) {
            // 计算严格位于当前触发时间之后的下一周期提醒。
            val target = LocalDate.ofEpochDay(day.targetDate)
            val currentYear = LocalDate.ofEpochDay(today).year
            var nextTrigger: Long? = null
            for (offset in 0..4) {
                val occ = anniversaryDate(target, currentYear + offset).toEpochDay()
                val trigger = millisAtMinute(occ - day.remindDaysBefore, day.reminderMinute)
                if (trigger > now + 500L) {
                    nextTrigger = trigger
                    break
                }
            }
            if (nextTrigger != null) {
                nextReminder = ReminderEntity(
                    id = core.newId(),
                    kind = ReminderKind.COUNTDOWN_DAY,
                    entityId = day.id,
                    triggerAt = nextTrigger,
                    originalTriggerAt = nextTrigger,
                    status = ReminderStatus.PENDING,
                    label = day.title,
                    createdAt = now,
                    updatedAt = now
                )
                dao.upsertReminder(nextReminder)
            }
        }
        val outcome = core.notifier.notifyCountdownDay(
            reminder = reminder,
            day = day,
            nextTargetEpochDay = info.nextTargetDate,
            daysFromToday = info.daysLeft,
            privacy = privacy
        )
        nextReminder?.let { core.registerReminder(it) }
        return outcome
    }

    // ---------------- 供通知引擎使用的规划信息 ----------------

    suspend fun blockEndAtForPlanSession(session: TimerSessionEntity): Long? =
        session.blockId?.let { dao.getBlock(it)?.endAt }
}
