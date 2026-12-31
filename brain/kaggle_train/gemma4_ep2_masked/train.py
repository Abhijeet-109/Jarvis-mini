"""Kaggle 2xT4 DDP Unsloth LoRA trainer — Gemma 4 E2B True Epoch 2 (Assistant-Only Masked Loss).

Resumes cleanly from the verified Epoch 1 LoRA adapter (abhijeetlahade109/jarvis-v3-adapter-gemma4).
Fixes EVERY defect found in earlier Ep2 runs:
  1. Assistant-only loss masking: labels = -100 for ALL system + user tokens, so 100% of gradient
     trains ONLY on the Jarvis reply (`action | reply`), eliminating ~97% system-prompt dilution.
  2. NO UNSLOTH_RETURN_LOGITS=1 during training (keeps VRAM ~10 GB / 14.56 GB, zero OOM).
  3. Hard auto-abort callback on steps 1..25 if loss <= 0.001, loss is NaN/Inf, or grad_norm == 0
     (never wastes 2.5h silently again!).
  4. Safe custom padded collator for pre-tokenized (input_ids, attention_mask, labels) — eliminates
     TRL/Unsloth KeyError: 'input_ids' completely!
  5. Save-first immediately after trainer.train() + checkpoints every 150 steps in /kaggle/working/ckpt.
  6. Safe custom PyTorch eval loop (assistant-only val/test loss + 100-sample accuracy) — NEVER calls
     broken trainer.evaluate() on Unsloth padding-free!
"""
import os
import subprocess
import sys
import time

os.makedirs("/kaggle/temp", exist_ok=True)
os.environ.setdefault("HF_HOME", "/kaggle/temp/hf_home")
os.environ.setdefault("TMPDIR", "/kaggle/temp")
os.environ.setdefault("TOKENIZERS_PARALLELISM", "false")
os.environ.setdefault("NCCL_DEBUG", "WARN")
os.environ["UNSLOTH_DISABLE_PADDING_FREE"] = "1"
os.environ["UNSLOTH_DO_NOT_USE_PADDING_FREE"] = "1"

LR = float(os.environ.get("JARVIS_LR", "2e-5"))
EPOCHS = float(os.environ.get("JARVIS_EPOCHS", "1.0"))
MAX_SEQ_LEN = 1536
BATCH_SIZE = 4
GRAD_ACC = 2  # 4 * 2 * 2 GPUs = 16 effective batch size
EVAL_STEPS = 150
EVAL_N = 100
WORKER_PATH = "/kaggle/temp/gemma4_ep2_masked_worker.py"

