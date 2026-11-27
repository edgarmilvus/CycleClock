package com.cycleclock.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.CountDownTimer
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat

class LoopTimerService : Service() {

    companion object {
        const val CHANNEL_RUNNING = "cycleclock_running"
        const val CHANNEL_ALARM = "cycleclock_alarm_v1"
        const val NOTIF_ID = 1042

        const val ACTION_START = "com.cycleclock.ACTION_START"
        const val ACTION_ALARM_FIRED = "com.cycleclock.ACTION_ALARM_FIRED"
        const val ACTION_STOP_AND_RESTART = "com.cycleclock.ACTION_STOP_AND_RESTART"
        const val ACTION_STOP_ALL = "com.cycleclock.ACTION_STOP_ALL"

        const val EXTRA_DURATION_SEC = "extra_duration_sec"
        const val EXTRA_CYCLE_COUNT = "extra_cycle_count"
        const val PREFS_NAME = "cycleclock_prefs"
        const val KEY_DURATION_SEC = "duration_sec"
        const val KEY_CYCLE_COUNT = "cycle_count"
        const val KEY_IS_RUNNING = "is_running"
        const val KEY_IS_RINGING = "is_ringing"
        const val KEY_TARGET_ELAPSED = "target_elapsed"
        const val KEY_RINGTONE_URI = "ringtone_uri"
    }

