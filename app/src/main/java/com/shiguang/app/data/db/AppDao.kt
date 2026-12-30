package com.shiguang.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {

    // ---------------- 分类 ----------------
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getCategories(): List<CategoryEntity>

    @Upsert
    suspend fun upsertCategory(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: String)

    @Query("UPDATE tasks SET categoryId = NULL, updatedAt = :now WHERE categoryId = :categoryId")
    suspend fun moveTasksToUncategorized(categoryId: String, now: Long)

    // ---------------- 待办与子任务 ----------------
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    suspend fun getTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTask(id: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE seriesId = :seriesId")
    suspend fun getTasksInSeries(seriesId: String): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE generatedFromTaskId = :taskId")
    suspend fun getGeneratedNextTasks(taskId: String): List<TaskEntity>

    @Upsert
    suspend fun upsertTask(task: TaskEntity)

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Delete
    suspend fun deleteTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTaskById(id: String)

    @Query("SELECT * FROM subtasks ORDER BY taskId, sortOrder ASC, id ASC")
    fun observeSubtasks(): Flow<List<SubtaskEntity>>

    @Query("SELECT * FROM subtasks WHERE taskId = :taskId ORDER BY sortOrder ASC, id ASC")
    suspend fun getSubtasks(taskId: String): List<SubtaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubtasks(items: List<SubtaskEntity>)

    @Upsert
    suspend fun upsertSubtask(item: SubtaskEntity)

    @Query("DELETE FROM subtasks WHERE taskId = :taskId")
    suspend fun deleteSubtasksForTask(taskId: String)

    // ---------------- 重复规则 ----------------
    @Query("SELECT * FROM task_series WHERE seriesId = :seriesId LIMIT 1")
    suspend fun getSeries(seriesId: String): TaskSeriesEntity?

    @Upsert
    suspend fun upsertSeries(series: TaskSeriesEntity)

    @Query("DELETE FROM task_series WHERE seriesId = :seriesId")
    suspend fun deleteSeries(seriesId: String)

    // ---------------- 提醒与日志 ----------------
    @Query("SELECT * FROM reminders ORDER BY triggerAt ASC")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY triggerAt ASC")
    suspend fun getAllReminders(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getReminder(id: String): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE entityId = :entityId ORDER BY triggerAt ASC")
    suspend fun getRemindersForEntity(entityId: String): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE kind = :kind OR kind = :secondKind ORDER BY triggerAt ASC")
    suspend fun getRemindersByKinds(kind: String, secondKind: String): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE status IN ('PENDING', 'SCHEDULED') ORDER BY triggerAt ASC")
    suspend fun getActiveReminders(): List<ReminderEntity>

    @Upsert
    suspend fun upsertReminder(reminder: ReminderEntity)

    @Upsert
    suspend fun upsertReminders(items: List<ReminderEntity>)

    @Query("DELETE FROM reminders WHERE entityId = :entityId")
    suspend fun deleteRemindersForEntity(entityId: String)

    @Query("SELECT * FROM reminder_logs ORDER BY actualAt DESC LIMIT :limit")
    fun observeReminderLogs(limit: Int = 200): Flow<List<ReminderLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminderLog(log: ReminderLogEntity)

    @Query("SELECT * FROM execution_logs ORDER BY at DESC LIMIT :limit")
    fun observeExecutionLogs(limit: Int = 200): Flow<List<ExecutionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExecutionLog(log: ExecutionLogEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun claimAction(log: ActionLogEntity): Long

    // ---------------- 时间规划 ----------------
    @Query("SELECT * FROM time_blocks ORDER BY startAt ASC")
    fun observeBlocks(): Flow<List<TimeBlockEntity>>

    @Query("SELECT * FROM time_blocks ORDER BY startAt ASC")
    suspend fun getBlocks(): List<TimeBlockEntity>

    @Query("SELECT * FROM time_blocks WHERE id = :id LIMIT 1")
    suspend fun getBlock(id: String): TimeBlockEntity?

    @Query("SELECT * FROM time_blocks WHERE seriesId = :seriesId ORDER BY startAt ASC")
    suspend fun getBlocksInSeries(seriesId: String): List<TimeBlockEntity>

    @Query("SELECT * FROM time_blocks WHERE linkedTaskId = :taskId ORDER BY startAt ASC")
    suspend fun getBlocksForTask(taskId: String): List<TimeBlockEntity>

    @Upsert
    suspend fun upsertBlock(block: TimeBlockEntity)

    @Upsert
    suspend fun upsertBlocks(items: List<TimeBlockEntity>)

    @Query("DELETE FROM time_blocks WHERE id = :id")
    suspend fun deleteBlockById(id: String)

    // ---------------- 模板 ----------------
    @Query("SELECT * FROM templates ORDER BY kind ASC, createdAt ASC")
    fun observeTemplates(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE id = :id LIMIT 1")
    suspend fun getTemplate(id: String): TemplateEntity?

    @Query("SELECT * FROM template_items ORDER BY templateId, sortOrder ASC, startMinute ASC")
    fun observeTemplateItems(): Flow<List<TemplateItemEntity>>

    @Query("SELECT * FROM template_items WHERE templateId = :templateId ORDER BY sortOrder ASC, startMinute ASC")
    suspend fun getTemplateItems(templateId: String): List<TemplateItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: TemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplateItems(items: List<TemplateItemEntity>)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteTemplateById(id: String)

    // ---------------- 计时 ----------------
    @Query("SELECT * FROM timer_sessions ORDER BY createdAt DESC")
    fun observeTimerSessions(): Flow<List<TimerSessionEntity>>

    @Query("SELECT * FROM timer_sessions ORDER BY createdAt DESC")
    suspend fun getTimerSessions(): List<TimerSessionEntity>

    @Query("SELECT * FROM timer_sessions WHERE id = :id LIMIT 1")
    suspend fun getTimerSession(id: String): TimerSessionEntity?

    @Query("SELECT * FROM timer_sessions WHERE blockId = :blockId ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestPlanSession(blockId: String): TimerSessionEntity?

    @Query("SELECT * FROM timer_sessions WHERE mode = 'POMODORO' ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestPomodoro(): TimerSessionEntity?

    @Query("SELECT * FROM timer_sessions WHERE mode = 'COUNTDOWN' AND title = :title ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLastCountdownByTitle(title: String): TimerSessionEntity?

    @Upsert
    suspend fun upsertTimerSession(session: TimerSessionEntity)

    @Query("DELETE FROM timer_sessions WHERE id = :id")
    suspend fun deleteTimerSession(id: String)

    // ---------------- 倒数日 ----------------
    @Query("SELECT * FROM countdown_days ORDER BY targetDate ASC, createdAt ASC")
    fun observeCountdownDays(): Flow<List<CountdownDayEntity>>

    @Query("SELECT * FROM countdown_days ORDER BY targetDate ASC, createdAt ASC")
    suspend fun getCountdownDays(): List<CountdownDayEntity>

    @Query("SELECT * FROM countdown_days WHERE id = :id LIMIT 1")
    suspend fun getCountdownDay(id: String): CountdownDayEntity?

    @Upsert
    suspend fun upsertCountdownDay(day: CountdownDayEntity)

    @Query("DELETE FROM countdown_days WHERE id = :id")
    suspend fun deleteCountdownDay(id: String)
}
