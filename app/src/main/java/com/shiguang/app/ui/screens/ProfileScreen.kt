package com.shiguang.app.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TemplateEntity
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.formatDateTimeSeconds
import com.shiguang.app.domain.formatDurationHuman
import com.shiguang.app.domain.formatFriendlyDateTime
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMinuteOfDay
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.reminderKindLabel
import com.shiguang.app.domain.repeatTypeLabel
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.ui.AddMode
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.CircleIconButton
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.EmptyState
import com.shiguang.app.ui.components.FormDivider
import com.shiguang.app.ui.components.FormSectionLabel
import com.shiguang.app.ui.components.GlassCard
import com.shiguang.app.ui.components.GlassRowCard
import com.shiguang.app.ui.components.PillTag
import com.shiguang.app.ui.components.PrimaryButton
import com.shiguang.app.ui.components.ScreenHeader
import com.shiguang.app.ui.components.SelectChip
import com.shiguang.app.ui.components.ShiGuangTimePickerDialog
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.components.categoryColor
import com.shiguang.app.ui.components.categoryIcon
import com.shiguang.app.ui.components.shFieldColors
import com.shiguang.app.ui.sheets.shSwitchColors
import com.shiguang.app.ui.theme.SG
import java.util.Locale

@Composable
fun ProfileScreen(vm: MainViewModel) {
    val requestPage by vm.profileRequestPage.collectAsStateWithLifecycle()
    var subPage by rememberSaveable { mutableStateOf("MAIN") }
    LaunchedEffect(requestPage) {
        if (requestPage != null) {
            subPage = requestPage!!
            vm.profileRequestPage.value = null
        }
    }
    BackHandler(enabled = subPage != "MAIN") {
        subPage = "MAIN"
    }
    when (subPage) {
        "SELF_CHECK" -> SelfCheckPage(vm, onBack = { subPage = "MAIN" })
        "CATEGORIES" -> CategoriesPage(vm, onBack = { subPage = "MAIN" })
        "TEMPLATES" -> TemplatesPage(vm, onBack = { subPage = "MAIN" })
        "LOGS" -> LogsPage(vm, onBack = { subPage = "MAIN" })
        else -> ProfileMain(vm, onOpen = { subPage = it })
    }
}

