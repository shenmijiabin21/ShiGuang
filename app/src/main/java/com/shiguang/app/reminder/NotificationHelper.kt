package com.shiguang.app.reminder

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shiguang.app.MainActivity
import com.shiguang.app.R
import com.shiguang.app.data.db.CountdownDayEntity
import com.shiguang.app.data.db.ReminderEntity
import com.shiguang.app.data.db.TaskEntity
import com.shiguang.app.data.db.TimeBlockEntity
import com.shiguang.app.data.db.TimerSessionEntity
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.PomodoroAdvance
import com.shiguang.app.domain.PomodoroPhase
import com.shiguang.app.domain.Priority
import com.shiguang.app.domain.ReminderKind
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.formatFriendlyDateTime
import com.shiguang.app.domain.formatFullDate
import com.shiguang.app.domain.formatHm
import com.shiguang.app.domain.phaseLabel
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class NotifyOutcome(
    val result: String,
    val channelId: String,
    val notificationId: Int
) {
    val posted: Boolean get() = result == "posted"
}

data class ChannelStatus(
    val id: String,
    val title: String,
    val description: String,
    val importance: Int,
    val enabled: Boolean
) {
    val importanceLabel: String
        get() = when (importance) {
            NotificationManager.IMPORTANCE_HIGH -> "高 · 响铃并弹出"
            NotificationManager.IMPORTANCE_DEFAULT -> "默认 · 响铃"
            NotificationManager.IMPORTANCE_LOW -> "低 · 静默"
            NotificationManager.IMPORTANCE_MIN -> "最低 · 静默"
            else -> "已关闭"
        }
}

