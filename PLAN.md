# PLAN.md — J.A.R.V.I.S v4 Implementation Plan

Base: `main` at `5ea276c` (tag `v3.0.0.0`) · Device: Realme 7 (`RMX2151`, API 31) · English only (Indian accent).
APK size budget: up to ~250 MB.
Execution rule: **All 5 phases in one go** (user-approved) — after each phase: run all unit tests and commit locally; install on Realme 7 (`192.168.14.4:45367`) and deliver one full report at the end separating **verified on device** vs **not verified**. **Do not push.**

---

## Confirmed Issues Found in v3.0.0.0 Audit
1. **`AndroidPhoneToolExecutor.openInstalledApp()`** returns `PhoneToolResult(true, ...)` whether or not `Settings.canDrawOverlays()` is granted, and never verifies the target app reached the foreground.
2. **Quiet alert speech:** `CartesiaTextToSpeechEngine` plays on `AudioAttributes.USAGE_ASSISTANT`, while `TaskReminderChimePlayer` plays on `AudioAttributes.USAGE_ALARM`.
3. **Wrong alert voice:** `VoiceCoordinator` still falls back to `AndroidTextToSpeechEngine` when uncached or offline; must be completely removed in Phase 2.
4. **Volume phrasing gap:** `LocalCommandRouter.volumeSetRegex` rejects `"volume up to 70%"`, `"volume up by 10"`, and `"volume down by 10"`.
5. **Wake-word observability & audio focus:** `JarvisListeningService.requestTransientAudioFocus()` immediately abandons focus; `AudioRecordingCallback` pauses silently without logging which package silenced us; `SherpaOnnxWakeWordEngine` doesn't log detector scores, mic ownership, or restart counts.
6. **Alerts are NOT exact `AlarmManager` alarms:** `CustomReminderEngine` currently uses an in-process `delay(5_000L)` ticker coroutine, so alerts cannot fire when Always-listening is off or in Doze. (`TaskReminderScheduler` / `TaskReminderReceiver` already exist in `reminders/` and will be unified/upgraded to exact alarms.)

---

## Phase 1 — Fix Confirmed Problems
**Goal:** rock-solid app launching, loud/clean alarm-stream alerts, exact volume parsing, wake-word diagnostics, and true `AlarmManager` exact alarms.

- **App opening (`AndroidPhoneToolExecutor.kt`):**
  - Check `Settings.canDrawOverlays()` when launching from background; report honestly if blocked and trigger overlay prompt.
  - After `startActivity()`, verify foreground transition (`ActivityManager` / `UsageStatsManager` fallback or honest `"Requested launch — Android may block background opens without Display over other apps"` if unverifiable without `PACKAGE_USAGE_STATS`). Test from inside YouTube opening WhatsApp.
- **Loud, clean alert voice (`CartesiaTextToSpeechEngine.kt`, `AlertAudioCache.kt`, `TaskReminderChimePlayer.kt`, `SettingsScreen.kt`):**
  - Add playback stream parameter (`USAGE_ALARM` for alerts, `USAGE_ASSISTANT` for normal replies).
  - Loudness-normalize cached PCM with a peak limiter (no clipping).
  - Add **Alert volume** slider + Preview in Settings (independent of normal reply volume).
- **Volume parsing (`LocalCommandRouter.kt`, `AndroidPhoneToolExecutor.kt`):**
  - `"volume up to 70%"` / `"volume down to 30%"` -> `VolumeSetPercent(70 / 30)`.
  - `"volume up by 10"` / `"volume down by 10"` -> `VolumeAdjustBy(+10 / -10)`.
  - Add unit tests covering all phrasings & clamping (`0..100`).
- **Wake-word diagnostics (`SherpaOnnxWakeWordEngine.kt`, `JarvisListeningService.kt`):**
  - Structured logging for mic ownership (`AudioRecordingConfiguration` client UID/silenced state), audio focus changes, service restarts, and KWS frame RMS / detection scores.
  - Fix `requestTransientAudioFocus()` misuse (stop hijacking/abandoning on start; track real focus loss accurately).
  - Test quiet, during music playback, and screen-off on Realme 7.
- **Exact `AlarmManager` alerts (`CustomReminderEngine.kt`, `TaskReminderScheduler.kt`, `TaskReminderReceiver.kt`, `JarvisBootReceiver.kt`, `AndroidManifest.xml`):**
  - Add `SCHEDULE_EXACT_ALARM` permission + settings prompt when denied (`canScheduleExactAlarms()`).
  - Schedule & cancel exact `setExactAndAllowWhileIdle` alarms for every enabled alert (both stages), persisting across reboot (`BOOT_COMPLETED`), app update (`MY_PACKAGE_REPLACED`), and Doze.
  - Works even when **Always-listening is OFF**.
- **Acceptance:** unit tests pass, commit locally, install on Realme 7, report real wake hits, YouTube -> WhatsApp test, Doze/Always-listening-off alert test, and any unverified items.

---

## Phase 2 — One Jarvis Voice Everywhere (Remove Android TTS)
**Voice priority chain:**
1. **Bundled voice pack** (pre-generated with the selected Cartesia voice, offline, instant).
2. **Live Cartesia** for dynamic text (cached on disk after first synthesis).
3. **On-device neural voice** (`sherpa-onnx` **Piper `en_GB` male**) when offline **and for ALL private data** (contact names, addresses, call prompts).
4. **Android `TextToSpeech` is removed completely** (delete `AndroidTextToSpeechEngine.kt` and all references).

