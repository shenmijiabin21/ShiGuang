package com.shiguang.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "shiguang_settings")

data class AppSettings(
    val defaultReminderMinute: Int = 9 * 60,
    val snoozeMinutes: Int = 10,
    val lockScreenPrivate: Boolean = false,
    val autoContinuePomodoro: Boolean = false,
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val pendingPromptTaskId: String? = null,
    val pendingAdjustBlockId: String? = null
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val defaultReminderMinute = intPreferencesKey("default_reminder_minute")
        val snoozeMinutes = intPreferencesKey("snooze_minutes")
        val lockScreenPrivate = booleanPreferencesKey("lock_screen_private")
        val autoContinuePomodoro = booleanPreferencesKey("auto_continue_pomodoro")
        val focusMinutes = intPreferencesKey("focus_minutes")
        val shortBreakMinutes = intPreferencesKey("short_break_minutes")
        val longBreakMinutes = intPreferencesKey("long_break_minutes")
        val pendingPromptTaskId = stringPreferencesKey("pending_prompt_task_id")
        val pendingAdjustBlockId = stringPreferencesKey("pending_adjust_block_id")
    }

    val flow: Flow<AppSettings> = context.settingsDataStore.data.map { p ->
        AppSettings(
            defaultReminderMinute = p[Keys.defaultReminderMinute] ?: (9 * 60),
            snoozeMinutes = (p[Keys.snoozeMinutes] ?: 10).coerceIn(1, 120),
            lockScreenPrivate = p[Keys.lockScreenPrivate] ?: false,
            autoContinuePomodoro = p[Keys.autoContinuePomodoro] ?: false,
            focusMinutes = (p[Keys.focusMinutes] ?: 25).coerceIn(5, 120),
            shortBreakMinutes = (p[Keys.shortBreakMinutes] ?: 5).coerceIn(1, 60),
            longBreakMinutes = (p[Keys.longBreakMinutes] ?: 15).coerceIn(5, 90),
            pendingPromptTaskId = p[Keys.pendingPromptTaskId]?.takeIf { it.isNotBlank() },
            pendingAdjustBlockId = p[Keys.pendingAdjustBlockId]?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { p ->
            val current = AppSettings(
                defaultReminderMinute = p[Keys.defaultReminderMinute] ?: (9 * 60),
                snoozeMinutes = p[Keys.snoozeMinutes] ?: 10,
                lockScreenPrivate = p[Keys.lockScreenPrivate] ?: false,
                autoContinuePomodoro = p[Keys.autoContinuePomodoro] ?: false,
                focusMinutes = p[Keys.focusMinutes] ?: 25,
                shortBreakMinutes = p[Keys.shortBreakMinutes] ?: 5,
                longBreakMinutes = p[Keys.longBreakMinutes] ?: 15,
                pendingPromptTaskId = p[Keys.pendingPromptTaskId]?.takeIf { it.isNotBlank() },
                pendingAdjustBlockId = p[Keys.pendingAdjustBlockId]?.takeIf { it.isNotBlank() }
            )
            val next = transform(current)
            p[Keys.defaultReminderMinute] = next.defaultReminderMinute.coerceIn(0, 1439)
            p[Keys.snoozeMinutes] = next.snoozeMinutes.coerceIn(1, 120)
            p[Keys.lockScreenPrivate] = next.lockScreenPrivate
            p[Keys.autoContinuePomodoro] = next.autoContinuePomodoro
            p[Keys.focusMinutes] = next.focusMinutes.coerceIn(5, 120)
            p[Keys.shortBreakMinutes] = next.shortBreakMinutes.coerceIn(1, 60)
            p[Keys.longBreakMinutes] = next.longBreakMinutes.coerceIn(5, 90)
            if (next.pendingPromptTaskId.isNullOrBlank()) p.remove(Keys.pendingPromptTaskId)
            else p[Keys.pendingPromptTaskId] = next.pendingPromptTaskId
            if (next.pendingAdjustBlockId.isNullOrBlank()) p.remove(Keys.pendingAdjustBlockId)
            else p[Keys.pendingAdjustBlockId] = next.pendingAdjustBlockId
        }
    }

    suspend fun setDefaultReminderMinute(minute: Int) = update { it.copy(defaultReminderMinute = minute) }
    suspend fun setSnoozeMinutes(minutes: Int) = update { it.copy(snoozeMinutes = minutes) }
    suspend fun setLockScreenPrivate(private: Boolean) = update { it.copy(lockScreenPrivate = private) }
    suspend fun setAutoContinuePomodoro(enabled: Boolean) = update { it.copy(autoContinuePomodoro = enabled) }
    suspend fun setPomodoroDurations(focus: Int, shortBreak: Int, longBreak: Int) =
        update { it.copy(focusMinutes = focus, shortBreakMinutes = shortBreak, longBreakMinutes = longBreak) }

    suspend fun setPendingPromptTask(taskId: String?) = update { it.copy(pendingPromptTaskId = taskId) }
    suspend fun setPendingAdjustBlock(blockId: String?) = update { it.copy(pendingAdjustBlockId = blockId) }
}
