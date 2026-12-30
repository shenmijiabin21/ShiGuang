package com.shiguang.app.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.reminder.ReminderContract
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.GlassCard
import com.shiguang.app.ui.components.PageGradient
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.screens.AllTasksScreen
import com.shiguang.app.ui.screens.PlanScreen
import com.shiguang.app.ui.screens.ProfileScreen
import com.shiguang.app.ui.screens.TimerScreen
import com.shiguang.app.ui.screens.TodayScreen
import com.shiguang.app.ui.sheets.BlockDetailSheet
import com.shiguang.app.ui.sheets.CountdownDayEditorSheet
import com.shiguang.app.ui.sheets.PlanEditorSheet
import com.shiguang.app.ui.sheets.QuickAddSheet
import com.shiguang.app.ui.sheets.TaskDetailSheet
import com.shiguang.app.ui.sheets.TaskEditorSheet
import com.shiguang.app.ui.sheets.TemplatePreviewSheet
import com.shiguang.app.ui.theme.SG

@Composable
fun ShiGuangApp(
    vm: MainViewModel,
    onLaunchNotificationPermission: () -> Unit
) {
    val selectedTab by vm.selectedTab.collectAsStateWithLifecycle()
    val showAllTasks by vm.showAllTasks.collectAsStateWithLifecycle()
    val activeSheet by vm.activeSheet.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val extendPrompt by vm.extendPrompt.collectAsStateWithLifecycle()
    val resumePrompt by vm.resumePrompt.collectAsStateWithLifecycle()
    val system by vm.systemStatus.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val subtasks by vm.subtasks.collectAsStateWithLifecycle()
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val stateHolder = rememberSaveableStateHolder()
    val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

    var completeCandidate by remember { mutableStateOf<TaskEntity?>(null) }
    var completeStage by remember { mutableIntStateOf(0) }
    var showPermissionExplain by remember { mutableStateOf(false) }

    fun finishComplete(taskId: String, completeSubtasks: Boolean, cancelFutureBlocks: Boolean) {
        vm.completeTask(taskId, completeSubtasks, cancelFutureBlocks)
        val sheet = activeSheet
        if (sheet is ActiveSheet.TaskDetail && sheet.taskId == taskId) vm.dismissSheet()
        completeCandidate = null
        completeStage = 0
    }

    fun requestComplete(task: TaskEntity) {
        val incomplete = subtasks.filter { it.taskId == task.id && !it.completed }
        val future = vm.futureLinkedBlocks(task.id)
        if (incomplete.isNotEmpty()) {
            completeCandidate = task
            completeStage = 1
        } else if (future.isNotEmpty()) {
            completeCandidate = task
            completeStage = 2
        } else {
            finishComplete(task.id, false, false)
        }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!system.notificationsEnabled) showPermissionExplain = true
        } else if (!system.notificationsEnabled) {
            vm.openNotificationSettings()
        }
    }

    BackHandler(enabled = selectedTab == ReminderContract.TAB_TODAY && showAllTasks && activeSheet == null) {
        vm.closeAllTasks()
    }

    Box(modifier = Modifier.fillMaxSize().background(PageGradient)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .imePadding()
        ) {
            when (selectedTab) {
                ReminderContract.TAB_TODAY -> {
                    if (showAllTasks) {
                        stateHolder.SaveableStateProvider("ALL_TASKS") {
                            AllTasksScreen(vm = vm, onRequestComplete = { requestComplete(it) })
                        }
                    } else {
                        stateHolder.SaveableStateProvider("TODAY") {
                            TodayScreen(vm = vm, onRequestComplete = { requestComplete(it) })
                        }
                    }
                }
                ReminderContract.TAB_PLAN -> stateHolder.SaveableStateProvider("PLAN") {
                    PlanScreen(vm = vm)
                }
                ReminderContract.TAB_TIMER -> stateHolder.SaveableStateProvider("TIMER") {
                    TimerScreen(vm = vm)
                }
                else -> stateHolder.SaveableStateProvider("PROFILE") {
                    ProfileScreen(vm = vm)
                }
            }
        }

        if (!imeVisible) {
            FloatingNavBar(
                selectedTab = selectedTab,
                onSelect = { vm.onTabSelected(it) },
                onAdd = { vm.openCentralAdd() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }

        notice?.let { item ->
            GlassCard(
                onClick = { if (item.action == null) vm.dismissNotice() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = if (imeVisible) 14.dp else 96.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextPrimary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.actionLabel != null && item.action != null) {
                        Spacer(Modifier.width(8.dp))
                        SoftButton(
                            text = item.actionLabel,
                            onClick = { vm.handleNoticeAction() },
                            contentColor = if (item.action is NoticeAction.UndoTask) SG.Primary else SG.Primary,
                            containerColor = Color.White.copy(alpha = 0.55f)
                        )
                    }
                }
            }
        }
    }

    // 完成待办前的提醒：未完成子任务 / 未来关联规划
    completeCandidate?.let { task ->
        if (completeStage == 1) {
            val incomplete = subtasks.filter { it.taskId == task.id && !it.completed }
            ConfirmDialog(
                title = "还有 ${incomplete.size} 项子任务未完成",
                message = "完成「${task.title}」会一并勾选：\n" + incomplete.joinToString("\n") { "• ${it.title}" } + "\n\n完成后可在 5 秒内撤销。",
                confirmLabel = "一并完成",
                dismissLabel = "暂不完成",
                onConfirm = {
                    if (vm.futureLinkedBlocks(task.id).isNotEmpty()) completeStage = 2
                    else finishComplete(task.id, true, false)
                },
                onDismiss = {
                    completeCandidate = null
                    completeStage = 0
                }
            )
        } else if (completeStage == 2) {
            val future = vm.futureLinkedBlocks(task.id)
            ConfirmDialog(
                title = "有 ${future.size} 个未来关联规划",
                message = "提前完成「${task.title}」时，未来关联规划默认保留为独立安排，不中断你的日程。\n\n" +
                    future.joinToString("\n") { "• ${it.title}  ${formatMonthDay(epochDayOf(it.startAt))} ${formatHm(it.startAt)}–${formatHm(it.endAt)}" } +
                    "\n\n也可以选择取消这些未来规划及对应提醒。",
                confirmLabel = "保留为独立安排",
                extraLabel = "取消这些规划",
                dismissLabel = "暂不完成",
                onConfirm = { finishComplete(task.id, true, false) },
                onExtra = { finishComplete(task.id, true, true) },
                onDismiss = {
                    completeCandidate = null
                    completeStage = 0
                }
            )
        }
    }

    // 规划到点后的待确认提示
    settings.pendingPromptTaskId?.let { taskId ->
        val task = tasks.firstOrNull { it.id == taskId }
        if (task == null || task.completed || task.archived) {
            LaunchedEffect(taskId) { vm.resolvePendingPrompt(false) }
        } else {
            ConfirmDialog(
                title = "规划已结束",
                message = "关联规划已完成，是否同时完成待办「${task.title}」？\n\n完成不会自动发生在后台；若仍有未完成子任务，会一并勾选，可在提示条中撤销。",
                confirmLabel = "完成待办",
                dismissLabel = "暂不完成",
                onConfirm = { vm.resolvePendingPrompt(true) },
                onDismiss = { vm.resolvePendingPrompt(false) }
            )
        }
    }

    // 延长规划遇到冲突：先展示预览，确认后才写入
    extendPrompt?.let { state ->
        val preview = state.outcome.preview
        if (state.outcome.status == "BLOCKED" || preview == null) {
            val fixed = preview?.fixedConflicts.orEmpty()
            AlertDialog(
                onDismissRequest = { vm.dismissExtendPrompt() },
                containerColor = SG.Sheet,
                shape = RoundedCornerShape(26.dp),
                title = { Text("与固定安排冲突，未做修改", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
                text = {
                    Text(
                        "延长时间会与以下固定安排重叠，固定事项不能被自动移动：\n" +
                            fixed.joinToString("\n") { "• ${it.title}  ${formatHm(it.startAt)}–${formatHm(it.endAt)}" } +
                            "\n\n原规划与结束时间保持不变，所有提醒也没有改动。请返回调整规划或手动改期。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextSecondary
                    )
                },
                confirmButton = { TextButton(onClick = { vm.dismissExtendPrompt() }) { Text("知道了", color = SG.Primary, fontWeight = FontWeight.SemiBold) } }
            )
        } else {
            AlertDialog(
                onDismissRequest = { vm.dismissExtendPrompt() },
                containerColor = SG.Sheet,
                shape = RoundedCornerShape(26.dp),
                title = { Text("延长 5 分钟会顺延后续安排", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
                text = {
                    Text(
                        "「${preview.title}」结束时间将变为 ${formatHm(preview.newEndAt)}。以下弹性安排需要临时顺延，并自动重新安排提醒：\n" +
                            preview.shifts.joinToString("\n") { "• ${it.title}  ${formatHm(it.oldStartAt)}–${formatHm(it.oldEndAt)} → ${formatHm(it.newStartAt)}–${formatHm(it.newEndAt)}" } +
                            "\n\n固定事项不会被移动。在你确认前不会写入任何修改。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = { vm.confirmExtendBlock() }) { Text("确认顺延并延长", color = SG.Primary, fontWeight = FontWeight.SemiBold) }
                },
                dismissButton = { TextButton(onClick = { vm.dismissExtendPrompt() }) { Text("返回", color = SG.TextSecondary) } }
            )
        }
    }

    // 恢复弹性规划时的冲突确认
    resumePrompt?.let { state ->
        val out = state.outcome
        if (out.status == "BLOCKED" || out.fixedConflicts.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { vm.dismissResumePrompt() },
                containerColor = SG.Sheet,
                shape = RoundedCornerShape(26.dp),
                title = { Text("恢复时会与固定安排冲突", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
                text = {
                    Text(
                        "按冻结余量恢复后，新的结束时刻会碰到以下固定安排：\n" +
                            out.fixedConflicts.joinToString("\n") { "• ${it.title}  ${formatHm(it.startAt)}–${formatHm(it.endAt)}" } +
                            "\n\n固定事项不会被移动，规划保持暂停状态，原数据未修改。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextSecondary
                    )
                },
                confirmButton = { TextButton(onClick = { vm.dismissResumePrompt() }) { Text("知道了", color = SG.Primary, fontWeight = FontWeight.SemiBold) } }
            )
        } else {
            AlertDialog(
                onDismissRequest = { vm.dismissResumePrompt() },
                containerColor = SG.Sheet,
                shape = RoundedCornerShape(26.dp),
                title = { Text("恢复计时会顺延后续安排", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
                text = {
                    Text(
                        "按冻结余量恢复后，结束时间会变为 ${out.newEndAt?.let { formatHm(it) } ?: ""}。以下弹性事项需要顺延，并重新安排提醒：\n" +
                            out.conflicts.joinToString("\n") { "• ${it.title}  ${formatHm(it.startAt)}–${formatHm(it.endAt)}" } +
                            "\n\n确认前不会写入任何修改；固定事项不会移动。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextSecondary
                    )
                },
                confirmButton = { TextButton(onClick = { vm.confirmResumeBlock() }) { Text("顺延并恢复", color = SG.Primary, fontWeight = FontWeight.SemiBold) } },
                dismissButton = { TextButton(onClick = { vm.dismissResumePrompt() }) { Text("返回", color = SG.TextSecondary) } }
            )
        }
    }

    // 通知权限用途说明（Android 13+）
    if (showPermissionExplain) {
        AlertDialog(
            onDismissRequest = { showPermissionExplain = false },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("开启系统通知", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Text(
                    "拾光需要在锁屏或你使用其他应用时，通过系统通知栏、锁屏通知和系统横幅提醒你。\n\n开启后，待办、规划开始/结束与计时归零才能准时展示；通知上可以直接完成或稍后。即使暂不开启，事项与日程仍会保存在本机。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SG.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionExplain = false
                    onLaunchNotificationPermission()
                }) { Text("去开启", color = SG.Primary, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { showPermissionExplain = false }) { Text("暂不开启", color = SG.TextSecondary) } }
        )
    }

    // 底部面板宿主
    activeSheet?.let { sheet ->
        key(sheet) {
            when (sheet) {
                is ActiveSheet.TaskEditor -> TaskEditorSheet(
                    vm = vm,
                    sheet = sheet,
                    onClose = { vm.dismissSheet() },
                    onRequestNotificationPermission = { requestNotificationPermission() }
                )
                is ActiveSheet.PlanEditor -> PlanEditorSheet(
                    vm = vm,
                    sheet = sheet,
                    onClose = { vm.dismissSheet() },
                    onRequestNotificationPermission = { requestNotificationPermission() }
                )
                is ActiveSheet.QuickAdd -> QuickAddSheet(
                    vm = vm,
                    sheet = sheet,
                    onClose = { vm.dismissSheet() },
                    onRequestNotificationPermission = { requestNotificationPermission() }
                )
                is ActiveSheet.TaskDetail -> TaskDetailSheet(
                    vm = vm,
                    sheet = sheet,
                    onRequestComplete = { requestComplete(it) },
                    onClose = { vm.dismissSheet() }
                )
                is ActiveSheet.BlockDetail -> BlockDetailSheet(
                    vm = vm,
                    sheet = sheet,
                    onClose = { vm.dismissSheet() }
                )
                is ActiveSheet.TemplatePreview -> TemplatePreviewSheet(
                    vm = vm,
                    sheet = sheet,
                    onClose = { vm.dismissSheet() }
                )
                is ActiveSheet.CountdownDayEditor -> CountdownDayEditorSheet(
                    vm = vm,
                    sheet = sheet,
                    onClose = { vm.dismissSheet() }
                )
            }
        }
    }
}

@Composable
private fun FloatingNavBar(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(34.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .shadow(14.dp, shape, ambientColor = Color(0x332A5CA8), spotColor = Color(0x1A2A5CA8))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.46f))))
            .border(1.dp, Color.White.copy(alpha = 0.80f), shape)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FloatingNavItem("今日", Icons.Rounded.Today, selectedTab == ReminderContract.TAB_TODAY, { onSelect(ReminderContract.TAB_TODAY) }, Modifier.weight(1f))
        FloatingNavItem("规划", Icons.Rounded.CalendarMonth, selectedTab == ReminderContract.TAB_PLAN, { onSelect(ReminderContract.TAB_PLAN) }, Modifier.weight(1f))
        Box(Modifier.width(64.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .shadow(6.dp, CircleShape, ambientColor = Color(0x551467FF), spotColor = Color(0x441467FF))
                    .clip(CircleShape)
                    .background(SG.Primary)
                    .clickable(role = Role.Button, onClick = onAdd)
                    .semantics { contentDescription = "添加待办、规划或倒计时" },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(29.dp))
            }
        }
        FloatingNavItem("计时", Icons.Rounded.Timer, selectedTab == ReminderContract.TAB_TIMER, { onSelect(ReminderContract.TAB_TIMER) }, Modifier.weight(1f))
        FloatingNavItem("我的", Icons.Rounded.Person, selectedTab == ReminderContract.TAB_PROFILE, { onSelect(ReminderContract.TAB_PROFILE) }, Modifier.weight(1f))
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .height(54.dp)
            .clip(shape)
            .background(if (selected) Color.White.copy(alpha = 0.52f) else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) SG.Primary else SG.TextSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) SG.Primary else SG.TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
