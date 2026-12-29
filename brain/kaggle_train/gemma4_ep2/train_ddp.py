"""Bulletproof Kaggle Gemma 4 E2B Epoch 2 trainer (dual-mode: 2xT4 DDP or 1xT4).

Resumes cleanly from the verified Epoch 1 LoRA adapter (NEVER starts from scratch!).
Uses targeted v3_ep2 replay dataset (7,028 rows, max_seq_len=1152, fixes all 4 Realme 7 misses).

Safety guarantees:
  1. Checkpoints saved permanently to /kaggle/working/ckpt every 150 steps (save_total_limit=2).
  2. Best adapter + processor + patched adapter_config.json ("unsloth/gemma-4-E2B-it") +
     partial train_summary.json saved IMMEDIATELY after trainer.train() (BEFORE any eval!).
  3. Every post-train eval wrapped in independent try/except (eval bug can NEVER lose weights!).
  4. In 2xT4 DDP mode (USE_DDP=1), launches proven torchrun --nproc_per_node=2 pattern from B2 smoke test;
     if rank initialization fails, automatically falls back to proven 1xT4 so the overnight run never dies!
"""
import glob
import json
import os
import subprocess
import sys
import time

os.makedirs("/kaggle/temp", exist_ok=True)
os.environ.setdefault("HF_HOME", "/kaggle/temp/hf_home")
os.environ.setdefault("TMPDIR", "/kaggle/temp")
os.environ.setdefault("TOKENIZERS_PARALLELISM", "false")
os.environ.setdefault("NCCL_DEBUG", "WARN")

USE_DDP = os.environ.get("JARVIS_USE_DDP", "0") == "1"
LR = float(os.environ.get("JARVIS_LR", "4e-5"))
EPOCHS = float(os.environ.get("JARVIS_EPOCHS", "1.0"))
MAX_SEQ_LEN = 1152
BATCH_SIZE = 4
GRAD_ACC = 4
EVAL_STEPS = 150
EVAL_N = 100

BASE_MODEL_4BIT = "unsloth/gemma-4-E2B-it-unsloth-bnb-4bit"
BASE_MODEL_UNQUANT = "unsloth/gemma-4-E2B-it"
CKPT_DIR = "/kaggle/working/ckpt"
OUT_DIR = "/kaggle/working/lora_adapter"
SUMMARY_PATH = "/kaggle/working/train_summary.json"
WORKER_PATH = "/kaggle/temp/gemma4_ep2_worker.py"

