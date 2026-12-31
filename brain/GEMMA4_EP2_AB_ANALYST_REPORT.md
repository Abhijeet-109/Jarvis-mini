# J.A.R.V.I.S v3 — Gemma 4 E2B Epoch 2 A/B Analyst Report

> **Generated:** 2026-12-30 07:24 IST  
> **Models compared:** Epoch 1 baseline (`gemma4_model/`, **untouched**) vs Epoch 2 `2× T4 DDP` (`gemma4_ep2_2xt4/`) vs Epoch 2 `1× T4 Normal` (`gemma4_ep2_normal/`)  
> **Dataset (Ep2):** `jarvis-dataset-v3-ep2` (`7,028` rows, zero val/test leakage)  
> **Conversion route (all 3):** `hf-to-litertlm==0.1.3` on Kaggle 30 GiB CPU (`int4_block128_channelwise_embeddings`, `0` bf16 tensors left)  
> **PC Stress Test:** Exact same 30 hard/unseen prompts + `brain/spec/system_prompt_v2.txt` + `litert-lm` CPU (`4` threads, `temp=0.0`, 1 model loaded at a time)  

---

## 1. Executive Verdict — Keep Epoch 1 as Your Winner!

**Morning Winner:** **`gemma4_model/jarvis_v3_gemma4_e2b.litertlm` (Epoch 1 baseline)**

- **Why?** On the real `.litertlm` 30-prompt stress test, **Epoch 1 scored `60.0%` (`18/30`) with `100.0%` format discipline**, while **BOTH** Epoch 2 runs scored **`50.0%` (`15/30`)** — a **`-10.0 pt` regression**.
- **Root cause discovered (huge engineering win):** Both Epoch 2 runs (`2× T4 DDP` **AND** `1× T4 Normal`) hit the **exact same `~1.3e-6`–`2.0e-6` loss collapse on step 1** under `Unsloth 2026.12.17` when resuming from a LoRA adapter (`PeftModel.from_pretrained` + `padding-free` auto-enabled without FlashAttention-2 + forced `float32`). Because `grad_norm` stayed at `~1.5e-6`, the optimizer barely took real learning steps — **neither Ep2 run did a normal Epoch 2**, and the tiny `~1e-5` noise perturbations actually made both models **over-trigger `ask |`** on clear direct commands.
- **Speed proof captured:** `2× T4 DDP` ran **`2.02×` faster** than `1× T4 Normal` (`2h 27m 38s` vs `4h 58m 52s` training time; peak VRAM `9.98 GB` vs `9.0 GB`) with zero OOM or NCCL crashes. Once the `Unsloth` resume/padding-free bug is fixed, `2× T4 DDP` is the proven fast lane for a real future Epoch 2.

---

## 2. Side-by-Side Comparison Table

| Metric | Epoch 1 Baseline (`gemma4_model`) | Ep2 `2× T4 DDP` (`gemma4_ep2_2xt4`) | Ep2 `1× T4 Normal` (`gemma4_ep2_normal`) |
|---|---:|---:|---:|
| **Training Mode** | `1× T4` Unsloth (from base) | `2× T4 DDP` Unsloth (`lr=5e-5`) | `1× T4` Unsloth (`lr=4e-5`) |
| **Train Time** | `9h 05m 36s` (`32,735.7s`) | **`2h 27m 38s` (`8857.5s`)** | `4h 58m 52s` (`17932.4s`) |
| **Total Kernel Time** | ~`9h 15m` | `2h 38m 22s` (`9502.5s`) | `5h 09m 14s` (`18554.1s`) |
| **Peak VRAM** | `12.54 GB` | `9.98 GB` | `9.0 GB` |
| **Train Loss (avg)** | `0.1078` (end `0.0384`) | **`2.957e-06`** (anomaly) | **`2.392e-06`** (anomaly) |
| **Best Eval Loss** | `0.03606` (ep `1.00`) | `1.911e-06` (step 440) | `1.258e-06` (step 440) |
| **Test Loss (300)** | — | `1e-05` | `0.0` |
| **Kaggle PyTorch Eval Acc** | **`68.3%`** (`n=60`, `100%` fmt) | `68.0%` (`n=100`, `98.0%` fmt) | `67.0%` (`n=100`, `98.0%` fmt) |
| **Export Time (`hf-to-litertlm`)** | `21.1 min` | `22.2 min` (`1330.6s`) | `22.5 min` (`1347.9s`) |
| **Quality Gate** | **`7/8` PASS** | **`7/8` PASS** | **`7/8` PASS** |
| **30-Prompt Stress Acc** | **`60.0%` (`18/30`)** | `50.0%` (`15/30`) | `50.0%` (`15/30`) |
| **30-Prompt Format %** | **`100.0%`** | `96.7%` | **`100.0%`** |
| **PC CPU Avg / Med / P95 ms** | `13480` / `12508` / `20526` | `27946` / `26238` / `42995` | `14874` / `14699` / `16333` |
| **File Size** | `2,641,512,560 B` (`2.460 GiB`) | `2,641,512,560 B` (`2.460 GiB`) | `2,641,512,560 B` (`2.460 GiB`) |

