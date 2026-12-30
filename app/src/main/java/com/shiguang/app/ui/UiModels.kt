package com.shiguang.app.ui

import com.shiguang.app.data.BlockExtendOutcome
import com.shiguang.app.data.BlockResumeOutcome
import com.shiguang.app.reminder.ChannelStatus

enum class AddMode { TODO, PLAN, TIMER }

sealed interface ActiveSheet {
    data class TaskEditor(val taskId: String? = null, val focusReminder: Boolean = false) : ActiveSheet
    data class PlanEditor(
        val blockId: String? = null,
        val initialStartAt: Long? = null,
        val initialEndAt: Long? = null,
        val focusReminders: Boolean = false
    ) : ActiveSheet
    data class QuickAdd(
        val initialMode: AddMode,
        val initialDate: Long? = null,
        val initialStartAt: Long? = null,
        val initialEndAt: Long? = null,
        val initialTimerTitle: String? = null,
        val linkedTaskId: String? = null
    ) : ActiveSheet
    data class TaskDetail(val taskId: String) : ActiveSheet
    data class BlockDetail(val blockId: String) : ActiveSheet
    data class TemplatePreview(val templateId: String, val dateEpochDay: Long) : ActiveSheet
    data class CountdownDayEditor(val dayId: String? = null) : ActiveSheet
}

data class SystemStatus(
    val notificationsEnabled: Boolean = false,
    val exactAlarmAllowed: Boolean = false,
    val channels: List<ChannelStatus> = emptyList(),
    val checked: Boolean = false
)

sealed interface NoticeAction {
    data class UndoTask(val taskId: String) : NoticeAction
    data class OpenPlanDate(val epochDay: Long) : NoticeAction
    data object OpenAllTasksInbox : NoticeAction
    data object OpenNotificationSettings : NoticeAction
    data object OpenExactAlarmSettings : NoticeAction
}

data class UiNotice(
    val id: Long,
    val message: String,
    val actionLabel: String? = null,
    val action: NoticeAction? = null,
    val durationMs: Long = 4500
)

data class ExtendPromptState(
    val blockId: String,
    val fromNow: Boolean,
    val outcome: BlockExtendOutcome
)

data class ResumePromptState(
    val blockId: String,
    val outcome: BlockResumeOutcome
)