    private var mediaPlayer: MediaPlayer? = null
    private var uiTicker: CountDownTimer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        when (intent?.action) {
            ACTION_START -> {
                val sec = intent.getLongExtra(
                    EXTRA_DURATION_SEC,
                    prefs.getLong(KEY_DURATION_SEC, 60L)
                )
                prefs.edit()
                    .putLong(KEY_DURATION_SEC, sec)
                    .putInt(KEY_CYCLE_COUNT, 1)
                    .apply()
                startCountdownCycle(sec, 1)
            }
            ACTION_ALARM_FIRED -> {
                triggerContinuousAlarm()
            }
            ACTION_STOP_AND_RESTART -> {
                stopAlarmAudioAndVibration()
                val sec = prefs.getLong(KEY_DURATION_SEC, 60L)
                val nextCycle = prefs.getInt(KEY_CYCLE_COUNT, 1) + 1
                prefs.edit().putInt(KEY_CYCLE_COUNT, nextCycle).apply()
                startCountdownCycle(sec, nextCycle)
            }
            ACTION_STOP_ALL -> {
                stopAlarmAudioAndVibration()
                cancelExactAlarm()
                uiTicker?.cancel()
                prefs.edit()
                    .putBoolean(KEY_IS_RUNNING, false)
                    .putBoolean(KEY_IS_RINGING, false)
                    .apply()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startCountdownCycle(durationSec: Long, cycleCount: Int) {
        val triggerAt = SystemClock.elapsedRealtime() + durationSec * 1000L
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_IS_RUNNING, true)
            .putBoolean(KEY_IS_RINGING, false)
            .putLong(KEY_TARGET_ELAPSED, triggerAt)
            .apply()

        scheduleExactAlarm(triggerAt)
        startForeground(NOTIF_ID, buildRunningNotification(durationSec, cycleCount))

        uiTicker?.cancel()
        uiTicker = object : CountDownTimer(durationSec * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secLeft = (millisUntilFinished + 999L) / 1000L
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_ID, buildRunningNotification(secLeft, cycleCount))
            }
            override fun onFinish() {}
        }.start()
    }

    private fun triggerContinuousAlarm() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val durationSec = prefs.getLong(KEY_DURATION_SEC, 60L)
        val cycleCount = prefs.getInt(KEY_CYCLE_COUNT, 1)

        prefs.edit()
            .putBoolean(KEY_IS_RUNNING, false)
            .putBoolean(KEY_IS_RINGING, true)
            .apply()

        uiTicker?.cancel()
        startAlarmAudioAndVibration()
        startForeground(NOTIF_ID, buildAlarmNotification(durationSec, cycleCount))

        // Launch full-screen lock-screen alarm overlay immediately
        val lockIntent = Intent(this, LockScreenAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_CYCLE_COUNT, cycleCount)
            putExtra(EXTRA_DURATION_SEC, durationSec)
        }
        startActivity(lockIntent)
    }

    private fun startAlarmAudioAndVibration() {
        stopAlarmAudioAndVibration()
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedUriStr = prefs.getString(KEY_RINGTONE_URI, null)
        val savedUri = savedUriStr?.let { Uri.parse(it) }
        val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        // A saved ringtone can go stale: the app that owned it was uninstalled, the sound file
        // was deleted, the permission was revoked. Falling back to the system alarm is worse
        // than the user's choice, but far better than crashing at the moment it should ring.
        if (savedUri == null || !playAlarmSound(savedUri)) {
            playAlarmSound(fallbackUri)
        }

        val pattern = longArrayOf(0, 500, 250, 500, 350)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(VibratorManager::class.java)
            vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            @Suppress("DEPRECATION")
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, 0)
            }
        }
    }

    private fun playAlarmSound(uri: Uri): Boolean {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setDataSource(applicationContext, uri)
            player.isLooping = true
            player.prepare()
            player.start()
            mediaPlayer = player
            true
        } catch (_: Exception) {
            player.release()
            false
        }
    }

    private fun stopAlarmAudioAndVibration() {
        mediaPlayer?.run {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(VibratorManager::class.java)
            vm.defaultVibrator.cancel()
        } else {
            @Suppress("DEPRECATION")
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.cancel()
        }
    }

    private fun scheduleExactAlarm(triggerAtElapsed: Long) {
        val am = getSystemService(AlarmManager::class.java)
        val alarmIntent = PendingIntent.getBroadcast(
            this,
            100,
            Intent(this, TimerActionReceiver::class.java).apply {
                action = ACTION_ALARM_FIRED
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, alarmIntent)
    }

    private fun cancelExactAlarm() {
        val am = getSystemService(AlarmManager::class.java)
        val alarmIntent = PendingIntent.getBroadcast(
            this,
            100,
            Intent(this, TimerActionReceiver::class.java).apply {
                action = ACTION_ALARM_FIRED
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(alarmIntent)
    }

    private fun buildRunningNotification(secLeft: Long, cycleCount: Int): Notification {
        val mins = secLeft / 60
        val secs = secLeft % 60
        val stopPending = PendingIntent.getService(
            this,
            101,
            Intent(this, LoopTimerService::class.java).apply { action = ACTION_STOP_ALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPending = PendingIntent.getActivity(
            this,
            102,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_RUNNING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(String.format("Cycle #%d · %02d:%02d remaining", cycleCount, mins, secs))
            .setContentText("Loops automatically when alarm is stopped")
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun buildAlarmNotification(durationSec: Long, cycleCount: Int): Notification {
        val mins = durationSec / 60
        val secs = durationSec % 60
        val label = String.format("%02d:%02d", mins, secs)

        val restartPending = PendingIntent.getService(
            this,
            103,
            Intent(this, LoopTimerService::class.java).apply { action = ACTION_STOP_AND_RESTART },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val fullScreenIntent = Intent(this, LockScreenAlarmActivity::class.java).apply {
            putExtra(EXTRA_CYCLE_COUNT, cycleCount)
            putExtra(EXTRA_DURATION_SEC, durationSec)
        }
        val fullScreenPending = PendingIntent.getActivity(
            this,
            104,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Cycle #$cycleCount Complete ($label)")
            .setContentText("Tap Stop & Restart to begin $label again")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(fullScreenPending, true)
            .addAction(0, "Stop & Restart $label", restartPending)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_RUNNING, "Active Loop Timer", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALARM, "Loop Alarm Alert", NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(true)
                }
            )
        }
    }

    override fun onDestroy() {
        uiTicker?.cancel()
        stopAlarmAudioAndVibration()
        super.onDestroy()
    }
}
