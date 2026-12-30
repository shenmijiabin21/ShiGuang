package com.shiguang.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        CategoryEntity::class,
        TaskSeriesEntity::class,
        TaskEntity::class,
        SubtaskEntity::class,
        ReminderEntity::class,
        ReminderLogEntity::class,
        ExecutionLogEntity::class,
        ActionLogEntity::class,
        TimeBlockEntity::class,
        TemplateEntity::class,
        TemplateItemEntity::class,
        TimerSessionEntity::class,
        CountdownDayEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao
}
