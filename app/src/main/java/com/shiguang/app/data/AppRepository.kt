package com.shiguang.app.data

import androidx.room.withTransaction
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TemplateEntity
import com.shiguang.app.data.db.TemplateItemEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.MINUTE_MS
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.advancePomodoro
import com.shiguang.app.domain.formatDateTimeSeconds
import com.shiguang.app.domain.phaseLabel
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.reminder.NotifyOutcome
import com.shiguang.app.reminder.ReminderContract
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.max

class AppRepository(private val core: RepoCore) {
    val dao get() = core.dao
    val settings get() = core.settings
    val tasks = TaskRepository(core)
    val blocks = BlockRepository(core)
    val timers = TimerRepository(core)
    private val db get() = core.db
    private val rebuildMutex = Mutex()

    // ---------------- 初始化数据 ----------------

    suspend fun seedDefaults() {
        val now = core.now()
        db.withTransaction {
            if (dao.getCategories().isEmpty()) {
                dao.upsertCategory(CategoryEntity("cat_work", "工作", 0xFF3478FF, "work", 0, true))
                dao.upsertCategory(CategoryEntity("cat_study", "学习", 0xFF1AA875, "study", 1, true))
                dao.upsertCategory(CategoryEntity("cat_life", "生活", 0xFFF08B32, "life", 2, true))
                dao.upsertCategory(CategoryEntity("cat_meeting", "会议", 0xFF805AD5, "meeting", 3, true))
            }
            val existingTemplates = dao.observeTemplates()
            // 模板仅在首次安装且完全为空时写入默认工作日/周末模板。
            val templatesNow = dao.getTemplateItems("tpl_workday")
            if (templatesNow.isEmpty() && dao.getTemplate("tpl_workday") == null && dao.getTemplate("tpl_weekend") == null) {
                dao.insertTemplate(TemplateEntity("tpl_workday", "标准工作日", "WORKDAY", now))
                dao.insertTemplateItems(
                    listOf(
                        TemplateItemEntity("tpl_wd_1", "tpl_workday", "晨间规划", 9 * 60, 30, "cat_work", false, 0, true, true, 0),
                        TemplateItemEntity("tpl_wd_2", "tpl_workday", "深度工作", 9 * 60 + 30, 120, "cat_work", true, 10, true, true, 1),
                        TemplateItemEntity("tpl_wd_3", "tpl_workday", "项目推进", 14 * 60, 90, "cat_work", false, 0, true, true, 2),
                        TemplateItemEntity("tpl_wd_4", "tpl_workday", "整理与复盘", 16 * 60, 60, "cat_work", false, 0, true, true, 3)
                    )
                )
                dao.insertTemplate(TemplateEntity("tpl_weekend", "轻松周末", "WEEKEND", now))
                dao.insertTemplateItems(
                    listOf(
                        TemplateItemEntity("tpl_we_1", "tpl_weekend", "晨间运动", 10 * 60, 60, "cat_life", false, 0, true, true, 0),
                        TemplateItemEntity("tpl_we_2", "tpl_weekend", "阅读与充电", 14 * 60, 120, "cat_study", false, 0, true, true, 1),
                        TemplateItemEntity("tpl_we_3", "tpl_weekend", "采购与家务", 17 * 60, 60, "cat_life", false, 0, true, true, 2)
                    )
                )
            }
        }
    }

    // ---------------- 分类 ----------------

    suspend fun saveCategory(id: String?, name: String, colorHex: Long, iconKey: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        val existing = id?.let { dao.getCategories().firstOrNull { c -> c.id == it } }
        val next = CategoryEntity(
            id = existing?.id ?: core.newId(),
            name = trimmed,
            colorHex = colorHex,
            iconKey = iconKey,
            sortOrder = existing?.sortOrder ?: ((dao.getCategories().maxOfOrNull { it.sortOrder } ?: 2) + 1),
            builtIn = existing?.builtIn ?: false
        )
        dao.upsertCategory(next)
        return true
    }