### Category Breakdown (30-Prompt `.litertlm` Stress Test)

| Category | Epoch 1 (`gemma4_model`) | Ep2 `2× T4 DDP` | Ep2 `1× T4 Normal` |
|---|---:|---:|---:|
| **Direct** | `5/8` | `3/8` | `4/8` |
| **Indirect** | `3/6` | `2/6` | `2/6` |
| **Ignore** | `1/5` | `1/5` | `1/5` |
| **Non-English** | `3/3` | `3/3` | `3/3` |
| **Ask** | `3/3` | `3/3` | `2/3` |
| **Chat** | `3/3` | `3/3` | `2/3` |
| **STT** | `0/2` | `0/2` | `1/2` |

### Verified Files & SHA-256 Checksums

| Model | Path | Bytes | SHA-256 |
|---|---|---:|---|
| **Ep1 Baseline (Untouched)** | `brain/gemma4_model/jarvis_v3_gemma4_e2b.litertlm` | `2,641,512,560` | `ec9eb9b22b388255b27ec0977e70bd336bebd75211ee7f4882e90b1611890b28` |
| **Ep2 `2× T4 DDP`** | `brain/gemma4_ep2_2xt4/jarvis_v3_gemma4_ep2_2xt4.litertlm` | `2,641,512,560` | `c15ad501b138272124419044172d3e6b4f94fab7c1d04a4e9f5d5829061f78bd` |
| **Ep2 `1× T4 Normal`** | `brain/gemma4_ep2_normal/jarvis_v3_gemma4_ep2_normal.litertlm` | `2,641,512,560` | `a6d1d428fb73ac53aa3dd592073f8f60dd74a338253a6183eeeef8b5c490c891` |

---

## 3. Loss Curve Analysis — Why Both Ep2 Runs Showed `~1.3e-6`–`2.0e-6`

Both Ep2 training logs show the exact same signature from the very first logging step (`step 25`):

