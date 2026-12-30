package com.shiguang.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.TemplatePreview
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.SubtaskEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.data.db.TimeBlockEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.blockStatusLabel
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.domain.formatDurationHuman
import com.shiguang.app.domain.formatFriendlyDateTime
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.priorityLabel
import com.shiguang.app.domain.reminderStatusLabel
import com.shiguang.app.domain.repeatTypeLabel
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.domain.weekdayShort
import com.shiguang.app.ui.ActiveSheet
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.GlassCard
import com.shiguang.app.ui.components.PillTag
import com.shiguang.app.ui.components.PrimaryButton
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.components.categoryColor
import com.shiguang.app.ui.theme.SG

@Composable
fun TaskDetailSheet(
    vm: MainViewModel,
    sheet: ActiveSheet.TaskDetail,
    onRequestComplete: (TaskEntity) -> Unit,
    onClose: () -> Unit
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val subtasks by vm.subtasks.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val task = tasks.firstOrNull { it.id == sheet.taskId }
    LaunchedEffect(sheet.taskId, task == null) {
        if (task == null) {
            kotlinx.coroutines.delay(80)
            if ((vm.activeSheet.value as? ActiveSheet.TaskDetail)?.taskId == sheet.taskId) {
                vm.dismissSheet()
            }
        }
    }
    if (task == null) return
    val today = todayEpochDay(now)
    val category = categories.firstOrNull { it.id == task.categoryId }
    val taskSubs = subtasks.filter { it.taskId == task.id }.sortedBy { it.sortOrder }
    val taskReminders = reminders.filter { it.entityId == task.id && it.kind in ReminderKind.taskKinds }
        .sortedWith(compareByDescending<ReminderEntity> { it.triggerAt })
    var askCompleteParent by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf(false) }

    DiscardableSheet(onClose = onClose, dirty = false) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("待办详情", style = MaterialTheme.typography.labelMedium, color = SG.TextSecondary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        task.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = SG.TextPrimary,
                        textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp).semantics { contentDescription = "关闭待办详情" }) {
                    Icon(Icons.Rounded.Close, contentDescription = null, tint = SG.TextSecondary)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (task.archived) PillTag("已归档", SG.TextSecondary)
                if (task.completed) PillTag("已完成", SG.Study) else if (!task.archived && !task.skipped) PillTag("待完成", SG.Primary)
                if (task.priority > 0) PillTag(priorityLabel(task.priority), if (task.priority == 2) SG.Red else SG.Life)
                if (task.pinned) PillTag("置顶", SG.Primary)
                if (category != null) PillTag(category.name, categoryColor(category))
                if (task.repeatType != "NONE") PillTag(repeatTypeLabel(task.repeatType), SG.Meeting)
                if (task.followUpEnabled) PillTag("未确认追提醒", SG.Life)
            }

            if (task.notes.isNotBlank()) {
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                    Text("备注", style = MaterialTheme.typography.labelMedium, color = SG.TextSecondary)
                    Spacer(Modifier.height(4.dp))
                    Text(task.notes, style = MaterialTheme.typography.bodyMedium, color = SG.TextPrimary)
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailInfoRow(
                        icon = Icons.Rounded.Event,
                        label = "计划日",
                        value = task.plannedDate?.let { "${formatMonthDay(it)} ${weekdayShort(it)}${if (it == today) " · 今天" else ""}" } ?: "无计划日（收集箱）"
                    )
                    DetailInfoRow(
                        icon = Icons.Rounded.Schedule,
                        label = "截止时间",
                        value = task.deadlineAt?.let { formatFriendlyDateTime(it, today) + if (it < now && !task.completed) " · 已逾期" else "" } ?: "未设置（不会因错过提醒而逾期）",
                        valueColor = if (task.deadlineAt != null && task.deadlineAt!! < now && !task.completed) SG.Red else SG.TextPrimary
                    )
                    if (task.completedAt != null) {
                        DetailInfoRow(Icons.Rounded.CheckCircle, "完成时间", formatFriendlyDateTime(task.completedAt!!, today))
                    }
                    if (task.followUpEnabled) {
                        DetailInfoRow(Icons.Rounded.NotificationsNone, "未确认追提醒", "每 ${task.followUpMinutes} 分钟一次，最多追加 ${task.followUpMax} 次")
                    }
                }
            }

            if (taskSubs.isNotEmpty()) {
                Text(
                    "子任务 ${taskSubs.count { it.completed }}/${taskSubs.size}",
                    style = MaterialTheme.typography.titleMedium,
                    color = SG.TextPrimary
                )
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                    taskSubs.forEach { sub ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = !task.archived, role = Role.Checkbox) {
                                        val willComplete = !sub.completed
                                        vm.toggleSubtask(task.id, sub.id, willComplete)
                                        if (willComplete && !task.completed && taskSubs.all { it.completed || it.id == sub.id }) {
                                            askCompleteParent = true
                                        }
                                    }
                                    .semantics { contentDescription = if (sub.completed) "取消子任务 ${sub.title}" else "完成子任务 ${sub.title}" },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    Modifier
                                        .size(23.dp)
                                        .clip(CircleShape)
                                        .background(if (sub.completed) SG.Primary else Color.White.copy(alpha = 0.4f))
                                        .border(1.6.dp, if (sub.completed) SG.Primary else SG.TextSecondary.copy(alpha = 0.55f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (sub.completed) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                }
                            }
                            Text(
                                sub.title,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (sub.completed) SG.TextSecondary else SG.TextPrimary,
                                textDecoration = if (sub.completed) TextDecoration.LineThrough else TextDecoration.None
                            )
                        }
                    }
                }
            }

            if (taskReminders.isNotEmpty()) {
                Text("提醒记录", style = MaterialTheme.typography.titleMedium, color = SG.TextPrimary)
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        taskReminders.take(8).forEach { rem ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        formatFriendlyDateTime(rem.triggerAt, today),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SG.TextPrimary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        "预定 ${formatFriendlyDateTime(rem.originalTriggerAt, today)}" +
                                            (if (rem.firedAt != null) " · 回调 ${formatHm(rem.firedAt!!)}" else "") +
                                            (if (rem.notifyResult != null) " · 通知 ${notifyResultText(rem.notifyResult!!)}" else ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SG.TextSecondary
                                    )
                                }
                                PillTag(
                                    reminderStatusLabel(rem.status, rem.cancelReason) +
                                        if (rem.snoozeCount > 0) " · 稍后×${rem.snoozeCount}" else "",
                                    when (rem.status) {
                                        "FIRED" -> SG.Study
                                        "CANCELLED" -> SG.TextTertiary
                                        else -> SG.Primary
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (!task.completed && !task.archived && !task.skipped) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    PrimaryButton("完成待办", { onRequestComplete(task) }, modifier = Modifier.weight(1.2f), icon = Icons.Rounded.Check)
                    SoftButton("编辑", { vm.openTaskEditor(task.id) }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Edit)
                    SoftButton(
                        "开始倒计时",
                        { vm.openQuickAdd(com.shiguang.app.ui.AddMode.TIMER, initialTitle = task.title, linkedTaskId = task.id) },
                        modifier = Modifier.weight(1.2f),
                        icon = Icons.Rounded.Timer
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (task.seriesId != null || task.repeatType != "NONE") {
                        SoftButton("跳过本次", {
                            vm.skipRecurring(task.id)
                            vm.dismissSheet()
                        }, icon = Icons.Rounded.SkipNext)
                    }
                    if (task.plannedDate != null || task.deadlineAt != null || taskReminders.any { it.status == "SCHEDULED" || it.status == "PENDING" }) {
                        SoftButton("取消安排", {
                            vm.cancelTaskSchedule(task.id)
                            vm.dismissSheet()
                        })
                    }
                    SoftButton("归档", {
                        vm.archiveTask(task.id)
                        vm.dismissSheet()
                    }, icon = Icons.Rounded.Archive)
                    SoftButton("删除", { pendingDelete = true }, icon = Icons.Rounded.DeleteOutline, contentColor = SG.Red, containerColor = SG.DangerBg.copy(alpha = 0.6f), borderColor = SG.Red.copy(alpha = 0.25f))
                }
            } else if (task.archived) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    PrimaryButton("从归档恢复", { vm.restoreArchived(task.id) }, modifier = Modifier.weight(1.2f), icon = Icons.Rounded.Restore)
                    SoftButton("删除", { pendingDelete = true }, modifier = Modifier.weight(1f), icon = Icons.Rounded.DeleteOutline, contentColor = SG.Red, containerColor = SG.DangerBg.copy(alpha = 0.6f), borderColor = SG.Red.copy(alpha = 0.25f))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    PrimaryButton("恢复为待完成", { vm.restoreCompleted(task.id); vm.dismissSheet() }, modifier = Modifier.weight(1.4f), icon = Icons.Rounded.Restore)
                    SoftButton("归档", { vm.archiveTask(task.id); vm.dismissSheet() }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Archive)
                    SoftButton("删除", { pendingDelete = true }, modifier = Modifier.weight(0.8f), icon = Icons.Rounded.DeleteOutline, contentColor = SG.Red, containerColor = SG.DangerBg.copy(alpha = 0.6f), borderColor = SG.Red.copy(alpha = 0.25f))
                }
            }
            Text(
                "完成或恢复后，今日、搜索与规划页会同步更新。重复待办按实例保存，跳过本次不计入完成数。",
                style = MaterialTheme.typography.bodySmall,
                color = SG.TextSecondary
            )
        }
    }

    if (askCompleteParent) {
        ConfirmDialog(
            title = "子任务全部完成",
            message = "「${task.title}」的所有子任务都已勾选，是否同时完成父任务？",
            confirmLabel = "完成父任务",
            dismissLabel = "暂不完成",
            onConfirm = {
                askCompleteParent = false
                onRequestComplete(task)
            },
            onDismiss = { askCompleteParent = false }
        )
    }
    if (pendingDelete) {
        if (task.seriesId != null) {
            ConfirmDialog(
                title = "删除重复待办",
                message = "「${task.title}」属于重复系列。删除本次不会影响已生成的其他实例；选择本次及以后会删除当前及之后的实例，历史完成记录保留。",
                confirmLabel = "本次及以后",
                extraLabel = "仅本次",
                danger = true,
                onConfirm = {
                    pendingDelete = false
                    vm.deleteTask(task.id, futureInstances = true)
                    vm.dismissSheet()
                },
                onExtra = {
                    pendingDelete = false
                    vm.deleteTask(task.id, futureInstances = false)
                    vm.dismissSheet()
                },
                onDismiss = { pendingDelete = false }
            )
        } else {
            ConfirmDialog(
                title = "删除待办",
                message = "确定删除「${task.title}」？相关提醒与子任务会一并清除，无法恢复。",
                confirmLabel = "删除",
                danger = true,
                onConfirm = {
                    pendingDelete = false
                    vm.deleteTask(task.id, false)
                    vm.dismissSheet()
                },
                onDismiss = { pendingDelete = false }
            )
        }
    }
}

