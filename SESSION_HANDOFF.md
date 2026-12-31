# SESSION_HANDOFF.md — J.A.R.V.I.S OS & Edge-AI Master Handoff

> **Last updated:** `2026-12-30T18:36+05:30`  
> **Repo:** `D:\N8N Automations\Jarvis` (`HEAD`: `0718f45`, Android app version `4.2.0.0` / `versionCode = 9`)  
> **Target device:** Realme 7 (`RMX2151`, Android 12 / API 31, `arm64-v8a`, `~5.50 GiB` usable / `6 GB` RAM, `64 GB` internal storage + SD slot for cold storage only)  
> **Language:** English only (Indian accent).  
> **Read alongside:** `AGENTS.md` (hard engineering & privacy rules) and `brain/FINAL_GEMMA4_PROGRESSION_REPORT.md` (verified model benchmarks).

---

## 1. The Plan & The Goal

Build **J.A.R.V.I.S** as a **fast, privacy-first, layered on-device AI operating system** on the Realme 7 (`RMX2151`) — **NOT** putting every task on a single 2B LLM, and **NOT** running multiple heavy generative LLMs concurrently inside `6 GB` RAM.

### Core Architectural Vision ("Specialists, Not Clones" — Iron Legion Pattern)
1. **Always-on tiny efficiency layer (`< 80 MB` ML total, LITTLE cores):**
   - Audio input → Noise/VAD/Speaker filter → `sherpa-onnx` wake word → Offline STT (EN-IN) → Text normalizer.
2. **`FRIDAY` Fast Router (`< 15 ms`, zero LLM):**
   - Deterministic rules + `CorrectionMemory` + tiny quantized embedding classifier (`MiniLM` / `bge-small`, `~20–40 MB`).
   - Handles unambiguous direct commands (`< 5 ms`, ~`99%` accurate), rejects noise / Non-English / 3rd-party talk silently.
3. **`J.A.R.V.I.S` Reasoning Brain (Finalized Model = `gemma4_ep3_surgical`):**
   - Only invoked for complex, indirect, conversational, or unresolved commands.
   - Wrapped with **5 deterministic Kotlin post-processing rules** + **KV-cache prefix reuse** (so the `~1,240`-token system prompt is prefilled once at boot/idle, not on every turn).
4. **`DUMMY / U` Watchdogs (`0 MB` ML, pure Kotlin):**
   - Thermal (`~42°C` throttle), RAM pressure, battery, exact `AlarmManager` alerts, crash/health diagnostics.
5. **Unified First-Party Companion App Suite (built inside Jarvis + Room DB):**
   - Notes, Lists, Expenses, Alarms/Timers, Reminders, Calculator, Audio Recorder, Quick Settings as typed Kotlin modules (replaces bloated/redundant apps and flaky UI scraping).
6. **Future `EDITH` Vision Module:**
   - On-demand load/unload camera/OCR/object detection (`5–20 MB`), never pinned alongside Gemma in `6 GB` RAM.
7. **OS Strategy (Later Phase — NOT Before App Is Solid):**
   - **Keep Android + MediaTek BROM/HAL intact.** First debloat Realme UI 3.0 safely via `adb` → prove app + offline STT work reliably → only then migrate to a clean AOSP-based ROM (after full `nvram`/`nvdata`/`persist`/`boot`/`vbmeta` backup) so Jarvis runs as a privileged system app (`priv-app`).
   - **Storage rule:** Active `.litertlm` model, KWS, Piper, MiniLM, and Room DB stay on **internal `64 GB`**. MicroSD is **cold storage only** (backups, archived logs, old models, media).

