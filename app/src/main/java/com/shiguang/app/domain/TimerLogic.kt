package com.shiguang.app.domain

import com.shiguang.app.data.db.TimerSessionEntity

fun timerRemainingMs(
    session: TimerSessionEntity,
    nowEpochMs: Long = System.currentTimeMillis(),
    nowElapsedMs: Long = android.os.SystemClock.elapsedRealtime(),
    currentBootId: Int? = null
): Long {
    if (session.status != TimerStatus.RUNNING) return session.remainingMs.coerceAtLeast(0)
    val sameBoot = currentBootId != null && session.bootId != null && currentBootId == session.bootId
    val startedElapsed = session.startedElapsedMs
    val elapsedEnd = session.endAtElapsedMs
    val remain = if (sameBoot && startedElapsed != null && elapsedEnd != null && nowElapsedMs >= startedElapsed) {
        elapsedEnd - nowElapsedMs
    } else {
        (session.endAtEpochMs ?: nowEpochMs) - nowEpochMs
    }
    return remain.coerceAtLeast(0)
}

data class PomodoroAdvance(
    val completedPhase: String,
    val round: Int,
    val nextPhase: String,
    val nextDurationMs: Long
)

/**
 * 一个番茄阶段结束时推进状态。
 * 专注完成后 [round] 为累计完成的专注轮数，第 4、8、12… 轮后进入长休。
 * 休息结束后下一阶段回到专注，完成轮数不增加。
 */
fun advancePomodoro(
    completedPhase: String,
    currentRound: Int,
    focusMs: Long,
    shortBreakMs: Long,
    longBreakMs: Long
): PomodoroAdvance {
    return if (completedPhase == PomodoroPhase.FOCUS) {
        val newRound = currentRound + 1
        val nextPhase = if (newRound % 4 == 0) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK
        PomodoroAdvance(
            completedPhase = PomodoroPhase.FOCUS,
            round = newRound,
            nextPhase = nextPhase,
            nextDurationMs = if (nextPhase == PomodoroPhase.LONG_BREAK) longBreakMs else shortBreakMs
        )
    } else {
        PomodoroAdvance(
            completedPhase = completedPhase,
            round = currentRound,
            nextPhase = PomodoroPhase.FOCUS,
            nextDurationMs = focusMs
        )
    }
}

/**
 * 阶段已经结束时，计算「等待用户确认」状态下的下一阶段。
 * 此时 session.round 已经是完成后的轮数，不能再次调用 [advancePomodoro]，否则会重复累计。
 */
fun pomodoroPendingNext(
    completedPhase: String,
    roundAfterCompletion: Int,
    focusMs: Long,
    shortBreakMs: Long,
    longBreakMs: Long
): PomodoroAdvance {
    return if (completedPhase == PomodoroPhase.FOCUS) {
        val nextPhase = if (roundAfterCompletion % 4 == 0) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK
        PomodoroAdvance(
            completedPhase = PomodoroPhase.FOCUS,
            round = roundAfterCompletion,
            nextPhase = nextPhase,
            nextDurationMs = if (nextPhase == PomodoroPhase.LONG_BREAK) longBreakMs else shortBreakMs
        )
    } else {
        PomodoroAdvance(
            completedPhase = completedPhase,
            round = roundAfterCompletion,
            nextPhase = PomodoroPhase.FOCUS,
            nextDurationMs = focusMs
        )
    }
}

fun phaseLabel(phase: String): String = when (phase) {
    PomodoroPhase.FOCUS -> "专注"
    PomodoroPhase.SHORT_BREAK -> "短休息"
    PomodoroPhase.LONG_BREAK -> "长休息"
    else -> phase
}

fun priorityLabel(priority: Int): String = when (priority) {
    Priority.IMPORTANT -> "重要"
    Priority.URGENT -> "紧急"
    else -> "普通"
}

fun repeatTypeLabel(type: String): String = when (type) {
    RepeatType.DAILY -> "每天"
    RepeatType.WEEKLY -> "每周"
    RepeatType.MONTHLY -> "每月"
    RepeatType.AFTER_DONE -> "完成后"
    else -> "不重复"
}

fun blockRepeatLabel(type: String): String = when (type) {
    BlockRepeat.DAILY -> "每天"
    BlockRepeat.WEEKDAYS -> "周一至周五"
    BlockRepeat.WEEKLY -> "指定星期"
    BlockRepeat.MONTHLY -> "每月同日"
    else -> "不重复"
}

fun blockStatusLabel(status: String): String = when (status) {
    BlockStatus.PLANNED -> "待开始"
    BlockStatus.RUNNING -> "进行中"
    BlockStatus.PAUSED -> "已暂停"
    BlockStatus.AWAITING_CONFIRM -> "待确认"
    BlockStatus.FINISHED -> "已完成"
    BlockStatus.SKIPPED -> "未完成"
    else -> status
}

fun reminderKindLabel(kind: String): String = when (kind) {
    ReminderKind.TASK -> "待办提醒"
    ReminderKind.TASK_FOLLOWUP -> "未确认追提醒"
    ReminderKind.BLOCK_PRE -> "规划提前提醒"
    ReminderKind.BLOCK_START -> "规划开始提醒"
    ReminderKind.BLOCK_END -> "规划结束提醒"
    ReminderKind.TIMER_END -> "计时结束"
    ReminderKind.COUNTDOWN_DAY -> "倒数日提醒"
    ReminderKind.TEST -> "提醒测试"
    else -> kind
}

fun reminderStatusLabel(status: String, cancelReason: String? = null): String = when (status) {
    ReminderStatus.PENDING -> "待调度"
    ReminderStatus.SCHEDULED -> "已登记"
    ReminderStatus.FIRED -> "已触发"
    ReminderStatus.CANCELLED -> when (cancelReason) {
        "COMPLETE" -> "已完成，取消后续"
        "EDIT" -> "已修改，旧计划取消"
        "PAUSE" -> "暂停，取消结束提醒"
        "SKIP" -> "已跳过"
        "MISSED" -> "已错过，不补播"
        "STARTED" -> "已开始，取消开始提醒"
        "DELETE" -> "已删除"
        "RESCHEDULE" -> "已重新安排"
        else -> "已取消"
    }
    else -> status
}
