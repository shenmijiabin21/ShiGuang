package com.shiguang.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.shiguang.app.ui.theme.SG
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShiGuangDatePickerDialog(
    initialEpochDay: Long,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
    title: String = "选择日期"
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initialEpochDay * 86_400_000L)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = DatePickerDefaults.colors(containerColor = SG.Sheet),
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) {
                    val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    onSelect(day)
                }
            }) { Text("确定", color = SG.Primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = SG.TextSecondary) }
        }
    ) {
        DatePicker(
            state = state,
            showModeToggle = false,
            title = {
                Text(title, modifier = Modifier.padding(start = 24.dp, top = 16.dp), style = MaterialTheme.typography.titleMedium, color = SG.TextPrimary)
            },
            colors = DatePickerDefaults.colors(
                containerColor = SG.Sheet,
                selectedDayContainerColor = SG.Primary,
                selectedDayContentColor = Color.White,
                todayContentColor = SG.Primary,
                todayDateBorderColor = SG.Primary
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShiGuangTimePickerDialog(
    initialMinuteOfDay: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
    title: String = "选择时间"
) {
    val safe = ((initialMinuteOfDay % 1440) + 1440) % 1440
    val state = rememberTimePickerState(initialHour = safe / 60, initialMinute = safe % 60, is24Hour = true)
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = SG.Sheet, tonalElevation = 0.dp) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = SG.TextPrimary, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
                TimePicker(
                    state = state,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = Color.White.copy(alpha = 0.56f),
                        clockDialSelectedContentColor = Color.White,
                        clockDialUnselectedContentColor = SG.TextPrimary,
                        selectorColor = SG.Primary,
                        timeSelectorSelectedContainerColor = SG.Primary.copy(alpha = 0.14f),
                        timeSelectorSelectedContentColor = SG.Primary,
                        timeSelectorUnselectedContainerColor = Color.White.copy(alpha = 0.48f),
                        timeSelectorUnselectedContentColor = SG.TextPrimary,
                        periodSelectorSelectedContainerColor = SG.Primary.copy(alpha = 0.16f),
                        periodSelectorUnselectedContainerColor = Color.White.copy(alpha = 0.4f)
                    )
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("取消", color = SG.TextSecondary) }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { onSelect(state.hour * 60 + state.minute) },
                        colors = ButtonDefaults.buttonColors(containerColor = SG.Primary, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("确定") }
                }
            }
        }
    }
}
