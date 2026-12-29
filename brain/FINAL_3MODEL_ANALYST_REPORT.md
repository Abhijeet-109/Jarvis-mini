# J.A.R.V.I.S v3 — Final 3-Model Analyst Report

**Generated:** 2026-12-29 18:58 IST  
**Dataset:** `jarvis-dataset-v3` (`14,340` total rows → `11,126` train / `1,381` val / `1,385` test sequences; `81/81` orthogonal tools; `0.00%` core leakage)  
**Target Device:** Realme 7 (`RMX2151`, Android 12, `5.50 GiB` total RAM, `arm64-v8a`)  
**Compute Used:** **100% Cloud** (Kaggle `2× Tesla T4` / `30 GiB CPU` across `bgmiaccountno5` & `abhijeetlahade109`, plus initial Colab T4 test) — **zero PC GPU used**.

---

## 1. Executive Leaderboard (Final Verified `.litertlm` Models on Disk)

| Metric | **`qwen3_1p7b` v2 (3 ep)** | **`qwen25_1p5b` v2 (3 ep)** | **`gemma4_e2b` (1 ep)** |
|---|---:|---:|---:|
| **Base HF Model** | `Qwen/Qwen3-1.7B` (`enable_thinking=False`) | `Qwen/Qwen2.5-1.5B-Instruct` | `unsloth/gemma-4-E2B-it` |
| **Total Epochs** | **3** (Ep1 + Ep2–3) | **3** (Ep1 + Ep2–3) | **1** (Ep2 planned next) |
| **Frozen-Test Action Acc** | **`85.0%`** (`n=100`, **#1**) | **`77.0%`** (`n=100`, **#2**) | **`68.3%`** (`n=60`, **#1 at Ep1!**) |
| **Format Discipline (`\|`)** | **`100.0%`** | **`100.0%`** | **`100.0%`** |
| **Exact String Match*** | `24.0%` | `22.0%` | `18.3%` |
| **Best Validation Loss** | `0.0442` | `0.0439` | **`0.03606`** (**-18% lower!**) |
| **Test Loss (`n=300`)** | `0.0422` | **`0.0416`** | *Not logged in Ep1 script* |
| **Ep1 → Final Train Loss** | `0.2436` → `0.0461` | `0.1874` → `0.0429` | `1.554` → **`0.0384`** *(avg `0.1078`)* |
| **Peak VRAM (T4)** | `12.26 GB` | `12.75 GB` | `12.54 GB` |
| **`.litertlm` File Size** | **`853.4 MiB`** (`894,828,544 B`) | **`770.1 MiB`** (`807,518,208 B`) | **`2.460 GiB`** (`2,641,512,560 B`) |
| **Size vs Realme 7 RAM** | `15.2%` of RAM (lightweight) | **`13.7%` of RAM (lightest)** | `44.7%` of RAM (tight) |
| **Conversion Route** | `litert-torch export_hf` (`dynamic_wi4_afp32`) | `litert-torch export_hf` (`dynamic_wi4_afp32`) | `hf-to-litertlm==0.1.3` (`7/8` gate PASS) |
| **SHA-256 (remote == local)** | `1bf589f00177e920eb99ddf3f2340530e786ab82a189499f4cd0cad09184d92c` | `d635a41945cdbd932dee03048cdea00554dae6ff4d7c82e456ee1731884d7c1d` | `ec9eb9b22b388255b27ec0977e70bd336bebd75211ee7f4882e90b1611890b28` |

*\*Exact string match requires word-for-word identical reply phrasing (e.g. `"Display recorder off, sir."` vs `"Display recording turned off, sir."` is marked wrong). **Action accuracy** is the real command-execution metric.*

### Key Analyst Insight
- **Best Accuracy Today:** **`qwen3_1p7b` v2 (`85.0%`)** — **3× smaller** than Gemma 4 E2B, super light on Realme 7 RAM.
- **Highest Ceiling (Most Under-Trained):** **`gemma4_e2b`** — hit **`0.03606` validation loss** (18% lower than both converged Qwen models!) and **`68.3%` action acc** (+13% to +15% ahead of both Qwen Ep1 scores!) after **just 1 epoch**. It has the clearest upside for a targeted **Epoch 2** fine-tune.

---

## 2. Per-Category Frozen-Test Breakdown (`n=100`, Same Random Seed `42`)

| Category | **`qwen3_1p7b` v2 (3 ep)** | **`qwen25_1p5b` v2 (3 ep)** | Notes |
|---|---:|---:|---|
| **`direct` + `indirect` combined** (`n=78`) | **`64/78` (`82.1%`)** | `55/78` (`70.5%`) | `qwen25` dataset lacked `jarvis_v3_test.jsonl`, so `infer_kind()` merged `indirect` into `direct` |
| — `direct` (`n=64`) | **`87.5%`** (`56/64`) | *merged above* | Core tool calling + argument slots |
| — `indirect` (`n=14`) | **`57.1%`** (`8/14`) | *merged above* | Natural/implied requests (biggest room to grow!) |
| **`ignore`** (`n=11`, incl. Hinglish/noise) | **`100.0%`** (`11/11`, `100%` exact) | **`100.0%`** (`11/11`, `100%` exact) | Zero false triggers |
| **`ask`** (`n=5`) | **`100.0%`** (`5/5`) | **`100.0%`** (`5/5`) | Proper clarification |
| **`chat`** (`n=6`) | `83.3%` (`5/6`) | **`100.0%`** (`6/6`) | Persona conversation |
| **`format` (`\|`)** | **`100.0%`** (`100/100`) | **`100.0%`** (`100/100`) | Zero malformed outputs |

---

## 3. Epoch-by-Epoch Validation Curves (`eval_loss`)

### `qwen25_1p5b` — Ep1 → Ep4 (Empirical U-Curve from v1 + v2)
| Total Epoch | v2 `eval_loss` | v1 `eval_loss` (4-ep probe) | Verdict |
|---:|---:|---:|---|
| `1.36` | `0.0473` | `0.04757` | Rapid drop |
| `1.72` | `0.0458` | `0.04597` | Improving |
| `2.08` | `0.0448` | `0.04496` | Improving |
| `2.44` | `0.0441` | `0.04402` | Near minimum |
| **`2.80`** | `0.0440` | **`0.04383`** | **Global optimum** |
| **`3.00`** | **`0.0439`** | — | **Best saved checkpoint (`test_loss=0.0416`)** |
| `3.16–4.00` | — | `0.04413 → 0.04420 → 0.04416` | Plateau / slight overfit |

### `qwen3_1p7b` — Ep2–3 (`v2`, `enable_thinking=False`)
| Total Epoch | Step | `eval_loss` | Verdict |
|---:|---:|---:|---|
| `1.36` | `250` | `0.0472` | Rapid drop |
| `1.72` | `500` | `0.0460` | Improving |
| `2.08` | `750` | `0.0450` | Improving |
| `2.44` | `1000` | `0.0443` | Near minimum |
| `2.80` | `1250` | **`0.0442`** | Optimal |
| **`3.00`** | `1392` | **`0.0442`** | **Best saved checkpoint (`test_loss=0.0422`)** |

### `gemma4_e2b` — Epoch 1 (FP32 + Host-RAM PLE Offload)
| Epoch | `train_loss` | `eval_loss` | LR | Drop vs Prev |
|---:|---:|---:|---:|---:|
| `0.036` | `1.5540` | — | `1.37e-4` | — |
| `0.108` | `0.0625` | — | `1.98e-4` | — |
| `0.360` | `0.0404` | `0.03843` | `1.53e-4` | — |
| `0.719` | `0.0374` | `0.03645` | `4.07e-5` | `−0.00198` |
| **`1.000`** | `0.0384` *(avg `0.1078`)* | **`0.03606`** | `5.46e-7` | **`−0.00039`** *(still dropping!)* |

---

## 4. End-to-End Timings (Every Stage Measured)

| Model | Ep1 Train | Ep2–3 Train (v2) | `.litertlm` Export | Download & Verify | Total Saved-Pipeline Time* |
|---|---:|---:|---:|---:|---:|
| **`qwen25_1p5b`** | `92.3 min` (`5,540.8s`) | `204.8 min` (`12,286.1s` / `3h 25m`) | `16.2 min` (`973.1s`) | `2.3 min` | **`~5h 20m`** |
| **`qwen3_1p7b`** | `116.2 min` (`6,969.6s`) | `235.8 min` (`14,150.5s` / `3h 56m`) | `21.3 min` (`1,275.2s`) | `2.6 min` | **`~6h 25m`** |
| **`gemma4_e2b`** | `545.6 min` (`32,735.7s` / `9h 06m`) | *TBD (Ep2 planned)* | `21.1 min` (`1,264.5s`) | `7.0 min` | **`~9h 42m`** |

*\*Excludes wasted/failed attempts documented below (v1 Qwen2.5 crash at `4h 47m`, cancelled v1 Qwen3 at `5h 00m`, and stalled Colab Gemma4 at `3h 08m`).*

### Verified Local Directories (Single Clean `.litertlm` Per Folder)
- `D:\N8N Automations\Jarvis\brain\gemma4_model\jarvis_v3_gemma4_e2b.litertlm` (`2,641,512,560 B`)
- `D:\N8N Automations\Jarvis\brain\qwen25_model\jarvis_v3_qwen25_1p5b.litertlm` (`807,518,208 B`) — Ep1 replaced cleanly
- `D:\N8N Automations\Jarvis\brain\qwen3_model\jarvis_v3_qwen3_1p7b.litertlm` (`894,828,544 B`) — Ep1 replaced cleanly

---

## 5. Mistakes Made, Root Causes & Resolutions (Honest Post-Mortem)

| # | Mistake / Failure | Root Cause | Time Lost | Exact Fix / Resolution |
|---|---|---|---:|---|
| **1** | `qwen25` v1 crashed after `4h 47m` with `KeyError: 'input_ids'` **before saving adapter** | Called `trainer.evaluate(test_loss_ds)` on raw untokenized `{"text": ...}` **before** `model.save_pretrained(OUT_DIR)` | `~4h 47m` | Moved adapter + partial summary save **immediately after `trainer.train()`**; replaced raw eval with safe tokenized PyTorch loop in `try/except` |
| **2** | `qwen3` v1 had the identical bug and had to be cancelled at ~5h | Copy-pasted same post-train eval block before saving | `~5h 00m` | Cancelled v1, pushed v2 with identical save-first + `try/except` fix (`COMPLETE`, **`85.0%`!**) |
| **3** | Checkpoints stored in `/kaggle/temp/ckpt` on Qwen v1 | `/kaggle/temp` is wiped when a Kaggle batch script exits/errors | Lost recovery | For future runs: **always** use `/kaggle/working/ckpt` (already used in `gemma4/train.py`!) |
| **4** | `gemma4` v1 crashed at `6.5 min` (`Gemma4Processor`) | Unsloth returns a multimodal `Gemma4Processor`, not a tokenizer (`convert_tokens_to_ids` missing) | `~7 min` | Unwrapped `tok = getattr(processor_or_tok, "tokenizer", processor_or_tok)`, kept `processor_or_tok.save_pretrained()` |
| **5** | Colab free T4 stalled on `gemma4` at Step `266/696` | Free Colab session limit + no `save_steps` checkpointing | `~3h 08m` | Moved to Kaggle CLI batch (`12h` cap) with `save_steps=250` in `/kaggle/working/ckpt` |
| **6** | `hf-to-litertlm==0.1.3` rejected Qwen local LoRA folders | Tool only supports local LoRA folders for **Gemma 4 E2B** | `~1 min` | Used `hf-to-litertlm==0.1.3` for **Gemma 4 E2B**; used official `PeftModel.merge_and_unload()` + `litert-torch export_hf` (`dynamic_wi4_afp32`) for **both Qwen models** |
| **7** | `abhijeetlahade109` blocked Internet initially (`NameResolutionError`) | Phone verification not yet completed on 2nd Kaggle account | `~5 min` | User verified phone → unlocked `Internet on` + 3rd simultaneous GPU slot |
| **8** | `qwen25` v2 `per_category` merged `indirect` into `direct` | `jarvis_v3_test.jsonl` not matched during `load_kind_map()` | Reporting only | Combined `direct+indirect` metric (`55/78` vs `64/78`) used for fair apples-to-apples comparison |

---

## 6. Do's & Don'ts Playbook (Mandatory for Next Phase)

### DO
- **Always save weights FIRST**, the exact line after `trainer.train()` — before **any** post-train evaluation, formatting, or logging.
- **Always put checkpoints in `/kaggle/working/ckpt`** (`save_total_limit=1` or `2`), never `/kaggle/temp/ckpt`.
- **Wrap every post-train eval in its own `try/except`** so an eval bug can never destroy trained weights.
- **Use a local zero-credit watcher script (`watch_3.py`)** polling every 3 min — saves AI quota while waking instantly on `COMPLETE`/`ERROR`.
- **Verify exact bytes + SHA-256** against `export_report.json` before replacing any existing `.litertlm` file.
- **Check exact Kaggle CLI status** when the browser shows an old error — Kaggle URLs default to Version #1 even after v2/v3 finish cleanly.
- **Use `litert-torch export_hf` (`dynamic_wi4_afp32`)** for Qwen models and **`hf-to-litertlm==0.1.3`** for Gemma 4 E2B local LoRA adapters.
- **Smoke-test `2× T4` DDP on a 2-min tiny run** before committing an overnight multi-hour job.

### DON'T
- **Don't shrink `batch_size` below `4` for Gemma 4 E2B on T4** — its `4.38 GB` per-layer embedding table lives in host RAM and copies over PCIe per micro-batch; smaller batches make it **2×–4× slower**.
- **Don't train Qwen past 3 total epochs** on `jarvis-dataset-v3` — empirically peaked at **2.80–3.00** (`0.0438–0.0442`) and plateaued/overfit past 3.16.
- **Don't trust `exact` match alone** — it penalizes valid natural replies; judge command quality primarily by **`action_acc`** + **`indirect` accuracy** + **`ignore` precision**.
- **Don't run untested `torchrun` DDP inside Unsloth** on a full run without a verified smoke test first.
- **Don't pass `-bnb-4bit` in `adapter_config.json`** — always patch `base_model_name_or_path` to the unquantized HF repo ID before `.litertlm` conversion.
- **Don't pass a merged Gemma 4 folder to `hf-to-litertlm==0.1.3`** — always pass the LoRA adapter folder.

---

## 7. Recommended Next Phase (After Reviewing This Report)
1. **Benchmark all 3 final `.litertlm` files head-to-head** on our local bench (`http://127.0.0.1:8090`) and on **Realme 7** (AI Edge Gallery): measure tok/s, TTFT, RAM footprint, and real-world commands — especially **`indirect`** (`"it's too loud"`, `"packed elevator"`, `"guard the silence"`).
2. **Analyze Gemma 4 E2B Epoch 2 math & hardware:**
   - Current Epoch 1 hit **`0.03606` val loss** (still dropping). Target **1 extra epoch** (total `2.0`, fresh `lr=5e-5` cosine, `eval_steps=175`, `load_best_model_at_end=True`, save-first + `/kaggle/working/ckpt`).
   - Run a **2-minute smoke test** on Kaggle `2× T4` DDP **and** compare faster `bf16` GPU options (L4/A100) before committing another 9-hour T4 run.
3. **Target the real accuracy gap (`indirect` at `57.1%`):** if we make a `v4` dataset, add more varied `indirect` and STT-typo examples — `ignore` (`100%`), `ask` (`100%`), and `format` (`100%`) are already solved!