@Composable
private fun ProfileMain(vm: MainViewModel, onOpen: (String) -> Unit) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val system by vm.systemStatus.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    var showDefaultTimePicker by remember { mutableStateOf(false) }
    var showSnoozeDialog by remember { mutableStateOf(false) }
    var showChannelDialog by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text("我的", style = MaterialTheme.typography.titleLarge, color = SG.TextPrimary)
            Text("离线优先 · 所有数据只保存在本机", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
        }

        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(SG.Primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("拾光 ShiGuang", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                    Text("把今天过好，把时间留给重要的事。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillTag("V1.0.0", SG.Primary)
                        PillTag("无网络权限", SG.Study)
                        PillTag("本地存储", SG.Meeting)
                    }
                }
            }
        }

        FormSectionLabel("提醒与通知")
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            SettingRow(
                icon = Icons.Rounded.NotificationsNone,
                title = "提醒自检",
                subtitle = if (system.checked && system.notificationsEnabled && system.exactAlarmAllowed) "通知与精确闹钟均可用" else "有权限未开启或需要手动核对的项",
                subtitleColor = if (system.checked && (!system.notificationsEnabled || !system.exactAlarmAllowed)) SG.Red else SG.TextSecondary,
                onClick = { onOpen("SELF_CHECK") }
            )
            FormDivider()
            SettingRow(
                icon = Icons.Rounded.Schedule,
                title = "默认提醒时间",
                subtitle = "为待办添加提醒时的初始时刻",
                value = formatMinuteOfDay(settings.defaultReminderMinute),
                onClick = { showDefaultTimePicker = true }
            )
            FormDivider()
            SettingRow(
                icon = Icons.Rounded.Refresh,
                title = "稍后时长",
                subtitle = "通知「稍后」与右滑「延后」使用的分钟数",
                value = "${settings.snoozeMinutes} 分钟",
                onClick = { showSnoozeDialog = true }
            )
            FormDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingIcon(Icons.Rounded.Lock)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("锁屏隐私", style = MaterialTheme.typography.bodyLarge, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
                    Text("开启后锁屏只显示「有一项提醒」，解锁后才显示详情", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                Switch(
                    checked = settings.lockScreenPrivate,
                    onCheckedChange = { vm.setLockScreenPrivate(it) },
                    colors = shSwitchColors()
                )
            }
            FormDivider()
            SettingRow(
                icon = Icons.Rounded.Settings,
                title = "通知渠道设置",
                subtitle = "普通待办 · 重要日程 · 计时结束 · 计时中",
                onClick = { showChannelDialog = true }
            )
        }

        FormSectionLabel("内容与数据")
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            SettingRow(
                icon = Icons.Rounded.Label,
                title = "分类管理",
                subtitle = "工作、学习、生活、会议与自定义分类",
                value = "${categories.size} 个",
                onClick = { onOpen("CATEGORIES") }
            )
            FormDivider()
            SettingRow(
                icon = Icons.Rounded.Archive,
                title = "规划模板",
                subtitle = "保存一天为模板，按需应用到其他日期",
                value = "${templates.size} 个",
                onClick = { onOpen("TEMPLATES") }
            )
            FormDivider()
            SettingRow(
                icon = Icons.Rounded.Event,
                title = "本地记录",
                subtitle = "计划时间、实际回调、通知请求结果与操作结果",
                onClick = { onOpen("LOGS") }
            )
            FormDivider()
            SettingRow(
                icon = Icons.Rounded.Info,
                title = "关于与隐私",
                subtitle = "版本信息、数据存储与 V1 功能边界",
                onClick = { showAbout = true }
            )
        }
        nextUpcomingReminder(reminders, now)?.let { rem ->
            Text(
                "下一次计划：${formatFriendlyDateTime(rem.triggerAt, todayEpochDay(now))} · ${reminderKindLabel(rem.kind)}",
                style = MaterialTheme.typography.bodySmall,
                color = SG.TextSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    if (showDefaultTimePicker) {
        ShiGuangTimePickerDialog(
            initialMinuteOfDay = settings.defaultReminderMinute,
            title = "默认提醒时间",
            onDismiss = { showDefaultTimePicker = false },
            onSelect = {
                vm.updateDefaultReminderMinute(it)
                showDefaultTimePicker = false
                vm.showNotice("默认提醒时间已设为 ${formatMinuteOfDay(it)}")
            }
        )
    }

    if (showSnoozeDialog) {
        AlertDialog(
            onDismissRequest = { showSnoozeDialog = false },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("稍后时长", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("影响通知栏「稍后 N 分钟」文案与右滑延后。只修改下次提醒，不改截止时间。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30, 60).forEach { min ->
                            SelectChip("$min 分钟", settings.snoozeMinutes == min, {
                                vm.updateSnoozeMinutes(min)
                                showSnoozeDialog = false
                            })
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSnoozeDialog = false }) { Text("取消", color = SG.TextSecondary) } }
        )
    }

    if (showChannelDialog) {
        AlertDialog(
            onDismissRequest = { showChannelDialog = false },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("通知渠道", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    system.channels.forEach { ch ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.42f))
                                .clickable {
                                    vm.openChannelSettings(ch.id)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(ch.title, style = MaterialTheme.typography.bodyMedium, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
                                Text("${ch.description} · ${ch.importanceLabel}" + if (!ch.enabled) " · 已关闭" else "", style = MaterialTheme.typography.bodySmall, color = if (ch.enabled) SG.TextSecondary else SG.Red)
                            }
                            Text("设置", color = SG.Primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text("渠道重要性、铃声、振动、锁屏与横幅由系统最终控制。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.openNotificationSettings() }) { Text("系统通知设置", color = SG.Primary, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { showChannelDialog = false }) { Text("关闭", color = SG.TextSecondary) } }
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("关于拾光", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("拾光 ShiGuang V1.0.0", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                    Text("个人自用的离线待办与时间规划应用。数据保存在本机 Room 数据库与 DataStore，未申请网络权限，无需注册或登录。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
                    Text("提醒通过系统通知栏、锁屏通知与通知快捷操作完成，不使用应用内弹窗冒充系统提醒。实际展示受通知授权、渠道设置与系统策略控制。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
                    Text("V1 不包含灵动岛提示、桌面小组件与可配置首页组件；这些 V2 能力不影响系统提醒。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
                }
            },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("知道了", color = SG.Primary) } }
        )
    }
}

private fun nextUpcomingReminder(reminders: List<ReminderEntity>, now: Long): ReminderEntity? =
    reminders.filter {
        it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED) && it.triggerAt > now
    }.minByOrNull { it.triggerAt }

@Composable
private fun SettingIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(SG.Primary.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(19.dp)) }
}

@Composable
private fun SettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    value: String? = null,
    subtitleColor: Color = SG.TextSecondary
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor)
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, color = SG.Primary, fontWeight = FontWeight.SemiBold)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = SG.TextTertiary, modifier = Modifier.padding(start = 2.dp).size(20.dp))
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    subtitle: String,
    ok: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background((if (ok) SG.Study else SG.Red).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (ok) SG.Study else SG.Red,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = if (ok) SG.TextSecondary else if (title.contains("通知") || title.contains("精确")) SG.Red else SG.TextSecondary)
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(actionLabel, color = SG.Primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SelfCheckPage(vm: MainViewModel, onBack: () -> Unit) {
    val system by vm.systemStatus.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val next = nextUpcomingReminder(reminders, now)
    val today = todayEpochDay(now)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(title = "提醒自检", subtitle = "区分可检测项与需手动核对的厂商开关", onBack = onBack)

        FormSectionLabel("可检测", hint = "来自系统公开接口")
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            ChecklistRow(
                title = "系统通知总开关",
                subtitle = if (system.notificationsEnabled) "已开启，系统允许拾光发送通知" else "未开启：日程仍会保存，但不会展示通知",
                ok = system.notificationsEnabled,
                actionLabel = if (system.notificationsEnabled) null else "去开启",
                onAction = if (system.notificationsEnabled) null else ({ vm.openNotificationSettings() })
            )
            FormDivider()
            system.channels.forEach { ch ->
                ChecklistRow(
                    title = "渠道 · ${ch.title}",
                    subtitle = "${ch.description} · ${ch.importanceLabel}" + if (!ch.enabled) " · 已关闭" else "",
                    ok = ch.enabled && system.notificationsEnabled,
                    actionLabel = "设置",
                    onAction = { vm.openChannelSettings(ch.id) }
                )
            }
            FormDivider()
            ChecklistRow(
                title = "精确闹钟（Android 12+）",
                subtitle = if (system.exactAlarmAllowed) "已允许，准点事件使用精确闹钟" else "未允许：降级为非精确提醒，可能延迟",
                ok = system.exactAlarmAllowed,
                actionLabel = if (system.exactAlarmAllowed) null else "去开启",
                onAction = if (system.exactAlarmAllowed) null else ({ vm.openExactAlarmSettings() })
            )
            FormDivider()
            val nextTitle = next?.let { rem ->
                when (rem.kind) {
                    ReminderKind.TASK, ReminderKind.TASK_FOLLOWUP -> tasks.firstOrNull { it.id == rem.entityId }?.title
                    ReminderKind.BLOCK_PRE, ReminderKind.BLOCK_START, ReminderKind.BLOCK_END -> blocks.firstOrNull { it.id == rem.entityId }?.title
                    else -> null
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Icon(Icons.Rounded.Event, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("下一次计划", style = MaterialTheme.typography.bodyMedium, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
                    if (next == null) {
                        Text("暂无未来提醒", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    } else {
                        Text(
                            "${formatFriendlyDateTime(next.triggerAt, today)} · ${reminderKindLabel(next.kind)}" + (nextTitle?.let { "「$it」" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = SG.TextSecondary
                        )
                        if (!system.notificationsEnabled) {
                            Text("提醒已登记，但系统通知关闭，展示会被系统拦截", style = MaterialTheme.typography.bodySmall, color = SG.Red)
                        }
                    }
                }
            }
        }

        FormSectionLabel("需手动确认", hint = "系统无法可靠读取，以下为核对指引")
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
            Text("小米 / HyperOS 等系统可能限制后台提醒。以下开关无法可靠读取，请按指引手动检查：", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
            Spacer(Modifier.height(4.dp))
            ManualGuideRow("自启动", "设置 → 应用设置 → 授权管理 → 自启动，允许拾光自启动", "打开", { vm.openMiuiAutoStart() })
            FormDivider()
            ManualGuideRow("锁屏展示", "设置 → 通知管理 → 锁屏通知，选择显示通知内容（或按隐私偏好关闭）", "通知设置", { vm.openNotificationSettings() })
            FormDivider()
            ManualGuideRow("悬浮通知", "设置 → 通知管理 → 悬浮通知，允许「重要日程」「计时结束」", "通知设置", { vm.openNotificationSettings() })
            FormDivider()
            ManualGuideRow("省电策略", "设置 → 应用设置 → 省电策略，选择「无限制」，减少后台闹钟被清理", "省电设置", { vm.openBatterySettings() })
        }

        FormSectionLabel("测试与修复")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PrimaryButton("立即测试", { vm.sendImmediateTest() }, modifier = Modifier.weight(1f), icon = Icons.Rounded.PlayArrow)
            SoftButton("1 分钟后锁屏测试", { vm.scheduleOneMinuteTest() }, modifier = Modifier.weight(1.3f), icon = Icons.Rounded.Schedule)
        }
        SoftButton("重建提醒", { vm.rebuildRemindersManually() }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Refresh)
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
            Text(
                "系统接受通知请求不代表用户已读。强行停止、关机、勿扰或厂商省电策略下无法承诺准时可见；再次打开后应用会提示错过事项并恢复未来计划。",
                style = MaterialTheme.typography.bodySmall,
                color = SG.TextSecondary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "当前设备：${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）",
                style = MaterialTheme.typography.bodySmall,
                color = SG.TextTertiary
            )
        }
    }
}

@Composable
private fun ManualGuideRow(title: String, guide: String, actionLabel: String, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
            Text(guide, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
        }
        TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text(actionLabel, color = SG.Primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditDialog(
    initial: CategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, Long, String, (Boolean) -> Unit) -> Unit
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var colorHex by remember(initial?.id) { mutableStateOf(initial?.colorHex ?: 0xFF3478FF) }
    var iconKey by remember(initial?.id) { mutableStateOf(initial?.iconKey ?: "label") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SG.Sheet,
        shape = RoundedCornerShape(26.dp),
        title = { Text(if (initial == null) "新增分类" else "编辑分类", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("分类名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = shFieldColors()
                )
                Text("颜色", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.shiguang.app.ui.components.CategoryColorChoices.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(com.shiguang.app.ui.components.colorFromHex(hex))
                                .border(if (colorHex == hex) 3.dp else 0.dp, Color.White, CircleShape)
                                .clickable { colorHex = hex }
                        )
                    }
                }
                Text("图标", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.shiguang.app.ui.components.CategoryIconChoices.forEach { (key, label) ->
                        SelectChip(
                            text = label,
                            selected = iconKey == key,
                            onClick = { iconKey = key },
                            icon = categoryIcon(key),
                            selectedColor = com.shiguang.app.ui.components.colorFromHex(colorHex)
                        )
                    }
                }
                if (error != null) Text(error!!, color = SG.Red, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    if (name.trim().isEmpty()) {
                        error = "分类名称不能为空"
                    } else {
                        saving = true
                        onSave(name, colorHex, iconKey) { ok ->
                            saving = false
                            if (ok) onDismiss() else error = "保存失败，请重试"
                        }
                    }
                }
            ) { Text(if (saving) "保存中…" else "保存", color = SG.Primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = SG.TextSecondary) } }
    )
}

@Composable
private fun CategoriesPage(vm: MainViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    var dialogOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<CategoryEntity?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ScreenHeader(
            title = "分类管理",
            subtitle = "删除分类时，相关待办会移入未分类",
            onBack = onBack,
            actions = {
                CircleIconButton(Icons.Rounded.Add, "新增分类", {
                    editing = null
                    dialogOpen = true
                })
            }
        )
        Spacer(Modifier.height(2.dp))
        categories.forEach { cat ->
            val count = tasks.count { it.categoryId == cat.id && !it.archived }
            GlassRowCard(modifier = Modifier.fillMaxWidth(), onClick = {
                editing = cat
                dialogOpen = true
            }, padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(categoryColor(cat).copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) { Icon(categoryIcon(cat.iconKey), contentDescription = null, tint = categoryColor(cat), modifier = Modifier.size(21.dp)) }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(cat.name, style = MaterialTheme.typography.bodyLarge, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
                        if (cat.builtIn) PillTag("默认", SG.TextSecondary)
                    }
                    Text("$count 项待办使用中", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                }
                IconButton(onClick = {
                    editing = cat
                    dialogOpen = true
                }, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.Edit, contentDescription = "编辑 ${cat.name}", tint = SG.TextSecondary, modifier = Modifier.size(19.dp)) }
                IconButton(onClick = { pendingDelete = cat }, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除 ${cat.name}", tint = SG.Red, modifier = Modifier.size(19.dp)) }
            }
        }
        val uncategorized = tasks.count { it.categoryId == null && !it.archived }
        Text("未分类：$uncategorized 项待办。删除分类只迁移归属，不会删除待办本身。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        PrimaryButton("新增分类", {
            editing = null
            dialogOpen = true
        }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
    }
    if (dialogOpen) {
        CategoryEditDialog(
            initial = editing,
            onDismiss = { dialogOpen = false; editing = null },
            onSave = { name, color, icon, callback ->
                vm.saveCategory(editing?.id, name, color, icon, callback)
            }
        )
    }
    pendingDelete?.let { cat ->
        val count = tasks.count { it.categoryId == cat.id && !it.archived }
        ConfirmDialog(
            title = "删除分类「${cat.name}」？",
            message = if (count > 0) "删除后，$count 项待办会迁移到未分类，待办本身、日期和提醒都保留。" else "当前没有待办使用这个分类。删除后无法恢复分类设置。",
            confirmLabel = "删除分类",
            danger = true,
            onConfirm = {
                vm.deleteCategory(cat.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun TemplatesPage(vm: MainViewModel, onBack: () -> Unit) {
    val templates by vm.templates.collectAsStateWithLifecycle()
    val items by vm.templateItems.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<TemplateEntity?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ScreenHeader(title = "规划模板", subtitle = "复制为独立实例，修改模板不会回写历史", onBack = onBack)
        Text("在「时间规划」右上角更多菜单中，可以把当天保存为模板，也可以复制昨天或应用工作日/周末模板。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, modifier = Modifier.padding(horizontal = 4.dp))
        if (templates.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Archive,
                title = "还没有规划模板",
                message = "到「规划」页安排一天的时间块，再从右上角菜单保存为模板。",
                actionLabel = "去规划页",
                onAction = { vm.selectedTab.value = com.shiguang.app.reminder.ReminderContract.TAB_PLAN }
            )
        }
        templates.forEach { tpl ->
            val tplItems = items.filter { it.templateId == tpl.id }.sortedBy { it.startMinute }
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(tpl.name, style = MaterialTheme.typography.titleMedium, color = SG.TextPrimary)
                            PillTag(when (tpl.kind) { "WORKDAY" -> "工作日"; "WEEKEND" -> "周末"; else -> "自定义" }, when (tpl.kind) { "WORKDAY" -> SG.Primary; "WEEKEND" -> SG.Life; else -> SG.Meeting })
                        }
                        Text("${tplItems.size} 个时间块", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    }
                    IconButton(onClick = { pendingDelete = tpl }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除模板 ${tpl.name}", tint = SG.Red, modifier = Modifier.size(20.dp))
                    }
                }
                if (tplItems.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        tplItems.take(5).forEach { it ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${formatMinuteOfDay(it.startMinute)}–${formatMinuteOfDay(it.startMinute + it.durationMinutes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SG.Primary,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(106.dp)
                                )
                                Text(it.title, style = MaterialTheme.typography.bodySmall, color = SG.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (it.fixed) Text("固定", style = MaterialTheme.typography.labelSmall, color = SG.Meeting)
                            }
                        }
                        if (tplItems.size > 5) Text("…以及另外 ${tplItems.size - 5} 个时间块", style = MaterialTheme.typography.bodySmall, color = SG.TextTertiary)
                    }
                }
            }
        }
    }
    pendingDelete?.let { tpl ->
        ConfirmDialog(
            title = "删除模板「${tpl.name}」？",
            message = "只删除模板本身，已经应用到日期的时间块不受影响，也不会回写历史。",
            confirmLabel = "删除模板",
            danger = true,
            onConfirm = {
                vm.deleteTemplate(tpl.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

private fun reminderActionLabel(action: String): String = when (action) {
    "SCHEDULE" -> "登记提醒"
    "FIRE" -> "实际回调"
    "NOTIFY" -> "通知请求"
    "CANCEL" -> "撤销提醒"
    "ACTION" -> "通知操作"
    "IGNORE" -> "忽略回调"
    "SNOOZE_TASK" -> "稍后提醒"
    "TEST_IMMEDIATE" -> "立即测试"
    "MISSED_SUMMARY" -> "错过汇总"
    else -> action
}

private fun reminderResultLabel(result: String): String = when (result) {
    "exact" -> "已精确登记"
    "inexact_exact_not_granted" -> "非精确（未授权）"
    "exact_denied_fallback_inexact" -> "降级为非精确"
    "callback_received" -> "收到系统回调"
    "posted" -> "系统已接受展示"
    "notifications_disabled" -> "系统通知关闭"
    "channel_disabled" -> "渠道已关闭"
    "post_denied" -> "系统拒绝展示"
    "missed_aggregated" -> "错过，已汇总"
    "task_completed" -> "已完成待办"
    "task_snoozed" -> "已稍后"
    "block_started" -> "已开始执行"
    "block_skipped" -> "已跳过"
    "block_finished" -> "已完成规划"
    "block_unfinished" -> "标记未完成"
    "block_extended" -> "已延长"
    "open_adjust" -> "需打开调整页"
    "pre_muted" -> "本次已静音"
    "timer_replayed" -> "已再来一次"
    "timer_closed" -> "已关闭"
    "pomodoro_next" -> "进入下一阶段"
    "start_snoozed" -> "开始提醒已稍后"
    "already_done" -> "已完成，忽略"
    "dismissed" -> "已关闭展示"
    "completed" -> "已完成"
    "snoozed" -> "已稍后"
    "extended" -> "已延长"
    "replayed" -> "已新建一次"
    "user_swipe" -> "用户延后"
    else -> result
}

private fun executionEventLabel(event: String): String = when (event) {
    "COMPLETE" -> "完成待办"
    "UNDO_COMPLETE" -> "撤销完成"
    "RESTORE_COMPLETED" -> "恢复已完成"
    "SKIP_OCCURRENCE" -> "跳过本次"
    "ARCHIVE" -> "归档"
    "RESTORE_ARCHIVE" -> "恢复归档"
    "CANCEL_SCHEDULE" -> "取消安排"
    "DELETE" -> "删除"
    "BATCH_RESCHEDULE" -> "批量改期"
    "FOLLOW_UP_SCHEDULED" -> "安排追提醒"
    "START" -> "开始执行"
    "START_POMODORO" -> "开始番茄钟"
    "PAUSE" -> "暂停"
    "RESUME" -> "继续"
    "RESUME_FIXED" -> "恢复（固定）"
    "RESUME_FLEXIBLE" -> "恢复（按余量）"
    "EXTEND" -> "延长"
    "FINISH" -> "结束"
    "SKIP" -> "跳过/未完成"
    "SHIFT_FLEXIBLE" -> "弹性顺延"
    "END_AWAITING_CONFIRM" -> "到点待确认"
    "POMODORO_NEXT" -> "进入下一阶段"
    "POMODORO_PHASE_END" -> "番茄阶段结束"
    "RESET" -> "重置"
    "STOP" -> "停止"
    "COPY_YESTERDAY" -> "复制昨天"
    "APPLY_TEMPLATE" -> "应用模板"
    "SAVE_DAY_TEMPLATE" -> "保存当天为模板"
    "DELETE_TEMPLATE" -> "删除模板"
    "REBUILD_REMINDERS" -> "提醒对账"
    "CREATE" -> "创建倒数日"
    "EDIT" -> "编辑"
    "DELETE_CATEGORY" -> "删除分类"
    "CANCELED_BY_TASK" -> "随待办取消"
    "DETACHED_BY_TASK" -> "保留为独立安排"
    "NOTIFICATION_TOGGLE" -> "通知暂停/继续"
    "REMOVE_GENERATED" -> "撤销时移除下一次"
    else -> event
}

@Composable
private fun LogsPage(vm: MainViewModel, onBack: () -> Unit) {
    val reminderLogs by vm.reminderLogs.collectAsStateWithLifecycle()
    val executionLogs by vm.executionLogs.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf("REMINDER") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ScreenHeader(title = "本地记录", subtitle = "最近 200 条，仅保存在本机", onBack = onBack)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SelectChip("提醒记录 ${reminderLogs.size}", tab == "REMINDER", { tab = "REMINDER" }, modifier = Modifier.weight(1f))
            SelectChip("执行记录 ${executionLogs.size}", tab == "EXECUTION", { tab = "EXECUTION" }, modifier = Modifier.weight(1f))
        }
        if (tab == "REMINDER") {
            if (reminderLogs.isEmpty()) {
                EmptyState(icon = Icons.Rounded.NotificationsNone, title = "暂无提醒记录", message = "保存带提醒的待办或规划后，这里会记录计划、回调、通知请求与操作结果。")
            }
            reminderLogs.forEach { log ->
                val bad = log.result.contains("disabled") || log.result.contains("denied") || log.result.contains("failed") || log.result.contains("denied")
                val good = log.result == "posted" || log.result == "callback_received" || log.result.startsWith("exact") || log.result.contains("completed") || log.result == "timer_replayed"
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.padding(top = 5.dp).size(8.dp).clip(CircleShape)
                                .background(if (bad) SG.Red else if (good) SG.Study else SG.Primary)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${reminderActionLabel(log.action)} · ${reminderKindLabel(log.kind)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SG.TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                PillTag(reminderResultLabel(log.result), if (bad) SG.Red else if (good) SG.Study else SG.Primary)
                            }
                            Spacer(Modifier.height(3.dp))
                            if (log.detail.isNotBlank()) {
                                Text(log.detail, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "实际 ${formatDateTimeSeconds(log.actualAt)}" +
                                    (log.plannedAt?.let { " · 计划 ${formatDateTimeSeconds(it)}" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = SG.TextTertiary,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        } else {
            if (executionLogs.isEmpty()) {
                EmptyState(icon = Icons.Rounded.Event, title = "暂无执行记录", message = "完成待办、开始或结束规划、运行计时后，这里会记录实际发生的结果。")
            }
            executionLogs.forEach { log ->
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    executionEventLabel(log.event),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SG.TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (log.actualMs != null) {
                                    PillTag("实际 ${formatDurationHuman(log.actualMs)}", SG.Primary)
                                } else if (log.plannedMs != null) {
                                    PillTag("计划 ${formatDurationHuman(log.plannedMs)}", SG.TextSecondary)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(log.title, style = MaterialTheme.typography.bodySmall, color = SG.TextPrimary)
                            if (log.detail.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(log.detail, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(formatDateTimeSeconds(log.at), style = MaterialTheme.typography.labelSmall, color = SG.TextTertiary, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}
