package com.shiguang.app.domain

import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TaskEntity
import java.time.ZoneId
import java.util.Comparator

data class TodayProgress(
    val completed: Int,
    val total: Int,
    val completedIds: Set<String>,
    val totalIds: Set<String>
)

private fun TaskEntity.isVisibleForTodayStats(): Boolean = !archived && !skipped

private fun hasTaskReminderOnDay(
    taskId: String,
    reminders: List<ReminderEntity>,
    epochDay: Long,
    zone: ZoneId
): Boolean = reminders.any {
    it.entityId == taskId &&
        it.kind in ReminderKind.taskKinds &&
        it.status != ReminderStatus.CANCELLED &&
        epochDayOf(it.triggerAt, zone) == epochDay
}

/**
 * 今日进度分母：今日计划、今日截止、今日提醒以及今日已完成的待办实例去重之和。
 * 截止日在昨天或更早的历史逾期事项不进入分母。
 */
fun computeTodayProgress(
    tasks: List<TaskEntity>,
    reminders: List<ReminderEntity>,
    today: Long,
    now: Long,
    zone: ZoneId = defaultZone()
): TodayProgress {
    val totalIds = linkedSetOf<String>()
    val completedIds = linkedSetOf<String>()
    for (task in tasks) {
        if (!task.isVisibleForTodayStats()) continue
        val plannedToday = task.plannedDate == today
        val deadlineToday = task.deadlineAt?.let { epochDayOf(it, zone) == today } == true
        val remindedToday = hasTaskReminderOnDay(task.id, reminders, today, zone)
        val completedToday = task.completed && task.completedAt?.let { epochDayOf(it, zone) == today } == true
        if (plannedToday || deadlineToday || remindedToday || completedToday) {
            totalIds.add(task.id)
            if (task.completed) completedIds.add(task.id)
        }
    }
    return TodayProgress(completedIds.size, totalIds.size, completedIds, totalIds)
}

fun isTaskOverdue(task: TaskEntity, now: Long): Boolean =
    !task.completed && !task.archived && !task.skipped &&
        task.deadlineAt != null && task.deadlineAt < now

fun overdueTasks(tasks: List<TaskEntity>, now: Long): List<TaskEntity> =
    tasks.filter { isTaskOverdue(it, now) }
        .sortedWith(
            compareBy<TaskEntity> { it.deadlineAt ?: Long.MAX_VALUE }
                .thenByDescending { it.pinned }
                .thenByDescending { it.priority }
                .thenBy { it.createdAt }
        )

fun completedTodayTasks(
    tasks: List<TaskEntity>,
    today: Long,
    zone: ZoneId = defaultZone()
): List<TaskEntity> = tasks.filter {
    it.completed && !it.archived && !it.skipped &&
        it.completedAt?.let { at -> epochDayOf(at, zone) == today } == true
}.sortedByDescending { it.completedAt ?: 0L }

/** 今日清单候选：今日计划、今日截止、今日提醒，剔除已完成与已逾期。 */
fun todayActiveTasks(
    tasks: List<TaskEntity>,
    reminders: List<ReminderEntity>,
    today: Long,
    now: Long,
    zone: ZoneId = defaultZone()
): List<TaskEntity> {
    val candidates = tasks.filter { task ->
        if (task.completed || task.archived || task.skipped) return@filter false
        if (isTaskOverdue(task, now)) return@filter false
        val plannedToday = task.plannedDate == today
        val deadlineToday = task.deadlineAt?.let { epochDayOf(it, zone) == today } == true
        val remindedToday = hasTaskReminderOnDay(task.id, reminders, today, zone)
        plannedToday || deadlineToday || remindedToday
    }
    return sortTodayTasks(candidates, reminders, now)
}

fun nextTaskSortTime(
    task: TaskEntity,
    reminders: List<ReminderEntity>,
    now: Long
): Long? {
    val pendingReminder = reminders.asSequence()
        .filter {
            it.entityId == task.id &&
                it.kind in ReminderKind.taskKinds &&
                it.status in setOf(ReminderStatus.PENDING, ReminderStatus.SCHEDULED)
        }
        .map { it.triggerAt }
        .minOrNull()
    val deadline = task.deadlineAt?.takeIf { it >= now }
    return listOfNotNull(pendingReminder, deadline).minOrNull()
}