### Hard Rules (from `AGENTS.md` — NEVER violate)
- **Privacy:** Contacts, saved addresses, call history, and learned aliases stay **100% on-device**, encrypted with Android Keystore. Never send to n8n, cloud LLMs, Cartesia TTS, or Logcat.
- **Voice priority:** Bundled **Cartesia Benedict** voice pack → live Cartesia (cached on disk) → on-device **Piper `en_GB` male** (always for private data & offline dynamic fallback). **Never Android `TextToSpeech`.**
- **Strict mic mutual exclusion:** `SherpaOnnxWakeWordEngine`, STT, and TTS never overlap.
- **Verify everything:** Never claim a device action, upload, or fix succeeded without actual output/hash/test verification.
- **Git hygiene:** Zero secrets, zero `.litertlm` binaries, zero contacts/audio committed. **Do not push without explicit user approval.**

---

## 2. Where Are We Right Now?

### Completed & Verified on PC
- **Model finalized:** **`gemma4_ep3_surgical`** is the chosen production v3 neural model (all 3 keep-models preserved untouched on PC — do NOT delete `Ep1` or `Ep2 Masked`).
- **Exact PC Model Inventory (all `2,641,512,560 B` / `2.460 GiB`, SHA-256 verified against disk):**
  | Model | PC Path | SHA-256 | PyTorch Eval | 100-cmd Tool (`sklearn`/`tool_ok`) | Coarse Intent | Gate / Fmt |
  |---|---|---|---:|---:|---:|---|
  | **Ep3 Surgical (BEST — upload ONLY this)** | `brain/gemma4_ep3_surgical/jarvis_v3_gemma4_ep3_surgical.litertlm` | `984f292366790605749b0aab9580a08e4b9ae07d06b93fb5889b125f00db2751` | **`75.0%`** (`20%` exact) | **`67.0%`** (`68/100`, F1(w) `0.653`) | **`80.0%`** (F1 `0.702`) | `7/8` / `95.0%` |
  | **Ep2 Masked (PC backup only)** | `brain/gemma4_ep2_masked/jarvis_v3_gemma4_ep2_masked.litertlm` | `c470d6af1666990bbc58c5035a44e79b01d5ba2372282872ed0bf25a416867c7` | `73.0%` (`18%` exact) | `66.0%` (`67/100`, F1(w) `0.634`) | `75.0%` (F1 `0.670`) | **`8/8`** / **`97.0%`** |
  | **Ep1 Baseline (PC archive only)** | `brain/gemma4_model/jarvis_v3_gemma4_e2b.litertlm` | `ec9eb9b22b388255b27ec0977e70bd336bebd75211ee7f4882e90b1611890b28` | `68.3%` (`n=60`) | — (`60%` on 30-cmd) | — | `7/8` / `100%` (30-cmd) |
- **Zero active background tasks / zero stray `litert-lm.exe` processes.**
- **Existing Android app (`v4.2.0.0`)** already has clean Kotlin scaffolding for:
  - `ModelRuntime` / `ModelStore` (`files/models/manifest.json`) / `BrainRouter` (`Rules -> CorrectionMemory -> Classifier -> Planner -> n8n`)
  - `PolicyGate` (blocks UPI/banking/payment packages, lock/call/cache approvals)
  - `SherpaOnnxWakeWordEngine` + `AndroidSpeechToTextEngine` + Cartesia Benedict / Piper `en_GB` / `PrivacySpeechRouter`
  - Room `HistoryDatabase` (`2.8.5` + KSP2) + exact `AlarmManager` reminder engine.
- **Not yet wired in `app/build.gradle.kts`:** LiteRT-LM Android SDK dependency (currently only `sherpa-onnx-static-link-onnxruntime-2.0.4.aar` and Room are declared).

### Completed & Verified on Device (Sub-Part `1A` — DONE!)
- **ADB paired & connected:** `192.168.14.2:38107` (`guid=adb-MV4TH6PFGQNNMZVO-8mNfCR`, `RMX2151` / `RMX2151L1`, Android 12 / API 31, `arm64-v8a`).
- **Old models confirmed removed:** `0` old `.litertlm`, `.task`, or `.gguf` files found under `/sdcard` or `AI Edge Gallery`'s external files dir (`model_allowlist.json` only).
- **Uploaded ONLY the best model:**
  - **On-device path:** `/sdcard/Download/jarvis_v3_gemma4_ep3_surgical.litertlm`
  - **Transfer:** `13.6 MB/s` (`2,641,512,560 bytes` in `185.633 s`, `rc=0`)
  - **Verified on-device size:** `2641512560` bytes (exact match)
  - **Verified on-device SHA-256:** `984f292366790605749b0aab9580a08e4b9ae07d06b93fb5889b125f00db2751` (exact match to PC)
