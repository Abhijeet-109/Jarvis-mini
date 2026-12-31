# J.A.R.V.I.S — Finalized Single-Track Engineering Plan (`RMX2151`)

> **Status:** FINALIZED — awaiting explicit user approval before modifying app code  
> **Updated:** `2026-12-30`  
> **Device:** Realme 7 (`RMX2151`, Android 12 / API 31, `arm64-v8a`, `5.50 GiB` usable RAM, `13G` free after Ep3 upload)  
> **Finalized LLM:** `/sdcard/Download/jarvis_v3_gemma4_ep3_surgical.litertlm` (`2,641,512,560 B`, SHA-256 verified, `60.53 tok/s` prefill, `4.98 tok/s` decode, `2.5–5.6 s` warm turns)  
> **Zero split-brain rule:** One locked decision per component, verified against real codebase files, real device output, and Claude's AAR/KWS check.

---

## Locked Architecture Decisions (No Maybes)

| Layer | Locked Choice | Why This One (Verified Impact) |
|---|---|---|
| **1. Wake Word** | **`sherpa-onnx` Zipformer KWS** on **`AudioSource.VOICE_RECOGNITION`** — **NO `NoiseSuppressor`, NO `AutomaticGainControl`** | Android compatibility rules expect `VOICE_RECOGNITION` unprocessed; AGC boosts distant TV speech. *(Corrects previous NS/AGC suggestion.)* Current `WakeSensitivityConfig` (`score=2.85`, `thr=0.155`) was never swept on real mic WAVs. |
| **2. TV / Stranger Rejection** | **`sherpa-onnx` `3D-Speaker CAM++` (`FP16`, `~14 MB`, `~70 ms` on ARM64)** right *after* a wake hit | Runs inside the **existing** `sherpa-onnx` AAR (zero extra `.so`). `FP16` is **faster** than `INT8` (`~70 ms` vs `~287–330 ms`) on ARM64 mobile CPUs. Rejects TV/other people saying `"Hey Jarvis"`. |
| **3. STT (Online = Offline, ZERO Google Cloud)** | **`sherpa-onnx` local C++ STT** (identical online & offline, zero network) — **exact model locked by real `RMX2151` WAV benchmark in Step 2:** `Whisper-tiny.en INT8` (`~75 MB`) vs `Streaming Zipformer EN` (`~20–50 MB`) | **Zero Google cloud**, **zero API keys**, **identical speed & accuracy online and offline**, runs in **C++** inside the already-bundled `sherpa-onnx` AAR. |
| **4. Intent Router (`FRIDAY` Tier)** | **`all-MiniLM-L6-v2` INT8 (`~22–25 MB`, `~10–25 ms`)** + `com.microsoft.onnxruntime:onnxruntime-android:1.22.0` | Half the layers of `bge-small` (faster on `RMX2151` CPU). `sherpa-onnx-static-link-onnxruntime-2.0.4.aar` exports zero `Ort*` symbols and bundles no `libonnxruntime.so` (no `pickFirst`, keep `abiFilters = arm64-v8a`). Kotlin BERT WordPiece tokenizer + **mean pooling** + L2 normalize + in-memory binary vector index (`~2–5 MB`). |
| **5. Reasoning Brain** | **`gemma4_ep3_surgical.litertlm`** via `com.google.ai.edge.litertlm:litertlm-android` | Already verified on `RMX2151`. Reuses `Conversation` KV-cache so warm turns run in `2.5–5.6 s` instead of `22.4 s`. Auto-unloads when idle. |
| **6. Parser & Safety** | **Hardened Parser** (`\|` **and** ` - `, bare lines, 6 fixer rules) + **`PolicyGate`** | Fixes `jarvis_protocol(lock)->run_protocol(lockdown)`, `record_screen(start/stop)->on/off`, `call_contact` speaker/WhatsApp args, `12h->24h`, and hard-blocks UPI/banking apps. |
| **7. Voice Out (TTS)** | **Cartesia Benedict ONLY** — streaming online (`AudioTrack`) + disk cache + **full-sentence** pre-rendered PCM preloaded in RAM. **Remove Piper / robotic fallback completely.** | Fixes the root causes found in `BundledVoicePackPlayer.kt` (only 2 regex templates + disk reads on every call with zero RAM cache) and `VoicePackClipJoiner.kt` (choppy `6 ms` linear splice of mismatched-prosody clips). *Privacy note: uncached dynamic private names offline display as text rather than going to Cartesia cloud.* |
| **8. Local DB & Voice Archive** | **Clean Fresh `JarvisDatabase` (Room, `fallbackToDestructiveMigration()`)** | No migration boilerplate during testing phase. Tables: `history_entries`, `command_traces` (full ms breakdown), `correction_memory` (Keystore-encrypted for private aliases), `voice_recordings` (local `16 kHz` WAV metadata for future fine-tuning). |
| **9. OS Integration** | **Grant 4 missing permissions** (`READ_CALL_LOG`, `ANSWER_PHONE_CALLS`, `BLUETOOTH_CONNECT`, `READ_PHONE_STATE`) + **set J.A.R.V.I.S as Default Digital Assistant** | Full call/headset/lock-screen control in this cycle. |

