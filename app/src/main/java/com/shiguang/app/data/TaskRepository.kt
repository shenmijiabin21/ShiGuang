package com.shiguang.app.data

import androidx.room.withTransaction
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.SubtaskEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.data.db.TaskSeriesEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.RepeatRule
import com.shiguang.app.domain.RepeatType
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.dayStartMillis
import com.shiguang.app.domain.nextRepeatDate
import com.shiguang.app.domain.todayEpochDay
import kotlin.math.max

class TaskRepository(private val core: RepoCore) {
    private val dao get() = core.dao
    private val db get() = core.db

    private fun TaskSeriesEntity.toRule() = RepeatRule(
        type = repeatType,
        daysMask = repeatDaysMask,
        afterDays = repeatAfterDays,
        monthDay = repeatMonthDay
    )

    suspend fun saveTask(draft: TaskDraft): TaskSaveResult {
        val title = draft.title.trim()
        if (title.isEmpty()) return TaskSaveResult(false, error = "标题不能为空")
        val now = core.now()
        val today = todayEpochDay(now)
        val normalizedReminders = draft.reminders
            .filter { it > now + 200L }
            .distinctBy { it / 60_000L }
            .sorted()
        var savedTask: TaskEntity? = null
        val newReminders = mutableListOf<ReminderEntity>()
        var movedToDate: Long? = null
        var movedToInbox = false
        var oldPlannedDate: Long? = null
        var wasNew = false

        db.withTransaction {
            val existing = draft.id?.let { dao.getTask(it) }
            val id = existing?.id ?: core.newId()
            val editingSeries = existing?.seriesId != null
            val scope = draft.editScope
            val keepSeriesRule = editingSeries && scope != "FUTURE"
            val repeatType = if (keepSeriesRule) existing!!.repeatType else draft.repeatType.ifBlank { RepeatType.NONE }
            val repeatDaysMask = if (keepSeriesRule) existing!!.repeatDaysMask else draft.repeatDaysMask
            val repeatAfterDays = if (keepSeriesRule) existing!!.repeatAfterDays else max(1, draft.repeatAfterDays)
            val repeatMonthDay = if (keepSeriesRule) existing!!.repeatMonthDay else draft.repeatMonthDay

            var seriesId: String? = existing?.seriesId
            if (existing?.seriesId != null && !keepSeriesRule) {
                if (repeatType == RepeatType.NONE) {
                    dao.deleteSeries(existing.seriesId)
                    seriesId = null
                } else {
                    dao.upsertSeries(
                        TaskSeriesEntity(
                            seriesId = existing.seriesId,
                            repeatType = repeatType,
                            repeatDaysMask = repeatDaysMask,
                            repeatAfterDays = repeatAfterDays,
                            repeatMonthDay = repeatMonthDay,
                            createdAt = now
                        )
                    )
                }
            } else if (existing?.seriesId == null && repeatType != RepeatType.NONE && (existing != null || scope != "THIS" || draft.repeatType != RepeatType.NONE)) {
                seriesId = id
                dao.upsertSeries(
                    TaskSeriesEntity(
                        seriesId = id,
                        repeatType = repeatType,
                        repeatDaysMask = repeatDaysMask,
                        repeatAfterDays = repeatAfterDays,
                        repeatMonthDay = repeatMonthDay,
                        createdAt = now
                    )
                )
            }

            oldPlannedDate = existing?.plannedDate
            wasNew = existing == null

            // 编辑时撤销旧的待办提醒；已触发通知一并关闭，旧记录保留为历史。
            if (existing != null) {
                val oldReminders = dao.getRemindersForEntity(id)
                for (rem in oldReminders) {
                    if (rem.kind == ReminderKind.TASK || rem.kind == ReminderKind.TASK_FOLLOWUP) {
                        if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                            core.cancelReminder(rem, "EDIT", cancelNotification = true)
                        } else if (rem.status == ReminderStatus.FIRED) {
                            core.notifier.cancelReminderNotification(rem.id)
                        }
                    }
                }
            }

            val learnedRepeat = repeatType != RepeatType.NONE
            val task = if (existing != null) {
                existing.copy(
                    title = title,
                    notes = draft.notes.trim(),
                    categoryId = draft.categoryId,
                    priority = draft.priority.coerceIn(0, 2),
                    pinned = draft.pinned,
                    plannedDate = draft.plannedDate,
                    deadlineAt = draft.deadlineAt,
                    archived = false,
                    seriesId = if (learnedRepeat) seriesId else null,
                    repeatType = repeatType,
                    repeatDaysMask = repeatDaysMask,
                    repeatAfterDays = repeatAfterDays,
                    repeatMonthDay = repeatMonthDay,
                    followUpEnabled = draft.followUpEnabled,
                    followUpMinutes = 15,
                    followUpMax = 3,
                    updatedAt = now,
                    version = existing.version + 1
                )
            } else {
                TaskEntity(
                    id = id,
                    title = title,
                    notes = draft.notes.trim(),
                    categoryId = draft.categoryId,
                    priority = draft.priority.coerceIn(0, 2),
                    pinned = draft.pinned,
                    plannedDate = draft.plannedDate,
                    deadlineAt = draft.deadlineAt,
                    completed = false,
                    archived = false,
                    skipped = false,
                    seriesId = if (learnedRepeat) seriesId else null,
                    repeatType = repeatType,
                    repeatDaysMask = repeatDaysMask,
                    repeatAfterDays = repeatAfterDays,
                    repeatMonthDay = repeatMonthDay,
                    followUpEnabled = draft.followUpEnabled,
                    followUpMinutes = 15,
                    followUpMax = 3,
                    createdAt = now,
                    updatedAt = now,
                    version = 1
                )
            }
            dao.upsertTask(task)

            dao.deleteSubtasksForTask(id)
            val subInserts = draft.subtasks.mapIndexedNotNull { index, sub ->
                val subTitle = sub.title.trim()
                if (subTitle.isEmpty()) null else SubtaskEntity(
                    id = sub.id ?: core.newId(),
                    taskId = id,
                    title = subTitle,
                    completed = sub.completed,
                    completedAt = if (sub.completed) now else null,
                    sortOrder = index
                )
            }
            if (subInserts.isNotEmpty()) dao.insertSubtasks(subInserts)

            for (triggerAt in normalizedReminders) {
                val reminder = ReminderEntity(
                    id = core.newId(),
                    kind = ReminderKind.TASK,
                    entityId = id,
                    triggerAt = triggerAt,
                    originalTriggerAt = triggerAt,
                    status = ReminderStatus.PENDING,
                    label = title,
                    createdAt = now,
                    updatedAt = now
                )
                dao.upsertReminder(reminder)
                newReminders.add(reminder)
            }
            savedTask = task

            if (draft.plannedDate == null) {
                movedToInbox = existing == null || existing.plannedDate != null
            } else if (draft.plannedDate != today && (existing == null || existing.plannedDate == today)) {
                movedToDate = draft.plannedDate
            }
        }