**Steps:**
- **Voice pack (`tools/gen_voice_pack.py`):** Use **Benedict** directly (no stop for audition), save 3 British male sample comparisons, record fixed lines + numbers 0–100 + times/days/months, print char count first and prioritize most-used lines if credits are tight, normalize loudness, and support 1-command regeneration.
- **Caching & privacy:** Save every live Cartesia reply for reuse. Record alert audio on save (generic recorded clips if offline, generate rest when online). Contact names/private text go to on-device Piper `en_GB` male only (opt-in OFF-by-default toggle for favourite contacts' first names only, no numbers). Never Android TTS.
- Bundle Piper `en_GB` male model (e.g., `vits-piper-en_GB-alan-medium` or `northern_english_male`) in assets or on-demand download (check APK size budget <= 250 MB).
- Generate reminder audio immediately when an alert is saved (Cartesia if online, else Piper).
- Strict privacy routing test: any text flagged `containsPrivateData = true` MUST route to bundled pack or Piper, **never** Cartesia.

---

## Phase 3 — Offline Intelligence (Rules + Quantized Embeddings)
**Pipeline:** `normalise transcript -> rule-based slot extractor -> embedding intent classifier -> confidence gate -> execute / clarify / n8n`

- Benchmark **`bge-small-en-v1.5`** vs **`all-MiniLM-L6-v2`** (int8 quantized) directly on Realme 7.
  - Choose by accuracy first; target `< 60 ms` inference.
  - Resolve any ONNX Runtime clash with `sherpa-onnx` static-link AAR (prefer reusing `sherpa-onnx` ORT or isolated native packaging).
- **Rules strictly own:** on/off, up/down, numbers, percentages, and negation. Embeddings must never flip polarity or numbers.
- Precompute intent example vectors offline (stored as compact float32/int8 asset).
- **Context & ergonomics:**
  - Follow-up context (`"make it 50"`, `"turn it off"`, `"call him again"`).
  - Command chains (`"torch on and volume 40"`).
  - `"Undo that"` for reversible actions (torch, volume, mute).
  - Learned local aliases (`"call Mom"`), Keystore-encrypted on device.
  - Uncertain -> ask one short clarifying question. **Never guess a call.**
- **Evaluation:** 300+ English phrasings with held-out split and hard negatives (`"remind me to call Mom"` -> task/n8n). Target `>= 95%` intent accuracy, `0` wrong calls. Report full confusion matrix.

---

## Phase 4 — Calls, Bluetooth Headset, Ride Mode & Utilities
- **Contact calls (100% local & Keystore-encrypted):**
  - Fuzzy name matching on device. Always confirm aloud (`"Shall I call <Name>?"` via **Piper**, never Cartesia). Accept yes/no by voice. Disambiguate multiple matches.
  - Hard privacy test: prove contact/call commands make **zero network requests**.
  - **Calls while locked:** setting `Off` / `Favourites` / `All contacts` (user will choose `All`). Always requires voice confirmation. Verify `TelecomManager.placeCall` + `CALL_PHONE` behavior on locked Realme 7 (API 31).
- **Bluetooth headset:**
  - Media/headset button starts listening hands-free without touching phone.
  - Route mic/audio via Bluetooth SCO/communication device **only while active**, then release cleanly so music resumes. Support hang up.
- **Default digital assistant investigation:** evaluate `VoiceInteractionService` / `Assist` role on Realme ColorOS (lock screen, headset button, background launch) and report exact limits honestly.
- **Ride mode:** auto-enables on user-chosen Bluetooth device; ultra-short replies, louder voice, zero screen interaction.
- **Utilities:** system alarms, timers, maps search, `"navigate to <place>"`, `"take me home"` (Keystore-encrypted saved addresses), `"find my phone"`.

---

## Phase 5 — Speed, Interruptibility & Interface Polish
- **Latency:**
  - Local commands: **act first, speak in parallel** (`< 500 ms` end-of-transcript to action).
  - n8n: send immediately; play cached ack **only if** no reply arrives within `1.5 s`. Never act on partial speech.
- **Interruptibility:** allow interrupting Jarvis mid-speech (tap/headset/wake word).
- **Thinking state UI:** replace three dashes with smooth animated progress arc around the orb showing real pipeline stage (`Understanding`, `Contacting`, `Preparing reply`) — zero fake percentages.
- **Orb (`JarvisBlob.kt`):** flowing orbital particles, distinct states, smooth transitions, real audio reactivity, target `60 fps` on Realme 7, paused when hidden.
- **Copy:** waiting text -> `"Waiting for your command."`
- **Diagnostics screen:** last 20 commands with intent, confidence, route (`local`/`n8n`), and timings (no private data).
- **Morning briefing:** on request, combines tasks, calendar events, and weather into one concise reply.

---

## Acceptance Report Format (Required After Every Phase)
1. Changes (table + file links + commit hash)
2. Unit test results (exact tally)
3. Measured latency (per metric)
4. Wake hits out of 30 (quiet, music, screen off, headset)
5. APK size (MB)
6. Battery use over 1 hour (when tested on device)
7. Honest list of unverified items
8. Manual test checklist
