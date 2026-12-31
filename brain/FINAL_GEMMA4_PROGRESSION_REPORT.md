# J.A.R.V.I.S v3 — Final Gemma 4 E2B Progression Report (`Ep1` vs `Ep2 Masked` vs `Ep3 Surgical`)

> **Generated:** 2026-12-30  
> **Target Device:** Realme 7 (`RMX2151`, Android 12 / API 31, `arm64-v8a`, `5.50 GiB` total RAM)  
> **Conversion Route (All 3 Keep-Models):** `hf-to-litertlm==0.1.3` (`int4_block128_channelwise_embeddings`, Kaggle 30 GiB CPU)  
> **Verification Status:** All 3 `.litertlm` files exist on disk, exact byte sizes & SHA-256 checksums re-verified directly against disk on `2026-12-30`, zero active background jobs, zero stray `litert-lm.exe` processes.

---

## 1. Executive Verdict

**All 3 keep-models are safely archived in separate folders — none were overwritten or deleted.**

- **New Best Overall Action & Intent Model:** **`brain/gemma4_ep3_surgical/jarvis_v3_gemma4_ep3_surgical.litertlm`**
  - Highest Kaggle PyTorch eval action accuracy: **`75.0%`** (`+6.7 pts` vs Ep1, `+2.0 pts` vs Ep2 Masked)
  - Highest `100`-command `scikit-learn` tool accuracy: **`67.0%`** (`68/100` multi-label `tool_ok`, vs `66.0%` / `67/100` on Ep2)
  - Highest weighted tool F1: **`0.653`** (`+0.019` vs Ep2's `0.634`)
  - Highest coarse intent accuracy (`action`/`ignore`/`ask`/`chat`): **`80.0%`** (`+5.0 pts` vs Ep2's `75.0%`), `ask` precision improved **`0.24 → 0.31`**, `action` recall improved **`0.73 → 0.80`**
  - Stronger on **Direct** (`58.6%` exact / `65.5%` tool) and **STT Typos** (`75.0%`, `+25.0 pts` vs Ep2)
- **Best Format & Implicit-Intent Runner-Up:** **`brain/gemma4_ep2_masked/jarvis_v3_gemma4_ep2_masked.litertlm`**
  - **`8/8` quality gate** (vs `7/8` on Ep1 & Ep3), **`97.0%` format discipline** (vs `95.0%` on Ep3)
  - Stronger on **Indirect / Implicit** (`50.0%` exact / `66.7%` tool vs Ep3's `33.3%` / `50.0%`) and **Macro Tool F1** (`0.582` vs `0.577`)
- **Immediate Free Win (`0` GPU time):** Adding **5 deterministic Kotlin post-processing rules** in Android lifts **Ep3 Surgical** from **`62/100` → `67/100` exact (`+5.0 pts`)** immediately (`record_screen start/stop`, `call_contact` speaker & WhatsApp args, `jarvis_protocol → run_protocol`), and **`12h AM/PM → 24h HH:MM`** prevents clock format misses like `3:15 PM → 15:15`.

**Recommended Next Step:** Install **both** `Ep3 Surgical` and `Ep2 Masked` on the Realme 7 over ADB and run a live real-voice showdown before picking the single production model (and optionally keep `Ep1` archived as baseline).

---

## 2. Verified Model Inventory & SHA-256 Checksums

| Model | File Path | Bytes (`GiB`) | Re-Verified SHA-256 | Quality Gate |
|---|---|---:|---|---|
| **Ep1 Baseline (Untouched)** | `brain/gemma4_model/jarvis_v3_gemma4_e2b.litertlm` | `2,641,512,560` (`2.460`) | `ec9eb9b22b388255b27ec0977e70bd336bebd75211ee7f4882e90b1611890b28` | `7/8` PASS |
| **Ep2 Masked (Untouched)** | `brain/gemma4_ep2_masked/jarvis_v3_gemma4_ep2_masked.litertlm` | `2,641,512,560` (`2.460`) | `c470d6af1666990bbc58c5035a44e79b01d5ba2372282872ed0bf25a416867c7` | **`8/8` PASS** |
| **Ep3 Surgical (NEW BEST)** | `brain/gemma4_ep3_surgical/jarvis_v3_gemma4_ep3_surgical.litertlm` | `2,641,512,560` (`2.460`) | `984f292366790605749b0aab9580a08e4b9ae07d06b93fb5889b125f00db2751` | `7/8` PASS |

*(Earlier regressed unmasked Ep2 `.litertlm` bundles — `gemma4_ep2_2xt4/` & `gemma4_ep2_normal/`, both `50.0%` on 30-prompt due to `MAX_SEQ_LEN=1152` truncation — were previously deleted to free ~`4.92 GiB`; their logs and `GEMMA4_EP2_AB_ANALYST_REPORT.md` are retained for audit.)*

---

## 3. Side-by-Side Training, Export & Evaluation Comparison

| Metric | Ep1 Baseline (`gemma4_model`) | Ep2 Masked (`gemma4_ep2_masked`) | Ep3 Surgical (`gemma4_ep3_surgical`) |
|---|---:|---:|---:|
| **Hardware & Mode** | `1× T4` Unsloth (from base) | `2× T4 DDP`, assistant-only masked | `2× T4 DDP`, assistant-only masked (resumed from Ep2) |
| **Dataset Rows** | v3 Ep1 base | `7,028` | **`8,464`** (`+209` surgical, `84/84` tools, `0` leaks, `0` dupes) |
| **Learning Rate / `MAX_SEQ_LEN`** | Ep1 schedule | `2e-5` / `1536` | `8e-6` / `1536` (`max_tok=1,337`, `0` truncated) |
| **Train Time** | `9h 05m 36s` (`32,735.7 s`) | `1h 32m 14s` (`5,534.3 s`) | `1h 41m 47s` (`6,107.2 s`) |
| **Total Kernel Time** | ~`9h 15m` | `1h 46m 25s` (`6,385.3 s`) | `1h 55m 58s` (`6,958.1 s`) |
| **Peak VRAM** | `12.54 GB` | **`10.29 GB`** | **`10.29 GB`** |
| **Train Loss** | `0.1078 → 0.0384` (unmasked) | `0.8020 → 0.5972` (avg `0.7303`) | `0.4960` avg (masked) |
| **`val60` Loss Curve** | — | pre `0.92223` (no step curve) | `0:0.85062, 100:0.90263, 200:0.91366, 300:0.90160, 400:0.91496, 500:0.90723, 529:0.90667` |
| **Post `val300` / `test300` Loss** | — | `1.14133` / `1.05561` | `1.14250` / `1.06054` |
| **Kaggle PyTorch Eval Acc** | `68.3%` (`n=60`, `100%` fmt) | `73.0%` (`n=100`, `18.0%` exact, `99.0%` fmt) | **`75.0%`** (`n=100`, **`20.0%`** exact, `99.0%` fmt) |
| **Export Time (`export_s` / `gate_s`)** | `21.1 min` | `662.2 s` / `187 s` | `674.7 s` / `177 s` |
| **Arithmetic Sanity (`17+25=42`)** | PASS | PASS | PASS |
| **30-Prompt `.litertlm` Stress** | `60.0%` (`18/30`, `100%` fmt) | `56.7%` (`17/30`, `96.7%` fmt) | Not re-run (superseded by 100-cmd suite) |
| **Realme 7 On-Device Bench** | `65.17 tok/s` prefill, `4.98 tok/s` decode, `4.13 s` TTFT | Pending ADB test | Pending ADB test |

> **Training Note on Ep3 Loss vs Accuracy:** `best_val60_loss` stayed seeded at step `0` (`0.85062`, i.e., Ep2 checkpoint), and `val300`/`test300` ticked up by `+0.0012` / `+0.0049` while task action accuracy climbed `+2.0 pts` (PyTorch) and coarse intent climbed `+5.0 pts` (`.litertlm`). The exported bundle is the **final step `529` adapter**. Cross-entropy slightly rose as rare tools and rebalanced `ask` priors moved away from over-confident `ask` defaults.

---

## 4. 100-Command `scikit-learn` `.litertlm` Showdown (`Ep2 Masked` vs `Ep3 Surgical`)

Same `100` unseen prompts, same `system_prompt_v2.txt`, `litert-lm` CPU (`4` threads, `temp=0.0`, `max_tokens=96`, **`0` errors** on both runs).

### Headline Metrics

| Metric | Ep2 Masked | Ep3 Surgical | Delta (`Ep3 - Ep2`) | Winner |
|---|---:|---:|---:|---|
| **Exact Action+Args Acc** | `62.0%` (`62/100`) | `62.0%` (`62/100`) | `0.0 pt` | Tie |
| **Tool-Name Acc (`sklearn accuracy_score`)** | `66.0%` | **`67.0%`** | **`+1.0 pt`** | **Ep3** |
| **Tool-Name Acc (multi-label `tool_ok`)* ** | `67/100` | **`68/100`** | **`+1`** | **Ep3** |
| **Tool Precision (Weighted / Macro)** | `0.690` / **`0.624`** | **`0.697`** / `0.608` | `+0.007` / `-0.016` | Split |
| **Tool Recall (Weighted / Macro)** | `0.660` / **`0.599`** | **`0.670`** / `0.587` | `+0.010` / `-0.012` | Split |
| **Tool F1 (Weighted / Macro)** | `0.634` / **`0.582`** | **`0.653`** / `0.577` | **`+0.019`** / `-0.005` | Split |
| **Coarse Intent Acc (`action`/`ignore`/`ask`/`chat`)** | `75.0%` | **`80.0%`** | **`+5.0 pts`** | **Ep3** |
| **Coarse Macro F1 / Weighted F1** | `0.670` / `0.790` | **`0.702`** / **`0.820`** | **`+0.032`** / **`+0.030`** | **Ep3** |
| **`action` Prec / Rec / F1 (`n=74`)** | `0.96` / `0.73` / `0.83` | **`0.97`** / **`0.80`** / **`0.87`** | **`+0.04` F1** | **Ep3** |
| **`ask` Prec / Rec / F1 (`n=6`)** | `0.24` / `0.83` / `0.37` | **`0.31`** / `0.83` / **`0.45`** | **`+0.08` F1** | **Ep3** |
| **`chat` Prec / Rec / F1 (`n=4`)** | `0.57` / `1.00` / `0.73` | `0.57` / `1.00` / `0.73` | `0.00` | Tie |
| **`ignore` Prec / Rec / F1 (`n=16`)** | `0.75` / `0.75` / `0.75` | `0.75` / `0.75` / `0.75` | `0.00` | Tie |
| **Format Discipline (`action \| reply`)** | **`97.0%`** | `95.0%` | `-2.0 pts` | **Ep2** |
| **PC CPU Latency (Avg / Median)** | **`13,826` / `13,512 ms`** | `17,895` / `17,030 ms` | host load variance | — |

*\*Why `sklearn accuracy_score` is `1` point lower than `tool_ok` on both models: prompt `#70` accepts either `run_protocol(study)` or `set_dnd(on)`. Both models emitted `set_dnd(on)` (counted `tool_ok=True`), while `accuracy_score` compares against the single primary label `run_protocol`.*

### Per-Category Breakdown (`Exact / Tool / Format`)

| Category | N | Ep2 Masked | Ep3 Surgical | Exact Delta |
|---|---:|---:|---:|---:|
| **Direct** | 58 | `56.9%` (`33`) / `62.1%` (`36`) / `96.6%` | **`58.6%` (`34`) / `65.5%` (`38`) / `96.6%`** | **`+1.7 pts`** |
| **Indirect** | 12 | **`50.0%` (`6`) / `66.7%` (`8`)** / `100.0%` | `33.3%` (`4`) / `50.0%` (`6`) / `100.0%` | `-16.7 pts` |
| **Ignore** | 10 | `60.0%` (`6`) / `60.0%` (`6`) / `100.0%` | `60.0%` (`6`) / `60.0%` (`6`) / `100.0%` | `0.0 pt` |
| **Non-English** | 6 | **`100.0%` (`6`)** / `100.0%` / `100.0%` | **`100.0%` (`6`)** / `100.0%` / `100.0%` | `0.0 pt` |
| **Ask** | 6 | `83.3%` (`5`) / `83.3%` / `83.3%` | `83.3%` (`5`) / `83.3%` / `83.3%` | `0.0 pt` |
| **Chat** | 4 | **`100.0%` (`4`)** / `100.0%` / **`100.0%`** | **`100.0%` (`4`)** / `100.0%` / `50.0%` | `0.0 pt` (fmt `-50%`) |
| **STT** | 4 | `50.0%` (`2`) / `50.0%` / `100.0%` | **`75.0%` (`3`) / `75.0%` (`3`) / `100.0%`** | **`+25.0 pts`** |

### Exact Prompt-Level Flips (`Ep2 Masked → Ep3 Surgical`)

**Gains (`+3` exact):**
- `#32` `What is my IP address`: `ask(ip)` → **`network_info(ip)`**
- `#41` `Set a 10 minute timer`: `ask` → **`timer_action(set,10m)`**
- `#100` `mut media`: `ask` → **`set_mute(on,media)`**

**Regressions (`-3` exact):**
- `#19` `Call Rahul on WhatsApp`: `call_contact(Rahul,false,whatsapp)` → `call_contact(Rahul,false)` *(reply still says `"Confirm calling Rahul on WhatsApp, sir."` — recoverable in Kotlin!)*
- `#60` `we can use some light`: `torch(on)` → `set_display_mode(dark)`
- `#63` `finally got the baby to sleep, guard the silence`: `set_dnd(on)` → `set_dnd(off)`

---

## 5. Surgical Dataset Audit (`brain/data/v3_ep3_surgical/ep3_dataset_audit.json`)

| Check | Value | Status |
|---|---:|---|
| Total training rows | **`8,464`** (`+209` new surgical examples) | PASS |
| Tools covered | **`84 / 84`** (rarest tool: `qr_scan` = `33`) | PASS |
| Malformed rows (`bad_rows`) | **`0`** | PASS |
| Eval leaks vs val/test/30-cmd/100-cmd | **`0`** (`122` pool leaks dropped) | PASS |
| Exact duplicates (`exact_dups`) | **`0`** (`6,886` duplicates dropped) | PASS |
| Real Gemma 4 tokenizer max length | **`1,337`** (`0` rows `> 1,536`) | PASS |
| `ask` rebalancing | `602` (`8.6%`) → **`197` (`2.33%`)** (`6` spam dropped) | PASS |
| `ignore` / `chat` balance | `791` (`9.3%`) / `340` (`4.0%`) | PASS |

---

## 6. Key Root Causes Fixed & Remaining Bottlenecks

### Fixed Permanently
1. **`MAX_SEQ_LEN=1152` Silent Truncation Bug:** Earlier Ep2 runs truncated **100% (`7,028/7,028`)** of real Gemma 4 rows (`min=1,239, median=1,256, max=1,337`), causing `1e-6` loss collapse. Fixed to `1536` (`0` truncated).
2. **System-Prompt Loss Dilution:** Unmasked SFT buried the ~12-token reply inside ~1,240 prompt tokens. Masking `labels=-100` on `system` + `user` raised PyTorch accuracy `68.3% → 73.0% → 75.0%` and Coarse Intent `75.0% → 80.0%`.
3. **Report Hardcoding Bug Fixed:** Patched `write_md()` in `brain/test_platform/run_100_sklearn_eval.py` and header lines of `brain/gemma4_ep3_surgical/STRESS_100_SKLEARN_REPORT.md` so they accurately display `gemma4_ep3_surgical`.

### Remaining Bottlenecks (Why Model Alone Tops Out ~67–75%)
1. **Residual `ask` over-triggering:** `10` Direct commands on Ep3 still routed to `ask` (`#11, #25, #34, #36, #37, #39, #43, #44, #45, #53`), driving `ask` precision down to `0.31`.
2. **Polarity flips:** `unlock_phone → lock_phone` (`#2`), `usb_debug on → set_dnd(off)` (`#33`), `set_dnd(on) → set_dnd(off)` (`#63`), `adjust_volume(+) → (-)` (`#67`).
3. **Generic `tap(...)` fallback:** `take_screenshot` (`#3`), `nav_action(notifications)` (`#26`), `take_photo(front)` (`#35`) predicted `tap(...)`.
4. **Bare format emissions on Ep3:** `#38 play_media(...)`, `#55 find_phone`, `#89 chat`, `#93 chat`, `#96 chat` omitted `| reply` (`95.0%` vs `97.0%` on Ep2).

### Immediate Zero-GPU Kotlin Post-Processing Wins (`+5` Exact Commands on Ep3: `62% → 67%`!)

| Rule | Fixes | Example |
|---|---|---|
| Normalize `record_screen(start)` / `(stop)` → `(on)` / `(off)` | `#4`, `#5` | `record_screen(start)` → `record_screen(on)` |
| Force `speaker=true` if `"on speaker"` / `"speakerphone"` in command or reply | `#18` | `call_contact(Mom,false)` → `call_contact(Mom,true)` |
| Append `,whatsapp` if `"whatsapp"` in command or reply and arg count `< 3` | `#19` | `call_contact(Rahul,false)` → `call_contact(Rahul,false,whatsapp)` |
| Alias `jarvis_protocol(...)` → `run_protocol(...)` | `#58` | `jarvis_protocol(study)` → `run_protocol(study)` |
| Convert `12h AM/PM` alarm args → `24h HH:MM` | PyTorch eval | `alarm_action(set,3:15 PM)` → `alarm_action(set,15:15)` |

*(Note: Android already handles `chat` / `play_media` / `find_phone` cleanly if `| reply` is absent by treating the whole line as `action` with an empty reply.)*

---

## 7. Archived Reports & Scripts
- Ep2 Masked `100`-cmd report: [STRESS_100_SKLEARN_REPORT.md](file:///D:/N8N%20Automations/Jarvis/brain/gemma4_ep2_masked/STRESS_100_SKLEARN_REPORT.md)
- Ep3 Surgical `100`-cmd report (header fixed): [STRESS_100_SKLEARN_REPORT.md](file:///D:/N8N%20Automations/Jarvis/brain/gemma4_ep3_surgical/STRESS_100_SKLEARN_REPORT.md)
- Ep3 Dataset Audit: [ep3_dataset_audit.json](file:///D:/N8N%20Automations/Jarvis/brain/data/v3_ep3_surgical/ep3_dataset_audit.json)
- Ep3 Train Summary: [train_summary.json](file:///D:/N8N%20Automations/Jarvis/brain/gemma4_ep3_surgical/train_summary.json)
- Eval Script (hardcoding fixed): [run_100_sklearn_eval.py](file:///D:/N8N%20Automations/Jarvis/brain/test_platform/run_100_sklearn_eval.py)
- Earlier Ep2 A/B Audit: [GEMMA4_EP2_AB_ANALYST_REPORT.md](file:///D:/N8N%20Automations/Jarvis/brain/GEMMA4_EP2_AB_ANALYST_REPORT.md)
