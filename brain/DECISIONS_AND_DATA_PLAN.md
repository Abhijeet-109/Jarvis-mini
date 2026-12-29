# J.A.R.V.I.S — Locked Roadmap Decisions & Data Preparation Plan

> **Saved:** 2026-12-29  
> **Purpose:** Permanent decision memory shared between Abhijeet, Antigravity, and Claude.

---

## 1. Real Measured Baseline — Realme 7 (`RMX2151`, Google AI Edge Gallery `v1.0.25`)
*(Screenshot verified `2026-12-27 18:42:33` · `lora_adapter_int4.litertlm` · `2.460 GiB` · CPU · 256 prefill / 256 decode · 3-run avg)*

| Metric | Measured Result | Engineering Meaning |
|---|---|---|
| **Survived on stock Realme UI 3.0?** | **YES** (3/3 runs) | Unlike `3.18 GiB` GGUF (`lmkd` kill at `3.77 GiB`), `2.46 GiB` `.litertlm` stays alive |
| **Prefill speed** | **`56.69 tok/s`** | Every 100 tokens in `system_prompt` costs `~1.76 s` on cold turns |
| **Decode speed** | **`5.04 tok/s`** | Hits top of Helio G95 `~17 GB/s` LPDDR4X ceiling (`~12 tok` reply ≈ `2.4 s`) |
| **Time to first token (TTFT)** | **`4.90 s`** | Cold 256-tok prefill — **must keep prompt compact & KV prefix warm** |
| **First init time** | **`23,398.09 ms`** (`23.4 s`) | One-time cold load on boot |
| **Steady init time** | **`3,388.62 ms`** (`3.4 s`) | Warm re-init |

---

## 2. Locked 8-Step Execution Order (User Approved)
1. **Build the high-quality dataset first** (in clean shards → validate → merge).
2. **Train 2–3 baseline models** on the **exact same dataset** and **exact same frozen test split** — compare accuracy, `ON/OFF` confusion, format discipline, size, and Realme 7 speed:
   - Model A: **`unsloth/gemma-4-E2B-it`** (`2.46 GiB` INT4 — baseline we already proved converts via `hf-to-litertlm==0.1.3`!)
   - Model B: **`Qwen2.5-1.5B-Instruct`** (or **`Qwen3-1.7B`** — verify `hf-to-litertlm` support before training!)
   - Model C: **`Gemma-3-1B-it`** (or second Qwen variant — tiny **`~0.6–0.9 GiB`** INT4, fastest possible on `17 GB/s` RAM!)
   - *Rule:* Verify `hf-to-litertlm` supports the exact model architecture **before** spending Colab training time.
3. **NLP / Embeddings:** **99% English** commands! (Primary lightweight choice: **`all-MiniLM-L6-v2` INT8 ONNX (`~22 MB`, English, `~15–40 ms`)** — or `multilingual-e5-small` (`~115 MB`) only if Hinglish retrieval is later needed.)
4. **Independence confirmed:** Dataset + model bake-off come **FIRST**; NLP/embedding retrieval is **completely independent** and plugs in afterwards using the **exact same validated JSONL** as prototype vectors (zero duplicate work!).
5. **Playground + On-Device Testing:** Test all 2–3 trained models with the final master system prompt in **Obsidian & Brass Eval Bench** (`http://127.0.0.1:8090`), then benchmark each one inside **Google AI Edge Gallery** on Realme 7.
6. **Device OS Diagnosis & Tuning:** After the winning model is locked, diagnose Realme 7 RAM/thermal/CPU and apply OS/root/ROM optimizations (Magisk, `zram zstd`, `oom_score_adj`, `taskset` Cortex-A76 pinning, optional LineageOS `salaa`).
7. **Vectors & Local DB Features:** Wire Room + SQLite + FTS5 + BLOB float32 cosine scan (facts, notes, birthdays, logs, checkpoints, app manuals, L2 semantic router).
8. **Voice Gallery & Custom Voice (Later):** Store pre-recorded/cached Jarvis voice clips. *Noted:* Open-source clone test (**Qwen TTS**) performed poorly on emotional speech — revisit voice-model training only after the brain & OS are solid.

---

## 3. Data Preparation Plan (Chunked, Zero-Leak, Model-Agnostic)

### Source Scope (`brain/data/Jarvis Full Command Plan v2.md`)
- `~125` table rows across `12` command sections (`Power/Lock/Screen`, `Touch`, `Sound & Light`, `Connectivity + Dev Options`, `Calls & Messages`, `Camera & Media`, `Time/Notes/Memory/Birthdays`, `Travel`, `System Health`, `Online & Automation`, `Protocols`, `Friend Demos`).
- **Step 0 (Must happen BEFORE writing Shard 1):** Freeze **`brain/spec/tools_v2.json`** (exact tool names, parameter types, valid ranges, opposite pairs, `confirm_required`, `privilege_level`) + compact **`brain/spec/system_prompt_v2.txt`** (keep concise so cold prefill stays fast on `56.69 tok/s`!).

### Canonical Format (`JSONL` — one object per line)
One source of truth generates training formats for **Gemma 4**, **Qwen 2.5**, **Qwen 3**, AND later **SQLite vector prototypes**:
```json
{
  "id": "snd_torch_0042",
  "turn": 1,
  "kind": "direct",
  "family": "torch_enable",
  "lang": "en",
  "style": "casual_stt",
  "user": "on the touch please",
  "actions": "torch_on",
  "reply": "Torch is on, sir.",
  "requires_confirm": false
}
```
- `family` groups all paraphrases of one meaning so **splits happen by `family`, never by random row** (zero train→test leakage!).
- `actions` & `reply` follow exact `action | reply` contract; for `ignore`, `reply` is **always `""`**.