WORKER_CODE = r'''
import glob, json, os, random, sys, time, traceback
from collections import defaultdict
from unsloth import FastLanguageModel
import torch
import torch.distributed as dist
from datasets import Dataset
from peft import PeftModel
from trl import SFTTrainer, SFTConfig

BASE_MODEL_4BIT = "unsloth/gemma-4-E2B-it-unsloth-bnb-4bit"
BASE_MODEL_UNQUANT = "unsloth/gemma-4-E2B-it"
CKPT_DIR = "/kaggle/working/ckpt"
OUT_DIR = "/kaggle/working/lora_adapter"
SUMMARY_PATH = "/kaggle/working/train_summary.json"

def find_file(name):
    matches = glob.glob(f"/kaggle/input/**/{name}", recursive=True)
    if not matches:
        raise FileNotFoundError(f"Could not find {name} under /kaggle/input")
    return matches[0]

def load_jsonl(path):
    with open(path, encoding="utf-8") as f:
        return [json.loads(l) for l in f if l.strip()]

def load_kind_map():
    matches = glob.glob("/kaggle/input/**/jarvis_v3_test.jsonl", recursive=True)
    km = {}
    if matches:
        for r in load_jsonl(matches[0]):
            u = (r.get("user") or "").strip()
            k = (r.get("kind") or "").strip().lower()
            if u and k:
                km[u] = k
    return km

def infer_kind(u, exp_act, km):
    k = km.get(u.strip())
    if k in ("direct", "indirect", "ignore", "ask", "chat"):
        return k
    if exp_act in ("ignore", "ask", "chat"):
        return exp_act
    return "direct"

def main():
    lr = float(sys.argv[1])
    epochs = float(sys.argv[2])
    max_seq = int(sys.argv[3])
    bs = int(sys.argv[4])
    grad_acc = int(sys.argv[5])
    eval_steps = int(sys.argv[6])
    eval_n = int(sys.argv[7])

    world_size = int(os.environ.get("WORLD_SIZE", "1"))
    local_rank = int(os.environ.get("LOCAL_RANK", "0"))
    rank = int(os.environ.get("RANK", "0"))
    is_ddp = world_size > 1
    is_main = (rank == 0)

    torch.cuda.set_device(local_rank)
    t_start = time.time()

    if is_main:
        print(f"=== GEMMA4 EP2 WORKER | world_size={world_size} | lr={lr} | epochs={epochs} | max_seq={max_seq} ===", flush=True)

    train_raw = load_jsonl(find_file("jarvis_v3_ep2_train_chat.jsonl"))
    val_raw = load_jsonl(find_file("jarvis_v3_val_chat.jsonl"))
    test_raw = load_jsonl(find_file("jarvis_v3_test_chat.jsonl"))
    kind_map = load_kind_map()
    ep1_dir = os.path.dirname(find_file("adapter_config.json"))
    if is_main:
        print(f"Data: train={len(train_raw)} | val={len(val_raw)} | test={len(test_raw)} | ep1={ep1_dir}", flush=True)

    load_kw = dict(model_name=BASE_MODEL_4BIT, max_seq_length=max_seq, load_in_4bit=True, dtype=None)
    if is_ddp:
        load_kw["device_map"] = {"": local_rank}
    model, proc_or_tok = FastLanguageModel.from_pretrained(**load_kw)
    tok = getattr(proc_or_tok, "tokenizer", proc_or_tok)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token

    attach_method = "PeftModel.from_pretrained"
    try:
        model = PeftModel.from_pretrained(model, ep1_dir, is_trainable=True)
    except Exception as exc:
        if is_main:
            print(f"PeftModel fallback ({exc})", flush=True)
        attach_method = "FastLanguageModel.from_pretrained_adapter"
        fb_kw = dict(model_name=ep1_dir, max_seq_length=max_seq, load_in_4bit=True, dtype=None)
        if is_ddp:
            fb_kw["device_map"] = {"": local_rank}
        model, proc_or_tok = FastLanguageModel.from_pretrained(**fb_kw)
        tok = getattr(proc_or_tok, "tokenizer", proc_or_tok)
        if tok.pad_token is None:
            tok.pad_token = tok.eos_token

    if hasattr(model, "enable_input_require_grads"):
        model.enable_input_require_grads()
    try:
        FastLanguageModel.for_training(model)
    except Exception as exc:
        if is_main:
            print(f"Note: for_training skipped ({exc})", flush=True)

    trainable = sum(p.numel() for p in model.parameters() if p.requires_grad)
    if trainable == 0:
        raise RuntimeError("Zero trainable parameters after attaching Epoch 1 adapter!")
    if is_main:
        print(f"Attached via {attach_method} | trainable={trainable:,}", flush=True)

    def fmt(item):
        return {"text": proc_or_tok.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)}

    train_ds = Dataset.from_list([fmt(x) for x in train_raw])
    val_ds = Dataset.from_list([fmt(x) for x in val_raw[:300]])

    os.makedirs(CKPT_DIR, exist_ok=True)
    # Keep effective batch size = 16 across both 1xT4 and 2xT4
    per_rank_accum = max(1, grad_acc // world_size) if is_ddp else grad_acc
    sft_args = SFTConfig(
        output_dir=CKPT_DIR,
        dataset_text_field="text",
        max_seq_length=max_seq,
        num_train_epochs=epochs,
        per_device_train_batch_size=bs,
        gradient_accumulation_steps=per_rank_accum,
        learning_rate=lr,
        lr_scheduler_type="cosine",
        warmup_ratio=0.05,
        weight_decay=0.01,
        logging_steps=25,
        eval_strategy="steps",
        eval_steps=eval_steps,
        save_strategy="steps",
        save_steps=eval_steps,
        save_total_limit=2,
        load_best_model_at_end=True,
        metric_for_best_model="eval_loss",
        greater_is_better=False,
        fp16=False,
        bf16=False,
        optim="adamw_8bit",
        seed=42,
        report_to="none",
        packing=False,
        ddp_find_unused_parameters=False if is_ddp else None,
    )
    trainer = SFTTrainer(
        model=model,
        processing_class=tok,
        train_dataset=train_ds,
        eval_dataset=val_ds,
        args=sft_args,
    )

    t_tr = time.time()
    stats = trainer.train()
    tr_sec = time.time() - t_tr

    if is_ddp and dist.is_initialized():
        dist.barrier()

    if not is_main:
        if is_ddp and dist.is_initialized():
            dist.destroy_process_group()
        return

    print(f"TRAINING DONE in {tr_sec:.1f}s | loss={stats.training_loss:.5f} | best_ckpt={trainer.state.best_model_checkpoint} | best_eval={trainer.state.best_metric}", flush=True)

    # SAVE-FIRST IMMEDIATELY BEFORE ANY POST-TRAIN EVAL!
    os.makedirs(OUT_DIR, exist_ok=True)
    model_to_save = trainer.model.module if hasattr(trainer.model, "module") else trainer.model
    model_to_save.save_pretrained(OUT_DIR)
    proc_or_tok.save_pretrained(OUT_DIR)
    ac_path = os.path.join(OUT_DIR, "adapter_config.json")
    with open(ac_path, encoding="utf-8") as f:
        ac = json.load(f)
    ac["base_model_name_or_path"] = BASE_MODEL_UNQUANT
    with open(ac_path, "w", encoding="utf-8") as f:
        json.dump(ac, f, indent=2)
    print(f"SAVED best LoRA adapter + patched base={BASE_MODEL_UNQUANT}", flush=True)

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
        "world_size": world_size,
        "mode": "2xT4_ddp_unsloth" if is_ddp else "1xT4_unsloth",
        "lr": lr,
        "epochs_additional": epochs,
        "total_epochs": 1.0 + epochs,
        "max_seq_len": max_seq,
        "train_rows": len(train_raw),
        "train_loss": round(float(stats.training_loss), 5),
        "best_eval_loss": round(float(trainer.state.best_metric), 5) if trainer.state.best_metric is not None else None,
        "best_model_checkpoint": trainer.state.best_model_checkpoint,
        "final_val_loss": None,
        "test_loss_300": None,
        "train_seconds": round(tr_sec, 1),
        "total_seconds": round(time.time() - t_start, 1),
        "peak_vram_gb": round(torch.cuda.max_memory_allocated(local_rank) / (1024**3), 2),
        "eval_curve": eval_curve,
        "train_curve": train_curve,
        "log_history": log_history,
        "status": "adapter_saved_partial",
    }
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)

    # ISOLATED POST-TRAIN EVALS (never lose weights!)
    try:
        m = trainer.evaluate(eval_dataset=val_ds)
        summary["final_val_loss"] = round(float(m["eval_loss"]), 5)
    except Exception:
        print("WARN val evaluate:\n" + traceback.format_exc(), flush=True)

    try:
        FastLanguageModel.for_inference(model_to_save)
        model_to_save.eval()
        tot_l, tot_n = 0.0, 0
        for item in test_raw[:300]:
            txt = proc_or_tok.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)
            enc = tok(txt, return_tensors="pt", truncation=True, max_length=max_seq).to(model_to_save.device)
            n = int(enc["input_ids"].shape[1])
            with torch.no_grad():
                out = model_to_save(**enc, labels=enc["input_ids"])
            lv = float(out.loss.detach().item())
            if lv == lv:
                tot_l += lv * n
                tot_n += n
        if tot_n > 0:
            summary["test_loss_300"] = round(tot_l / tot_n, 5)
    except Exception:
        print("WARN test_loss_300:\n" + traceback.format_exc(), flush=True)

    try:
        FastLanguageModel.for_inference(model_to_save)
        singles = [x for x in test_raw if len(x["messages"]) == 3]
        sample = random.Random(42).sample(singles, min(eval_n, len(singles)))
        exact = act_ok = fmt_ok = 0
        cat_stats = defaultdict(lambda: {"n": 0, "act_ok": 0, "exact": 0, "fmt_ok": 0})
        ev_rows = []
        for item in sample:
            pm = item["messages"][:2]
            u_txt = pm[1]["content"]
            exp = item["messages"][2]["content"].strip()
            exp_act = exp.split("|", 1)[0].strip().lower()
            cat = infer_kind(u_txt, exp_act, kind_map)
            p_txt = proc_or_tok.apply_chat_template(pm, tokenize=False, add_generation_prompt=True)
            inp = tok([p_txt], return_tensors="pt").to(model_to_save.device)
            with torch.no_grad():
                out = model_to_save.generate(**inp, max_new_tokens=64, do_sample=False, pad_token_id=tok.eos_token_id)
            gen = tok.decode(out[0][inp.input_ids.shape[1]:], skip_special_tokens=True).strip()
            first = next((l.strip() for l in gen.splitlines() if l.strip()), "")
            is_fmt = "|" in first
            act = first.split("|", 1)[0].strip().lower() if is_fmt else first.lower()
            is_act = act == exp_act
            is_exact = first.lower() == exp.lower()
            fmt_ok += int(is_fmt)
            act_ok += int(is_act)
            exact += int(is_exact)
            cs = cat_stats[cat]
            cs["n"] += 1
            cs["fmt_ok"] += int(is_fmt)
            cs["act_ok"] += int(is_act)
            cs["exact"] += int(is_exact)
            ev_rows.append({"kind": cat, "user": u_txt, "expected": exp, "got": first, "act_ok": is_act, "exact": is_exact})

        summary.update({
            "eval_n": len(sample),
            "eval_action_acc_pct": round(act_ok / max(1, len(sample)) * 100, 1),
            "eval_exact_pct": round(exact / max(1, len(sample)) * 100, 1),
            "eval_format_pct": round(fmt_ok / max(1, len(sample)) * 100, 1),
            "per_category": {
                c: {
                    "n": s["n"],
                    "action_acc_pct": round(s["act_ok"] / max(1, s["n"]) * 100, 1) if s["n"] else None,
                    "exact_pct": round(s["exact"] / max(1, s["n"]) * 100, 1) if s["n"] else None,
                    "format_pct": round(s["fmt_ok"] / max(1, s["n"]) * 100, 1) if s["n"] else None,
                }
                for c, s in cat_stats.items()
            },
            "eval_samples": ev_rows[:40],
        })
    except Exception:
        print("WARN gen eval:\n" + traceback.format_exc(), flush=True)

    summary["total_seconds"] = round(time.time() - t_start, 1)
    summary["status"] = "complete"
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)
    print(f"SUMMARY: mode={summary['mode']} | acc={summary.get('eval_action_acc_pct')}% | fmt={summary.get('eval_format_pct')}% | best_eval={summary.get('best_eval_loss')} | test_loss={summary.get('test_loss_300')} | total={summary['total_seconds']}s", flush=True)

    if is_ddp and dist.is_initialized():
        dist.destroy_process_group()

if __name__ == "__main__":
    main()
'''


