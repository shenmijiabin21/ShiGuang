package com.shiguang.app.data

import androidx.room.withTransaction
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TemplateEntity
import com.shiguang.app.data.db.TemplateItemEntity
import com.shiguang.app.data.db.TimeBlockEntity
import com.shiguang.app.data.db.TimerSessionEntity
import com.shiguang.app.domain.BlockRepeat
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.MINUTE_MS
import com.shiguang.app.domain.PlanSlot
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.blockRepeatOccurrenceDays
import com.shiguang.app.domain.blockRepeatLabel
import com.shiguang.app.domain.dayStartMillis
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.domain.findNextFreeGap
import com.shiguang.app.domain.findPlanConflicts
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.nextDayStartMillis
import com.shiguang.app.domain.planFlexibleShift
import com.shiguang.app.domain.timerRemainingMs
import kotlinx.coroutines.flow.first
import kotlin.math.max

class BlockRepository(private val core: RepoCore) {
    private val dao get() = core.dao
    private val db get() = core.db

    private fun TimeBlockEntity.toSlot() = PlanSlot(
        id = id,
        title = title,
        startAt = startAt,
        endAt = endAt,
        fixed = fixed,
        status = status
    )

    private fun PlanSlot.toConflict() = BlockConflict(id, title, startAt, endAt, fixed)

    private fun uniqueUpdatedAt(previous: Long): Long = max(core.now(), previous + 1)

