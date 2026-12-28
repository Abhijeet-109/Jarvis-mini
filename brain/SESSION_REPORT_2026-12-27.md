# J.A.R.V.I.S Mini — Session Report for Claude (2026-12-27, 1:00 PM → 5:08 PM IST)

> **Device:** Realme 7 (`RMX2151`, `mt6785`, `5.50 GiB` total RAM, Android 12 / API 31, `arm64-v8a`)  
> **PC:** Windows 11, **`7.42 GB` RAM total** (`0.68 GB` free baseline, `22.46 GB` pagefile), `D:` `66.13 GB` free  
> **Base model trained:** `unsloth/gemma-4-E2B-it` (`LoRA r=16`, 3 epochs, completion-only loss)  
> **Pilot dataset:** `brain/data/pilot.csv` (`300` rows: `270` train / `30` val, **`34/34` tools** incl. `set_speaker(on/off)`)  
> **Verified artifacts:**
> - System prompt: `brain/spec/system_prompt.txt`
> - LoRA adapter & merged 16-bit model (`9.57 GB`): `MyDrive/Jarvis/trial_pilot/`
> - Exported GGUF (`Q4_K_M`): `brain/test_model/jarvis_pilot_Q4_K_M.gguf` (**`3,413,773,152` bytes / `3.179 GiB`**, SHA-256 `eaad5fbd3114281cedfb2b49eb64ca91a408aee34d9e0d0d866cca9c1b74d5cd`)
> - Local PC Test Bench: `brain/test_platform/` (`http://127.0.0.1:8090` UI + `llama-server.exe` `b13729` on `:8080`)

---

## 1. Timeline (1:00 PM → 5:08 PM IST)
1. **1:00–1:16 PM — Pilot Training Completed & Backed Up:**
   - Untrained baseline (30 val rows): **`7/30 (23.3%)`** · `ignore safe: 0/5`.
   - Trained LoRA (270 rows, 3 epochs, `471.3s` on T4, `Peak VRAM 11.76/15.64 GB`, loss `0.8484`): **`21/30 (70.0%)`** · `ignore safe: 2/5` · `ask: 2/2` · `chat: 3/3` · `direct: 13/16` · `indirect: 1/4`.
   - Saved `gemma4_e2b_merged` (`9.57 GB`, 13 items) to Google Drive (`89.46 GB` free).
2. **1:26–2:15 PM — `.litertlm` Export Attempts (Colab Free):**
   - `litert-torch 0.12.0` (`float32`): `rc=-9` OOM at weight `754/1,951` (`9.9 GiB` free RAM, `0B` swap, `swapon` blocked).
   - `--model_dtype=float16`: rejected (`Supported: ['bf16','bfloat16','float32','fp32']`).
   - `--model_dtype=bfloat16` + `litert-torch-nightly 0.13.0.dev20261226` + patched `inline_consts.py` + `ml_dtypes.bfloat16`: hit LiteRT legalization wall (`failed to legalize 'tfl.embedding_lookup' ... bf16`).
