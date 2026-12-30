package com.shiguang.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.CountdownDayEntity
import com.shiguang.app.data.db.TimeBlockEntity
import com.shiguang.app.data.db.TimerSessionEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.PomodoroPhase
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.advancePomodoro
import com.shiguang.app.domain.blockStatusLabel
import com.shiguang.app.domain.dayStartMillis
import com.shiguang.app.domain.formatDurationHms
import com.shiguang.app.domain.formatDurationHuman
import com.shiguang.app.domain.formatDurationMs
import com.shiguang.app.domain.formatFriendlyDateTime
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMinuteOfDay
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.formatRemainingCompact
import com.shiguang.app.domain.nextDayStartMillis
import com.shiguang.app.domain.phaseLabel
import com.shiguang.app.domain.pomodoroPendingNext
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.domain.weekdayShort
import com.shiguang.app.ui.AddMode
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.CircleIconButton
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.EmptyState
import com.shiguang.app.ui.components.GlassCard
import com.shiguang.app.ui.components.GlassRowCard
import com.shiguang.app.ui.components.NumberStepper
import com.shiguang.app.ui.components.PillTag
import com.shiguang.app.ui.components.PrimaryButton
import com.shiguang.app.ui.components.SelectChip
import com.shiguang.app.ui.components.SectionHeader
import com.shiguang.app.ui.components.SoftButton
import com.shiguang.app.ui.components.categoryColor
import com.shiguang.app.ui.sheets.shSwitchColors
import com.shiguang.app.ui.theme.SG

private sealed interface DialItem {
    val key: String
    val isActive: Boolean
    data class Plan(override val key: String, val block: TimeBlockEntity, val session: TimerSessionEntity?) : DialItem {
        override val isActive: Boolean get() = block.status != BlockStatus.FINISHED && block.status != BlockStatus.SKIPPED
    }
    data class Ordinary(val session: TimerSessionEntity) : DialItem {
        override val key: String get() = session.id
        override val isActive: Boolean get() = session.status == TimerStatus.RUNNING || session.status == TimerStatus.PAUSED
    }
}