    private suspend fun createRemindersForBlock(
        block: TimeBlockEntity,
        now: Long,
        onlyKinds: Set<String>? = null
    ): List<ReminderEntity> {
        val result = mutableListOf<ReminderEntity>()
        fun add(kind: String, triggerAt: Long, label: String) {
            if (triggerAt <= now + 300L) return
            result.add(
                ReminderEntity(
                    id = core.newId(),
                    kind = kind,
                    entityId = block.id,
                    triggerAt = triggerAt,
                    originalTriggerAt = triggerAt,
                    status = ReminderStatus.PENDING,
                    label = label,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        if (onlyKinds == null || ReminderKind.BLOCK_PRE in onlyKinds) {
            if (block.remindBeforeMinutes > 0) {
                add(ReminderKind.BLOCK_PRE, block.startAt - block.remindBeforeMinutes * MINUTE_MS, "提前 ${block.remindBeforeMinutes} 分钟")
            }
        }
        if (onlyKinds == null || ReminderKind.BLOCK_START in onlyKinds) {
            if (block.remindStart) add(ReminderKind.BLOCK_START, block.startAt, "规划开始")
        }
        if (onlyKinds == null || ReminderKind.BLOCK_END in onlyKinds) {
            // 结束提醒关闭时，已开始的规划仍登记一条静默结束事件，用于把规划标记为待确认并结束计时。
            val silentEnd = !block.remindEnd && block.status in setOf(BlockStatus.RUNNING, BlockStatus.PAUSED)
            if (block.remindEnd || silentEnd) {
                add(ReminderKind.BLOCK_END, block.endAt, if (silentEnd) "silent_end" else "规划结束")
            }
        }
        if (result.isNotEmpty()) dao.upsertReminders(result)
        return result
    }

    private suspend fun cancelBlockRemindersInTx(blockId: String, reason: String, cancelNotifications: Boolean = false) {
        core.cancelActiveForEntity(blockId, reason, ReminderKind.blockKinds, cancelNotifications)
    }

    private suspend fun rescheduleBlockInTx(
        block: TimeBlockEntity,
        now: Long,
        onlyKinds: Set<String>? = null
    ): List<ReminderEntity> {
        val active = dao.getRemindersForEntity(block.id).filter {
            it.status == ReminderStatus.PENDING || it.status == ReminderStatus.SCHEDULED
        }
        for (rem in active) {
            if (onlyKinds == null || rem.kind in onlyKinds) {
                core.cancelReminder(rem, "RESCHEDULE")
            }
        }
        return createRemindersForBlock(block, now, onlyKinds)
    }

    suspend fun saveBlock(
        draft: BlockDraft,
        allowOverlap: Boolean = false,
        moveToNextGap: Boolean = false
    ): BlockSaveOutcome {
        val title = draft.title.trim()
        if (title.isEmpty()) return BlockSaveOutcome("ERROR", error = "标题不能为空")
        if (draft.endAt <= draft.startAt) return BlockSaveOutcome("ERROR", error = "结束时间必须晚于开始时间")
        val now = core.now()
        val existingAll = dao.getBlocks()
        val duration = draft.endAt - draft.startAt
        var startAt = draft.startAt
        var endAt = draft.endAt
        val allSlots = existingAll.map { it.toSlot() }
        var movedToStart: Long? = null
        if (moveToNextGap) {
            startAt = findNextFreeGap(allSlots, startAt, duration, draft.id)
            endAt = startAt + duration
            movedToStart = startAt
        }
        val initialConflicts = findPlanConflicts(allSlots, startAt, endAt, draft.id)
        if (initialConflicts.isNotEmpty() && !allowOverlap) {
            return BlockSaveOutcome("CONFLICT", conflicts = initialConflicts.map { it.toConflict() }, movedToStartAt = movedToStart)
        }

        val existing = draft.id?.let { dao.getBlock(it) }
        val replaceFuture = existing != null && existing.seriesId != null && draft.editScope == "FUTURE"
        val singleSeriesEdit = existing != null && existing.seriesId != null && !replaceFuture
        val repeatType = if (singleSeriesEdit) existing!!.repeatType else draft.repeatType.ifBlank { BlockRepeat.NONE }
        val repeatMask = if (singleSeriesEdit) existing!!.repeatDaysMask else draft.repeatDaysMask
        val seriesId: String? = when {
            repeatType == BlockRepeat.NONE -> null
            replaceFuture -> core.newId()
            existing?.seriesId != null -> existing.seriesId
            else -> existing?.id ?: core.newId()
        }
        val originDate = epochDayOf(startAt)
        val newBlocks = mutableListOf<TimeBlockEntity>()
        val newReminders = mutableListOf<ReminderEntity>()
        var skippedConflicts = 0

        db.withTransaction {
            var working = existingAll
            if (replaceFuture && existing?.seriesId != null) {
                val toDelete = dao.getBlocksInSeries(existing.seriesId).filter { it.startAt >= existing.startAt }
                for (block in toDelete) {
                    cancelBlockRemindersInTx(block.id, "EDIT", cancelNotifications = true)
                    stopPlanSessionIfActive(block.id, now)
                    dao.deleteBlockById(block.id)
                }
                working = working.filter { w -> toDelete.none { it.id == w.id } }
            }
            val slots = working.map { it.toSlot() }.toMutableList()
            val newSeriesId = if (repeatType == BlockRepeat.NONE) null else seriesId
            val templateBase = existing?.takeIf { !replaceFuture }
            val baseBlock = TimeBlockEntity(
                id = existing?.id ?: core.newId(),
                title = title,
                startAt = startAt,
                endAt = endAt,
                categoryId = draft.categoryId,
                linkedTaskId = draft.linkedTaskId,
                fixed = draft.fixed,
                status = BlockStatus.PLANNED,
                version = (existing?.version ?: 0) + 1,
                templateSourceId = templateBase?.templateSourceId,
                templateOccurrenceKey = templateBase?.templateOccurrenceKey,
                seriesId = newSeriesId,
                repeatType = repeatType,
                repeatDaysMask = if (repeatType == BlockRepeat.WEEKLY) repeatMask else 0,
                repeatOriginDate = if (repeatType != BlockRepeat.NONE) originDate else null,
                remindBeforeMinutes = draft.remindBeforeMinutes.coerceAtLeast(0),
                remindStart = draft.remindStart,
                remindEnd = draft.remindEnd,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )

            if (existing != null && !replaceFuture) {
                // 取消旧提醒与旧通知，保留同一条规划实例。
                cancelBlockRemindersInTx(existing.id, "EDIT", cancelNotifications = true)
                if (existing.seriesId != null && !singleSeriesEdit) {
                    // 从单次规划转为重复规则时，新建重复序列 ID。
                }
            }

            val first = baseBlock
            // 如果已有实例原本不是重复任务、现在开启重复，用已有实例 ID 作为系列 ID。
            val resolvedFirst = if (repeatType != BlockRepeat.NONE && existing != null && !replaceFuture && existing.seriesId == null) {
                first.copy(seriesId = existing.id)
            } else first
            val firstId = resolvedFirst.id
            // 单次系列编辑保留原有计划时间与标题外的信息，除用户明确改动的字段。
            dao.upsertBlock(resolvedFirst)
            newBlocks.add(resolvedFirst)
            slots.removeAll { it.id == firstId }
            slots.add(resolvedFirst.toSlot())
            val firstReminders = createRemindersForBlock(resolvedFirst, now)
            newReminders.addAll(firstReminders)

            // 只有新建、切换系列或把单次规划改为重复时才批量生成未来实例。
            if (repeatType != BlockRepeat.NONE && (existing == null || replaceFuture || existing.seriesId == null)) {
                val occurrenceDays = blockRepeatOccurrenceDays(
                    type = repeatType,
                    daysMask = repeatMask,
                    firstEpochDay = originDate,
                    horizonDays = 30
                )
                val originDayStart = dayStartMillis(originDate)
                for (day in occurrenceDays) {
                    if (day == originDate) continue
                    val occurrenceStart = dayStartMillis(day) + (startAt - originDayStart)
                    val occurrenceEnd = occurrenceStart + duration
                    if (findPlanConflicts(slots, occurrenceStart, occurrenceEnd).isNotEmpty() && !allowOverlap) {
                        skippedConflicts++
                        continue
                    }
                    val block = TimeBlockEntity(
                        id = core.newId(),
                        title = title,
                        startAt = occurrenceStart,
                        endAt = occurrenceEnd,
                        categoryId = draft.categoryId,
                        linkedTaskId = draft.linkedTaskId,
                        fixed = draft.fixed,
                        status = BlockStatus.PLANNED,
                        version = 1,
                        seriesId = resolvedFirst.seriesId,
                        repeatType = repeatType,
                        repeatDaysMask = if (repeatType == BlockRepeat.WEEKLY) repeatMask else 0,
                        repeatOriginDate = originDate,
                        remindBeforeMinutes = draft.remindBeforeMinutes.coerceAtLeast(0),
                        remindStart = draft.remindStart,
                        remindEnd = draft.remindEnd,
                        createdAt = now,
                        updatedAt = now
                    )
                    dao.upsertBlock(block)
                    slots.add(block.toSlot())
                    newBlocks.add(block)
                    newReminders.addAll(createRemindersForBlock(block, now))
                }
            }
        }

        var scheduledCount = 0
        var anyInexact = false
        for (rem in newReminders) {
            val out = core.registerReminder(rem)
            if (out.success) scheduledCount++
            if (!out.exact) anyInexact = true
        }
        val hasReminders = newReminders.isNotEmpty()
        val notificationsDisabled = hasReminders && !core.notifier.notificationsAllowed()
        return BlockSaveOutcome(
            status = "SAVED",
            blockId = newBlocks.firstOrNull()?.id,
            createdCount = newBlocks.size,
            skippedConflicts = skippedConflicts,
            notificationsDisabled = notificationsDisabled,
            exactUnavailable = hasReminders && !notificationsDisabled && (anyInexact || !core.scheduler.canScheduleExact()),
            movedToStartAt = movedToStart
        )
    }

    private suspend fun stopPlanSessionIfActive(blockId: String, now: Long) {
        val session = dao.getLatestPlanSession(blockId) ?: return
        if (session.status == TimerStatus.RUNNING || session.status == TimerStatus.PAUSED || session.status == TimerStatus.AWAITING_NEXT) {
            dao.upsertTimerSession(session.copy(status = TimerStatus.STOPPED, updatedAt = max(now, session.updatedAt + 1), finishedAt = now))
        }
        core.notifier.cancelOngoingNotification(session.id)
    }

    // ---------------- 开始 / 暂停 / 恢复 / 延长 / 结束 ----------------

    suspend fun startBlock(blockId: String): Boolean {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val bootId = core.bootCount()
        var startedSession: TimerSessionEntity? = null
        val newReminders = mutableListOf<ReminderEntity>()
        db.withTransaction {
            val block = dao.getBlock(blockId) ?: return@withTransaction
            if (block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED) return@withTransaction
            if (block.endAt <= now) return@withTransaction
            val previous = dao.getLatestPlanSession(blockId)
            if (block.status == BlockStatus.RUNNING && previous?.status == TimerStatus.RUNNING) {
                startedSession = previous
                return@withTransaction
            }
            // 开始执行后，不再需要已经排队的开始/提前提醒。
            for (rem in dao.getRemindersForEntity(blockId)) {
                if (rem.kind != ReminderKind.BLOCK_END && (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED)) {
                    core.cancelReminder(rem, "STARTED", cancelNotification = true)
                } else if (rem.kind != ReminderKind.BLOCK_END && rem.status == ReminderStatus.FIRED) {
                    core.notifier.cancelReminderNotification(rem.id)
                }
            }
            val remaining = block.endAt - now
            val updatedAt = uniqueUpdatedAt(previous?.updatedAt ?: 0L)
            val session = if (previous != null && previous.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED)) {
                previous.copy(
                    title = block.title,
                    linkedTaskId = block.linkedTaskId,
                    status = TimerStatus.RUNNING,
                    durationMs = block.endAt - block.startAt,
                    remainingMs = remaining,
                    endAtEpochMs = block.endAt,
                    endAtElapsedMs = elapsed + remaining,
                    startedElapsedMs = elapsed,
                    bootId = bootId,
                    finishedAt = null,
                    updatedAt = updatedAt
                )
            } else {
                TimerSessionEntity(
                    id = core.newId(),
                    mode = TimerMode.PLAN,
                    title = block.title,
                    blockId = block.id,
                    linkedTaskId = block.linkedTaskId,
                    status = TimerStatus.RUNNING,
                    durationMs = block.endAt - block.startAt,
                    remainingMs = remaining,
                    endAtEpochMs = block.endAt,
                    endAtElapsedMs = elapsed + remaining,
                    startedElapsedMs = elapsed,
                    bootId = bootId,
                    createdAt = now,
                    updatedAt = updatedAt
                )
            }
            dao.upsertTimerSession(session)
            dao.upsertBlock(block.copy(status = BlockStatus.RUNNING, version = block.version + 1, updatedAt = now))
            val hasEnd = dao.getRemindersForEntity(blockId).any {
                it.kind == ReminderKind.BLOCK_END && it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)
            }
            if (!hasEnd) {
                newReminders.addAll(createRemindersForBlock(block.copy(status = BlockStatus.RUNNING), now, setOf(ReminderKind.BLOCK_END)))
            }
            core.logExecution(
                entityType = "BLOCK",
                entityId = block.id,
                title = block.title,
                event = "START",
                at = now,
                plannedMs = block.endAt - block.startAt,
                detail = "开始执行规划计时"
            )
            startedSession = session
        }
        for (rem in newReminders) core.registerReminder(rem)
        val session = startedSession ?: return false
        val privacy = core.settings.flow.first().lockScreenPrivate
        core.notifier.notifyOngoingTimer(session, session.endAtEpochMs ?: session.createdAt, privacy, dao.getBlock(blockId)?.endAt)
        return true
    }

    suspend fun pausePlanTimer(blockId: String): Boolean {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val bootId = core.bootCount()
        var pausedSession: TimerSessionEntity? = null
        db.withTransaction {
            val block = dao.getBlock(blockId) ?: return@withTransaction
            if (block.status != BlockStatus.RUNNING) return@withTransaction
            val session = dao.getLatestPlanSession(blockId) ?: return@withTransaction
            if (session.status != TimerStatus.RUNNING) return@withTransaction
            val remaining = timerRemainingMs(session, now, elapsed, bootId)
            val updated = session.copy(
                status = TimerStatus.PAUSED,
                remainingMs = remaining,
                updatedAt = uniqueUpdatedAt(session.updatedAt)
            )
            dao.upsertTimerSession(updated)
            dao.upsertBlock(block.copy(status = BlockStatus.PAUSED, version = block.version + 1, updatedAt = now))
            if (!block.fixed) {
                // 弹性规划暂停后取消旧结束提醒，恢复时按余量重算。
                for (rem in dao.getRemindersForEntity(blockId)) {
                    if (rem.kind == ReminderKind.BLOCK_END && rem.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)) {
                        core.cancelReminder(rem, "PAUSE")
                    }
                }
            }
            core.logExecution("BLOCK", blockId, block.title, "PAUSE", now, actualMs = updated.durationMs - remaining, detail = "暂停执行，冻结余量 ${remaining / 60_000} 分钟")
            pausedSession = updated
        }
        val session = pausedSession ?: return false
        core.notifier.cancelOngoingNotification(session.id)
        return true
    }

