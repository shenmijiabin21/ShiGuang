package com.shiguang.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiguang.app.data.BlockDraft
import com.shiguang.app.data.BlockSaveOutcome
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.data.db.TimeBlockEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.MINUTE_MS
import com.shiguang.app.domain.PlanSlot
import com.shiguang.app.domain.blockStatusLabel
import com.shiguang.app.domain.dayStartMillis
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.layoutOverlappingSlots
import com.shiguang.app.domain.millisAtMinute
import com.shiguang.app.domain.nextDayStartMillis
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.domain.weekdayShort
import com.shiguang.app.ui.ActiveSheet
import com.shiguang.app.ui.MainViewModel
import com.shiguang.app.ui.components.CircleIconButton
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.components.GlassCard
import com.shiguang.app.ui.components.InfoBanner
import com.shiguang.app.ui.components.ShiGuangDatePickerDialog
import com.shiguang.app.ui.components.categoryColor
import com.shiguang.app.ui.components.shFieldColors
import com.shiguang.app.ui.theme.SG
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private data class DragPreview(
    val block: TimeBlockEntity,
    val newStartAt: Long,
    val newEndAt: Long
)

@Composable
fun PlanScreen(vm: MainViewModel) {
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val templateItems by vm.templateItems.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val selectedDate by vm.selectedPlanDate.collectAsStateWithLifecycle()
    val jumpSignal by vm.planJumpToNowSignal.collectAsStateWithLifecycle()
    val highlighted by vm.highlightBlockId.collectAsStateWithLifecycle()
    val today = todayEpochDay(now)
    val baseDay = rememberSaveable { todayEpochDay(vm.now.value) - 1825 }
    val pageCount = 3650
    val initialPage = ((selectedDate - baseDay).toInt()).coerceIn(0, pageCount - 1)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pageCount })
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var lastJumpSignal by rememberSaveable { mutableIntStateOf(jumpSignal) }
    var scrollNowSignal by remember { mutableIntStateOf(0) }
    var showDatePicker by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showSaveTemplate by remember { mutableStateOf(false) }
    var applyTemplateKind by remember { mutableStateOf<String?>(null) }
    var pendingDrag by remember { mutableStateOf<DragPreview?>(null) }
    var pendingDragDraft by remember { mutableStateOf<BlockDraft?>(null) }
    var dragConflictOutcome by remember { mutableStateOf<BlockSaveOutcome?>(null) }

    val catMap = remember(categories) { categories.associateBy { it.id } }

    LaunchedEffect(pagerState, baseDay) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val day = baseDay + page
            if (day != vm.selectedPlanDate.value) vm.selectPlanDate(day)
        }
    }
    LaunchedEffect(selectedDate, baseDay) {
        val target = (selectedDate - baseDay).toInt().coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != target) pagerState.scrollToPage(target)
    }
    LaunchedEffect(jumpSignal) {
        if (jumpSignal != lastJumpSignal) {
            lastJumpSignal = jumpSignal
            val todayPage = (today - baseDay).toInt().coerceIn(0, pageCount - 1)
            pagerState.animateScrollToPage(todayPage)
            vm.selectPlanDate(today)
            scrollNowSignal++
        }
    }

    fun goToDay(day: Long) {
        val page = (day - baseDay).toInt().coerceIn(0, pageCount - 1)
        scope.launch { pagerState.animateScrollToPage(page) }
    }

    fun handleDragConfirm() {
        val preview = pendingDrag ?: return
        pendingDrag = null
        val b = preview.block
        if (b.status != BlockStatus.PLANNED) {
            vm.showNotice("进行中的规划请先在详情里暂停或结束后再调整时间")
            return
        }
        if (preview.newEndAt <= preview.newStartAt) return
        val draft = BlockDraft(
            id = b.id,
            title = b.title,
            startAt = preview.newStartAt,
            endAt = preview.newEndAt,
            categoryId = b.categoryId,
            linkedTaskId = b.linkedTaskId,
            fixed = b.fixed,
            remindBeforeMinutes = b.remindBeforeMinutes,
            remindStart = b.remindStart,
            remindEnd = b.remindEnd,
            repeatType = b.repeatType,
            repeatDaysMask = b.repeatDaysMask,
            editScope = "THIS"
        )
        pendingDragDraft = draft
        vm.saveBlock(draft, allowOverlap = false, moveToNextGap = false) { result ->
            when (result.status) {
                "SAVED" -> {
                    pendingDragDraft = null
                    dragConflictOutcome = null
                }
                "CONFLICT" -> dragConflictOutcome = result
                else -> vm.showNotice(result.error ?: "无法保存调整后的时间")
            }
        }
    }

    val weekStartDay = remember(selectedDate) {
        LocalDate.ofEpochDay(selectedDate)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay()
    }
    val weekDays = remember(weekStartDay) { (0L..6L).map { weekStartDay + it } }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("时间规划", style = MaterialTheme.typography.titleLarge, color = SG.TextPrimary)
                    Text(
                        "${formatMonthDay(selectedDate)} · ${weekdayShort(selectedDate)} · 左右滑动切日",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextSecondary
                    )
                }
                CircleIconButton(
                    icon = Icons.Rounded.CalendarMonth,
                    contentDescription = "跳转指定日期",
                    onClick = { showDatePicker = true },
                    modifier = Modifier.padding(end = 6.dp)
                )
                Box {
                    CircleIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "更多规划操作",
                        onClick = { menuOpen = true }
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = SG.Sheet
                    ) {
                        DropdownMenuItem(
                            text = { Text("保存当天为模板", color = SG.TextPrimary) },
                            onClick = { menuOpen = false; showSaveTemplate = true }
                        )
                        DropdownMenuItem(
                            text = { Text("复制昨天", color = SG.TextPrimary) },
                            onClick = { menuOpen = false; vm.copyYesterday(selectedDate) }
                        )
                        DropdownMenuItem(
                            text = { Text("应用工作日模板", color = SG.TextPrimary) },
                            onClick = {
                                menuOpen = false
                                if (templates.any { it.kind == "WORKDAY" }) applyTemplateKind = "WORKDAY"
                                else vm.showNotice("暂无工作日模板，可在「保存当天为模板」中创建")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("应用周末模板", color = SG.TextPrimary) },
                            onClick = {
                                menuOpen = false
                                if (templates.any { it.kind == "WEEKEND" }) applyTemplateKind = "WEEKEND"
                                else vm.showNotice("暂无周末模板，可在「保存当天为模板」中创建")
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    IconButton(
                        onClick = { goToDay(selectedDate - 7) },
                        modifier = Modifier.size(40.dp).semantics { contentDescription = "上一周" }
                    ) { Icon(Icons.Rounded.ArrowBackIosNew, contentDescription = null, tint = SG.TextSecondary, modifier = Modifier.size(17.dp)) }
                    weekDays.forEach { day ->
                        val selected = day == selectedDate
                        val isToday = day == today
                        val date = LocalDate.ofEpochDay(day)
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(if (selected) SG.Primary else Color.Transparent)
                                .clickable { goToDay(day) }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "一二三四五六日"[date.dayOfWeek.value - 1].toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) Color.White.copy(alpha = 0.86f) else SG.TextSecondary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    selected -> Color.White
                                    isToday -> SG.Primary
                                    else -> SG.TextPrimary
                                },
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isToday && selected -> Color.White
                                            isToday -> SG.Red
                                            else -> Color.Transparent
                                        }
                                    )
                            )
                        }
                    }
                    IconButton(
                        onClick = { goToDay(selectedDate + 7) },
                        modifier = Modifier.size(40.dp).semantics { contentDescription = "下一周" }
                    ) { Icon(Icons.Rounded.ArrowForwardIos, contentDescription = null, tint = SG.TextSecondary, modifier = Modifier.size(17.dp)) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1
        ) { page ->
            val day = baseDay + page
            key(page) {
                DayTimelinePage(
                    day = day,
                    today = today,
                    now = now,
                    blocks = blocks,
                    categories = catMap,
                    highlightedId = highlighted,
                    scrollNowSignal = scrollNowSignal,
                    onTapGap = { startAt, endAt -> vm.openPlanEditor(startAt = startAt, endAt = endAt) },
                    onOpenBlock = { vm.openBlockDetail(it.id) },
                    onPreviewDrag = { block, newStart, newEnd ->
                        pendingDrag = DragPreview(block, newStart, newEnd)
                    }
                )
            }
        }
    }

    if (showDatePicker) {
        ShiGuangDatePickerDialog(
            initialEpochDay = selectedDate,
            title = "跳转日期",
            onDismiss = { showDatePicker = false },
            onSelect = {
                showDatePicker = false
                goToDay(it)
            }
        )
    }

    if (showSaveTemplate) {
        var name by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        val isWeekend = LocalDate.ofEpochDay(selectedDate).dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }
        val kind = if (isWeekend) "WEEKEND" else "WORKDAY"
        AlertDialog(
            onDismissRequest = { showSaveTemplate = false },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("保存当天为模板", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "将 ${formatMonthDay(selectedDate)} 的全部时间规划保存为${if (isWeekend) "周末" else "工作日"}模板。之后应用模板会复制成独立实例，不回写历史。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SG.TextSecondary
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; error = null },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("模板名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = shFieldColors()
                    )
                    if (error != null) Text(error!!, color = SG.Red, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.trim().isEmpty()) error = "请输入模板名称"
                    else {
                        vm.saveDayAsTemplate(selectedDate, name.trim(), kind) { ok ->
                            if (ok) showSaveTemplate = false else error = "这一天还没有可保存的规划"
                        }
                    }
                }) { Text("保存模板", color = SG.Primary, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { showSaveTemplate = false }) { Text("取消", color = SG.TextSecondary) } }
        )
    }

    applyTemplateKind?.let { kind ->
        val list = templates.filter { it.kind == kind }
        AlertDialog(
            onDismissRequest = { applyTemplateKind = null },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("选择${if (kind == "WORKDAY") "工作日" else "周末"}模板", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("应用到 ${formatMonthDay(selectedDate)}，应用前会先预览并默认跳过重复与冲突项。", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                    list.forEach { tpl ->
                        val count = templateItems.count { it.templateId == tpl.id }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    applyTemplateKind = null
                                    vm.activeSheet.value = ActiveSheet.TemplatePreview(tpl.id, selectedDate)
                                }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tpl.name, style = MaterialTheme.typography.bodyLarge, color = SG.TextPrimary, fontWeight = FontWeight.Medium)
                                Text("$count 个时间块", style = MaterialTheme.typography.bodySmall, color = SG.TextSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { applyTemplateKind = null }) { Text("取消", color = SG.TextSecondary) } }
        )
    }

    pendingDrag?.let { preview ->
        val oldRange = "${formatMonthDay(epochDayOf(preview.block.startAt))} ${formatHm(preview.block.startAt)}–${formatHm(preview.block.endAt)}"
        val newRange = "${formatMonthDay(epochDayOf(preview.newStartAt))} ${formatHm(preview.newStartAt)}–${formatHm(preview.newEndAt)}"
        ConfirmDialog(
            title = "调整「${preview.block.title}」",
            message = "旧时段：$oldRange\n新时段：$newRange\n\n确认后按 15 分钟吸附，并重新安排所有关联提醒。",
            confirmLabel = "确认调整",
            dismissLabel = "返回修改",
            onConfirm = { handleDragConfirm() },
            onDismiss = { pendingDrag = null }
        )
    }

    dragConflictOutcome?.let { outcome ->
        val draft = pendingDragDraft
        val list = outcome.conflicts.joinToString("\n") { c ->
            "• ${c.title}  ${formatHm(c.startAt)}–${formatHm(c.endAt)}${if (c.fixed) "（固定）" else "（弹性）"}"
        }
        AlertDialog(
            onDismissRequest = { dragConflictOutcome = null; pendingDragDraft = null },
            containerColor = SG.Sheet,
            shape = RoundedCornerShape(26.dp),
            title = { Text("调整后与以下安排重叠", style = MaterialTheme.typography.headlineSmall, color = SG.TextPrimary) },
            text = { Text(list + "\n\n可以移到下个空档，或保留重叠并排显示。原规划在确认前保持不变。", style = MaterialTheme.typography.bodyMedium, color = SG.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    if (draft != null) vm.saveBlock(draft, moveToNextGap = true) { res ->
                        if (res.status == "SAVED" || res.status == "CONFLICT") { dragConflictOutcome = null; pendingDragDraft = null }
                    }
                }) { Text("移到下个空档", color = SG.Primary, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        if (draft != null) vm.saveBlock(draft, allowOverlap = true) { res ->
                            if (res.status == "SAVED") { dragConflictOutcome = null; pendingDragDraft = null }
                        }
                    }) { Text("保留重叠", color = SG.Life) }
                    TextButton(onClick = { dragConflictOutcome = null; pendingDragDraft = null }) { Text("返回修改", color = SG.TextSecondary) }
                }
            }
        )
    }
}