@Composable
fun TimerScreen(vm: MainViewModel) {
    val sessions by vm.timerSessions.collectAsStateWithLifecycle()
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val countdowns by vm.countdownDays.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val highlightedDay by vm.highlightCountdownId.collectAsStateWithLifecycle()
    val today = todayEpochDay(now)
    val dayStart = remember(today) { dayStartMillis(today) }
    val dayEnd = remember(today) { nextDayStartMillis(today) }

    var section by rememberSaveable { mutableStateOf("COUNTDOWN") }
    var selectedDialKey by rememberSaveable { mutableStateOf<String?>(null) }
    var resetConfirmId by remember { mutableStateOf<String?>(null) }
    var deleteDay by remember { mutableStateOf<CountdownDayEntity?>(null) }
    var lastNewestCountdownId by rememberSaveable { mutableStateOf<String?>(null) }

    val catMap = remember(categories) { categories.associateBy { it.id } }
    val planBlocks = remember(blocks, now, dayStart, dayEnd) {
        blocks.filter { b ->
            if (b.status !in setOf(BlockStatus.PLANNED, BlockStatus.RUNNING, BlockStatus.PAUSED, BlockStatus.AWAITING_CONFIRM)) return@filter false
            val overlapsToday = b.startAt < dayEnd && b.endAt > dayStart
            val ongoingAcrossDay = b.endAt > now && overlapsToday
            val paused = b.status == BlockStatus.PAUSED
            val awaitingToday = b.status == BlockStatus.AWAITING_CONFIRM &&
                (b.startAt in dayStart until dayEnd || (b.endAt > dayStart && b.endAt <= dayEnd))
            ongoingAcrossDay || paused || awaitingToday
        }.sortedWith(compareBy<TimeBlockEntity> { if (it.status == BlockStatus.AWAITING_CONFIRM || it.status == BlockStatus.PAUSED) 0 else 1 }.thenBy { it.startAt })
    }
    val ordinaryActive = remember(sessions) {
        sessions.filter { it.mode == TimerMode.COUNTDOWN && it.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED) }
            .sortedByDescending { it.createdAt }
    }
    val ordinaryEnded = remember(sessions) {
        sessions.filter { it.mode == TimerMode.COUNTDOWN && it.status in setOf(TimerStatus.FINISHED, TimerStatus.STOPPED) }
            .sortedByDescending { it.updatedAt }.take(3)
    }
    val dialItems = remember(planBlocks, ordinaryActive, ordinaryEnded, sessions) {
        val planItems = planBlocks.map { b ->
            DialItem.Plan("plan:${b.id}", b, sessions.filter { it.mode == TimerMode.PLAN && it.blockId == b.id }.maxByOrNull { it.createdAt })
        }
        planItems + (ordinaryActive + ordinaryEnded).map { DialItem.Ordinary(it) }
    }
    val effectiveKey = selectedDialKey?.takeIf { key -> dialItems.any { it.key == key } }
        ?: dialItems.firstOrNull { it.isActive }?.key
        ?: dialItems.firstOrNull()?.key
    val selectedItem = dialItems.firstOrNull { it.key == effectiveKey }

    LaunchedEffect(sessions) {
        val newest = sessions.filter { it.mode == TimerMode.COUNTDOWN }.maxByOrNull { it.createdAt }
        if (newest != null && newest.id != lastNewestCountdownId) {
            lastNewestCountdownId = newest.id
            selectedDialKey = newest.id
            section = "COUNTDOWN"
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
            Text("计时", style = MaterialTheme.typography.titleLarge, color = SG.TextPrimary)
            Text(
                when (section) {
                    "POMODORO" -> "专注与休息交替，每个阶段只提醒一次"
                    "DAYS" -> "按本地自然日计算的重要日子"
                    else -> "普通倒计时、规划计时，可同时独立运行"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = SG.TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SelectChip("倒计时", section == "COUNTDOWN", { section = "COUNTDOWN" }, modifier = Modifier.weight(1f))
                SelectChip("番茄钟", section == "POMODORO", { section = "POMODORO" }, modifier = Modifier.weight(1f))
                SelectChip("倒数日", section == "DAYS", { section = "DAYS" }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
        }

        when (section) {
            "POMODORO" -> PomodoroContent(vm, sessions, settings, now)
            "DAYS" -> CountdownDaysContent(vm, countdowns, now, today, highlightedDay, onEdit = { vm.openCountdownDayEditor(it) }, onDelete = { deleteDay = it })
            else -> CountdownContent(
                vm = vm,
                selectedItem = selectedItem,
                dialItems = dialItems,
                selectedKey = effectiveKey,
                catMap = catMap,
                blocks = blocks,
                sessions = sessions,
                now = now,
                onSelectDial = { selectedDialKey = it },
                onResetRequest = { resetConfirmId = it }
            )
        }
    }

    resetConfirmId?.let { id ->
        val session = sessions.firstOrNull { it.id == id }
        ConfirmDialog(
            title = "重置倒计时？",
            message = "「${session?.title ?: "倒计时"}」的当前进度将被清空，并从初始时长重新开始计时。",
            confirmLabel = "重置并重新开始",
            onConfirm = {
                vm.resetCountdown(id)
                resetConfirmId = null
            },
            onDismiss = { resetConfirmId = null }
        )
    }

    deleteDay?.let { day ->
        ConfirmDialog(
            title = "删除倒数日",
            message = "确定删除「${day.title}」？它的提醒也会一并撤销，删除后无法恢复。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                vm.deleteCountdownDay(day.id)
                deleteDay = null
            },
            onDismiss = { deleteDay = null }
        )
    }
}

@Composable
private fun CountdownContent(
    vm: MainViewModel,
    selectedItem: DialItem?,
    dialItems: List<DialItem>,
    selectedKey: String?,
    catMap: Map<String, CategoryEntity>,
    blocks: List<TimeBlockEntity>,
    sessions: List<TimerSessionEntity>,
    now: Long,
    onSelectDial: (String) -> Unit,
    onResetRequest: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (selectedItem == null) {
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 18.dp, vertical = 22.dp)) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(SG.Primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Timer, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(31.dp)) }
                    Spacer(Modifier.height(12.dp))
                    Text("开始一段专注时间", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text("选择常用时长即可开始，或自定义时分秒。普通计时独立运行，不会自动勾选待办。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 15, 30, 60).forEach { min ->
                            SelectChip("$min 分钟", false, { vm.startCountdown("倒计时", min * 60L) })
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("自定义倒计时", { vm.openQuickAdd(AddMode.TIMER) }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
                }
            }
            Text("在「规划」页点按空白时间，也能安排带开始、结束提醒的规划计时。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, modifier = Modifier.padding(horizontal = 4.dp))
            return@Column
        }

        when (selectedItem) {
            is DialItem.Plan -> PlanDialCard(
                vm = vm,
                item = selectedItem,
                category = catMap[selectedItem.block.categoryId],
                now = now
            )
            is DialItem.Ordinary -> OrdinaryDialCard(
                vm = vm,
                session = selectedItem.session,
                now = now,
                onResetRequest = onResetRequest
            )
        }

        SectionHeader(
            "计时列表",
            subtitle = "点不同卡片切换表盘，各实例独立运行",
            trailing = { SoftButton("新建", { vm.openQuickAdd(AddMode.TIMER) }, icon = Icons.Rounded.Add) }
        )
        for (item in dialItems) {
            val active = item.key == selectedKey
            when (item) {
                is DialItem.Plan -> {
                    val b = item.block
                    val s = item.session
                    val remaining = planRemaining(b, s, now)
                    val color = when (b.status) {
                        BlockStatus.RUNNING -> SG.Primary
                        BlockStatus.PAUSED, BlockStatus.AWAITING_CONFIRM -> SG.Life
                        else -> categoryColor(catMap[b.categoryId])
                    }
                    DialListRow(
                        title = b.title,
                        subtitle = "规划 · ${blockStatusLabel(b.status)} · ${formatHm(b.startAt)}–${formatHm(b.endAt)}",
                        remainingMs = remaining,
                        color = color,
                        selected = active,
                        onClick = { onSelectDial(item.key) }
                    )
                }
                is DialItem.Ordinary -> {
                    val s = item.session
                    val remaining = ordinaryRemaining(s, now)
                    val color = when (s.status) {
                        TimerStatus.RUNNING -> SG.Primary
                        TimerStatus.PAUSED -> SG.Life
                        else -> SG.TextTertiary
                    }
                    DialListRow(
                        title = s.title,
                        subtitle = "普通 · " + ordinaryStatusLabel(s),
                        remainingMs = remaining,
                        color = color,
                        selected = active,
                        onClick = { onSelectDial(item.key) }
                    )
                }
            }
        }
        Text(
            "规划计时与时间块共用结束事件，不会重复发两条结束提醒。点按时间轴空白可继续添加安排。",
            style = MaterialTheme.typography.bodySmall,
            color = SG.TextSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

private fun planRemaining(block: TimeBlockEntity, session: TimerSessionEntity?, now: Long): Long = when (block.status) {
    BlockStatus.RUNNING -> (block.endAt - now).coerceAtLeast(0)
    BlockStatus.PAUSED -> session?.remainingMs?.coerceAtLeast(0) ?: 0
    BlockStatus.PLANNED -> (block.endAt - now).coerceAtLeast(0)
    else -> 0
}

private fun ordinaryRemaining(session: TimerSessionEntity, now: Long): Long = when (session.status) {
    TimerStatus.RUNNING -> (session.endAtEpochMs?.minus(now) ?: session.remainingMs).coerceAtLeast(0)
    TimerStatus.PAUSED -> session.remainingMs.coerceAtLeast(0)
    else -> 0
}

private fun ordinaryStatusLabel(session: TimerSessionEntity): String = when (session.status) {
    TimerStatus.RUNNING -> "进行中 · ${session.endAtEpochMs?.let { formatHm(it) } ?: ""} 结束"
    TimerStatus.PAUSED -> "已暂停 · 余量冻结"
    TimerStatus.FINISHED -> "已归零"
    TimerStatus.STOPPED -> "已停止"
    else -> session.status
}

@Composable
private fun PlanDialCard(
    vm: MainViewModel,
    item: DialItem.Plan,
    category: CategoryEntity?,
    now: Long
) {
    val block = item.block
    val session = item.session
    val planned = block.status == BlockStatus.PLANNED
    val running = block.status == BlockStatus.RUNNING
    val paused = block.status == BlockStatus.PAUSED
    val awaiting = block.status == BlockStatus.AWAITING_CONFIRM
    val duration = (if (paused && session != null) session.durationMs else (block.endAt - block.startAt)).coerceAtLeast(1)
    val remaining = planRemaining(block, session, now)
    val color = when {
        running -> SG.Primary
        paused || awaiting -> SG.Life
        else -> category?.let { categoryColor(it) } ?: SG.Primary
    }
    val label = when {
        planned -> "规划计时 · 待开始"
        running -> "规划计时 · 进行中"
        paused -> "规划计时 · 已暂停"
        else -> "规划计时 · 待确认"
    }
    val range = "${formatMonthDay(com.shiguang.app.domain.epochDayOf(block.startAt))} ${formatHm(block.startAt)}–${formatHm(block.endAt)}"
    val statusLine = when {
        planned && block.startAt > now -> "计划 $range · ${formatDurationHuman(block.startAt - now)}后开始"
        planned -> "计划 $range · 已到开始时间，点「开始执行」记录投入"
        running -> "计划 $range · ${formatHm(block.endAt)} 结束；暂停将冻结余量"
        paused -> "余量已冻结。弹性安排恢复时按余量重排结束提醒，遇到冲突先确认。"
        else -> "规划时间已到，等待你确认完成、延长 5 分钟或标记未完成。"
    }
    TimerDialCard(
        title = block.title,
        label = label,
        remainingMs = remaining,
        durationMs = duration,
        color = color,
        statusLine = statusLine
    ) {
        if (awaiting) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftButton("查看详情", { vm.openBlockDetail(block.id) }, modifier = Modifier.weight(1f))
                PrimaryButton("延长 5 分钟", { vm.requestExtendBlock(block.id, fromNow = true) }, modifier = Modifier.weight(1f))
                SoftButton("结束", { vm.finishBlock(block.id) }, modifier = Modifier.weight(0.7f), contentColor = SG.TextSecondary)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftButton("查看规划", { vm.openBlockDetail(block.id) }, modifier = Modifier.weight(1f))
                if (planned) {
                    PrimaryButton("开始执行", { vm.startBlock(block.id) }, modifier = Modifier.weight(1.25f), icon = Icons.Rounded.PlayArrow)
                } else if (running) {
                    PrimaryButton("暂停", { vm.pausePlan(block.id) }, modifier = Modifier.weight(1.25f), icon = Icons.Rounded.Pause)
                } else {
                    PrimaryButton("继续", { vm.requestResumeBlock(block.id) }, modifier = Modifier.weight(1.25f), icon = Icons.Rounded.PlayArrow)
                }
                SoftButton(
                    if (planned) "跳过" else "结束",
                    { if (planned) vm.skipBlock(block.id) else vm.finishBlock(block.id) },
                    modifier = Modifier.weight(0.8f),
                    contentColor = SG.TextSecondary
                )
            }
            Spacer(Modifier.height(8.dp))
            SoftButton("延长 5 分钟", { vm.requestExtendBlock(block.id, fromNow = false) }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
        }
    }
}

@Composable
private fun OrdinaryDialCard(
    vm: MainViewModel,
    session: TimerSessionEntity,
    now: Long,
    onResetRequest: (String) -> Unit
) {
    val running = session.status == TimerStatus.RUNNING
    val paused = session.status == TimerStatus.PAUSED
    val terminal = !running && !paused
    val remaining = ordinaryRemaining(session, now)
    val color = when {
        running -> SG.Primary
        paused -> SG.Life
        else -> SG.TextTertiary
    }
    val statusLine = when (session.status) {
        TimerStatus.RUNNING -> "到 ${session.endAtEpochMs?.let { formatHm(it) } ?: ""} 结束；普通计时使用同一结束提醒，停止后不再提醒"
        TimerStatus.PAUSED -> "已暂停并冻结余量，继续时会重新安排结束提醒"
        TimerStatus.FINISHED -> "倒计时已归零。关联待办不会被自动勾选，可点「再来一次」重开一次"
        else -> "计时已停止，结束提醒已取消"
    }
    TimerDialCard(
        title = session.title,
        label = "普通计时 · " + when (session.status) {
            TimerStatus.RUNNING -> "进行中"
            TimerStatus.PAUSED -> "已暂停"
            TimerStatus.FINISHED -> "已归零"
            else -> "已停止"
        },
        remainingMs = remaining,
        durationMs = session.durationMs,
        color = color,
        statusLine = statusLine
    ) {
        if (terminal) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(
                    "再来一次",
                    { vm.startCountdown(session.title, (session.durationMs / 1000L).coerceAtLeast(1), session.linkedTaskId) },
                    modifier = Modifier.weight(1.2f),
                    icon = Icons.Rounded.PlayArrow
                )
                SoftButton("移除记录", { vm.removeTimerSession(session.id) }, modifier = Modifier.weight(1f), contentColor = SG.TextSecondary)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftButton("重置", { onResetRequest(session.id) }, modifier = Modifier.weight(1f))
                PrimaryButton(
                    if (running) "暂停" else "继续",
                    { vm.toggleTimerPause(session.id) },
                    modifier = Modifier.weight(1.25f),
                    icon = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                )
                SoftButton("停止", { vm.stopTimer(session.id) }, modifier = Modifier.weight(1f), contentColor = SG.TextSecondary)
            }
            Spacer(Modifier.height(8.dp))
            SoftButton("延长 5 分钟", { vm.extendCountdown(session.id, 5) }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
        }
    }
}