### Target Mix — `20,000` Unique Hand-Crafted Rows (in Clean Shards)
| Shard File | Kind | Target Rows | Notes |
|---|---|---:|---|
| `brain/data/shards/direct_01_power_screen.jsonl` | `direct` | 1,200 | Lock/unlock, screenshot, brightness, dark mode, timeout, rotation, reboot, emergency photo |
| `brain/data/shards/direct_02_touch_nav.jsonl` | `direct` | 1,300 | Tap, long press, scroll, zoom, show numbers, read screen, back/home/recents/close, type/copy/paste |
| `brain/data/shards/direct_03_sound_light.jsonl` | `direct` | 1,000 | Torch, volume, mute/unmute, ringer, DND, speaker, mute mic *(strict equal on/off & up/down pairs!)* |
| `brain/data/shards/direct_04_connectivity_dev.jsonl` | `direct` | 1,200 | Wi-Fi, data, airplane, hotspot, BT, NFC, location, battery saver, wireless debug + port readout |
| `brain/data/shards/direct_05_calls_messages.jsonl` | `direct` | 1,200 | Call (normal/speaker/WA), redial, answer/reject/end, SMS, WhatsApp, Instagram DM, email, notifications |
| `brain/data/shards/direct_06_camera_media.jsonl` | `direct` | 900 | Photo/selfie/mode, video, last photo/share, play/pause/next/prev, search in app |
| `brain/data/shards/direct_07_time_notes_memory.jsonl` | `direct` | 1,200 | Alarm, timer, reminder, calendar, notes, remember/recall/forget, calc, time/date, **birthdays** |
| `brain/data/shards/direct_08_travel.jsonl` | `direct` | 600 | Navigate/mode/stop/ETA, share location, find phone, where am I |
| `brain/data/shards/direct_09_health.jsonl` | `direct` | 700 | Battery/health/temp/estimate, CPU/RAM/storage/network/usage, clear cache, stop/uninstall, diagnostics, logs |
| `brain/data/shards/direct_10_online_proto_demo.jsonl` | `direct` | 700 | Web search, weather/news/translate, n8n flow, Drive/Keep, research, **protocols**, **friend demos** |
| `brain/data/shards/indirect_01..05.jsonl` | `indirect` | 2,400 | Implicit complaints & slang (*"pitch black"*, *"too loud"*, *"enough juice"*, *"viva exam"*) |
| `brain/data/shards/ignore_01..07.jsonl` | `ignore` | 3,600 | Hard negatives containing tool keywords (movies, past tense, third-party talk, TV, questions) — **`reply: ""`** |
| `brain/data/shards/ask_01..03.jsonl` | `ask` | 1,400 | Missing target/value, bare pronouns (`"lower it"`, `"change it to 50"`), ambiguous times |
| `brain/data/shards/chat_01..03.jsonl` | `chat` | 1,600 | `"jarvis you up"`, persona banter, concise dry wit |
| `brain/data/shards/multi_followup_01..02.jsonl` | `multi_followup` | 1,000 | 2–3 turn chains (`call → speaker → cut`, `brightness → dimmer → ok`, `play → pause → next`) |
| **TOTAL** | **All 6** | **`20,000`** | **~40–45 clean chunks of ~450–500 rows, validated after every batch** |

### Quality Rules (Hard Gates Enforced by `validate_dataset.py` v2)
1. **Language:** **95–99% natural Indian/casual English** (polite, lazy, rushed, annoyed, fragments, broken English). Optional **1–5% ultra-common Hinglish** only if confirmed.
2. **STT Realism (~15%):** realistic transcription mistakes (`touch`↔`torch`, `call mom`→`all mom`, dropped filler, word-order flips like `phone the off`).
3. **Opposite-Pair Symmetry:** equal counts for `on/off`, `up/down`, `mute/unmute`, `lock/unlock`, `open/close`, `start/stop`.
4. **Pilot Bugs Explicitly Fixed:**
   - **Verb-vs-sign check:** `dim/lower/quieter/decrease/kam` → negative `-`, `brighter/louder/increase/badhao` → positive `+`.
   - **Zero template leaks:** reject `(+/-percent)`, blank args, unapproved `{placeholders}`.
   - **Silent `ignore`:** `reply` MUST be `""`.
   - **Title-case fictional contacts only** (never real contacts — privacy rule!).
5. **No duplicates / no conflicting labels / no test leak:** compare against `brain/data/test_sentences.txt` if present; split **80% train / 10% dev val / 10% frozen test** strictly by `family`.
6. **Batch Merge Script (`build_dataset_v2.py`):** merges all validated shards → outputs canonical `jarvis_v2_{train,val,test}.jsonl` + `dataset_audit_report.md` (tool histogram, opposite-pair balance, length stats, 50 random sample rows).

### Recommended Fast-vs-Full Size Check
- **`12,000` rows** (faster build, ~60 direct/tool): great if you want to start training the 3-model bake-off quickly.
- **`20,000` rows** (full target, ~100 direct/tool): best generalization across ~100+ v2 tools — **same `.litertlm` file size**, zero runtime cost!

---

## 4. Open Questions Before Generating Shard 1
1. **Scope:** All **~100+ v2 tools** from `Jarvis Full Command Plan v2.md`, OR trim deferred/fragile ones (like `send_instagram`, `cpu_status`, `app_log_read`) until later?
2. **Size:** Start with **`12,000`** rows or go straight to **`20,000`** rows?
3. **Language:** Strict **`100%` English** or **`95%` English + `5%` common Hinglish**?