/** 无时间置顶在前；有时间按下次提醒/截止时间，同时间置顶优先、再按优先级；其余普通无时间在后。 */
fun sortTodayTasks(
    tasks: List<TaskEntity>,
    reminders: List<ReminderEntity>,
    now: Long
): List<TaskEntity> {
    val times = tasks.associate { it.id to nextTaskSortTime(it, reminders, now) }
    fun group(task: TaskEntity): Int = when {
        times[task.id] != null -> 1
        task.pinned -> 0
        else -> 2
    }
    return tasks.sortedWith(Comparator { a, b ->
        val ga = group(a)
        val gb = group(b)
        if (ga != gb) return@Comparator ga.compareTo(gb)
        if (ga == 1) {
            val ta = times[a.id] ?: Long.MAX_VALUE
            val tb = times[b.id] ?: Long.MAX_VALUE
            if (ta != tb) return@Comparator ta.compareTo(tb)
            if (a.pinned != b.pinned) return@Comparator if (a.pinned) -1 else 1
        }
        if (a.priority != b.priority) return@Comparator b.priority.compareTo(a.priority)
        a.createdAt.compareTo(b.createdAt)
    })
}

fun inboxUnscheduledTasks(tasks: List<TaskEntity>): List<TaskEntity> = tasks.filter {
    !it.completed && !it.archived && !it.skipped && it.plannedDate == null
}.sortedWith(compareByDescending<TaskEntity> { it.pinned }.thenByDescending { it.priority }.thenBy { it.createdAt })

/** 所有待办筛选（用于全部待办页）。 */
fun filterTasks(
    tasks: List<TaskEntity>,
    reminders: List<ReminderEntity>,
    filter: String,
    query: String,
    categoryId: String?,
    today: Long,
    now: Long,
    zone: ZoneId = defaultZone()
): List<TaskEntity> {
    val q = query.trim()
    val base = tasks.filter { task ->
        val matchesCategory = categoryId == null || task.categoryId == categoryId
        val matchesQuery = q.isEmpty() || task.title.contains(q, ignoreCase = true) || task.notes.contains(q, ignoreCase = true)
        matchesCategory && matchesQuery
    }
    val filtered = when (filter) {
        TaskFilter.INBOX -> base.filter { !it.completed && !it.archived && !it.skipped && it.plannedDate == null }
        TaskFilter.TODAY -> base.filter { !it.archived && !it.skipped && it.plannedDate == today }
        TaskFilter.FUTURE -> base.filter { !it.completed && !it.archived && !it.skipped && (it.plannedDate ?: Long.MIN_VALUE) > today }
        TaskFilter.OVERDUE -> base.filter { isTaskOverdue(it, now) }
        TaskFilter.COMPLETED -> base.filter { it.completed && !it.archived && !it.skipped }.sortedByDescending { it.completedAt ?: 0L }
        TaskFilter.ARCHIVED -> base.filter { it.archived }.sortedByDescending { it.updatedAt }
        else -> base.filter { !it.archived && !it.skipped }
    }
    if (filter == TaskFilter.COMPLETED || filter == TaskFilter.ARCHIVED) return filtered
    val active = filtered.filter { !it.completed }
    val done = filtered.filter { it.completed }.sortedByDescending { it.completedAt ?: 0L }
    val sortedActive = active.sortedWith(Comparator { a, b ->
        val ap = a.plannedDate
        val bp = b.plannedDate
        when {
            ap == null && bp != null -> 1
            ap != null && bp == null -> -1
            ap != null && bp != null && ap != bp -> ap.compareTo(bp)
            else -> {
                val at = nextTaskSortTime(a, reminders, now) ?: Long.MAX_VALUE
                val bt = nextTaskSortTime(b, reminders, now) ?: Long.MAX_VALUE
                if (at != bt) at.compareTo(bt)
                else if (a.pinned != b.pinned) (if (a.pinned) -1 else 1)
                else if (a.priority != b.priority) b.priority.compareTo(a.priority)
                else a.createdAt.compareTo(b.createdAt)
            }
        }
    })
    return sortedActive + done
}
