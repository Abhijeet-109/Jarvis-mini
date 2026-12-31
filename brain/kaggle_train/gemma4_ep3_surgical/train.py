"""Kaggle 2xT4 DDP Unsloth LoRA trainer — Gemma 4 E2B Ep3 Surgical (Best-Val + Assistant-Masked).

Resumes cleanly from the verified Ep2 Masked LoRA adapter (73.0% PyTorch, 8/8 gate).
Upgrades:
  1. Surgical balanced zero-leak dataset (jarvis_v3_ep3_surgical_train_chat.jsonl): ask capped
     <= 5.5%, duplicates/conflicts removed, rare Direct + Indirect polarity + STT + Non-English.
  2. Gentle surgical LR (8e-6) + cosine decay to prevent forgetting & overfitting.
  3. Safe custom BestValCheckpointCallback: computes assistant-only val60 loss every 100 steps
     and ALWAYS preserves the lowest-val_loss adapter in /kaggle/working/best_lora_adapter
     (NEVER calls broken trainer.evaluate()!).
  4. Hard EarlySanityGuard on steps 1..25 (catches dead/NaN/exploded loss in <5 min!).
  5. Save-first + patched base_model_name_or_path='unsloth/gemma-4-E2B-it' + MAX_SEQ_LEN=1536.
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

LR = float(os.environ.get("JARVIS_LR", "8e-6"))
EPOCHS = float(os.environ.get("JARVIS_EPOCHS", "1.0"))
MAX_SEQ_LEN = 1536
BATCH_SIZE = 4
GRAD_ACC = 2  # 4 * 2 * 2 GPUs = 16 effective batch size
EVAL_STEPS = 100
EVAL_N = 100
WORKER_PATH = "/kaggle/temp/gemma4_ep3_surgical_worker.py"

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
BEST_DIR = "/kaggle/working/best_lora_adapter"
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
    full_txt = proc.apply_chat_template(messages, tokenize=False, add_generation_prompt=False)
    full_ids = tok(full_txt, truncation=True, max_length=max_seq, add_special_tokens=False)["input_ids"]
    labels = [-100] * len(full_ids)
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
    if sum(1 for x in labels if x != -100) == 0:
        return None
    return {"input_ids": full_ids, "attention_mask": [1] * len(full_ids), "labels": labels}

class MaskedPadCollator:
    def __init__(self, pad_token_id):
        self.pad_token_id = int(pad_token_id)

    def __call__(self, features):
        max_len = max(len(f["input_ids"]) for f in features)
        b_ids, b_mask, b_lbl = [], [], []
        for f in features:
            p = max_len - len(f["input_ids"])
            b_ids.append(f["input_ids"] + [self.pad_token_id] * p)
            b_mask.append(f["attention_mask"] + [0] * p)
            b_lbl.append(f["labels"] + [-100] * p)
        return {
            "input_ids": torch.tensor(b_ids, dtype=torch.long),
            "attention_mask": torch.tensor(b_mask, dtype=torch.long),
            "labels": torch.tensor(b_lbl, dtype=torch.long),
        }

def eval_masked_loss(model, rows, max_items=60):
    was_training = model.training
    model.eval()
    tot_l, tot_n = 0.0, 0
    for f in rows[:max_items]:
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
    if was_training:
        model.train()
    return (tot_l / tot_n) if tot_n > 0 else None

def save_adapter_clean(model_obj, proc, target_dir):
    os.makedirs(target_dir, exist_ok=True)
    m = model_obj.module if hasattr(model_obj, "module") else model_obj
    m.save_pretrained(target_dir)
    proc.save_pretrained(target_dir)
    ac_path = os.path.join(target_dir, "adapter_config.json")
    with open(ac_path, encoding="utf-8") as f:
        ac = json.load(f)
    ac["base_model_name_or_path"] = BASE_MODEL_UNQUANT
    with open(ac_path, "w", encoding="utf-8") as f:
        json.dump(ac, f, indent=2)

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
        print(f"=== GEMMA4 EP3 SURGICAL WORKER | world_size={world_size} | lr={lr} | epochs={epochs} | max_seq={max_seq} ===", flush=True)

    train_raw = load_jsonl(find_file("jarvis_v3_ep3_surgical_train_chat.jsonl"))
    val_raw = load_jsonl(find_file("jarvis_v3_val_chat.jsonl"))
    test_raw = load_jsonl(find_file("jarvis_v3_test_chat.jsonl"))
    kind_map = load_kind_map()
    ep2_dir = os.path.dirname(find_file("adapter_config.json"))
    if is_main:
        print(f"Data: train={len(train_raw)} | val={len(val_raw)} | test={len(test_raw)} | resume_ep2={ep2_dir}", flush=True)

    load_kw = dict(model_name=BASE_MODEL_4BIT, max_seq_length=max_seq, load_in_4bit=True, dtype=None)
    if is_ddp:
        load_kw["device_map"] = {"": local_rank}
    model, proc = FastLanguageModel.from_pretrained(**load_kw)
    tok = getattr(proc, "tokenizer", proc)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token

    model = PeftModel.from_pretrained(model, ep2_dir, is_trainable=True)
    b_norms = [float(p.detach().float().norm().item()) for n, p in model.named_parameters() if "lora_B" in n]
    trainable = sum(p.numel() for p in model.parameters() if p.requires_grad)
    if trainable == 0 or max(b_norms, default=0.0) == 0.0:
        raise RuntimeError(f"Ep2 adapter failed to load! trainable={trainable} max_lora_B={max(b_norms, default=0.0)}")
    if is_main:
        print(f"Ep2 Masked adapter loaded | trainable={trainable:,} | lora_B={len(b_norms)} mean={sum(b_norms)/len(b_norms):.4f} max={max(b_norms):.4f}", flush=True)

    if hasattr(model, "enable_input_require_grads"):
        model.enable_input_require_grads()

    t_tok = time.time()
    train_rows = [r for r in (tokenize_masked(proc, tok, x["messages"], max_seq) for x in train_raw) if r is not None]
    val_rows = [r for r in (tokenize_masked(proc, tok, x["messages"], max_seq) for x in val_raw[:300]) if r is not None]
    test_rows = [r for r in (tokenize_masked(proc, tok, x["messages"], max_seq) for x in test_raw[:300]) if r is not None]

    if is_main:
        if not train_rows:
            raise RuntimeError("ZERO tokenized train rows!")
        avg_sup = sum(sum(1 for t in r["labels"] if t != -100) for r in train_rows[:200]) / min(200, len(train_rows))
        avg_tot = sum(len(r["input_ids"]) for r in train_rows[:200]) / min(200, len(train_rows))
        print(f"Tokenized in {time.time()-t_tok:.1f}s | train={len(train_rows)} val={len(val_rows)} test={len(test_rows)} | avg_tot={avg_tot:.1f} avg_asst={avg_sup:.1f}", flush=True)
        sup0 = [t for t in train_rows[0]["labels"] if t != -100]
        print(f"Row 0 supervised decode: {tok.decode(sup0)!r}", flush=True)
        if avg_sup < 3 or avg_sup > 120:
            raise RuntimeError(f"MASKING SANITY FAIL: avg_asst={avg_sup:.1f}")

    # Baseline pre-train val60 loss (also seed BEST_DIR immediately for safety!)
    best_state = {"val_loss": float("inf"), "step": 0}
    pre_val_loss = None
    if is_main:
        pre_val_loss = eval_masked_loss(model, val_rows, max_items=60)
        best_state = {"val_loss": pre_val_loss if pre_val_loss is not None else float("inf"), "step": 0}
        save_adapter_clean(model, proc, BEST_DIR)
        print(f"PRE-TRAIN val60={pre_val_loss:.5f} (seeded BEST_DIR at step 0)", flush=True)

    train_ds = Dataset.from_list(train_rows)
    collator = MaskedPadCollator(tok.pad_token_id)
    val_curve = [{"step": 0, "val60_loss": round(pre_val_loss, 5) if pre_val_loss is not None else None}]

    class SurgicalGuardAndBestVal(TrainerCallback):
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
                raise RuntimeError(f"ABORT: dead/diluted loss={lv} at step {step}")
            if step <= 25 and gn is not None and float(gn) == 0.0:
                raise RuntimeError(f"ABORT: zero grad_norm at step {step}")

        def on_step_end(self, args, state, control, model=None, **kwargs):
            if is_main and model is not None and state.global_step > 0 and state.global_step % eval_steps == 0:
                try:
                    m_eval = model.module if hasattr(model, "module") else model
                    vl = eval_masked_loss(m_eval, val_rows, max_items=60)
                    if vl is not None:
                        val_curve.append({"step": state.global_step, "val60_loss": round(vl, 5)})
                        tag = ""
                        if vl < best_state["val_loss"]:
                            best_state["val_loss"] = vl
                            best_state["step"] = state.global_step
                            save_adapter_clean(model, proc, BEST_DIR)
                            tag = "  <-- NEW BEST SAVED!"
                        print(f"VAL60 STEP {state.global_step:4d}: {vl:.5f} (best={best_state['val_loss']:.5f} @ step {best_state['step']}){tag}", flush=True)
                except Exception:
                    print("WARN inline val60:\n" + traceback.format_exc(), flush=True)

    os.makedirs(CKPT_DIR, exist_ok=True)
    total_steps = math.ceil(len(train_rows) / (bs * grad_acc * world_size) * epochs)
    warmup_n = max(10, int(round(0.08 * total_steps)))
    if is_main:
        print(f"Math check: N={len(train_rows)} eff_bs={bs*grad_acc*world_size} total_steps~={total_steps} warmup={warmup_n} lr={lr}", flush=True)

    ta_sig = inspect.signature(TrainingArguments.__init__).parameters
    ta_kw = dict(
        output_dir=CKPT_DIR,
        num_train_epochs=epochs,
        per_device_train_batch_size=bs,
        per_device_eval_batch_size=1,
        gradient_accumulation_steps=grad_acc,
        learning_rate=lr,
        lr_scheduler_type="cosine",
        warmup_steps=warmup_n,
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
        eval_strategy="no",
    )
    if "warmup_steps" not in ta_sig and "warmup_ratio" in ta_sig:
        ta_kw.pop("warmup_steps", None)
        ta_kw["warmup_ratio"] = 0.08
    t_args = TrainingArguments(**ta_kw)

    trainer = Trainer(
        model=model,
        args=t_args,
        train_dataset=train_ds,
        data_collator=collator,
        callbacks=[SurgicalGuardAndBestVal()],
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
    # Save final epoch adapter AND check if final beats best!
    save_adapter_clean(trainer.model, proc, OUT_DIR)
    m_final = trainer.model.module if hasattr(trainer.model, "module") else trainer.model
    final_vl60 = None
    try:
        final_vl60 = eval_masked_loss(m_final, val_rows, max_items=60)
        if final_vl60 is not None:
            val_curve.append({"step": trainer.state.global_step, "val60_loss": round(final_vl60, 5)})
            if final_vl60 < best_state["val_loss"]:
                best_state["val_loss"] = final_vl60
                best_state["step"] = trainer.state.global_step
                save_adapter_clean(trainer.model, proc, BEST_DIR)
                print(f"FINAL STEP IS NEW BEST: val60={final_vl60:.5f}", flush=True)
    except Exception:
        print("WARN final val60:\n" + traceback.format_exc(), flush=True)

    summary = {
        "model_tag": "gemma4_e2b_ep3_surgical",
        "world_size": world_size,
        "mode": "2xT4_ddp_ep3_surgical_masked",
        "lr": lr,
        "epochs_additional": epochs,
        "max_seq_len": max_seq,
        "train_rows": len(train_rows),
        "pre_train_val60_loss": round(pre_val_loss, 5) if pre_val_loss is not None else None,
        "final_val60_loss": round(final_vl60, 5) if final_vl60 is not None else None,
        "best_val60_loss": round(best_state["val_loss"], 5) if math.isfinite(best_state["val_loss"]) else None,
        "best_val60_step": best_state["step"],
        "val_curve": val_curve,
        "train_loss": round(float(stats.training_loss), 5),
        "post_val300_loss": None,
        "post_test300_loss": None,
        "train_seconds": round(tr_sec, 1),
        "total_seconds": round(time.time() - t_start, 1),
        "peak_vram_gb": round(torch.cuda.max_memory_allocated(local_rank) / (1024**3), 2),
        "log_history": trainer.state.log_history,
        "status": "adapter_saved_partial",
    }
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)

    # Safe post-train evals on FINAL adapter (and also compare best if different!)
    try:
        vl = eval_masked_loss(m_final, val_rows, max_items=300)
        tl = eval_masked_loss(m_final, test_rows, max_items=300)
        summary["post_val300_loss"] = round(vl, 5) if vl is not None else None
        summary["post_test300_loss"] = round(tl, 5) if tl is not None else None
        print(f"FINAL MASKED LOSS -> val300={summary['post_val300_loss']} | test300={summary['post_test300_loss']}", flush=True)
    except Exception:
        print("WARN post masked loss:\n" + traceback.format_exc(), flush=True)

    try:
        FastLanguageModel.for_inference(m_final)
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
            inp = tok([p_txt], return_tensors="pt", add_special_tokens=False).to(m_final.device)
            with torch.no_grad():
                out = m_final.generate(**inp, max_new_tokens=64, do_sample=False, pad_token_id=tok.eos_token_id)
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
            "eval_samples": ev_rows[:50],
        })
    except Exception:
        print("WARN gen eval:\n" + traceback.format_exc(), flush=True)

    summary["total_seconds"] = round(time.time() - t_start, 1)
    summary["status"] = "complete"
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)
    print(f"SUMMARY: acc={summary.get('eval_action_acc_pct')}% | fmt={summary.get('eval_format_pct')}% | best_val60={summary.get('best_val60_loss')}@{summary.get('best_val60_step')} | val300={summary.get('post_val300_loss')} | test300={summary.get('post_test300_loss')} | total={summary['total_seconds']}s", flush=True)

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
    print("=== LAUNCHING 2xT4 DDP EP3 SURGICAL ===", flush=True)
    r = subprocess.run(["torchrun", "--nproc_per_node=2", WORKER_PATH] + args)
    raise SystemExit(r.returncode)

if __name__ == "__main__":
    main()