def install_deps():
    print("=== INSTALLING UNSLOTH STACK ===", flush=True)
    t0 = time.time()
    r = subprocess.run([
        sys.executable, "-m", "pip", "install", "-q", "--no-cache-dir",
        "unsloth", "trl<0.20", "peft", "accelerate", "bitsandbytes", "datasets"
    ], capture_output=True, text=True)
    if r.returncode != 0:
        print("PIP STDERR:", r.stderr[-2500:], flush=True)
        raise SystemExit(r.returncode)
    print(f"Installed in {time.time()-t0:.1f}s", flush=True)


def main():
    install_deps()
    with open(WORKER_PATH, "w", encoding="utf-8") as f:
        f.write(WORKER_CODE)

    args = [str(LR), str(EPOCHS), str(MAX_SEQ_LEN), str(BATCH_SIZE), str(GRAD_ACC), str(EVAL_STEPS), str(EVAL_N)]
    if USE_DDP:
        print("=== LAUNCHING 2xT4 DDP UNSLOTH (torchrun --nproc_per_node=2) ===", flush=True)
        cmd = ["torchrun", "--nproc_per_node=2", WORKER_PATH] + args
        r = subprocess.run(cmd)
        if r.returncode != 0 and not os.path.exists(os.path.join(OUT_DIR, "adapter_model.safetensors")):
            print(f"DDP exited rc={r.returncode} with no saved adapter — AUTOMATICALLY FALLING BACK TO 1xT4!", flush=True)
            r = subprocess.run([sys.executable, WORKER_PATH] + args)
            raise SystemExit(r.returncode)
        raise SystemExit(r.returncode)
    else:
        print("=== LAUNCHING PROVEN 1xT4 UNSLOTH ===", flush=True)
        r = subprocess.run([sys.executable, WORKER_PATH] + args)
        raise SystemExit(r.returncode)


if __name__ == "__main__":
    main()
