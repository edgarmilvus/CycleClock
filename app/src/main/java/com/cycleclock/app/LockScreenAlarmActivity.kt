package com.cycleclock.app

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class LockScreenAlarmActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Show directly over the Android lock screen & turn the display on
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_lock_screen_alarm)

        val cycleNumber = intent.getIntExtra(LoopTimerService.EXTRA_CYCLE_COUNT, 1)
        val durationSec = intent.getLongExtra(LoopTimerService.EXTRA_DURATION_SEC, 60L)

        val titleView = findViewById<TextView>(R.id.tvAlarmTitle)
        val subtitleView = findViewById<TextView>(R.id.tvAlarmSubtitle)
        val btnStopRestart = findViewById<Button>(R.id.btnStopAndRestart)
        val btnStopOnly = findViewById<Button>(R.id.btnStopOnly)

        val formatted = formatDuration(durationSec)
        titleView.text = "Cycle #$cycleNumber Complete"
        subtitleView.text = "Tap below to stop alarm and restart $formatted without unlocking"
        btnStopRestart.text = "STOP ALARM & RESTART $formatted"

        btnStopRestart.setOnClickListener {
            val restartIntent = Intent(this, LoopTimerService::class.java).apply {
                action = LoopTimerService.ACTION_STOP_AND_RESTART
            }
            startService(restartIntent)
            finish()
        }

        btnStopOnly.setOnClickListener {
            val stopIntent = Intent(this, LoopTimerService::class.java).apply {
                action = LoopTimerService.ACTION_STOP_ALL
            }
            startService(stopIntent)
            finish()
        }
    }

    private fun formatDuration(totalSec: Long): String {
        val mins = totalSec / 60
        val secs = totalSec % 60
        return String.format("%02d:%02d", mins, secs)
    }
}
