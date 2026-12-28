# J.A.R.V.I.S — Master Engineering Plan, NLP Architecture & RMX2151 OS/ROM Research

> **Prepared:** 2026-12-28  
> **Target Device:** Realme 7 (`RMX2151`, codename `salaa` / platform `RM6785`, SoC **MediaTek Helio G95 / MT6785**, `2× Cortex-A76 @ 2.05 GHz + 6× Cortex-A55 @ 2.0 GHz`, **Mali-G76 MC4**, `~17 GB/s` LPDDR4X, **`5.50 GiB` total RAM**, Android 12 / Realme UI 3.0, `arm64-v8a`)  
> **Inputs Reconciled:** `brain/data/Jarvis Full Command Plan v2.md`, `brain/data/Jarvis_NLP_and_Android_Engineering_Plan.md`, `brain/spec/system_prompt.txt`, `brain/SESSION_REPORT_2026-12-27.md`, `brain/LITERTLM_ANALYST_REPORT_2026-12-27.md`  
> **Goal:** Model-first complete blueprint — understand the full phone stack (BROM → ROM → Kernel → OS), pick the right local NLP + embedding + memory + LLM architecture, fix every verified bug from our pilot runs, and lay out manageable phases through dataset → training → `.litertlm` → on-device testing. *(App UI redesign & full tool wiring come after the model & runtime are locked.)*

---

## 1. Android Internals Explained Simply (BROM → Bootloader → Preloader → LK → Kernel → ROM)

When you press the power button on your Realme 7 (`RMX2151`), the phone does **not** jump straight into Android. It wakes up through a strict chain of small programs, each one trusting and launching the next:

```text
Power Button Pressed
   │
   ▼
[1] BROM (Boot ROM)             ← Hardwired INSIDE the Helio G95 silicon chip. Cannot be erased.
   │                               Listens on USB (Vol+ & Vol- held) for factory recovery / mtkclient.
   ▼
[2] Preloader                   ← Tiny MediaTek binary in flash. Wakes up LPDDR4X RAM + clocks.
   │
   ▼
[3] LK (Little Kernel)          ← The bootloader. Shows Realme logo, checks `seccfg` lock flag,
   │                               exposes fastboot mode, checks if boot.img is signed.
   ▼
[4] Android Kernel (boot.img)   ← Linux 4.14.x kernel. Drives CPU, RAM, GPU, mic, Wi-Fi, camera,
   │                               ZRAM swap, `lmkd` memory killer, `cpuset` scheduling.
   ▼
[5] Vendor + System (ROM)       ← Realme UI 3.0 (bloated stock) OR LineageOS / Evolution X (clean AOSP).
   │                               Runs Android Framework, SystemUI, Accessibility, apps.
   ▼
[6] Jarvis App / Daemon         ← Wake word → STT → NLP/Vector/LLM → PolicyGate → Tool Executor → TTS.
```

### Plain-English Glossary of Every Term

| Term | What it really is | Analogy | Why it matters for Jarvis on `RMX2151` |
|---|---|---|---|
| **BROM** | Read-only code etched directly into the MediaTek MT6785 chip at the factory. Runs **before** flash memory or Android. | The BIOS chip soldered inside a PC motherboard (cannot be deleted). | Lets **`mtkclient`** talk directly to the chip over USB (Vol Up + Vol Down) even though Realme killed their official "Deep Testing" unlock server. |
| **Preloader** | First software read from phone storage. Initializes the 6 GB LPDDR4X RAM chips and power rails. | Motherboard POST / RAM training step. | **Do not corrupt or overwrite with the wrong device's preloader.** Always dump a full backup with `mtkclient` first. |
| **LK (Little Kernel)** | The bootloader (`lk.img` / `lk2.img`). Decides whether to allow `fastboot`, checks the `seccfg` unlock bit, and boots `boot.img`. | GRUB / UEFI boot menu. | Stock Realme UI 3.0 hides/locks fastboot. On `RM6785`, `mtkclient` unlocks `seccfg`, and community docs (`RM6785-docs`) describe using the right LK / Realme UI 2.0 base to enable full fastboot. |
| **Bootloader Unlock** | Flipping the `seccfg` lock flag from `locked` to `unlocked` so LK stops rejecting custom `boot.img` / ROMs. | Disabling Secure Boot in a PC BIOS. | First-time wipe of `userdata`/`metadata` happens once. After this, you can flash Magisk, KernelSU, custom kernels, or full ROMs. |
| **Kernel (`boot.img`)** | The Linux brain connecting hardware (CPU cores, RAM, Mali GPU, thermal sensors, mic) to Android. | Windows NT kernel / Linux `vmlinuz`. | Controls **RAM compression (`zram`/`zstd`)**, **memory killing (`lmkd`)**, **CPU core pinning (`taskset`)**, and **Magisk / KernelSU root hooks**. |
| **Custom ROM** | A complete replacement Android OS (e.g. LineageOS, crDroid, Evolution X) built for `salaa` (`RM6785`). | Installing clean Debian/Arch instead of bloated OEM Windows. | **Huge win for a 6 GB RAM AI phone:** strips ~1–1.5 GB of ColorOS/Realme UI background bloat, freeing real RAM for your local AI model! |
| **Root (Magisk / KernelSU)** | Gives approved processes Linux **UID 0 (`root`)** privilege. | Administrator / `sudo` on Linux. | Lets Jarvis pin its process priority (`oom_score_adj`), lock LLM threads to Cortex-A76 cores, tune ZRAM, and read `/proc` + `/sys` directly. |
| **Shizuku** | Runs a tiny helper daemon with **`shell` (UID 2000)** privilege via Wireless Debugging (or root). | Running `adb shell` from inside your phone without a PC. | Gives Wi-Fi/data/airplane/Bluetooth/location/`am force-stop`/`pm trim-caches`/`settings put` **without** modifying Android partitions. |
| **`priv-app` + XML** | Putting Jarvis APK in `/system/priv-app/` with `/system/etc/permissions/privapp-permissions-jarvis.xml` (requires root/ROM). | Built-in OS service with permanently granted rights. | Gives `WRITE_SECURE_SETTINGS`, `READ_LOGS`, `DUMP`, etc. **permanently across reboots** with zero Shizuku re-pairing! |