private fun notifyResultText(result: String): String = when (result) {
    "posted" -> "已请求展示"
    "notifications_disabled" -> "系统通知未开启"
    "channel_disabled" -> "通知渠道已关闭"
    "missed_aggregated" -> "错过，已汇总"
    else -> result
}

@Composable
private fun DetailInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    valueColor: Color = SG.TextPrimary
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = SG.TextSecondary, modifier = Modifier.padding(top = 2.dp).size(17.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, modifier = Modifier.width(86.dp).padding(top = 1.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockDetailSheet(
    vm: MainViewModel,
    sheet: ActiveSheet.BlockDetail,
    onClose: () -> Unit
) {
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val sessions by vm.timerSessions.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val block = blocks.firstOrNull { it.id == sheet.blockId }
    LaunchedEffect(sheet.blockId, block == null) {
        if (block == null) {
            kotlinx.coroutines.delay(80)
            if (vm.activeSheet.value is ActiveSheet.BlockDetail) vm.dismissSheet()
        }
    }
    if (block == null) return
    val category = categories.firstOrNull { it.id == block.categoryId }
    val linked = tasks.firstOrNull { it.id == block.linkedTaskId }
    val today = todayEpochDay(now)
    val session = sessions.filter { it.mode == com.shiguang.app.domain.TimerMode.PLAN && it.blockId == block.id }.maxByOrNull { it.createdAt }
    val blockReminders = reminders.filter { it.entityId == block.id && it.kind in ReminderKind.blockKinds }.sortedByDescending { it.triggerAt }
    var pendingDelete by remember { mutableStateOf(false) }

    DiscardableSheet(onClose = onClose, dirty = false) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("规划详情", style = MaterialTheme.typography.labelMedium, color = SG.TextSecondary)
                    Spacer(Modifier.height(2.dp))
                    Text(block.title, style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp).semantics { contentDescription = "关闭规划详情" }) {
                    Icon(Icons.Rounded.Close, contentDescription = null, tint = SG.TextSecondary)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PillTag(blockStatusLabel(block.status), if (block.status == BlockStatus.RUNNING) SG.Primary else if (block.status == BlockStatus.AWAITING_CONFIRM) SG.Life else SG.TextSecondary)
                PillTag(if (block.fixed) "固定安排" else "弹性安排", if (block.fixed) SG.Meeting else SG.Primary)
                if (category != null) PillTag(category.name, categoryColor(category))
                if (block.repeatType != "NONE") PillTag(com.shiguang.app.domain.blockRepeatLabel(block.repeatType), SG.Meeting)
            }
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    DetailInfoRow(
                        Icons.Rounded.Event,
                        "安排时间",
                        "${formatMonthDay(epochDayOf(block.startAt))} ${weekdayShort(epochDayOf(block.startAt))}  ${formatHm(block.startAt)}–${formatHm(block.endAt)}" +
                            if (epochDayOf(block.endAt) != epochDayOf(block.startAt)) "（次日）" else ""
                    )
                    DetailInfoRow(Icons.Rounded.Schedule, "自动时长", formatDurationHuman(block.endAt - block.startAt))
                    DetailInfoRow(Icons.Rounded.CheckCircle, "关联待办", linked?.let { "「${it.title}」" + if (it.completed) "（已完成）" else "" } ?: "未关联待办")
                    if (block.remindBeforeMinutes > 0) DetailInfoRow(Icons.Rounded.NotificationsNone, "提前提醒", "开始前 ${block.remindBeforeMinutes} 分钟")
                    DetailInfoRow(Icons.Rounded.NotificationsNone, "开始/结束提醒", "${if (block.remindStart) "开始提醒" else "开始不提醒"} · ${if (block.remindEnd) "结束提醒" else "结束不提醒"}")
                    if (block.templateSourceId != null) DetailInfoRow(Icons.Rounded.Archive, "模板来源", "由模板应用到 ${formatMonthDay(epochDayOf(block.startAt))}")
                }
            }
            if (block.status == BlockStatus.AWAITING_CONFIRM) {
                Text(
                    "规划时间已到，当前为「待确认」。系统不会自动完成待办，请选择完成、延长 5 分钟或标记未完成。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SG.Life,
                    fontWeight = FontWeight.Medium
                )
            }
            if (blockReminders.isNotEmpty()) {
                Text("提醒记录", style = MaterialTheme.typography.titleMedium, color = SG.TextPrimary)
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        blockReminders.take(8).forEach { rem ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when (rem.kind) {
                                        ReminderKind.BLOCK_PRE -> "提前提醒"
                                        ReminderKind.BLOCK_END -> "结束提醒"
                                        else -> "开始提醒"
                                    } + " · ${formatFriendlyDateTime(rem.triggerAt, today)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SG.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                PillTag(reminderStatusLabel(rem.status, rem.cancelReason), if (rem.status == "FIRED") SG.Study else if (rem.status == "CANCELLED") SG.TextTertiary else SG.Primary)
                            }
                        }
                    }
                }
            }

            when (block.status) {
                BlockStatus.PLANNED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PrimaryButton("开始执行", {
                            vm.startBlock(block.id)
                            vm.dismissSheet()
                        }, modifier = Modifier.weight(1.3f), icon = Icons.Rounded.PlayArrow)
                        SoftButton("编辑", { vm.openPlanEditor(blockId = block.id) }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Edit)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SoftButton("延长 5 分钟", {
                            vm.dismissSheet()
                            vm.requestExtendBlock(block.id, fromNow = false)
                        }, modifier = Modifier.weight(1.3f), icon = Icons.Rounded.Add)
                        SoftButton("跳过本次", {
                            vm.skipBlock(block.id)
                            vm.dismissSheet()
                        }, modifier = Modifier.weight(1f), icon = Icons.Rounded.SkipNext)
                        SoftButton("删除", { pendingDelete = true }, modifier = Modifier.weight(1f), icon = Icons.Rounded.DeleteOutline, contentColor = SG.Red, containerColor = SG.DangerBg.copy(alpha = 0.6f), borderColor = SG.Red.copy(alpha = 0.25f))
                    }
                }
                BlockStatus.RUNNING -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PrimaryButton("暂停", { vm.pausePlan(block.id); vm.dismissSheet() }, modifier = Modifier.weight(1.3f), icon = Icons.Rounded.Pause)
                        SoftButton("结束", { vm.finishBlock(block.id); vm.dismissSheet() }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Stop)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SoftButton("延长 5 分钟", {
                            vm.dismissSheet()
                            vm.requestExtendBlock(block.id, fromNow = false)
                        }, modifier = Modifier.weight(1.3f), icon = Icons.Rounded.Add)
                        SoftButton("打开计时", { vm.dismissSheet(); vm.selectedTab.value = com.shiguang.app.reminder.ReminderContract.TAB_TIMER }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Timer)
                        SoftButton("删除", { pendingDelete = true }, modifier = Modifier.weight(1f), icon = Icons.Rounded.DeleteOutline, contentColor = SG.Red, containerColor = SG.DangerBg.copy(alpha = 0.6f), borderColor = SG.Red.copy(alpha = 0.25f))
                    }
                }
                BlockStatus.PAUSED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PrimaryButton("继续", {
                            vm.dismissSheet()
                            vm.requestResumeBlock(block.id)
                        }, modifier = Modifier.weight(1.3f), icon = Icons.Rounded.PlayArrow)
                        SoftButton("结束", { vm.finishBlock(block.id); vm.dismissSheet() }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Stop)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SoftButton("延长 5 分钟", {
                            vm.dismissSheet()
                            vm.requestExtendBlock(block.id, fromNow = false)
                        }, modifier = Modifier.weight(1.3f), icon = Icons.Rounded.Add)
                        SoftButton("删除", { pendingDelete = true }, modifier = Modifier.weight(1f), icon = Icons.Rounded.DeleteOutline, contentColor = SG.Red, containerColor = SG.DangerBg.copy(alpha = 0.6f), borderColor = SG.Red.copy(alpha = 0.25f))
                    }
                }
                BlockStatus.AWAITING_CONFIRM -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PrimaryButton("完成", { vm.finishBlock(block.id); vm.dismissSheet() }, modifier = Modifier.weight(1.1f), icon = Icons.Rounded.Check)
                        SoftButton("延长 5 分钟", {
                            vm.dismissSheet()
                            vm.requestExtendBlock(block.id, fromNow = true)
                        }, modifier = Modifier.weight(1.2f), icon = Icons.Rounded.Add)
                        SoftButton("未完成", { vm.skipBlock(block.id); vm.dismissSheet() }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Close)
                    }
                }
                else -> {
                    Text(
                        "这项规划已结束。结束只记录本段执行结果，不会自动勾选关联待办。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextSecondary
                    )
                    SoftButton("复制为新的规划", {
                        vm.openPlanEditor(startAt = now + 5 * 60_000L, endAt = now + 35 * 60_000L, focusReminders = true)
                    }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
                }
            }
        }
    }

    if (pendingDelete) {
        if (block.seriesId != null) {
            ConfirmDialog(
                title = "删除重复规划",
                message = "选择删除范围。删除会撤销对应提醒和计时，保留历史日志。",
                confirmLabel = "本次及以后",
                extraLabel = "仅本次",
                danger = true,
                onConfirm = {
                    pendingDelete = false
                    vm.deleteBlock(block.id, futureInstances = true)
                    vm.dismissSheet()
                },
                onExtra = {
                    pendingDelete = false
                    vm.deleteBlock(block.id, futureInstances = false)
                    vm.dismissSheet()
                },
                onDismiss = { pendingDelete = false }
            )
        } else {
            ConfirmDialog(
                title = "删除这项规划？",
                message = "将撤销它的全部关联提醒并停止规划计时，删除后无法恢复。",
                confirmLabel = "删除",
                danger = true,
                onConfirm = {
                    pendingDelete = false
                    vm.deleteBlock(block.id, futureInstances = false)
                    vm.dismissSheet()
                },
                onDismiss = { pendingDelete = false }
            )
        }
    }
}