    suspend fun deleteCategory(id: String): Int {
        var moved = 0
        db.withTransaction {
            val category = dao.getCategories().firstOrNull { it.id == id } ?: return@withTransaction
            val count = dao.getTasks().count { it.categoryId == id }
            moved = count
            dao.moveTasksToUncategorized(id, core.now())
            dao.deleteCategory(id)
            core.logExecution("CATEGORY", id, category.name, "DELETE_CATEGORY", core.now(), detail = "删除分类，将 $count 项待办迁入未分类")
        }
        return moved
    }

    // ---------------- 提醒回调 ----------------

    suspend fun handleReminder(reminderId: String, expectedVersion: Int) {
        val now = core.now()
        val privacy = core.settings.flow.first().lockScreenPrivate
        var fired: ReminderEntity? = null
        db.withTransaction {
            val fresh = dao.getReminder(reminderId) ?: return@withTransaction
            if (fresh.version != expectedVersion) return@withTransaction
            if (fresh.status != ReminderStatus.SCHEDULED && fresh.status != ReminderStatus.PENDING) return@withTransaction
            if (fresh.triggerAt > now + 3_000L) return@withTransaction
            val updated = fresh.copy(status = ReminderStatus.FIRED, firedAt = now, updatedAt = now)
            dao.upsertReminder(updated)
            fired = updated
            core.logReminder(
                updated, "FIRE", "callback_received",
                detail = "计划 ${formatDateTimeSeconds(fresh.triggerAt)}，实际回调 ${formatDateTimeSeconds(now)}，偏差 ${now - fresh.triggerAt} ms",
                actualAt = now
            )
        }
        val rem = fired ?: return
        when (rem.kind) {
            ReminderKind.TASK, ReminderKind.TASK_FOLLOWUP -> dispatchTaskReminder(rem, now, privacy)
            ReminderKind.BLOCK_PRE -> dispatchBlockPre(rem, privacy)
            ReminderKind.BLOCK_START -> dispatchBlockStart(rem, now, privacy)
            ReminderKind.BLOCK_END -> dispatchBlockEnd(rem, now, privacy)
            ReminderKind.TIMER_END -> {
                val outcome = timers.handleTimerEnd(rem, now, privacy)
                finishReminderNotify(rem, outcome, now)
            }
            ReminderKind.COUNTDOWN_DAY -> {
                val outcome = timers.handleCountdownDayReminder(rem, now, privacy)
                if (outcome == null) finishReminderIgnored(rem, "countdown_day_missing", now)
                else finishReminderNotify(rem, outcome, now)
            }
            ReminderKind.TEST -> {
                val outcome = core.notifier.notifyTest(rem, oneMinute = true, privacy = privacy)
                finishReminderNotify(rem, outcome, now)
            }
        }
    }

    private suspend fun finishReminderNotify(rem: ReminderEntity, outcome: NotifyOutcome, now: Long) {
        val updated = rem.copy(notifyResult = outcome.result, updatedAt = now)
        dao.upsertReminder(updated)
        core.logReminder(
            updated, "NOTIFY", outcome.result,
            detail = "渠道 ${outcome.channelId}，通知标识 ${outcome.notificationId}",
            actualAt = now
        )
    }

    private suspend fun finishReminderIgnored(rem: ReminderEntity, reason: String, now: Long) {
        val updated = rem.copy(notifyResult = "ignored:$reason", updatedAt = now)
        dao.upsertReminder(updated)
        core.logReminder(updated, "IGNORE", reason, detail = "过期回调或对象已失效，直接忽略", actualAt = now)
    }

