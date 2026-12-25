# J.A.R.V.I.S v4.1.0 — Phase 1 Report ("Hands-Free Core")

**Version:** `4.1.0` (`versionCode = 6`) · **Base:** `5230c46` (`v4.0.0.1`) · **Device:** Realme 7 (`RMX2151`, Android 12 / API 31)

## What Was Built (Workstreams A–E)
1. **Workstream A (Audio, Always-Listening & STT):**
   - Replaced discontinuous soft-limiter knee in `PcmLoudnessNormalizer.kt` and `tools/gen_voice_pack.py` with C¹-continuous `knee + room * tanh((|x| - knee) / room)` (verified by `-3..+3` sweep test).
   - Added 10 ms fade-in/out on every chime note in `TaskReminderChimePlayer.kt`.
   - Stopped stacking `LoudnessEnhancer` onto already-normalized PCM and added `AudioTrack.playbackHeadPosition` drain wait before `release()` in `CartesiaTextToSpeechEngine.kt`.
   - Fixed long-reply mid-speech cutoff by raising `replyTtsSafetyJob` budget in `VoiceCoordinator.kt` (`maxOf(22_000L, len * 160L)`).
   - Bumped `AlertAudioCache` & `PersistentReplyCache` to `CACHE_VERSION = 2` (auto-purges old torn audio once).
   - Upgraded `JarvisListeningService` to `START_STICKY` with indefinite partial wake lock while actively listening; added `JarvisVoiceInteractionService` (optional default assistant).
   - Upgraded `AndroidSpeechToTextEngine` to `EXTRA_MAX_RESULTS = 5`, default `en-IN`, removed `4500 ms` min length, configurable `900 ms` command silence timeout.
2. **Workstream B (Brain, Registry, PolicyGate & Model Slot):**
   - Added `app/src/main/assets/tools.json` single-source-of-truth registry (24 tools).
   - Added stable interfaces (`ToolContracts.kt`: `Utterance`, `ToolCall`, `Resolution`, `IntentResolver`, `ToolExecutor`, `ModelRuntime`), `PolicyGate.kt` (hard-blocks UPI/banking/payment apps + user-editable list; allows `clear_temp_cache` **only with explicit user approval**), `ModelStore.kt`, `ClassifierResolver`, `PlannerResolver`, and `BrainRouter.kt` (`Rules -> CorrectionMemory -> Classifier -> Planner -> n8n`).
   - Wired `PolicyGate` live into `VoiceCoordinator` for app-opening commands.
3. **Workstream C (Voice Unlock & Lock):**
   - Added `JarvisAccessibilityService` (`res/xml/jarvis_accessibility_service.xml`) with `canPerformGestures`, `canRetrieveWindowContent`, `flagReportViewIds`, `flagRetrieveInteractiveWindows`.
   - Added `UnlockSecretStore` (Keystore AES-GCM PIN with no auth/unlocked lock requirement + salted SHA-256 passphrase hash + backup exclusions in `backup_rules.xml`).
   - Added `ScreenUnlockController` with 2-failed-attempt pause lock and non-typing `dryRun()` report.
4. **Workstream D (Favourites & Safety):**
   - Added `FavoritesMatcher` (pinned alias > exact > starred > fuzzy; short names `<= 4` chars exact only so `"mom"` never matches `"Tom"`; normalized phone deduplication).
   - Added manifest permissions for `ANSWER_PHONE_CALLS`, `READ_CALL_LOG`, `READ_PHONE_STATE`, `ACCESS_NOTIFICATION_POLICY`, and `WRITE_SETTINGS`.
5. **Workstream E (UI Polish):**
   - Replaced clipped horizontal tone-chip `Row`s in `AlertsScreen.kt` with wrapping `FlowRow` (fixes `"Pulse Cho"` / `"Pulse C"` truncation seen in screenshots).
   - Removed stale `"Android TTS fallback"` copy in `SettingsScreen.kt` (now clearly labels `"On-device Piper fallback"`).

## Manual Test Script (Realme 7)
1. **Alert audio:** Create an alert 1 min ahead → verify clean, un-torn chime + Benedict voice at normal volume matching phone volume (no crackle/truncation).
2. **Long-reply speech:** Ask `"What are my pending tasks?"` → verify Jarvis speaks through the entire list without stopping mid-sentence.
3. **Alerts UI:** Open Bell icon → confirm `Harmonic Bell`, `Soft Chime`, and `Pulse Chord` chips wrap cleanly with no clipped text.
4. **UPI/Banking block:** Say `"open GPay"` or `"open PhonePe"` → verify Jarvis blocks it immediately.
5. **Favourites & Calls:** Say `"call Mom"` → verify exact match / disambiguation and `"Shall I call ...?"` voice confirmation.
6. **Screen-off listening (8 h):** Leave Always-listening ON overnight with screen off; check `adb logcat -s JarvisKWS JarvisSvc`.
7. **Unlock (10x, manual only):** Enable Accessibility service, configure PIN/passphrase in Unlock setup, run dry-run first to inspect ColorOS digit nodes, then test 10 unlocks.

## Untested on Device
- Real ColorOS PIN-pad node IDs (`docs/lock.xml` was not provided; 3-tier fallback implemented).
- 8-hour screen-off battery drain and wake hit rate out of 30.
- Full 3-tab refactor with dedicated Unlock/Favourites/Models/Health-check sub-screens (planned as follow-up polish).
- Phase 3 ML models (MiniLM int8 ONNX & FunctionGemma `.litertlm`) — slots are built and tested via `FakeModelRuntime`.