    /**
     * 恢复规划计时。固定规划不改结束时间；弹性规划按冻结余量重算新的结束时刻，
     * 如与后续弹性事项冲突，需 allowShift=true 才会顺延，遇到固定事项直接拒绝。
     */
    suspend fun resumePlanTimer(blockId: String, allowShift: Boolean = false): BlockResumeOutcome {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val bootId = core.bootCount()
        var result = BlockResumeOutcome("ERROR", blockId, error = "无法恢复")
        var activeSession: TimerSessionEntity? = null
        val newReminders = mutableListOf<ReminderEntity>()
        db.withTransaction {
            val block = dao.getBlock(blockId) ?: return@withTransaction
            if (block.status != BlockStatus.PAUSED) {
                result = BlockResumeOutcome("ERROR", blockId, error = "当前规划不在暂停状态")
                return@withTransaction
            }
            val session = dao.getLatestPlanSession(blockId) ?: return@withTransaction
            if (session.status != TimerStatus.PAUSED) {
                result = BlockResumeOutcome("ERROR", blockId, error = "没有可恢复的暂停计时")
                return@withTransaction
            }
            val updatedAt = uniqueUpdatedAt(session.updatedAt)
            if (block.fixed) {
                val timeToEnd = block.endAt - now
                if (timeToEnd <= 500L) {
                    result = BlockResumeOutcome("ERROR", blockId, error = "已到达原定结束时间，请确认或延长")
                    return@withTransaction
                }
                val resumed = session.copy(
                    status = TimerStatus.RUNNING,
                    remainingMs = timeToEnd,
                    endAtEpochMs = block.endAt,
                    endAtElapsedMs = elapsed + timeToEnd,
                    startedElapsedMs = elapsed,
                    bootId = bootId,
                    updatedAt = updatedAt
                )
                dao.upsertTimerSession(resumed)
                dao.upsertBlock(block.copy(status = BlockStatus.RUNNING, version = block.version + 1, updatedAt = now))
                val hasEnd = dao.getRemindersForEntity(blockId).any {
                    it.kind == ReminderKind.BLOCK_END && it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)
                }
                if (!hasEnd && block.endAt > now) {
                    newReminders.addAll(createRemindersForBlock(block.copy(status = BlockStatus.RUNNING), now, setOf(ReminderKind.BLOCK_END)))
                }
                activeSession = resumed
                core.logExecution("BLOCK", blockId, block.title, "RESUME_FIXED", now, detail = "固定规划恢复执行，原结束时间与提醒保持不变")
                result = BlockResumeOutcome("APPLIED", blockId, newEndAt = block.endAt)
                return@withTransaction
            }

            val remaining = session.remainingMs.coerceAtLeast(0)
            if (remaining <= 500L) {
                result = BlockResumeOutcome("ERROR", blockId, error = "剩余时间已用完")
                return@withTransaction
            }
            val newEnd = now + remaining
            val slots = dao.getBlocks().map { it.toSlot() }
            val shift = planFlexibleShift(slots, blockId, block.startAt, newEnd)
            val fixed = shift.fixedConflicts.map { it.toConflict() }
            val conflicts = shift.moved.keys.mapNotNull { id -> slots.firstOrNull { it.id == id }?.toConflict() }
            if (fixed.isNotEmpty()) {
                result = BlockResumeOutcome("BLOCKED", blockId, conflicts = conflicts, fixedConflicts = fixed, newEndAt = newEnd)
                return@withTransaction
            }
            if (shift.moved.isNotEmpty() && !allowShift) {
                result = BlockResumeOutcome("NEED_CONFIRM", blockId, conflicts = conflicts, newEndAt = newEnd)
                return@withTransaction
            }

            val allBlocks = dao.getBlocks().associateBy { it.id }
            for ((movedId, range) in shift.moved) {
                val original = allBlocks[movedId] ?: continue
                val movedBlock = original.copy(
                    startAt = range.first,
                    endAt = range.second,
                    version = original.version + 1,
                    updatedAt = now
                )
                dao.upsertBlock(movedBlock)
                // 如果被顺延的弹性事项恰好有活动计时，同步其后移。
                val movedSession = dao.getLatestPlanSession(movedId)
                if (movedSession != null && movedSession.status == TimerStatus.RUNNING) {
                    val newRemaining = (range.second - now).coerceAtLeast(0)
                    dao.upsertTimerSession(
                        movedSession.copy(
                            durationMs = range.second - range.first,
                            remainingMs = newRemaining,
                            endAtEpochMs = range.second,
                            endAtElapsedMs = elapsed + newRemaining,
                            startedElapsedMs = elapsed,
                            bootId = bootId,
                            updatedAt = max(now, movedSession.updatedAt + 1)
                        )
                    )
                }
                newReminders.addAll(rescheduleBlockInTx(movedBlock, now))
                core.logExecution("BLOCK", movedId, movedBlock.title, "SHIFT_FLEXIBLE", now, detail = "为弹性恢复让出空档：${formatHm(original.startAt)}–${formatHm(original.endAt)} → ${formatHm(range.first)}–${formatHm(range.second)}")
            }
            val resumedBlock = block.copy(
                endAt = newEnd,
                status = BlockStatus.RUNNING,
                version = block.version + 1,
                updatedAt = now
            )
            dao.upsertBlock(resumedBlock)
            val resumed = session.copy(
                status = TimerStatus.RUNNING,
                durationMs = resumedBlock.endAt - resumedBlock.startAt,
                remainingMs = remaining,
                endAtEpochMs = newEnd,
                endAtElapsedMs = elapsed + remaining,
                startedElapsedMs = elapsed,
                bootId = bootId,
                finishedAt = null,
                updatedAt = updatedAt
            )
            dao.upsertTimerSession(resumed)
            newReminders.addAll(rescheduleBlockInTx(resumedBlock, now))
            activeSession = resumed
            core.logExecution("BLOCK", blockId, block.title, "RESUME_FLEXIBLE", now, detail = "弹性规划恢复，按余量重算结束时间为 ${formatHm(newEnd)}")
            result = BlockResumeOutcome("APPLIED", blockId, newEndAt = newEnd)
        }
        for (rem in newReminders) core.registerReminder(rem)
        activeSession?.let { session ->
            val block = dao.getBlock(blockId)
            val privacy = core.settings.flow.first().lockScreenPrivate
            core.notifier.notifyOngoingTimer(session, session.endAtEpochMs ?: now, privacy, block?.endAt)
        }
        return result
    }

    suspend fun extendBlock(
        blockId: String,
        minutes: Int = 5,
        allowShift: Boolean = false,
        fromNow: Boolean = false
    ): BlockExtendOutcome {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val bootId = core.bootCount()
        val block = dao.getBlock(blockId) ?: return BlockExtendOutcome("ERROR", error = "规划不存在")
        if (block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED) {
            return BlockExtendOutcome("ERROR", error = "已结束的规划不能延长")
        }
        val addMs = minutes.coerceAtLeast(1) * MINUTE_MS
        val oldEnd = block.endAt
        val newEnd = (if (fromNow || block.status == BlockStatus.AWAITING_CONFIRM) max(block.endAt, now) else block.endAt) + addMs
        val slots = dao.getBlocks().map { it.toSlot() }
        val shift = planFlexibleShift(slots, blockId, block.startAt, newEnd)
        val fixedConflicts = shift.fixedConflicts.map { it.toConflict() }
        val shifts = shift.moved.mapNotNull { (id, range) ->
            val source = slots.firstOrNull { it.id == id } ?: return@mapNotNull null
            BlockShiftItem(id, source.title, source.startAt, source.endAt, range.first, range.second)
        }
        val preview = BlockExtendPreview(blockId, block.title, oldEnd, newEnd, shifts, fixedConflicts)
        if (fixedConflicts.isNotEmpty()) {
            return BlockExtendOutcome("BLOCKED", preview)
        }
        if (shifts.isNotEmpty() && !allowShift) {
            return BlockExtendOutcome("NEED_CONFIRM", preview)
        }

        var appliedSession: TimerSessionEntity? = null
        var becameRunning = false
        val newReminders = mutableListOf<ReminderEntity>()
        db.withTransaction {
            val fresh = dao.getBlock(blockId) ?: return@withTransaction
            // 先顺延所有冲突的弹性事项。
            for (shiftItem in shifts) {
                val other = dao.getBlock(shiftItem.blockId) ?: continue
                val moved = other.copy(
                    startAt = shiftItem.newStartAt,
                    endAt = shiftItem.newEndAt,
                    version = other.version + 1,
                    updatedAt = now
                )
                dao.upsertBlock(moved)
                val otherSession = dao.getLatestPlanSession(other.id)
                if (otherSession != null && otherSession.status == TimerStatus.RUNNING) {
                    val rem = (moved.endAt - now).coerceAtLeast(0)
                    dao.upsertTimerSession(
                        otherSession.copy(
                            durationMs = moved.endAt - moved.startAt,
                            remainingMs = rem,
                            endAtEpochMs = moved.endAt,
                            endAtElapsedMs = elapsed + rem,
                            startedElapsedMs = elapsed,
                            bootId = bootId,
                            updatedAt = max(now, otherSession.updatedAt + 1)
                        )
                    )
                }
                newReminders.addAll(rescheduleBlockInTx(moved, now))
                core.logExecution("BLOCK", other.id, other.title, "SHIFT_FLEXIBLE", now, detail = "弹性顺延 ${formatHm(shiftItem.oldStartAt)}–${formatHm(shiftItem.oldEndAt)} → ${formatHm(shiftItem.newStartAt)}–${formatHm(shiftItem.newEndAt)}")
            }
            val nextStatus = when {
                block.status == BlockStatus.AWAITING_CONFIRM -> BlockStatus.RUNNING
                fromNow -> BlockStatus.RUNNING
                else -> block.status
            }
            val updatedBlock = fresh.copy(endAt = newEnd, status = nextStatus, version = fresh.version + 1, updatedAt = now)
            dao.upsertBlock(updatedBlock)

            val previous = dao.getLatestPlanSession(blockId)
            val updatedAt = uniqueUpdatedAt(previous?.updatedAt ?: 0L)
            val remainingForRun = (newEnd - now).coerceAtLeast(0)
            val session = when {
                previous != null && previous.status == TimerStatus.RUNNING -> previous.copy(
                    durationMs = newEnd - fresh.startAt,
                    remainingMs = remainingForRun,
                    endAtEpochMs = newEnd,
                    endAtElapsedMs = elapsed + remainingForRun,
                    startedElapsedMs = elapsed,
                    bootId = bootId,
                    updatedAt = updatedAt
                )
                previous != null && previous.status == TimerStatus.PAUSED -> previous.copy(
                    durationMs = max(fresh.endAt - fresh.startAt, previous.durationMs) + addMs,
                    remainingMs = previous.remainingMs + addMs,
                    updatedAt = updatedAt
                )
                nextStatus == BlockStatus.RUNNING -> TimerSessionEntity(
                    id = core.newId(),
                    mode = TimerMode.PLAN,
                    title = fresh.title,
                    blockId = blockId,
                    linkedTaskId = fresh.linkedTaskId,
                    status = TimerStatus.RUNNING,
                    durationMs = newEnd - fresh.startAt,
                    remainingMs = remainingForRun,
                    endAtEpochMs = newEnd,
                    endAtElapsedMs = elapsed + remainingForRun,
                    startedElapsedMs = elapsed,
                    bootId = bootId,
                    createdAt = now,
                    updatedAt = updatedAt
                )
                else -> null
            }
            if (session != null) dao.upsertTimerSession(session)
            if (session?.status == TimerStatus.RUNNING) {
                appliedSession = session
                becameRunning = true
            }

            if (updatedBlock.status == BlockStatus.PAUSED && !updatedBlock.fixed) {
                cancelBlockRemindersInTx(blockId, "RESCHEDULE")
            } else {
                newReminders.addAll(rescheduleBlockInTx(updatedBlock, now))
            }
            core.logExecution(
                "BLOCK", blockId, fresh.title, "EXTEND", now,
                actualMs = (newEnd - fresh.startAt) - (fresh.endAt - fresh.startAt),
                detail = "延长 $minutes 分钟：${formatHm(oldEnd)} → ${formatHm(newEnd)}" +
                    if (shifts.isNotEmpty()) "；顺延 ${shifts.joinToString("、") { it.title }}" else ""
            )
        }
        for (rem in newReminders) core.registerReminder(rem)
        appliedSession?.let { session ->
            val previewBlock = dao.getBlock(blockId)
            val privacy = core.settings.flow.first().lockScreenPrivate
            core.notifier.notifyOngoingTimer(session, session.endAtEpochMs ?: newEnd, privacy, previewBlock?.endAt)
        }
        if (becameRunning) {
            dao.getBlock(blockId)?.let {
                if (it.status == BlockStatus.RUNNING) {
                    // 通知已在上面刷新
                }
            }
        }
        return BlockExtendOutcome("APPLIED", preview)
    }

    suspend fun finishBlock(blockId: String): Boolean {
        val now = core.now()
        val elapsed = core.elapsedNow()
        val bootId = core.bootCount()
        var ok = false
        var promptTaskId: String? = null
        db.withTransaction {
            val block = dao.getBlock(blockId) ?: return@withTransaction
            if (block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED) return@withTransaction
            cancelBlockRemindersInTx(blockId, "FINISH", cancelNotifications = true)
            val session = dao.getLatestPlanSession(blockId)
            var actualMs: Long? = null
            if (session != null && session.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED)) {
                val remaining = timerRemainingMs(session, now, elapsed, bootId)
                actualMs = (session.durationMs - remaining).coerceAtLeast(0)
                dao.upsertTimerSession(
                    session.copy(
                        status = TimerStatus.FINISHED,
                        remainingMs = 0,
                        finishedAt = now,
                        updatedAt = uniqueUpdatedAt(session.updatedAt)
                    )
                )
                core.notifier.cancelOngoingNotification(session.id)
            }
            val finished = block.copy(status = BlockStatus.FINISHED, version = block.version + 1, updatedAt = now)
            dao.upsertBlock(finished)
            core.logExecution(
                "BLOCK", blockId, block.title, "FINISH", now,
                plannedMs = block.endAt - block.startAt,
                actualMs = actualMs,
                detail = "结束本段规划；不自动完成关联待办"
            )
            val taskId = block.linkedTaskId
            if (taskId != null) {
                val task = dao.getTask(taskId)
                val remainingLinked = dao.getBlocksForTask(taskId).any {
                    it.id != blockId && it.endAt > now &&
                        it.status != BlockStatus.FINISHED && it.status != BlockStatus.SKIPPED
                }
                if (task != null && !task.completed && !task.archived && !remainingLinked) {
                    promptTaskId = taskId
                }
            }
            ok = true
        }
        if (promptTaskId != null) core.settings.setPendingPromptTask(promptTaskId)
        return ok
    }

    suspend fun skipBlock(blockId: String, reason: String = "USER"): Boolean {
        val now = core.now()
        var ok = false
        db.withTransaction {
            val block = dao.getBlock(blockId) ?: return@withTransaction
            if (block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED) return@withTransaction
            cancelBlockRemindersInTx(blockId, "SKIP", cancelNotifications = true)
            stopPlanSessionIfActive(blockId, now)
            dao.upsertBlock(block.copy(status = BlockStatus.SKIPPED, version = block.version + 1, updatedAt = now))
            core.logExecution("BLOCK", blockId, block.title, "SKIP", now, detail = if (reason == "UNFINISHED") "在结束通知中标记未完成，不自动完成待办" else "跳过本次规划并取消提醒")
            ok = true
        }
        return ok
    }

    suspend fun deleteBlock(blockId: String, futureInstances: Boolean = false): Int {
        val now = core.now()
        var count = 0
        db.withTransaction {
            val block = dao.getBlock(blockId) ?: return@withTransaction
            val targets = if (futureInstances && block.seriesId != null) {
                dao.getBlocksInSeries(block.seriesId).filter { it.startAt >= block.startAt }.ifEmpty { listOf(block) }
            } else listOf(block)
            for (target in targets.distinctBy { it.id }) {
                cancelBlockRemindersInTx(target.id, "DELETE", cancelNotifications = true)
                stopPlanSessionIfActive(target.id, now)
                dao.deleteBlockById(target.id)
                core.logExecution("BLOCK", target.id, target.title, "DELETE", now, detail = "删除规划并撤销全部关联提醒")
                count++
            }
        }
        return count
    }

    // ---------------- 模板与复制 ----------------

    suspend fun saveDayAsTemplate(dayEpochDay: Long, name: String, kind: String = "CUSTOM"): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val now = core.now()
        val dayStart = dayStartMillis(dayEpochDay)
        val dayEnd = nextDayStartMillis(dayEpochDay)
        val blocks = dao.getBlocks().filter {
            it.startAt >= dayStart && it.startAt < dayEnd &&
                it.status != BlockStatus.SKIPPED && it.endAt > it.startAt
        }.sortedBy { it.startAt }
        if (blocks.isEmpty()) return null
        val templateId = core.newId()
        db.withTransaction {
            dao.insertTemplate(TemplateEntity(templateId, trimmed, kind, now))
            val items = blocks.mapIndexed { index, block ->
                TemplateItemEntity(
                    id = core.newId(),
                    templateId = templateId,
                    title = block.title,
                    startMinute = ((block.startAt - dayStart) / MINUTE_MS).toInt().coerceIn(0, 1439),
                    durationMinutes = ((block.endAt - block.startAt) / MINUTE_MS).toInt().coerceAtLeast(1),
                    categoryId = block.categoryId,
                    fixed = block.fixed,
                    remindBeforeMinutes = block.remindBeforeMinutes,
                    remindStart = block.remindStart,
                    remindEnd = block.remindEnd,
                    sortOrder = index
                )
            }
            dao.insertTemplateItems(items)
            core.logExecution("TEMPLATE", templateId, trimmed, "SAVE_DAY_TEMPLATE", now, detail = "保存 ${blocks.size} 个规划为$kind 模板")
        }
        return templateId
    }

    suspend fun previewApplyTemplate(templateId: String, dateEpochDay: Long): TemplatePreview? {
        val template = dao.getTemplate(templateId) ?: return null
        val items = dao.getTemplateItems(templateId)
        val existing = dao.getBlocks()
        val slots = existing.map { it.toSlot() }.toMutableList()
        val duplicateKeys = existing.mapNotNull { it.templateOccurrenceKey }.toSet()
        val dayStart = dayStartMillis(dateEpochDay)
        val previewItems = mutableListOf<TemplateApplyItem>()
        for (item in items) {
            val key = "tpl:$templateId:$dateEpochDay:${item.id}"
            val duplicate = key in duplicateKeys
            if (duplicate) {
                val start = dayStart + item.startMinute * MINUTE_MS
                val end = start + item.durationMinutes * MINUTE_MS
                previewItems.add(TemplateApplyItem(item.title, start, end, item.categoryId, item.fixed, true, false))
                continue
            }
            val start = dayStart + item.startMinute * MINUTE_MS
            val end = start + item.durationMinutes * MINUTE_MS
            val conflict = findPlanConflicts(slots, start, end).isNotEmpty()
            if (!conflict) slots.add(PlanSlot("preview:${item.id}", item.title, start, end, item.fixed))
            previewItems.add(TemplateApplyItem(item.title, start, end, item.categoryId, item.fixed, false, conflict))
        }
        return TemplatePreview(template, dateEpochDay, previewItems)
    }

    suspend fun applyTemplate(
        templateId: String,
        dateEpochDay: Long,
        allowConflicts: Boolean = false
    ): TemplateApplyOutcome {
        val now = core.now()
        val preview = previewApplyTemplate(templateId, dateEpochDay) ?: return TemplateApplyOutcome(0, 0, 0)
        val items = dao.getTemplateItems(templateId).associateBy { it.id }
        var created = 0
        var skippedDuplicates = 0
        var skippedConflicts = 0
        val newReminders = mutableListOf<ReminderEntity>()
        db.withTransaction {
            for (previewItem in preview.items) {
                if (previewItem.duplicate) {
                    skippedDuplicates++
                    continue
                }
                if (previewItem.conflict && !allowConflicts) {
                    skippedConflicts++
                    continue
                }
                val item = items.values.firstOrNull { it.startMinute == ((previewItem.startAt - dayStartMillis(dateEpochDay)) / MINUTE_MS).toInt() && it.title == previewItem.title }
                val itemId = item?.id ?: continue
                val key = "tpl:$templateId:$dateEpochDay:$itemId"
                val block = TimeBlockEntity(
                    id = core.newId(),
                    title = previewItem.title,
                    startAt = previewItem.startAt,
                    endAt = previewItem.endAt,
                    categoryId = previewItem.categoryId,
                    fixed = previewItem.fixed,
                    status = BlockStatus.PLANNED,
                    version = 1,
                    templateSourceId = templateId,
                    templateOccurrenceKey = key,
                    remindBeforeMinutes = item.remindBeforeMinutes,
                    remindStart = item.remindStart,
                    remindEnd = item.remindEnd,
                    createdAt = now,
                    updatedAt = now
                )
                dao.upsertBlock(block)
                newReminders.addAll(createRemindersForBlock(block, now))
                created++
            }
        }
        for (rem in newReminders) core.registerReminder(rem)
        core.logExecution(
            "TEMPLATE", templateId, preview.template.name, "APPLY_TEMPLATE", now,
            detail = "应用模板到 ${dateEpochDay}：新建 $created，跳过重复 $skippedDuplicates，跳过冲突 $skippedConflicts"
        )
        return TemplateApplyOutcome(created, skippedDuplicates, skippedConflicts)
    }

    /** 复制昨天到目标日：已有同源副本跳过，与已有安排冲突的条目默认跳过。 */
    suspend fun copyYesterday(targetEpochDay: Long): TemplateApplyOutcome {
        val now = core.now()
        val yesterday = targetEpochDay - 1
        val fromStart = dayStartMillis(yesterday)
        val fromEnd = nextDayStartMillis(yesterday)
        val shift = dayStartMillis(targetEpochDay) - fromStart
        val sourceBlocks = dao.getBlocks().filter {
            it.startAt >= fromStart && it.startAt < fromEnd &&
                it.status != BlockStatus.SKIPPED && it.status != BlockStatus.FINISHED
        }.sortedBy { it.startAt }
        var created = 0
        var duplicates = 0
        var conflicts = 0
        val newReminders = mutableListOf<ReminderEntity>()
        db.withTransaction {
            val existing = dao.getBlocks()
            val slots = existing.map { it.toSlot() }.toMutableList()
            val keys = existing.mapNotNull { it.templateOccurrenceKey }.toSet()
            for (source in sourceBlocks) {
                val key = "copy:${source.id}:$targetEpochDay"
                if (key in keys) {
                    duplicates++
                    continue
                }
                val start = source.startAt + shift
                val end = source.endAt + shift
                if (findPlanConflicts(slots, start, end).isNotEmpty()) {
                    conflicts++
                    continue
                }
                val block = TimeBlockEntity(
                    id = core.newId(),
                    title = source.title,
                    startAt = start,
                    endAt = end,
                    categoryId = source.categoryId,
                    linkedTaskId = source.linkedTaskId?.takeIf { dao.getTask(it) != null && !dao.getTask(it)!!.completed },
                    fixed = source.fixed,
                    status = BlockStatus.PLANNED,
                    version = 1,
                    templateSourceId = source.templateSourceId,
                    templateOccurrenceKey = key,
                    remindBeforeMinutes = source.remindBeforeMinutes,
                    remindStart = source.remindStart,
                    remindEnd = source.remindEnd,
                    createdAt = now,
                    updatedAt = now
                )
                dao.upsertBlock(block)
                slots.add(block.toSlot())
                newReminders.addAll(createRemindersForBlock(block, now))
                created++
            }
            core.logExecution("PLAN_DAY", targetEpochDay.toString(), "复制昨天", "COPY_YESTERDAY", now, detail = "新建 $created，跳过重复 $duplicates，跳过冲突 $conflicts")
        }
        for (rem in newReminders) core.registerReminder(rem)
        return TemplateApplyOutcome(created, duplicates, conflicts)
    }

    suspend fun deleteTemplate(templateId: String): Boolean {
        val template = dao.getTemplate(templateId) ?: return false
        dao.deleteTemplateById(templateId)
        core.logExecution("TEMPLATE", templateId, template.name, "DELETE_TEMPLATE", core.now(), detail = "删除模板，不回写历史规划")
        return true
    }

    suspend fun rebuildSingleBlockStateAfterMissedEnd(blockId: String, now: Long): String? {
        val block = dao.getBlock(blockId) ?: return null
        if (block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED) return null
        dao.upsertBlock(block.copy(status = BlockStatus.AWAITING_CONFIRM, version = block.version + 1, updatedAt = now))
        stopPlanSessionIfActive(blockId, now)
        return block.title
    }
}