    private suspend fun dispatchTaskReminder(rem: ReminderEntity, now: Long, privacy: Boolean) {
        val task = dao.getTask(rem.entityId)
        if (task == null || task.completed || task.archived || task.skipped) {
            finishReminderIgnored(rem, "task_inactive", now)
            return
        }
        val settings = core.settings.flow.first()
        val outcome = core.notifier.notifyTask(rem, task, settings.snoozeMinutes, privacy)
        finishReminderNotify(rem, outcome, now)

        // 重要待办可开启未确认追提醒：每 15 分钟一次，最多 3 次；主动延后时由动作处理替换。
        if (task.followUpEnabled && rem.chainCount < task.followUpMax) {
            val delayMs = task.followUpMinutes.coerceAtLeast(1) * MINUTE_MS
            val existingFollowUps = dao.getRemindersForEntity(task.id).filter {
                it.kind == ReminderKind.TASK_FOLLOWUP &&
                    (it.status == ReminderStatus.PENDING || it.status == ReminderStatus.SCHEDULED)
            }
            for (f in existingFollowUps) core.cancelReminder(f, "REPLACED", cancelNotification = true)
            val followUp = ReminderEntity(
                id = core.newId(),
                kind = ReminderKind.TASK_FOLLOWUP,
                entityId = task.id,
                triggerAt = now + delayMs,
                originalTriggerAt = now + delayMs,
                status = ReminderStatus.PENDING,
                label = task.title,
                chainCount = rem.chainCount + 1,
                createdAt = now,
                updatedAt = now
            )
            dao.upsertReminder(followUp)
            core.registerReminder(followUp)
            core.logExecution("TASK", task.id, task.title, "FOLLOW_UP_SCHEDULED", now, detail = "第 ${followUp.chainCount}/${task.followUpMax} 次未确认追提醒，安排在 ${formatDateTimeSeconds(followUp.triggerAt)}")
        }
    }

    private suspend fun dispatchBlockPre(rem: ReminderEntity, privacy: Boolean) {
        val now = core.now()
        val block = dao.getBlock(rem.entityId)
        if (block == null || block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED || block.startAt <= now) {
            finishReminderIgnored(rem, "block_pre_stale", now)
            return
        }
        val outcome = core.notifier.notifyBlockPre(rem, block, privacy)
        finishReminderNotify(rem, outcome, now)
    }

    private suspend fun dispatchBlockStart(rem: ReminderEntity, now: Long, privacy: Boolean) {
        val block = dao.getBlock(rem.entityId)
        if (block == null || block.status in setOf(BlockStatus.RUNNING, BlockStatus.FINISHED, BlockStatus.SKIPPED, BlockStatus.AWAITING_CONFIRM) || block.endAt <= now) {
            finishReminderIgnored(rem, "block_start_stale", now)
            return
        }
        val snooze = core.settings.flow.first().snoozeMinutes
        val outcome = core.notifier.notifyBlockStart(rem, block, snooze, now, privacy)
        finishReminderNotify(rem, outcome, now)
    }

