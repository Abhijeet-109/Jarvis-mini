# AGENTS.md — J.A.R.V.I.S v4 Engineering Guide

> Mandatory reference for every engineering change in `D:\N8N Automations\Jarvis`.
> Base commit for v4: `main` at `5ea276c` (tag `v3.0.0.0`).
> Target device: Realme 7 (`RMX2151`, Android 12 / API 31, `arm64-v8a`).
> Language: **English only** (Indian accent).

## 1. Non-Negotiable Rules
1. **All 5 phases in one go (updated by user approval):** implement -> test -> run all unit tests -> commit locally after each phase -> install and give one full report at the end (no waiting between phases). Stop only if truly blocked.
2. **Evidence over claims:** never say "fixed" or "done" without a unit test, log snippet, or device measurement. Explicitly list everything unverified.
3. **Verify actions:** never claim a device action (app launch, call, alarm, volume, torch) succeeded unless Android verified it.
4. **Verify APIs:** check Android & library APIs against official docs before coding; do not guess.
5. **Zero paid APIs / zero secrets in git:** never commit API keys, contacts, saved addresses, voice audio, `.review/`, `preview/`, or `app/logo/`.
6. **Do not push without explicit user approval.**

## 2. Privacy (Hard Rule)
Contacts, saved addresses, call history, and learned aliases stay **exclusively on the device**, encrypted with **Android Keystore** (`EncryptedSharedPreferences` / Keystore-backed AES-GCM).
- They must **never** be sent to n8n, the LLM, Cartesia TTS, or Logcat.
- **Voice order (updated):** Selected Cartesia voice (**Benedict**) online & offline via (1) bundled voice pack (fixed lines + numbers 0–100 + times/days/months joined cleanly), (2) live Cartesia (saved/cached for reuse), (3) on-device Piper `en_GB` male **only** for private data (contact names, addresses, call prompts) and uncached dynamic offline fallback. **Never Android TTS.**
- Opt-in setting (default **OFF**) to pre-record favourite contacts' **first names only** with Cartesia (no numbers).
- A dedicated unit test must prove that a contact/call command makes **zero network requests**.

## 3. Architecture Overview
Single-module Kotlin + Jetpack Compose + Material 3 + MVVM (`StateFlow` + Coroutines), package `com.jarvis.assistant`.
- `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, `abiFilters = arm64-v8a`.
- `JarvisApp` -> `di/AppContainer.kt` owns singletons:
  - `voiceCoordinator` (`voice/pipeline/VoiceCoordinator.kt`)
  - `wakeWordEngine` (`voice/wakeword/SherpaOnnxWakeWordEngine.kt`, `sherpa-onnx` v2.0.4 static-link AAR)
  - `sttEngine` (`voice/stt/AndroidSpeechToTextEngine.kt`)
  - `ttsEngine` (v3: `CartesiaTextToSpeechEngine` + `AndroidTextToSpeechEngine`; v4 Phase 2: **Bundled Voice Pack -> Live Cartesia (cached) -> Piper `en_GB` on-device**, Android `TextToSpeech` removed completely)
  - `phoneToolExecutor` (`tools/AndroidPhoneToolExecutor.kt`) + `LocalCommandRouter` (v4 Phase 3: normalizer -> rule slot extractor -> quantized embedding classifier -> confidence gate)
  - `customReminderEngine` (`reminders/CustomReminderEngine.kt`, v4 Phase 1: backed by exact `AlarmManager` alarms)
  - `historyRepository` (`data/local/HistoryDatabase.kt`, Room `2.8.5` + KSP2)
  - `backendClient` (`data/remote/JarvisBackendClient.kt` -> n8n webhook `POST` with `X-Jarvis-Key`)
- UI screens (`feature/`): `home/HomeScreen.kt`, `history/HistoryScreen.kt`, `alerts/AlertsScreen.kt`, `settings/SettingsScreen.kt` (plus v4 Phase 5 Diagnostics screen).
- Background service: `service/JarvisListeningService.kt` (`foregroundServiceType="microphone"`), `service/JarvisBootReceiver.kt` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`).

## 4. Voice State Machine (`voice/pipeline/VoiceStateMachine.kt`)
Strict mutual exclusion — wake detection, STT, and TTS **never** overlap:
- `INACTIVE` -> rest when wake word disabled.
- `PERMISSION_REQUIRED` -> microphone permission missing.
- `IDLE_WAKE_LISTENING` -> **only** state where `SherpaOnnxWakeWordEngine` holds `AudioRecord`.
- `WAKE_DETECTED` -> KWS released synchronously -> chime + time-of-day greeting (or straight to `LISTENING` on one-breath speech).
- `LISTENING` -> **only** `SpeechRecognizer` runs (initial command).
- `PROCESSING` -> local action / offline router / n8n HTTP call (v4 Phase 5: real stage indicator `Understanding`, `Contacting`, `Preparing reply`).
- `SPEAKING` -> TTS plays audio (v4 Phase 5: interruptible at any time).
- `FOLLOW_UP_LISTENING` -> 12 s continuous conversation window; exit phrases return to `IDLE_WAKE_LISTENING`.

## 5. Build, Test, and Install Commands (Windows PowerShell)
Always set `JAVA_HOME` and `ANDROID_HOME` explicitly (Oracle `javapath` can hang):

```powershell
# Run all unit tests + build debug APK
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.10'
$env:ANDROID_HOME = 'D:\Android\Sdk'
Set-Location 'D:\N8N Automations\Jarvis'
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon

# Install and launch on connected Realme 7 (replace port if wireless debugging rotates)
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'
$dev = '192.168.14.5:46803'
& $adb connect $dev
& $adb -s $dev install -r 'D:\N8N Automations\Jarvis\app\build\outputs\apk\debug\app-debug.apk'
& $adb -s $dev shell am force-stop com.jarvis.assistant
& $adb -s $dev shell am start -n com.jarvis.assistant/.MainActivity
& $adb -s $dev shell pidof com.jarvis.assistant
& $adb -s $dev logcat -d -b crash
```

## 6. Key Diagnostic Logcat Tags
- `JarvisKWS` — wake-word detector lifecycle, mic ownership, audio levels, scores (v4 Phase 1).
- `JarvisSvc` — foreground service start/stop/pause/resume, audio focus, recording config changes.
- `JarvisVoice` — state transitions, timings, chime-to-speech gap, routing.
- `JarvisCartesia` — TTS synthesis, failover, cache hits, playback stream.
- `JarvisReminder` — exact alarm scheduling, firing, reboot reschedule.
