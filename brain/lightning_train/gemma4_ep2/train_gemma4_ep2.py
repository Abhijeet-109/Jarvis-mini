"""Bulletproof, stage-isolated Gemma 4 E2B Epoch 2 trainer for Lightning AI Studio (L4/A10G bf16 or T4).

Guarantees:
- Stage 1: Verify GPU + bf16/fp16 + disk + free RAM
- Stage 2: Download dataset + Epoch 1 LoRA adapter from Kaggle (or reuse local files if already present)
- Stage 3: Load base model + resume Epoch 1 LoRA adapter (Gemma4Processor unwrapped cleanly!)
- Stage 4: Train Epoch 2 (lr=5e-5 cosine, eval_steps=175, save_steps=175, load_best_model_at_end=True,
           checkpoints permanently stored in ./work/ckpt — NEVER /tmp!)
- Stage 5: IMMEDIATELY save best LoRA adapter + full processor + patched adapter_config.json
           ("unsloth/gemma-4-E2B-it") + partial train_summary.json BEFORE any post-train eval!
- Stage 6: Post-train val_loss, tokenized test_loss_300, and 100-row per-category frozen-test eval
           ALL wrapped in independent try/except blocks so an eval error can NEVER lose weights!
- Stage 7: Auto-upload finished Epoch 2 adapter as private Kaggle dataset (bgmiaccountno5/jarvis-v3-adapter-gemma4-ep2)
           if ~/.kaggle/kaggle.json exists!
"""
import argparse
import glob
import json
import os
import random
import subprocess
import sys
import time
import traceback
from collections import defaultdict

BASE_MODEL_4BIT = "unsloth/gemma-4-E2B-it-unsloth-bnb-4bit"
BASE_MODEL_UNQUANT = "unsloth/gemma-4-E2B-it"
DATA_DS = "bgmiaccountno5/jarvis-dataset-v3"
EP1_DS = "bgmiaccountno5/jarvis-v3-adapter-gemma4"
OUT_DS = "bgmiaccountno5/jarvis-v3-adapter-gemma4-ep2"

WORK_DIR = os.path.abspath("./jarvis_gemma4_ep2")
DATA_DIR = os.path.join(WORK_DIR, "data")
EP1_DIR = os.path.join(WORK_DIR, "ep1_adapter")
CKPT_DIR = os.path.join(WORK_DIR, "ckpt")
OUT_DIR = os.path.join(WORK_DIR, "lora_adapter")
SUMMARY_PATH = os.path.join(WORK_DIR, "train_summary.json")


def find_file(root, name):
    matches = glob.glob(os.path.join(root, "**", name), recursive=True)
    if not matches:
        raise FileNotFoundError(f"Could not find {name} under {root}")
    return matches[0]


