# J.A.R.V.I.S Mini — Session Handoff Memory

> Saved: **2026-12-26** · Repo: `https://github.com/Abhijeet-109/Jarvis-mini.git`  
> Workspace: `D:\N8N Automations\Jarvis`  
> Target device: **Realme 7 (`RMX2151`, Helio G85, 6 GB RAM, 64 GB, Android 12 / API 31, `arm64-v8a`)**  
> Last pushed `origin/main`: **`ef15899`** (`"Hard codded commands identified working on solution with edge ai tech"`)  
> Latest app version: **`v4.2.0.0`** (`versionCode = 9`, commit `12cd171`, tag `v4.2.0.0`) · **70/70 unit tests passing** · APK `42.67 MB`

---

## 1. Untracked Local Items (Never Commit)
- `.env`
- `.review/`
- `preview/`
- `app/New folder/`
- `app/logo/` (if present)

## 2. Current Live App Architecture (Single-Module Kotlin + Compose MVVM)
Package: `com.jarvis.assistant` (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`).

- **Voice Pipeline (`voice/`):**
  - Wake word: `SherpaOnnxWakeWordEngine` (`sherpa-onnx` v2.0.4 static-link AAR, 3.3M int8 Zipformer KWS; stop-before-release fix prevents ONNX JNI use-after-free). Default sensitivity `0.78`.
  - STT: `AndroidSpeechToTextEngine` (`EXTRA_MAX_RESULTS = 5`, auto-recovers Error 12/13 by falling back from on-device pack to standard device `SpeechRecognizer`).
  - TTS: `CartesiaTextToSpeechEngine` (`Benedict` voice, primary/backup Keystore keys, `VoiceBoost`, C¹-continuous soft limiter in `PcmLoudnessNormalizer`, `AudioTrack` drain wait, `@Volatile` track + utterance generation ID guard) → `BundledVoicePackPlayer` (`VoicePackClipJoiner` 6 ms crossfade) → `PersistentReplyCache` → `SherpaOnnxPiperTtsEngine` (Android `TextToSpeech` removed completely).
  - `SpeechTextCleaner`: normalizes `J.A.R.V.I.S` → `Jarvis` and `GPay` → `Google Pay` (no letter-by-letter spelling).
  - `VoiceStateMachine`: strict mutual exclusion; restores `WAKE_DETECTED` chime + cached butler greeting (one-breath `"Jarvis, <command>"` jumps straight to `LISTENING`).
  - `VoiceCoordinator`: local-first routing, 12 s follow-up window, 20 s TTL on `pendingCallContact`, passphrase redaction from Room history, honest `backendStatusLabel` (green only on real `n8n` response), `unbindDeviceCallbacks()` called in `MainActivity.onDestroy()`.
- **Offline Brain & Drop-in Model Slots (`brain/`, `intelligence/`, `assets/`):**
  - `app/src/main/assets/tools.json`: 24-tool single-source registry (`clear_temp_cache` requires explicit user approval).
  - `brain/ToolContracts.kt`: `Utterance`, `ToolCall`, `Resolution`, `IntentResolver`, `ToolExecutor`, `ModelRuntime`.
  - `brain/ModelSlot.kt`: `ClassifierResolver`, `PlannerResolver`, `ModelStore` (reads `files/models/manifest.json`), `BrainRouter` (`Rules -> CorrectionMemory -> Classifier -> Planner -> n8n`). Ready for **BiLSTM / MiniLM int8 ONNX / FunctionGemma 270M `.litertlm`** drop-in with zero routing/UI rewrite.
  - `brain/PolicyGate.kt` + `brain/BlockedAppsStore.kt`: UPI/banking/payment apps start blocked; user toggles **every installed app** in Settings → Blocked Apps (`LazyColumn` + async `Dispatchers.IO` loading + exact package-name enforcement inside `AndroidPhoneToolExecutor`).
  - `intelligence/OfflineCommandEngine.kt`: chains (`"torch on and volume 40"`), context (`"make it 50"`, `"turn it off"`, `"call him again"`), undo, hard negatives → n8n, 301/301 eval (0 wrong calls).
- **Unlock, Lock & Security (`control/`):**
  - `MainActivity`: `setShowWhenLocked` / `setTurnScreenOn` **removed** (sealed lock-screen bypass); `android:allowBackup="false"` + `backup_rules.xml` & `data_extraction_rules.xml` wired.
  - `control/UnlockWakeActivity.kt`: minimal zero-UI activity (`AtomicBoolean` single-shot callback + 6 s timeout) for voice unlock.
  - `control/JarvisAccessibilityService.kt`: multi-window SystemUI clickable PIN lookup + `dispatchGesture` center-tap + `GLOBAL_ACTION_LOCK_SCREEN`.
  - `control/UnlockSecretStore.kt`: Keystore AES-GCM encrypted Screen Lock PIN & App Lock PIN + salted passphrase hash.
  - `control/ScreenUnlockController.kt`: max 2 failed attempts + non-typing dry run.
- **Calls, Favourites, Reminders & Utilities (`calls/`, `reminders/`):**
  - `calls/FavoritesStore.kt` + `calls/FavoritesMatcher.kt`: strips possessives (`"call my mom"`), family equivalence (`mom`/`mum`/`mummy`/`ma`, `dad`/`papa`), keeps `"mom"` ≠ `"Tom"`, number dedup.
  - `calls/LocalContactsLoader.kt` + `calls/UtilityActionExecutor.kt`: searchable phone contact picker, `TelecomManager.placeCall`, system alarms/timers, Maps navigation, find-my-phone.
  - `reminders/CustomReminderEngine.kt` + `TaskReminderScheduler.kt` + `TaskReminderReceiver.kt` + `JarvisBootReceiver.kt`: exact `AlarmManager` wakeups, `AlertAudioCache` (`CACHE_VERSION = 2`), `USAGE_ASSISTANT` matched alert volume, 10 ms chime fades.
- **UI (`feature/`):**
  - Home: `"Waiting for your command."`, 3D Fibonacci particle sphere (`JarvisBlob`), smooth orbital progress arc (`Understanding` / `Contacting` / `Preparing reply`).
  - Alerts: wrapping `FlowRow` tone chips (no clipping), `"App alert only"` dialogs.
  - Settings: live 3-pill header, `Voice & Boost`, `Wake & Listening`, `Alerts`, `Connection`, **`Favourite Contacts`** (with searchable phone contact picker), **`Blocked Apps`** (smooth `LazyColumn` toggles), **`Unlock & Security PIN`** (Screen/App Lock PINs + Show/Hide + Voice Passphrase explanation + Accessibility shortcut), **`Setup Checklist`**, clean version **`v4.2.0.0`** (no brackets; long-press unlocks dev preview).
- **Tools (`tools/`):**
  - `tools/gen_voice_pack.py`: Cartesia Benedict generator (dry-run verified: 185 lines, 1,629 chars, continuous C¹ limiter).
  - `tools/training_studio/index.html`: local browser voice/intent recording & JSONL export tool (stray `And` typo fixed).

## 3. Build, Test & Install Commands (Windows PowerShell)
Always pass `JAVA_HOME` & `ANDROID_HOME` explicitly:
```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.10'
$env:ANDROID_HOME = 'D:\Android\Sdk'
Set-Location 'D:\N8N Automations\Jarvis'
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon

$adb = 'D:\Android\Sdk\platform-tools\adb.exe'
$dev = '192.168.14.4:<PORT>'
& $adb connect $dev
& $adb -s $dev install -r 'D:\N8N Automations\Jarvis\app\build\outputs\apk\debug\app-debug.apk'
& $adb -s $dev shell am force-stop com.jarvis.assistant
& $adb -s $dev shell am start -n com.jarvis.assistant/.MainActivity
& $adb -s $dev shell pidof com.jarvis.assistant
```

## 4. Open / Pending Items (Honest Status for Fresh Session)
1. **Next major direction (user-confirmed):** Build & train the real **offline AI intent model** first (compare small **BiLSTM** vs fine-tuned **`all-MiniLM-L6-v2` int8 ONNX**, optional lazy **`FunctionGemma 270M .litertlm`** planner) with user + Claude's upcoming training plan, then drop into `ModelSlot.kt`.
2. **Missing bundled assets:**
   - `app/src/main/assets/voice_pack/` is empty (needs `CARTESIA_API_KEY` set once to run `python tools/gen_voice_pack.py --samples`).
   - `app/src/main/assets/piper-en-gb/` (`model.onnx`, `tokens.txt`, `espeak-ng-data/`) is not bundled yet (needed for real on-device private/offline voice).
3. **Remaining items flagged by independent code audit (not yet changed):**
   - Encrypt `FavoritesStore` with Keystore AES-GCM (currently plaintext `SharedPreferences`, backup-excluded).
   - Route private call prompts & reminder titles strictly to on-device Piper via `PrivacySpeechRouter` (once Piper model is bundled) and avoid uploading private reminder titles to Cartesia.
   - Persist `unlockFailedAttempts` in `UnlockSecretStore` (currently resets on process kill) and upgrade passphrase hash from single-round SHA-256 to `PBKDF2WithHmacSHA256`.
   - Consolidate `CustomReminderEngine` onto `AlarmManager` only (cancel/reschedule alarms in every mutator method to prevent double firing with the 5 s ticker).
   - Auto-refresh `SetupChecklistSubPage` & `UnlockSecuritySubPage` permissions on `Lifecycle.Event.ON_RESUME`.
   - Remove deprecated `setCommunicationDevice` / SCO fallback mismatch in `HeadsetAndRideModeManager.kt`.
   - Verify real ColorOS PIN-pad node IDs (`docs/lock.xml` still absent) and wake hit rate / 8-hour battery drain on Realme 7.
   - Note: `scrcpy` was intentionally left disconnected during lock/unlock tests.
   - Note: `v4.2.0.0` was last installed on `192.168.14.4:37221` (PID `27153`, zero crashes).

## 5. User Preferences
- Concise, direct, zero-fluff engineering updates; **evidence over claims**.
- Always separate **verified on device** vs **not verified**.
- Never push to GitHub without explicit approval.
- UI/UX transparency first: expose every control clearly in Settings with smooth `LazyColumn` + async IO (no hidden backend-only toggles).
- Only test via wireless ADB; never reconnect `scrcpy` during lock/unlock tests unless asked.