    private suspend fun dispatchBlockEnd(rem: ReminderEntity, now: Long, privacy: Boolean) {
        var updatedBlock: com.shiguang.app.data.db.TimeBlockEntity? = null
        db.withTransaction {
            val block = dao.getBlock(rem.entityId)
            if (block == null || block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED) return@withTransaction
            val session = dao.getLatestPlanSession(block.id)
            if (session != null && session.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED)) {
                dao.upsertTimerSession(
                    session.copy(
                        status = TimerStatus.FINISHED,
                        remainingMs = 0,
                        finishedAt = now,
                        updatedAt = max(now, session.updatedAt + 1)
                    )
                )
                core.notifier.cancelOngoingNotification(session.id)
            }
            for (other in dao.getRemindersForEntity(block.id)) {
                if (other.id != rem.id && (other.status == ReminderStatus.PENDING || other.status == ReminderStatus.SCHEDULED)) {
                    core.cancelReminder(other, "END_FIRED")
                }
            }
            val awaiting = block.copy(status = BlockStatus.AWAITING_CONFIRM, version = block.version + 1, updatedAt = now)
            dao.upsertBlock(awaiting)
            updatedBlock = awaiting
            core.logExecution("BLOCK", block.id, block.title, "END_AWAITING_CONFIRM", now, plannedMs = block.endAt - block.startAt, detail = "规划结束时间已到，标记待确认，不自动完成待办")
        }
        val block = updatedBlock
        if (block == null) {
            finishReminderIgnored(rem, "block_end_stale", now)
            return
        }
        if (rem.label == "silent_end") {
            val updated = rem.copy(notifyResult = "suppressed_end_reminder", updatedAt = now)
            dao.upsertReminder(updated)
            core.logReminder(updated, "NOTIFY", "suppressed_end_reminder", detail = "结束提醒已关闭：仅将规划标记为待确认并结束计时，不展示通知", actualAt = now)
            return
        }
        val outcome = core.notifier.notifyBlockEnd(rem, block, privacy)
        finishReminderNotify(rem, outcome, now)
    }

    // ---------------- 通知快捷操作 ----------------

    suspend fun handleNotificationAction(
        ownerId: String,
        expectedVersion: Long,
        action: String,
        ownerIsSession: Boolean
    ): ActionOutcome {
        val now = core.now()
        if (!core.claimAction(ownerId, action, expectedVersion)) return ActionOutcome(false, detail = "duplicate_action")
        if (ownerIsSession) {
            if (action != ReminderContract.ACT_TIMER_TOGGLE) return ActionOutcome(false)
            val changed = timers.toggleTimerPause(ownerId, expectedVersion)
            core.logExecution("TIMER", ownerId, "计时", "NOTIFICATION_TOGGLE", now, detail = if (changed) "通知操作切换暂停/继续" else "旧版本操作已忽略")
            return ActionOutcome(changed, detail = if (changed) "timer_toggled" else "stale_timer")
        }

        val rem = dao.getReminder(ownerId) ?: return ActionOutcome(false, detail = "reminder_missing")
        if (rem.version.toLong() != expectedVersion) return ActionOutcome(false, detail = "stale_version")
        core.notifier.cancelReminderNotification(rem.id)

        fun logAction(result: String, detail: String) {
            // 由调用方在挂起上下文写入，此局部函数仅用于保持动作描述一致。
        }

        when (action) {
            ReminderContract.ACT_DISMISS -> {
                core.logReminder(rem, "ACTION", "dismiss", detail = "用户关闭通知展示", actualAt = now)
                return ActionOutcome(true, detail = "dismissed")
            }
            ReminderContract.ACT_COMPLETE -> {
                if (rem.kind !in ReminderKind.taskKinds) return ActionOutcome(false)
                val result = tasks.completeTask(rem.entityId, completeSubtasks = true, cancelFutureBlocks = false)
                core.logReminder(rem, "ACTION", if (result != null) "completed" else "already_done", detail = "通知操作「完成」：完成待办并取消剩余提醒；未来关联规划保留为独立安排", actualAt = now)
                return ActionOutcome(result != null, detail = "task_completed")
            }
            ReminderContract.ACT_SNOOZE -> {
                if (rem.kind !in ReminderKind.taskKinds) return ActionOutcome(false)
                val snoozeMin = core.settings.flow.first().snoozeMinutes
                var scheduled: ReminderEntity? = null
                var handled = false
                db.withTransaction {
                    val freshRem = dao.getReminder(rem.id) ?: return@withTransaction
                    if (freshRem.version.toLong() != expectedVersion) return@withTransaction
                    val task = dao.getTask(freshRem.entityId) ?: return@withTransaction
                    if (task.completed || task.archived || task.skipped) return@withTransaction
                    // 主动延后替换尚未触发的追提醒。
                    for (other in dao.getRemindersForEntity(task.id)) {
                        if (other.kind == ReminderKind.TASK_FOLLOWUP && other.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)) {
                            core.cancelReminder(other, "SNOOZE_REPLACED", cancelNotification = true)
                        }
                    }
                    val updated = freshRem.copy(
                        triggerAt = now + snoozeMin * MINUTE_MS,
                        status = ReminderStatus.PENDING,
                        version = freshRem.version + 1,
                        firedAt = null,
                        notifyResult = null,
                        snoozeCount = freshRem.snoozeCount + 1,
                        chainCount = 0,
                        cancelReason = null,
                        updatedAt = now
                    )
                    dao.upsertReminder(updated)
                    core.logReminder(updated, "ACTION", "snoozed", detail = "稍后 $snoozeMin 分钟；只修改下次提醒，截止时间保持不变", actualAt = now)
                    scheduled = updated
                    handled = true
                }
                scheduled?.let { core.registerReminder(it) }
                return ActionOutcome(handled, detail = if (handled) "task_snoozed" else "ignored")
            }
            ReminderContract.ACT_PRE_MUTE -> {
                core.logReminder(rem, "ACTION", "pre_muted", detail = "仅静音本次提前提示，保留开始与结束提醒", actualAt = now)
                return ActionOutcome(true, detail = "pre_muted")
            }
            ReminderContract.ACT_BLOCK_START -> {
                val ok = blocks.startBlock(rem.entityId)
                core.logReminder(rem, "ACTION", if (ok) "block_started" else "start_ignored", detail = "通知操作「开始执行」", actualAt = now)
                return ActionOutcome(ok, detail = "block_started")
            }
            ReminderContract.ACT_BLOCK_START_SNOOZE -> {
                val snoozeMin = core.settings.flow.first().snoozeMinutes
                val block = dao.getBlock(rem.entityId)
                if (block == null || block.status in setOf(BlockStatus.RUNNING, BlockStatus.FINISHED, BlockStatus.SKIPPED, BlockStatus.AWAITING_CONFIRM)) return ActionOutcome(false)
                if (now + snoozeMin * MINUTE_MS >= block.endAt) {
                    core.logReminder(rem, "ACTION", "start_snooze_too_late", detail = "已接近结束时间，不再提供超过结束时间的延后", actualAt = now)
                    return ActionOutcome(false)
                }
                var scheduled: ReminderEntity? = null
                db.withTransaction {
                    val freshRem = dao.getReminder(rem.id) ?: return@withTransaction
                    if (freshRem.version.toLong() != expectedVersion) return@withTransaction
                    val updated = freshRem.copy(
                        triggerAt = now + snoozeMin * MINUTE_MS,
                        status = ReminderStatus.PENDING,
                        version = freshRem.version + 1,
                        firedAt = null,
                        notifyResult = null,
                        snoozeCount = freshRem.snoozeCount + 1,
                        updatedAt = now
                    )
                    dao.upsertReminder(updated)
                    core.logReminder(updated, "ACTION", "start_snoozed", detail = "稍后 $snoozeMin 分钟提醒开始，不移动规划时间块", actualAt = now)
                    scheduled = updated
                }
                scheduled?.let { core.registerReminder(it) }
                return ActionOutcome(scheduled != null, detail = "start_snoozed")
            }
            ReminderContract.ACT_BLOCK_SKIP -> {
                val ok = blocks.skipBlock(rem.entityId, "SKIP_NOTIFICATION")
                core.logReminder(rem, "ACTION", if (ok) "block_skipped" else "skip_ignored", detail = "通知操作「跳过」", actualAt = now)
                return ActionOutcome(ok, detail = "block_skipped")
            }
            ReminderContract.ACT_BLOCK_FINISH -> {
                val ok = blocks.finishBlock(rem.entityId)
                core.logReminder(rem, "ACTION", if (ok) "block_finished" else "finish_ignored", detail = "通知操作「完成」：只完成规划段，不自动完成待办", actualAt = now)
                return ActionOutcome(ok, detail = "block_finished")
            }
            ReminderContract.ACT_BLOCK_UNFINISHED -> {
                val ok = blocks.skipBlock(rem.entityId, "UNFINISHED")
                core.logReminder(rem, "ACTION", if (ok) "block_unfinished" else "unfinished_ignored", detail = "通知操作「未完成」", actualAt = now)
                return ActionOutcome(ok, detail = "block_unfinished")
            }
            ReminderContract.ACT_BLOCK_EXTEND -> {
                val outcome = blocks.extendBlock(rem.entityId, 5, allowShift = true, fromNow = true)
                if (outcome.status == "APPLIED") {
                    val detail = "通知操作「延长 5 分钟」：" + (outcome.preview?.shifts?.joinToString("、") { "${it.title} 顺延至 ${com.shiguang.app.domain.formatHm(it.newStartAt)}" } ?: "无冲突")
                    core.logReminder(rem, "ACTION", "extended", detail = detail, actualAt = now)
                    return ActionOutcome(true, detail = "block_extended")
                }
                if (outcome.status == "BLOCKED") {
                    core.settings.setPendingAdjustBlock(rem.entityId)
                    core.logReminder(rem, "ACTION", "adjust_required", detail = "延长遇到固定安排，打开调整页并保持原数据", actualAt = now)
                    return ActionOutcome(true, launchAdjustBlockId = rem.entityId, detail = "open_adjust")
                }
                core.logReminder(rem, "ACTION", "extend_failed", detail = outcome.error ?: "unknown", actualAt = now)
                return ActionOutcome(false, detail = "extend_failed")
            }
            ReminderContract.ACT_TIMER_REPLAY -> {
                val result = timers.repeatCountdown(rem.entityId)
                core.logReminder(rem, "ACTION", if (result.ok) "replayed" else "replay_failed", detail = "通知操作「再来一次」，重复点击只新建一次", actualAt = now)
                return ActionOutcome(result.ok, detail = "timer_replayed")
            }
            ReminderContract.ACT_TIMER_CLOSE -> {
                core.logReminder(rem, "ACTION", "closed", detail = "关闭计时结束通知", actualAt = now)
                return ActionOutcome(true, detail = "timer_closed")
            }
            ReminderContract.ACT_POMODORO_NEXT -> {
                val ok = timers.startNextPomodoroPhase(rem.entityId, expectedUpdatedAt = null)
                core.logReminder(rem, "ACTION", if (ok) "pomodoro_next" else "already_advanced", detail = "通知操作「进入下一阶段」", actualAt = now)
                return ActionOutcome(ok, detail = "pomodoro_next")
            }
        }
        return ActionOutcome(false, detail = "unhandled_action")
    }

    // ---------------- 自检与对账 ----------------

    suspend fun sendImmediateTest(): NotifyOutcome {
        val privacy = core.settings.flow.first().lockScreenPrivate
        val outcome = core.notifier.notifyTest(null, oneMinute = false, privacy = privacy)
        core.logReminder(null, "TEST_IMMEDIATE", outcome.result, detail = "立即测试通知：渠道 ${outcome.channelId}", kind = ReminderKind.TEST)
        return outcome
    }

    suspend fun scheduleOneMinuteTest(): Boolean {
        val now = core.now()
        val rem = ReminderEntity(
            id = core.newId(),
            kind = ReminderKind.TEST,
            entityId = "one_minute_test",
            triggerAt = now + 60_000L,
            originalTriggerAt = now + 60_000L,
            status = ReminderStatus.PENDING,
            label = "1 分钟锁屏测试",
            createdAt = now,
            updatedAt = now
        )
        dao.upsertReminder(rem)
        val out = core.registerReminder(rem)
        return out.success
    }

    /**
     * 全量对账：取消后重新登记所有未来提醒，合并补报错过的提醒。
     * 在启动、解锁、更新、时间/时区变化、精确闹钟授权恢复以及手动重建时调用。
     */
    suspend fun rebuildAll(reason: String): RebuildSummary = rebuildMutex.withLock {
        val now = core.now()
        val privacy = core.settings.flow.first().lockScreenPrivate
        val active = dao.getActiveReminders()
        var scheduled = 0
        var failed = 0
        val missedTitles = mutableListOf<String>()

        for (rem in active) {
            core.scheduler.cancel(rem)
            if (rem.triggerAt > now + 500L) {
                val outcome = core.registerReminder(rem)
                if (outcome.success) scheduled++ else failed++
                continue
            }
            // 已过期：合并补报；过期的规划开始/提前提醒不补播。
            when (rem.kind) {
                ReminderKind.TASK, ReminderKind.TASK_FOLLOWUP -> {
                    val task = dao.getTask(rem.entityId)
                    if (task == null || task.completed || task.archived || task.skipped) {
                        core.cancelReminder(rem, "MISSED")
                    } else {
                        markMissedFired(rem, now)
                        missedTitles.add(task.title)
                    }
                }
                ReminderKind.BLOCK_PRE, ReminderKind.BLOCK_START -> {
                    core.cancelReminder(rem, "MISSED")
                }
                ReminderKind.BLOCK_END -> {
                    val title = blocks.rebuildSingleBlockStateAfterMissedEnd(rem.entityId, now)
                    if (title == null) core.cancelReminder(rem, "MISSED")
                    else {
                        markMissedFired(rem, now)
                        if (rem.label != "silent_end") missedTitles.add("$title（规划结束待确认）")
                    }
                }
                ReminderKind.TIMER_END -> {
                    val session = dao.getTimerSession(rem.entityId)
                    if (session == null || session.status != TimerStatus.RUNNING) {
                        core.cancelReminder(rem, "MISSED")
                    } else if (session.mode == TimerMode.COUNTDOWN) {
                        dao.upsertTimerSession(
                            session.copy(
                                status = TimerStatus.FINISHED,
                                remainingMs = 0,
                                finishedAt = now,
                                updatedAt = max(now, session.updatedAt + 1)
                            )
                        )
                        core.notifier.cancelOngoingNotification(session.id)
                        markMissedFired(rem, now)
                        missedTitles.add("${session.title}（计时结束）")
                    } else if (session.mode == TimerMode.POMODORO) {
                        val settings = core.settings.flow.first()
                        val advance = advancePomodoro(
                            session.phase, session.round,
                            settings.focusMinutes * MINUTE_MS,
                            settings.shortBreakMinutes * MINUTE_MS,
                            settings.longBreakMinutes * MINUTE_MS
                        )
                        dao.upsertTimerSession(
                            session.copy(
                                phase = advance.completedPhase,
                                round = advance.round,
                                status = TimerStatus.AWAITING_NEXT,
                                remainingMs = 0,
                                updatedAt = max(now, session.updatedAt + 1)
                            )
                        )
                        core.notifier.cancelOngoingNotification(session.id)
                        markMissedFired(rem, now)
                        missedTitles.add("${session.title}（${phaseLabel(advance.completedPhase)}结束）")
                    } else {
                        core.cancelReminder(rem, "MISSED")
                    }
                }
                ReminderKind.COUNTDOWN_DAY -> {
                    val day = dao.getCountdownDay(rem.entityId)
                    if (day == null || day.archived) {
                        core.cancelReminder(rem, "MISSED")
                    } else {
                        markMissedFired(rem, now)
                        missedTitles.add(day.title)
                        if (day.yearlyRepeat) {
                            val nextTrigger = timers.reminderAtForDay(day, todayEpochDay(now), now)
                            if (nextTrigger != null) {
                                val nextRem = ReminderEntity(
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
                                dao.upsertReminder(nextRem)
                                val out = core.registerReminder(nextRem)
                                if (out.success) scheduled++ else failed++
                            }
                        }
                    }
                }
                ReminderKind.TEST -> {
                    markMissedFired(rem, now)
                    missedTitles.add("拾光提醒测试")
                }
                else -> core.cancelReminder(rem, "MISSED")
            }
        }
        val distinctMissed = missedTitles.distinct()
        if (distinctMissed.isNotEmpty()) {
            val outcome = core.notifier.notifyMissedSummary(distinctMissed, privacy)
            core.logReminder(
                reminder = null,
                action = "MISSED_SUMMARY",
                result = outcome.result,
                detail = "合并补报 ${distinctMissed.size} 项：${distinctMissed.joinToString("；")}",
                actualAt = now,
                kind = "SUMMARY"
            )
        }
        core.logExecution(
            "SYSTEM", "rebuild", "提醒对账", "REBUILD_REMINDERS", now,
            detail = "触发原因=$reason；未来提醒 $scheduled 条；错过补报 ${distinctMissed.size} 项；失败 $failed 条"
        )
        RebuildSummary(scheduled, distinctMissed.size, failed)
    }

    private suspend fun markMissedFired(rem: ReminderEntity, now: Long) {
        val updated = rem.copy(
            status = ReminderStatus.FIRED,
            firedAt = now,
            notifyResult = "missed_aggregated",
            updatedAt = now
        )
        dao.upsertReminder(updated)
        core.logReminder(
            updated, "FIRE", "missed_aggregated",
            detail = "计划 ${formatDateTimeSeconds(rem.triggerAt)} 未能按时送达，在 ${formatDateTimeSeconds(now)} 汇总补报",
            actualAt = now
        )
    }
}