### Verified `mtkclient` / `RMX2151` Bootloader Reality Check
- **Repo:** https://github.com/bkerler/mtkclient
- **Device Docs:** https://realme-mt6785-devs.github.io/RM6785-docs/
- **Important firmware caveat (from XDA + RM6785 community docs):**
  - Later **Android 12 / Realme UI 3.0** security patches can block direct BROM exploits or fastboot entry on some builds.
  - Community guides commonly recommend **checking your exact region/build first**, backing up critical partitions (`preloader`, `lk`, `nvram`, `nvdata`, `boot`, `vbmeta`), and if BROM/fastboot is blocked on Realme UI 3.0, temporarily rolling back to **Realme UI 2.0 (Android 11)** to run the `mtkclient` unlock (`python mtk e metadata,userdata,md_udc` → `python mtk da seccfg unlock`), then patching/upgrading cleanly.
  - **Custom ROM codename:** **`salaa`** (`RM6785` family — Realme 6 / 7 / Narzo 20 Pro / Narzo 30 4G).
  - **Active/recent ROM families on XDA (`salaa`):**
    - **LineageOS** — lightest, cleanest, fewest background services (**best choice for Jarvis AI RAM headroom**).
    - **crDroid** — LineageOS-based with extra performance/customization toggles.
    - **Evolution X (`salaa`)** — Pixel-like Android 15/16 builds (note: the April 2026 `11.6.3` listing on XDA was marked **no longer maintained**, so check active maintainer status before flashing).
    - **Common MT6785 ROM caveat:** Minor OEM bugs (sometimes VoWiFi / ViLTE) depending on the Realme UI 2.0 vendor tree base — irrelevant if the phone is a dedicated Jarvis test unit.

---

## 2. How to Optimize the OS & Kernel Specifically for Jarvis (Concrete Examples)

Because your Realme 7 is a **dedicated dev/test device** with no personal data, we can turn it into a purpose-built **offline AI appliance** — step by step, without guessing.

### Hardware Ceiling You Are Designing Around (`MT6785` / Helio G95)
- **CPU:** `2× Cortex-A76 @ 2.05 GHz` (fast, supports ARMv8.2-A `asimddp` dot-product!) + `6× Cortex-A55 @ 2.0 GHz` (slow, efficient)
- **GPU:** `ARM Mali-G76 MC4` (Bifrost) — **OpenCL is more mature than Vulkan compute** on this chip; Vulkan ML shaders frequently crash or lack cooperative-matrix extensions.
- **Memory Bandwidth:** **`~17 GB/s` (LPDDR4X)** — LLM token decoding is **memory-bandwidth bound** (every generated token reads every model weight from RAM!).
  - Practical ceiling for a `2.46 GiB` model on `17 GB/s` → roughly **`~2–5 tok/s`** CPU decode (even with optimization).
  - Practical ceiling for a **`0.7–1.1 GiB` (`1B–1.5B` INT4)** model → **`~8–16 tok/s`** CPU decode — **3× faster** AND **far less RAM pressure!**
- **RAM:** `5.50 GiB` total usable (`~2.0–2.5 GiB` free on stock Realme UI 3.0 right now).

### 6 Real OS-Level Optimizations (What Each One Does + Exact Example)

#### Optimization 1: Replace Stock Realme UI 3.0 with Debloated LineageOS (`+1.0 to +1.5 GiB` Free RAM)
- **Why:** ColorOS/Realme UI runs dozens of persistent daemons (`oplus`, `heytap`, `glance`, telemetry, duplicate galleries/stores) consuming **`~2.5–3.2 GiB` RAM**. A clean LineageOS/AOSP build with **minimal/no GApps (microG or pico)** idles around **`~1.1–1.5 GiB` RAM**.
- **Real impact:** Remember our PocketPal crash (`lmkd` killed `com.pocketpalai` at **`3.77 GiB` RSS+swap** on stock Realme UI). On debloated LineageOS, that extra **~1.2 GiB** RAM is the difference between crashing and staying alive alongside wake word + STT + embedding model + Piper TTS.