- **Realme 7 Storage & RAM baseline (stock Realme UI 3.0):**
  - **Before upload:** `49G` total, `33G` used, `15G` free (`69%`)
  - **After upload:** `49G` total, `35G` used, **`13G` free** (`74%`)
  - **RAM:** `5,635 MB` total, `5,468 MB` used, `109 MB` free (`1,883 MB` swap used) — confirms why debloating Realme UI / custom ROM later will give Jarvis huge headroom.
- **Next sub-part:** **`1B`** — load `jarvis_v3_gemma4_ep3_surgical.litertlm` on Realme 7 (AI Edge / `litert-lm`) and run the on-device smoke test (RAM, TTFT, tok/s, 10 sanity commands).

---

## 3. Files You Will Be Working On (All Verified Real Paths)

### Reports, Specs & Evaluation
- `brain/FINAL_GEMMA4_PROGRESSION_REPORT.md` — full Ep1 vs Ep2 Masked vs Ep3 Surgical comparison & SHA-256s
- `brain/gemma4_ep3_surgical/STRESS_100_SKLEARN_REPORT.md` — Ep3 100-cmd report (header bug fixed)
- `brain/gemma4_ep2_masked/STRESS_100_SKLEARN_REPORT.md` — Ep2 100-cmd report
- `brain/data/v3_ep3_surgical/ep3_dataset_audit.json` — `8,464`-row surgical dataset audit
- `brain/spec/system_prompt_v2.txt` — canonical system prompt (`~1,240` Gemma 4 tokens)
- `brain/spec/tools_v2.json` — 84-tool contract
- `brain/test_platform/run_100_sklearn_eval.py` — 100-cmd `scikit-learn` eval runner (fixed `write_md()` hardcoding)
- `PLAN.md` — earlier v4.0–v4.2 plan (do not overwrite)

### Android App (`app/src/main/java/com/jarvis/assistant/`)
- **Build config:** `app/build.gradle.kts` (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, `abiFilters = arm64-v8a`)
- **DI / Wiring:** `di/AppContainer.kt`, `JarvisApp.kt`, `MainActivity.kt`
- **Brain & Routing:**
  - `brain/ToolContracts.kt` (`Utterance`, `ToolCall`, `Resolution`, `ToolResult`, `IntentResolver`, `ToolExecutor`, `ModelRuntime`)
  - `brain/ModelSlot.kt` (`ModelStore`, `ModelSlotResolver`, `ClassifierResolver`, `PlannerResolver`, `BrainRouter`)
  - `brain/PolicyGate.kt` (UPI/banking hard block, confirmation gates, lock enforcement)
  - `brain/BlockedAppsStore.kt`
  - `tools/LocalCommandRouter.kt`, `tools/AndroidPhoneToolExecutor.kt`, `intelligence/OfflineCommandEngine.kt`
- **Voice Input / Output & State Machine:**
  - `voice/pipeline/VoiceCoordinator.kt`, `voice/pipeline/VoiceStateMachine.kt`, `voice/pipeline/LockedScreenSpeechGuard.kt`, `voice/pipeline/WakeGreetingProvider.kt`
  - `voice/wakeword/SherpaOnnxWakeWordEngine.kt`, `WakePhraseTokenizer.kt`, `WakeWordEngine.kt`, `WakeWordPreferences.kt`
  - `voice/stt/AndroidSpeechToTextEngine.kt`, `SpeechToTextEngine.kt`
  - `voice/tts/BundledVoicePackPlayer.kt`, `CartesiaTextToSpeechEngine.kt`, `SherpaOnnxPiperTtsEngine.kt`, `PrivacySpeechRouter.kt`, `PersistentReplyCache.kt`, `SpeechTextCleaner.kt`, `PcmLoudnessNormalizer.kt`, `EmotionTuner.kt`, `VoiceBoostPreferences.kt`, `VoicePackClipJoiner.kt`
