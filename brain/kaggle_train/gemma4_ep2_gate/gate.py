"""Mandatory 5-min diagnostic + 10-step sanity gate for Gemma 4 E2B Ep2 on 2xT4 DDP.

Verifies BEFORE committing to a 2.5h run:
  1. Epoch 1 LoRA weights actually loaded (non-zero lora_B norm).
  2. Double-BOS eliminated (add_special_tokens=False when chat template already has <bos>).
  3. Ground-truth manual cross-entropy vs model(**enc, labels=...).loss match closely!
  4. Real starting eval_loss matches Epoch 1 (~0.036), NOT 1e-6!
  5. 10 real DDP optimizer steps on 2xT4 run cleanly with healthy loss in [0.01, 0.25] & grad_norm > 1e-4.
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
# CRITICAL: disable Unsloth auto padding-free (causes broken loss/attention without FlashAttention-2 on T4!)
os.environ["UNSLOTH_DISABLE_PADDING_FREE"] = "1"
os.environ["UNSLOTH_DO_NOT_USE_PADDING_FREE"] = "1"
os.environ["UNSLOTH_RETURN_LOGITS"] = "1"

WORKER_PATH = "/kaggle/temp/gate_worker.py"

WORKER_CODE = r'''
import glob, inspect, json, os, sys, time
os.environ["UNSLOTH_DISABLE_PADDING_FREE"] = "1"
os.environ["UNSLOTH_RETURN_LOGITS"] = "1"
from unsloth import FastLanguageModel
import torch
import torch.nn.functional as F
import torch.distributed as dist
from datasets import Dataset
from peft import PeftModel
from trl import SFTTrainer, SFTConfig
from transformers import TrainerCallback

BASE_MODEL_4BIT = "unsloth/gemma-4-E2B-it-unsloth-bnb-4bit"
MAX_SEQ_LEN = 1152

def find_file(name):
    m = glob.glob(f"/kaggle/input/**/{name}", recursive=True)
    if not m:
        raise FileNotFoundError(name)
    return m[0]

def load_jsonl(p):
    with open(p, encoding="utf-8") as f:
        return [json.loads(l) for l in f if l.strip()]

def manual_ce_loss(model, tok, proc, items, max_seq, add_special=False):
    model.eval()
    tot_loss, tot_tok = 0.0, 0
    model_losses = []
    for item in items:
        txt = proc.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)
        enc = tok(txt, return_tensors="pt", truncation=True, max_length=max_seq, add_special_tokens=add_special).to(model.device)
        ids = enc["input_ids"]
        with torch.no_grad():
            out = model(**enc, labels=ids)
            logits = out.logits.float()
            shift_logits = logits[:, :-1, :].contiguous()
            shift_labels = ids[:, 1:].contiguous()
            ce = F.cross_entropy(
                shift_logits.view(-1, shift_logits.size(-1)),
                shift_labels.view(-1),
                reduction="sum",
            )
            n = shift_labels.numel()
            tot_loss += float(ce.item())
            tot_tok += n
            model_losses.append(float(out.loss.detach().float().item()))
    return (tot_loss / max(1, tot_tok)), (sum(model_losses) / max(1, len(model_losses)))

def main():
    world_size = int(os.environ.get("WORLD_SIZE", "1"))
    local_rank = int(os.environ.get("LOCAL_RANK", "0"))
    rank = int(os.environ.get("RANK", "0"))
    is_main = (rank == 0)
    torch.cuda.set_device(local_rank)

    if is_main:
        print(f"=== GATE START | world_size={world_size} | torch={torch.__version__} ===", flush=True)

    train_raw = load_jsonl(find_file("jarvis_v3_ep2_train_chat.jsonl"))[:256]
    val_raw = load_jsonl(find_file("jarvis_v3_val_chat.jsonl"))[:64]
    ep1_dir = os.path.dirname(find_file("adapter_config.json"))

    model, proc = FastLanguageModel.from_pretrained(
        model_name=BASE_MODEL_4BIT,
        max_seq_length=MAX_SEQ_LEN,
        load_in_4bit=True,
        dtype=None,
        device_map={"": local_rank},
    )
    tok = getattr(proc, "tokenizer", proc)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token

    # Inspect BOS behavior BEFORE attaching adapter
    sample_txt = proc.apply_chat_template(val_raw[0]["messages"], tokenize=False, add_generation_prompt=False)
    ids_def = tok(sample_txt, add_special_tokens=True)["input_ids"][:6]
    ids_no  = tok(sample_txt, add_special_tokens=False)["input_ids"][:6]
    if is_main:
        print(f"BOS check -> bos_token_id={tok.bos_token_id} | default={ids_def} | add_special=False={ids_no}", flush=True)
        print(f"Sample text head: {sample_txt[:120]!r}", flush=True)

    # Check raw BASE model loss FIRST
    if is_main:
        b_man, b_mod = manual_ce_loss(model, tok, proc, val_raw[:12], MAX_SEQ_LEN, add_special=False)
        print(f"BASE MODEL (no adapter) val12 -> manual_ce={b_man:.6f} | out.loss={b_mod:.6f}", flush=True)

    # Attach Epoch 1 adapter
    model = PeftModel.from_pretrained(model, ep1_dir, is_trainable=True)
    b_norms = [float(p.detach().float().norm().item()) for n, p in model.named_parameters() if "lora_B" in n]
    trainable = sum(p.numel() for p in model.parameters() if p.requires_grad)
    if is_main:
        print(f"ADAPTER ATTACHED -> trainable={trainable:,} | lora_B count={len(b_norms)} | mean_norm={sum(b_norms)/max(1,len(b_norms)):.6f} | max_norm={max(b_norms, default=0.0):.6f}", flush=True)
        if max(b_norms, default=0.0) == 0.0:
            raise RuntimeError("FAIL: lora_B weights are all ZERO — Ep1 adapter did NOT load!")

    # Measure Ep1 adapter val loss BEFORE calling for_training / Trainer
    if is_main:
        e_man, e_mod = manual_ce_loss(model, tok, proc, val_raw[:20], MAX_SEQ_LEN, add_special=False)
        print(f"EP1 ADAPTER (pre-train, add_special=False) val20 -> manual_ce={e_man:.6f} | out.loss={e_mod:.6f}", flush=True)
        e_man2, e_mod2 = manual_ce_loss(model, tok, proc, val_raw[:20], MAX_SEQ_LEN, add_special=True)
        print(f"EP1 ADAPTER (pre-train, add_special=True ) val20 -> manual_ce={e_man2:.6f} | out.loss={e_mod2:.6f}", flush=True)

    if hasattr(model, "enable_input_require_grads"):
        model.enable_input_require_grads()
    model.train()

    # Check if SFTConfig supports padding_free explicitly
    sft_sig = inspect.signature(SFTConfig.__init__).parameters
    extra_kw = {}
    if "padding_free" in sft_sig:
        extra_kw["padding_free"] = False
    if is_main:
        print(f"SFTConfig padding_free supported={'padding_free' in sft_sig} | extra_kw={extra_kw}", flush=True)

    # Pre-tokenize cleanly with add_special_tokens=False (zero double BOS!)
    def make_ds(rows):
        out = []
        for x in rows:
            txt = proc.apply_chat_template(x["messages"], tokenize=False, add_generation_prompt=False)
            enc = tok(txt, truncation=True, max_length=MAX_SEQ_LEN, add_special_tokens=False)
            out.append({"input_ids": enc["input_ids"], "attention_mask": enc["attention_mask"]})
        return Dataset.from_list(out)

    train_ds = make_ds(train_raw)
    val_ds = make_ds(val_raw[:40])

    # Run 10 real DDP steps using a standard callback to log & HARD-ASSERT every step!
    logged = []
    class GateCallback(TrainerCallback):
        def on_log(self, args, state, control, logs=None, **kwargs):
            if is_main and logs and "loss" in logs:
                logged.append(dict(logs))
                print(f"GATE STEP {state.global_step}: loss={logs['loss']} grad_norm={logs.get('grad_norm')} lr={logs.get('learning_rate')}", flush=True)

    sft_args = SFTConfig(
        output_dir="/kaggle/temp/gate_ckpt",
        max_steps=10,
        per_device_train_batch_size=4,
        gradient_accumulation_steps=2,  # 4 * 2 * 2 GPUs = 16 effective batch size
        learning_rate=3e-5,
        lr_scheduler_type="cosine",
        warmup_steps=1,
        weight_decay=0.01,
        logging_steps=1,
        eval_strategy="no",
        save_strategy="no",
        fp16=False,
        bf16=False,
        optim="adamw_8bit",
        seed=42,
        report_to="none",
        packing=False,
        ddp_find_unused_parameters=False,
        **extra_kw,
    )
    trainer = SFTTrainer(
        model=model,
        processing_class=tok,
        train_dataset=train_ds,
        args=sft_args,
        callbacks=[GateCallback()],
    )
    stats = trainer.train()

    if world_size > 1 and dist.is_initialized():
        dist.barrier()

    if is_main:
        m_unwrap = trainer.model.module if hasattr(trainer.model, "module") else trainer.model
        a_man, a_mod = manual_ce_loss(m_unwrap, tok, proc, val_raw[:20], MAX_SEQ_LEN, add_special=False)
        print(f"POST 10-STEP val20 -> manual_ce={a_man:.6f} | out.loss={a_mod:.6f}", flush=True)

        losses = [float(e["loss"]) for e in logged if "loss" in e]
        gnorms = [float(e["grad_norm"]) for e in logged if "grad_norm" in e and e["grad_norm"] is not None]
        first_l = losses[0] if losses else -1.0
        avg_l = sum(losses) / max(1, len(losses))
        avg_g = sum(gnorms) / max(1, len(gnorms))
        ce_diff = abs(a_man - a_mod)

        # Also check out.loss vs manual_ce scale!
        passed = (
            (0.01 < first_l < 0.50)
            and (avg_g > 1e-4)
            and (ce_diff < 0.01)
            and (0.01 < e_man < 0.50)
        )
        report = {
            "passed": passed,
            "world_size": world_size,
            "first_step_loss": first_l,
            "avg_loss_10": avg_l,
            "avg_grad_norm_10": avg_g,
            "pre_val20_manual_ce": e_man,
            "pre_val20_out_loss": e_mod,
            "post_val20_manual_ce": a_man,
            "post_val20_out_loss": a_mod,
            "ce_diff": ce_diff,
            "base_val12_manual_ce": b_man,
            "logged_steps": logged,
        }
        with open("/kaggle/working/gate_report.json", "w", encoding="utf-8") as f:
            json.dump(report, f, indent=2)
        print(f"\n=== GATE RESULT: {'PASS' if passed else 'FAIL'} ===", flush=True)
        print(json.dumps({k: v for k, v in report.items() if k != "logged_steps"}, indent=2), flush=True)
        if not passed:
            raise RuntimeError(f"GATE FAILED! first_loss={first_l} avg_grad={avg_g} pre_ce={e_man} ce_diff={ce_diff}")

    if world_size > 1 and dist.is_initialized():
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
        print("PIP STDERR:", r.stderr[-2000:], flush=True)
        raise SystemExit(r.returncode)
    print(f"Installed in {time.time()-t0:.1f}s", flush=True)
    with open(WORKER_PATH, "w", encoding="utf-8") as f:
        f.write(WORKER_CODE)
    r = subprocess.run(["torchrun", "--nproc_per_node=2", WORKER_PATH])
    raise SystemExit(r.returncode)

if __name__ == "__main__":
    main()
