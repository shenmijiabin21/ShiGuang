package com.shiguang.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.SubtaskDraft
import com.shiguang.app.data.TaskDraft
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.domain.Priority
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.RepeatRule
import com.shiguang.app.domain.RepeatType
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.domain.formatFriendlyDateTime
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.maskForWeekday
import com.shiguang.app.domain.millisAtMinute
import com.shiguang.app.domain.minuteOfDayOf
import com.shiguang.app.domain.previewTaskRepeatDates
import com.shiguang.app.domain.relativeDayLabel
import com.shiguang.app.domain.repeatTypeLabel
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.domain.weekdayShort
import com.shiguang.app.ui.ActiveSheet
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.FormDivider
import com.shiguang.app.ui.components.FormSectionLabel
import com.shiguang.app.ui.components.NumberStepper
import com.shiguang.app.ui.components.PrimaryButton
import com.shiguang.app.ui.components.SelectChip
import com.shiguang.app.ui.components.ShiGuangDatePickerDialog
import com.shiguang.app.ui.components.ShiGuangTimePickerDialog
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.components.categoryColor
import com.shiguang.app.ui.components.shFieldColors
import com.shiguang.app.ui.theme.SG
import kotlinx.coroutines.delay
import java.time.LocalDate

private fun mutableInt(value: Int) = mutableIntStateOf(value)