- **Local DB & Reminders:** `data/local/HistoryDatabase.kt`, `BackendConfigStore.kt`, `CartesiaConfigStore.kt`, `reminders/CustomReminderEngine.kt`, `TaskReminderScheduler.kt`, `TaskReminderReceiver.kt`
- **Services & Control:** `service/JarvisListeningService.kt`, `JarvisBootReceiver.kt`, `JarvisVoiceInteractionService.kt`, `control/JarvisAccessibilityService.kt`, `ScreenUnlockController.kt`, `UnlockSecretStore.kt`, `UnlockWakeActivity.kt`
- **UI:** `feature/home/HomeScreen.kt`, `HomeViewModel.kt`, `feature/settings/SettingsScreen.kt`, `SettingsDeviceControls.kt`, `feature/history/HistoryScreen.kt`, `feature/alerts/AlertsScreen.kt`
- **Diagnostics:** `diagnostics/DiagnosticsLog.kt`

### Git Status (Uncommitted Local Artifacts from v3 Ep2/Ep3 Work)
```text
?? brain/FINAL_GEMMA4_PROGRESSION_REPORT.md
?? brain/GEMMA4_EP2_AB_ANALYST_REPORT.md
?? brain/gemma4_ep3_surgical/
?? brain/kaggle_export/v3_litertlm_gemma4_ep2_2xt4/
?? brain/kaggle_export/v3_litertlm_gemma4_ep2_masked/
?? brain/kaggle_export/v3_litertlm_gemma4_ep2_normal/
?? brain/kaggle_export/v3_litertlm_gemma4_ep3_surgical/
?? brain/kaggle_train/gemma4_ep2_2xt4/
?? brain/kaggle_train/gemma4_ep2_gate/
?? brain/kaggle_train/gemma4_ep2_masked/
?? brain/kaggle_train/gemma4_ep2_normal/
?? brain/kaggle_train/gemma4_ep3_surgical/
?? brain/scripts/build_ep3_surgical_dataset.py
?? brain/test_platform/run_100_sklearn_eval.py
?? brain/test_platform/run_ep2_stress_eval.py
```
*(Verify `.gitignore` excludes `*.litertlm` / large weights before ever staging `brain/`.)*

---

