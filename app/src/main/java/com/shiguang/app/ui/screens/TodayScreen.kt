package com.shiguang.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.data.db.TimeBlockEntity
import com.shiguang.app.data.db.TimerSessionEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.completedTodayTasks
import com.shiguang.app.domain.computeTodayProgress
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.domain.formatDurationMs
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.formatRemainingCompact
import com.shiguang.app.domain.inboxUnscheduledTasks
import com.shiguang.app.domain.overdueTasks
import com.shiguang.app.domain.todayActiveTasks
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.domain.weekdayLong
import com.shiguang.app.reminder.ReminderContract
import com.shiguang.app.ui.AddMode
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.CircleIconButton
import com.shiguang.app.ui.components.ClickableTextButton
import com.shiguang.app.ui.components.CompletedTaskRow
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.EmptyState
import com.shiguang.app.ui.components.GlassCard
import com.shiguang.app.ui.components.GlassRowCard
import com.shiguang.app.ui.components.InfoBanner
import com.shiguang.app.ui.components.PillTag
import com.shiguang.app.ui.components.PrimaryButton
import com.shiguang.app.ui.components.SectionHeader
import com.shiguang.app.ui.components.ShiGuangProgressBar
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.components.SwipeTaskRow
import com.shiguang.app.ui.components.categoryColor
import com.shiguang.app.ui.theme.SG
import kotlin.math.roundToInt

private fun pendingReminderAt(task: TaskEntity, reminders: List<ReminderEntity>, now: Long): Long? =
    reminders.asSequence()
        .filter {
            it.entityId == task.id && it.kind in ReminderKind.taskKinds &&
                it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED) && it.triggerAt >= now - 5_000L
        }
        .map { it.triggerAt }
        .minOrNull()

