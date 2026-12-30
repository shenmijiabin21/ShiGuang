package com.shiguang.app.ui.components

import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ripple
import androidx.compose.material3.ExperimentalMaterial3Api
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.data.db.SubtaskEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.domain.Priority
import com.shiguang.app.domain.RepeatType
import com.shiguang.app.domain.formatFriendlyDateTime
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.priorityLabel
import com.shiguang.app.domain.repeatTypeLabel
import com.shiguang.app.ui.theme.SG
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SwipeTaskRow(
    task: TaskEntity,
    category: CategoryEntity?,
    subtasks: List<SubtaskEntity>,
    nextReminderAt: Long?,
    now: Long,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    highlighted: Boolean = false,
    enableSwipe: Boolean = true,
    showBell: Boolean = true,
    onOpen: () -> Unit,
    onToggleComplete: () -> Unit,
    onBell: () -> Unit,
    onLongPress: () -> Unit,
    onSelectToggle: () -> Unit = {},
    onSnooze: () -> Unit = {},
    onReschedule: () -> Unit = {},
    onDelete: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val maxRight = with(density) { 88.dp.toPx() }
    val maxLeft = with(density) { 168.dp.toPx() }
    val offsetX = remember(task.id) { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(22.dp)
    val swipeEnabled = enableSwipe && !selectionMode
    val currentOffset = offsetX.value

    Box(modifier = modifier.fillMaxWidth()) {
        if (currentOffset > 0.5f) {
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .padding(end = 4.dp)
                    .clip(shape)
                    .background(SG.Primary.copy(alpha = 0.82f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .fillMaxHeight()
                        .clickable(role = Role.Button) {
                            scope.launch { offsetX.animateTo(0f, spring()) }
                            onSnooze()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                        Text("延后", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        } else if (currentOffset < -0.5f) {
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .clip(shape),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .fillMaxHeight()
                        .background(SG.Primary.copy(alpha = 0.86f))
                        .clickable(role = Role.Button) {
                            scope.launch { offsetX.animateTo(0f, spring()) }
                            onReschedule()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.EditCalendar, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                        Text("改期", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .fillMaxHeight()
                        .background(SG.Red.copy(alpha = 0.88f))
                        .clickable(role = Role.Button) {
                            scope.launch { offsetX.animateTo(0f, spring()) }
                            onDelete()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                        Text("删除", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        val topColor = when {
            selected -> SG.Primary.copy(alpha = 0.20f)
            highlighted -> SG.Primary.copy(alpha = 0.17f)
            else -> SG.GlassTop
        }
        val bottomColor = when {
            selected -> SG.Primary.copy(alpha = 0.12f)
            highlighted -> SG.Primary.copy(alpha = 0.08f)
            else -> SG.GlassBottom
        }
        val borderColor = when {
            selected -> SG.Primary.copy(alpha = 0.85f)
            highlighted -> SG.Primary.copy(alpha = 0.75f)
            else -> SG.GlassBorder
        }
        val cardModifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(currentOffset.roundToInt(), 0) }
            .shadow(6.dp, shape, ambientColor = Color(0x222A5CA8), spotColor = Color(0x102A5CA8))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(if (selected || highlighted) 1.5.dp else 1.dp, borderColor, shape)
            .then(
                if (swipeEnabled) Modifier.pointerInput(task.id, selectionMode) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                offsetX.snapTo((offsetX.value + dragAmount).coerceIn(-maxLeft, maxRight))
                            }
                        },
                        onDragEnd = {
                            scope.launch {
                                val target = when {
                                    offsetX.value > maxRight * 0.38f -> maxRight
                                    offsetX.value < -maxLeft * 0.34f -> -maxLeft
                                    else -> 0f
                                }
                                offsetX.animateTo(target, spring())
                            }
                        },
                        onDragCancel = {
                            scope.launch { offsetX.animateTo(0f, spring()) }
                        }
                    )
                } else Modifier
            )
            .then(
                if (selectionMode) {
                    Modifier.clickable(role = Role.Checkbox, onClick = onSelectToggle)
                } else {
                    Modifier.combinedClickable(
                        onClick = {
                            if (offsetX.value != 0f) scope.launch { offsetX.animateTo(0f, spring()) } else onOpen()
                        },
                        onLongClick = onLongPress
                    )
                }
            )

        Row(
            modifier = cardModifier.padding(start = 8.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val checkSelected = selectionMode && selected
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Checkbox,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 22.dp)
                    ) {
                        if (selectionMode) onSelectToggle() else onToggleComplete()
                    }
                    .semantics {
                        contentDescription = if (selectionMode) "选择 ${task.title}" else "完成 ${task.title}"
                    },
                contentAlignment = Alignment.Center
            ) {
                if (checkSelected) {
                    Box(
                        modifier = Modifier
                            .size(25.dp)
                            .clip(CircleShape)
                            .background(SG.Primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.34f))
                            .border(1.8.dp, SG.TextSecondary.copy(alpha = 0.68f), CircleShape)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f).padding(vertical = 2.dp)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (task.priority >= Priority.IMPORTANT) FontWeight.SemiBold else FontWeight.Medium,
                    color = SG.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                TaskMetaFlow(
                    task = task,
                    category = category,
                    subtasks = subtasks,
                    nextReminderAt = nextReminderAt,
                    now = now
                )
            }

            if (showBell && !selectionMode) {
                IconButton(
                    onClick = onBell,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = "编辑「${task.title}」的提醒" }
                ) {
                    Icon(
                        Icons.Rounded.NotificationsNone,
                        contentDescription = null,
                        tint = if (nextReminderAt != null) SG.Primary else SG.TextSecondary.copy(alpha = 0.72f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else if (selectionMode) {
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskMetaFlow(
    task: TaskEntity,
    category: CategoryEntity?,
    subtasks: List<SubtaskEntity>,
    nextReminderAt: Long?,
    now: Long,
    modifier: Modifier = Modifier
) {
    val catColor = categoryColor(category)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (task.priority >= Priority.IMPORTANT) {
            PillTag(priorityLabel(task.priority), if (task.priority == Priority.URGENT) SG.Red else SG.Life)
        }
        if (task.pinned) PillTag("置顶", SG.Primary)
        if (category != null) PillTag(category.name, catColor)
        if (subtasks.isNotEmpty()) {
            PillTag("子任务 ${subtasks.count { it.completed }}/${subtasks.size}", SG.TextSecondary)
        }
    }
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val deadline = task.deadlineAt
        val overdue = deadline != null && deadline < now && !task.completed
        val timeText = when {
            overdue -> "逾期 · 原截止 ${formatFriendlyDateTime(deadline!!)}"
            deadline != null -> "截止 ${formatFriendlyDateTime(deadline)}"
            nextReminderAt != null -> "提醒 ${formatFriendlyDateTime(nextReminderAt)}"
            task.repeatType != RepeatType.NONE -> repeatTypeLabel(task.repeatType)
            else -> null
        }
        if (timeText != null) {
            Icon(
                if (overdue) Icons.Rounded.Schedule else Icons.Rounded.NotificationsNone,
                contentDescription = null,
                tint = if (overdue) SG.Red else SG.TextSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                timeText,
                style = MaterialTheme.typography.bodySmall,
                color = if (overdue) SG.Red else SG.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (timeText != null && task.repeatType != RepeatType.NONE && nextReminderAt != null) {
            Text("· ${repeatTypeLabel(task.repeatType)}", style = MaterialTheme.typography.bodySmall, color = SG.TextTertiary)
        }
    }
}

@Composable
fun CompletedTaskRow(
    task: TaskEntity,
    completedLabel: String,
    onOpen: () -> Unit,
    onRestore: () -> Unit,
    onArchive: () -> Unit,
    modifier: Modifier = Modifier,
    archived: Boolean = false,
    onDelete: (() -> Unit)? = null
) {
    GlassRowCard(
        modifier = modifier.fillMaxWidth(),
        padding = PaddingValues(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(SG.Study.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = SG.Study, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpen)
                .padding(vertical = 4.dp)
        ) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyMedium,
                color = SG.TextSecondary,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(completedLabel, style = MaterialTheme.typography.bodySmall, color = SG.TextTertiary)
        }
        if (archived) {
            IconButton(onClick = onRestore, modifier = Modifier.size(44.dp).semantics { contentDescription = "恢复归档 ${task.title}" }) {
                Icon(Icons.Rounded.Restore, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(21.dp))
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(44.dp).semantics { contentDescription = "删除 ${task.title}" }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = SG.Red, modifier = Modifier.size(21.dp))
                }
            }
        } else {
            IconButton(onClick = onRestore, modifier = Modifier.size(44.dp).semantics { contentDescription = "恢复 ${task.title} 为待完成" }) {
                Icon(Icons.Rounded.Restore, contentDescription = null, tint = SG.Primary, modifier = Modifier.size(21.dp))
            }
            IconButton(onClick = onArchive, modifier = Modifier.size(44.dp).semantics { contentDescription = "归档 ${task.title}" }) {
                Icon(Icons.Rounded.Archive, contentDescription = null, tint = SG.TextSecondary, modifier = Modifier.size(21.dp))
            }
        }
    }
}