@Composable
private fun TimerDialCard(
    title: String,
    label: String,
    remainingMs: Long,
    durationMs: Long,
    color: Color,
    statusLine: String,
    controls: @Composable ColumnScope.() -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 18.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            TimerRing(progress = if (durationMs > 0) remainingMs.toFloat() / durationMs else 0f, color = color) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatDurationHms(remainingMs),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = SG.TextPrimary,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when {
                            remainingMs == 0L -> "已归零"
                            remainingMs < durationMs -> "剩余时间"
                            else -> "剩余时间"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SG.TextSecondary
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(statusLine, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            controls()
        }
    }
}

@Composable
private fun TimerRing(
    progress: Float,
    color: Color,
    size: Dp = 208.dp,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 13.dp.toPx()
            val inset = stroke / 2 + 2.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(
                color = color.copy(alpha = 0.15f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        content()
    }
}

@Composable
private fun DialListRow(
    title: String,
    subtitle: String,
    remainingMs: Long,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) SG.Primary.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.34f))
            .border(if (selected) 1.5.dp else 1.dp, if (selected) SG.Primary.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.68f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (subtitle.startsWith("规划")) Icons.Rounded.HourglassEmpty else Icons.Rounded.Timer,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = SG.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatRemainingCompact(remainingMs),
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) SG.Primary else SG.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            if (selected) Text("当前表盘", style = MaterialTheme.typography.labelSmall, color = SG.Primary)
        }
    }
}