@Composable
private fun DayTimelinePage(
    day: Long,
    today: Long,
    now: Long,
    blocks: List<TimeBlockEntity>,
    categories: Map<String, CategoryEntity>,
    highlightedId: String?,
    scrollNowSignal: Int,
    onTapGap: (Long, Long) -> Unit,
    onOpenBlock: (TimeBlockEntity) -> Unit,
    onPreviewDrag: (TimeBlockEntity, Long, Long) -> Unit
) {
    val dayStart = remember(day) { dayStartMillis(day) }
    val dayEnd = remember(day) { nextDayStartMillis(day) }
    val hourHeight = 88.dp
    val topPad = 12.dp
    val density = LocalDensity.current
    val hourPx = with(density) { hourHeight.toPx() }
    val topPadPx = with(density) { topPad.toPx() }
    val scope = rememberCoroutineScope()

    val dayBlocks = remember(blocks, dayStart, dayEnd) {
        blocks.filter { it.startAt < dayEnd && it.endAt > dayStart && it.status != BlockStatus.SKIPPED }
            .sortedWith(compareBy<TimeBlockEntity> { max(it.startAt, dayStart) }.thenBy { it.endAt })
    }
    val layouts = remember(dayBlocks, dayStart, dayEnd) {
        layoutOverlappingSlots(
            dayBlocks.map { b ->
                PlanSlot(b.id, b.title, max(b.startAt, dayStart), kotlin.math.min(b.endAt, dayEnd), b.fixed, b.status)
            }
        )
    }
    val initialScroll = remember(day) {
        if (day == today) {
            val minute = ((System.currentTimeMillis() - dayStart) / 60_000L).toInt().coerceIn(0, 1439)
            (((minute - 70).coerceAtLeast(0)) * hourPx / 60f).toInt()
        } else {
            val earliest = dayBlocks.filter { it.status != BlockStatus.FINISHED }.minOfOrNull { max(it.startAt, dayStart) }
            val minute = if (earliest != null) (((earliest - dayStart) / 60_000L).toInt() - 30).coerceAtLeast(0).coerceAtMost(22 * 60) else 8 * 60
            (minute * hourPx / 60f).toInt()
        }
    }
    val scroll = rememberScrollState(initial = initialScroll)
    var lastScrollNow by rememberSaveable(day) { mutableIntStateOf(scrollNowSignal) }
    LaunchedEffect(scrollNowSignal) {
        if (scrollNowSignal != lastScrollNow) {
            lastScrollNow = scrollNowSignal
            if (day == today) {
                val minute = ((System.currentTimeMillis() - dayStart) / 60_000L).toInt().coerceIn(0, 1439)
                scroll.animateScrollTo((((minute - 70).coerceAtLeast(0)) * hourPx / 60f).toInt())
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(bottom = 118.dp)
    ) {
        if (dayBlocks.isEmpty()) {
            InfoBanner(
                text = "这一天还没有安排 · 点按时间轴空白处添加第一项规划",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                color = SG.TextSecondary,
                background = Color.White.copy(alpha = 0.26f)
            )
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(hourHeight * 24 + topPad + 12.dp)
        ) {
            val fullWidth = maxWidth
            val leftGutter = 54.dp
            val rightPad = 4.dp
            val availableWidth = (fullWidth - leftGutter - rightPad).coerceAtLeast(120.dp)

            // 小时刻度与分隔线
            for (hour in 0..23) {
                val y = topPad + hourHeight * hour
                val currentHour = day == today && now in dayStart until dayEnd &&
                    ((now - dayStart) / 3_600_000L).toInt() == hour
                if (!currentHour) {
                    Text(
                        text = "%02d:00".format(Locale.ROOT, hour),
                        modifier = Modifier.offset(x = 4.dp, y = y - 7.dp).width(44.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = SG.TextSecondary.copy(alpha = 0.82f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .offset(x = leftGutter - 3.dp, y = y)
                        .width(fullWidth - leftGutter)
                        .height(1.dp)
                        .background(SG.TextSecondary.copy(alpha = 0.13f))
                )
            }

            // 空白处点按：按 15 分钟对齐，预填 30 分钟
            Box(
                modifier = Modifier
                    .offset(x = leftGutter, y = topPad)
                    .width(availableWidth)
                    .height(hourHeight * 24)
                    .pointerInput(day, dayStart) {
                        detectTapGestures { offset ->
                            val rawMinutes = ((offset.y / hourPx) * 60f).roundToInt()
                            val snapped = (rawMinutes / 15) * 15
                            val minute = snapped.coerceIn(0, 23 * 60 + 45)
                            val startAt = millisAtMinute(day, minute)
                            onTapGap(startAt, startAt + 30 * MINUTE_MS)
                        }
                    }
                    .semantics { contentDescription = "点按空白时间新增规划" }
            )

            // 规划卡片
            for (block in dayBlocks) {
                val segStart = max(block.startAt, dayStart)
                val segEnd = kotlin.math.min(block.endAt, dayEnd)
                val topHours = (segStart - dayStart) / 3_600_000f
                val heightHours = (segEnd - segStart) / 3_600_000f
                val cardTop = topPad + (topHours * 88f).dp
                val rawCardHeight = (heightHours * 88f).dp
                val cardHeight = if (rawCardHeight > 44.dp) rawCardHeight else 44.dp
                val layout = layouts[block.id] ?: continue
                val columnWidth = availableWidth / layout.columnCount
                val cardWidth = (columnWidth - 4.dp).coerceAtLeast(60.dp)
                val x = leftGutter + columnWidth * layout.column
                BlockTimelineCard(
                    block = block,
                    category = categories[block.categoryId],
                    dayStart = dayStart,
                    dayEnd = dayEnd,
                    highlighted = highlightedId == block.id,
                    compact = heightHours < 0.85f,
                    hourPx = hourPx,
                    onOpen = { onOpenBlock(block) },
                    onPreview = { newStart, newEnd -> onPreviewDrag(block, newStart, newEnd) },
                    modifier = Modifier
                        .offset(x = x, y = cardTop)
                        .width(cardWidth)
                        .height(cardHeight)
                )
            }

            // 当前时刻红线（仅今天）
            if (day == today && now in dayStart until dayEnd) {
                val minutes = (now - dayStart) / 60_000f
                val y = topPad + (minutes / 60f * 88f).dp
                Box(
                    modifier = Modifier
                        .offset(x = 1.dp, y = y - 10.dp)
                        .width(43.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(SG.Red)
                        .padding(vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(formatHm(now), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
                Box(
                    modifier = Modifier
                        .offset(x = leftGutter - 3.dp, y = y)
                        .width(fullWidth - leftGutter + 1.dp)
                        .height(1.7.dp)
                        .background(SG.Red)
                )
                Box(
                    modifier = Modifier
                        .offset(x = leftGutter - 7.dp, y = y - 4.dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(SG.Red)
                )
            }
        }
    }
}

@Composable
private fun BlockTimelineCard(
    block: TimeBlockEntity,
    category: CategoryEntity?,
    dayStart: Long,
    dayEnd: Long,
    highlighted: Boolean,
    compact: Boolean,
    hourPx: Float,
    onOpen: () -> Unit,
    onPreview: (Long, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val accent = when (block.status) {
        BlockStatus.AWAITING_CONFIRM -> SG.Life
        BlockStatus.FINISHED -> SG.TextTertiary
        else -> categoryColor(category)
    }
    var dragPx by remember(block.id) { mutableFloatStateOf(0f) }
    var resizePx by remember(block.id) { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var resizing by remember { mutableStateOf(false) }
    val quarterPx = hourPx / 4f
    val cardHeightPx = with(density) { 48.dp.toPx() }
    val shape = RoundedCornerShape(15.dp)
    val borderColor = when {
        highlighted -> SG.Primary
        block.status == BlockStatus.RUNNING -> SG.Primary
        block.status == BlockStatus.AWAITING_CONFIRM -> SG.Life
        else -> accent.copy(alpha = 0.60f)
    }
    val borderWidth = if (highlighted || block.status == BlockStatus.RUNNING) 2.dp else 1.dp
    val runDelta = dragging || resizing
    val targetScaleY = if (resizing) ((cardHeightPx + resizePx) / cardHeightPx).coerceAtLeast(0.3f) else 1f

    Box(
        modifier = modifier
            .graphicsLayer {
                translationY = if (dragging) dragPx else 0f
                scaleY = if (resizing) targetScaleY else 1f
                transformOrigin = TransformOrigin(0f, 0f)
                alpha = if (runDelta) 0.88f else 1f
            }
            .shadow(5.dp, shape, ambientColor = accent.copy(alpha = 0.20f), spotColor = Color(0x142A5CA8))
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        accent.copy(alpha = if (block.status == BlockStatus.FINISHED) 0.13f else 0.30f),
                        Color.White.copy(alpha = if (block.status == BlockStatus.FINISHED) 0.36f else 0.58f)
                    )
                )
            )
            .border(borderWidth, borderColor, shape)
            .clickable(onClick = onOpen)
            .pointerInput(block.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragging = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragPx += amount.y
                    },
                    onDragEnd = {
                        dragging = false
                        val quarters = (dragPx / quarterPx).roundToInt()
                        val deltaMs = quarters * 15 * MINUTE_MS
                        dragPx = 0f
                        if (deltaMs != 0L) onPreview(block.startAt + deltaMs, block.endAt + deltaMs)
                    },
                    onDragCancel = {
                        dragging = false
                        dragPx = 0f
                    }
                )
            }
            .semantics { contentDescription = "${block.title}，${formatHm(block.startAt)} 到 ${formatHm(block.endAt)}，${blockStatusLabel(block.status)}。长按拖动改开始时间，拖底边改时长，点按看详情" }
    ) {
        Row(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .heightIn(min = 44.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 7.dp, end = 6.dp, top = 5.dp, bottom = 4.dp)
            ) {
                Text(
                    block.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (block.status == BlockStatus.FINISHED) SG.TextSecondary else SG.TextPrimary,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
                if (!compact || true) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        buildString {
                            append(formatHm(block.startAt))
                            append("–")
                            append(formatHm(block.endAt))
                            if (epochDayOf(block.endAt) != epochDayOf(block.startAt)) append(" 次日")
                            if (block.status == BlockStatus.RUNNING) append(" · 进行中")
                            if (block.status == BlockStatus.AWAITING_CONFIRM) append(" · 待确认")
                            if (block.status == BlockStatus.PAUSED) append(" · 已暂停")
                            if (block.fixed) append(" · 固定")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (block.status == BlockStatus.RUNNING) SG.Primary else SG.TextSecondary,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        // 底边拖动手柄：调整结束时间
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(22.dp)
                .pointerInput(block.id) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            resizing = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            resizePx += amount
                        },
                        onDragEnd = {
                            resizing = false
                            val quarters = (resizePx / quarterPx).roundToInt()
                            val newEnd = max(block.startAt + 15 * MINUTE_MS, block.endAt + quarters * 15 * MINUTE_MS)
                            resizePx = 0f
                            if (newEnd != block.endAt) onPreview(block.startAt, newEnd)
                        },
                        onDragCancel = {
                            resizing = false
                            resizePx = 0f
                        }
                    )
                }
                .semantics { contentDescription = "拖动底边调整「${block.title}」时长" },
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .padding(bottom = 4.dp)
                    .width(26.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.38f))
            )
        }
    }
}