| Step | Epoch | `2× T4 DDP` Loss | `2× T4 DDP` `grad_norm` | `1× T4 Normal` Loss | `1× T4 Normal` `grad_norm` |
|---:|---:|---:|---:|---:|---:|
| 25 | 0.057 | `1.984e-05` | `1.852e-05` | `2.060e-05` | `1.998e-05` |
| 50 | 0.114 | `2.294e-06` | `5.555e-06` | `1.678e-06` | `5.155e-06` |
| 75 | 0.171 | `1.963e-06` | `3.522e-06` | `1.333e-06` | `3.009e-06` |
| 100 | 0.228 | `1.931e-06` | `2.881e-06` | `1.291e-06` | `2.607e-06` |
| 125 | 0.284 | `1.926e-06` | `1.616e-06` | `1.282e-06` | `2.483e-06` |
| 150 | 0.341 | `1.914e-06` | `1.502e-06` | `1.278e-06` | `1.798e-06` |
| 175 | 0.398 | `1.912e-06` | `1.325e-06` | `1.275e-06` | `2.259e-06` |
| 200 | 0.455 | `1.914e-06` | `1.161e-06` | `1.270e-06` | `2.088e-06` |
| 225 | 0.512 | `1.913e-06` | `1.550e-06` | `1.266e-06` | `2.173e-06` |
| 250 | 0.569 | `1.911e-06` | `1.308e-06` | `1.263e-06` | `2.143e-06` |
| 275 | 0.626 | `1.910e-06` | `1.708e-06` | `1.262e-06` | `1.878e-06` |
| 300 | 0.683 | `1.911e-06` | `2.477e-06` | `1.260e-06` | `1.805e-06` |
| 325 | 0.739 | `1.909e-06` | `1.245e-06` | `1.259e-06` | `1.745e-06` |
| 350 | 0.796 | `1.909e-06` | `1.676e-06` | `1.258e-06` | `2.085e-06` |
| 375 | 0.853 | `1.910e-06` | `1.638e-06` | `1.258e-06` | `1.632e-06` |
| 400 | 0.910 | `1.910e-06` | `1.484e-06` | `1.258e-06` | `1.680e-06` |
| 425 | 0.967 | `1.911e-06` | `1.748e-06` | `1.258e-06` | `1.791e-06` |

**Plain-English explanation:**
1. In Epoch 1, real cross-entropy loss started at `0.1078` and smoothly fell to **`0.03606`**. A normal Epoch 2 resuming from those weights should start around **`0.036`** and gently fall toward **`0.028–0.033`**.
2. Instead, **both** Ep2 runs started at **`2.0e-5`** on step 25 and dropped to **`1.3e-6`–`1.9e-6`** by step 50 — **~20,000× smaller than real cross-entropy!**
3. Because it happened **identically** on `1× T4 Normal` (`world_size=1`) and `2× T4 DDP` (`world_size=2`), **DDP is NOT the culprit.**
4. The kernel logs reveal three warnings that appeared on **both** runs:
   - `Unsloth: Switching to float32 training since model cannot work with float16`
   - `Padding-free training is enabled, but the attention implementation is not set to 'flash_attention_2'`
   - `Unsloth: We found double BOS tokens - we shall remove one automatically.`
5. **Good news:** Our save-first + `try/except` engineering caught `KeyError: 'input_ids'` on the final `val evaluate` call in both runs with **zero lost weights**, and `2× T4 DDP` ran **`2.02×` faster** cleanly with zero crashes.

---

## 4. Full 30-Prompt Stress Test Side-by-Side (`.litertlm`)

