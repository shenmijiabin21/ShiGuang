package com.shiguang.app.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import com.shiguang.app.data.db.ActionLogEntity
import com.shiguang.app.data.db.AppDao
import com.shiguang.app.data.db.AppDatabase
import com.shiguang.app.data.db.ExecutionLogEntity
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.ReminderLogEntity
import com.shiguang.app.domain.ReminderStatus
import com.shiguang.app.domain.formatDateTimeSeconds
import com.shiguang.app.reminder.AlarmScheduler
import com.shiguang.app.reminder.NotificationHelper
import com.shiguang.app.reminder.ScheduleOutcome
import java.util.UUID

/**
 * 提醒、日志与调度基础设施。页面、通知接收器和快捷操作最终都调用同一套业务仓库。
 */
class RepoCore(
    val context: Context,
    val db: AppDatabase,
    val settings: SettingsRepository,
    val notifier: NotificationHelper,
    val scheduler: AlarmScheduler
) {
    val dao: AppDao = db.appDao()

    fun newId(): String = UUID.randomUUID().toString()
    fun now(): Long = System.currentTimeMillis()
    fun elapsedNow(): Long = SystemClock.elapsedRealtime()

    fun bootCount(): Int {
        return runCatching {
            AndroidSettings.Global.getInt(context.contentResolver, AndroidSettings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1)
    }

    /** 登记一条未来提醒；结果写入实体和日志，失败保留 PENDING 等待下次对账重试。 */
    suspend fun registerReminder(reminder: ReminderEntity): ScheduleOutcome {
        val outcome = scheduler.schedule(reminder)
        val notificationsOn = notifier.notificationsAllowed()
        val exact = scheduler.canScheduleExact()
        val updated = reminder.copy(
            status = if (outcome.success) ReminderStatus.SCHEDULED else ReminderStatus.PENDING,
            permissionState = "notifications_${if (notificationsOn) "on" else "off"};exact_${if (exact) "on" else "off"}",
            updatedAt = now()
        )
        dao.upsertReminder(updated)
        logReminder(
            reminder = updated,
            action = "SCHEDULE",
            result = outcome.result,
            detail = "计划 ${formatDateTimeSeconds(reminder.triggerAt)}；通知${if (notificationsOn) "已开启" else "未开启"}；精确闹钟${if (outcome.exact) "已使用" else "未使用"}"
        )
        return outcome
    }

    suspend fun cancelReminder(
        reminder: ReminderEntity,
        reason: String,
        cancelNotification: Boolean = false
    ): ReminderEntity? {
        if (reminder.status != ReminderStatus.PENDING && reminder.status != ReminderStatus.SCHEDULED) {
            if (cancelNotification) notifier.cancelReminderNotification(reminder.id)
            return null
        }
        scheduler.cancel(reminder)
        val updated = reminder.copy(
            status = ReminderStatus.CANCELLED,
            cancelReason = reason,
            version = reminder.version + 1,
            updatedAt = now()
        )
        dao.upsertReminder(updated)
        logReminder(updated, "CANCEL", reason, detail = "撤销原计划 ${formatDateTimeSeconds(reminder.triggerAt)}")
        if (cancelNotification) notifier.cancelReminderNotification(reminder.id)
        return updated
    }

    /** 取消某对象的所有活动提醒，返回被取消的原始提醒（供随后取消通知）。 */
    suspend fun cancelActiveForEntity(
        entityId: String,
        reason: String,
        kinds: Set<String>? = null,
        cancelNotifications: Boolean = false
    ): List<ReminderEntity> {
        val all = dao.getRemindersForEntity(entityId)
        val result = mutableListOf<ReminderEntity>()
        for (rem in all) {
            if (kinds != null && rem.kind !in kinds) continue
            if (rem.status == ReminderStatus.PENDING || rem.status == ReminderStatus.SCHEDULED) {
                cancelReminder(rem, reason, cancelNotifications)
                result.add(rem)
            } else if (cancelNotifications) {
                notifier.cancelReminderNotification(rem.id)
            }
        }
        return result
    }

    suspend fun logReminder(
        reminder: ReminderEntity?,
        action: String,
        result: String,
        detail: String = "",
        plannedAt: Long? = reminder?.triggerAt,
        actualAt: Long = now(),
        reminderId: String? = reminder?.id,
        entityId: String? = reminder?.entityId,
        kind: String = reminder?.kind ?: "TEST"
    ) {
        dao.insertReminderLog(
            ReminderLogEntity(
                id = newId(),
                reminderId = reminderId,
                entityId = entityId,
                kind = kind,
                action = action,
                plannedAt = plannedAt,
                actualAt = actualAt,
                result = result,
                detail = detail
            )
        )
    }

    suspend fun logExecution(
        entityType: String,
        entityId: String,
        title: String,
        event: String,
        at: Long = now(),
        plannedMs: Long? = null,
        actualMs: Long? = null,
        detail: String = ""
    ) {
        dao.insertExecutionLog(
            ExecutionLogEntity(
                id = newId(),
                entityType = entityType,
                entityId = entityId,
                title = title,
                event = event,
                at = at,
                plannedMs = plannedMs,
                actualMs = actualMs,
                detail = detail
            )
        )
    }

    /** 每个通知动作只允许处理一次；即使旧通知被快速双击也不会重复执行。 */
    suspend fun claimAction(ownerId: String, action: String, expectedVersion: Long): Boolean {
        val key = "$ownerId:$action:$expectedVersion"
        return dao.claimAction(ActionLogEntity(key, now())) != -1L
    }
}