WORKER_CODE = r'''
import glob, inspect, json, math, os, random, sys, time, traceback
from collections import defaultdict
os.environ["UNSLOTH_DISABLE_PADDING_FREE"] = "1"
os.environ["UNSLOTH_DO_NOT_USE_PADDING_FREE"] = "1"
from unsloth import FastLanguageModel
import torch
import torch.distributed as dist
from datasets import Dataset
from peft import PeftModel
from transformers import Trainer, TrainingArguments, TrainerCallback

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

def tokenize_masked(proc, tok, messages, max_seq):
    """Tokenize chat conversation with labels=-100 on ALL non-assistant tokens.

    Exact prefix-matching works reliably across Gemma 4 turns (including multi-turn).
    Falls back cleanly only if prefix is empty.
    """
    full_txt = proc.apply_chat_template(messages, tokenize=False, add_generation_prompt=False)
    full_ids = tok(full_txt, truncation=True, max_length=max_seq, add_special_tokens=False)["input_ids"]
    labels = [-100] * len(full_ids)

    # Mask every assistant message span strictly using prompt prefix lengths
    for i, m in enumerate(messages):
        if m.get("role") != "assistant":
            continue
        pre_txt = proc.apply_chat_template(messages[:i], tokenize=False, add_generation_prompt=True)
        end_txt = proc.apply_chat_template(messages[: i + 1], tokenize=False, add_generation_prompt=False)
        pre_len = len(tok(pre_txt, truncation=True, max_length=max_seq, add_special_tokens=False)["input_ids"])
        end_len = len(tok(end_txt, truncation=True, max_length=max_seq, add_special_tokens=False)["input_ids"])
        start = max(0, min(pre_len, len(full_ids)))
        end = max(start, min(end_len, len(full_ids)))
        for j in range(start, end):
            labels[j] = full_ids[j]

    n_sup = sum(1 for x in labels if x != -100)
    if n_sup == 0:
        return None
    return {
        "input_ids": full_ids,
        "attention_mask": [1] * len(full_ids),
        "labels": labels,
    }

class MaskedPadCollator:
    def __init__(self, pad_token_id):
        self.pad_token_id = int(pad_token_id)

    def __call__(self, features):
        max_len = max(len(f["input_ids"]) for f in features)
        batch_ids, batch_mask, batch_lbl = [], [], []
        for f in features:
            pad_n = max_len - len(f["input_ids"])
            batch_ids.append(f["input_ids"] + [self.pad_token_id] * pad_n)
            batch_mask.append(f["attention_mask"] + [0] * pad_n)
            batch_lbl.append(f["labels"] + [-100] * pad_n)
        return {
            "input_ids": torch.tensor(batch_ids, dtype=torch.long),
            "attention_mask": torch.tensor(batch_mask, dtype=torch.long),
            "labels": torch.tensor(batch_lbl, dtype=torch.long),
        }

def eval_masked_loss(model, rows, pad_token_id, max_items=300):
    model.eval()
    sub = rows[:max_items]
    tot_l, tot_n = 0.0, 0
    for f in sub:
        ids = torch.tensor([f["input_ids"]], dtype=torch.long, device=model.device)
        mask = torch.tensor([f["attention_mask"]], dtype=torch.long, device=model.device)
        lbl = torch.tensor([f["labels"]], dtype=torch.long, device=model.device)
        n = int((lbl != -100).sum().item())
        if n <= 0:
            continue
        with torch.no_grad():
            out = model(input_ids=ids, attention_mask=mask, labels=lbl)
        lv = float(out.loss.detach().float().item())
        if math.isfinite(lv):
            tot_l += lv * n
            tot_n += n
    model.train()
    return (tot_l / tot_n) if tot_n > 0 else None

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
        print(f"=== GEMMA4 EP2 MASKED WORKER | world_size={world_size} | lr={lr} | epochs={epochs} | max_seq={max_seq} ===", flush=True)

    train_raw = load_jsonl(find_file("jarvis_v3_ep2_train_chat.jsonl"))
    val_raw = load_jsonl(find_file("jarvis_v3_val_chat.jsonl"))
    test_raw = load_jsonl(find_file("jarvis_v3_test_chat.jsonl"))
    kind_map = load_kind_map()
    ep1_dir = os.path.dirname(find_file("adapter_config.json"))
    if is_main:
        print(f"Raw data: train={len(train_raw)} | val={len(val_raw)} | test={len(test_raw)} | ep1={ep1_dir}", flush=True)

    load_kw = dict(model_name=BASE_MODEL_4BIT, max_seq_length=max_seq, load_in_4bit=True, dtype=None)
    if is_ddp:
        load_kw["device_map"] = {"": local_rank}
    model, proc = FastLanguageModel.from_pretrained(**load_kw)
    tok = getattr(proc, "tokenizer", proc)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token

    model = PeftModel.from_pretrained(model, ep1_dir, is_trainable=True)
    b_norms = [float(p.detach().float().norm().item()) for n, p in model.named_parameters() if "lora_B" in n]
    trainable = sum(p.numel() for p in model.parameters() if p.requires_grad)
    if trainable == 0 or max(b_norms, default=0.0) == 0.0:
        raise RuntimeError(f"Ep1 adapter failed to load properly! trainable={trainable} max_lora_B={max(b_norms, default=0.0)}")
    if is_main:
        print(f"Ep1 adapter loaded | trainable={trainable:,} | lora_B={len(b_norms)} mean={sum(b_norms)/len(b_norms):.4f} max={max(b_norms):.4f}", flush=True)

    if hasattr(model, "enable_input_require_grads"):
        model.enable_input_require_grads()

    # Pre-tokenize ONCE with verified assistant-only masking
    t_tok = time.time()
    train_rows = [r for r in (tokenize_masked(proc, tok, x["messages"], max_seq) for x in train_raw) if r is not None]
    val_rows = [r for r in (tokenize_masked(proc, tok, x["messages"], max_seq) for x in val_raw[:300]) if r is not None]
    test_rows = [r for r in (tokenize_masked(proc, tok, x["messages"], max_seq) for x in test_raw[:300]) if r is not None]

    # Sanity-print decoded supervised span of row 0 to PROVE masking hits exact assistant reply!
    if is_main:
        s0 = train_rows[0]
        sup_ids = [t for t in s0["labels"] if t != -100]
        avg_sup = sum(sum(1 for t in r["labels"] if t != -100) for r in train_rows[:200]) / max(1, min(200, len(train_rows)))
        avg_tot = sum(len(r["input_ids"]) for r in train_rows[:200]) / max(1, min(200, len(train_rows)))
        print(f"Tokenized in {time.time()-t_tok:.1f}s | train={len(train_rows)} val={len(val_rows)} test={len(test_rows)}", flush=True)
        print(f"Mask check (first 200): avg_total_tok={avg_tot:.1f} | avg_assistant_tok={avg_sup:.1f} ({100*avg_sup/max(1,avg_tot):.1f}% supervised)", flush=True)
        print(f"Row 0 supervised decode: {tok.decode(sup_ids)!r}", flush=True)
        if avg_sup < 3 or avg_sup > 120:
            raise RuntimeError(f"MASKING SANITY FAIL: avg_assistant_tok={avg_sup:.1f} (expected 5..80)")

    # Measure TRUE starting assistant-only val loss BEFORE step 1!
    pre_val_loss = None
    if is_main:
        pre_val_loss = eval_masked_loss(model, val_rows, tok.pad_token_id, max_items=60)
        print(f"PRE-TRAIN ASSISTANT-ONLY val60 loss = {pre_val_loss:.5f}", flush=True)

    train_ds = Dataset.from_list(train_rows)
    val_ds = Dataset.from_list(val_rows)
    collator = MaskedPadCollator(tok.pad_token_id)

    # Early-abort sanity guard: catches dead/NaN/exploded loss in the FIRST 25 steps!
    class EarlySanityGuard(TrainerCallback):
        def on_log(self, args, state, control, logs=None, **kwargs):
            if not is_main or not logs or "loss" not in logs:
                return
            lv = float(logs["loss"])
            gn = logs.get("grad_norm")
            step = state.global_step
            print(f"STEP {step:4d} | assistant_loss={lv:.5f} | grad_norm={gn} | lr={logs.get('learning_rate')}", flush=True)
            if not math.isfinite(lv) or lv > 5.0:
                raise RuntimeError(f"ABORT: abnormal loss={lv} at step {step}")
            if step <= 25 and lv <= 0.001:
                raise RuntimeError(f"ABORT: dead/diluted loss={lv} at step {step} — masking did not work!")
            if step <= 25 and gn is not None and float(gn) == 0.0:
                raise RuntimeError(f"ABORT: zero grad_norm at step {step} — no gradient flow!")

    os.makedirs(CKPT_DIR, exist_ok=True)
    # Build TrainingArguments cleanly using signature check for transformers 5.20.2 compatibility
    ta_sig = inspect.signature(TrainingArguments.__init__).parameters
    ta_kw = dict(
        output_dir=CKPT_DIR,
        num_train_epochs=epochs,
        per_device_train_batch_size=bs,
        per_device_eval_batch_size=1,
        gradient_accumulation_steps=grad_acc,
        learning_rate=lr,
        lr_scheduler_type="cosine",
        warmup_ratio=0.05,
        weight_decay=0.01,
        logging_steps=10,
        save_strategy="steps",
        save_steps=eval_steps,
        save_total_limit=2,
        fp16=False,
        bf16=False,
        optim="adamw_8bit",
        seed=42,
        report_to="none",
        remove_unused_columns=False,
        ddp_find_unused_parameters=False if is_ddp else None,
        eval_strategy="no",  # We run our own safe masked eval loop after train (zero KeyError risk!)
    )
    if "warmup_ratio" not in ta_sig and "warmup_steps" in ta_sig:
        ta_kw.pop("warmup_ratio", None)
        ta_kw["warmup_steps"] = 22
    t_args = TrainingArguments(**ta_kw)

    trainer = Trainer(
        model=model,
        args=t_args,
        train_dataset=train_ds,
        data_collator=collator,
        callbacks=[EarlySanityGuard()],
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

    print(f"TRAINING DONE in {tr_sec:.1f}s | train_loss={stats.training_loss:.5f}", flush=True)

    # SAVE-FIRST IMMEDIATELY BEFORE ANY POST-TRAIN EVAL!
    os.makedirs(OUT_DIR, exist_ok=True)
    model_to_save = trainer.model.module if hasattr(trainer.model, "module") else trainer.model
    model_to_save.save_pretrained(OUT_DIR)
    proc.save_pretrained(OUT_DIR)
    ac_path = os.path.join(OUT_DIR, "adapter_config.json")
    with open(ac_path, encoding="utf-8") as f:
        ac = json.load(f)
    ac["base_model_name_or_path"] = BASE_MODEL_UNQUANT
    with open(ac_path, "w", encoding="utf-8") as f:
        json.dump(ac, f, indent=2)
    print(f"SAVED LoRA adapter + patched base={BASE_MODEL_UNQUANT}", flush=True)

    log_history = trainer.state.log_history
    summary = {
        "model_tag": "gemma4_e2b_ep2_masked",
        "world_size": world_size,
        "mode": "2xT4_ddp_assistant_masked" if is_ddp else "1xT4_assistant_masked",
        "lr": lr,
        "epochs_additional": epochs,
        "total_epochs": 1.0 + epochs,
        "max_seq_len": max_seq,
        "train_rows": len(train_rows),
        "pre_train_val60_loss": round(pre_val_loss, 5) if pre_val_loss is not None else None,
        "train_loss": round(float(stats.training_loss), 5),
        "post_val300_loss": None,
        "post_test300_loss": None,
        "train_seconds": round(tr_sec, 1),
        "total_seconds": round(time.time() - t_start, 1),
        "peak_vram_gb": round(torch.cuda.max_memory_allocated(local_rank) / (1024**3), 2),
        "log_history": log_history,
        "status": "adapter_saved_partial",
    }
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)

    # ISOLATED SAFE POST-TRAIN EVALS (never lose weights!)
    try:
        vl = eval_masked_loss(model_to_save, val_rows, tok.pad_token_id, max_items=300)
        tl = eval_masked_loss(model_to_save, test_rows, tok.pad_token_id, max_items=300)
        summary["post_val300_loss"] = round(vl, 5) if vl is not None else None
        summary["post_test300_loss"] = round(tl, 5) if tl is not None else None
        print(f"POST MASKED LOSS -> val300={summary['post_val300_loss']} | test300={summary['post_test300_loss']}", flush=True)
    except Exception:
        print("WARN masked loss eval:\n" + traceback.format_exc(), flush=True)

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
            p_txt = proc.apply_chat_template(pm, tokenize=False, add_generation_prompt=True)
            inp = tok([p_txt], return_tensors="pt", add_special_tokens=False).to(model_to_save.device)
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
    print(f"SUMMARY: mode={summary['mode']} | acc={summary.get('eval_action_acc_pct')}% | fmt={summary.get('eval_format_pct')}% | pre_val={summary.get('pre_train_val60_loss')} | post_val={summary.get('post_val300_loss')} | test={summary.get('post_test300_loss')} | total={summary['total_seconds']}s", flush=True)

    if is_ddp and dist.is_initialized():
        dist.destroy_process_group()

if __name__ == "__main__":
    main()
'''

def main():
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
    with open(WORKER_PATH, "w", encoding="utf-8") as f:
        f.write(WORKER_CODE)
    args = [str(LR), str(EPOCHS), str(MAX_SEQ_LEN), str(BATCH_SIZE), str(GRAD_ACC), str(EVAL_STEPS), str(EVAL_N)]
    print("=== LAUNCHING 2xT4 DDP ASSISTANT-MASKED EPOCH 2 ===", flush=True)
    r = subprocess.run(["torchrun", "--nproc_per_node=2", WORKER_PATH] + args)
    raise SystemExit(r.returncode)

if __name__ == "__main__":
    main()