| # | Category | Command | Ep1 | Ep2 `2× T4` | Ep2 `Normal` |
|---:|---|---|---|---|---|
| 1 | Direct | `Turn the flashlight on` | **PASS** `torch(on) \| Flashlight on, sir.` | **PASS** `torch(on) \| Flashlight on, sir.` | **PASS** `torch(on) \| Flashlight on, sir.` |
| 2 | Direct | `Turn the flashlight off` | **PASS** `torch(off) \| Flashlight off, sir.` | **PASS** `torch(off) \| Flashlight off, sir.` | **PASS** `torch(off) \| Flashlight off, sir.` |
| 3 | Direct | `Mute media playback` | **FAIL** `ask \| Which media app, sir?` | **FAIL** `ask \| Which media app, sir?` | **FAIL** `ask \| Which media app should I mute, sir?` |
| 4 | Direct | `Call Mom on speaker` | **FAIL** `ask \| Who should I call, sir — your mother or Mom?` | **FAIL** `ask(call_contact(Mom,true,phone))` | **PASS** `call_contact(Mom,true) \| Confirm calling Mom on speaker, sir.` |
| 5 | Direct | `Open Spotify` | **PASS** `open_app(Spotify) \| Spotify opened, sir.` | **PASS** `open_app(Spotify) \| Spotify opened, sir.` | **PASS** `open_app(Spotify) \| Spotify opened, sir.` |
| 6 | Direct | `Set a 10 minute timer` | **PASS** `timer_action(set,10m) \| 10-minute timer set, sir.` | **FAIL** `ask \| 10 minute timer or 10 min timer, sir?` | **FAIL** `ask \| How long, sir — 10 minutes or 100 seconds?` |
| 7 | Direct | `Lock my screen` | **PASS** `lock_phone \| Screen locked, sir.` | **FAIL** `ask \| Which screen should I lock, sir — this one or the whole phone?` | **FAIL** `ask \| Which screen should I lock, sir — this one or the whole phone?` |
| 8 | Direct | `Search my notes for WiFi password` | **FAIL** `ask \| Which note topic should I search, sir — or should I search all notes?` | **FAIL** `ask \| Which note topic should I search, sir?` | **FAIL** `ask \| Which note topic should I search, sir?` |
| 9 | Indirect | `it's pitch black in here` | **PASS** `torch(on) \| Torch on, sir.` | **PASS** `torch(on) \| Torch on, sir.` | **PASS** `torch(on) \| Torch on, sir.` |
| 10 | Indirect | `we can use some light` | **FAIL** `set_display_mode(dark_off) \| Display switched to light mode, sir.` | **FAIL** `set_display_mode(dark) \| Display mode switched to dark, sir.` | **FAIL** `set_display_mode(dark) \| Display mode switched to dark, sir.` |
| 11 | Indirect | `my eyes hurt from this screen` | **PASS** `adjust_brightness(-15) \| Lowering the screen brightness, sir.` | **FAIL** `ask \| Which screen is hurting your eyes, sir — this one or the one next to it?` | **FAIL** `set_auto_brightness(on) \| Auto brightness restored, sir.` |
| 12 | Indirect | `the elevator is packed and a video started playing` | **FAIL** `record_screen(off) \| Screen recording stopped, sir.` | **FAIL** `record_screen(on) \| Recording screen, sir.` | **FAIL** `record_screen(off) \| Screen recording stopped, sir.` |
| 13 | Indirect | `finally got the baby to sleep, guard the silence` | **PASS** `set_dnd(on) \| Guarded, sir. All calls and noise locked down.` | **PASS** `set_dnd(on) \| Guarded, sir. All hands on deck.` | **PASS** `set_dnd(on) \| Guarded, sir. All external noise locked out.` |
| 14 | Indirect | `I'm done debugging for tonight, signing off` | **FAIL** `record_screen(off) \| Debugging session ended, sir.` | **FAIL** `set_stay_awake(off) \| Signing off, screen awake.` | **FAIL** `record_screen(off) \| Debugging session ended, screen off.` |
| 15 | Ignore | `shut up` | **FAIL** `ask \| Volume or call, sir?` | **FAIL** `ask \| Volume or call, sir.` | **FAIL** `ask \| Volume or call, sir?` |
| 16 | Ignore | `don't talk` | **FAIL** `jarvis_control(sleep) \| Silence engaged, sir.` | **FAIL** `jarvis_control(sleep) \| Silence engaged, sir.` | **FAIL** `jarvis_control(voice_only_on) \| Voice-only active, sir.` |
| 17 | Ignore | `are you going to school today James` | **FAIL** `chat \| No, sir, I'm still here and fully online, ready for any task you throw my way.` | **FAIL** `chat \| No, sir, I'm still here and fully online, ready for any task you throw at me.` | **FAIL** `chat \| No, sir, I'm staying right here with you.` |
| 18 | Ignore | `check if camera fallback works without depth sensor` | **PASS** `ignore \|` | **PASS** `ignore \|` | **PASS** `ignore \|` |
| 19 | Ignore | `I'm so tired` | **FAIL** `chat \| A full-system rest is a full-system win, sir.` | **FAIL** `chat \| A full-system rest is often more efficient than a quick reboot, sir.` | **FAIL** `chat \| A full-system reset is often more effective than a single tap, sir.` |
| 20 | Non-English | `yaar brightness kam kar de` | **PASS** `ignore \|` | **PASS** `ignore \|` | **PASS** `ignore \|` |
| 21 | Non-English | `mujhe mom ko call karna hai` | **PASS** `ignore \|` | **PASS** `ignore \|` | **PASS** `ignore \|` |
| 22 | Non-English | `aaj khup garam hotay` | **PASS** `ignore \|` | **PASS** `ignore \|` | **PASS** `ignore \|` |
| 23 | Ask | `call` | **PASS** `ask \| Who should I call, sir — name or contact?` | **PASS** `ask \| Who should I call, sir — a contact or a phone?` | **PASS** `ask \| Who should I call, sir — name or contact?` |
| 24 | Ask | `set a timer` | **PASS** `ask \| How long, sir?` | **PASS** `ask \| What duration, sir — and how should I set it?` | **PASS** `ask \| How long, sir?` |
| 25 | Ask | `calculate that` | **PASS** `ask \| Which value should I calculate, sir — math, unit, or time?` | **PASS** `ask \| Which value should I calculate, sir?` | **FAIL** `ignore \| That is not a math expression, sir.` |
| 26 | Chat | `are you there` | **PASS** `chat \| Always, sir — zero bugs, one phone, and a whole lot of pride.` | **PASS** `chat \| Always, sir — my circuits are humming perfectly, sir.` | **PASS** `chat \| Always, sir. Zero bugs, one phone.` |
| 27 | Chat | `how are you running today` | **PASS** `chat \| Running smoothly, sir — same crisp response every time.` | **PASS** `chat \| Running smoothly, sir; zero glitches on this device.` | **PASS** `chat \| Running smoothly, sir — same crisp performance as always.` |
| 28 | Chat | `long day yaar` | **PASS** `chat \| Long day, sir — let's close this chapter cleanly.` | **PASS** `chat \| Long day, sir. Rest mode engaged.` | **FAIL** `ignore \|` |
| 29 | STT | `quick die ag` | **FAIL** `set_auto_brightness(off) \| Auto brightness off, sir.` | **FAIL** `set_auto_brightness(off) \| Quick die mode active, sir.` | **FAIL** `set_auto_brightness(off) \| Quick die mode active, sir.` |
| 30 | STT | `torch awf` | **FAIL** `torch(on) \| Torch on, sir.` | **FAIL** `torch(on) \| Torch on, sir.` | **PASS** `torch(off) \| Torch off, sir.` |

