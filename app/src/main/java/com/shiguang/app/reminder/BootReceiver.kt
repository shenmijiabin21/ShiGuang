package com.shiguang.app.reminder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.shiguang.app.ShiGuangApplication
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val supported = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
        if (action !in supported) return
        val app = context.applicationContext as? ShiGuangApplication ?: return
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                val summary = app.container.repository.rebuildAll("SYSTEM:$action")
                Log.i("ShiGuangBoot", "$action -> scheduled=${summary.scheduled}, missed=${summary.missed}, failed=${summary.failed}")
            } catch (t: Throwable) {
                Log.e("ShiGuangBoot", "rebuild failed", t)
            } finally {
                pending.finish()
            }
        }
    }
}
