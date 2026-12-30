package com.shiguang.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.shiguang.app.ShiGuangApplication
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getStringExtra(ReminderContract.EXTRA_REMINDER_ID) ?: return
        val expectedVersion = intent.getIntExtra(ReminderContract.EXTRA_EXPECTED_VERSION, -1)
        if (expectedVersion < 0) return
        val app = context.applicationContext as? ShiGuangApplication ?: return
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                app.container.repository.handleReminder(reminderId, expectedVersion)
            } catch (t: Throwable) {
                Log.e("ShiGuangReminder", "handleReminder failed", t)
            } finally {
                pending.finish()
            }
        }
    }
}
