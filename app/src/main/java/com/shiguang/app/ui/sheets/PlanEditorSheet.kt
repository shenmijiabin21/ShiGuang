package com.shiguang.app.ui.sheets

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.BlockDraft
import com.shiguang.app.data.BlockSaveOutcome
import com.shiguang.app.data.db.TimeBlockEntity
import com.shiguang.app.domain.BlockRepeat
import com.shiguang.app.domain.blockRepeatLabel
import com.shiguang.app.domain.blockRepeatOccurrenceDays
import com.shiguang.app.domain.dayStartMillis
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.domain.formatDurationHuman
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMinuteOfDay
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.maskForWeekday
import com.shiguang.app.domain.millisAtMinute
import com.shiguang.app.domain.minuteOfDayOf
import com.shiguang.app.domain.roundUpToQuarter
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.domain.weekdayShort
import com.shiguang.app.ui.ActiveSheet
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.FormDivider
import com.shiguang.app.ui.components.FormSectionLabel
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
import java.time.LocalTime

@Composable
fun PlanEditorSheet(
    vm: MainViewModel,
    sheet: ActiveSheet.PlanEditor,
    onClose: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val existing = sheet.blockId?.let { id -> blocks.firstOrNull { it.id == id } }
    if (sheet.blockId != null && existing == null) return
    var dirty by remember { mutableStateOf(false) }
    DiscardableSheet(onClose = onClose, dirty = dirty) {
        PlanFormContent(
            vm = vm,
            existing = existing,
            initialStartAt = sheet.initialStartAt,
            initialEndAt = sheet.initialEndAt,
            focusReminders = sheet.focusReminders,
            showHeader = true,
            onSaved = { vm.dismissSheet() },
            onDirtyChange = { dirty = it },
            onRequestNotificationPermission = onRequestNotificationPermission
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanFormContent(
    vm: MainViewModel,
    existing: TimeBlockEntity?,
    initialStartAt: Long?,
    initialEndAt: Long?,
    focusReminders: Boolean,
    showHeader: Boolean,
    onSaved: () -> Unit,
    onDirtyChange: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val key = existing?.id
    val categories by vm.categories.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val today = todayEpochDay(now)
    val defaultStart = remember(key) {
        existing?.startAt ?: initialStartAt ?: roundUpToQuarter(now + 60_000L)
    }
    val defaultEnd = remember(key) {
        existing?.endAt ?: initialEndAt ?: (defaultStart + 30 * 60_000L)
    }
    val initialDate = remember(key) { epochDayOf(defaultStart) }
    val initialStartMinute = remember(key) { minuteOfDayOf(defaultStart) }
    val initialEndMinute = remember(key) { minuteOfDayOf(defaultEnd) }
    val initialNextDay = remember(key) { epochDayOf(defaultEnd) > epochDayOf(defaultStart) }

    var title by remember(key) { mutableStateOf(existing?.title ?: "") }
    var date by remember(key) { mutableStateOf(initialDate) }
    var startMinute by remember(key) { mutableIntStateOf(initialStartMinute) }
    var endMinute by remember(key) { mutableIntStateOf(initialEndMinute) }
    var nextDay by remember(key) { mutableStateOf(initialNextDay) }
    var categoryId by remember(key) { mutableStateOf(existing?.categoryId) }
    var linkedTaskId by remember(key) { mutableStateOf(existing?.linkedTaskId) }
    var fixed by remember(key) { mutableStateOf(existing?.fixed ?: false) }
    var remindBefore by remember(key) { mutableIntStateOf(existing?.remindBeforeMinutes ?: 0) }
    var remindStart by remember(key) { mutableStateOf(existing?.remindStart ?: true) }
    var remindEnd by remember(key) { mutableStateOf(existing?.remindEnd ?: true) }
    var repeatType by remember(key) { mutableStateOf(existing?.repeatType ?: BlockRepeat.NONE) }
    var repeatDaysMask by remember(key) {
        mutableIntStateOf(existing?.repeatDaysMask?.takeIf { it and 0x7F != 0 } ?: maskForWeekday(LocalDate.ofEpochDay(initialDate).dayOfWeek))
    }
    var editScope by remember(key) { mutableStateOf("THIS") }
    var titleError by remember { mutableStateOf(false) }
    var timeError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var pendingEarlierStart by remember { mutableStateOf<Int?>(null) }
    var pendingEarlierEnd by remember { mutableStateOf<Int?>(null) }
    var conflictOutcome by remember { mutableStateOf<BlockSaveOutcome?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    var showTaskPicker by remember { mutableStateOf(false) }

    fun startAt(): Long = millisAtMinute(date, startMinute)
    fun endAt(): Long = millisAtMinute(if (nextDay) date + 1 else date, endMinute)
    fun validEnd(): Long {
        val s = startAt()
        var e = endAt()
        if (e <= s) e += 86_400_000L
        return e
    }

    val startSnapshot = remember(key) {
        listOf(
            existing?.title ?: "", initialDate, initialStartMinute, initialEndMinute, initialNextDay,
            existing?.categoryId ?: "", existing?.linkedTaskId ?: "", existing?.fixed ?: false,
            existing?.remindBeforeMinutes ?: 0, existing?.remindStart ?: true, existing?.remindEnd ?: true,
            existing?.repeatType ?: BlockRepeat.NONE, existing?.repeatDaysMask ?: 0
        ).toString()
    }
    val currentSnapshot = listOf(
        title, date, startMinute, endMinute, nextDay, categoryId ?: "", linkedTaskId ?: "", fixed,
        remindBefore, remindStart, remindEnd, repeatType, if (repeatType == BlockRepeat.WEEKLY) repeatDaysMask else 0
    ).toString()
    val dirty = currentSnapshot != startSnapshot
    LaunchedEffect(dirty) { onDirtyChange(dirty) }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (existing == null && !focusReminders) {
            delay(260)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }

    val series = existing?.seriesId != null
    val singleSeriesEdit = series && editScope != "FUTURE"
    val effectiveRepeat = if (singleSeriesEdit) existing!!.repeatType else repeatType
    val effectiveMask = if (singleSeriesEdit) existing!!.repeatDaysMask else repeatDaysMask
    val duration = (endAt() - startAt()).let { if (it > 0) it else validEnd() - startAt() }

    fun effectiveStart(): Long = millisAtMinute(date, startMinute)
    fun effectiveEnd(): Long = effectiveStart() + duration

    fun buildDraft(): BlockDraft {
        val s = effectiveStart()
        val e = effectiveEnd()
        return BlockDraft(
            id = existing?.id,
            title = title.trim(),
            startAt = s,
            endAt = e,
            categoryId = categoryId,
            linkedTaskId = linkedTaskId,
            fixed = fixed,
            remindBeforeMinutes = remindBefore,
            remindStart = remindStart,
            remindEnd = remindEnd,
            repeatType = effectiveRepeat,
            repeatDaysMask = if (effectiveRepeat == BlockRepeat.WEEKLY) effectiveMask else 0,
            editScope = editScope
        )
    }

    fun submit(allowOverlap: Boolean = false, moveToGap: Boolean = false) {
        if (saving) return
        saving = true
        saveError = null
        vm.saveBlock(buildDraft(), allowOverlap = allowOverlap, moveToNextGap = moveToGap) { result ->
            saving = false
            when (result.status) {
                "SAVED" -> {
                    conflictOutcome = null
                    onSaved()
                }
                "CONFLICT" -> conflictOutcome = result
                else -> saveError = result.error ?: "保存失败，请重试"
            }
        }
    }

    fun trySave() {
        if (title.trim().isEmpty()) {
            titleError = true
            return
        }
        titleError = false
        if (startMinute == endMinute) {
            timeError = "开始时间与结束时间不能相同"
            return
        }
        timeError = null
        submit()
    }

    fun onStartPicked(minute: Int) {
        if (minute == endMinute) {
            timeError = "开始时间与结束时间不能相同，请先调整结束时间"
            return
        }
        timeError = null
        if (minute > endMinute && !nextDay) {
            pendingEarlierStart = minute
        } else {
            startMinute = minute
            if (minute < endMinute && nextDay) nextDay = false
        }
    }

    fun onEndPicked(minute: Int) {
        if (minute == startMinute) {
            timeError = "开始时间与结束时间不能相同，请调整其中一个时间"
            return
        }
        timeError = null
        if (minute < startMinute && !nextDay) {
            pendingEarlierEnd = minute
        } else {
            endMinute = minute
            if (minute > startMinute && nextDay) nextDay = false
        }
    }

    if (showHeader) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (existing == null) "新建时间规划" else "编辑时间规划", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                Text("把需要专门留出时间的事排进今天的时间轴", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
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
                placeholder = { Text("这段时间要做什么？", style = MaterialTheme.typography.titleMedium) },
                isError = titleError,
                supportingText = if (titleError) ({ Text("标题不能为空") }) else null,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = SG.TextPrimary),
                maxLines = 2,
                shape = RoundedCornerShape(18.dp),
                colors = shFieldColors()
            )

            if (series) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FormSectionLabel("修改重复安排", hint = "先选择修改范围")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectChip("仅本次", editScope == "THIS", { editScope = "THIS" }, modifier = Modifier.weight(1f))
                        SelectChip("本次及以后", editScope == "FUTURE", { editScope = "FUTURE" }, modifier = Modifier.weight(1f))
                    }
                    Text(
                        if (editScope == "THIS") "只修改当前这一个时间块，历史与后续重复规则不变。"
                        else "会重建当前与之后的安排，过去的时间块保持不动。",
                        style = MaterialTheme.typography.bodySmall,
                        color = SG.TextSecondary
                    )
                }
            }

            FormSectionLabel("日期与时间", hint = if (nextDay) "跨午夜 · 次日结束" else "当天结束")
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SoftButton(
                    text = "${formatMonthDay(date)} ${weekdayShort(date)}",
                    onClick = { showDatePicker = true },
                    icon = Icons.Rounded.CalendarMonth
                )
                SoftButton(text = formatMinuteOfDay(startMinute), onClick = { showStartPicker = true }, icon = Icons.Rounded.Schedule)
                SoftButton(
                    text = formatMinuteOfDay(endMinute) + if (nextDay) " · 次日" else " · 结束",
                    onClick = { showEndPicker = true },
                    icon = Icons.Rounded.Schedule
                )
            }
            Text(
                "自动时长 ${formatDurationHuman(duration)}" + if (nextDay) " · 结束时间记为次日 ${formatMinuteOfDay(endMinute)}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = SG.Primary,
                fontWeight = FontWeight.Medium
            )
            if (timeError != null) {
                Text(timeError!!, color = SG.Red, style = MaterialTheme.typography.bodySmall)
            }

            FormDivider()
            FormSectionLabel("分类")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("未分类", categoryId == null, { categoryId = null }, dotColor = SG.Inbox)
                categories.forEach { cat ->
                    SelectChip(cat.name, categoryId == cat.id, { categoryId = cat.id }, dotColor = categoryColor(cat), selectedColor = categoryColor(cat))
                }
            }

            FormDivider()
            FormSectionLabel("关联待办", hint = "可空；结束时不会自动勾选待办")
            val linkedTask = tasks.firstOrNull { it.id == linkedTaskId }
            SoftButton(
                text = linkedTask?.title?.let { "关联：$it" } ?: "不关联待办",
                onClick = { showTaskPicker = true },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.NotificationsNone
            )

            FormDivider()
            FormSectionLabel("重复", hint = if (singleSeriesEdit && series) "仅本次不改规则" else "未来 30 天预览")
            if (singleSeriesEdit && series) {
                SelectChip(blockRepeatLabel(effectiveRepeat), true, {}, enabled = false, modifier = Modifier.fillMaxWidth())
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectChip("不重复", effectiveRepeat == BlockRepeat.NONE, { repeatType = BlockRepeat.NONE })
                    SelectChip("每天", effectiveRepeat == BlockRepeat.DAILY, { repeatType = BlockRepeat.DAILY })
                    SelectChip("工作日", effectiveRepeat == BlockRepeat.WEEKDAYS, { repeatType = BlockRepeat.WEEKDAYS })
                    SelectChip("每周", effectiveRepeat == BlockRepeat.WEEKLY, { repeatType = BlockRepeat.WEEKLY })
                    SelectChip("每月", effectiveRepeat == BlockRepeat.MONTHLY, { repeatType = BlockRepeat.MONTHLY })
                }
                if (effectiveRepeat == BlockRepeat.WEEKLY) {
                    Text("选择每周重复的星期（可多选）", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { index, label ->
                            val bit = 1 shl index
                            SelectChip("周$label", (repeatDaysMask and bit) != 0, { repeatDaysMask = repeatDaysMask xor bit }, modifier = Modifier.weight(1f))
                        }
                    }
                }
                if (effectiveRepeat != BlockRepeat.NONE) {
                    val originDay = epochDayOf(effectiveStart())
                    val mask = if (effectiveRepeat == BlockRepeat.WEEKLY && effectiveMask == 0) maskForWeekday(LocalDate.ofEpochDay(originDay).dayOfWeek) else effectiveMask
                    val occurrences = remember(effectiveRepeat, mask, originDay, date, startMinute) {
                        blockRepeatOccurrenceDays(effectiveRepeat, mask, originDay, 30)
                    }
                    val note = when (effectiveRepeat) {
                        BlockRepeat.WEEKDAYS -> "周一至周五，不自动包含法定调休。"
                        BlockRepeat.MONTHLY -> "每月 ${LocalDate.ofEpochDay(originDay).dayOfMonth} 日；不存在的日期默认跳过。"
                        BlockRepeat.WEEKLY -> "按所选星期重复。"
                        BlockRepeat.DAILY -> "每天同一时刻重复。"
                        else -> ""
                    }
                    Text(
                        note + " 未来 30 天将生成 ${occurrences.size} 次，接下来：" +
                            occurrences.take(3).joinToString("、") { "${formatMonthDay(it)} ${weekdayShort(it)}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = SG.Primary
                    )
                }
            }

            FormDivider()
            FormSectionLabel("提前提醒", hint = "开始和结束均默认提醒")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "关闭", 5 to "提前 5 分钟", 10 to "提前 10 分钟", 15 to "提前 15 分钟", 30 to "提前 30 分钟", 60 to "提前 1 小时").forEach { (minutes, label) ->
                    SelectChip(label, remindBefore == minutes, {
                        remindBefore = minutes
                        if (minutes > 0 && !vm.systemStatus.value.notificationsEnabled) onRequestNotificationPermission()
                    })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("开始提醒", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                    Text("到开始时刻提示「开始执行 / 稍后提醒 / 跳过」", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                Switch(
                    checked = remindStart,
                    onCheckedChange = {
                        remindStart = it
                        if (it && !vm.systemStatus.value.notificationsEnabled) onRequestNotificationPermission()
                    },
                    colors = shSwitchColors()
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("结束提醒", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                    Text("到结束时刻提示「完成 / 延长 5 分钟 / 未完成」", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                Switch(
                    checked = remindEnd,
                    onCheckedChange = {
                        remindEnd = it
                        if (it && !vm.systemStatus.value.notificationsEnabled) onRequestNotificationPermission()
                    },
                    colors = shSwitchColors()
                )
            }

            FormDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("固定时间", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                    Text("固定安排不会被其他事项自动顺延；只有在明确确认时才能调整。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                Switch(checked = fixed, onCheckedChange = { fixed = it }, colors = shSwitchColors())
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
                    existing == null -> "保存规划"
                    else -> "保存修改"
                },
                onClick = { trySave() },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showDatePicker) {
        ShiGuangDatePickerDialog(
            initialEpochDay = date,
            title = "选择规划日期",
            onDismiss = { showDatePicker = false },
            onSelect = {
                date = it
                if (repeatType == BlockRepeat.WEEKLY && repeatDaysMask == 0) repeatDaysMask = maskForWeekday(LocalDate.ofEpochDay(it).dayOfWeek)
                showDatePicker = false
            }
        )
    }
    if (showStartPicker) {
        ShiGuangTimePickerDialog(
            initialMinuteOfDay = startMinute,
            title = "选择开始时间",
            onDismiss = { showStartPicker = false },
            onSelect = { minute ->
                showStartPicker = false
                onStartPicked(minute)
            }
        )
    }
    if (showEndPicker) {
        ShiGuangTimePickerDialog(
            initialMinuteOfDay = endMinute,
            title = "选择结束时间",
            onDismiss = { showEndPicker = false },
            onSelect = { minute ->
                showEndPicker = false
                onEndPicked(minute)
            }
        )
    }

    if (pendingEarlierStart != null || pendingEarlierEnd != null) {
        val newStart = pendingEarlierStart
        val newEnd = pendingEarlierEnd
        ConfirmDialog(
            title = "结束时间早于开始时间",
            message = "按当前设置，结束时刻会早于开始时刻。是否将结束记为「次日」${formatMinuteOfDay(newEnd ?: endMinute)}？也可以返回修改。",
            confirmLabel = "记为次日",
            dismissLabel = "返回修改",
            onConfirm = {
                if (newStart != null) startMinute = newStart
                if (newEnd != null) endMinute = newEnd
                nextDay = true
                pendingEarlierStart = null
                pendingEarlierEnd = null
                timeError = null
            },
            onDismiss = {
                pendingEarlierStart = null
                pendingEarlierEnd = null
            }
        )
    }

    conflictOutcome?.let { outcome ->
        val list = outcome.conflicts.joinToString("\n") { c ->
            "• ${c.title}  ${formatMinuteOfDay(minuteOfDayOf(c.startAt))}–${formatMinuteOfDay(minuteOfDayOf(c.endAt))}" +
                if (c.fixed) "（固定安排）" else "（弹性安排）"
        }
        val movedNote = outcome.movedToStartAt?.let { "\n已尝试移到下个空档：${formatMonthDay(epochDayOf(it))} ${formatMinuteOfDay(minuteOfDayOf(it))}" } ?: ""
        AlertDialog(
            onDismissRequest = { conflictOutcome = null },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("时间安排有重叠", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column {
                    Text("与以下安排重叠：\n$list$movedNote\n\n可以将新安排移到下一个能容纳它的空档，或保留重叠并排显示。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = { submit(moveToGap = true) }, enabled = !saving) {
                    Text("移到下个空档", color = SG.Primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { submit(allowOverlap = true) }, enabled = !saving) { Text("保留重叠", color = SG.Life) }
                    TextButton(onClick = { conflictOutcome = null }) { Text("返回修改", color = SG.TextSecondary) }
                }
            }
        )
    }

    if (showTaskPicker) {
        val selectable = tasks.filter { !it.completed && !it.archived && !it.skipped }
            .sortedWith(compareBy<com.shiguang.app.data.db.TaskEntity> { it.plannedDate ?: Long.MAX_VALUE }.thenByDescending { it.priority })
        AlertDialog(
            onDismissRequest = { showTaskPicker = false },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("关联待办", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                linkedTaskId = null
                                showTaskPicker = false
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("不关联待办", style = MaterialTheme.typography.bodyLarge, color = SG.TextPrimary)
                    }
                    if (selectable.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("暂无待完成的待办", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                            items(selectable, key = { it.id }) { task ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            linkedTaskId = task.id
                                            showTaskPicker = false
                                        }
                                        .padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(task.title, style = MaterialTheme.typography.bodyLarge, color = SG.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            task.plannedDate?.let { formatMonthDay(it) } ?: "收集箱",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SG.TextSecondary
                                        )
                                    }
                                    if (linkedTaskId == task.id) {
                                        Box(Modifier.size(9.dp).clip(CircleShape).background(SG.Primary))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showTaskPicker = false }) { Text("取消", color = SG.TextSecondary) } }
        )
    }
}
