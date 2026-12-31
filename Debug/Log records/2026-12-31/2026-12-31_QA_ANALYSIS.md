# J.A.R.V.I.S QA Engineering Analysis — `2026-12-31`

> **Log pulled from:** `/sdcard/Android/data/com.jarvis.assistant/files/logs/jarvis_debug_log.jsonl`  
> **Device:** Realme 7 (`RMX2151`, `192.168.14.5:39669`)  
> **Session window:** `2026-12-31 00:45:14.830` → `00:56:06.083` (`~11 min`, `49` entries)  
> **Local archive:** `Debug/Log records/2026-12-31/` (`jarvis_debug_log.jsonl`, `device_snapshot.txt`, `logcat_crash.txt`, `logcat_jarvis.txt`)  
> **Crashes:** **`0`** (zero `jarvis` / `litertlm` / `sherpa` / `onnx` crashes in `logcat_crash.txt`)

---

## 1. JSONL Log Structure (How Every Line Is Stored)

Each line in `jarvis_debug_log.jsonl` is one self-contained JSON object:

```json
{
  "ts": "2026-12-31T00:56:06.083",
  "event": "turn | ignore | blocked | stt_retry",
  "heard": "Set the brightness to 30%",
  "route": "RULES | GEMMA4 | POLICY | STT",
  "tool": "set_brightness",
  "raw_model": "set_brightness(30) | Brightness at 30%, sir.",
  "reply": "Brightness at 30%, sir.",
  "stt_ms": 0,
  "route_ms": 0,
  "llm_ms": 8564,
  "total_ms": 8564,
  "ok": true
}
```

---

## 2. Session Telemetry Summary (`n = 49` events)

| Category | Count | Share | Latency (ms) | Notes |
|---|---:|---:|---|---|
| **`stt_retry`** | `27` | `55.1%` | — | `23×` `"Didn't catch that"`, `2×` `"interrupted"`, `2×` `"busy"` |
| **`GEMMA4` (ignore)** | `4` | `8.2%` | `2,555–2,745 ms` (avg `2,635 ms`) | Clean silent ignores (`so end of the year`, `30 a.m.`) |
| **`GEMMA4` (action/chat/ask)** | `10` | `20.4%` | `4,492–32,424 ms` (median `5,135 ms`) | `32,424 ms` = cold load; `22,749 ms` = session/RAM swap spike |
| **`RULES` (instant)** | `4` | `8.2%` | **`0 ms`** | `time` × `3`, `date` × `1` |
| **Jarvis Crashes** | **`0`** | `0%` | — | Clean |

---

## 3. Seven Verified Bugs Caught (Hardcore QA Findings)

| # | Severity | Bug | Exact Log Evidence | Root Cause | Exact Fix |
|---:|---|---|---|---|---|
| **1** | **CRITICAL** | **Silent Fake Success (Lying to User!)** | `00:56:06` `set_brightness(30)` → spoke `"Brightness at 30%, sir."` (`ok:true`). Same for `nav_action(home)` (`00:49:39`) and `set_ringer(vibrate)` (`00:54:03`). | `executeParsedModelTool()` returned `null` for unimplemented tools, and `VoiceCoordinator` fell through to speaking `filledReply` as if it succeeded! | **Never** speak a tool's success reply unless executed & verified. Wire `set_brightness`, `adjust_brightness`, `nav_action`, and `set_ringer` cleanly! |
| **2** | **HIGH** | **`adjust_volume(70)` emitted instead of `set_volume(70)`** | `00:54:20` `"jarvis turn off the volume to the 70%"` → `adjust_volume(70)` | Gemma omitted `+/-` and picked `adjust_volume` for an absolute target. | In `GemmaOutputParser`, if `adjust_volume(N)` has no `+`/`-` sign (`0..100`), rewrite to `set_volume(N)`. |
| **3** | **HIGH** | **`27` STT retry spam events (`55.1%` of session)** | `00:48:36–38` `"interrupted"` / `"busy"` loop; `~5.4 s` silence cycle at `rearm_ms=160` | Too-short `160 ms` re-arm hammers `SpeechRecognizer`. | Increase backoff (`600 ms` no-match, `1,500 ms` busy/error) and only log real errors / transcripts (or keep retry rate counters). |
| **4** | **HIGH** | **Easy Direct Commands Hitting Gemma (`4.5–22.7 s`)** | `"turn off the flash"` (`4.63 s`), `"what date it is"` (`4.90 s`), `"lock the device"` (`4.53 s` / `22.75 s`), `"Set the brightness to 30%"` (`8.56 s`), `"back to home"` (`5.21 s`). | Missing synonyms in `LocalCommandRouter` / `VoiceCoordinator`. | Add those exact instant rules (`< 5 ms`, **1000× faster** than Gemma!). |
| **5** | **MEDIUM** | **Opposite Polarity / Hallucination on Weak Inputs** | `00:54:03` `"I am unable to hear you"` → `set_ringer(vibrate)` (**silenced phone!**); `00:46:08` `"is it late"` → `ask | Which app's activity level...` | 2B LLM guessed wrongly on ambiguous short English. | Add instant `"can't hear you" / "unable to hear you"` → volume up / speaker check rule + MiniLM router. |
| **6** | **MEDIUM** | **`stt_ms` and `route_ms` always logged as `0`** | All `49` JSONL rows show `"stt_ms":0,"route_ms":0`. | Timestamps were not passed into `ConversationDebugLogger.logTurn()`. | Record real `sttStartMs`, `routeMs`, `llmMs`, `ttsStartMs`, and `totalMs`. |
| **7** | **WATCH** | **Device Storage Dropped to `7.5G` Free (`85%` used) & RAM Tight** | `device_snapshot.txt`: `41G/49G` used (`7.5G` free), `5,534/5,635 MB` RAM used (`1,921 MB` swap!). | Stock Realme UI bloat + caches + model (`2.4G`). | Monitor storage closely; never duplicate `.litertlm` files; keep cold voice archives on SD card later. |

---

## 4. Fast Voice Storage & Retrieval Design (For Today's Implementation)

To eliminate playback delay and scale to a **vast Cartesia Benedict voice library**:
1. **Binary Indexed Local Voice Pack (`voice_index.bin` + `voice_pack.dat` or SQLite BLOB + LRU RAM):**
   - Instead of hundreds of separate `.pcm` files opened one by one via `AssetManager` / filesystem, store clips in **one contiguous memory-mapped binary pack (`mmap` / `FileChannel`)** indexed by `SHA-256(normalizedText) -> (offset, length)` + **top `100` hot replies pinned in RAM (`< 10 MB`)**.
   - Lookup latency: **`< 0.1 ms`** hash lookup, **`< 5 ms`** playback start (zero GC churn, zero disk fragmentation).
2. **Pre-generate all core replies as full natural Benedict sentences** (never choppy `6 ms` stitched fragments).
3. **Cache every live Cartesia reply automatically** into the same indexed cache (write-through to disk + RAM LRU).
