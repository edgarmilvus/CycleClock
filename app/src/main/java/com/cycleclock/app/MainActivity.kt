package com.cycleclock.app

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var tvCountdown: TextView
    private lateinit var tvStatus: TextView
    private lateinit var etMinutes: EditText
    private lateinit var etSeconds: EditText

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val ticker = object : Runnable {
        override fun run() {
            refreshDisplay()
            handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvCountdown = findViewById(R.id.tvCountdown)
        tvStatus = findViewById(R.id.tvStatus)
        etMinutes = findViewById(R.id.etMinutes)
        etSeconds = findViewById(R.id.etSeconds)

        etMinutes.setText("1")
        etSeconds.setText("0")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        findViewById<Button>(R.id.btnStartLoop).setOnClickListener {
            ensureExactAlarmPermission()
            val mins = etMinutes.text.toString().toLongOrNull() ?: 1L
            val secs = etSeconds.text.toString().toLongOrNull() ?: 0L
            val totalSec = (mins * 60L + secs).coerceAtLeast(5L)

            val intent = Intent(this, LoopTimerService::class.java).apply {
                action = LoopTimerService.ACTION_START
                putExtra(LoopTimerService.EXTRA_DURATION_SEC, totalSec)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }

        findViewById<Button>(R.id.btnStopRestart).setOnClickListener {
            startService(Intent(this, LoopTimerService::class.java).apply {
                action = LoopTimerService.ACTION_STOP_AND_RESTART
            })
        }

        findViewById<Button>(R.id.btnStopAll).setOnClickListener {
            startService(Intent(this, LoopTimerService::class.java).apply {
                action = LoopTimerService.ACTION_STOP_ALL
            })
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun ensureExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(AlarmManager::class.java)
            if (!am.canScheduleExactAlarms()) {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
    }

    private fun refreshDisplay() {
        val prefs = getSharedPreferences(LoopTimerService.PREFS_NAME, Context.MODE_PRIVATE)
        val running = prefs.getBoolean(LoopTimerService.KEY_IS_RUNNING, false)
        val ringing = prefs.getBoolean(LoopTimerService.KEY_IS_RINGING, false)
        val cycle = prefs.getInt(LoopTimerService.KEY_CYCLE_COUNT, 1)
        val durationSec = prefs.getLong(LoopTimerService.KEY_DURATION_SEC, 60L)

        if (ringing) {
            tvCountdown.text = "00:00"
            tvStatus.text = "ALARM RINGING · Cycle #$cycle Complete"
        } else if (running) {
            val target = prefs.getLong(LoopTimerService.KEY_TARGET_ELAPSED, 0L)
            val leftSec = ((target - SystemClock.elapsedRealtime()).coerceAtLeast(0L) + 999L) / 1000L
            tvCountdown.text = String.format("%02d:%02d", leftSec / 60, leftSec % 60)
            tvStatus.text = "Cycle #$cycle Running · Lock-Screen Ready"
        } else {
            tvCountdown.text = String.format("%02d:%02d", durationSec / 60, durationSec % 60)
            tvStatus.text = "Ready · Set interval and tap Start"
        }
    }
}
