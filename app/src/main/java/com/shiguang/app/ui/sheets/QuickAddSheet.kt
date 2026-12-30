package com.shiguang.app.ui.sheets

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.SubtaskDraft
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.formatDurationHuman
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.ui.ActiveSheet
import com.shiguang.app.ui.AddMode
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.PrimaryButton
import com.shiguang.app.ui.components.SelectChip
import com.shiguang.app.ui.components.shFieldColors
import com.shiguang.app.ui.theme.SG

@Composable
fun QuickAddSheet(
    vm: MainViewModel,
    sheet: ActiveSheet.QuickAdd,
    onClose: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    var mode by remember { mutableStateOf(sheet.initialMode) }
    var dirty by remember { mutableStateOf(false) }
    val now by vm.now.collectAsStateWithLifecycle()
    DiscardableSheet(onClose = onClose, dirty = dirty) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text("添加", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    when (mode) {
                        AddMode.TODO -> "先记下来，提醒和时间都可以稍后再细化"
                        AddMode.PLAN -> "专门留出一段时间，到点提醒开始与结束"
                        AddMode.TIMER -> "独立倒计时，不会自动完成任何待办"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = SG.TextSecondary
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SelectChip("待办", mode == AddMode.TODO, {
                        if (mode != AddMode.TODO) { mode = AddMode.TODO; dirty = false }
                    }, modifier = Modifier.weight(1f))
                    SelectChip("时间规划", mode == AddMode.PLAN, {
                        if (mode != AddMode.PLAN) { mode = AddMode.PLAN; dirty = false }
                    }, modifier = Modifier.weight(1f))
                    SelectChip("倒计时", mode == AddMode.TIMER, {
                        if (mode != AddMode.TIMER) { mode = AddMode.TIMER; dirty = false }
                    }, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }
            when (mode) {
                AddMode.TODO -> TaskFormContent(
                    vm = vm,
                    existing = null,
                    initialDate = sheet.initialDate ?: todayEpochDay(now),
                    focusReminder = false,
                    showHeader = false,
                    onSaved = { vm.dismissSheet() },
                    onDirtyChange = { dirty = it },
                    onRequestNotificationPermission = onRequestNotificationPermission
                )
                AddMode.PLAN -> PlanFormContent(
                    vm = vm,
                    existing = null,
                    initialStartAt = sheet.initialStartAt,
                    initialEndAt = sheet.initialEndAt,
                    focusReminders = false,
                    showHeader = false,
                    onSaved = { vm.dismissSheet() },
                    onDirtyChange = { dirty = it },
                    onRequestNotificationPermission = onRequestNotificationPermission
                )
                AddMode.TIMER -> QuickTimerForm(
                    vm = vm,
                    initialTitle = sheet.initialTimerTitle,
                    linkedTaskId = sheet.linkedTaskId,
                    onDirtyChange = { dirty = it }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickTimerForm(
    vm: MainViewModel,
    initialTitle: String?,
    linkedTaskId: String?,
    onDirtyChange: ((Boolean) -> Unit)? = null
) {
    val sessions by vm.timerSessions.collectAsStateWithLifecycle()
    val last = remember {
        if (initialTitle == null) null
        else sessions.filter { it.mode == TimerMode.COUNTDOWN && it.title == initialTitle }.maxByOrNull { it.createdAt }
    }
    val initialSeconds = remember { last?.durationMs?.let { (it / 1000L).coerceAtLeast(1) } ?: (10 * 60L) }
    var title by remember { mutableStateOf(initialTitle ?: "倒计时") }
    var hours by remember { mutableStateOf((initialSeconds / 3600).toString()) }
    var minutes by remember { mutableStateOf(((initialSeconds % 3600) / 60).toString()) }
    var seconds by remember { mutableStateOf((initialSeconds % 60).toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    var starting by remember { mutableStateOf(false) }
    val totalSeconds = (hours.toLongOrNull() ?: 0L) * 3600 + (minutes.toLongOrNull() ?: 0L) * 60 + (seconds.toLongOrNull() ?: 0L)
    val initialSnapshot = remember { "$initialTitle|$initialSeconds" }
    val dirty = "$title|$hours|$minutes|$seconds" != initialSnapshot
    LaunchedEffect(dirty) { onDirtyChange?.invoke(dirty) }

    fun setPreset(min: Int) {
        hours = (min / 60).toString()
        minutes = (min % 60).toString()
        seconds = "0"
        error = null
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
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("给这次计时起个名字", style = MaterialTheme.typography.titleMedium) },
                textStyle = MaterialTheme.typography.titleMedium.copy(color = SG.TextPrimary),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = shFieldColors()
            )
            Text("常用时长", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30, 60).forEach { min ->
                    SelectChip("$min 分钟", totalSeconds == min * 60L, { setPreset(min) })
                }
            }
            Text("自定义时长", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                DurationField("时", hours, { if (it.length <= 2 && it.all(Char::isDigit)) hours = it.ifEmpty { "0" } }, Modifier.weight(1f))
                DurationField("分", minutes, { if (it.length <= 2 && it.all(Char::isDigit)) minutes = it.ifEmpty { "0" } }, Modifier.weight(1f))
                DurationField("秒", seconds, { if (it.length <= 2 && it.all(Char::isDigit)) seconds = it.ifEmpty { "0" } }, Modifier.weight(1f))
            }
            Text(
                "时长 ${formatDurationHuman(totalSeconds * 1000L)} · 时长必须大于零",
                style = MaterialTheme.typography.bodySmall,
                color = if (totalSeconds > 0) SG.Primary else SG.Red
            )
            Text(
                "普通计时支持同时运行多个实例。暂停会冻结余量，继续会重新排期；停止或归零都不会自动勾选任何待办。",
                style = MaterialTheme.typography.bodySmall,
                color = SG.TextSecondary
            )
            if (error != null) Text(error!!, color = SG.Red, style = MaterialTheme.typography.bodyMedium)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(SG.Sheet.copy(alpha = 0.97f))
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            PrimaryButton(
                text = if (starting) "正在开始…" else "开始倒计时",
                enabled = !starting,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (starting) return@PrimaryButton
                    if (totalSeconds <= 0) {
                        error = "时长必须大于零"
                    } else if (totalSeconds > 99 * 3600L + 59 * 60L + 59L) {
                        error = "单次计时最长支持 99 小时 59 分 59 秒"
                    } else {
                        starting = true
                        error = null
                        vm.startCountdown(title.trim().ifBlank { "倒计时" }, totalSeconds, linkedTaskId) { result ->
                            starting = false
                            if (!result.ok) error = result.error ?: "无法开始倒计时"
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun DurationField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label, color = SG.TextSecondary) },
        textStyle = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = SG.TextPrimary,
            textAlign = TextAlign.Center
        ),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(16.dp),
        colors = shFieldColors()
    )
}