@Composable
private fun PomodoroContent(
    vm: MainViewModel,
    sessions: List<TimerSessionEntity>,
    settings: com.shiguang.app.data.AppSettings,
    now: Long
) {
    val active = remember(sessions) {
        sessions.filter {
            it.mode == TimerMode.POMODORO &&
                it.status in setOf(TimerStatus.RUNNING, TimerStatus.PAUSED, TimerStatus.AWAITING_NEXT)
        }.maxByOrNull { it.updatedAt }
    }
    val focusMs = settings.focusMinutes * 60_000L
    val shortMs = settings.shortBreakMinutes * 60_000L
    val longMs = settings.longBreakMinutes * 60_000L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (active == null) {
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 18.dp)) {
                Text("配置番茄钟", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text("专注 25 分钟、短休 5 分钟，每完成四轮专注进入一次长休。每阶段只提醒一次，不会重复切换。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                Spacer(Modifier.height(14.dp))
                PomodoroConfigRow(
                    label = "专注时长",
                    hint = "一次专注的完整时间",
                    value = settings.focusMinutes,
                    range = 5..120,
                    step = 5,
                    onChange = { vm.updatePomodoroDurations(it, settings.shortBreakMinutes, settings.longBreakMinutes) }
                )
                Spacer(Modifier.height(10.dp))
                PomodoroConfigRow(
                    label = "短休息",
                    hint = "普通两轮专注之间的休息",
                    value = settings.shortBreakMinutes,
                    range = 5..60,
                    step = 5,
                    onChange = { vm.updatePomodoroDurations(settings.focusMinutes, it, settings.longBreakMinutes) }
                )
                Spacer(Modifier.height(10.dp))
                PomodoroConfigRow(
                    label = "长休息",
                    hint = "每四轮专注后的恢复时间",
                    value = settings.longBreakMinutes,
                    range = 5..90,
                    step = 5,
                    onChange = { vm.updatePomodoroDurations(settings.focusMinutes, settings.shortBreakMinutes, it) }
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动进入下一阶段", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                        Text("默认关闭：每阶段结束后由你手动点击「进入下一阶段」", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    }
                    Switch(
                        checked = settings.autoContinuePomodoro,
                        onCheckedChange = { vm.setPomodoroAutoContinue(null, it) },
                        colors = shSwitchColors()
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "专注 ${settings.focusMinutes} 分钟 → 短休 ${settings.shortBreakMinutes} 分钟 · 每 4 轮长休 ${settings.longBreakMinutes} 分钟",
                    style = MaterialTheme.typography.bodySmall,
                    color = SG.Primary,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    "开始专注",
                    { vm.startPomodoro(settings.autoContinuePomodoro) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.PlayArrow
                )
            }
            Text(
                "停止番茄钟会取消后续阶段和结束提醒。阶段结束不会自动完成任何待办。",
                style = MaterialTheme.typography.bodySmall,
                color = SG.TextSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        } else {
            val running = active.status == TimerStatus.RUNNING
            val paused = active.status == TimerStatus.PAUSED
            val awaiting = active.status == TimerStatus.AWAITING_NEXT
            val advance = remember(active.phase, active.round, awaiting, settings.focusMinutes, settings.shortBreakMinutes, settings.longBreakMinutes) {
                if (awaiting) pomodoroPendingNext(active.phase, active.round, focusMs, shortMs, longMs)
                else advancePomodoro(active.phase, active.round, focusMs, shortMs, longMs)
            }
            val remaining = when {
                running -> (active.endAtEpochMs?.minus(now) ?: active.remainingMs).coerceAtLeast(0)
                paused -> active.remainingMs.coerceAtLeast(0)
                else -> 0
            }
            val color = when (active.phase) {
                PomodoroPhase.SHORT_BREAK -> SG.Study
                PomodoroPhase.LONG_BREAK -> SG.Meeting
                else -> SG.Primary
            }
            val label = when {
                awaiting && active.phase == PomodoroPhase.FOCUS -> "番茄钟 · 专注完成"
                awaiting && active.phase == PomodoroPhase.SHORT_BREAK -> "番茄钟 · 短休息完成"
                awaiting -> "番茄钟 · 长休息完成"
                else -> "番茄钟 · ${phaseLabel(active.phase)}"
            }
            val statusLine = when {
                awaiting -> "下一阶段：${phaseLabel(advance.nextPhase)} · ${formatDurationHuman(advance.nextDurationMs)}。准备好后点击下方按钮继续。"
                running -> "${active.endAtEpochMs?.let { formatHm(it) } ?: ""} 结束 · " + if (active.autoContinue) "已开启自动继续，下一阶段会自动开始" else "阶段结束后将等待你手动继续"
                else -> "已暂停，当前余量已冻结；继续后重新排期本阶段结束提醒。"
            }
            TimerDialCard(
                title = active.title,
                label = label,
                remainingMs = remaining,
                durationMs = active.durationMs,
                color = color,
                statusLine = statusLine
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SoftButton("停止", { vm.stopTimer(active.id) }, modifier = Modifier.weight(1f), contentColor = SG.TextSecondary, icon = Icons.Rounded.Stop)
                    if (awaiting) {
                        PrimaryButton("进入下一阶段", { vm.startNextPomodoro(active.id) }, modifier = Modifier.weight(1.5f), icon = Icons.Rounded.PlayArrow)
                    } else {
                        PrimaryButton(
                            if (running) "暂停" else "继续",
                            { vm.toggleTimerPause(active.id) },
                            modifier = Modifier.weight(1.5f),
                            icon = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                        )
                    }
                }
            }
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动进入下一阶段", style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
                        Text(
                            "已完成 ${active.round} 轮专注 · 每 4 轮进入 ${settings.longBreakMinutes} 分钟长休",
                            style = MaterialTheme.typography.bodySmall,
                            color = SG.TextSecondary
                        )
                    }
                    Switch(
                        checked = active.autoContinue,
                        onCheckedChange = { enabled ->
                            vm.setPomodoroAutoContinue(active.id, enabled)
                            if (enabled && awaiting) vm.startNextPomodoro(active.id)
                        },
                        colors = shSwitchColors()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "配置：专注 ${settings.focusMinutes} 分钟 · 短休 ${settings.shortBreakMinutes} 分钟 · 长休 ${settings.longBreakMinutes} 分钟（停止后可重新配置）",
                    style = MaterialTheme.typography.bodySmall,
                    color = SG.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun PomodoroConfigRow(
    label: String,
    hint: String,
    value: Int,
    range: IntRange,
    step: Int,
    onChange: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary, maxLines = 2)
        }
        Spacer(Modifier.width(8.dp))
        NumberStepper(
            value = value,
            onChange = onChange,
            range = range,
            step = step,
            label = { "$it 分钟" },
            valueDescription = label
        )
    }
}

@Composable
private fun CountdownDaysContent(
    vm: MainViewModel,
    days: List<CountdownDayEntity>,
    now: Long,
    today: Long,
    highlightedId: String?,
    onEdit: (String) -> Unit,
    onDelete: (CountdownDayEntity) -> Unit
) {
    val active = remember(days, today, now) {
        days.filter { !it.archived }.map { vm.countdownDayInfo(it, today, now) }
            .sortedWith(compareBy({ it.expired }, { if (it.expired) -it.daysLeft else it.daysLeft }))
    }
    val archivedCount = days.count { it.archived }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            "倒数日",
            subtitle = "按本地自然日计算；每年重复会自动进入下一周期",
            trailing = { SoftButton("新建", { vm.openCountdownDayEditor(null) }, icon = Icons.Rounded.Add) }
        )
        if (active.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Event,
                title = "还没有倒数日",
                message = "记下考试、纪念日或旅行出发日，让期待有清晰的数字。",
                actionLabel = "新建倒数日",
                onAction = { vm.openCountdownDayEditor(null) }
            )
        } else {
            for (info in active) {
                val day = info.entity
                val expired = info.expired
                val isToday = info.daysLeft == 0L && !expired
                GlassCard(
                    modifier = Modifier.fillMaxWidth().then(
                        if (highlightedId == day.id) Modifier.border(1.5.dp, SG.Primary, RoundedCornerShape(22.dp)) else Modifier
                    ),
                    padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(day.title, style = MaterialTheme.typography.titleMedium, color = SG.TextPrimary, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (day.yearlyRepeat) PillTag("每年", SG.Meeting, modifier = Modifier.padding(end = 4.dp))
                        IconButton(
                            onClick = { onEdit(day.id) },
                            modifier = Modifier.size(44.dp).semantics { contentDescription = "编辑 ${day.title}" }
                        ) { Icon(Icons.Rounded.Edit, contentDescription = null, tint = SG.TextSecondary, modifier = Modifier.size(19.dp)) }
                        IconButton(
                            onClick = { vm.archiveCountdownDay(day.id) },
                            modifier = Modifier.size(44.dp).semantics { contentDescription = "归档 ${day.title}" }
                        ) { Icon(Icons.Rounded.Archive, contentDescription = null, tint = SG.TextSecondary, modifier = Modifier.size(19.dp)) }
                        IconButton(
                            onClick = { onDelete(day) },
                            modifier = Modifier.size(44.dp).semantics { contentDescription = "删除 ${day.title}" }
                        ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = SG.Red.copy(alpha = 0.8f), modifier = Modifier.size(19.dp)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            if (isToday) {
                                Text("就是今天", style = MaterialTheme.typography.displaySmall, color = SG.Red, fontWeight = FontWeight.Bold)
                                Text("愿今天一切顺利", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary)
                            } else {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        kotlin.math.abs(info.daysLeft).toString(),
                                        style = MaterialTheme.typography.displaySmall,
                                        color = if (expired) SG.TextSecondary else SG.Primary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 40.sp
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        if (info.daysLeft > 0) "天后" else "天前",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = SG.TextSecondary,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                }
                                Text(
                                    if (expired) "目标日已过去，可归档保留" else "还有 ${info.daysLeft} 天",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (expired) SG.TextSecondary else SG.TextPrimary
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 4.dp)) {
                            Text(
                                if (day.yearlyRepeat) "下一次目标日" else "目标日",
                                style = MaterialTheme.typography.bodySmall,
                                color = SG.TextTertiary
                            )
                            Text(
                                "${formatMonthDay(info.nextTargetDate)} ${weekdayShort(info.nextTargetDate)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = SG.TextPrimary
                            )
                            if (day.yearlyRepeat) {
                                Text("每年重复", style = MaterialTheme.typography.bodySmall, color = SG.Meeting)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Event, contentDescription = null, tint = if (info.reminderAt != null) SG.Primary else SG.TextTertiary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                info.reminderAt != null -> "提前 ${day.remindDaysBefore} 天 · 下次提醒 ${formatFriendlyDateTime(info.reminderAt!!, today)}"
                                expired -> "目标日已过去，提醒已结束"
                                else -> "提前 ${day.remindDaysBefore} 天 · ${formatMinuteOfDay(day.reminderMinute)} 提醒（当前周期时刻已过）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SG.TextSecondary
                        )
                    }
                    if (expired) {
                        Spacer(Modifier.height(10.dp))
                        SoftButton("归档这项倒数日", { vm.archiveCountdownDay(day.id) }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Archive)
                    }
                }
            }
        }
        if (archivedCount > 0) {
            Text(
                "已归档 $archivedCount 项倒数日，历史仍保存在本机。",
                style = MaterialTheme.typography.bodySmall,
                color = SG.TextTertiary
            )
        }
    }
}