        var scheduledCount = 0
        var anyExactFallback = false
        for (rem in newReminders) {
            val outcome = core.registerReminder(rem)
            if (outcome.success) scheduledCount++
            if (!outcome.exact) anyExactFallback = true
        }
        val hasFuture = newReminders.isNotEmpty()
        val notificationsDisabled = hasFuture && !core.notifier.notificationsAllowed()
        return TaskSaveResult(
            saved = true,
            taskId = savedTask?.id,
            notificationsDisabled = notificationsDisabled,
            exactUnavailable = hasFuture && !notificationsDisabled && (anyExactFallback || !core.scheduler.canScheduleExact()),
            scheduledCount = scheduledCount,
            movedToDate = movedToDate,
            movedToInbox = movedToInbox
        )
    }

    suspend fun setSubtaskCompleted(taskId: String, subtaskId: String, completed: Boolean): SubtaskEntity? {
        val sub = dao.getSubtasks(taskId).firstOrNull { it.id == subtaskId } ?: return null
        val updated = sub.copy(completed = completed, completedAt = if (completed) core.now() else null)
        dao.upsertSubtask(updated)
        return updated
    }

    private suspend fun spawnNextTask(
        source: TaskEntity,
        series: TaskSeriesEntity,
        baseReminders: List<ReminderEntity>,
        now: Long,
        completionDay: Long
    ): Pair<TaskEntity, List<ReminderEntity>>? {
        val nextDate = nextRepeatDate(series.toRule(), source.plannedDate, completionDay) ?: return null
        val anchorDay = source.plannedDate ?: completionDay
        val shift = dayStartMillis(nextDate) - dayStartMillis(anchorDay)
        val nextId = core.newId()
        val next = source.copy(
            id = nextId,
            plannedDate = nextDate,
            deadlineAt = source.deadlineAt?.let { it + shift },
            completed = false,
            completedAt = null,
            archived = false,
            skipped = false,
            seriesId = source.seriesId,
            repeatType = series.repeatType,
            repeatDaysMask = series.repeatDaysMask,
            repeatAfterDays = series.repeatAfterDays,
            repeatMonthDay = series.repeatMonthDay,
            generatedFromTaskId = source.id,
            generatedNextTaskId = null,
            completedSubtaskBackup = null,
            createdAt = now,
            updatedAt = now,
            version = 1
        )
        dao.upsertTask(next)
        val oldSubs = dao.getSubtasks(source.id)
        if (oldSubs.isNotEmpty()) {
            dao.insertSubtasks(
                oldSubs.mapIndexed { index, sub ->
                    SubtaskEntity(
                        id = core.newId(),
                        taskId = nextId,
                        title = sub.title,
                        completed = false,
                        completedAt = null,
                        sortOrder = index
                    )
                }
            )
        }
        val reminders = baseReminders
            .filter { it.kind == ReminderKind.TASK && it.status != ReminderStatus.CANCELLED }
            .map { it.originalTriggerAt + shift }
            .filter { it > now + 500L }
            .distinctBy { it / 60_000L }
            .sorted()
            .map { trigger ->
                ReminderEntity(
                    id = core.newId(),
                    kind = ReminderKind.TASK,
                    entityId = nextId,
                    triggerAt = trigger,
                    originalTriggerAt = trigger,
                    status = ReminderStatus.PENDING,
                    label = next.title,
                    createdAt = now,
                    updatedAt = now
                )
            }
        if (reminders.isNotEmpty()) dao.upsertReminders(reminders)
        return next to reminders
    }

    /**
     * 完成一个待办实例。重复任务按系列规则生成下一次独立实例；
     * 若仍有未完成子任务且 [completeSubtasks] 为 false，拒绝执行并交由界面确认。
     */
    suspend fun completeTask(
        taskId: String,
        completeSubtasks: Boolean = false,
        cancelFutureBlocks: Boolean = false
    ): CompleteOutcome? {
        val now = core.now()
        val today = todayEpochDay(now)
        var outcome: CompleteOutcome? = null
        val nextReminders = mutableListOf<ReminderEntity>()
        db.withTransaction {
            val fresh = dao.getTask(taskId) ?: return@withTransaction
            if (fresh.completed) return@withTransaction
            val subtasks = dao.getSubtasks(taskId)
            if (subtasks.any { !it.completed } && !completeSubtasks) return@withTransaction

            val allReminders = dao.getRemindersForEntity(taskId)
            val baseTaskReminders = allReminders.filter {
                it.kind == ReminderKind.TASK && it.status != ReminderStatus.CANCELLED
            }
            for (rem in allReminders) {
                if (rem.kind != ReminderKind.TASK && rem.kind != ReminderKind.TASK_FOLLOWUP) continue
                if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                    core.cancelReminder(rem, "COMPLETE", cancelNotification = true)
                } else if (rem.status == ReminderStatus.FIRED) {
                    core.notifier.cancelReminderNotification(rem.id)
                }
            }

            // 勾完全部子任务时一并完成；撤销时按此备份恢复原先已经勾选的项。
            val previouslyCompleted = subtasks.filter { it.completed }.joinToString(",") { it.id }
            val freshSubs = dao.getSubtasks(taskId)
            dao.insertSubtasks(
                freshSubs.map {
                    if (it.completed) it else it.copy(completed = true, completedAt = now)
                }
            )

            var generatedNext: TaskEntity? = null
            val linkedNext = fresh.generatedNextTaskId?.let { dao.getTask(it) }
            if (fresh.seriesId != null && linkedNext == null) {
                val series = dao.getSeries(fresh.seriesId)
                if (series != null) {
                    val spawn = spawnNextTask(fresh, series, baseTaskReminders, now, today)
                    if (spawn != null) {
                        generatedNext = spawn.first
                        nextReminders.addAll(spawn.second)
                    }
                }
            }

            // 提前完成待办：未来关联规划默认保留为独立安排，或按用户选择一并取消。
            val futureBlocks = dao.getBlocksForTask(taskId).filter {
                it.endAt > now && it.status != BlockStatus.FINISHED && it.status != BlockStatus.SKIPPED
            }
            for (block in futureBlocks) {
                if (cancelFutureBlocks) {
                    val session = dao.getLatestPlanSession(block.id)
                    if (session != null && session.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED, TimerStatus.AWAITING_NEXT)) {
                        dao.upsertTimerSession(
                            session.copy(status = TimerStatus.STOPPED, updatedAt = now, finishedAt = now)
                        )
                        core.notifier.cancelOngoingNotification(session.id)
                    }
                    core.cancelActiveForEntity(block.id, "TASK_CANCELED", cancelNotifications = true)
                    dao.deleteBlockById(block.id)
                    core.logExecution("BLOCK", block.id, block.title, "CANCELED_BY_TASK", now, detail = "提前完成待办「${fresh.title}」时取消未来规划")
                } else {
                    dao.upsertBlock(block.copy(linkedTaskId = null, version = block.version + 1, updatedAt = now))
                    core.logExecution("BLOCK", block.id, block.title, "DETACHED_BY_TASK", now, detail = "关联待办「${fresh.title}」已提前完成，保留为独立安排")
                }
            }

            val completed = fresh.copy(
                completed = true,
                completedAt = now,
                archived = false,
                completedSubtaskBackup = previouslyCompleted,
                generatedNextTaskId = generatedNext?.id ?: fresh.generatedNextTaskId,
                updatedAt = now,
                version = fresh.version + 1
            )
            dao.upsertTask(completed)
            core.logExecution(
                entityType = "TASK",
                entityId = taskId,
                title = fresh.title,
                event = "COMPLETE",
                at = now,
                plannedMs = fresh.deadlineAt?.let { max(0L, it - fresh.createdAt) },
                detail = buildString {
                    append("完成待办实例")
                    if (generatedNext != null) append("；已生成下一次：${generatedNext.title}（${generatedNext.plannedDate}）")
                    if (futureBlocks.isNotEmpty()) append(if (cancelFutureBlocks) "；取消 ${futureBlocks.size} 个未来规划" else "；${futureBlocks.size} 个未来规划保留为独立安排")
                }
            )
            outcome = CompleteOutcome(
                taskId = taskId,
                title = fresh.title,
                generatedNextId = generatedNext?.id,
                generatedNextDate = generatedNext?.plannedDate,
                generatedNextTitle = generatedNext?.title
            )
        }
        for (rem in nextReminders) core.registerReminder(rem)
        return outcome
    }

    private suspend fun uncomplete(taskId: String, removeGenerated: Boolean): Boolean {
        val now = core.now()
        val revived = mutableListOf<ReminderEntity>()
        var changed = false
        db.withTransaction {
            val task = dao.getTask(taskId) ?: return@withTransaction
            if (!task.completed) return@withTransaction
            if (removeGenerated) {
                val nextId = task.generatedNextTaskId
                if (nextId != null) {
                    val next = dao.getTask(nextId)
                    if (next != null && next.generatedFromTaskId == taskId) {
                        for (rem in dao.getRemindersForEntity(nextId)) {
                            if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                                core.scheduler.cancel(rem)
                            }
                            core.notifier.cancelReminderNotification(rem.id)
                        }
                        dao.deleteRemindersForEntity(nextId)
                        dao.deleteTaskById(nextId)
                        core.logExecution("TASK", nextId, next.title, "REMOVE_GENERATED", now, detail = "撤销完成时移除自动生成的下一次实例")
                    }
                }
            }
            val backupIds = task.completedSubtaskBackup?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
            val subs = dao.getSubtasks(taskId)
            dao.insertSubtasks(
                subs.map {
                    val wasDone = it.id in backupIds
                    it.copy(completed = wasDone, completedAt = if (wasDone) (it.completedAt ?: now) else null)
                }
            )
            val restored = task.copy(
                completed = false,
                completedAt = null,
                completedSubtaskBackup = null,
                generatedNextTaskId = if (removeGenerated) null else task.generatedNextTaskId,
                updatedAt = now,
                version = task.version + 1
            )
            dao.upsertTask(restored)
            if (restored.plannedDate != null && restored.plannedDate < todayEpochDay(now) && restored.archived) {
                dao.upsertTask(restored.copy(archived = false))
            }
            val canceledByComplete = dao.getRemindersForEntity(taskId).filter {
                it.kind == ReminderKind.TASK && it.status == ReminderStatus.CANCELLED && it.cancelReason == "COMPLETE"
            }
            for (rem in canceledByComplete) {
                val original = rem.originalTriggerAt
                if (original > now + 500L) {
                    val rev = rem.copy(
                        status = ReminderStatus.PENDING,
                        triggerAt = original,
                        version = rem.version + 1,
                        firedAt = null,
                        notifyResult = null,
                        cancelReason = null,
                        snoozeCount = 0,
                        chainCount = 0,
                        updatedAt = now
                    )
                    dao.upsertReminder(rev)
                    revived.add(rev)
                }
            }
            core.logExecution("TASK", taskId, task.title, if (removeGenerated) "UNDO_COMPLETE" else "RESTORE_COMPLETED", now, detail = "恢复为待完成；仅恢复仍有效的未来提醒")
            changed = true
        }
        for (rem in revived) core.registerReminder(rem)
        return changed
    }

    suspend fun undoComplete(taskId: String): Boolean = uncomplete(taskId, removeGenerated = true)

    suspend fun restoreCompleted(taskId: String): Boolean = uncomplete(taskId, removeGenerated = false)

    /** 跳过重复事项的本次实例：不计入完成数，保留下一次实例。 */
    suspend fun skipRecurring(taskId: String): CompleteOutcome? {
        val now = core.now()
        val today = todayEpochDay(now)
        var outcome: CompleteOutcome? = null
        val nextReminders = mutableListOf<ReminderEntity>()
        db.withTransaction {
            val task = dao.getTask(taskId) ?: return@withTransaction
            if (task.completed || task.archived || task.seriesId == null) return@withTransaction
            val series = dao.getSeries(task.seriesId) ?: return@withTransaction
            val allReminders = dao.getRemindersForEntity(taskId)
            val base = allReminders.filter { it.kind == ReminderKind.TASK && it.status != ReminderStatus.CANCELLED }
            for (rem in allReminders) {
                if (rem.kind != ReminderKind.TASK && rem.kind != ReminderKind.TASK_FOLLOWUP) continue
                if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                    core.cancelReminder(rem, "SKIP", cancelNotification = true)
                } else if (rem.status == ReminderStatus.FIRED) {
                    core.notifier.cancelReminderNotification(rem.id)
                }
            }
            val generated = spawnNextTask(task, series, base, now, today)
            if (generated != null) nextReminders.addAll(generated.second)
            val skipped = task.copy(
                skipped = true,
                archived = true,
                generatedNextTaskId = generated?.first?.id,
                updatedAt = now,
                version = task.version + 1
            )
            dao.upsertTask(skipped)
            core.logExecution("TASK", taskId, task.title, "SKIP_OCCURRENCE", now, detail = "跳过本次，不计入完成数" + (generated?.first?.let { "；下一次 ${it.plannedDate}" } ?: ""))
            outcome = CompleteOutcome(
                taskId = taskId,
                title = task.title,
                generatedNextId = generated?.first?.id,
                generatedNextDate = generated?.first?.plannedDate,
                generatedNextTitle = generated?.first?.title
            )
        }
        for (rem in nextReminders) core.registerReminder(rem)
        return outcome
    }

    /** 清除计划日、截止时间及提醒，将待办移入收集箱，不删除记录本身。 */
    suspend fun cancelTaskSchedule(taskId: String): Boolean {
        val now = core.now()
        var ok = false
        db.withTransaction {
            val task = dao.getTask(taskId) ?: return@withTransaction
            if (task.completed || task.archived) return@withTransaction
            core.cancelActiveForEntity(taskId, "EDIT", ReminderKind.taskKinds, cancelNotifications = true)
            dao.upsertTask(
                task.copy(
                    plannedDate = null,
                    deadlineAt = null,
                    updatedAt = now,
                    version = task.version + 1
                )
            )
            core.logExecution("TASK", taskId, task.title, "CANCEL_SCHEDULE", now, detail = "取消计划与截止安排，移入收集箱")
            ok = true
        }
        return ok
    }

    suspend fun archiveTask(taskId: String): Boolean {
        val now = core.now()
        var ok = false
        db.withTransaction {
            val task = dao.getTask(taskId) ?: return@withTransaction
            if (task.archived) return@withTransaction
            core.cancelActiveForEntity(taskId, "ARCHIVE", ReminderKind.taskKinds, cancelNotifications = true)
            dao.upsertTask(task.copy(archived = true, updatedAt = now, version = task.version + 1))
            core.logExecution("TASK", taskId, task.title, "ARCHIVE", now, detail = if (task.completed) "归档已完成事项，保留历史" else "归档未完成事项并停止后续提醒")
            ok = true
        }
        return ok
    }

    suspend fun restoreArchived(taskId: String): Boolean {
        val now = core.now()
        var ok = false
        db.withTransaction {
            val task = dao.getTask(taskId) ?: return@withTransaction
            if (!task.archived) return@withTransaction
            val restored = task.copy(archived = false, skipped = false, updatedAt = now, version = task.version + 1)
            dao.upsertTask(restored)
            core.logExecution("TASK", taskId, task.title, "RESTORE_ARCHIVE", now, detail = "从归档恢复到${if (task.completed) "已完成" else "待完成"}")
            ok = true
        }
        return ok
    }

    suspend fun deleteTask(taskId: String, futureInstances: Boolean = false): Int {
        val now = core.now()
        var deletedCount = 0
        db.withTransaction {
            val task = dao.getTask(taskId) ?: return@withTransaction
            val targets = if (futureInstances && task.seriesId != null) {
                val origin = task.plannedDate
                dao.getTasksInSeries(task.seriesId).filter {
                    if (origin == null) true else (it.plannedDate ?: Long.MIN_VALUE) >= origin
                }.ifEmpty { listOf(task) }
            } else listOf(task)
            for (target in targets.distinctBy { it.id }) {
                for (rem in dao.getRemindersForEntity(target.id)) {
                    if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                        core.cancelReminder(rem, "DELETE", cancelNotification = true)
                    } else {
                        core.notifier.cancelReminderNotification(rem.id)
                    }
                }
                // 删除待办时，未来关联规划保留为独立安排，避免误删用户的时间安排。
                for (block in dao.getBlocksForTask(target.id)) {
                    if (block.endAt > now && block.status != BlockStatus.FINISHED && block.status != BlockStatus.SKIPPED) {
                        dao.upsertBlock(block.copy(linkedTaskId = null, version = block.version + 1, updatedAt = now))
                    }
                }
                dao.deleteRemindersForEntity(target.id)
                dao.deleteTaskById(target.id)
                core.logExecution("TASK", target.id, target.title, "DELETE", now, detail = "删除待办及未触发提醒")
                deletedCount++
            }
            if (task.seriesId != null && dao.getTasksInSeries(task.seriesId).isEmpty()) {
                dao.deleteSeries(task.seriesId)
            }
        }
        return deletedCount
    }

    /** 行内右滑「延后」：有未来提醒则整体后移，没有则新建一次稍后提醒；截止时间不变。 */
    suspend fun snoozeTask(taskId: String, minutes: Int): Boolean {
        val now = core.now()
        val snoozeMs = minutes.coerceAtLeast(1) * 60_000L
        var changed = false
        val toSchedule = mutableListOf<ReminderEntity>()
        db.withTransaction {
            val task = dao.getTask(taskId) ?: return@withTransaction
            if (task.completed || task.archived || task.skipped) return@withTransaction
            val active = dao.getRemindersForEntity(taskId).filter {
                it.kind in ReminderKind.taskKinds && it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)
            }
            val future = active.filter { it.kind == ReminderKind.TASK && it.triggerAt > now + 500L }.minByOrNull { it.triggerAt }
            if (future != null) {
                core.scheduler.cancel(future)
                val updated = future.copy(
                    triggerAt = now + snoozeMs,
                    snoozeCount = future.snoozeCount + 1,
                    version = future.version + 1,
                    status = ReminderStatus.PENDING,
                    cancelReason = null,
                    updatedAt = now
                )
                dao.upsertReminder(updated)
                core.logReminder(updated, "SNOOZE_TASK", "user_swipe", detail = "从 ${future.triggerAt} 延后到 ${updated.triggerAt}；只修改提醒")
                toSchedule.add(updated)
            } else {
                val rem = ReminderEntity(
                    id = core.newId(),
                    kind = ReminderKind.TASK,
                    entityId = taskId,
                    triggerAt = now + snoozeMs,
                    originalTriggerAt = now + snoozeMs,
                    status = ReminderStatus.PENDING,
                    label = task.title,
                    snoozeCount = 1,
                    createdAt = now,
                    updatedAt = now
                )
                dao.upsertReminder(rem)
                core.logReminder(rem, "SNOOZE_TASK", "user_swipe", detail = "没有未来提醒，新建稍后提醒；截止时间不变")
                toSchedule.add(rem)
            }
            changed = true
        }
        for (rem in toSchedule) core.registerReminder(rem)
        return changed
    }

    suspend fun moveInboxToToday(now: Long = core.now()): Int {
        val today = todayEpochDay(now)
        var created = 0
        db.withTransaction {
            val inbox = dao.getTasks().filter { !it.completed && !it.archived && !it.skipped && it.plannedDate == null }
            for (task in inbox) {
                dao.upsertTask(task.copy(plannedDate = today, updatedAt = now, version = task.version + 1))
                created++
            }
        }
        return created
    }

    // ---------------- 批量操作 ----------------

    suspend fun batchComplete(taskIds: Collection<String>): Int {
        var count = 0
        for (id in taskIds.toSet()) {
            if (completeTask(id, completeSubtasks = true, cancelFutureBlocks = false) != null) count++
        }
        return count
    }

    suspend fun batchSetCategory(taskIds: Collection<String>, categoryId: String?): Int {
        val now = core.now()
        var count = 0
        db.withTransaction {
            for (id in taskIds.toSet()) {
                val task = dao.getTask(id) ?: continue
                if (task.categoryId == categoryId) continue
                dao.upsertTask(task.copy(categoryId = categoryId, updatedAt = now, version = task.version + 1))
                count++
            }
        }
        return count
    }

    /**
     * 批量改期：更新计划日，同时保持提醒和截止在一天中的时刻，整体平移。
     * 过去的提醒不重新登记；重复任务只调整当前实例，不改变系列规则。
     */
    suspend fun batchReschedule(taskIds: Collection<String>, newDate: Long?): Int {
        val now = core.now()
        var count = 0
        val toRegister = mutableListOf<ReminderEntity>()
        db.withTransaction {
            for (id in taskIds.toSet()) {
                val task = dao.getTask(id) ?: continue
                val oldDate = task.plannedDate
                val shift = if (newDate != null && oldDate != null) {
                    dayStartMillis(newDate) - dayStartMillis(oldDate)
                } else if (newDate != null) {
                    dayStartMillis(newDate) - dayStartMillis(todayEpochDay(now))
                } else 0L
                val activeReminders = dao.getRemindersForEntity(id).filter {
                    it.kind in ReminderKind.taskKinds && it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)
                }
                val reminderOffsets = activeReminders.filter { it.kind == ReminderKind.TASK }
                    .map { it.originalTriggerAt + shift }
                for (rem in activeReminders) {
                    core.cancelReminder(rem, "RESCHEDULE", cancelNotification = true)
                }
                val newDeadline = when {
                    task.deadlineAt == null -> null
                    newDate == null -> null
                    oldDate != null -> task.deadlineAt + shift
                    else -> {
                        // 原本没有计划日：把截止时刻保留到新日期。
                        val oldDow = java.time.Instant.ofEpochMilli(task.deadlineAt).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                        val newDayStart = dayStartMillis(newDate)
                        newDayStart + java.time.Duration.between(java.time.LocalTime.MIDNIGHT, oldDow).toMillis()
                    }
                }
                val updated = task.copy(
                    plannedDate = newDate,
                    deadlineAt = newDeadline,
                    updatedAt = now,
                    version = task.version + 1
                )
                dao.upsertTask(updated)
                if (newDate != null) {
                    val next = reminderOffsets
                        .filter { it > now + 500L }
                        .distinctBy { it / 60_000L }
                    for (trigger in next) {
                        val rem = ReminderEntity(
                            id = core.newId(),
                            kind = ReminderKind.TASK,
                            entityId = id,
                            triggerAt = trigger,
                            originalTriggerAt = trigger,
                            status = ReminderStatus.PENDING,
                            label = updated.title,
                            createdAt = now,
                            updatedAt = now
                        )
                        dao.upsertReminder(rem)
                        toRegister.add(rem)
                    }
                }
                core.logExecution("TASK", id, updated.title, "BATCH_RESCHEDULE", now, detail = if (newDate == null) "移入收集箱并取消提醒" else "改期到 ${newDate}，计划日与已有提醒整体平移")
                count++
            }
        }
        for (rem in toRegister) core.registerReminder(rem)
        return count
    }

    suspend fun batchDelete(taskIds: Collection<String>): Int {
        var count = 0
        for (id in taskIds.toSet()) count += deleteTask(id, futureInstances = false)
        return count
    }

    suspend fun clearAllDataForDebugOnly() = Unit
}
