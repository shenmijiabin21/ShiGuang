package com.shiguang.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.TaskFilter
import com.shiguang.app.domain.filterTasks
import com.shiguang.app.domain.formatFriendlyDateTime
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.ui.AddMode
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.CompletedTaskRow
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.EmptyState
import com.shiguang.app.ui.components.GlassCard
import com.shiguang.app.ui.components.ScreenHeader
import com.shiguang.app.ui.components.ShiGuangDatePickerDialog
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.components.SwipeTaskRow
import com.shiguang.app.ui.components.categoryColor
import com.shiguang.app.ui.theme.SG

private val FilterOptions = listOf(
    TaskFilter.ALL to "全部",
    TaskFilter.INBOX to "收集箱",
    TaskFilter.TODAY to "今天",
    TaskFilter.FUTURE to "未来",
    TaskFilter.OVERDUE to "逾期",
    TaskFilter.COMPLETED to "已完成",
    TaskFilter.ARCHIVED to "已归档"
)

@Composable
private fun SelectablePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) SG.Primary else Color.White.copy(alpha = 0.36f))
            .border(1.dp, if (selected) SG.Primary else Color.White.copy(alpha = 0.62f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else SG.TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
fun AllTasksScreen(vm: MainViewModel, onRequestComplete: (TaskEntity) -> Unit) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val subtasks by vm.subtasks.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val highlighted by vm.highlightTaskId.collectAsStateWithLifecycle()
    val filter by vm.allTasksFilter.collectAsStateWithLifecycle()

    val today = todayEpochDay(now)
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingDelete by remember { mutableStateOf<TaskEntity?>(null) }
    var confirmBatchComplete by remember { mutableStateOf(false) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    var showBatchCategory by remember { mutableStateOf(false) }
    var batchDatePicker by remember { mutableStateOf(false) }
    var pendingBatchDate by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(categories) {
        if (selectedCategoryId != null && categories.none { it.id == selectedCategoryId }) selectedCategoryId = null
    }
    LaunchedEffect(filter) {
        selectedIds = emptySet()
    }
    val catMap = remember(categories) { categories.associateBy { it.id } }
    val result = remember(tasks, reminders, filter, query, selectedCategoryId, today, now) {
        filterTasks(tasks, reminders, filter, query, selectedCategoryId, today, now)
    }
    val selectionMode = selectedIds.isNotEmpty()

    fun clearFilters() {
        query = ""
        selectedCategoryId = null
        vm.allTasksFilter.value = TaskFilter.ALL
    }

    fun nextReminder(taskId: String): Long? = reminders.asSequence()
        .filter {
            it.entityId == taskId && it.kind in ReminderKind.taskKinds &&
                it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)
        }
        .map { it.triggerAt }.minOrNull()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            ScreenHeader(
                title = "全部待办",
                subtitle = if (selectionMode) "已选 ${selectedIds.size} 项" else "搜索标题和备注，长按进入批量选择",
                onBack = {
                    if (selectionMode) selectedIds = emptySet() else vm.closeAllTasks()
                }
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索待办标题或备注", color = SG.TextTertiary, style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = SG.TextSecondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "清除搜索", tint = SG.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.50f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.34f),
                    focusedBorderColor = SG.Primary.copy(alpha = 0.65f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.72f),
                    focusedTextColor = SG.TextPrimary,
                    unfocusedTextColor = SG.TextPrimary,
                    cursorColor = SG.Primary
                )
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterOptions.forEach { (key, label) ->
                    SelectablePill(text = label, selected = filter == key, onClick = {
                        vm.allTasksFilter.value = key
                        selectedIds = emptySet()
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectablePill(text = "全部分类", selected = selectedCategoryId == null, onClick = { selectedCategoryId = null })
                categories.forEach { cat ->
                    SelectablePill(text = cat.name, selected = selectedCategoryId == cat.id, onClick = {
                        selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id
                    })
                }
            }
            if (selectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        selectedIds = if (selectedIds.size == result.size) emptySet() else result.map { it.id }.toSet()
                    }) { Text(if (selectedIds.size == result.size && result.isNotEmpty()) "取消全选" else "全选当前 ${result.size} 项", color = SG.Primary) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { selectedIds = emptySet() }) { Text("完成选择", color = SG.TextSecondary) }
                }
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        query.isNotBlank() -> "找到 ${result.size} 项匹配待办"
                        filter == TaskFilter.ALL && selectedCategoryId == null -> "共 ${result.size} 项待办"
                        else -> "当前筛选下 ${result.size} 项待办"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = SG.TextSecondary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            Spacer(Modifier.height(6.dp))

            if (result.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(top = 12.dp)) {
                    val hasFilter = query.isNotBlank() || filter != TaskFilter.ALL || selectedCategoryId != null
                    if (hasFilter) {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = "没有符合条件的待办",
                            message = "换个关键词，或者清除筛选条件后再看看。",
                            actionLabel = "清除筛选",
                            onAction = { clearFilters() }
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Rounded.Inbox,
                            title = "还没有待办",
                            message = "记下一件想完成的小事，让今天有个清晰的开始。",
                            actionLabel = "记一件事",
                            onAction = { vm.openQuickAdd(AddMode.TODO, date = today) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = if (selectionMode) 180.dp else 124.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(result, key = { it.id }) { task ->
                        val active = !task.completed && !task.archived && !task.skipped
                        if (active) {
                            SwipeTaskRow(
                                task = task,
                                category = catMap[task.categoryId],
                                subtasks = subtasks.filter { it.taskId == task.id },
                                nextReminderAt = nextReminder(task.id),
                                now = now,
                                selected = task.id in selectedIds,
                                selectionMode = selectionMode,
                                highlighted = highlighted == task.id,
                                enableSwipe = !selectionMode,
                                onOpen = { vm.openTaskDetail(task.id) },
                                onToggleComplete = { onRequestComplete(task) },
                                onBell = { vm.openTaskEditor(task.id, focusReminder = true) },
                                onLongPress = {
                                    selectedIds = if (selectedIds.isEmpty()) setOf(task.id) else selectedIds + task.id
                                },
                                onSelectToggle = {
                                    selectedIds = if (task.id in selectedIds) selectedIds - task.id else selectedIds + task.id
                                },
                                onSnooze = { vm.snoozeTask(task.id) },
                                onReschedule = { vm.openTaskEditor(task.id) },
                                onDelete = { pendingDelete = task }
                            )
                        } else {
                            val archived = task.archived
                            CompletedTaskRow(
                                task = task,
                                completedLabel = when {
                                    archived -> "已归档 · " + (task.completedAt?.let { "${formatMonthDay(todayEpochDay(it))} ${formatHm(it)} 完成" } ?: if (task.skipped) "跳过本次，不计入完成" else "保留历史")
                                    task.completedAt != null -> "${formatMonthDay(todayEpochDay(task.completedAt))} ${formatHm(task.completedAt)} 完成"
                                    else -> "已完成"
                                },
                                archived = archived,
                                onOpen = { vm.openTaskDetail(task.id) },
                                onRestore = { if (archived) vm.restoreArchived(task.id) else vm.restoreCompleted(task.id) },
                                onArchive = { vm.archiveTask(task.id) },
                                onDelete = if (archived) ({ pendingDelete = task }) else null
                            )
                        }
                    }
                }
            }
        }

        if (selectionMode) {
            GlassCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 96.dp),
                padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SoftButton("完成", { confirmBatchComplete = true })
                    SoftButton("移分类", { showBatchCategory = true })
                    SoftButton("改期", { batchDatePicker = true })
                    SoftButton("删除", { confirmBatchDelete = true }, contentColor = SG.Red, containerColor = SG.DangerBg.copy(alpha = 0.7f), borderColor = SG.Red.copy(alpha = 0.25f))
                }
            }
        }
    }

    pendingDelete?.let { task ->
        val future = task.seriesId != null
        var deleteFuture by remember(task.id) { mutableStateOf(false) }
        if (future) {
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                containerColor = SG.Sheet,
                shape = RoundedCornerShape(26.dp),
                title = { Text("删除重复待办", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
                text = { Text("「${task.title}」属于重复系列，请选择删除范围；过去已完成的记录不会被删除。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary) },
                confirmButton = {
                    TextButton(onClick = { vm.deleteTask(task.id, true); pendingDelete = null }) { Text("本次及以后", color = SG.Red, fontWeight = FontWeight.SemiBold) }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { vm.deleteTask(task.id, false); pendingDelete = null }) { Text("仅本次", color = SG.TextSecondary) }
                        TextButton(onClick = { pendingDelete = null }) { Text("取消", color = SG.TextSecondary) }
                    }
                }
            )
        } else {
            ConfirmDialog(
                title = "删除待办",
                message = "确定删除「${task.title}」？相关提醒和子任务会一并清除，无法恢复。",
                confirmLabel = "删除",
                danger = true,
                onConfirm = { vm.deleteTask(task.id, false); pendingDelete = null },
                onDismiss = { pendingDelete = null }
            )
        }
    }

    if (confirmBatchComplete) {
        ConfirmDialog(
            title = "批量完成 ${selectedIds.size} 项",
            message = "将完成所选待办，并一并勾选其未完成子任务；重复待办会生成下一次实例，未来关联规划保留为独立安排。",
            confirmLabel = "完成 ${selectedIds.size} 项",
            onConfirm = {
                vm.batchComplete(selectedIds)
                selectedIds = emptySet()
                confirmBatchComplete = false
            },
            onDismiss = { confirmBatchComplete = false }
        )
    }

    if (confirmBatchDelete) {
        ConfirmDialog(
            title = "批量删除 ${selectedIds.size} 项",
            message = "将删除所选待办及其未触发提醒、子任务，删除后无法恢复。",
            confirmLabel = "删除 ${selectedIds.size} 项",
            danger = true,
            onConfirm = {
                vm.batchDelete(selectedIds)
                selectedIds = emptySet()
                confirmBatchDelete = false
            },
            onDismiss = { confirmBatchDelete = false }
        )
    }

    if (showBatchCategory) {
        AlertDialog(
            onDismissRequest = { showBatchCategory = false },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("移动 ${selectedIds.size} 项到分类", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CategoryChoiceRow("未分类", SG.Inbox, onClick = {
                        vm.batchSetCategory(selectedIds, null, "未分类")
                        selectedIds = emptySet()
                        showBatchCategory = false
                    })
                    categories.forEach { cat ->
                        CategoryChoiceRow(cat.name, categoryColor(cat), onClick = {
                            vm.batchSetCategory(selectedIds, cat.id, cat.name)
                            selectedIds = emptySet()
                            showBatchCategory = false
                        })
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showBatchCategory = false }) { Text("取消", color = SG.TextSecondary) } }
        )
    }

    if (batchDatePicker) {
        ShiGuangDatePickerDialog(
            initialEpochDay = today,
            title = "将 ${selectedIds.size} 项改期到",
            onDismiss = { batchDatePicker = false },
            onSelect = {
                pendingBatchDate = it
                batchDatePicker = false
            }
        )
    }

    pendingBatchDate?.let { date ->
        ConfirmDialog(
            title = "批量改期 ${selectedIds.size} 项",
            message = "将所选待办的计划日改到 ${formatMonthDay(date)}；已有的截止时间与未来提醒会保持时刻整体平移。也可以把它们移入收集箱。",
            confirmLabel = "改期到 ${formatMonthDay(date)}",
            extraLabel = "移入收集箱",
            onExtra = {
                vm.batchReschedule(selectedIds, null)
                selectedIds = emptySet()
                pendingBatchDate = null
            },
            onConfirm = {
                vm.batchReschedule(selectedIds, date)
                selectedIds = emptySet()
                pendingBatchDate = null
            },
            onDismiss = { pendingBatchDate = null }
        )
    }
}

@Composable
private fun CategoryChoiceRow(name: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(color))
        Spacer(Modifier.width(12.dp))
        Text(name, style = MaterialTheme.typography.bodyLarge, color = SG.TextPrimary)
    }
}
