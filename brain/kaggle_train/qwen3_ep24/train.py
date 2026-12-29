"""Kaggle T4 Unsloth LoRA trainer — Qwen3-1.7B Epochs 2-4 (resumed from Ep1, thinking disabled) for J.A.R.V.I.S v3."""
import glob
import json
import os
import random
import subprocess
import sys
import time
from collections import defaultdict

MODEL_TAG = "qwen3_1p7b_ep24"
LOAD_MODEL = "unsloth/Qwen3-1.7B-unsloth-bnb-4bit"
BASE_MODEL_UNQUANT = "Qwen/Qwen3-1.7B"
MAX_SEQ_LEN = 1536
EPOCHS = 2
TOTAL_EPOCHS_NOTE = 3
BATCH_SIZE = 4
GRAD_ACC = 4
LR = 1e-4
EVAL_N = 100

OUT_DIR = "/kaggle/working/lora_adapter"
SUMMARY_PATH = "/kaggle/working/train_summary.json"
os.makedirs("/kaggle/temp", exist_ok=True)
os.environ.setdefault("HF_HOME", "/kaggle/temp/hf_home")
os.environ.setdefault("TMPDIR", "/kaggle/temp")


def install_deps():
    print("=== INSTALLING UNSLOTH STACK ===", flush=True)
    t0 = time.time()
    r = subprocess.run([
        sys.executable, "-m", "pip", "install", "-q", "--no-cache-dir",
        "unsloth", "trl<0.20", "peft", "accelerate", "bitsandbytes", "datasets"
    ], capture_output=True, text=True)
    if r.returncode != 0:
        print("PIP STDERR:", r.stderr[-2000:], flush=True)
        raise SystemExit(r.returncode)
    print(f"Deps installed in {time.time()-t0:.1f}s", flush=True)


def find_file(name):
    matches = glob.glob(f"/kaggle/input/**/{name}", recursive=True)
    if not matches:
        raise FileNotFoundError(f"Could not find {name} under /kaggle/input")
    return matches[0]


def load_chat_jsonl(path):
    with open(path, encoding="utf-8") as f:
        return [json.loads(l) for l in f if l.strip()]


def load_kind_map():
    """Map user utterance -> kind (direct/indirect/ignore/ask/chat/multi_followup)."""
    matches = glob.glob("/kaggle/input/**/jarvis_v3_test.jsonl", recursive=True)
    kind_map = {}
    if matches:
        with open(matches[0], encoding="utf-8") as f:
            for l in f:
                if not l.strip():
                    continue
                row = json.loads(l)
                u = (row.get("user") or "").strip()
                k = (row.get("kind") or "").strip().lower()
                if u and k:
                    kind_map[u] = k
        print(f"Loaded kind_map with {len(kind_map)} entries from {matches[0]}", flush=True)
    else:
        print("WARNING: jarvis_v3_test.jsonl not found; using fallback category inference", flush=True)
    return kind_map


def infer_kind(user_text, exp_act, kind_map):
    k = kind_map.get(user_text.strip())
    if k in ("direct", "indirect", "ignore", "ask", "chat"):
        return k
    if exp_act == "ignore":
        return "ignore"
    if exp_act == "ask":
        return "ask"
    if exp_act == "chat":
        return "chat"
    return "direct"


def apply_template(tokenizer, messages, add_generation_prompt=False):
    try:
        return tokenizer.apply_chat_template(
            messages,
            tokenize=False,
            add_generation_prompt=add_generation_prompt,
            enable_thinking=False,
        )
    except TypeError:
        return tokenizer.apply_chat_template(
            messages,
            tokenize=False,
            add_generation_prompt=add_generation_prompt,
        )


