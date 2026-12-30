package com.shiguang.app.data

import com.shiguang.app.data.db.CountdownDayEntity
import com.shiguang.app.data.db.TemplateEntity
import com.shiguang.app.data.db.TimerSessionEntity

data class SubtaskDraft(
    val id: String? = null,
    val title: String,
    val completed: Boolean = false
)

data class TaskDraft(
    val id: String? = null,
    val title: String = "",
    val notes: String = "",
    val categoryId: String? = null,
    val priority: Int = 0,
    val pinned: Boolean = false,
    val plannedDate: Long? = null,
    val deadlineAt: Long? = null,
    val reminders: List<Long> = emptyList(),
    val subtasks: List<SubtaskDraft> = emptyList(),
    val repeatType: String = "NONE",
    val repeatDaysMask: Int = 0,
    val repeatAfterDays: Int = 1,
    val repeatMonthDay: Int = 0,
    val followUpEnabled: Boolean = false,
    val editScope: String = "THIS"
)

data class TaskSaveResult(
    val saved: Boolean,
    val taskId: String? = null,
    val error: String? = null,
    val notificationsDisabled: Boolean = false,
    val exactUnavailable: Boolean = false,
    val scheduledCount: Int = 0,
    val movedToDate: Long? = null,
    val movedToInbox: Boolean = false
)

data class CompleteOutcome(
    val taskId: String,
    val title: String,
    val generatedNextId: String? = null,
    val generatedNextDate: Long? = null,
    val generatedNextTitle: String? = null
)

data class BlockDraft(
    val id: String? = null,
    val title: String = "",
    val startAt: Long,
    val endAt: Long,
    val categoryId: String? = null,
    val linkedTaskId: String? = null,
    val fixed: Boolean = false,
    val remindBeforeMinutes: Int = 0,
    val remindStart: Boolean = true,
    val remindEnd: Boolean = true,
    val repeatType: String = "NONE",
    val repeatDaysMask: Int = 0,
    val editScope: String = "THIS"
)

data class BlockConflict(
    val id: String,
    val title: String,
    val startAt: Long,
    val endAt: Long,
    val fixed: Boolean
)

data class BlockSaveOutcome(
    val status: String, // SAVED / CONFLICT / ERROR
    val blockId: String? = null,
    val conflicts: List<BlockConflict> = emptyList(),
    val createdCount: Int = 0,
    val skippedConflicts: Int = 0,
    val notificationsDisabled: Boolean = false,
    val exactUnavailable: Boolean = false,
    val movedToStartAt: Long? = null,
    val error: String? = null
)

data class BlockShiftItem(
    val blockId: String,
    val title: String,
    val oldStartAt: Long,
    val oldEndAt: Long,
    val newStartAt: Long,
    val newEndAt: Long
)

data class BlockExtendPreview(
    val blockId: String,
    val title: String,
    val oldEndAt: Long,
    val newEndAt: Long,
    val shifts: List<BlockShiftItem>,
    val fixedConflicts: List<BlockConflict>
) {
    val canApply: Boolean get() = fixedConflicts.isEmpty()
    val needsConfirm: Boolean get() = shifts.isNotEmpty()
}

data class BlockExtendOutcome(
    val status: String, // APPLIED / NEED_CONFIRM / BLOCKED / ERROR
    val preview: BlockExtendPreview? = null,
    val error: String? = null
)

data class BlockResumeOutcome(
    val status: String, // APPLIED / NEED_CONFIRM / BLOCKED / ERROR
    val blockId: String,
    val conflicts: List<BlockConflict> = emptyList(),
    val fixedConflicts: List<BlockConflict> = emptyList(),
    val newEndAt: Long? = null,
    val error: String? = null
)

data class TemplateApplyItem(
    val title: String,
    val startAt: Long,
    val endAt: Long,
    val categoryId: String?,
    val fixed: Boolean,
    val duplicate: Boolean,
    val conflict: Boolean
)

data class TemplatePreview(
    val template: TemplateEntity,
    val dateEpochDay: Long,
    val items: List<TemplateApplyItem>
) {
    val freshCount: Int get() = items.count { !it.duplicate && !it.conflict }
    val conflictCount: Int get() = items.count { !it.duplicate && it.conflict }
    val duplicateCount: Int get() = items.count { it.duplicate }
}

data class TemplateApplyOutcome(
    val created: Int,
    val skippedDuplicates: Int,
    val skippedConflicts: Int
)

data class TimerStartResult(
    val ok: Boolean,
    val sessionId: String? = null,
    val error: String? = null
)

data class CountdownDayDraft(
    val id: String? = null,
    val title: String = "",
    val targetDate: Long,
    val yearlyRepeat: Boolean = false,
    val remindDaysBefore: Int = 0,
    val reminderMinute: Int = 9 * 60
)

data class CountdownDayInfo(
    val entity: CountdownDayEntity,
    val nextTargetDate: Long,
    val daysLeft: Long,
    val expired: Boolean,
    val reminderAt: Long?
)

data class RebuildSummary(
    val scheduled: Int,
    val missed: Int,
    val failed: Int = 0
)

data class ActionOutcome(
    val handled: Boolean,
    val launchAdjustBlockId: String? = null,
    val detail: String = ""
)

data class TimerNotificationPayload(
    val reminderJsonId: String? = null,
    val session: TimerSessionEntity? = null
)