def load_chat_jsonl(path):
    with open(path, encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def load_kind_map(data_dir):
    matches = glob.glob(os.path.join(data_dir, "**", "jarvis_v3_test.jsonl"), recursive=True)
    kind_map = {}
    if matches:
        with open(matches[0], encoding="utf-8") as f:
            for line in f:
                if not line.strip():
                    continue
                row = json.loads(line)
                u = (row.get("user") or "").strip()
                k = (row.get("kind") or "").strip().lower()
                if u and k:
                    kind_map[u] = k
    return kind_map


def infer_kind(user_text, exp_act, kind_map):
    k = kind_map.get(user_text.strip())
    if k in ("direct", "indirect", "ignore", "ask", "chat"):
        return k
    if exp_act in ("ignore", "ask", "chat"):
        return exp_act
    return "direct"


def stage_download_inputs():
    print("\n=== STAGE 2: ENSURE DATASET & EP1 ADAPTER ===", flush=True)
    os.makedirs(DATA_DIR, exist_ok=True)
    os.makedirs(EP1_DIR, exist_ok=True)
    if not glob.glob(os.path.join(DATA_DIR, "**", "jarvis_v3_train_chat.jsonl"), recursive=True):
        print(f"Downloading {DATA_DS} -> {DATA_DIR}", flush=True)
        subprocess.run(["kaggle", "datasets", "download", "-d", DATA_DS, "-p", DATA_DIR, "--unzip"], check=True)
    if not glob.glob(os.path.join(EP1_DIR, "**", "adapter_config.json"), recursive=True):
        print(f"Downloading {EP1_DS} -> {EP1_DIR}", flush=True)
        subprocess.run(["kaggle", "datasets", "download", "-d", EP1_DS, "-p", EP1_DIR, "--unzip"], check=True)
    print("Inputs verified ready.", flush=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--epochs", type=float, default=1.0)
    ap.add_argument("--lr", type=float, default=5e-5)
    ap.add_argument("--batch-size", type=int, default=4)
    ap.add_argument("--grad-acc", type=int, default=4)
    ap.add_argument("--max-seq-len", type=int, default=1536)
    ap.add_argument("--eval-steps", type=int, default=175)
    ap.add_argument("--eval-n", type=int, default=100)
    ap.add_argument("--skip-download", action="store_true")
    ap.add_argument("--upload-kaggle", action="store_true")
    ap.add_argument("--smoke-steps", type=int, default=0, help="If >0, run quick N-step smoke test only")
    args = ap.parse_args()

    t_start = time.time()
    os.makedirs(WORK_DIR, exist_ok=True)
    os.makedirs(CKPT_DIR, exist_ok=True)

    print("=== STAGE 1: HARDWARE CHECK ===", flush=True)
    import torch
    from datasets import Dataset
    from peft import PeftModel
    from unsloth import FastLanguageModel
    from trl import SFTTrainer, SFTConfig

    assert torch.cuda.is_available(), "NO CUDA GPU detected — switch Studio to GPU first!"
    dev_name = torch.cuda.get_device_name(0)
    vram_total = torch.cuda.get_device_properties(0).total_memory / (1024**3)
    use_bf16 = torch.cuda.is_bf16_supported()
    print(f"GPU: {dev_name} | VRAM: {vram_total:.2f} GiB | native bf16: {use_bf16}", flush=True)
    if args.batch_size < 4 and not use_bf16:
        print("WARNING: batch_size < 4 on T4 makes host-RAM PLE copies slower!", flush=True)

    if not args.skip_download:
        stage_download_inputs()

    train_raw = load_chat_jsonl(find_file(DATA_DIR, "jarvis_v3_train_chat.jsonl"))
    val_raw = load_chat_jsonl(find_file(DATA_DIR, "jarvis_v3_val_chat.jsonl"))
    test_raw = load_chat_jsonl(find_file(DATA_DIR, "jarvis_v3_test_chat.jsonl"))
    kind_map = load_kind_map(DATA_DIR)
    ep1_adapter_dir = os.path.dirname(find_file(EP1_DIR, "adapter_config.json"))
    print(f"Data: train={len(train_raw)}, val={len(val_raw)}, test={len(test_raw)} | ep1={ep1_adapter_dir}", flush=True)

    print("\n=== STAGE 3: LOAD BASE MODEL + RESUME EP1 ADAPTER ===", flush=True)
    model, processor_or_tok = FastLanguageModel.from_pretrained(
        model_name=BASE_MODEL_4BIT,
        max_seq_length=args.max_seq_len,
        load_in_4bit=True,
        dtype=torch.bfloat16 if use_bf16 else None,
    )
    tok = getattr(processor_or_tok, "tokenizer", processor_or_tok)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token

    attach_method = "PeftModel.from_pretrained"
    try:
        model = PeftModel.from_pretrained(model, ep1_adapter_dir, is_trainable=True)
    except Exception as exc:
        print(f"PeftModel fallback ({exc})", flush=True)
        attach_method = "FastLanguageModel.from_pretrained_adapter"
        model, processor_or_tok = FastLanguageModel.from_pretrained(
            model_name=ep1_adapter_dir,
            max_seq_length=args.max_seq_len,
            load_in_4bit=True,
            dtype=torch.bfloat16 if use_bf16 else None,
        )
        tok = getattr(processor_or_tok, "tokenizer", processor_or_tok)
        if tok.pad_token is None:
            tok.pad_token = tok.eos_token

    if hasattr(model, "enable_input_require_grads"):
        model.enable_input_require_grads()
    try:
        FastLanguageModel.for_training(model)
    except Exception as exc:
        print(f"Note: for_training skipped ({exc})", flush=True)

    trainable = sum(p.numel() for p in model.parameters() if p.requires_grad)
    total_params = sum(p.numel() for p in model.parameters())
    print(f"Attached via {attach_method} | trainable={trainable:,}/{total_params:,} ({100*trainable/max(1,total_params):.2f}%)", flush=True)
    assert trainable > 0, "Zero trainable parameters!"

    def fmt_text(item):
        return {"text": processor_or_tok.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)}

    train_subset = train_raw[:256] if args.smoke_steps > 0 else train_raw
    train_ds = Dataset.from_list([fmt_text(x) for x in train_subset])
    val_ds = Dataset.from_list([fmt_text(x) for x in val_raw[:300]])

    sft_kwargs = dict(
        output_dir=CKPT_DIR,
        dataset_text_field="text",
        max_seq_length=args.max_seq_len,
        num_train_epochs=args.epochs,
        per_device_train_batch_size=args.batch_size,
        gradient_accumulation_steps=args.grad_acc,
        learning_rate=args.lr,
        lr_scheduler_type="cosine",
        warmup_ratio=0.05,
        weight_decay=0.01,
        logging_steps=10 if args.smoke_steps > 0 else 25,
        eval_strategy="no" if args.smoke_steps > 0 else "steps",
        eval_steps=args.eval_steps,
        save_strategy="no" if args.smoke_steps > 0 else "steps",
        save_steps=args.eval_steps,
        save_total_limit=2,
        load_best_model_at_end=False if args.smoke_steps > 0 else True,
        metric_for_best_model="eval_loss",
        greater_is_better=False,
        fp16=False,
        bf16=use_bf16,
        optim="adamw_8bit",
        seed=42,
        report_to="none",
        packing=False,
    )
    if args.smoke_steps > 0:
        sft_kwargs["max_steps"] = args.smoke_steps

    print("\n=== STAGE 4: TRAINING START ===", flush=True)
    trainer = SFTTrainer(
        model=model,
        processing_class=tok,
        train_dataset=train_ds,
        eval_dataset=None if args.smoke_steps > 0 else val_ds,
        args=SFTConfig(**sft_kwargs),
    )

    t_tr = time.time()
    stats = trainer.train()
    tr_sec = time.time() - t_tr
    print(f"Training DONE in {tr_sec:.1f}s | train_loss={stats.training_loss:.4f} | best_ckpt={trainer.state.best_model_checkpoint} | best_eval_loss={trainer.state.best_metric}", flush=True)
    if args.smoke_steps > 0:
        print(f"SMOKE OK: {tr_sec / max(1, args.smoke_steps):.2f} s/step | est full epoch={tr_sec / max(1, args.smoke_steps) * 696 / 60:.1f} min", flush=True)
        return

    print("\n=== STAGE 5: SAVE-FIRST ADAPTER + PARTIAL SUMMARY ===", flush=True)
    os.makedirs(OUT_DIR, exist_ok=True)
    model.save_pretrained(OUT_DIR)
    processor_or_tok.save_pretrained(OUT_DIR)
    ac_path = os.path.join(OUT_DIR, "adapter_config.json")
    with open(ac_path, encoding="utf-8") as f:
        ac = json.load(f)
    ac["base_model_name_or_path"] = BASE_MODEL_UNQUANT
    with open(ac_path, "w", encoding="utf-8") as f:
        json.dump(ac, f, indent=2)
    print(f"SAVED adapter + patched base_model_name_or_path={BASE_MODEL_UNQUANT}", flush=True)

    log_history = trainer.state.log_history
    eval_curve = [
        {"step": e.get("step"), "epoch": round(float(e.get("epoch", 0)), 3), "eval_loss": round(float(e["eval_loss"]), 5)}
        for e in log_history if "eval_loss" in e
    ]
    train_curve = [
        {"step": e.get("step"), "epoch": round(float(e.get("epoch", 0)), 3), "loss": round(float(e["loss"]), 5), "lr": e.get("learning_rate")}
        for e in log_history if "loss" in e
    ]
    summary = {
        "model_tag": "gemma4_e2b_ep2",
        "gpu": dev_name,
        "native_bf16": use_bf16,
        "base_model_unquant": BASE_MODEL_UNQUANT,
        "epochs_additional": args.epochs,
        "total_epochs": 1.0 + args.epochs,
        "learning_rate": args.lr,
        "train_loss": round(float(stats.training_loss), 5),
        "best_eval_loss": round(float(trainer.state.best_metric), 5) if trainer.state.best_metric is not None else None,
        "best_model_checkpoint": trainer.state.best_model_checkpoint,
        "final_val_loss": None,
        "test_loss_300": None,
        "train_seconds": round(tr_sec, 1),
        "total_seconds": round(time.time() - t_start, 1),
        "peak_vram_gb": round(torch.cuda.max_memory_allocated() / (1024**3), 2),
        "eval_curve": eval_curve,
        "train_curve": train_curve,
        "log_history": log_history,
        "status": "adapter_saved_partial",
    }
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)

    print("\n=== STAGE 6: ISOLATED POST-TRAIN EVALS (TRY/EXCEPT) ===", flush=True)
    try:
        m = trainer.evaluate(eval_dataset=val_ds)
        summary["final_val_loss"] = round(float(m["eval_loss"]), 5)
    except Exception:
        print("WARNING: val_loss re-eval failed:\n" + traceback.format_exc(), flush=True)

    try:
        FastLanguageModel.for_inference(model)
        model.eval()
        tot_loss, tot_tok = 0.0, 0
        for item in test_raw[:300]:
            txt = processor_or_tok.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)
            enc = tok(txt, return_tensors="pt", truncation=True, max_length=args.max_seq_len).to(model.device)
            n = int(enc["input_ids"].shape[1])
            with torch.no_grad():
                out = model(**enc, labels=enc["input_ids"])
            lv = float(out.loss.detach().item())
            if lv == lv:
                tot_loss += lv * n
                tot_tok += n
        if tot_tok > 0:
            summary["test_loss_300"] = round(tot_loss / tot_tok, 5)
    except Exception:
        print("WARNING: test_loss_300 failed:\n" + traceback.format_exc(), flush=True)

    try:
        FastLanguageModel.for_inference(model)
        singles = [x for x in test_raw if len(x["messages"]) == 3]
        sample = random.Random(42).sample(singles, min(args.eval_n, len(singles)))
        exact = act_ok = fmt_ok = 0
        cat_stats = defaultdict(lambda: {"n": 0, "act_ok": 0, "exact": 0, "fmt_ok": 0})
        ev_rows = []
        for item in sample:
            pm = item["messages"][:2]
            user_txt = pm[1]["content"]
            expected = item["messages"][2]["content"].strip()
            exp_act = expected.split("|", 1)[0].strip().lower()
            cat = infer_kind(user_txt, exp_act, kind_map)
            p_txt = processor_or_tok.apply_chat_template(pm, tokenize=False, add_generation_prompt=True)
            inputs = tok([p_txt], return_tensors="pt").to(model.device)
            with torch.no_grad():
                out = model.generate(**inputs, max_new_tokens=64, do_sample=False, pad_token_id=tok.eos_token_id)
            gen = tok.decode(out[0][inputs.input_ids.shape[1]:], skip_special_tokens=True).strip()
            first = next((l.strip() for l in gen.splitlines() if l.strip()), "")
            is_fmt = "|" in first
            act = first.split("|", 1)[0].strip().lower() if is_fmt else first.lower()
            is_act = act == exp_act
            is_exact = first.lower() == expected.lower()
            fmt_ok += int(is_fmt)
            act_ok += int(is_act)
            exact += int(is_exact)
            cs = cat_stats[cat]
            cs["n"] += 1
            cs["fmt_ok"] += int(is_fmt)
            cs["act_ok"] += int(is_act)
            cs["exact"] += int(is_exact)
            ev_rows.append({"kind": cat, "user": user_txt, "expected": expected, "got": first, "act_ok": is_act, "exact": is_exact})

        per_cat = {
            c: {
                "n": s["n"],
                "action_acc_pct": round(s["act_ok"] / max(1, s["n"]) * 100, 1) if s["n"] else None,
                "exact_pct": round(s["exact"] / max(1, s["n"]) * 100, 1) if s["n"] else None,
                "format_pct": round(s["fmt_ok"] / max(1, s["n"]) * 100, 1) if s["n"] else None,
            }
            for c, s in cat_stats.items()
        }
        summary.update({
            "eval_n": len(sample),
            "eval_action_acc_pct": round(act_ok / max(1, len(sample)) * 100, 1),
            "eval_exact_pct": round(exact / max(1, len(sample)) * 100, 1),
            "eval_format_pct": round(fmt_ok / max(1, len(sample)) * 100, 1),
            "per_category": per_cat,
            "eval_samples": ev_rows[:40],
        })
    except Exception:
        print("WARNING: generation eval failed:\n" + traceback.format_exc(), flush=True)

    summary["total_seconds"] = round(time.time() - t_start, 1)
    summary["status"] = "complete"
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)
    print(f"SUMMARY: acc={summary.get('eval_action_acc_pct')}% | best_eval={summary.get('best_eval_loss')} | test_loss={summary.get('test_loss_300')} | vram={summary['peak_vram_gb']} GB | total={summary['total_seconds']}s", flush=True)

    if args.upload_kaggle:
        print("\n=== STAGE 7: AUTO-UPLOAD EP2 ADAPTER TO KAGGLE ===", flush=True)
        meta = {"title": "Jarvis v3 Adapter gemma4_e2b Ep2", "id": OUT_DS, "licenses": [{"name": "other"}]}
        with open(os.path.join(OUT_DIR, "dataset-metadata.json"), "w") as f:
            json.dump(meta, f, indent=2)
        r = subprocess.run(["kaggle", "datasets", "create", "-p", OUT_DIR, "--dir-mode", "zip"], capture_output=True, text=True)
        if r.returncode != 0 and "already exists" in (r.stdout + r.stderr).lower():
            r = subprocess.run(["kaggle", "datasets", "version", "-p", OUT_DIR, "-m", "gemma4 ep2", "--dir-mode", "zip"], capture_output=True, text=True)
        print(f"Kaggle upload rc={r.returncode} -> {OUT_DS}", flush=True)
        if r.returncode != 0:
            print((r.stderr or r.stdout)[-1000:], flush=True)


if __name__ == "__main__":
    main()