@Composable
fun TodayScreen(vm: MainViewModel, onRequestComplete: (TaskEntity) -> Unit) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val subtasks by vm.subtasks.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val sessions by vm.timerSessions.collectAsStateWithLifecycle()
    val system by vm.systemStatus.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val topSignal by vm.todayScrollTopSignal.collectAsStateWithLifecycle()
    val highlighted by vm.highlightTaskId.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    val today = todayEpochDay(now)
    var completedExpanded by rememberSaveable { mutableStateOf(false) }
    var lastTopSignal by rememberSaveable { mutableIntStateOf(topSignal) }
    var pendingDelete by remember { mutableStateOf<TaskEntity?>(null) }

    LaunchedEffect(topSignal) {
        if (topSignal != lastTopSignal) {
            scroll.animateScrollTo(0)
            lastTopSignal = topSignal
        }
    }

    val catMap = remember(categories) { categories.associateBy { it.id } }
    val progress = remember(tasks, reminders, today) { computeTodayProgress(tasks, reminders, today, now) }
    val overdue = remember(tasks, now) { overdueTasks(tasks, now) }
    val todayActive = remember(tasks, reminders, today, now) { todayActiveTasks(tasks, reminders, today, now) }
    val completed = remember(tasks, today) { completedTodayTasks(tasks, today) }
    val completedPanelOpen = completedExpanded && completed.isNotEmpty()
    val inbox = remember(tasks) { inboxUnscheduledTasks(tasks) }
    val upcoming = remember(blocks, now) {
        blocks.filter {
            it.endAt > now && it.status != BlockStatus.FINISHED && it.status != BlockStatus.SKIPPED
        }.sortedBy { it.startAt }.take(2)
    }
    val inProgress = remember(sessions, tasks, blocks, now) {
        sessions.filter { session ->
            session.mode != TimerMode.POMODORO &&
                session.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED) &&
                session.linkedTaskId != null &&
                tasks.any { it.id == session.linkedTaskId && !it.completed && !it.archived && !it.skipped }
        }.distinctBy { it.linkedTaskId }.take(3)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶部日期、全部待办入口、铃铛
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("今日", style = MaterialTheme.typography.titleLarge, color = SG.TextPrimary)
                Text(
                    "${formatMonthDay(today)} · ${weekdayLong(today)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SG.TextSecondary
                )
            }
            SoftButton(
                text = "全部待办",
                onClick = { vm.openAllTasks() },
                icon = Icons.Rounded.Inbox,
                modifier = Modifier.padding(end = 8.dp)
            )
            Box {
                CircleIconButton(
                    icon = Icons.Rounded.NotificationsNone,
                    contentDescription = "打开提醒自检",
                    onClick = { vm.selectedTab.value = ReminderContract.TAB_PROFILE; vm.openProfileSelfCheck() }
                )
                if (system.checked && (!system.notificationsEnabled || !system.exactAlarmAllowed)) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(SG.Red)
                    )
                }
            }
        }

        if (system.checked) {
            if (!system.notificationsEnabled) {
                InfoBanner(
                    text = "系统通知未开启，日程仍会保留，但现在无法发出提醒。",
                    icon = Icons.Rounded.NotificationsOff,
                    color = SG.Red,
                    background = SG.DangerBg.copy(alpha = 0.72f),
                    actionLabel = "去开启",
                    onAction = { vm.openNotificationSettings() }
                )
            } else if (!system.exactAlarmAllowed) {
                InfoBanner(
                    text = "精确闹钟未授权，提醒可能稍有延迟。",
                    icon = Icons.Rounded.NotificationsNone,
                    color = SG.Life,
                    background = Color.White.copy(alpha = 0.40f),
                    actionLabel = "去开启",
                    onAction = { vm.openExactAlarmSettings() }
                )
            }
        }

        // 今日进度
        GlassCard(onClick = { completedExpanded = !completedExpanded }, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("今日进度", style = MaterialTheme.typography.labelMedium, color = SG.TextSecondary)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (progress.total == 0) "已完成 0 / 0" else "已完成 ${progress.completed} / ${progress.total}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = SG.TextPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${(if (progress.total == 0) 0f else progress.completed.toFloat() / progress.total).times(100).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        color = SG.Primary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (completedPanelOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (completedPanelOpen) "收起已完成" else "展开已完成",
                        tint = SG.TextSecondary
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            ShiGuangProgressBar(
                progress = if (progress.total == 0) 0f else progress.completed.toFloat() / progress.total,
                modifier = Modifier.fillMaxWidth()
            )
            if (completed.isNotEmpty() && !completedPanelOpen) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "点按查看今日已完成的 ${completed.size} 项",
                    style = MaterialTheme.typography.bodySmall,
                    color = SG.TextSecondary
                )
            }
        }

        // 进行中（仅明确开始的计时）
        if (inProgress.isNotEmpty()) {
            SectionHeader("进行中")
            for (session in inProgress) {
                val task = tasks.firstOrNull { it.id == session.linkedTaskId } ?: continue
                val block = session.blockId?.let { id -> blocks.firstOrNull { it.id == id } }
                val running = session.status == TimerStatus.RUNNING
                val remaining = when {
                    session.mode == TimerMode.PLAN && running && block != null -> (block.endAt - now).coerceAtLeast(0)
                    session.mode == TimerMode.PLAN -> session.remainingMs
                    running -> (session.endAtEpochMs?.minus(now) ?: session.remainingMs).coerceAtLeast(0)
                    else -> session.remainingMs
                }
                val endSuffix = when {
                    running && block != null -> " · ${formatHm(block.endAt)} 结束"
                    !running && block != null && block.fixed -> " · ${formatHm(block.endAt)} 结束"
                    else -> ""
                }
                GlassCard(
                    onClick = { vm.openTaskDetail(task.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PillTag(if (session.mode == TimerMode.PLAN) "规划计时" else "普通计时", SG.Primary)
                                if (!running) PillTag("已暂停", SG.Life)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                task.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = SG.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "剩余 ${formatRemainingCompact(remaining)}$endSuffix",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SG.Primary,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        IconButton(
                            onClick = {
                                val blockId = block?.id
                                if (session.mode == TimerMode.PLAN) {
                                    if (blockId != null) {
                                        if (running) vm.pausePlan(blockId) else vm.requestResumeBlock(blockId)
                                    }
                                } else vm.toggleTimerPause(session.id)
                            },
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(SG.Primary.copy(alpha = 0.12f))
                                .semantics { contentDescription = if (running) "暂停 ${task.title}" else "继续 ${task.title}" }
                        ) {
                            Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = SG.Primary)
                        }
                        Spacer(Modifier.width(4.dp))
                        SoftButton(text = "完成", onClick = { onRequestComplete(task) })
                    }
                }
            }
        }

        // 已逾期
        if (overdue.isNotEmpty()) {
            SectionHeader("已逾期", trailing = { PillTag("${overdue.size} 项", SG.Red) })
            for (task in overdue) {
                val category = catMap[task.categoryId]
                val taskSubs = subtasks.filter { it.taskId == task.id }
                Column {
                    SwipeTaskRow(
                        task = task,
                        category = category,
                        subtasks = taskSubs,
                        nextReminderAt = pendingReminderAt(task, reminders, now),
                        now = now,
                        highlighted = highlighted == task.id,
                        onOpen = { vm.openTaskDetail(task.id) },
                        onToggleComplete = { onRequestComplete(task) },
                        onBell = { vm.openTaskEditor(task.id, focusReminder = true) },
                        onLongPress = { vm.openTaskDetail(task.id) },
                        onSnooze = { vm.snoozeTask(task.id) },
                        onReschedule = { vm.openTaskEditor(task.id) },
                        onDelete = { pendingDelete = task }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ClickableTextButton("完成", { onRequestComplete(task) })
                        ClickableTextButton("改期", { vm.openTaskEditor(task.id) })
                        ClickableTextButton("取消安排", { vm.cancelTaskSchedule(task.id) }, color = SG.Red)
                    }
                }
            }
        }

        // 今日待办
        if (todayActive.isNotEmpty()) {
            SectionHeader("今日待办", trailing = { Text("${todayActive.size} 项", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary) })
            for (task in todayActive) {
                val category = catMap[task.categoryId]
                SwipeTaskRow(
                    task = task,
                    category = category,
                    subtasks = subtasks.filter { it.taskId == task.id },
                    nextReminderAt = pendingReminderAt(task, reminders, now),
                    now = now,
                    highlighted = highlighted == task.id,
                    onOpen = { vm.openTaskDetail(task.id) },
                    onToggleComplete = { onRequestComplete(task) },
                    onBell = { vm.openTaskEditor(task.id, focusReminder = true) },
                    onLongPress = { vm.openTaskDetail(task.id) },
                    onSnooze = { vm.snoozeTask(task.id) },
                    onReschedule = { vm.openTaskEditor(task.id) },
                    onDelete = { pendingDelete = task }
                )
            }
        }

        // 空状态 / 今日全部完成
        if (overdue.isEmpty() && todayActive.isEmpty() && completed.isEmpty() && inProgress.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Today,
                title = "今天还没有待办",
                message = if (inbox.isNotEmpty()) "收集箱里还有 ${inbox.size} 项未排期，可以挑一件今天来做。" else "只输入一个标题，就能记下一件事。",
                actionLabel = "记一件事",
                onAction = { vm.openQuickAdd(AddMode.TODO, date = today) }
            )
        } else if (overdue.isEmpty() && todayActive.isEmpty() && inProgress.isEmpty() && completed.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SG.Study, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("今天安排的事项都完成了，可以安心休息一下。", style = MaterialTheme.typography.bodyMedium, color = SG.TextPrimary)
                }
            }
        }

        // 收集箱提示
        if (inbox.isNotEmpty()) {
            GlassRowCard(onClick = { vm.openAllTasks(filter = com.shiguang.app.domain.TaskFilter.INBOX) }) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(SG.Primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Inbox, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("收集箱 · ${inbox.size} 项未排期", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = SG.TextPrimary)
                    Text("没有计划日的事项都在这里", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                ClickableTextButton("安排到今天", { vm.moveInboxToToday() })
            }
        }

        // 接下来
        if (upcoming.isNotEmpty()) {
            SectionHeader(
                title = "接下来",
                trailing = { ClickableTextButton("打开时间轴", { vm.selectedTab.value = ReminderContract.TAB_PLAN; vm.selectedPlanDate.value = today }) }
            )
            for (block in upcoming) {
                val category = catMap[block.categoryId]
                GlassRowCard(onClick = { vm.openBlockDetail(block.id) }) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            formatHm(block.startAt),
                            style = MaterialTheme.typography.titleSmall,
                            color = SG.Primary,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            formatHm(block.endAt) + if (epochDayOf(block.endAt) != epochDayOf(block.startAt)) " 次日" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = SG.TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(categoryColor(category))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(block.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = SG.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (category?.name ?: "未分类") + " · " + if (block.fixed) "固定安排" else "弹性安排",
                            style = MaterialTheme.typography.bodySmall,
                            color = SG.TextSecondary
                        )
                    }
                    IconButton(
                        onClick = { vm.openPlanEditor(blockId = block.id, focusReminders = true) },
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = "调整「${block.title}」的提醒" }
                    ) {
                        Icon(Icons.Rounded.NotificationsNone, contentDescription = null, tint = SG.Primary.copy(alpha = 0.85f), modifier = Modifier.size(21.dp))
                    }
                }
            }
        }

        // 已完成
        if (completed.isNotEmpty()) {
            GlassRowCard(
                onClick = { completedExpanded = !completedExpanded },
                padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text("已完成", style = MaterialTheme.typography.titleMedium, color = SG.TextPrimary, modifier = Modifier.weight(1f))
                PillTag("${completed.size} 项", SG.Study)
                Spacer(Modifier.width(6.dp))
                Icon(
                    if (completedPanelOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (completedPanelOpen) "收起已完成" else "展开已完成",
                    tint = SG.TextSecondary
                )
            }
                    if (completedPanelOpen) {
                for (task in completed) {
                    CompletedTaskRow(
                        task = task,
                        completedLabel = "${task.completedAt?.let { formatHm(it) } ?: ""} 完成",
                        onOpen = { vm.openTaskDetail(task.id) },
                        onRestore = { vm.restoreCompleted(task.id) },
                        onArchive = { vm.archiveTask(task.id) }
                    )
                }
            }
        }
    }

    pendingDelete?.let { task ->
        ConfirmDialog(
            title = "删除待办",
            message = "确定删除「${task.title}」？它的子任务、未触发提醒和关联规划关系都会被清除，删除后无法恢复。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                vm.deleteTask(task.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

private fun progressFraction(block: TimeBlockEntity, now: Long): Float {
    val duration = (block.endAt - block.startAt).coerceAtLeast(1)
    return ((now - block.startAt).toFloat() / duration).coerceIn(0f, 1f)
}