---

## Locked Execution Steps (One Verified Gate at a Time)

| Step | Work Done | Exact Verification Gate |
|---:|---|---|
| **1** | **Grant 4 Missing Permissions + Record Real `RMX2151` Mic Corpus** | Grant permissions via `adb shell pm grant` (or app prompt). Record 50 wake phrases at `1 m` & `3 m` + 10–60 min TV noise through the worn `RMX2151` mic (`VOICE_RECOGNITION`, raw `16 kHz` PCM, no NS/AGC). |
| **2** | **Offline Sweep: Wake Word + `CAM++` + Local STT (`Whisper-tiny.en` vs `Zipformer`)** | Replay the **exact same real `RMX2151` WAVs** on PC through: (a) `sherpa-onnx` KWS sweep (`score 1.0–2.0`, `threshold 0.15–0.35`, preferring `"Hey Jarvis"`), (b) `CAM++ FP16` speaker verification, and (c) `Whisper-tiny.en INT8` vs `Streaming Zipformer EN`. Lock winning numbers **once** (`>= 90%` wake hits, `<= 1` false hit/hr, lowest WER/latency). |
| **3** | **Fix Cartesia Benedict Playback (Kill Choppy Joining & Remove Piper)** | Stream live Cartesia PCM directly into `AudioTrack`, cache every reply on disk, preload full-sentence core clips into RAM (`< 20 ms` start latency, zero disk stalls, zero Piper). Unit test cache hits + zero-Piper routing. |
| **4** | **Build `all-MiniLM-L6-v2` INT8 + English Vector DB + ORT Smoke Test** | Export `all-MiniLM-L6-v2` INT8 + `intent_vectors.bin` + `vocab.txt` + `labels.json` on PC. Add `onnxruntime-android:1.22.0` (no `pickFirst`). Write Kotlin WordPiece tokenizer + mean pooling + L2 normalize. Smoke-test **KWS + MiniLM in the same process** on `RMX2151`. |
| **5** | **Wire `LiteRT-LM` + Parser (`\|` & ` - `, 6 Rules) + `PolicyGate` + `LocalCommandRouter`** | Add `litertlm-android`, load `jarvis_v3_gemma4_ep3_surgical.litertlm` with reused KV-cache, route `Rules (<5 ms) -> CorrectionMemory -> MiniLM (<25 ms) -> Gemma 4 (2.5–5.6 s)`. Full unit tests (including `"take me home"` -> Maps, UPI hard-block, `0` private network calls). |
| **6** | **Rebuild Clean Room DB (`fallbackToDestructiveMigration()`)** | Add `command_traces`, `correction_memory`, `voice_recordings`. Wire Diagnostics logging + opt-in local WAV saving. |
| **7** | **Install on `RMX2151`, Set Default Digital Assistant & Run Full E2E Table** | Build (`testDebugUnitTest assembleDebug`), install via ADB, set Default Assistant to J.A.R.V.I.S, run full live test table (`wake`, `STT`, `rules`, `MiniLM`, `Gemma 4`, `tools`, `Benedict voice`, `privacy`, `0` crashes in `logcat -b crash`). |

---

## Impact Summary (What Changes vs What Stays Safe)
- **Kept untouched:** All 3 Gemma `.litertlm` backups on PC, `PolicyGate` UPI/banking hard-block, Keystore-encrypted privacy boundary, exact `AlarmManager` alerts, UI design.
- **Removed:** Piper robotic TTS fallback; Google `SpeechRecognizer` cloud dependency; old choppy `6 ms` clip-stitching reliance for core phrases; migration boilerplate on dev Room DB.
- **APK size impact (arm64-v8a only):** `+~22–25 MB` (`MiniLM` INT8) + `+~14 MB` (`CAM++` FP16) + `+~12–18 MB` (`onnxruntime-android`) + `+~20–75 MB` (chosen `sherpa-onnx` local STT) — total well within our `250 MB` APK budget (`Gemma 4` stays external on `/sdcard/Download/`).
- **RAM impact:** Always-on tier (`KWS + CAM++ + MiniLM`) stays lightweight; `Gemma 4` loads lazily on demand and auto-unloads when idle.
