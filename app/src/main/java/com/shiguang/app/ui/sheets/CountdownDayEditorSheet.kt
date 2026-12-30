package com.shiguang.app.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.CountdownDayDraft
import com.shiguang.app.domain.nextCountdownTarget
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.ui.ActiveSheet
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.FormDivider
import com.shiguang.app.ui.components.FormSectionLabel
import com.shiguang.app.ui.components.NumberStepper
import com.shiguang.app.ui.components.PrimaryButton
import com.shiguang.app.ui.components.SelectChip
import com.shiguang.app.ui.components.ShiGuangDatePickerDialog
import com.shiguang.app.ui.components.ShiGuangTimePickerDialog
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.components.shFieldColors
import com.shiguang.app.ui.theme.SG

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CountdownDayEditorSheet(
    vm: MainViewModel,
    sheet: ActiveSheet.CountdownDayEditor,
    onClose: () -> Unit
) {
    val days by vm.countdownDays.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val existing = sheet.dayId?.let { id -> days.firstOrNull { it.id == id } }
    val today = todayEpochDay(now)
    var title by remember(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var targetDate by remember(existing?.id) { mutableStateOf(existing?.targetDate ?: (today + 30)) }
    var yearly by remember(existing?.id) { mutableStateOf(existing?.yearlyRepeat ?: false) }
    var beforeDays by remember(existing?.id) { mutableIntStateOf(existing?.remindDaysBefore ?: 0) }
    var reminderMinute by remember(existing?.id) { mutableIntStateOf(existing?.reminderMinute ?: settings.defaultReminderMinute) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val initialSnapshot = remember(existing?.id) {
        "${existing?.title ?: ""}|${existing?.targetDate ?: (today + 30)}|${existing?.yearlyRepeat ?: false}|${existing?.remindDaysBefore ?: 0}|${existing?.reminderMinute ?: settings.defaultReminderMinute}"
    }
    val dirty = "$title|$targetDate|$yearly|$beforeDays|$reminderMinute" != initialSnapshot

    DiscardableSheet(onClose = onClose, dirty = dirty) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (existing == null) "新建倒数日" else "编辑倒数日", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                    Text("按本地自然日计算，目标当天显示「就是今天」", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; if (it.isNotBlank()) error = null },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("例如：考试、纪念日、旅行出发", style = MaterialTheme.typography.titleMedium) },
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = SG.TextPrimary),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = shFieldColors()
                )
                FormSectionLabel("目标日期")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton(
                        text = "${targetDate.let { com.shiguang.app.domain.formatMonthDay(it) }} ${targetDate.let { com.shiguang.app.domain.weekdayShort(it) }}",
                        onClick = { showDatePicker = true },
                        icon = Icons.Rounded.CalendarMonth,
                        modifier = Modifier.weight(1f)
                    )
                    SoftButton(
                        text = com.shiguang.app.domain.formatMinuteOfDay(reminderMinute),
                        onClick = { showTimePicker = true },
                        icon = Icons.Rounded.Schedule,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("每年重复", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                        Text("到期后自动进入下一周期，例如生日或周年纪念日", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    }
                    Switch(
                        checked = yearly,
                        onCheckedChange = { yearly = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = SG.Primary,
                            checkedBorderColor = SG.Primary,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = SG.TextTertiary.copy(alpha = 0.28f),
                            uncheckedBorderColor = SG.TextTertiary.copy(alpha = 0.45f)
                        )
                    )
                }
                FormDivider()
                FormSectionLabel("提前提醒", hint = "在目标日前 ${beforeDays} 天的 ${com.shiguang.app.domain.formatMinuteOfDay(reminderMinute)} 提醒")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "当天提醒", 1 to "提前 1 天", 3 to "提前 3 天", 7 to "提前 7 天", 15 to "提前 15 天", 30 to "提前 30 天").forEach { (d, label) ->
                        SelectChip(label, beforeDays == d, { beforeDays = d })
                    }
                }
                NumberStepper(
                    value = beforeDays.coerceIn(0, 365),
                    onChange = { beforeDays = it },
                    range = 0..365,
                    label = { if (it == 0) "目标当天提醒" else "提前 $it 天提醒" },
                    valueDescription = "提前天数",
                    modifier = Modifier.fillMaxWidth()
                )
                val displayTarget = nextCountdownTarget(targetDate, yearly, today)
                val daysLeft = displayTarget - today
                val previewText = when {
                    yearly && daysLeft == 0L -> "就是今天 · 每年重复，下一次 ${com.shiguang.app.domain.formatMonthDay(nextCountdownTarget(targetDate, true, today + 1))}"
                    daysLeft == 0L -> "就是今天"
                    daysLeft > 0L -> "还有 $daysLeft 天"
                    else -> "目标日已经过去 ${-daysLeft} 天，可按需归档"
                }
                Text(
                    "预览：$previewText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (daysLeft < 0) SG.Red else SG.Primary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "提醒时间如果已经过去则不会补发；每年重复会在下一个周期重新安排。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SG.TextSecondary
                )
                if (error != null) Text(error!!, color = SG.Red, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(2.dp))
                PrimaryButton(
                    text = if (saving) "保存中…" else if (existing == null) "保存倒数日" else "保存修改",
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (title.trim().isEmpty()) {
                            error = "名称不能为空"
                        } else if (!saving) {
                            saving = true
                            vm.saveCountdownDay(
                                CountdownDayDraft(existing?.id, title.trim(), targetDate, yearly, beforeDays.coerceIn(0, 365), reminderMinute)
                            ) { result ->
                                saving = false
                                if (result.ok) {
                                    vm.dismissSheet()
                                } else {
                                    error = result.error ?: "保存失败，请重试"
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    if (showDatePicker) {
        ShiGuangDatePickerDialog(
            initialEpochDay = targetDate,
            title = "选择目标日期",
            onDismiss = { showDatePicker = false },
            onSelect = {
                targetDate = it
                showDatePicker = false
            }
        )
    }
    if (showTimePicker) {
        ShiGuangTimePickerDialog(
            initialMinuteOfDay = reminderMinute,
            title = "选择提醒时刻",
            onDismiss = { showTimePicker = false },
            onSelect = {
                reminderMinute = it
                showTimePicker = false
            }
        )
    }
}
