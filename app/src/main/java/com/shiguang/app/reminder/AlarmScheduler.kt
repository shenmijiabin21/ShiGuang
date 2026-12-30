package com.shiguang.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.shiguang.app.data.db.ReminderEntity

data class ScheduleOutcome(
    val success: Boolean,
    val exact: Boolean,
    val usedFallback: Boolean,
    val result: String
)

class AlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    /**
     * 每个提醒使用实例 ID、事件类型、提醒 ID 和版本构造唯一 Intent URI；
     * 不可只用 extras 区分不同提醒。
     */
    fun reminderPendingIntent(reminder: ReminderEntity): PendingIntent {
        val data: Uri = Uri.Builder()
            .scheme("shiguang")
            .authority("reminder")
            .appendPath(reminder.kind)
            .appendPath(reminder.id)
            .appendPath(reminder.version.toString())
            .build()
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderContract.ACTION_REMINDER
            this.data = data
            putExtra(ReminderContract.EXTRA_REMINDER_ID, reminder.id)
            putExtra(ReminderContract.EXTRA_EXPECTED_VERSION, reminder.version)
        }
        return PendingIntent.getBroadcast(
            context,
            ("r:${reminder.id}").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun cancel(reminder: ReminderEntity) {
        runCatching { alarmManager.cancel(reminderPendingIntent(reminder)) }
    }

    fun schedule(reminder: ReminderEntity): ScheduleOutcome {
        val pendingIntent = reminderPendingIntent(reminder)
        val triggerAt = reminder.triggerAt
        if (triggerAt <= System.currentTimeMillis() - 2_000L) {
            return ScheduleOutcome(false, false, false, "time_already_passed")
        }
        val wantExact = canScheduleExact()
        if (wantExact) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                return ScheduleOutcome(true, true, false, "exact")
            } catch (_: SecurityException) {
                // 精确闹钟授权可能在调度瞬间被撤销，降级为非精确提醒。
            } catch (_: Exception) {
                // 某些厂商 ROM 对高密度闹钟抛出异常，继续尝试非精确降级。
            }
        }
        return try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            ScheduleOutcome(
                success = true,
                exact = false,
                usedFallback = wantExact,
                result = if (wantExact) "exact_denied_fallback_inexact" else "inexact_exact_not_granted"
            )
        } catch (e: Exception) {
            ScheduleOutcome(false, false, wantExact, "schedule_failed:${e.javaClass.simpleName}")
        }
    }
}