#### Optimization 2: `zram` Compression Switch to `zstd` (More Effective Memory Without Flash Wear)
- **Simple idea:** Android compresses idle RAM pages instead of hitting slow storage. Older builds use `lz4` (fast, lower ratio). **`zstd`** packs significantly more memory into the same physical RAM block with minimal CPU hit.
- **Example (root boot script via Magisk `service.d/`):**
  ```sh
  swapoff /dev/block/zram0
  echo 1 > /sys/block/zram0/reset
  echo zstd > /sys/block/zram0/comp_algorithm
  echo 4G > /sys/block/zram0/disksize
  mkswap /dev/block/zram0
  swapon -p 100 /dev/block/zram0
  sysctl -w vm.swappiness=80
  ```
- *Note:* Verify the device kernel supports `zstd` first via `cat /sys/block/zram0/comp_algorithm` (if not, `lz4` stays the safe fallback).

#### Optimization 3: Pin Jarvis Against Android's Memory Killer (`oom_score_adj`)
- **Simple idea:** Every Linux/Android process has a kill score from `-1000` (never kill) to `+1000` (kill first). Normal apps sit around `0` to `+900`.
- **Example (root):**
  ```sh
  PID=$(pidof com.jarvis.assistant)
  echo -800 > /proc/$PID/oom_score_adj
  ```
- **Honest limit:** This protects Jarvis **from background eviction** while other apps get killed first. It does **not** magically create RAM if a model literally exceeds physical RAM + swap — you still must keep total footprint inside the RAM budget.

#### Optimization 4: big.LITTLE CPU Core Pinning (`taskset`)
- **Simple idea:** Don't let the LLM inference thread bounce onto slow Cortex-A55 cores (or let background noise steal the 2 fast Cortex-A76 cores!).
- **Example (cores `6,7` = `0xC0` are the 2× Cortex-A76; cores `0-5` = `0x3F` are the 6× Cortex-A55):**
  ```sh
  # Pin LLM inference worker threads strictly to the 2 fast Cortex-A76 cores
  taskset -p 0xC0 $LLM_TID
  # Pin low-load background wake-word listener to efficiency cores
  taskset -p 0x3F $KWS_TID
  ```
- **Result:** Lower variance/jitter on prefill and response latency, cooler idle wake-word listening.

#### Optimization 5: Install Jarvis as a System `priv-app` (No More Shizuku Re-Pairing)
- **Simple idea:** On a rooted device or custom ROM, place `Jarvis.apk` under `/system/priv-app/Jarvis/` with an allowlist XML at `/system/etc/permissions/privapp-permissions-jarvis.xml`:
  ```xml
  <permissions>
    <privapp-permissions package="com.jarvis.assistant">
      <permission name="android.permission.WRITE_SECURE_SETTINGS"/>
      <permission name="android.permission.READ_LOGS"/>
      <permission name="android.permission.DUMP"/>
      <permission name="android.permission.FORCE_STOP_PACKAGES"/>
      <permission name="android.permission.INTERACT_ACROSS_USERS"/>
    </privapp-permissions>
  </permissions>
  ```
