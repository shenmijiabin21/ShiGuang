package com.shiguang.app.reminder

object ReminderContract {
    const val ACTION_REMINDER = "com.shiguang.app.action.SHIGUANG_REMINDER"
    const val ACTION_NOTIFICATION_ACTION = "com.shiguang.app.action.SHIGUANG_NOTIFICATION_ACTION"

    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_EXPECTED_VERSION = "extra_expected_version"
    const val EXTRA_OWNER_ID = "extra_owner_id"
    const val EXTRA_OWNER_IS_SESSION = "extra_owner_is_session"
    const val EXTRA_NOTIFICATION_ACTION = "extra_notification_action"

    // 通知操作
    const val ACT_COMPLETE = "complete"
    const val ACT_SNOOZE = "snooze"
    const val ACT_DISMISS = "dismiss"
    const val ACT_PRE_MUTE = "pre_mute"
    const val ACT_BLOCK_START = "block_start"
    const val ACT_BLOCK_START_SNOOZE = "block_start_snooze"
    const val ACT_BLOCK_SKIP = "block_skip"
    const val ACT_BLOCK_FINISH = "block_finish"
    const val ACT_BLOCK_EXTEND = "block_extend"
    const val ACT_BLOCK_UNFINISHED = "block_unfinished"
    const val ACT_TIMER_REPLAY = "timer_replay"
    const val ACT_TIMER_CLOSE = "timer_close"
    const val ACT_POMODORO_NEXT = "pomodoro_next"
    const val ACT_TIMER_TOGGLE = "timer_toggle"

    // 通知渠道
    const val CHANNEL_TODO = "todo_normal"
    const val CHANNEL_IMPORTANT = "schedule_important"
    const val CHANNEL_TIMER_END = "timer_end"
    const val CHANNEL_TIMER_RUNNING = "timer_running"

    // 打开页面的 Intent extras
    const val EXTRA_OPEN_TAB = "extra_open_tab"
    const val EXTRA_OPEN_TASK_ID = "extra_open_task_id"
    const val EXTRA_OPEN_BLOCK_ID = "extra_open_block_id"
    const val EXTRA_OPEN_DATE = "extra_open_date"
    const val EXTRA_ADJUST_BLOCK_ID = "extra_adjust_block_id"
    const val EXTRA_OPEN_TIMER_SECTION = "extra_open_timer_section"

    const val TAB_TODAY = 0
    const val TAB_PLAN = 1
    const val TAB_TIMER = 3
    const val TAB_PROFILE = 4
}
