# CycleClock (Android Native Kotlin)

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A looping Android interval alarm that rings continuously at 00:00 and lets you **stop the alarm and restart the countdown without unlocking your phone**.

## How Lock-Screen Restart Works Without Unlocking
1. `LoopTimerService` schedules an exact Doze-safe alarm with `AlarmManager.setExactAndAllowWhileIdle`.
2. When the timer reaches `00:00`, it loops the system alarm channel (`AudioAttributes.USAGE_ALARM`) and launches `LockScreenAlarmActivity` with `setShowWhenLocked(true)` + `setTurnScreenOn(true)` + `USE_FULL_SCREEN_INTENT`.
3. Tapping **STOP ALARM & RESTART** on the lock screen silences the alarm and immediately schedules the next cycle without requiring a PIN or fingerprint.

## Option A: Build APK in the Cloud (No Android Studio Required)
1. Upload these files to a GitHub repository.
2. Open the **Actions** tab and run **Build Android APK** (configured in `.github/workflows/build-apk.yml`).
3. Download the `CycleClock-debug-apk` artifact and install `app-debug.apk` on your Android phone.

## Option B: Build Locally in Android Studio
1. Open this folder in Android Studio (Jellyfish or newer).
2. Let Gradle sync complete.
3. Click **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

## License

Released under the [MIT License](LICENSE).

You are free to use, copy, modify, merge, publish, distribute, sublicense and sell
copies of this software, as long as the copyright notice and permission notice are
included in all copies or substantial portions. The software is provided "as is",
without warranty of any kind.

Copyright (c) 2026 edgarmilvus.