- **Result:** Permanent elevated permissions across reboots — **zero USB/Shizuku setup needed** after boot. *(Still follow Android's rules: never pass raw LLM text directly into a root shell! Only call fixed, allowlisted Kotlin functions.)*

#### Optimization 6: Strip Unnecessary Android Overhead + Thermal/CPU Sanity
- Disable animations (`settings put global window_animation_scale 0`), remove unused system apps (Facebook/HeyTap/Glance/unused GMS bloat), lock Jarvis outside Doze (`dumpsys deviceidle whitelist +com.jarvis.assistant`).
- On `mt6785`, stick to **LiteRT-LM CPU (XNNPACK) backend** as the reliable default; benchmark **OpenCL** second (only adopt if faster & stable on Mali-G76 MC4); skip Vulkan compute unless tested crash-free.

### What Root / Custom ROM Will NOT Fix (Myth Busting)
| Claim | Reality |
|---|---|
| "Root makes Accessibility taps faster" | **False.** Accessibility speed is bounded by app redraw/UI thread, not root. Latency comes from the **AI model**. |
| "Root means Android can never kill Jarvis" | **False.** Setting `oom_score_adj = -800` stops normal eviction, not kernel OOM if total RAM runs out. |
| "Root lets MediaProjection record screen silently forever" | **False on Android 14+** (per-session consent required unless patched at AOSP framework level in your own custom ROM build). |
| "Unlocking with stored PIN via Accessibility is clean" | **Fragile / insecure.** Keep lock-screen control tightly gated; never rely on voice-match alone to unlock or wipe. |
| "LLM can run raw root shell commands directly" | **Never do this.** LLM outputs only **allowlisted function names + validated typed parameters** checked by Kotlin `PolicyGate`. |

---

## 3. NLP, Embedding Model, Vector DB & Local Memory Architecture

You asked for two things that fit together cleanly:
1. **Strong natural-language understanding without retraining every time you add a phrase** (`"I can use some light here"` → `torch_on`).
2. **A small local DB inside the phone** storing facts, notes, logs, checkpoints, and semantic memory.

### The 4-Layer Hybrid Architecture (Best of Both Worlds!)

Instead of forcing **either** vector search alone (fails on ON/OFF!) **or** the LLM alone (slow for simple commands!), run them in a clean **tiered cascade**:

```text
Microphone → STT (text) → Normalizer (casing, fillers, Hinglish/typo cleanup)
   │
   ▼
[Layer 1] Fast-Path Rules & User Aliases (<1 ms, 0 MB extra)
   ├─ Exact/verified user aliases ("my study mode" → study protocol)
   ├─ Safety/exit phrases & active-call shortcuts
   └─ Deterministic slot extraction (numbers, HH:MM, durations, names)
   │
   ▼ (no certain hit)
[Layer 2] On-Device Embedding + Local Vector Index (~40–150 ms)
   ├─ Embeds sentence → compares against labelled command prototypes in Room/SQLite
   ├─ Retrieves Top-K similar intents + similarity score
   ├─ **CRITICAL GUARD:** Separate Direction/Negation/Question Gate!
   │    ("wifi on" vs "wifi off", "is torch on?", "don't turn torch on" MUST NOT fire on cosine similarity alone!)
   └─ If confidence >= high threshold AND polarity/slots clean → EXECUTE (zero LLM wait!)
   │
   ▼ (ambiguous, indirect, Hinglish mix, multi-action, multi-turn, or chat)
[Layer 3] Fine-Tuned Local LLM (.litertlm, Gemma 4 E2B or 1B–1.5B fallback)
   ├─ Handles indirect intent ("bro it's pitch black here" → torch_on)
   ├─ Handles multi-action chaining ("torch off and lock the phone")
   ├─ Handles multi-turn context ("call rohan" → "put him on speaker")
   └─ Handles hard ignore / ask / chat / witty butler reply
   │
   ▼
[Layer 4] Deterministic Kotlin PolicyGate + Validator (HARD SAFETY WALL)
   ├─ Allowlist check: only registered tools from tools_v2.json
   ├─ Reject non-numeric/placeholder args (fixes our Turn 22 `(+/-percent)` leak!)
   ├─ Verb-vs-sign sanity check (fixes our Turn 16 "dimming" + `+20` bug!)
   ├─ Hard-mute TTS if action == "ignore" (fixes our Turn 14 leaked speech!)
   ├─ Case-insensitive contact lookup (fixes our Turn 25 `rohan` vs `Rohan`!)
   ├─ Privacy firewall: contacts/addresses/call logs NEVER leave device!
   └─ Confirmation gate for destructive/external actions (reboot, uninstall, send SMS/WA/email)
   │
   ▼
Registered Kotlin Executor (Native API → Accessibility → Shizuku → Root/priv-app)
   │
   ▼
Verify Android State → Benedict Voice Pack / Cached Cartesia / Piper TTS → Log to Room DB
```

**Why this kills the "retrain for every fix" problem:**
- Adding a new phrase (e.g. `"room lag raha hai andhera"` → `torch_on`) = **add 1 row + 1 vector to SQLite** in 10 ms. **Zero retraining.**
- Adding a new personal fact/note = **add 1 row + 1 vector to SQLite**.
- Only retrain the LLM when adding brand-new **complex multi-turn behaviors or major tool schema changes**.

### Embedding Model Comparison (Real Measured / Published Specs)

| Model | Format & Size | Dim | Languages | Est. Peak RAM | Typical Mobile CPU Latency | Recommendation for `RMX2151` |
|---|---|---:|---|---|---|
| **`multilingual-e5-small`** | ONNX INT8 **`~112–118 MB`** (incl. tokenizer) | `384` | **100+ (incl. Hindi & Hinglish!)** | ~150–220 MB | ~80–150 ms (mid-range CPU, 2–4 threads) | **Best primary candidate.** Remember `"query: "` & `"passage: "` prefixes! |
| **`EmbeddingGemma-300M`** | LiteRT `.tflite` **`~179–220 MB`** (256–2048 ctx) | `768` (MRL shrinkable) | Multilingual | ~110–350 MB | ~66 ms on flagship CPU (slower on Helio G95) | **Must benchmark head-to-head** against `multilingual-e5-small` on `RMX2151`. |
| **`all-MiniLM-L6-v2`** | ONNX INT8 **`~22 MB`** | `384` | English only | ~60–90 MB | ~15–40 ms | Tiny fallback if RAM is super tight and English-only is okay (weak on Hinglish!). |
| **`BGE-M3`** | `>500 MB` quantized | `1024` | 100+ | Too heavy | Too slow | **Skip** for `RMX2151`. |

### Vector DB Verdict: Do You Need a Separate Vector Database?
**No!** For Jarvis's scale, a separate server/vector DB wastes RAM and complexity.

Exact math (from verified float32 storage):
- `15,000` vectors × `384` dims × `4 bytes` = **`23.04 MB`** total (only **`~5.8 MB`** if quantized to `int8`!).
- A linear dot-product scan over 5,000–15,000 normalized vectors in Kotlin/C++ takes **`<2–5 ms`** on ARMv8.2 Cortex-A76!

| Option | Pros | Cons | Verdict |
|---|---|---|---|
| **Room + SQLite + FTS5 + BLOB float32 cosine scan** | Zero native `.so` headaches, works directly with existing Room `2.8.5` + KSP2, single `.db` file, instant backups, exact search + keyword FTS5 hybrid! | Linear scan slows only past ~50k–100k rows (way beyond Jarvis's needs). | **RECOMMENDED v1 (start here!)** |
| **`sqlite-vec` (C extension)** | True KNN `vec0` virtual table inside SQLite. | Standard Android Room **does not easily expose `sqlite3_load_extension`**; needs custom NDK `.so` + bundled SQLite driver. | Defer unless corpus exceeds ~50,000 rows. |
| **ObjectBox / Qdrant / Chroma** | Built-in HNSW or server features. | Extra dependency/RAM/server overhead not needed on a 6 GB phone. | **Skip.** |

### Single Unified On-Device SQLite/Room Schema (Jarvis Memory)
- `command_prototypes` — `(id, intent, text, params_json, language, polarity, is_command, embedding BLOB)`
- `personal_facts` — `(id, subject, attribute, value, created_at, embedding BLOB)` *(Keystore-encrypted sensitive fields!)*
- `notes` — `(id, title, body, tags, updated_at, embedding BLOB)` + FTS5 index
- `birthdays` — `(id, name, month, day, year_opt, auto_wish_enabled)` *(directly supports v2's birthday command!)*
- `command_logs` — `(id, ts, raw_input, route_layer, intent, params_json, confidence, latency_ms, verified_ok, error_reason)`
- `checkpoints` — `(key, state_json, updated_at)` *(recovery & multi-step protocol state)*
- `app_manuals` — `(pkg_name, version_code, layout_json, updated_at)` *(versioned WhatsApp/Instagram/Maps UI recipes)*
- `audio_refs` — `(id, file_path_encrypted, duration_ms, created_at)` *(only explicitly saved clips; rolling listening buffer stays volatile 2–3 min max!)*

---

## 4. Lessons Locked In From Our Real Pilot Runs (Verified Evidence)

Every bug we already hit and solved is baked into the next run so zero time is ever wasted twice:

| # | Verified Finding / Bug | Evidence | Permanent Rule Going Forward |
|---:|---|---|---|
| 1 | **`hf-to-litertlm==0.1.3` crashes on merged folder** | `AmbiguousGlobalPerLayerAttributeError: 'head_dim'` | **Always pass the LoRA adapter folder** (never the merged folder), with `base_model_name_or_path` set to **`"unsloth/gemma-4-E2B-it"`** (NOT `-unsloth-bnb-4bit`). |
| 2 | **Kaggle free CPU (`30 GiB`) succeeds cleanly with `hf-to-litertlm==0.1.3`** | `converted_pass`, `rc=0`, **`2.460 GiB`**, **`7/8` quality gate PASS**, auto `bf16→fp32` fix (`2,199` tensors → `0`), `19.8 min` | Keep our exact adapter-only Kaggle pipeline (`enable_internet: true`, work in `/kaggle/temp`, verify SHA-256). |
| 3 | **LiteRT-LM `int4` (`2.46 GiB`) matched/beat GGUF `Q4_K_M` (`3.18 GiB`)** | **`19/27 (70.4%)` exact, `21/27 (77.8%)` lenient, `27/27` format discipline, `3/3` multi-turn, `7/7` direct, `3/3` hard ignore** | Ship `.litertlm` (native for Gallery & Android LiteRT-LM), NOT GGUF. |
| 4 | **GGUF `3.18 GiB` killed by `lmkd` on stock Realme 7** | `lowmemorykiller` killed PocketPal at **`3.77 GiB` RSS+swap** | Test `lora_adapter_int4.litertlm` (`2.46 GiB`) in Gallery on stock RMX2151 **right now**; if `lmkd` kills it, either debloat via LineageOS OR switch to **`1B–1.5B` class** (`~0.7–1.1 GiB`!). |
| 5 | **Pilot Turn 16 sign inversion** | `"screen bahut tez..."` → `adjust_brightness(+20) \| Dimming...` | Enforce **verb-vs-sign validation** in `validate_dataset.py` + `PolicyGate`. |
| 6 | **Pilot Turn 22 placeholder leak** | `"lower it"` → `adjust_volume(+/-percent)` | Reject non-numeric/placeholder tool args in `PolicyGate` + add bare-pronoun `ask` rows. |
| 7 | **Pilot Turn 14 non-silent `ignore`** | `"walking into my viva exam..."` → `ignore \| A little extra focus...` | App MUST hard-mute TTS whenever `action == "ignore"`. |
| 8 | **Pilot Turn 25 lowercase contact** | `call_contact(rohan,false)` | Android contact lookup MUST be case-insensitive. |
| 9 | **Warm KV cache = `3×–6×` faster** | Multi-turn latency fell **`7,983 → 5,192 → 2,680 ms`** (`3.7 tok/s`) on a `95%`-full `7.42 GB` PC! | Always keep the system prompt KV prefix warm/cached in memory on Android. |
| 10 | **Dataset size ≠ model file size** | 270 rows vs 20,000 rows keeps the **exact same `.litertlm` size** | Scale dataset quality freely without worrying about storage bloat. |
| 11 | **Parallel wireless ADB transfer** | 6 × `419.9 MiB` chunks → **`28.8 MB/s` effective**, exact SHA-256 match | Always push models in 6 parallel chunks, never Chrome download (silently truncated earlier!). |
| 12 | **Never bundle `.litertlm` inside APK** | Android APKs hit practical `~2 GB` limits | Keep APK small (`~43 MB`), store model in `files/models/` with SHA-256 verify. |

---

## 5. Reconciliation of `Jarvis Full Command Plan v2.md` (What Changed vs Pilot Prompt)

Your finalized **v2 command plan** expands our pilot (`34` tools) into a much richer, real assistant catalogue. Before dataset generation, freeze every single command into **`brain/spec/tools_v2.json`** with exact `(intent_id, params_schema, privilege_level, risk_tier, confirm_required)`:

### New / Custom Items You Added in v2
- **Developer options control:** `wireless_debug(on/off)` + read out wireless debug port *(validate via `settings put global adb_wifi_enabled` / Shizuku/root — may need manual pairing first on stock Android 12)*.
- **Birthdays sheet:** `"Who's birthday coming this week/month"` + DOB table + WhatsApp wish flow (always **confirm** before auto-sending external messages!).
- **Deep research command:** `"Do a quick research on [topic]"` (Internet / multi-source summary).
- **`Clean slate` removed from voice** (correctly moved to PC/wireless debug only — zero accidental voice wipes!).
- **Protocols:** `study_protocol`, `good_night`, `good_morning`, `house_party_protocol`, `jarvis_lockdown`.
- **Friend / demo commands:** `introduce_yourself`, `who_is_this`, `demo_sequence`, `fake_call` (*"Get me out of here"*), `run_diagnostics`.
- **Security & listening modes:** `voice_command_activate` / `voice_command_deactivate`, rolling 2–3 min volatile audio buffer, voice clone from your **own recordings** (outside Cartesia).

### Items Requiring Explicit Safety / API Reality Flags in `tools_v2.json`
| v2 Command | Level | Reality Check / Safe Design |
|---|---|---|
| `unlock_phone` | B | Fragile across Android versions; keep PIN Keystore-encrypted + secondary confirmation. |
| `record_screen` | B | Stock Android requires `MediaProjection` user consent per session (Android 14+); true silent capture needs AOSP ROM patch. |
| `set_wifi` / `set_data` / `set_airplane` / `set_bluetooth` / `set_location` / `set_battery_saver` | C / R | Work via Shizuku (`cmd wifi`, `svc data`, `cmd connectivity`, `svc bluetooth`, `cmd location`, `settings put global`) or `priv-app`/root. |
| `send_whatsapp` / `send_instagram` / `stop_navigation` / `eta` | A+B / B | Depend on versioned **App Manuals** (UI trees break on app updates — update manual JSON, NOT the model!). |
| `reboot` / `uninstall_app` / `send_sms` / `send_whatsapp` / `send_email` | R / A | **Always `confirm_required: true`** in `PolicyGate`. |
| `cpu_status` / `app_log_read` | R | Root or `READ_LOGS` `priv-app` permission (`/proc/cpuinfo`, `/sys/class/thermal`, filtered `logcat`). |

---

## 6. Complete Phased Project Roadmap (Model-First, Token-Efficient)

> **Token-efficiency rule for model switching (Claude / Antigravity):**
> - Use **strong/reasoning models** ONLY for: architecture decisions, `tools_v2.json` schema lock, `validate_dataset.py`, review/spot-checks of hard negatives, debugging training/export failures, and Android `PolicyGate`.
> - Use **fast/cheap models** (e.g. Haiku / Flash) for: bulk batch generation of 500-row paraphrase shards strictly following `tools_v2.json` + validation rules.

### Phase 0 — On-Device Survival Test & Command Freeze *(Do THIS First)*
1. Test the already-pushed `/storage/emulated/0/Download/lora_adapter_int4.litertlm` (`2.46 GiB`) inside **Google AI Edge Gallery** on your Realme 7.
2. Record: **Did it stay alive? Peak RAM? Cold load time? Decode tok/s?**
3. **Decision gate:**
   - Stays alive + usable → keep **`unsloth/gemma-4-E2B-it`** (or even better with LineageOS debloat!).
   - Killed by `lmkd` or too slow (`<2 tok/s`) → pick **`1B–1.5B` base** (`Gemma-3-1B-it` / `Qwen2.5-1.5B-Instruct` / `Qwen3-1.7B` → **`~0.7–1.1 GiB` INT4**, 3× faster!) for the big dataset run.
4. Freeze **`brain/spec/tools_v2.json`** and **`brain/spec/system_prompt_v2.txt`** from `Jarvis Full Command Plan v2.md` (every row tagged `keep` / `cut` + exact param types).

### Phase 1 — Embedding Benchmark (Pilot, Zero Retraining)
1. Build a small **300–500 phrase benchmark** across 12 intents (`torch_on/off`, `volume_up/down`, `wifi_on/off`, `go_home/back`, `take_screenshot`, `lock_phone`, `add_note`, `recall`) including Hinglish + ON/OFF opposites + questions!
2. Compare **`multilingual-e5-small` (INT8 ONNX, ~115 MB)** vs **`EmbeddingGemma-300M` (LiteRT, ~179 MB)** vs **`all-MiniLM-L6-v2` (INT8, ~22 MB)** on:
   - Retrieval recall@1 & recall@3
   - ON/OFF confusion rate (must be `0` after polarity gate!)
   - Latency & peak RAM on **actual Realme 7**
3. Lock the winning embedder.

### Phase 2 — High-Quality Dataset Engineering (JSONL + CSV, Zero Junk)
1. **Format:** Canonical **JSONL** (one record per line: `id, turn, kind, family, lang, style, text, intent, params, is_command, reply, requires_confirmation`) → script auto-renders exact chat CSV/messages for training.
2. **Quality & Balance Targets (20,000 rows scaled from v2):**
   - `direct`: **10,000** (balanced across every tool in `tools_v2.json`; equal opposite pairs: on/off, up/down, lock/unlock, mute/unmute!)
   - `indirect`: **2,400** (complaints like *"it's pitch black"*, *"too loud"*, *"walking into my viva"*, *"enough juice for the metro"*)
   - `ignore`: **3,600** (hard negatives containing tool keywords: movies, past tense, talking to friends — **reply ALWAYS empty!**)
   - `ask`: **1,400** (missing target/value, bare pronouns like `"lower it"`, `"change it to 50"`, ambiguous times)
   - `chat`: **1,600** (banter, *"jarvis you up"*, persona lines, witty short replies)
   - `multi_followup`: **1,000** (2–3 turn chains: `call → put on speaker → cut`, `brightness → lower more → okay`)
   - **~15% realistic STT typos** (*"touch"* for *"torch"*, dropped words, `"on the touch please"`, word-order flips like `"phone the off"`)
   - **Strong Hindi / Hinglish mix** (*"thoda awaz badhao"*, *"torch band karo"*, *"screen bahut tez lag rahi hai"*)
   - **Made-up contact names only** (privacy hard rule!)
   - Split by **`family`** (not random row!) into Train / Dev Val / Frozen Test so paraphrases never leak across splits!
3. **Strict automated validator (`validate_dataset.py` v2):**
   - Reject unknown tool names, blank args, template leaks (`(+/-percent)`), non-empty `ignore` replies
   - Enforce **verb-vs-sign consistency** (*"dim/lower/kam"* → `-`, *"brighter/louder/badhao"* → `+`)
   - Check duplicate sentences, conflicting labels on identical text, opposite-pair balance, test-set leak check (`test_sentences.txt`)

### Phase 3 — Fine-Tuning on Colab T4 (LoRA)
1. Train chosen base model on the validated split using Unsloth LoRA (`r=16–32`, completion-only loss, save checkpoints + `lora_adapter` to Google Drive).
2. Score **before vs after** on the **frozen test split** (never seen during training!) across every category + ON/OFF confusion + non-empty `ignore` rate + format discipline.
3. **Release gates:**
   - Format discipline `>= 99.5%`
   - Direct `>= 96%`, Hard Ignore `>= 96%`, Indirect `>= 85%`, Multi-turn `>= 90%`
   - Critical ON/OFF confusion = **`0%`**

### Phase 4 — One-Shot `.litertlm` Export & PC Eval Bench Verification
1. Copy `lora_adapter` → `lora_adapter_export`, verify `base_model_name_or_path` matches exact unquantized HF repo (never `-bnb-4bit`).
2. Push private dataset + private CPU Kaggle notebook (`enable_internet: true`), run `uvx hf-to-litertlm==0.1.3 /kaggle/temp/lora_adapter`.
3. Download `.litertlm` + `convert_report.json`, verify SHA-256 + built-in quality gate (`>= 6/8`).
4. Load into our **Obsidian & Brass Eval Bench** (`brain/test_platform/`, `http://127.0.0.1:8090`), run the full automated analyst suite (plus regression tests from Pilot Turns 8, 9, 12, 14, 15, 16, 22, 23, 25!), save side-by-side report vs v1 pilot.
5. Push to phone in 6 parallel ADB chunks (`~28.8 MB/s`), verify SHA-256 on device, test in **Google AI Edge Gallery**.

### Phase 5 — Device OS Lab (Unlock → Root → Optional LineageOS) *(After Model Is Locked!)*
1. Verify exact `RMX2151` firmware version + region build + OEM unlock toggle.
2. Full partition backup with **`mtkclient`** (`preloader`, `lk`, `nvram`, `nvdata`, `boot`, `vbmeta`, `seccfg`) saved to PC (`E:\Phone Backup\rmx2151_dump\`).
3. Unlock bootloader via `mtkclient` (rollback to Realme UI 2.0 first if Android 12 patch blocks BROM/fastboot per `RM6785-docs`).
4. Root stock with **Magisk** (or **KernelSU** if custom kernel supports it) → test `oom_score_adj`, `zram zstd`, `taskset` Cortex-A76 pinning, Shizuku/root command execution.
5. Optional OS upgrade: flash debloated **`salaa` LineageOS** (minimal/no GApps) + install Jarvis as `/system/priv-app/` with XML allowlist → re-measure free RAM & LLM tok/s!

### Phase 6 — On-Device NLP Router + Unified Room Memory Integration
1. Wire **Room + SQLite + FTS5 + BLOB cosine vector search** (all 8 tables above).
2. Wire **4-Layer Hybrid Router** (L1 Fast-path → L2 Winning Embedder + Polarity Guard → L3 `.litertlm` LLM with warm KV prefix → L4 Kotlin `PolicyGate` + Validator).
3. Prove zero-network privacy test for contacts/addresses/call logs (AGENTS.md hard rule).
4. Wire tool executors level-by-level: `A` (native) → `B` (Accessibility + app manuals) → `C` (Shizuku) → `R` (`priv-app`/root).

### Phase 7 — Aesthetic UI Redesign & Voice Polish ("Flex-Ready")
1. Apply the **Obsidian & Brass** design system from Stitch (`assets/13401678883557155706`) to the Android Jetpack Compose UI (liquid-obsidian waveform/ferrofluid states, crisp mono telemetry, zero clutter).
2. Wire demo/protocol commands (`introduce_yourself`, `demo_sequence`, `fake_call`, `study_protocol`, `jarvis_lockdown`).
3. Plan personal voice clone from your **own recordings** (outside Cartesia) alongside existing bundled pack + Piper fallback.

---

## 7. Immediate Next Actions (Zero Guesswork)
1. **On your Realme 7 right now:** Open `/storage/emulated/0/Download/lora_adapter_int4.litertlm` in **Google AI Edge Gallery** and report 4 numbers: *loaded (Y/N), stayed alive (Y/N), load time, tok/s*.
2. **In `brain/data/Jarvis Full Command Plan v2.md`:** Confirm any final `keep` / `cut` edits so we can generate **`brain/spec/tools_v2.json`** and **`brain/spec/system_prompt_v2.txt`**.
3. **Once (1) and (2) are locked:** Run Phase 1 (embedding benchmark) + Phase 2 (validated JSONL/CSV dataset generation using fast model batches + strict validator).

---

## 8. Verified References
- **MediaTek `mtkclient`:** https://github.com/bkerler/mtkclient
- **Realme MT6785 Community Docs (`RM6785-docs`):** https://realme-mt6785-devs.github.io/RM6785-docs/
- **Evolution X `salaa` (XDA listing):** https://xdaforums.com/t/rom-16-0-salaa-official-evolution-x-04-18-26.4760562/
- **Magisk:** https://github.com/topjohnwu/Magisk
- **Shizuku:** https://shizuku.rikka.app/
- **Android Privileged Permission Whitelisting (`priv-app`):** https://source.android.com/docs/core/permissions/perms-allowlist
- **Android `lmkd`:** https://source.android.com/docs/core/perf/lmkd
- **Android `zram`:** https://source.android.com/docs/core/perf/zram
- **LiteRT-LM / Google AI Edge:** https://ai.google.dev/edge
- **`EmbeddingGemma` (300M):** https://developers.googleblog.com/en/introducing-embeddinggemma/
- **`multilingual-e5-small`:** https://huggingface.co/intfloat/multilingual-e5-small
- **`sqlite-vec`:** https://github.com/asg017/sqlite-vec
- **`hf-to-litertlm`:** https://github.com/john-rocky/hf-to-litertlm
- **Android Room + FTS:** https://developer.android.com/training/data-storage/room
- **Android MediaProjection:** https://developer.android.com/media/grow/media-projection