class NotificationHelper(private val context: Context) {

    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun createChannels() {
        val normal = NotificationChannel(
            ReminderContract.CHANNEL_TODO,
            "普通待办",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "普通待办的到期提醒与稍后提醒"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        val important = NotificationChannel(
            ReminderContract.CHANNEL_IMPORTANT,
            "重要日程",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "重要待办、规划开始与结束提醒"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        val timerEnd = NotificationChannel(
            ReminderContract.CHANNEL_TIMER_END,
            "计时结束",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "倒计时归零、番茄阶段结束"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        val timerRunning = NotificationChannel(
            ReminderContract.CHANNEL_TIMER_RUNNING,
            "计时中",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "正在运行的倒计时与番茄钟，静默常驻"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannels(listOf(normal, important, timerEnd, timerRunning))
    }

    fun notificationsAllowed(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun channelAllowed(channelId: String): Boolean {
        val channel = manager.getNotificationChannel(channelId) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun channelStatuses(): List<ChannelStatus> {
        val metadata = listOf(
            ReminderContract.CHANNEL_TODO to ("普通待办" to "普通待办到期提醒、稍后提醒"),
            ReminderContract.CHANNEL_IMPORTANT to ("重要日程" to "重要/紧急待办、规划开始与结束"),
            ReminderContract.CHANNEL_TIMER_END to ("计时结束" to "倒计时、规划与番茄阶段结束"),
            ReminderContract.CHANNEL_TIMER_RUNNING to ("计时中" to "静默的进行中常驻通知")
        )
        return metadata.map { (id, pair) ->
            val ch = manager.getNotificationChannel(id)
            ChannelStatus(
                id = id,
                title = ch?.name?.toString() ?: pair.first,
                description = pair.second,
                importance = ch?.importance ?: NotificationManager.IMPORTANCE_NONE,
                enabled = ch != null && ch.importance != NotificationManager.IMPORTANCE_NONE
            )
        }
    }

    fun reminderNotificationId(reminderId: String): Int = "reminder:$reminderId".hashCode()
    fun ongoingNotificationId(sessionId: String): Int = "ongoing:$sessionId".hashCode()
    private fun summaryNotificationId(groupKey: String): Int = "summary:$groupKey".hashCode()

    fun cancelReminderNotification(reminderId: String) {
        val childId = reminderNotificationId(reminderId)
        val records = runCatching { manager.activeNotifications }.getOrElse { emptyArray() }
        val groupKey = records.firstOrNull { it.id == childId }?.notification?.group
        val remainingChildren = if (groupKey != null) {
            records.count {
                it.id != childId && it.notification.group == groupKey &&
                    (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
            }
        } else 0
        manager.cancel(childId)
        if (groupKey != null && remainingChildren == 0) {
            manager.cancel(summaryNotificationId(groupKey))
        }
        cleanupEmptyGroupSummaries()
    }

    /** 移除已经没有任何子通知的提醒分组摘要，避免操作或点按后留下空壳通知。 */
    fun cleanupEmptyGroupSummaries() {
        val records = runCatching { manager.activeNotifications }.getOrElse { return }
        val childGroups = records.mapNotNull { record ->
            val group = record.notification.group ?: return@mapNotNull null
            if (group.startsWith("shiguang.time.") &&
                (record.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
            ) group else null
        }.toSet()
        records.forEach { record ->
            val group = record.notification.group ?: return@forEach
            if (group.startsWith("shiguang.time.") &&
                (record.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0 &&
                group !in childGroups
            ) {
                manager.cancel(record.id)
            }
        }
    }

    fun cancelOngoingNotification(sessionId: String) {
        manager.cancel(ongoingNotificationId(sessionId))
    }

    private fun resultFor(channelId: String): String {
        if (!notificationsAllowed()) return "notifications_disabled"
        if (!channelAllowed(channelId)) return "channel_disabled"
        return "posted"
    }

    private fun post(id: Int, channelId: String, notification: Notification): NotifyOutcome {
        val pre = resultFor(channelId)
        if (pre != "posted") return NotifyOutcome(pre, channelId, id)
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            NotifyOutcome("posted", channelId, id)
        } catch (e: SecurityException) {
            NotifyOutcome("post_denied", channelId, id)
        } catch (e: Exception) {
            NotifyOutcome("post_failed:${e.javaClass.simpleName}", channelId, id)
        }
    }

    private fun applyPrivacy(builder: NotificationCompat.Builder, channelId: String, privacy: Boolean, contentIntent: PendingIntent) {
        if (privacy) {
            val publicVersion = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("拾光")
                .setContentText("有一项提醒")
                .setColor(PRIMARY)
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .build()
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            builder.setPublicVersion(publicVersion)
        } else {
            builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        }
    }

    private fun openAppIntent(
        tab: Int? = null,
        taskId: String? = null,
        blockId: String? = null,
        date: Long? = null,
        adjustBlockId: String? = null
    ): Intent {
        return Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (tab != null) putExtra(ReminderContract.EXTRA_OPEN_TAB, tab)
            if (taskId != null) putExtra(ReminderContract.EXTRA_OPEN_TASK_ID, taskId)
            if (blockId != null) putExtra(ReminderContract.EXTRA_OPEN_BLOCK_ID, blockId)
            if (date != null) putExtra(ReminderContract.EXTRA_OPEN_DATE, date)
            if (adjustBlockId != null) putExtra(ReminderContract.EXTRA_ADJUST_BLOCK_ID, adjustBlockId)
        }
    }

    private fun contentPendingIntent(key: String, intent: Intent): PendingIntent =
        PendingIntent.getActivity(
            context,
            ("content:$key").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun actionPendingIntent(
        reminderId: String,
        reminderVersion: Int,
        action: String
    ): PendingIntent {
        val data = Uri.Builder()
            .scheme("shiguang")
            .authority("action")
            .appendPath(reminderId)
            .appendPath(action)
            .appendPath(reminderVersion.toString())
            .build()
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            this.action = ReminderContract.ACTION_NOTIFICATION_ACTION
            this.data = data
            putExtra(ReminderContract.EXTRA_OWNER_ID, reminderId)
            putExtra(ReminderContract.EXTRA_EXPECTED_VERSION, reminderVersion.toLong())
            putExtra(ReminderContract.EXTRA_OWNER_IS_SESSION, false)
            putExtra(ReminderContract.EXTRA_NOTIFICATION_ACTION, action)
        }
        return PendingIntent.getBroadcast(
            context,
            ("act:$reminderId:$action:$reminderVersion").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun action(
        reminder: ReminderEntity,
        action: String,
        label: String
    ): NotificationCompat.Action = NotificationCompat.Action.Builder(
        R.drawable.ic_notification,
        label,
        actionPendingIntent(reminder.id, reminder.version, action)
    ).build()

    private fun postGrouped(reminder: ReminderEntity, channelId: String, builder: NotificationCompat.Builder): NotifyOutcome {
        val groupKey = "shiguang.time.${reminder.triggerAt / 60_000L}"
        builder.setGroup(groupKey)
        builder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
        val outcome = post(reminderNotificationId(reminder.id), channelId, builder.build())
        if (outcome.posted) {
            val summary = NotificationCompat.Builder(context, ReminderContract.CHANNEL_TODO)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(PRIMARY)
                .setContentTitle("拾光 · 到点提醒")
                .setContentText("展开查看并逐项处理")
                .setGroup(groupKey)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setAutoCancel(true)
                .setContentIntent(
                    contentPendingIntent("group:$groupKey", openAppIntent(tab = ReminderContract.TAB_TODAY))
                )
                .build()
            post(summaryNotificationId(groupKey), ReminderContract.CHANNEL_TODO, summary)
        }
        return outcome
    }

    fun notifyTask(
        reminder: ReminderEntity,
        task: TaskEntity,
        snoozeMinutes: Int,
        privacy: Boolean
    ): NotifyOutcome {
        val high = task.priority >= Priority.IMPORTANT
        val channelId = if (high) ReminderContract.CHANNEL_IMPORTANT else ReminderContract.CHANNEL_TODO
        val timeLabel = formatFriendlyDateTime(reminder.triggerAt)
        val deadlinePart = task.deadlineAt?.let { " · 截止 ${formatFriendlyDateTime(it)}" } ?: ""
        val baseText = if (reminder.snoozeCount > 0) {
            "稍后提醒（已延后 ${reminder.snoozeCount} 次）$deadlinePart"
        } else {
            "$timeLabel 提醒$deadlinePart"
        }
        val bigText = buildString {
            append(baseText)
            if (task.notes.isNotBlank()) append("\n").append(task.notes.take(180))
        }
        val openIntent = contentPendingIntent("task:${task.id}", openAppIntent(tab = ReminderContract.TAB_TODAY, taskId = task.id))
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle(task.title)
            .setContentText(baseText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(if (high) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setWhen(reminder.triggerAt)
            .setShowWhen(true)
            .setContentIntent(openIntent)
            .addAction(action(reminder, ReminderContract.ACT_COMPLETE, "完成"))
            .addAction(action(reminder, ReminderContract.ACT_SNOOZE, "稍后 $snoozeMinutes 分钟"))
            .addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_notification, "详情", openIntent).build()
            )
        applyPrivacy(builder, channelId, privacy, openIntent)
        return postGrouped(reminder, channelId, builder)
    }

    private fun blockRange(block: TimeBlockEntity): String {
        val startDay = LocalDate.ofEpochDay(com.shiguang.app.domain.epochDayOf(block.startAt))
        val endDay = LocalDate.ofEpochDay(com.shiguang.app.domain.epochDayOf(block.endAt))
        val suffix = if (endDay.isAfter(startDay)) "（次日）" else ""
        return "${formatHm(block.startAt)}–${formatHm(block.endAt)}$suffix"
    }

    fun notifyBlockPre(
        reminder: ReminderEntity,
        block: TimeBlockEntity,
        privacy: Boolean
    ): NotifyOutcome {
        val channelId = ReminderContract.CHANNEL_TODO
        val leadMinutes = ((block.startAt - reminder.triggerAt) / 60_000L).coerceAtLeast(1).toInt()
        val lead = if (leadMinutes >= 60 && leadMinutes % 60 == 0) "${leadMinutes / 60} 小时后" else "$leadMinutes 分钟后"
        val openIntent = contentPendingIntent(
            "blockpre:${block.id}",
            openAppIntent(
                tab = ReminderContract.TAB_PLAN,
                blockId = block.id,
                date = com.shiguang.app.domain.epochDayOf(block.startAt)
            )
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle("${lead}开始${block.title}")
            .setContentText("规划时间 ${blockRange(block)}，提前整理一下准备开始。")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${lead}开始「${block.title}」\n规划时间 ${blockRange(block)}，提前整理一下准备开始。"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setWhen(reminder.triggerAt)
            .setContentIntent(openIntent)
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_notification, "查看", openIntent
                ).build()
            )
            .addAction(action(reminder, ReminderContract.ACT_PRE_MUTE, "本次静音"))
        applyPrivacy(builder, channelId, privacy, openIntent)
        return postGrouped(reminder, channelId, builder)
    }

    fun notifyBlockStart(
        reminder: ReminderEntity,
        block: TimeBlockEntity,
        snoozeMinutes: Int,
        now: Long,
        privacy: Boolean
    ): NotifyOutcome {
        val channelId = ReminderContract.CHANNEL_IMPORTANT
        val openIntent = contentPendingIntent(
            "blockstart:${block.id}",
            openAppIntent(
                tab = ReminderContract.TAB_PLAN,
                blockId = block.id,
                date = com.shiguang.app.domain.epochDayOf(block.startAt)
            )
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle("${block.title} · ${blockRange(block)}")
            .setContentText("规划开始时间到了，准备好就记录投入时间。")
            .setStyle(NotificationCompat.BigTextStyle().bigText("规划开始时间到了。\n点击「开始执行」记录投入时间；「稍后提醒」不会移动时间块。"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setWhen(reminder.triggerAt)
            .setContentIntent(openIntent)
            .addAction(action(reminder, ReminderContract.ACT_BLOCK_START, "开始执行"))
            .addAction(action(reminder, ReminderContract.ACT_BLOCK_SKIP, "跳过"))
        if (now + snoozeMinutes * 60_000L < block.endAt) {
            builder.addAction(action(reminder, ReminderContract.ACT_BLOCK_START_SNOOZE, "稍后 $snoozeMinutes 分钟"))
        }
        applyPrivacy(builder, channelId, privacy, openIntent)
        return postGrouped(reminder, channelId, builder)
    }

    fun notifyBlockEnd(
        reminder: ReminderEntity,
        block: TimeBlockEntity,
        privacy: Boolean
    ): NotifyOutcome {
        val channelId = ReminderContract.CHANNEL_IMPORTANT
        val openIntent = contentPendingIntent(
            "blockend:${block.id}",
            openAppIntent(
                tab = ReminderContract.TAB_PLAN,
                blockId = block.id,
                date = com.shiguang.app.domain.epochDayOf(block.startAt)
            )
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle("${block.title}时间已到")
            .setContentText("规划 ${blockRange(block)} 已结束，请确认是否完成。")
            .setStyle(NotificationCompat.BigTextStyle().bigText("「${block.title}」的规划时间已到，等待你确认。\n不会自动完成待办；也可以延长 5 分钟或标记未完成。"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setWhen(reminder.triggerAt)
            .setContentIntent(openIntent)
            .addAction(action(reminder, ReminderContract.ACT_BLOCK_FINISH, "完成"))
            .addAction(action(reminder, ReminderContract.ACT_BLOCK_EXTEND, "延长 5 分钟"))
            .addAction(action(reminder, ReminderContract.ACT_BLOCK_UNFINISHED, "未完成"))
        applyPrivacy(builder, channelId, privacy, openIntent)
        return postGrouped(reminder, channelId, builder)
    }

    fun notifyCountdownEnd(
        reminder: ReminderEntity,
        session: TimerSessionEntity,
        privacy: Boolean
    ): NotifyOutcome {
        val channelId = ReminderContract.CHANNEL_TIMER_END
        val openIntent = contentPendingIntent(
            "timer:${session.id}",
            openAppIntent(tab = ReminderContract.TAB_TIMER)
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle("${session.title} · 计时结束")
            .setContentText("倒计时已归零，不自动完成关联待办。")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setWhen(reminder.triggerAt)
            .setContentIntent(openIntent)
            .addAction(action(reminder, ReminderContract.ACT_TIMER_REPLAY, "再来一次"))
            .addAction(action(reminder, ReminderContract.ACT_TIMER_CLOSE, "关闭"))
        applyPrivacy(builder, channelId, privacy, openIntent)
        return postGrouped(reminder, channelId, builder)
    }

    fun notifyPomodoroPhase(
        reminder: ReminderEntity,
        session: TimerSessionEntity,
        advance: PomodoroAdvance,
        autoContinuing: Boolean,
        focusMinutes: Int,
        shortBreakMinutes: Int,
        longBreakMinutes: Int,
        privacy: Boolean
    ): NotifyOutcome {
        val channelId = ReminderContract.CHANNEL_TIMER_END
        val openIntent = contentPendingIntent(
            "pomodoro:${session.id}",
            openAppIntent(tab = ReminderContract.TAB_TIMER)
        )
        val nextMinutes = (advance.nextDurationMs / 60_000L).toInt()
        val title: String
        val text: String
        if (advance.completedPhase == PomodoroPhase.FOCUS) {
            title = "专注结束"
            text = if (autoContinuing) "休息 $nextMinutes 分钟已自动开始。" else "休息 $nextMinutes 分钟，准备好后进入下一阶段。"
        } else {
            title = "休息结束"
            text = if (autoContinuing) "下一轮专注已自动开始。" else "开始下一轮 $focusMinutes 分钟专注吧。"
        }
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle("番茄钟 · $title")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setWhen(reminder.triggerAt)
            .setContentIntent(openIntent)
        if (autoContinuing) {
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_notification, "查看计时", openIntent).build()
            )
        } else {
            builder.addAction(action(reminder, ReminderContract.ACT_POMODORO_NEXT, "进入下一阶段"))
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_notification, "查看计时", openIntent).build()
            )
        }
        applyPrivacy(builder, channelId, privacy, openIntent)
        return postGrouped(reminder, channelId, builder)
    }

    fun notifyCountdownDay(
        reminder: ReminderEntity,
        day: CountdownDayEntity,
        nextTargetEpochDay: Long,
        daysFromToday: Long,
        privacy: Boolean
    ): NotifyOutcome {
        val channelId = if (daysFromToday <= 0) ReminderContract.CHANNEL_IMPORTANT else ReminderContract.CHANNEL_TODO
        val openIntent = contentPendingIntent(
            "day:${day.id}",
            openAppIntent(tab = ReminderContract.TAB_TIMER)
        )
        val title = if (daysFromToday <= 0) "就是今天：${day.title}" else "距${day.title}还有 $daysFromToday 天"
        val target = LocalDate.ofEpochDay(nextTargetEpochDay)
        val extra = if (day.yearlyRepeat) " · 每年重复" else ""
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle(title)
            .setContentText("目标日 ${target.year}年${target.monthValue}月${target.dayOfMonth}日$extra")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${title}\n目标日 ${target.year}年${target.monthValue}月${target.dayOfMonth}日$extra"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(if (daysFromToday <= 0) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setWhen(reminder.triggerAt)
            .setContentIntent(openIntent)
            .addAction(NotificationCompat.Action.Builder(R.drawable.ic_notification, "查看倒数日", openIntent).build())
        applyPrivacy(builder, channelId, privacy, openIntent)
        return postGrouped(reminder, channelId, builder)
    }

    fun notifyTest(
        reminder: ReminderEntity?,
        oneMinute: Boolean,
        privacy: Boolean
    ): NotifyOutcome {
        val channelId = ReminderContract.CHANNEL_IMPORTANT
        val openIntent = contentPendingIntent(
            "test:${reminder?.id ?: "immediate"}",
            openAppIntent(tab = ReminderContract.TAB_PROFILE)
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle("拾光提醒测试")
            .setContentText(if (oneMinute) "1 分钟锁屏提醒测试已送达" else "通知展示正常，点按查看提醒自检")
            .setStyle(NotificationCompat.BigTextStyle().bigText("拾光提醒测试\n${if (oneMinute) "1 分钟锁屏提醒测试已送达，说明回调可以工作。" else "通知展示正常。锁屏样式、声音与悬浮权限仍由系统控制。"}"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
        if (reminder != null) {
            builder.addAction(action(reminder, ReminderContract.ACT_DISMISS, "知道了"))
        }
        applyPrivacy(builder, channelId, privacy, openIntent)
        val id = if (reminder != null) reminderNotificationId(reminder.id) else "shiguang_immediate_test".hashCode()
        return post(id, channelId, builder.build())
    }

    fun notifyMissedSummary(titles: List<String>, privacy: Boolean): NotifyOutcome {
        if (titles.isEmpty()) return NotifyOutcome("empty", ReminderContract.CHANNEL_TODO, 0)
        val channelId = ReminderContract.CHANNEL_TODO
        val lines = titles.take(6).joinToString("\n") { "• $it" }
        val text = if (titles.size > 6) "$lines\n…以及另外 ${titles.size - 6} 项" else lines
        val openIntent = contentPendingIntent("missed", openAppIntent(tab = ReminderContract.TAB_TODAY))
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle("拾光 · 错过了 ${titles.size} 项提醒")
            .setContentText("打开拾光查看并重新安排")
            .setStyle(NotificationCompat.BigTextStyle().bigText("以下提醒在关机或系统限制期间未能按时送达：\n$text\n打开拾光查看并重新安排。"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
        applyPrivacy(builder, channelId, privacy, openIntent)
        return post("shiguang_missed_summary".hashCode(), channelId, builder.build())
    }

    fun notifyOngoingTimer(
        session: TimerSessionEntity,
        endAtEpoch: Long,
        privacy: Boolean,
        blockEndAt: Long? = null
    ): NotifyOutcome {
        val channelId = ReminderContract.CHANNEL_TIMER_RUNNING
        val openIntent = contentPendingIntent(
            "ongoing:${session.id}",
            openAppIntent(tab = ReminderContract.TAB_TIMER)
        )
        val text = when (session.mode) {
            TimerMode.PLAN -> "规划计时 · ${formatHm(blockEndAt ?: endAtEpoch)} 结束"
            TimerMode.POMODORO -> if (session.phase == PomodoroPhase.FOCUS) {
                "第 ${session.round + 1} 轮专注"
            } else {
                "第 ${session.round} 轮后 · ${phaseLabel(session.phase)}"
            }
            else -> "倒计时进行中 · ${formatHm(endAtEpoch)} 结束"
        }
        val data = Uri.Builder()
            .scheme("shiguang")
            .authority("action")
            .appendPath(session.id)
            .appendPath(ReminderContract.ACT_TIMER_TOGGLE)
            .appendPath(session.updatedAt.toString())
            .build()
        val toggleIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = ReminderContract.ACTION_NOTIFICATION_ACTION
            this.data = data
            putExtra(ReminderContract.EXTRA_OWNER_ID, session.id)
            putExtra(ReminderContract.EXTRA_EXPECTED_VERSION, session.updatedAt)
            putExtra(ReminderContract.EXTRA_OWNER_IS_SESSION, true)
            putExtra(ReminderContract.EXTRA_NOTIFICATION_ACTION, ReminderContract.ACT_TIMER_TOGGLE)
        }
        val togglePi = PendingIntent.getBroadcast(
            context,
            ("toggle:${session.id}:${session.updatedAt}").hashCode(),
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PRIMARY)
            .setContentTitle(session.title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(true)
            .setWhen(endAtEpoch)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setContentIntent(openIntent)
            .addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_notification, "暂停", togglePi).build()
            )
        applyPrivacy(builder, channelId, privacy, openIntent)
        return post(ongoingNotificationId(session.id), channelId, builder.build())
    }

    companion object {
        private const val PRIMARY = 0xFF1467FF.toInt()
    }
}