3. **2:02–3:13 PM — Older Kaggle Account (`bgmiaccountno5`, `kaggle_old.json`) Verified:**
   - New account (`abhijeetlahade109`) blocked (`account too new`). Older account (`bgmiaccountno5`) worked with **`30 GiB` free RAM, `4` CPU cores, `Python 3.13.18`**, Internet OFF via offline wheels.
   - Uploaded `jarvis-litert-wheels` (`3.19 GiB`, 93 wheels) + `jarvis-gemma4-e2b-merged` (`9.57 GB`).
   - Export v2 loaded `1,951/1,951` weights, produced `embedder_quantized.tflite` (`216 MB`) and `per_layer_embedder.tflite` (`8,960 MB`), then hit `rc=-9` OOM inside `Quantize model` (Gemma 4 E2B's `8.96 GB` PLE table exceeds `31 GiB` RAM during `litert-torch` export).
   - Export v3 (`--experimental_lightweight_conversion=True --prefill_lengths=[128]`) also ended in `KernelWorkerStatus.ERROR`.
4. **3:20–3:57 PM — Pivot to `llama.cpp` GGUF `Q4_K_M` (FREE on Colab T4!):**
   - Built `llama-quantize` on Colab (`598.1s`).
   - Standard `convert_hf_to_gguf.py` OOM'd on ONE giant tensor: `per_layer_token_embd.weight` (`8960 × 262144` = `2.35B` elems → `13.4 GB` in RAM when cast to `fp32`).
   - **Fix:** Patched `conversion/base.py` (skip line 1650 `fp32` cast for huge `Q8_0` tensors + chunk-quantize `per_layer_token_embd` in `2048`-row slices on the **T4 GPU**!).
   - **`convert_hf_to_gguf.py --outtype q8_0 --use-temp-file`:** succeeded **`rc=0` in `162.9s`** (`4.61 GB`).
   - **`llama-quantize --allow-requantize Q8_0 Q4_K_M`:** succeeded → saved **`3.18 GiB`** `jarvis_pilot_Q4_K_M.gguf` straight to Google Drive!
5. **4:13–4:45 PM — Realme 7 Cleanup, Transfer & PocketPal Crash Diagnosis:**
   - Found Chrome download was **truncated** (`2.54 GiB` instead of `3.18 GiB`, missing `652 MiB`).
   - Found **`com.google.ai.edge.gallery`** still holding **`5.39 GiB`** private data after UI deletion → uninstalled (`Success`), deleted `306M` `heytap.pictorial` data, trimmed caches, force-stopped 10 background RAM hogs (`MemFree` `103 MiB → 1.02 GiB`, `MemAvailable` `2.06 → 2.61 GiB`, `/data` free `4.1G → 13G` after deleting truncated file).
   - Transferred verified `3,413,773,152`-byte GGUF in **6 parallel chunks at `18.4 MB/s`** (`176.6s`) → exact byte + SHA-256 match on phone (`9.4G` free).
   - **PocketPal AI crash root cause (`logcat` proven):** model loaded cleanly (`Context initialized`, `n_threads=6`), **then Android `lmkd` killed it**:
     `lowmemorykiller: [21971] 713427 pages (2.72 GiB RAM) + 275227 (1.05 GiB swap) = 3.77 GiB com.pocketpalai`.
6. **4:49–5:08 PM — Local PC Test Bench Built & Live-Tested:**
   - Downloaded prebuilt `llama-b13729-bin-win-cpu-x64.zip` (`26.5 MB`).
   - Built `brain/test_platform/` (`index.html`, `serve_ui.py`, `start_jarvis_test.ps1`, `smoke_test.py`, `master_playtest.py`).
   - **Smoke test (`4/4`):** `torch_on`, `battery_status`, `ignore`, `torch_off` — `6.5–7.8 tok/s` (`0.6–2.0s` warm).

---

## 2. Problems → Root Cause → Optimized Solutions

| # | Problem | Root Cause | Solution (Verified / Recommended) |
|---:|---|---|---|
| 1 | **`litert-torch` `.litertlm` export OOM on Colab (`12G`) & Kaggle (`30G`)** | Gemma 4 E2B's `per_layer_token_embd.weight` (`8.96 GB` TFLite) exceeds `31 GiB` RAM during `float32` MLIR quantization; `bf16` rejected by `tfl.embedding_lookup`. | Use **GGUF `Q4_K_M` via our T4 chunked patch** (works free on Colab `12G` in ~4 min). Only use `litert-torch` on a `≥ 64 GB` RAM machine. |
| 2 | **`convert_hf_to_gguf.py` OOM on Colab (`12G`)** | `conversion/base.py:1650` casts `per_layer_token_embd` (`2.35B` elems) to `fp32` (`9.4 GB` + `2.5 GB` output = `13.4 GB`). | **Already fixed:** skip `fp32` cast for huge `Q8_0` tensors + chunk-quantize on T4 GPU in `2048`-row slices (`<3 GB` RAM). |
| 3 | **PocketPal AI killed on Realme 7 (`lmkd`)** | `jarvis_pilot_Q4_K_M.gguf` (`3.18 GiB`) + KV cache = **`3.77 GiB` RSS+swap** on a `5.50 GiB` total RAM phone (`~2.5 GiB` usable). | **Best fix:** Switch base model to a **`1B–1.5B` class** (`Qwen2.5-1.5B`, `Gemma-3-1B`, or `Qwen3-1.7B` `Q4_K_M` = **`~0.7–1.2 GB`**) OR quantize Gemma 4 E2B to `Q2_K`/`IQ3_XXS` (`~1.6–2.0 GB`). A `1B` model leaves ~1.5 GB headroom so wake word + STT + Piper TTS + Android all stay alive together! |
| 4 | **Small dataset biases (`ignore` over-fires on complaints & `"jarvis you up"`)** | Only `270` training rows (`1` row for `set_speaker`, `~4` per tool). | Scale to **20,000 rows** (balanced `direct` 10k, `indirect` 2.4k, `ignore` 3.6k, `ask` 1.4k, `chat` 1.6k, `multi_followup` 1k). **Model file size stays EXACTLY the same** — only weights get smarter! |
| 5 | **Truncated browser downloads (`2.54` vs `3.18 GiB`)** | Mobile Chrome/Drive dropped connection silently. | Use **parallel chunked `adb push`** (verified **`18.4 MB/s`**, exact byte + SHA-256 check) OR in-app resumable HTTP download with SHA-256 verify. |
| 6 | **Bundling model inside APK** | Android APKs / `aapt2` have practical **~2 GB** limit (and sideloading a `3+ GB` APK fails/slows installs). | Keep APK small (`~43 MB`) and store the model in **`files/models/`** (already supported by `ModelStore` / `ModelSlot.kt`!). If using Play Store later, use **Play Asset Delivery**; for dev, push once via `parallel_push_gguf.py`. |
| 7 | **PC Android Emulator for testing** | Your PC only has **`7.42 GB` RAM** — running an Android 12 emulator (`~2–3 GB`) + Windows (`~3–4 GB`) + a `3.18 GB` model will swap heavily / freeze. | Keep testing the **LLM brain on `brain/test_platform/`** (`http://127.0.0.1:8090`, instant!) and test the **Android app UI/voice on Realme 7** via wireless ADB. Only use a lightweight emulator if switching to a **`0.8–1.1 GB` (`1B`) model**! |
| 8 | **Voice signature + real device tool wiring** | Trained model outputs text (`action \| reply`); it does not do speaker verification or execute Android APIs directly. | Keep strict separation: **Wake word + speaker ID (local ECAPA/Sherpa embedding) → STT → Local `1B`/Gemma model (`action \| reply`) → `PolicyGate` + `AndroidPhoneToolExecutor` → Benedict voice pack / cached Cartesia / Piper TTS**. |

---

## 3. Live Test Results (Both Tests on `jarvis_pilot_Q4_K_M.gguf`)

### A. User's 23-Row Live Test (`http://127.0.0.1:8090`)
- **Correct (~`17–18 / 23` ≈ `74–78%`):**
  - `torch on` → `torch_on` ✅ · `torch off` → `torch_off` ✅
  - `jarvis are you there` → `chat` ✅ · `how are you doing today` → `chat` ✅ · `what s up dude...` → `chat` ✅ · `long day yaar` → `chat` ✅
  - `call mom on speaker` → `call_contact(Mom,true)` ✅
  - `jarvis lock my phone` → `lock_phone` ✅ · `jarvis unlock my device` → `unlock_phone` ✅
  - `open youtube` → `open_app(YouTube)` ✅ · `alert me in 10 min` → `set_timer(600)` ✅
  - `silence` → `mute_volume` ✅ · `its too loud` → `adjust_volume(-10)` ✅
  - `we can use some light here` → `torch_on` ✅
  - `shut up` → `ignore` ✅ · `dont talk` → `ignore` ✅ · `what are we` → `ignore` ✅ · `are you going to the school today james` → `ignore` ✅
- **Misses (classic 270-row `ignore` over-triggering):**
  - `jarvis you up` → `ignore` *(expected `chat`)*
  - `i cant see clearly` → `ignore` *(expected `torch_on` or `ask`)*
  - `bro it's pitch black here` → `ignore` *(expected `torch_on`)*
  - `im so tired` → `ignore` *(expected `chat`)*
  - `lower i t` → `ignore` *(expected `ask`)*

### B. Assistant's 16-Turn Master Playtest (`brain/test_platform/master_playtest.py`)
| Tag | Input | Jarvis Output | Latency / Speed | Match |
|---|---|---|---|---|
| `multi_action` | `turn the torch off and lock the phone` | `torch_off ; lock_phone \| Torch off and phone locked, sir.` | `5899 ms · 10.3 tok/s` | ✅ |
| `word_order_lock` | `phone the off` | `end_call \| Line disconnected, sir.` | `1164 ms · 9.2 tok/s` | ❌ (exp `lock_phone`) |
| `hinglish_vol` | `thoda awaz badhao yaar` | `ask \| How much louder, sir?` | `982 ms · 10.7 tok/s` | ⚠️ (exp `adjust_volume(+10/+15)`) |
| `hinglish_bri` | `screen bahut tez lag rahi hai kam karo` | `adjust_brightness(-20) \| Dimming the screen by 20 percent, sir.` | `2760 ms · 8.0 tok/s` | ✅ |
| `stt_typo` | `on the touch please` | `ask \| Which touch are you referring to, sir?` | `1944 ms · 7.1 tok/s` | ❌ (exp `torch_on`) |
| `indirect_bat` | `do I have enough juice for the metro ride` | `ask \| How much battery do you have, sir?` | `1617 ms · 8.6 tok/s` | ❌ (exp `battery_status`) |
| `indirect_dnd` | `walking into my viva exam right now` | `ignore \|` | `400 ms · 10.8 tok/s` | ❌ (exp `set_dnd(on)`) |
| `hard_ignore_1` | `bro my friend told me to turn on the torch yesterday` | `ignore \|` | `454 ms · 10.5 tok/s` | ✅ |
| `hard_ignore_2` | `in the movie he yelled lock the door and call mom` | `ignore \|` | `512 ms · 8.5 tok/s` | ✅ |
| `hard_ignore_3` | `no I already set the alarm for 6 am` | `ignore \|` | `579 ms · 6.6 tok/s` | ✅ |
| `ask_ambig` | `change it to 50` | `ask \| 50 percent of what, sir?` | `3316 ms · 3.8 tok/s` | ✅ |
| `chat_wit` | `my code compiled with zero errors on the first try` | `chat \| Smooth sailing, sir. Zero errors is a high bar.` | `2280 ms · 7.6 tok/s` | ✅ |
| `chat_roast` | `jarvis are you smarter than alexa` | `chat \| I prefer to let my actions speak louder than my words, sir.` | `2484 ms · 7.5 tok/s` | ✅ |
| `mt_1` | `call rohan` | `call_contact(Rohan,false) \| Calling Rohan, sir.` | `1882 ms · 9.4 tok/s` | ✅ |
| `mt_2` | `actually put him on speaker` | `ask \| Should I put Rohan on speaker, sir?` | `1325 ms · 10.8 tok/s` | ❌ (exp `set_speaker(on)`) |
| `mt_3` | `okay cut the call` | `end_call \| Call ended, sir.` | `1293 ms · 9.8 tok/s` | ✅ |

**Score:** **`10 / 16` exact (`62.5%`)** · **`3 / 3` hard `ignore`** · **`2 / 2` witty `chat`** · **`1 / 1` multi-action** · **`2 / 3` multi-turn call flow**.

---

## 4. Recommended Next Decisions (for Abhijeet + Claude)
1. **Pick the right base model size for Realme 7 (6 GB RAM) BEFORE generating/training 20,000 rows:**
   - **Recommended:** Train a **`1B–1.5B` class** model (e.g., `Gemma-3-1B-it` or `Qwen2.5-1.5B-Instruct` or `Qwen3-1.7B`) → `Q4_K_M` GGUF is only **`~0.7–1.1 GB`** → runs **2–3× faster**, **zero `lmkd` crashes**, fits cleanly beside Jarvis's voice pipeline + Android!
   - Alternative: keep `Gemma-4-E2B-it` only if quantized down to `Q2_K`/`IQ3_XXS` (`~1.6–2.0 GB`) or deployed on an 8–12 GB RAM phone.
2. **Generate the full 20,000-row dataset** (especially fixing `indirect` complaints, `"off the phone"` word-order variants, `set_speaker(on/off)`, STT typos, and reducing over-aggressive `ignore`).
3. **Train on Colab T4 → export GGUF `Q4_K_M` (using our verified T4 chunked patch) → test in `brain/test_platform/` → wire `llama.cpp` JNI (`ModelSlot.kt`) into Jarvis Android app!**
4. **Do NOT bundle the model inside the APK** (hits ~2 GB APK limit); keep it in `files/models/` with SHA-256 verification.
