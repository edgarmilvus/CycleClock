package com.cycleclock.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == LoopTimerService.ACTION_ALARM_FIRED) {
            val serviceIntent = Intent(context, LoopTimerService::class.java).apply {
                action = LoopTimerService.ACTION_ALARM_FIRED
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }
    }
}