## 4. What Changed Recently
1. **Built & audited Ep3 Surgical dataset:** `8,464` rows, `84/84` tools, `0` malformed rows, `0` eval leaks (dropped `122` pool leaks), `0` exact dupes (`6,886` dropped), `ask` reduced `8.6% → 2.33%` (`197` rows), real Gemma 4 tokenizer `max_tok = 1,337 < 1,536`.
2. **Trained & exported `gemma4_ep3_surgical`:** `2× T4 DDP`, `lr=8e-6`, `MAX_SEQ_LEN=1536`, assistant-only loss masking, `1h 41m 47s` train, `10.29 GB` peak VRAM, `hf-to-litertlm==0.1.3` (`rc=0`, `7/8` gate, `17+25=42 PASS`), `2,641,512,560 B`, SHA-256 verified.
3. **Completed true `100/100` `scikit-learn` `.litertlm` comparison:** Ep3 Surgical beat Ep2 Masked on PyTorch (`75.0%` vs `73.0%`), Tool Acc (`67.0%` / `68/100` vs `66.0%` / `67/100`), Weighted Tool F1 (`0.653` vs `0.634`), Coarse Intent (`80.0%` vs `75.0%`), Direct (`58.6%` vs `56.9%`), and STT (`75.0%` vs `50.0%`). Ep2 retained `8/8` gate, `97.0%` fmt, and Indirect (`50.0%` vs `33.3%`).
4. **Fixed report bug:** `write_md()` in `brain/test_platform/run_100_sklearn_eval.py` and lines 1 & 4 of `brain/gemma4_ep3_surgical/STRESS_100_SKLEARN_REPORT.md` no longer hardcode `gemma4_ep2_masked`.
5. **Wrote `brain/FINAL_GEMMA4_PROGRESSION_REPORT.md`** with re-verified SHA-256 checksums for all 3 keep-models.
6. **Completed Sub-Part `1A`:** Paired & connected to Realme 7 (`192.168.14.2:38107`), verified `0` old models on `/sdcard`, pushed **ONLY** `jarvis_v3_gemma4_ep3_surgical.litertlm` (`13.6 MB/s`, `185.6 s`), and confirmed exact on-device size (`2641512560 B`) and SHA-256 (`984f292366790605749b0aab9580a08e4b9ae07d06b93fb5889b125f00db2751`). Storage after upload: `13G` free / `49G`.
7. **Created & updated this `SESSION_HANDOFF.md`.**
8. **Decision locked:** Finalize `gemma4_ep3_surgical` (do **not** run blind Ep4 weight training; diminishing returns). Boost real-world accuracy via **Hybrid Router + 5 Kotlin parser rules + KV-cache reuse + clean OS stack**.

---

## 5. What Failed (Lessons Already Learned — Do NOT Repeat!)
1. **Old unmasked Ep2 (`gemma4_ep2_2xt4` & `gemma4_ep2_normal`):** `MAX_SEQ_LEN=1152` silently truncated **100% (`7,028/7,028`)** of real Gemma 4 rows (`min=1,239, median=1,256, max=1,337`), causing `1e-6` loss collapse and `50.0%` stress accuracy. Fixed permanently with `MAX_SEQ_LEN=1536` + assistant-only masking (`labels=-100` on system+user). Those regressed `.litertlm` files were deleted.
2. **Ep3 `best_val60_loss` stayed seeded at step `0` (`0.85062`):** Exported adapter is final step `529` (`val300=1.1425`, `test300=1.06054`), which still beat Ep2 on task accuracy (`75%` PyTorch, `80%` coarse intent) — always evaluate task accuracy & F1, not just cross-entropy loss.
3. **Ep3 residual weaknesses to cover in Kotlin (NOT by retraining yet):**
   - `ask` over-triggering on `10` Direct commands (`#11, #25, #34, #36, #37, #39, #43, #44, #45, #53`).
   - Polarity flips (`#2 unlock→lock`, `#33 usb_debug on→set_dnd(off)`, `#63 set_dnd(on→off)`, `#67 vol+→-`).
   - `tap(...)` fallbacks (`#3 screenshot`, `#26 notifications`, `#35 selfie`).
   - `5` bare-line format misses (`#38, #55, #89, #93, #96`).
   - `5` zero-GPU Kotlin parser wins recover **`62% → 67%` exact immediately**:
     1. `record_screen(start)` → `record_screen(on)` (`#4`)
     2. `record_screen(stop)` → `record_screen(off)` (`#5`)
     3. `call_contact(..., false, ...)` + `"on speaker"`/`"speakerphone"` in cmd/reply → `true` (`#18`)
     4. `call_contact(..., ...)` (`< 3` args) + `"whatsapp"` in cmd/reply → append `,whatsapp` (`#19`)
     5. `jarvis_protocol(...)` → `run_protocol(...)` (`#58`)
     *(Plus `12h AM/PM -> 24h HH:MM` for alarm times like `3:15 PM -> 15:15`.)*
4. **Old ADB port `192.168.14.5:46085` failed** (rotated) — **resolved** by pairing fresh at `192.168.14.2:36749` and connecting `192.168.14.2:38107` (`guid=adb-MV4TH6PFGQNNMZVO-8mNfCR`). Note: ADB daemon resets between isolated tool calls unless connected inside the same shell invocation.
5. **`UNSLOTH_RETURN_LOGITS="1"` OOMs on `T4`:** Never re-enable during training.

