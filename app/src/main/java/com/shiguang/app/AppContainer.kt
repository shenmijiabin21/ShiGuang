package com.shiguang.app

import android.content.Context
import androidx.room.Room
import com.shiguang.app.data.AppRepository
import com.shiguang.app.data.RepoCore
import com.shiguang.app.data.SettingsRepository
import com.shiguang.app.data.db.AppDatabase
import com.shiguang.app.reminder.AlarmScheduler
import com.shiguang.app.reminder.NotificationHelper

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: AppDatabase = Room.databaseBuilder(appContext, AppDatabase::class.java, "shiguang.db").build()
    val settings = SettingsRepository(appContext)
    val notifier = NotificationHelper(appContext).also { it.createChannels() }
    val scheduler = AlarmScheduler(appContext)
    val core = RepoCore(appContext, database, settings, notifier, scheduler)
    val repository = AppRepository(core)
}