@Composable
fun TaskEditorSheet(
    vm: MainViewModel,
    sheet: ActiveSheet.TaskEditor,
    onClose: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val existing = sheet.taskId?.let { id -> tasks.firstOrNull { it.id == id } }
    if (sheet.taskId != null && existing == null) return
    var dirty by remember { mutableStateOf(false) }
    DiscardableSheet(onClose = onClose, dirty = dirty) {
        TaskFormContent(
            vm = vm,
            existing = existing,
            initialDate = if (existing == null) todayEpochDay(now) else null,
            focusReminder = sheet.focusReminder,
            showHeader = true,
            onSaved = { vm.dismissSheet() },
            onDirtyChange = { dirty = it },
            onRequestNotificationPermission = onRequestNotificationPermission
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskFormContent(
    vm: MainViewModel,
    existing: TaskEntity?,
    initialDate: Long?,
    focusReminder: Boolean,
    showHeader: Boolean,
    onSaved: () -> Unit,
    onDirtyChange: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val key = existing?.id
    val categories by vm.categories.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val today = todayEpochDay(now)

    val initialReminders = remember(key) {
        if (existing == null) emptyList()
        else vm.reminders.value.filter {
            it.entityId == existing.id && it.kind == ReminderKind.TASK &&
                it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)
        }.map { it.triggerAt }.sorted()
    }
    val initialSubtasks = remember(key) {
        if (existing == null) emptyList()
        else vm.subtasks.value.filter { it.taskId == existing.id }
            .sortedBy { it.sortOrder }
            .map { SubtaskDraft(it.id, it.title, it.completed) }
    }

    var title by remember(key) { mutableStateOf(existing?.title ?: "") }
    var notes by remember(key) { mutableStateOf(existing?.notes ?: "") }
    var categoryId by remember(key) { mutableStateOf(existing?.categoryId) }
    var priority by remember(key) { mutableInt(existing?.priority ?: Priority.NORMAL) }
    var pinned by remember(key) { mutableStateOf(existing?.pinned ?: false) }
    var plannedDate by remember(key) { mutableStateOf(if (existing != null) existing.plannedDate else (initialDate ?: today)) }
    var deadlineAt by remember(key) { mutableStateOf(existing?.deadlineAt) }
    val reminders = remember(key) { mutableStateListOf<Long>().apply { addAll(initialReminders) } }
    val subtasks = remember(key) { mutableStateListOf<SubtaskDraft>().apply { addAll(initialSubtasks) } }
    var repeatType by remember(key) { mutableStateOf(existing?.repeatType ?: RepeatType.NONE) }
    var repeatDaysMask by remember(key) { mutableIntStateOf(existing?.repeatDaysMask ?: 0) }
    var repeatAfterDays by remember(key) { mutableIntStateOf(existing?.repeatAfterDays?.coerceAtLeast(1) ?: 1) }
    var repeatMonthDay by remember(key) {
        mutableIntStateOf(existing?.repeatMonthDay?.takeIf { it in 1..31 } ?: (plannedDate?.let { LocalDate.ofEpochDay(it).dayOfMonth } ?: 1))
    }
    var followUpEnabled by remember(key) { mutableStateOf(existing?.followUpEnabled ?: false) }
    var editScope by remember(key) { mutableStateOf("THIS") }
    var moreExpanded by remember(key) { mutableStateOf(existing != null || focusReminder) }
    var titleError by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    var showPlannedDatePicker by remember { mutableStateOf(false) }
    var showDeadlineDatePicker by remember { mutableStateOf(false) }
    var showDeadlineTimePicker by remember { mutableStateOf(false) }
    var pendingDeadlineDate by remember { mutableStateOf<Long?>(null) }
    var showReminderDatePicker by remember { mutableStateOf(false) }
    var showReminderTimePicker by remember { mutableStateOf(false) }
    var pendingReminderDate by remember { mutableStateOf<Long?>(null) }
    var editingReminderIndex by remember { mutableStateOf<Int?>(null) }
    var showPastDialog by remember { mutableStateOf(false) }

    val initialSnapshot = remember(key) {
        listOf(
            existing?.title ?: "", existing?.notes ?: "", existing?.categoryId ?: "", existing?.priority ?: 0,
            existing?.pinned ?: false, existing?.plannedDate?.toString() ?: "", existing?.deadlineAt?.toString() ?: "",
            initialReminders.toString(), initialSubtasks.toString(), existing?.repeatType ?: RepeatType.NONE,
            existing?.repeatDaysMask ?: 0, existing?.repeatAfterDays ?: 1, existing?.repeatMonthDay ?: 0,
            existing?.followUpEnabled ?: false
        ).toString()
    }
    val currentSnapshot = listOf(
        title, notes, categoryId ?: "", priority, pinned, plannedDate?.toString() ?: "", deadlineAt?.toString() ?: "",
        reminders.sorted().toString(), subtasks.toList().toString(), repeatType, repeatDaysMask, repeatAfterDays,
        repeatMonthDay, followUpEnabled
    ).toString()
    val dirty = currentSnapshot != initialSnapshot
    LaunchedEffect(dirty) { onDirtyChange(dirty) }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (existing == null && !focusReminder) {
            delay(260)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        } else if (focusReminder) {
            delay(320)
            val futureIndex = reminders.indexOfFirst { it > System.currentTimeMillis() + 300L }
            if (futureIndex >= 0) editingReminderIndex = futureIndex else showReminderDatePicker = true
        }
    }

    val seriesLocked = existing?.seriesId != null && editScope == "THIS"
    val effectiveRepeat = if (seriesLocked) existing!!.repeatType else repeatType
    val effectiveMask = if (seriesLocked) existing!!.repeatDaysMask else repeatDaysMask
    val effectiveAfterDays = if (seriesLocked) existing!!.repeatAfterDays else repeatAfterDays
    val effectiveMonthDay = if (seriesLocked) existing!!.repeatMonthDay else repeatMonthDay

    fun buildDraft(reminderList: List<Long>): TaskDraft {
        val targetDay = plannedDate ?: today
        return TaskDraft(
            id = existing?.id,
            title = title.trim(),
            notes = notes.trim(),
            categoryId = categoryId,
            priority = priority,
            pinned = pinned,
            plannedDate = plannedDate,
            deadlineAt = deadlineAt,
            reminders = reminderList.distinctBy { it / 60_000L }.sorted(),
            subtasks = subtasks.map { it.copy(title = it.title.trim()) }.filter { it.title.isNotEmpty() },
            repeatType = if (effectiveRepeat == RepeatType.WEEKLY && effectiveMask == 0) RepeatType.NONE else effectiveRepeat,
            repeatDaysMask = effectiveMask,
            repeatAfterDays = effectiveAfterDays.coerceAtLeast(1),
            repeatMonthDay = effectiveMonthDay.coerceIn(1, 31),
            followUpEnabled = followUpEnabled,
            editScope = editScope
        )
    }

    fun performSave(list: List<Long>) {
        if (saving) return
        saving = true
        saveError = null
        vm.saveTask(buildDraft(list)) { result ->
            saving = false
            if (result.saved) onSaved() else saveError = result.error ?: "保存失败，请重试"
        }
    }

    fun trySave() {
        if (title.trim().isEmpty()) {
            titleError = true
            moreExpanded = false
            return
        }
        titleError = false
        val currentNow = System.currentTimeMillis()
        if (reminders.any { it <= currentNow + 300L }) {
            showPastDialog = true
        } else {
            performSave(reminders.toList())
        }
    }

    fun openReminderPicker() {
        pendingReminderDate = plannedDate ?: today
        editingReminderIndex = null
        showReminderDatePicker = true
    }

    if (showHeader) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (existing == null) "新建待办" else "编辑待办", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                Text("只输入标题也可以直接保存", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
            }
        }
    }

    Box(modifier = Modifier.fillMaxWidth().imePadding()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    if (titleError && it.isNotBlank()) titleError = false
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                placeholder = { Text("准备做点什么？", style = MaterialTheme.typography.titleMedium) },
                isError = titleError,
                supportingText = if (titleError) ({ Text("标题不能为空") }) else null,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = SG.TextPrimary),
                minLines = 1,
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                colors = shFieldColors()
            )

            if (existing?.seriesId != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FormSectionLabel("修改重复系列", hint = "先选择修改范围")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectChip("仅本次", editScope == "THIS", { editScope = "THIS" }, modifier = Modifier.weight(1f))
                        SelectChip("本次及以后", editScope == "FUTURE", { editScope = "FUTURE" }, modifier = Modifier.weight(1f))
                    }
                    Text(
                        if (editScope == "THIS") "只改当前实例，后续重复规则保持不变；如需调整重复方式请选择「本次及以后」。"
                        else "会更新当前实例与系列规则，过去已完成的记录不被改写。",
                        style = MaterialTheme.typography.bodySmall,
                        color = SG.TextSecondary
                    )
                }
                FormDivider()
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectChip("今天", plannedDate == today, { plannedDate = today }, icon = Icons.Rounded.CalendarMonth)
                SelectChip("明天", plannedDate == today + 1, { plannedDate = today + 1 }, icon = Icons.Rounded.Schedule)
                SelectChip(
                    plannedDate?.let { day ->
                        if (day == today || day == today + 1) "选日期" else formatMonthDay(day)
                    } ?: "选日期",
                    plannedDate != null && plannedDate != today && plannedDate != today + 1,
                    { showPlannedDatePicker = true },
                    icon = Icons.Rounded.Event
                )
                SelectChip(
                    reminders.firstOrNull()?.let { formatHm(it) } ?: "提醒",
                    reminders.isNotEmpty(),
                    { openReminderPicker() },
                    icon = Icons.Rounded.NotificationsNone
                )
            }

            if (plannedDate != null && relativeDayLabel(plannedDate!!, today) == null) {
                Text(
                    "计划日 ${formatMonthDay(plannedDate!!)} · ${weekdayShort(plannedDate!!)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SG.TextSecondary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            } else if (plannedDate == null) {
                Text("当前无计划日，保存后进入收集箱", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, modifier = Modifier.padding(start = 4.dp))
            }

            if (reminders.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reminders.sorted().forEach { trigger ->
                        val index = reminders.indexOf(trigger)
                        val shape = RoundedCornerShape(16.dp)
                        Row(
                            modifier = Modifier
                                .clip(shape)
                                .background(SG.Primary.copy(alpha = 0.12f))
                                .border(1.dp, SG.Primary.copy(alpha = 0.36f), shape),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .clickable(enabled = index >= 0) {
                                        if (index >= 0) editingReminderIndex = index
                                    }
                                    .padding(start = 12.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.NotificationsNone, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(formatFriendlyDateTime(trigger, today), style = MaterialTheme.typography.labelMedium, color = SG.Primary, fontWeight = FontWeight.SemiBold)
                            }
                            IconButton(
                                onClick = { reminders.remove(trigger) },
                                modifier = Modifier.size(40.dp).semantics { contentDescription = "移除 ${formatFriendlyDateTime(trigger, today)} 提醒" }
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }

            SelectChip(
                text = if (moreExpanded) "收起更多选项" else "更多选项 · 备注、子任务、分类、截止与重复",
                selected = moreExpanded,
                onClick = { moreExpanded = !moreExpanded },
                icon = if (moreExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                modifier = Modifier.fillMaxWidth()
            )

            if (moreExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("添加备注…", style = MaterialTheme.typography.bodyMedium) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = SG.TextPrimary),
                        minLines = 2,
                        maxLines = 5,
                        shape = RoundedCornerShape(16.dp),
                        colors = shFieldColors()
                    )

                    FormDivider()
                    FormSectionLabel("子任务", hint = if (subtasks.isEmpty()) "把一件事拆成几个小步骤" else "还有 ${subtasks.count { !it.completed }} 项未完成")
                    if (subtasks.isEmpty()) {
                        Text("暂无子任务。全部子任务勾选后会询问是否完成父任务；提前完成父任务也会先提示剩余项。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    }
                    subtasks.forEachIndexed { index, sub ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Checkbox) {
                                        subtasks[index] = sub.copy(completed = !sub.completed)
                                    }
                                    .semantics { contentDescription = if (sub.completed) "取消子任务 ${sub.title}" else "完成子任务 ${sub.title}" },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    Modifier
                                        .size(23.dp)
                                        .clip(CircleShape)
                                        .background(if (sub.completed) SG.Primary else Color.White.copy(alpha = 0.35f))
                                        .border(1.6.dp, if (sub.completed) SG.Primary else SG.TextSecondary.copy(alpha = 0.62f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (sub.completed) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                }
                            }
                            OutlinedTextField(
                                value = sub.title,
                                onValueChange = { newValue -> subtasks[index] = sub.copy(title = newValue) },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("子任务内容", style = MaterialTheme.typography.bodyMedium) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = SG.TextPrimary),
                                shape = RoundedCornerShape(14.dp),
                                colors = shFieldColors()
                            )
                            IconButton(
                                onClick = { subtasks.removeAt(index) },
                                modifier = Modifier.size(44.dp).semantics { contentDescription = "删除子任务" }
                            ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = SG.TextSecondary, modifier = Modifier.size(20.dp)) }
                        }
                    }
                    SoftButton("添加子任务", { subtasks.add(SubtaskDraft(null, "", false)) }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)

                    FormDivider()
                    FormSectionLabel("分类")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectChip("未分类", categoryId == null, { categoryId = null }, dotColor = SG.Inbox)
                        categories.forEach { cat ->
                            SelectChip(cat.name, categoryId == cat.id, { categoryId = cat.id }, dotColor = categoryColor(cat), selectedColor = categoryColor(cat))
                        }
                    }

                    FormDivider()
                    FormSectionLabel("优先级")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SelectChip("普通", priority == Priority.NORMAL, { priority = Priority.NORMAL }, modifier = Modifier.weight(1f))
                        SelectChip("重要", priority == Priority.IMPORTANT, { priority = Priority.IMPORTANT }, modifier = Modifier.weight(1f), selectedColor = SG.Life)
                        SelectChip("紧急", priority == Priority.URGENT, { priority = Priority.URGENT }, modifier = Modifier.weight(1f), selectedColor = SG.Red)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("置顶", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                            Text("无时间的置顶项会排在今日待办最前", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                        }
                        Switch(
                            checked = pinned,
                            onCheckedChange = { pinned = it },
                            colors = shSwitchColors(),
                            modifier = Modifier.semantics { contentDescription = "置顶待办" }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("未确认追提醒", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                            Text("默认关闭；开启后每 15 分钟追提醒一次，最多追加 3 次；稍后或完成即停止", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                        }
                        Switch(
                            checked = followUpEnabled,
                            onCheckedChange = { followUpEnabled = it },
                            colors = shSwitchColors(),
                            modifier = Modifier.semantics { contentDescription = "未确认追提醒" }
                        )
                    }

                    FormDivider()
                    FormSectionLabel("计划日与截止", hint = "计划日决定清单归属，截止决定逾期")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton(
                            text = plannedDate?.let { "计划日 ${formatMonthDay(it)}" } ?: "无计划日（收集箱）",
                            onClick = { showPlannedDatePicker = true },
                            icon = Icons.Rounded.CalendarMonth,
                            modifier = Modifier.weight(1f)
                        )
                        if (plannedDate != null) {
                            SelectChip("移入收集箱", false, { plannedDate = null })
                        } else {
                            SelectChip("安排到今天", false, { plannedDate = today })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (deadlineAt == null) {
                            SoftButton("添加截止时间", {
                                pendingDeadlineDate = plannedDate ?: today
                                showDeadlineDatePicker = true
                            }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Event)
                        } else {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(SG.Red.copy(alpha = 0.09f))
                                    .border(1.dp, SG.Red.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                                    .clickable {
                                        pendingDeadlineDate = epochDayOf(deadlineAt!!)
                                        showDeadlineDatePicker = true
                                    }
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Event, contentDescription = null, tint = SG.Red, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "截止 ${formatFriendlyDateTime(deadlineAt!!, today)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SG.Red,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { deadlineAt = null }, modifier = Modifier.size(42.dp).semantics { contentDescription = "移除截止时间" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = SG.Red, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }

                    FormDivider()
                    FormSectionLabel("重复", hint = if (seriesLocked) "在「本次及以后」下修改规则" else "固定周期按日历推进")
                    if (seriesLocked) {
                        SelectChip(repeatTypeLabel(effectiveRepeat), true, {}, enabled = false, modifier = Modifier.fillMaxWidth())
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectChip("不重复", effectiveRepeat == RepeatType.NONE, { repeatType = RepeatType.NONE })
                            SelectChip("每天", effectiveRepeat == RepeatType.DAILY, { repeatType = RepeatType.DAILY })
                            SelectChip("每周", effectiveRepeat == RepeatType.WEEKLY, {
                                repeatType = RepeatType.WEEKLY
                                if (repeatDaysMask == 0) repeatDaysMask = maskForWeekday(LocalDate.ofEpochDay(plannedDate ?: today).dayOfWeek)
                            })
                            SelectChip("每月", effectiveRepeat == RepeatType.MONTHLY, {
                                repeatType = RepeatType.MONTHLY
                                if (repeatMonthDay == 0) repeatMonthDay = LocalDate.ofEpochDay(plannedDate ?: today).dayOfMonth
                            })
                            SelectChip("完成后 N 天", effectiveRepeat == RepeatType.AFTER_DONE, { repeatType = RepeatType.AFTER_DONE })
                        }
                        if (effectiveRepeat == RepeatType.WEEKLY) {
                            Text("选择每周重复的星期（可多选）", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { index, label ->
                                    val bit = 1 shl index
                                    SelectChip(
                                        text = "周$label",
                                        selected = (repeatDaysMask and bit) != 0,
                                        onClick = { repeatDaysMask = repeatDaysMask xor bit },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        if (effectiveRepeat == RepeatType.MONTHLY) {
                            FormSectionLabel("每月指定日", hint = "不存在的日期会自动跳过")
                            NumberStepper(
                                value = effectiveMonthDay.coerceIn(1, 31),
                                onChange = { repeatMonthDay = it },
                                range = 1..31,
                                label = { "每月 $it 日" },
                                valueDescription = "每月日期",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (effectiveRepeat == RepeatType.AFTER_DONE) {
                            FormSectionLabel("完成后周期", hint = "只在确认完成后计算下一次")
                            NumberStepper(
                                value = effectiveAfterDays.coerceIn(1, 365),
                                onChange = { repeatAfterDays = it },
                                range = 1..365,
                                label = { "完成后 $it 天后" },
                                valueDescription = "间隔天数",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (effectiveRepeat != RepeatType.NONE) {
                            val previewDates = remember(effectiveRepeat, effectiveMask, effectiveAfterDays, effectiveMonthDay, plannedDate, today) {
                                previewTaskRepeatDates(
                                    RepeatRule(effectiveRepeat, effectiveMask, effectiveAfterDays, effectiveMonthDay),
                                    plannedDate ?: today,
                                    today,
                                    3
                                )
                            }
                            if (previewDates.isNotEmpty()) {
                                Text(
                                    "接下来预览：" + previewDates.joinToString("、") { "${formatMonthDay(it)} ${weekdayShort(it)}" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SG.Primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            if (saveError != null) {
                Text(saveError!!, color = SG.Red, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(SG.Sheet.copy(alpha = 0.97f))
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            PrimaryButton(
                text = when {
                    saving -> "保存中…"
                    existing == null -> "保存待办"
                    else -> "保存修改"
                },
                onClick = { trySave() },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showPlannedDatePicker) {
        ShiGuangDatePickerDialog(
            initialEpochDay = plannedDate ?: today,
            title = "选择计划日",
            onDismiss = { showPlannedDatePicker = false },
            onSelect = {
                plannedDate = it
                if (repeatMonthDay !in 1..31) repeatMonthDay = LocalDate.ofEpochDay(it).dayOfMonth
                showPlannedDatePicker = false
            }
        )
    }
    if (showDeadlineDatePicker) {
        ShiGuangDatePickerDialog(
            initialEpochDay = pendingDeadlineDate ?: plannedDate ?: today,
            title = "选择截止日期",
            onDismiss = { showDeadlineDatePicker = false },
            onSelect = {
                pendingDeadlineDate = it
                showDeadlineDatePicker = false
                showDeadlineTimePicker = true
            }
        )
    }
    if (showDeadlineTimePicker) {
        ShiGuangTimePickerDialog(
            initialMinuteOfDay = deadlineAt?.let { minuteOfDayOf(it) } ?: (18 * 60),
            title = "选择截止时间",
            onDismiss = { showDeadlineTimePicker = false },
            onSelect = { minute ->
                deadlineAt = millisAtMinute(pendingDeadlineDate ?: plannedDate ?: today, minute)
                showDeadlineTimePicker = false
            }
        )
    }
    if (showReminderDatePicker) {
        ShiGuangDatePickerDialog(
            initialEpochDay = pendingReminderDate ?: plannedDate ?: today,
            title = if (editingReminderIndex != null) "选择提醒日期" else "选择提醒日期",
            onDismiss = { showReminderDatePicker = false },
            onSelect = {
                pendingReminderDate = it
                showReminderDatePicker = false
                showReminderTimePicker = true
            }
        )
    }
    if (showReminderTimePicker) {
        val existingTrigger = editingReminderIndex?.let { reminders.getOrNull(it) }
        ShiGuangTimePickerDialog(
            initialMinuteOfDay = existingTrigger?.let { minuteOfDayOf(it) } ?: settings.defaultReminderMinute,
            title = "选择提醒时间",
            onDismiss = {
                showReminderTimePicker = false
                editingReminderIndex = null
            },
            onSelect = { minute ->
                val actualDay = when {
                    existingTrigger != null -> epochDayOf(existingTrigger)
                    pendingReminderDate != null -> pendingReminderDate!!
                    else -> plannedDate ?: today
                }
                val trigger = millisAtMinute(actualDay, minute)
                val editIndex = editingReminderIndex
                if (editIndex != null && editIndex in reminders.indices) {
                    val updated = reminders.toMutableList().also { it[editIndex] = trigger }
                    reminders.clear()
                    reminders.addAll(updated.distinctBy { it / 60_000L }.sorted())
                } else {
                    if (reminders.none { it / 60_000L == trigger / 60_000L }) reminders.add(trigger)
                    reminders.sort()
                    if (!vm.systemStatus.value.notificationsEnabled) onRequestNotificationPermission()
                }
                showReminderTimePicker = false
                editingReminderIndex = null
                pendingReminderDate = null
            }
        )
    }

    if (showPastDialog) {
        ConfirmDialog(
            title = "提醒时间已经过去",
            message = "有 ${reminders.count { it <= System.currentTimeMillis() + 300L }} 个提醒时间早于当前时刻。选择立即提醒、返回重新选择，或者只保存事项而不登记过期提醒。",
            confirmLabel = "立即提醒",
            onConfirm = {
                showPastDialog = false
                val keep = reminders.filter { it > System.currentTimeMillis() + 300L }
                val immediate = System.currentTimeMillis() + 1500L
                performSave((keep + immediate).distinctBy { it / 60_000L })
            },
            onDismiss = { showPastDialog = false },
            dismissLabel = "仅保存",
            extraLabel = "重新选择",
            onExtra = {
                showPastDialog = false
                val currentNow = System.currentTimeMillis()
                reminders.removeAll { it <= currentNow + 300L }
                openReminderPicker()
            }
        )
    }
}

@Composable
fun shSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = SG.Primary,
    checkedBorderColor = SG.Primary,
    uncheckedThumbColor = Color.White,
    uncheckedTrackColor = SG.TextTertiary.copy(alpha = 0.28f),
    uncheckedBorderColor = SG.TextTertiary.copy(alpha = 0.45f)
)