---

## 6. Master Phases & Detailed Phase 1 Sub-Parts Breakdown

### All High-Level Phases
- **Phase 1 (ACTIVE — Next Session):** Make J.A.R.V.I.S sit comfortably on the Realme 7 (`RMX2151`) with **Ep3 Surgical**, **voice I/O**, **Room DB**, **Hybrid Router + MiniLM support**, and **Kotlin parser/safety glue** — verified one small component at a time so zero errors cascade.
- **Phase 2:** Unified First-Party Companion App Suite (Notes, Lists, Expenses, Alarms/Timers, Reminders, Calculator, Audio Recorder, Quick Settings — direct Kotlin APIs + Room DB) + fully offline STT (EN-IN) so GMS is no longer required.
- **Phase 3:** Safe `adb` debloat of Realme UI 3.0 → measure RAM/battery baseline → full MediaTek partition backup (`nvram`, `nvdata`, `persist`, `boot`, `vbmeta`) → clean AOSP-based ROM migration with Jarvis installed as privileged system app (`priv-app`).
- **Phase 4:** Future `EDITH` vision module (on-demand load/unload camera/OCR/YOLO-Nano) + next-gen open-source `2B–3B` model swap with compact `~300–400`-token tool prompt against the same typed tool contract & `100`-cmd eval harness.

---

### Phase 1 Breakdown — Manageable One-Component-at-a-Time Sub-Parts

Work strictly **1 sub-part at a time**: edit → unit test → verify on Realme 7 → local commit → move to next.

| Sub-Part | Component | Exact Goal & Verification Gate |
|---|---|---|
| **1A** | **ADB Connect, Storage Check & Model Upload** | **DONE (`2026-12-30`).** Paired `192.168.14.2:38107`, confirmed `0` old models, pushed **ONLY** `jarvis_v3_gemma4_ep3_surgical.litertlm` to `/sdcard/Download/`, verified `2641512560 B` + SHA-256 `984f292366790605749b0aab9580a08e4b9ae07d06b93fb5889b125f00db2751`. `13G` free / `49G`. |
| **1B** | **On-Device Smoke Test (Model Alone)** | Load `jarvis_v3_gemma4_ep3_surgical.litertlm` on Realme 7 (AI Edge / `litert-lm`), confirm stable RAM usage, prefill/decode tok/s, TTFT, and 10 sanity commands (Direct, Indirect, Ignore, Non-English, Ask). |
| **1C** | **LiteRT-LM Android Runtime Wrapper (`ModelRuntime`)** | Check official LiteRT-LM Android API docs first. Wire a clean `LiteRtLmPlannerRuntime : ModelRuntime` into `ModelSlot.kt` / `AppContainer.kt` using `files/models/manifest.json` (`ModelStore`), lazy load + `unloadIfIdle`, thermal/RAM guard, and **KV-cache system-prompt prefix reuse** (prefill `system_prompt_v2.txt` once, not every turn). Unit test with `FakeModelRuntime` + verify build APK size & zero OOM on Realme 7. |
| **1D** | **Output Parser + 5 Post-Processing Rules + Safety Gate** | Parse `action \| reply` safely (including bare lines like `chat` / `find_phone`), add the **5 deterministic normalization rules** (`record_screen start/stop`, `call_contact` speaker & WhatsApp sync, `jarvis_protocol -> run_protocol`, `12h -> 24h`), route every parsed `ToolCall` through `PolicyGate`. Unit test all 5 rules + bare lines + blocked UPI apps. |
| **1E** | **Hybrid Rule Router (`LocalCommandRouter` + `BrainRouter`)** | Handle unambiguous direct commands (`lock/unlock`, `screenshot`, `go back`, `pause/next`, `mute media`, `alarm`, `timer`, `copy`, `selfie`, `shopping list`, `notes`, `kill_bg`) deterministically in `< 5 ms` *before* waking Gemma 4. Verify polarity/number ownership by rules + `0` wrong calls. |
| **1F** | **Voice I/O + Strict Mutual Exclusion End-to-End** | Verify full loop on Realme 7: `SherpaOnnxWakeWordEngine` → KWS released synchronously → chime + greeting → STT → `BrainRouter` (rules or Ep3 Surgical) → `AndroidPhoneToolExecutor` (verified action) → **Benedict pack / Cached Cartesia / Piper `en_GB`** (zero Android TTS, private data strictly Piper-only). Test interruptibility & screen-off/music wake. |
| **1G** | **Local DB & Personal Memory Foundation (Room + Keystore)** | Extend `HistoryDatabase.kt` (or clean companion tables) for: command traces (intent, confidence, resolver route `rules`/`minilm`/`gemma`/`n8n`, latency ms — **no private data in logs**), `CorrectionMemory` / learned aliases (Keystore-encrypted), and structured tool state foundations for Phase 2 apps. Unit test migrations & prove zero network calls on private/contact queries. |
| **1H** | **MiniLM Support Classifier (`FRIDAY` Tier) + Benchmark** | Benchmark quantized `all-MiniLM-L6-v2` vs `bge-small-en-v1.5` (`~20–40 MB`, target `< 60 ms`) on Realme 7 without ORT symbol clash with `sherpa-onnx`. Wire as `ClassifierResolver` (`BrainRouter` tier between Rules/CorrectionMemory and `PlannerResolver` = Ep3 Surgical) to catch messy phrasings & reject noise/Non-English *before* waking Gemma. |
| **1I** | **Phase 1 Acceptance Test & Baseline Metrics** | Run full unit test suite, build/install debug APK on Realme 7, measure real RAM peak, TTFT, battery/thermal over test session, end-to-end latency (rules `< 5 ms` vs MiniLM `< 60 ms` vs Gemma), and verify `0` crashes in `logcat -b crash`. Commit locally after each verified sub-part. |