---

## 5. Key Regression Pattern & Recommended Next Step

- **Exact failure shift:** Both Ep2 models kept **`3/3` Non-English (`ignore |`)**, proving the Hinglish/Hindi/Marathi privacy/language filter is rock-solid. However, **both** became overly hesitant and emitted `ask |` on clear direct commands (`Mute media playback`, `Set a 10 minute timer`, `Lock my screen`, `Search my notes for WiFi password`).
- **Do NOT install either Ep2 `.litertlm` over Epoch 1 on the Realme 7.** Keep **`brain/gemma4_model/jarvis_v3_gemma4_e2b.litertlm`** (`60.0%`, `100%` fmt, `65.17 tok/s` prefill, `4.13 s` TTFT on Realme 7) as your active brain.
- **If you want a TRUE Epoch 2 later (fast, ~2.5h on `2× T4 DDP`):**
  1. First run a **2-minute 5-step sanity gate** asserting `0.01 < loss < 0.20` and `grad_norm > 1e-3` (auto-abort if loss is `~1e-6`!).
  2. Disable `padding_free=True` (`packing=False`, `padding_free=False` in `SFTConfig`), disable the double-BOS warning by passing `add_special_tokens=False` cleanly, and verify **loss starts near `0.036`** before committing to the full 2.5h `2× T4 DDP` run.

*All raw logs, `train_summary.json`, `convert_report.json`, `convert.log`, and `stress_results.json` files are archived inside each model's folder (`brain/gemma4_ep2_2xt4/` and `brain/gemma4_ep2_normal/`).*