def main():
    t_start = time.time()
    install_deps()

    import torch
    from datasets import Dataset
    from peft import PeftModel
    from unsloth import FastLanguageModel
    from trl import SFTTrainer, SFTConfig

    print(
        f"CUDA: {torch.cuda.is_available()} | "
        f"Device: {torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'none'}",
        flush=True,
    )

    train_raw = load_chat_jsonl(find_file("jarvis_v3_train_chat.jsonl"))
    val_raw = load_chat_jsonl(find_file("jarvis_v3_val_chat.jsonl"))
    test_raw = load_chat_jsonl(find_file("jarvis_v3_test_chat.jsonl"))
    kind_map = load_kind_map()
    print(f"Counts -> train_seq={len(train_raw)}, val_seq={len(val_raw)}, test_seq={len(test_raw)}", flush=True)

    adapter_cfg_path = find_file("adapter_config.json")
    ep1_adapter_dir = os.path.dirname(adapter_cfg_path)
    print(f"Found Epoch 1 LoRA adapter at: {ep1_adapter_dir}", flush=True)
    with open(adapter_cfg_path, encoding="utf-8") as f:
        ep1_ac = json.load(f)
    print(
        f"Ep1 adapter config -> r={ep1_ac.get('r')}, alpha={ep1_ac.get('lora_alpha')}, "
        f"base={ep1_ac.get('base_model_name_or_path')}",
        flush=True,
    )

    model, tokenizer = FastLanguageModel.from_pretrained(
        model_name=LOAD_MODEL,
        max_seq_length=MAX_SEQ_LEN,
        load_in_4bit=True,
        dtype=None,
    )

    # Attach & resume the Epoch 1 LoRA adapter with gradients enabled
    attach_method = "PeftModel.from_pretrained"
    try:
        model = PeftModel.from_pretrained(model, ep1_adapter_dir, is_trainable=True)
    except Exception as exc:
        print(
            f"PeftModel.from_pretrained failed ({exc}); falling back to FastLanguageModel.from_pretrained(ep1_adapter_dir)",
            flush=True,
        )
        attach_method = "FastLanguageModel.from_pretrained_adapter"
        model, tokenizer = FastLanguageModel.from_pretrained(
            model_name=ep1_adapter_dir,
            max_seq_length=MAX_SEQ_LEN,
            load_in_4bit=True,
            dtype=None,
        )

    # Ensure training mode & gradient checkpointing compatibility
    if hasattr(model, "enable_input_require_grads"):
        model.enable_input_require_grads()
    try:
        FastLanguageModel.for_training(model)
    except Exception as exc:
        print(f"Note: FastLanguageModel.for_training skipped ({exc})", flush=True)

    trainable = sum(p.numel() for p in model.parameters() if p.requires_grad)
    total_params = sum(p.numel() for p in model.parameters())
    print(
        f"Adapter attached via {attach_method} | trainable={trainable:,} / {total_params:,} "
        f"({100.0 * trainable / max(1, total_params):.2f}%)",
        flush=True,
    )
    if trainable == 0:
        raise RuntimeError("No trainable parameters found after attaching Epoch 1 LoRA adapter!")

    def fmt_text(item):
        return {"text": apply_template(tokenizer, item["messages"], add_generation_prompt=False)}

    train_ds = Dataset.from_list([fmt_text(x) for x in train_raw])
    val_ds = Dataset.from_list([fmt_text(x) for x in val_raw[:300]])
    test_loss_ds = Dataset.from_list([fmt_text(x) for x in test_raw[:300]])

    use_bf16 = torch.cuda.is_available() and torch.cuda.is_bf16_supported()
    trainer = SFTTrainer(
        model=model,
        tokenizer=tokenizer,
        train_dataset=train_ds,
        eval_dataset=val_ds,
        args=SFTConfig(
            output_dir="/kaggle/temp/ckpt",
            dataset_text_field="text",
            max_seq_length=MAX_SEQ_LEN,
            num_train_epochs=EPOCHS,
            per_device_train_batch_size=BATCH_SIZE,
            gradient_accumulation_steps=GRAD_ACC,
            learning_rate=LR,
            lr_scheduler_type="cosine",
            warmup_ratio=0.05,
            weight_decay=0.01,
            logging_steps=25,
            eval_strategy="steps",
            eval_steps=250,
            save_strategy="steps",
            save_steps=250,
            save_total_limit=2,
            load_best_model_at_end=True,
            metric_for_best_model="eval_loss",
            greater_is_better=False,
            fp16=not use_bf16,
            bf16=use_bf16,
            optim="adamw_8bit",
            seed=42,
            report_to="none",
            packing=False,
            group_by_length=True,
            dataloader_num_workers=2,
        ),
    )

    t_tr = time.time()
    stats = trainer.train()
    tr_sec = time.time() - t_tr
    print(
        f"Training done in {tr_sec:.1f}s | train_loss={stats.training_loss:.4f} | "
        f"best_ckpt={trainer.state.best_model_checkpoint} | best_eval_loss={trainer.state.best_metric}",
        flush=True,
    )

    # SAVE BEST LORA ADAPTER + TOKENIZER + PARTIAL SUMMARY IMMEDIATELY (BEFORE any post-train eval!)
    os.makedirs(OUT_DIR, exist_ok=True)
    model.save_pretrained(OUT_DIR)
    tokenizer.save_pretrained(OUT_DIR)

    ac_path = os.path.join(OUT_DIR, "adapter_config.json")
    with open(ac_path, encoding="utf-8") as f:
        ac = json.load(f)
    ac["base_model_name_or_path"] = BASE_MODEL_UNQUANT
    with open(ac_path, "w", encoding="utf-8") as f:
        json.dump(ac, f, indent=2)
    print(f"Patched adapter_config.json base_model_name_or_path={BASE_MODEL_UNQUANT}", flush=True)

    log_history = trainer.state.log_history
    eval_curve = [
        {"step": e.get("step"), "epoch": round(float(e.get("epoch", 0)), 3), "eval_loss": round(float(e["eval_loss"]), 4)}
        for e in log_history if "eval_loss" in e
    ]
    train_curve = [
        {"step": e.get("step"), "epoch": round(float(e.get("epoch", 0)), 3), "loss": round(float(e["loss"]), 4), "lr": e.get("learning_rate")}
        for e in log_history if "loss" in e
    ]
    peak_vram = torch.cuda.max_memory_allocated() / (1024**3) if torch.cuda.is_available() else 0.0
    partial_summary = {
        "model_tag": MODEL_TAG,
        "load_model": LOAD_MODEL,
        "base_model_unquant": BASE_MODEL_UNQUANT,
        "resumed_from_ep1_dir": ep1_adapter_dir,
        "attach_method": attach_method,
        "epochs_additional": EPOCHS,
        "total_epochs": TOTAL_EPOCHS_NOTE,
        "learning_rate": LR,
        "train_loss": round(float(stats.training_loss), 4),
        "best_eval_loss": round(float(trainer.state.best_metric), 4) if trainer.state.best_metric is not None else None,
        "best_model_checkpoint": trainer.state.best_model_checkpoint,
        "train_seconds": round(tr_sec, 1),
        "peak_vram_gb": round(peak_vram, 2),
        "train_curve": train_curve,
        "eval_curve": eval_curve,
        "log_history": log_history,
        "status": "adapter_saved_partial",
    }
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(partial_summary, f, indent=2, ensure_ascii=False)
    print(f"Saved partial train_summary.json and LoRA adapter to {OUT_DIR}", flush=True)

    # Safe post-train val loss (wrapped in try/except)
    best_val_metrics = {}
    try:
        best_val_metrics = trainer.evaluate(eval_dataset=val_ds)
        print(f"Best checkpoint val_loss={best_val_metrics.get('eval_loss')}", flush=True)
    except Exception as exc:
        print(f"WARNING: post-train val evaluate failed ({exc})", flush=True)

    # Safe tokenized PyTorch test loss loop (never calls trainer.evaluate on raw text!)
    test_loss_val = None
    try:
        model.eval()
        total_loss = 0.0
        total_tokens = 0
        for row in test_raw[:300]:
            txt = apply_template(tokenizer, row["messages"], add_generation_prompt=False)
            enc = tokenizer(
                txt,
                return_tensors="pt",
                truncation=True,
                max_length=MAX_SEQ_LEN,
            ).to(model.device)
            n_tok = int(enc["input_ids"].shape[1])
            if n_tok < 2:
                continue
            with torch.no_grad():
                out = model(**enc, labels=enc["input_ids"])
            loss_val = float(out.loss.detach().item())
            if loss_val == loss_val:  # skip NaN
                total_loss += loss_val * n_tok
                total_tokens += n_tok
        if total_tokens > 0:
            test_loss_val = total_loss / total_tokens
        print(f"Tokenized PyTorch test_loss_300={test_loss_val}", flush=True)
    except Exception as exc:
        print(f"WARNING: tokenized test_loss_300 loop failed ({exc})", flush=True)

    # Expanded frozen-test eval (EVAL_N = 100) with per-category breakdown (enable_thinking=False)
    FastLanguageModel.for_inference(model)
    singles = [x for x in test_raw if len(x["messages"]) == 3]
    sample = random.Random(42).sample(singles, min(EVAL_N, len(singles)))

    exact, act_match, fmt_ok = 0, 0, 0
    cat_stats = defaultdict(lambda: {"n": 0, "act_ok": 0, "exact": 0, "fmt_ok": 0})
    ev_rows = []
    for item in sample:
        prompt_msgs = item["messages"][:2]
        user_txt = prompt_msgs[1]["content"]
        expected = item["messages"][2]["content"].strip()
        exp_act = expected.split("|", 1)[0].strip().lower()
        cat = infer_kind(user_txt, exp_act, kind_map)

        p_txt = apply_template(tokenizer, prompt_msgs, add_generation_prompt=True)
        inputs = tokenizer([p_txt], return_tensors="pt").to(model.device)
        with torch.no_grad():
            out = model.generate(**inputs, max_new_tokens=64, do_sample=False, pad_token_id=tokenizer.eos_token_id)
        gen = tokenizer.decode(out[0][inputs.input_ids.shape[1]:], skip_special_tokens=True).strip()
        first = next((l.strip() for l in gen.splitlines() if l.strip()), "")
        has_pipe = "|" in first
        act = first.split("|", 1)[0].strip().lower() if has_pipe else first.lower()

        is_fmt = has_pipe
        is_act = act == exp_act
        is_exact = first.lower() == expected.lower()

        if is_fmt:
            fmt_ok += 1
        if is_act:
            act_match += 1
        if is_exact:
            exact += 1

        cs = cat_stats[cat]
        cs["n"] += 1
        if is_fmt:
            cs["fmt_ok"] += 1
        if is_act:
            cs["act_ok"] += 1
        if is_exact:
            cs["exact"] += 1

        ev_rows.append({
            "kind": cat,
            "user": user_txt,
            "expected": expected,
            "got": first,
            "act_ok": is_act,
            "exact": is_exact,
        })

    per_category = {}
    for cat in ("direct", "indirect", "ignore", "ask", "chat"):
        cs = cat_stats[cat]
        n = cs["n"]
        per_category[cat] = {
            "n": n,
            "action_acc_pct": round(cs["act_ok"] / max(1, n) * 100, 1) if n else None,
            "exact_pct": round(cs["exact"] / max(1, n) * 100, 1) if n else None,
            "format_pct": round(cs["fmt_ok"] / max(1, n) * 100, 1) if n else None,
        }

    for cat, cs in cat_stats.items():
        if cat not in per_category:
            n = cs["n"]
            per_category[cat] = {
                "n": n,
                "action_acc_pct": round(cs["act_ok"] / max(1, n) * 100, 1) if n else None,
                "exact_pct": round(cs["exact"] / max(1, n) * 100, 1) if n else None,
                "format_pct": round(cs["fmt_ok"] / max(1, n) * 100, 1) if n else None,
            }

    log_history = trainer.state.log_history
    eval_curve = [
        {"step": e.get("step"), "epoch": round(float(e.get("epoch", 0)), 3), "eval_loss": round(float(e["eval_loss"]), 4)}
        for e in log_history if "eval_loss" in e
    ]
    train_curve = [
        {"step": e.get("step"), "epoch": round(float(e.get("epoch", 0)), 3), "loss": round(float(e["loss"]), 4), "lr": e.get("learning_rate")}
        for e in log_history if "loss" in e
    ]

    peak_vram = torch.cuda.max_memory_allocated() / (1024**3) if torch.cuda.is_available() else 0.0
    summary = {
        "model_tag": MODEL_TAG,
        "load_model": LOAD_MODEL,
        "base_model_unquant": BASE_MODEL_UNQUANT,
        "resumed_from_ep1_dir": ep1_adapter_dir,
        "attach_method": attach_method,
        "epochs_additional": EPOCHS,
        "total_epochs": TOTAL_EPOCHS_NOTE,
        "learning_rate": LR,
        "train_loss": round(float(stats.training_loss), 4),
        "best_eval_loss": round(float(trainer.state.best_metric), 4) if trainer.state.best_metric is not None else None,
        "best_model_checkpoint": trainer.state.best_model_checkpoint,
        "final_val_loss": round(float(best_val_metrics["eval_loss"]), 4) if "eval_loss" in best_val_metrics else None,
        "test_loss_300": round(float(test_loss_val), 4) if test_loss_val is not None else None,
        "status": "complete",
        "train_seconds": round(tr_sec, 1),
        "total_seconds": round(time.time() - t_start, 1),
        "peak_vram_gb": round(peak_vram, 2),
        "eval_n": len(sample),
        "eval_action_acc_pct": round(act_match / max(1, len(sample)) * 100, 1),
        "eval_exact_pct": round(exact / max(1, len(sample)) * 100, 1),
        "eval_format_pct": round(fmt_ok / max(1, len(sample)) * 100, 1),
        "per_category": per_category,
        "train_curve": train_curve,
        "eval_curve": eval_curve,
        "log_history": log_history,
        "eval_samples": ev_rows[:40],
    }
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)
    print(
        f"SUMMARY: action_acc={summary['eval_action_acc_pct']}% | exact={summary['eval_exact_pct']}% | "
        f"format={summary['eval_format_pct']}% | best_eval_loss={summary['best_eval_loss']} | "
        f"test_loss={summary['test_loss_300']} | vram={summary['peak_vram_gb']} GB | total={summary['total_seconds']}s",
        flush=True,
    )
    print(f"PER_CATEGORY: {json.dumps(per_category)}", flush=True)


if __name__ == "__main__":
    main()