@Composable
fun TemplatePreviewSheet(
    vm: MainViewModel,
    sheet: ActiveSheet.TemplatePreview,
    onClose: () -> Unit
) {
    var preview by remember { mutableStateOf<TemplatePreview?>(null) }
    LaunchedEffect(sheet.templateId, sheet.dateEpochDay) {
        vm.loadTemplatePreview(sheet.templateId, sheet.dateEpochDay) { preview = it }
    }
    DiscardableSheet(onClose = onClose, dirty = false) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val p = preview
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("应用模板预览", style = MaterialTheme.typography.labelMedium, color = SG.TextSecondary)
                    Text(p?.template?.name ?: "正在检查…", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                    Text("应用到 ${formatMonthDay(sheet.dateEpochDay)} ${weekdayShort(sheet.dateEpochDay)}", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.Close, contentDescription = "关闭模板预览", tint = SG.TextSecondary) }
            }
            if (p == null) {
                Text("正在检查已有安排和同源副本…", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
            } else {
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillTag("将新建 ${p.freshCount}", SG.Primary)
                        PillTag("重复 ${p.duplicateCount}", SG.TextSecondary)
                        PillTag("冲突 ${p.conflictCount}", if (p.conflictCount > 0) SG.Life else SG.TextSecondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("默认跳过已存在的同源实例与冲突时段；重复应用同一模板不会生成副本。修改模板不会回写历史日期。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                for (item in p.items) {
                    GlassRowItem(
                        title = item.title,
                        subtitle = "${formatHm(item.startAt)}–${formatHm(item.endAt)}" + if (item.fixed) " · 固定" else " · 弹性",
                        tagText = when {
                            item.duplicate -> "已存在，跳过"
                            item.conflict -> "冲突，跳过"
                            else -> "将创建"
                        },
                        tagColor = when {
                            item.duplicate -> SG.TextTertiary
                            item.conflict -> SG.Life
                            else -> SG.Study
                        }
                    )
                }
                if (p.freshCount > 0) {
                    PrimaryButton(
                        "应用模板（新建 ${p.freshCount} 项）",
                        { vm.applyTemplate(sheet.templateId, sheet.dateEpochDay, allowConflicts = false) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (p.conflictCount > 0) {
                    SoftButton(
                        "保留重叠并应用冲突的 ${p.conflictCount} 项",
                        { vm.applyTemplate(sheet.templateId, sheet.dateEpochDay, allowConflicts = true) },
                        modifier = Modifier.fillMaxWidth(),
                        contentColor = SG.Life
                    )
                }
                if (p.freshCount == 0 && p.conflictCount == 0) {
                    Text("这个模板在所选日期已经全部存在，无需重复创建。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun GlassRowItem(
    title: String,
    subtitle: String,
    tagText: String,
    tagColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.36f))
            .border(1.dp, Color.White.copy(alpha = 0.64f), RoundedCornerShape(18.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = SG.TextPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, fontFamily = FontFamily.Monospace)
        }
        PillTag(tagText, tagColor)
    }
}
