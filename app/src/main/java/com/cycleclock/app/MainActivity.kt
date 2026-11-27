package com.cycleclock.app

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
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
    private lateinit var btnPickRingtone: Button

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val ringtoneLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                getSharedPreferences(LoopTimerService.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(LoopTimerService.KEY_RINGTONE_URI, uri.toString())
                    .apply()
                updateRingtoneLabel(uri)
            }
        }
    }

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
        btnPickRingtone = findViewById(R.id.btnPickRingtone)

        etMinutes.setText("1")
        etSeconds.setText("0")

        val prefs = getSharedPreferences(LoopTimerService.PREFS_NAME, Context.MODE_PRIVATE)
        val savedRingtone = prefs.getString(LoopTimerService.KEY_RINGTONE_URI, null)?.let { Uri.parse(it) }
        updateRingtoneLabel(savedRingtone)

        btnPickRingtone.setOnClickListener {
            val currentStr = prefs.getString(LoopTimerService.KEY_RINGTONE_URI, null)
            val currentUri = currentStr?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val pickerIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, currentUri)
            }
            ringtoneLauncher.launch(pickerIntent)
        }

        findViewById<Button>(R.id.btnPreset5m).setOnClickListener {
            etMinutes.setText("5"); etSeconds.setText("0")
        }
        findViewById<Button>(R.id.btnPreset15m).setOnClickListener {
            etMinutes.setText("15"); etSeconds.setText("0")
        }
        findViewById<Button>(R.id.btnMinus5m).setOnClickListener {
            val cur = (etMinutes.text.toString().toIntOrNull() ?: 15) - 5
            etMinutes.setText(cur.coerceAtLeast(1).toString())
        }
        findViewById<Button>(R.id.btnPlus5m).setOnClickListener {
            val cur = (etMinutes.text.toString().toIntOrNull() ?: 15) + 5
            etMinutes.setText(cur.coerceAtMost(999).toString())
        }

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

    private fun updateRingtoneLabel(uri: Uri?) {
        // Ringtone titles from RingtoneManager are localised by the system ("Predefinita",
        // "Par défaut"), so the label would change language with the phone. The display name of
        // the underlying file does not: use it, and keep the default explicit and in English.
        val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val title = when {
            uri == null || uri == defaultUri -> "Default Alarm"
            else -> ringtoneDisplayName(uri) ?: "Custom sound"
        }
        btnPickRingtone.text = "Ringtone: $title"
    }

    private fun ringtoneDisplayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val name = if (cursor.moveToFirst()) cursor.getString(0) else null
                name?.let { stripAudioExtension(it) }
            }
    } catch (_: Exception) {
        null
    }

    private fun stripAudioExtension(raw: String): String {
        val dot = raw.lastIndexOf('.')
        if (dot <= 0 || dot == raw.length - 1) return raw
        val ext = raw.substring(dot + 1).lowercase()
        val audioExts = setOf(
            "ogg", "oga", "mp3", "m4a", "wav", "flac", "aac", "opus", "amr", "mid", "midi", "3gp"
        )
        return if (ext in audioExts) raw.substring(0, dot) else raw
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
