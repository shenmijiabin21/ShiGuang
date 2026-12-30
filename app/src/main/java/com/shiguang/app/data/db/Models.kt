package com.shiguang.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: Long,
    val iconKey: String = "label",
    val sortOrder: Int = 0,
    val builtIn: Boolean = false
)

@Entity(
    tableName = "task_series",
    indices = [Index("createdAt")]
)
data class TaskSeriesEntity(
    @PrimaryKey val seriesId: String,
    val repeatType: String,
    val repeatDaysMask: Int = 0,
    val repeatAfterDays: Int = 1,
    val repeatMonthDay: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tasks",
    indices = [Index("plannedDate"), Index("seriesId"), Index("completed"), Index("categoryId")]
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String = "",
    val categoryId: String? = null,
    val priority: Int = 0,
    val pinned: Boolean = false,
    val plannedDate: Long? = null,
    val deadlineAt: Long? = null,
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val archived: Boolean = false,
    val skipped: Boolean = false,
    val seriesId: String? = null,
    val repeatType: String = "NONE",
    val repeatDaysMask: Int = 0,
    val repeatAfterDays: Int = 1,
    val repeatMonthDay: Int = 0,
    val generatedFromTaskId: String? = null,
    val generatedNextTaskId: String? = null,
    val completedSubtaskBackup: String? = null,
    val followUpEnabled: Boolean = false,
    val followUpMinutes: Int = 15,
    val followUpMax: Int = 3,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val version: Int = 1
)

@Entity(
    tableName = "subtasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("taskId")]
)
data class SubtaskEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val title: String,
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "reminders",
    indices = [
        Index("entityId"),
        Index("status"),
        Index("triggerAt"),
        Index("kind"),
        Index("originalTriggerAt")
    ]
)
data class ReminderEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val entityId: String,
    val triggerAt: Long,
    val originalTriggerAt: Long = triggerAt,
    val status: String = "PENDING",
    val version: Int = 1,
    val label: String = "",
    val firedAt: Long? = null,
    val notifyResult: String? = null,
    val permissionState: String? = null,
    val snoozeCount: Int = 0,
    val chainCount: Int = 0,
    val cancelReason: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reminder_logs",
    indices = [Index("reminderId"), Index("entityId"), Index("actualAt")]
)
data class ReminderLogEntity(
    @PrimaryKey val id: String,
    val reminderId: String?,
    val entityId: String?,
    val kind: String,
    val action: String,
    val plannedAt: Long?,
    val actualAt: Long,
    val result: String,
    val detail: String = ""
)

@Entity(
    tableName = "execution_logs",
    indices = [Index("at"), Index("entityId")]
)
data class ExecutionLogEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val title: String,
    val event: String,
    val at: Long,
    val plannedMs: Long? = null,
    val actualMs: Long? = null,
    val detail: String = ""
)

@Entity(tableName = "action_logs")
data class ActionLogEntity(
    @PrimaryKey val key: String,
    val at: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "time_blocks",
    indices = [Index("startAt"), Index("endAt"), Index("seriesId"), Index("linkedTaskId")]
)
data class TimeBlockEntity(
    @PrimaryKey val id: String,
    val title: String,
    val startAt: Long,
    val endAt: Long,
    val categoryId: String? = null,
    val linkedTaskId: String? = null,
    val fixed: Boolean = false,
    val status: String = "PLANNED",
    val version: Int = 1,
    val templateSourceId: String? = null,
    val templateOccurrenceKey: String? = null,
    val seriesId: String? = null,
    val repeatType: String = "NONE",
    val repeatDaysMask: Int = 0,
    val repeatOriginDate: Long? = null,
    val remindBeforeMinutes: Int = 0,
    val remindStart: Boolean = true,
    val remindEnd: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String = "CUSTOM", // WORKDAY / WEEKEND / CUSTOM
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "template_items",
    foreignKeys = [
        ForeignKey(
            entity = TemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("templateId")]
)
data class TemplateItemEntity(
    @PrimaryKey val id: String,
    val templateId: String,
    val title: String,
    val startMinute: Int,
    val durationMinutes: Int,
    val categoryId: String? = null,
    val fixed: Boolean = false,
    val remindBeforeMinutes: Int = 0,
    val remindStart: Boolean = true,
    val remindEnd: Boolean = true,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "timer_sessions",
    indices = [Index("status"), Index("mode"), Index("blockId"), Index("linkedTaskId")]
)
data class TimerSessionEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val title: String,
    val blockId: String? = null,
    val linkedTaskId: String? = null,
    val status: String = "RUNNING",
    val durationMs: Long,
    val remainingMs: Long = durationMs,
    val endAtEpochMs: Long? = null,
    val endAtElapsedMs: Long? = null,
    val startedElapsedMs: Long? = null,
    val bootId: Int? = null,
    val phase: String = "FOCUS",
    val round: Int = 0,
    val autoContinue: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null
)

@Entity(tableName = "countdown_days", indices = [Index("targetDate")])
data class CountdownDayEntity(
    @PrimaryKey val id: String,
    val title: String,
    val targetDate: Long,
    val yearlyRepeat: Boolean = false,
    val remindDaysBefore: Int = 0,
    val reminderMinute: Int = 9 * 60,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
