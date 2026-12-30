package com.shiguang.app.reminder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.shiguang.app.MainActivity
import com.shiguang.app.ShiGuangApplication
import com.shiguang.app.domain.epochDayOf
import kotlinx.coroutines.launch

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ownerId = intent.getStringExtra(ReminderContract.EXTRA_OWNER_ID) ?: return
        val action = intent.getStringExtra(ReminderContract.EXTRA_NOTIFICATION_ACTION) ?: return
        val expectedVersion = intent.getLongExtra(ReminderContract.EXTRA_EXPECTED_VERSION, -1L)
        val ownerIsSession = intent.getBooleanExtra(ReminderContract.EXTRA_OWNER_IS_SESSION, false)
        if (expectedVersion < 0L) return
        val app = context.applicationContext as? ShiGuangApplication ?: return
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                val repo = app.container.repository
                val outcome = repo.handleNotificationAction(ownerId, expectedVersion, action, ownerIsSession)
                val adjustBlockId = outcome.launchAdjustBlockId
                if (adjustBlockId != null) {
                    val block = repo.dao.getBlock(adjustBlockId)
                    val launch = Intent(app, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(ReminderContract.EXTRA_OPEN_TAB, ReminderContract.TAB_PLAN)
                        putExtra(ReminderContract.EXTRA_OPEN_BLOCK_ID, adjustBlockId)
                        putExtra(ReminderContract.EXTRA_ADJUST_BLOCK_ID, adjustBlockId)
                        if (block != null) putExtra(ReminderContract.EXTRA_OPEN_DATE, epochDayOf(block.startAt))
                    }
                    app.startActivity(launch)
                }
            } catch (t: Throwable) {
                Log.e("ShiGuangAction", "handleNotificationAction failed", t)
            } finally {
                pending.finish()
            }
        }
    }
}
