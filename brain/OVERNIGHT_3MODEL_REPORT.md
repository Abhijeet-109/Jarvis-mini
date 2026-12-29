# J.A.R.V.I.S v3 — Overnight 3-Model Training & LiteRT-LM Report

**Generated:** 2026-12-29 07:52 IST  
**Dataset:** `bgmiaccountno5/jarvis-dataset-v3` (`14,340` rows total: `11,126` train / `1,381` val / `1,385` test sequences; `81/81` tools; `0.00%` core leakage)  
**Hardware:** Cloud only (**Kaggle `2× Tesla T4` / `30 GiB CPU`** + **Google Colab `Tesla T4`**) — **zero PC GPU used**.

---

## 1. Summary Comparison

| Model | Base HF Repo | Platform | Status | Train Time | Peak VRAM | Final Train Loss | Action Acc (`n=60`) | Exact (`n=60`) | Format | `.litertlm` Size | SHA-256 (remote == local) |
|---|---|---|---|---:|---:|---:|---:|---:|---:|---:|---|
| **`qwen25_1p5b`** | `Qwen/Qwen2.5-1.5B-Instruct` | Kaggle T4 + 30 GiB CPU | **COMPLETE** | `92.3 min` (`5540.8s`) | `8.73 GB` | **`0.1874`** | **`55.0%`** | **`20.0%`** | **`100.0%`** | **`770.1 MiB`** (`807,518,208 B`) | `9d85b22416af0610f5ed158303d9ab03922202f406e262b547d6fc300ed2dc35` |
| **`qwen3_1p7b`** | `Qwen/Qwen3-1.7B` (`enable_thinking=False`) | Kaggle T4 + 30 GiB CPU | **COMPLETE** | `116.2 min` (`6969.6s`) | `9.47 GB` | **`0.2436`** | **`53.3%`** | **`18.3%`** | **`100.0%`** | **`853.4 MiB`** (`894,828,544 B`) | `9aa0e84b8af5133de1997404499f428c2166aa607e2e052a8647d75f79609654` |
| **`gemma4_e2b`** | `unsloth/gemma-4-E2B-it` | Colab T4 | **STALLED @ Step `266/696`** | `3h 08m` elapsed | `~12.8 GB` | **`0.0403`** *(val `0.0443` @ Step 250)* | *Pending* | *Pending* | *Pending* | *~2.46 GiB (expected)* | *Not yet completed* |

---

## 2. Local Artifacts Verified on Disk

### Model 2 — `qwen25_1p5b`
- **Model:** `D:\N8N Automations\Jarvis\brain\qwen25_model\jarvis_v3_qwen25_1p5b.litertlm` (`807,518,208` bytes, `770.1 MiB`)
- **Reports:** `train_summary.json`, `export_report.json`, `convert.log`
- **Kaggle Train:** `bgmiaccountno5/jarvis-v3-train-qwen2-5-1-5b`
- **Kaggle Adapter Dataset:** `bgmiaccountno5/jarvis-v3-adapter-qwen25` (private, `ready`)
- **Kaggle Convert:** `bgmiaccountno5/jarvis-v3-litert-lm-qwen25` (`export_rc: 0`, `938.7s`, `dynamic_wi4_afp32`)

### Model 3 — `qwen3_1p7b`
- **Model:** `D:\N8N Automations\Jarvis\brain\qwen3_model\jarvis_v3_qwen3_1p7b.litertlm` (`894,828,544` bytes, `853.4 MiB`)
- **Reports:** `train_summary.json`, `export_report.json`, `convert.log`
- **Kaggle Train:** `bgmiaccountno5/jarvis-v3-train-qwen3-1-7b`
- **Kaggle Adapter Dataset:** `bgmiaccountno5/jarvis-v3-adapter-qwen3` (private, `ready`)
- **Kaggle Convert:** `bgmiaccountno5/jarvis-v3-litert-lm-qwen3` (`export_rc: 0`, `981.3s`, `dynamic_wi4_afp32`)

### Model 1 — `gemma4_e2b`
- **Colab Cell 2 (`HekfdEjGf2Di`):** Reached Step **`266/696`** (`Epoch 0.38/1`, `3:08:29` elapsed, steady `~42.5 s/step`, FP32 + host-RAM PLE table offload), then froze for 16+ min with no Python traceback.
- **Step 250 Eval:** `train_loss = 0.040293`, `val_loss = 0.044277` (train/val gap **`0.0040`** — nearly **5× lower loss** than Qwen2.5 at only 36% of Epoch 1!).
- **Colab Monitor stood down** cleanly (`task-407` cancelled) without reloading the browser tab.

---

## 3. Key Technical Findings & Fixes
1. **Kaggle `bgmiaccountno5` GPU WORKS (`2× Tesla T4`):** The earlier `jarvis-v3-train-gemma4-e2b` error was NOT a Persona/GPU block — it was `AttributeError: 'Gemma4Processor' object has no attribute 'convert_tokens_to_ids'`, fixed by unwrapping `tok = getattr(processor_or_tok, "tokenizer", processor_or_tok)`.
2. **`hf-to-litertlm==0.1.3` limitation:** Confirmed latest on PyPI. It rejects local LoRA adapter folders for non-Gemma-4 models (`FAIL route: local folders convert only for Gemma 4 E2B`).
3. **Proven Qwen `.litertlm` recipe:** `PeftModel.merge_and_unload()` on CPU → **`litert-torch export_hf`** (`--quantization_recipe=dynamic_wi4_afp32 --prefill_lengths="[256, 512]" --cache_length=4096`) ran cleanly (`export_rc: 0`, ~16 min each) on Kaggle 30 GiB CPU.
4. **Why Qwen2.5 (`770.1 MiB`) & Qwen3 (`853.4 MiB`) are huge wins for Realme 7 (`5.50 GiB` RAM):** Both are **~3× smaller** than Gemma 4 E2B (`2.460 GiB`), leaving far more RAM headroom on-device.

---

## 4. Recommended Next Steps
1. **Finish `gemma4_e2b` on Kaggle T4** (with `Gemma4Processor` unwrap fix + periodic checkpoint saving) — its **0.0403 loss** at Step 250 suggests dramatically higher accuracy than Qwen (`0.1874`/`0.2436`) if the `2.46 GiB` size fits Realme 7 smoothly.
2. **Benchmark `jarvis_v3_qwen25_1p5b.litertlm` & `jarvis_v3_qwen3_1p7b.litertlm`** on our local eval bench (`http://127.0.0.1:8090`) and on Realme 7 via Google AI Edge Gallery to compare decode speed (tok/s), TTFT, and real command accuracy.