---

## 7. What Comes Next (First 3 Actions in Fresh Session)
1. **Start straight at Sub-Part `1B` (On-device smoke test):** Load `/sdcard/Download/jarvis_v3_gemma4_ep3_surgical.litertlm` on the Realme 7 (`192.168.14.2:38107` — note port may rotate if rebooted/toggled), record real RAM usage, TTFT, prefill/decode tok/s, and run 10 sanity commands (Direct, Indirect, Ignore, Non-English, Ask).
2. **Proceed to Sub-Part `1C` (LiteRT-LM Android `ModelRuntime` wrapper):** Check official LiteRT-LM Android docs first, wire `LiteRtLmPlannerRuntime` into `ModelSlot.kt` / `AppContainer.kt` using `ModelStore` + lazy load/`unloadIfIdle` + KV-cache prefix reuse + thermal/RAM guard.
3. **Proceed sequentially through `1D` → `1E` → `1F` → `1G` → `1H` → `1I`**, testing and committing locally after each verified sub-part.

---

## 8. Key Environment & Build Details (Do Not Forget)
- **PowerShell Build Commands (always set `JAVA_HOME` + `ANDROID_HOME` explicitly!):**
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.10'
  $env:ANDROID_HOME = 'D:\Android\Sdk'
  Set-Location 'D:\N8N Automations\Jarvis'
  .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
  ```
- **ADB binary:** `D:\Android\Sdk\platform-tools\adb.exe`
- **PC RAM constraint:** Host has `~7.42 GB` RAM — never run multiple heavy local LLM servers at once on PC.
- **No paid APIs / no secrets in git.** Always verify LiteRT-LM / Android APIs against official docs before coding.
- **User preference:** Work through Phase 1 **one manageable sub-part at a time** cleanly — zero sloppy shortcuts, verify each step before advancing.
