"""Kaggle 2xT4 comparative smoke test for J.A.R.V.I.S v3.

Tests:
  A1: 1xT4 Baseline (plain transformers+peft+bnb 4-bit) — Qwen2.5-1.5B-Instruct
  A2: 1xT4 Baseline (Unsloth FastLanguageModel)         — Qwen2.5-1.5B-Instruct
  B1: 2xT4 DDP (plain transformers+peft+bnb 4-bit)      — Qwen2.5-1.5B-Instruct
  B2: 2xT4 DDP (Unsloth FastLanguageModel)              — Qwen2.5-1.5B-Instruct
  C1: 2xT4 model-parallel (device_map='auto')           — Gemma 4 E2B (4 steps)
  C2: 1xT4 baseline (if time permits)                   — Gemma 4 E2B (4 steps)
"""
import glob
import json
import os
import random
import signal
import subprocess
import sys
import time
import traceback

os.makedirs("/kaggle/temp", exist_ok=True)
os.environ.setdefault("HF_HOME", "/kaggle/temp/hf_home")
os.environ.setdefault("TMPDIR", "/kaggle/temp")
os.environ.setdefault("TOKENIZERS_PARALLELISM", "false")
os.environ.setdefault("NCCL_DEBUG", "WARN")

SMOKE_DATA = "/kaggle/temp/smoke_200.jsonl"
OUT_JSON = "/kaggle/working/smoke_results.json"
QWEN_MODEL = "unsloth/Qwen2.5-1.5B-Instruct-bnb-4bit"
GEMMA_MODEL = "unsloth/gemma-4-E2B-it-unsloth-bnb-4bit"
MAX_SEQ_LEN = 1536
BATCH_SIZE = 4
WARMUP_STEPS = 2
MEASURE_STEPS = 8


def install_deps():
    print("=== INSTALLING STACK ===", flush=True)
    t0 = time.time()
    r = subprocess.run(
        [
            sys.executable, "-m", "pip", "install", "-q", "--no-cache-dir",
            "unsloth", "trl<0.20", "peft", "accelerate", "bitsandbytes", "datasets",
        ],
        capture_output=True, text=True,
    )
    if r.returncode != 0:
        print("PIP STDERR:", r.stderr[-2500:], flush=True)
        raise SystemExit(r.returncode)
    dt = time.time() - t0
    print(f"Deps installed in {dt:.1f}s", flush=True)
    return round(dt, 1)


def probe_hardware():
    import torch

    info = {
        "python": sys.version.split()[0],
        "torch": torch.__version__,
        "cuda_version": torch.version.cuda,
        "cuda_available": torch.cuda.is_available(),
        "gpu_count": torch.cuda.device_count() if torch.cuda.is_available() else 0,
        "nccl_available": bool(getattr(torch.distributed, "is_nccl_available", lambda: False)()),
        "cpu_count": os.cpu_count(),
        "gpus": [],
        "libs": {},
    }
    try:
        mem_bytes = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES")
        info["host_ram_gb"] = round(mem_bytes / (1024**3), 2)
    except Exception:
        info["host_ram_gb"] = None

    for i in range(info["gpu_count"]):
        p = torch.cuda.get_device_properties(i)
        info["gpus"].append({
            "index": i,
            "name": p.name,
            "total_vram_gb": round(p.total_memory / (1024**3), 2),
            "compute_capability": f"{p.major}.{p.minor}",
            "multi_processor_count": p.multi_processor_count,
        })

    for pkg in ("transformers", "peft", "accelerate", "bitsandbytes", "trl", "unsloth", "datasets"):
        try:
            m = __import__(pkg)
            info["libs"][pkg] = getattr(m, "__version__", "unknown")
        except Exception as e:
            info["libs"][pkg] = f"ERR: {e}"

    try:
        smi = subprocess.run(["nvidia-smi"], capture_output=True, text=True, timeout=15)
        print("=== NVIDIA-SMI ===\n" + smi.stdout, flush=True)
        info["nvidia_smi_ok"] = (smi.returncode == 0)
    except Exception as e:
        info["nvidia_smi_ok"] = False
        info["nvidia_smi_err"] = str(e)

    print("=== HARDWARE INFO ===\n" + json.dumps(info, indent=2), flush=True)
    return info


def prepare_smoke_data():
    matches = glob.glob("/kaggle/input/**/jarvis_v3_train_chat.jsonl", recursive=True)
    if not matches:
        raise FileNotFoundError("Could not find jarvis_v3_train_chat.jsonl under /kaggle/input")
    src = matches[0]
    rows = []
    with open(src, encoding="utf-8") as f:
        for line in f:
            if line.strip():
                rows.append(json.loads(line))
    rng = random.Random(42)
    sample = rng.sample(rows, min(200, len(rows)))
    with open(SMOKE_DATA, "w", encoding="utf-8") as f:
        for r in sample:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Prepared {len(sample)} smoke sequences from {src} -> {SMOKE_DATA}", flush=True)
    return len(sample), src


def prefetch_model(repo_id):
    from huggingface_hub import snapshot_download
    print(f"=== PREFETCHING {repo_id} ===", flush=True)
    t0 = time.time()
    p = snapshot_download(repo_id=repo_id, local_files_only=False)
    dt = time.time() - t0
    print(f"Prefetched {repo_id} in {dt:.1f}s -> {p}", flush=True)
    return round(dt, 1)


WORKER_PLAIN = r'''
import json, math, os, sys, time
import torch
import torch.distributed as dist
from torch.nn.parallel import DistributedDataParallel as DDP
from torch.utils.data import Dataset, DataLoader
from torch.utils.data.distributed import DistributedSampler
from transformers import AutoModelForCausalLM, AutoTokenizer, BitsAndBytesConfig
from peft import LoraConfig, get_peft_model, prepare_model_for_kbit_training
import bitsandbytes as bnb

def main():
    model_name = sys.argv[1]
    data_path = sys.argv[2]
    out_path = sys.argv[3]
    bs = int(sys.argv[4])
    max_seq = int(sys.argv[5])
    warmup = int(sys.argv[6])
    measure = int(sys.argv[7])

    world_size = int(os.environ.get("WORLD_SIZE", "1"))
    local_rank = int(os.environ.get("LOCAL_RANK", "0"))
    rank = int(os.environ.get("RANK", "0"))
    is_ddp = world_size > 1

    if is_ddp:
        dist.init_process_group(backend="nccl")
        torch.cuda.set_device(local_rank)
    else:
        torch.cuda.set_device(0)
    device = torch.device(f"cuda:{local_rank}")

    t_load0 = time.time()
    tok = AutoTokenizer.from_pretrained(model_name)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token

    bnb_cfg = BitsAndBytesConfig(
        load_in_4bit=True,
        bnb_4bit_quant_type="nf4",
        bnb_4bit_use_double_quant=True,
        bnb_4bit_compute_dtype=torch.float16,
    )
    model = AutoModelForCausalLM.from_pretrained(
        model_name,
        quantization_config=bnb_cfg,
        device_map={"": local_rank},
        torch_dtype=torch.float16,
        attn_implementation="sdpa",
    )
    model.config.use_cache = False
    model = prepare_model_for_kbit_training(
        model,
        use_gradient_checkpointing=True,
        gradient_checkpointing_kwargs={"use_reentrant": False},
    )
    lora_cfg = LoraConfig(
        r=16, lora_alpha=16, lora_dropout=0.0, bias="none",
        task_type="CAUSAL_LM",
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
    )
    model = get_peft_model(model, lora_cfg)
    if is_ddp:
        model = DDP(model, device_ids=[local_rank], output_device=local_rank, find_unused_parameters=False)
    load_sec = time.time() - t_load0

    with open(data_path, encoding="utf-8") as f:
        raw = [json.loads(l) for l in f if l.strip()]

    encoded = []
    for item in raw:
        txt = tok.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)
        enc = tok(txt, truncation=True, max_length=max_seq, return_tensors=None)
        encoded.append(enc["input_ids"])

    class ListDS(Dataset):
        def __init__(self, items): self.items = items
        def __len__(self): return len(self.items)
        def __getitem__(self, idx): return self.items[idx]

    def collate(batch):
        max_l = max(len(x) for x in batch)
        # pad to multiple of 8
        max_l = ((max_l + 7) // 8) * 8
        pad_id = tok.pad_token_id
        input_ids = torch.full((len(batch), max_l), pad_id, dtype=torch.long)
        attn = torch.zeros((len(batch), max_l), dtype=torch.long)
        labels = torch.full((len(batch), max_l), -100, dtype=torch.long)
        for i, seq in enumerate(batch):
            L = len(seq)
            t = torch.tensor(seq, dtype=torch.long)
            input_ids[i, :L] = t
            attn[i, :L] = 1
            labels[i, :L] = t
        return {"input_ids": input_ids, "attention_mask": attn, "labels": labels}

    ds = ListDS(encoded)
    sampler = DistributedSampler(ds, num_replicas=world_size, rank=rank, shuffle=True, seed=42) if is_ddp else None
    dl = DataLoader(ds, batch_size=bs, sampler=sampler, shuffle=(sampler is None), collate_fn=collate, drop_last=True)

    trainable = [p for p in model.parameters() if p.requires_grad]
    opt = bnb.optim.AdamW8bit(trainable, lr=2e-4, weight_decay=0.01)
    scaler = torch.amp.GradScaler("cuda")

    torch.cuda.reset_peak_memory_stats(local_rank)
    total_steps = warmup + measure
    model.train()

    step = 0
    t_measure_start = None
    tokens_measured = 0
    seqs_measured = 0
    losses = []

    it = iter(dl)
    while step < total_steps:
        try:
            batch = next(it)
        except StopIteration:
            if sampler is not None:
                sampler.set_epoch(step)
            it = iter(dl)
            batch = next(it)

        batch = {k: v.to(device, non_blocking=True) for k, v in batch.items()}
        if step == warmup:
            torch.cuda.synchronize(local_rank)
            if is_ddp:
                dist.barrier()
            t_measure_start = time.time()

        opt.zero_grad(set_to_none=True)
        with torch.amp.autocast("cuda", dtype=torch.float16):
            out = model(**batch)
            loss = out.loss
        scaler.scale(loss).backward()
        scaler.step(opt)
        scaler.update()

        step += 1
        if step > warmup:
            tokens_measured += int(batch["attention_mask"].sum().item())
            seqs_measured += int(batch["input_ids"].shape[0])
            losses.append(float(loss.detach().item()))

    torch.cuda.synchronize(local_rank)
    if is_ddp:
        dist.barrier()
    measure_sec = time.time() - t_measure_start

    peak_mem_gb = torch.cuda.max_memory_allocated(local_rank) / (1024**3)
    res_mem_gb = torch.cuda.max_memory_reserved(local_rank) / (1024**3)

    if is_ddp:
        t_tok = torch.tensor([tokens_measured, seqs_measured], dtype=torch.long, device=device)
        dist.all_reduce(t_tok, op=dist.ReduceOp.SUM)
        tokens_total, seqs_total = int(t_tok[0].item()), int(t_tok[1].item())
        mem_list = [torch.zeros(2, dtype=torch.float32, device=device) for _ in range(world_size)]
        dist.all_gather(mem_list, torch.tensor([peak_mem_gb, res_mem_gb], dtype=torch.float32, device=device))
        per_gpu_mem = [{"gpu": i, "peak_alloc_gb": round(float(m[0].item()), 2), "peak_res_gb": round(float(m[1].item()), 2)} for i, m in enumerate(mem_list)]
        loss_t = torch.tensor([losses[0], losses[-1]], dtype=torch.float32, device=device)
        dist.all_reduce(loss_t, op=dist.ReduceOp.AVG)
        loss_start, loss_end = float(loss_t[0].item()), float(loss_t[1].item())
    else:
        tokens_total, seqs_total = tokens_measured, seqs_measured
        per_gpu_mem = [{"gpu": 0, "peak_alloc_gb": round(peak_mem_gb, 2), "peak_res_gb": round(res_mem_gb, 2)}]
        loss_start, loss_end = losses[0], losses[-1]

    if rank == 0:
        res = {
            "status": "PASS",
            "method": "plain_transformers_peft_bnb_ddp" if is_ddp else "plain_transformers_peft_bnb",
            "world_size": world_size,
            "per_device_bs": bs,
            "global_bs": bs * world_size,
            "warmup_steps": warmup,
            "measure_steps": measure,
            "load_sec": round(load_sec, 1),
            "measure_sec": round(measure_sec, 2),
            "s_per_step": round(measure_sec / measure, 3),
            "tokens_total": tokens_total,
            "tok_per_s": round(tokens_total / measure_sec, 1),
            "seqs_total": seqs_total,
            "seq_per_s": round(seqs_total / measure_sec, 2),
            "per_gpu_mem": per_gpu_mem,
            "loss_start": round(loss_start, 4),
            "loss_end": round(loss_end, 4),
        }
        with open(out_path, "w", encoding="utf-8") as f:
            json.dump(res, f, indent=2)
        print("RESULT:", json.dumps(res), flush=True)

    if is_ddp:
        dist.destroy_process_group()

if __name__ == "__main__":
    main()
'''

WORKER_UNSLOTH = r'''
import json, os, sys, time
import torch
import torch.distributed as dist
from datasets import Dataset
from unsloth import FastLanguageModel
from trl import SFTTrainer, SFTConfig
from transformers import TrainerCallback

def main():
    model_name = sys.argv[1]
    data_path = sys.argv[2]
    out_path = sys.argv[3]
    bs = int(sys.argv[4])
    max_seq = int(sys.argv[5])
    warmup = int(sys.argv[6])
    measure = int(sys.argv[7])

    world_size = int(os.environ.get("WORLD_SIZE", "1"))
    local_rank = int(os.environ.get("LOCAL_RANK", "0"))
    rank = int(os.environ.get("RANK", "0"))
    is_ddp = world_size > 1

    if is_ddp:
        torch.cuda.set_device(local_rank)

    t_load0 = time.time()
    kwargs = dict(
        model_name=model_name,
        max_seq_length=max_seq,
        load_in_4bit=True,
        dtype=torch.float16,
    )
    if is_ddp:
        kwargs["device_map"] = {"": local_rank}
    model, tok = FastLanguageModel.from_pretrained(**kwargs)
    model = FastLanguageModel.get_peft_model(
        model,
        r=16, lora_alpha=16, lora_dropout=0, bias="none",
        use_gradient_checkpointing="unsloth",
        random_state=42,
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
    )
    load_sec = time.time() - t_load0

    with open(data_path, encoding="utf-8") as f:
        raw = [json.loads(l) for l in f if l.strip()]

    texts = []
    tok_counts = []
    for item in raw:
        t = tok.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)
        texts.append({"text": t})
        tok_counts.append(min(max_seq, len(tok(t, add_special_tokens=False)["input_ids"])))
    avg_tok = sum(tok_counts) / max(1, len(tok_counts))
    ds = Dataset.from_list(texts)

    total_steps = warmup + measure
    t_marks = {"start": None, "end": None, "losses": []}

    class TimingCB(TrainerCallback):
        def on_step_end(self, args, state, control, **kwargs):
            if state.global_step == warmup:
                torch.cuda.synchronize(local_rank)
                t_marks["start"] = time.time()
            if state.global_step == total_steps:
                torch.cuda.synchronize(local_rank)
                t_marks["end"] = time.time()
        def on_log(self, args, state, control, logs=None, **kwargs):
            if logs and "loss" in logs:
                t_marks["losses"].append(float(logs["loss"]))

    torch.cuda.reset_peak_memory_stats(local_rank)
    sft_args = SFTConfig(
        output_dir=f"/kaggle/temp/unsloth_ckpt_r{rank}",
        dataset_text_field="text",
        max_seq_length=max_seq,
        max_steps=total_steps,
        per_device_train_batch_size=bs,
        gradient_accumulation_steps=1,
        learning_rate=2e-4,
        logging_steps=1,
        save_strategy="no",
        eval_strategy="no",
        fp16=True,
        bf16=False,
        optim="adamw_8bit",
        seed=42,
        report_to="none",
        packing=False,
        ddp_find_unused_parameters=False if is_ddp else None,
        disable_tqdm=True,
    )
    trainer = SFTTrainer(
        model=model,
        tokenizer=tok,
        train_dataset=ds,
        args=sft_args,
        callbacks=[TimingCB()],
    )
    stats = trainer.train()
    measure_sec = (t_marks["end"] - t_marks["start"]) if (t_marks["start"] and t_marks["end"]) else stats.metrics.get("train_runtime", 0.0)
    seqs_total = bs * world_size * measure
    est_tokens = int(seqs_total * avg_tok)
    peak_mem_gb = torch.cuda.max_memory_allocated(local_rank) / (1024**3)
    res_mem_gb = torch.cuda.max_memory_reserved(local_rank) / (1024**3)

    if is_ddp and dist.is_initialized():
        mem_list = [torch.zeros(2, dtype=torch.float32, device=f"cuda:{local_rank}") for _ in range(world_size)]
        dist.all_gather(mem_list, torch.tensor([peak_mem_gb, res_mem_gb], dtype=torch.float32, device=f"cuda:{local_rank}"))
        per_gpu_mem = [{"gpu": i, "peak_alloc_gb": round(float(m[0].item()), 2), "peak_res_gb": round(float(m[1].item()), 2)} for i, m in enumerate(mem_list)]
    else:
        per_gpu_mem = [{"gpu": 0, "peak_alloc_gb": round(peak_mem_gb, 2), "peak_res_gb": round(res_mem_gb, 2)}]

    if rank == 0:
        res = {
            "status": "PASS",
            "method": "unsloth_sft_ddp" if is_ddp else "unsloth_sft",
            "world_size": world_size,
            "per_device_bs": bs,
            "global_bs": bs * world_size,
            "warmup_steps": warmup,
            "measure_steps": measure,
            "load_sec": round(load_sec, 1),
            "measure_sec": round(measure_sec, 2),
            "s_per_step": round(measure_sec / measure, 3),
            "tokens_total_est": est_tokens,
            "tok_per_s": round(est_tokens / max(1e-6, measure_sec), 1),
            "seqs_total": seqs_total,
            "seq_per_s": round(seqs_total / max(1e-6, measure_sec), 2),
            "per_gpu_mem": per_gpu_mem,
            "train_loss": round(float(stats.training_loss), 4),
            "note": "tok_per_s estimated from avg_tok * global_bs * measure_steps",
        }
        with open(out_path, "w", encoding="utf-8") as f:
            json.dump(res, f, indent=2)
        print("RESULT:", json.dumps(res), flush=True)

if __name__ == "__main__":
    main()
'''

WORKER_GEMMA4 = r'''
import collections, json, os, sys, time
import torch
from datasets import Dataset
from unsloth import FastLanguageModel
from trl import SFTTrainer, SFTConfig
from transformers import TrainerCallback

def summarize_device_map(model):
    dm = getattr(model, "hf_device_map", None)
    if dm is None:
        base = getattr(model, "base_model", None)
        if base is not None:
            dm = getattr(getattr(base, "model", base), "hf_device_map", None)
    if not dm:
        # fallback: inspect parameter devices
        cnt = collections.Counter(str(p.device) for p in model.parameters())
        ple = {n: str(p.device) for n, p in model.named_parameters() if any(k in n.lower() for k in ("per_layer", "ple", "embed_tokens"))}
        return {"source": "params", "counts": dict(cnt), "ple_or_embed_sample": dict(list(ple.items())[:12]), "has_cpu": any("cpu" in k for k in cnt)}
    cnt = collections.Counter(str(v) for v in dm.values())
    ple = {k: str(v) for k, v in dm.items() if any(x in k.lower() for x in ("per_layer", "ple", "embed"))}
    return {"source": "hf_device_map", "counts": dict(cnt), "ple_or_embed_sample": dict(list(ple.items())[:12]), "has_cpu": any("cpu" in str(v) for v in dm.values())}

def main():
    model_name = sys.argv[1]
    data_path = sys.argv[2]
    out_path = sys.argv[3]
    mode = sys.argv[4]  # "auto" or "single"
    bs = int(sys.argv[5])
    max_seq = int(sys.argv[6])
    warmup = 1
    measure = 3
    total_steps = warmup + measure

    t_load0 = time.time()
    load_kwargs = dict(
        model_name=model_name,
        max_seq_length=max_seq,
        load_in_4bit=True,
        dtype=torch.float16,
    )
    if mode == "auto":
        load_kwargs["device_map"] = "auto"
    model, proc_or_tok = FastLanguageModel.from_pretrained(**load_kwargs)
    tok = getattr(proc_or_tok, "tokenizer", proc_or_tok)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token

    dm_info = summarize_device_map(model)
    print("DEVICE_MAP_SUMMARY:", json.dumps(dm_info, indent=2), flush=True)

    model = FastLanguageModel.get_peft_model(
        model,
        r=16, lora_alpha=16, lora_dropout=0, bias="none",
        use_gradient_checkpointing="unsloth",
        random_state=42,
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
    )
    load_sec = time.time() - t_load0

    with open(data_path, encoding="utf-8") as f:
        raw = [json.loads(l) for l in f if l.strip()]

    texts = []
    tok_counts = []
    for item in raw[:40]:
        t = proc_or_tok.apply_chat_template(item["messages"], tokenize=False, add_generation_prompt=False)
        texts.append({"text": t})
        tok_counts.append(min(max_seq, len(tok(t, add_special_tokens=False)["input_ids"])))
    avg_tok = sum(tok_counts) / max(1, len(tok_counts))
    ds = Dataset.from_list(texts)

    for i in range(torch.cuda.device_count()):
        torch.cuda.reset_peak_memory_stats(i)

    t_marks = {"start": None, "end": None}
    class TimingCB(TrainerCallback):
        def on_step_end(self, args, state, control, **kwargs):
            if state.global_step == warmup:
                for i in range(torch.cuda.device_count()):
                    torch.cuda.synchronize(i)
                t_marks["start"] = time.time()
            if state.global_step == total_steps:
                for i in range(torch.cuda.device_count()):
                    torch.cuda.synchronize(i)
                t_marks["end"] = time.time()

    trainer = SFTTrainer(
        model=model,
        processing_class=tok,
        train_dataset=ds,
        args=SFTConfig(
            output_dir="/kaggle/temp/gemma4_ckpt",
            dataset_text_field="text",
            max_seq_length=max_seq,
            max_steps=total_steps,
            per_device_train_batch_size=bs,
            gradient_accumulation_steps=1,
            learning_rate=2e-4,
            logging_steps=1,
            save_strategy="no",
            eval_strategy="no",
            fp16=True,
            bf16=False,
            optim="adamw_8bit",
            seed=42,
            report_to="none",
            packing=False,
            disable_tqdm=True,
        ),
        callbacks=[TimingCB()],
    )
    stats = trainer.train()
    measure_sec = (t_marks["end"] - t_marks["start"]) if (t_marks["start"] and t_marks["end"]) else stats.metrics.get("train_runtime", 0.0)
    seqs_total = bs * measure
    est_tokens = int(seqs_total * avg_tok)
    per_gpu_mem = []
    for i in range(torch.cuda.device_count()):
        per_gpu_mem.append({
            "gpu": i,
            "peak_alloc_gb": round(torch.cuda.max_memory_allocated(i) / (1024**3), 2),
            "peak_res_gb": round(torch.cuda.max_memory_reserved(i) / (1024**3), 2),
        })

    res = {
        "status": "PASS",
        "method": f"unsloth_gemma4_{mode}",
        "gpus_visible": torch.cuda.device_count(),
        "per_device_bs": bs,
        "global_bs": bs,
        "warmup_steps": warmup,
        "measure_steps": measure,
        "load_sec": round(load_sec, 1),
        "measure_sec": round(measure_sec, 2),
        "s_per_step": round(measure_sec / measure, 3),
        "tokens_total_est": est_tokens,
        "tok_per_s": round(est_tokens / max(1e-6, measure_sec), 1),
        "seqs_total": seqs_total,
        "seq_per_s": round(seqs_total / max(1e-6, measure_sec), 2),
        "per_gpu_mem": per_gpu_mem,
        "device_map_summary": dm_info,
        "train_loss": round(float(stats.training_loss), 4),
    }
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(res, f, indent=2)
    print("RESULT:", json.dumps(res), flush=True)

if __name__ == "__main__":
    main()
'''


def run_test(name, cmd, env_extra, out_path, timeout_sec):
    print(f"\n==================== {name} ====================", flush=True)
    print("CMD:", " ".join(cmd), flush=True)
    env = os.environ.copy()
    env.update(env_extra)
    t0 = time.time()
    log_path = f"/kaggle/temp/{name}.log"
    try:
        with open(log_path, "w", encoding="utf-8") as lf:
            proc = subprocess.Popen(
                cmd, env=env, stdout=lf, stderr=subprocess.STDOUT,
                preexec_fn=os.setsid,
            )
            try:
                rc = proc.wait(timeout=timeout_sec)
            except subprocess.TimeoutExpired:
                os.killpg(os.getpgid(proc.pid), signal.SIGKILL)
                proc.wait()
                wall = round(time.time() - t0, 1)
                tail = open(log_path, encoding="utf-8", errors="replace").read()[-2500:]
                print(f"[{name}] TIMEOUT after {wall}s\nTAIL:\n{tail}", flush=True)
                return {"name": name, "status": "TIMEOUT", "wall_sec": wall, "error_tail": tail}
        wall = round(time.time() - t0, 1)
        log_txt = open(log_path, encoding="utf-8", errors="replace").read()
        if rc == 0 and os.path.exists(out_path):
            data = json.load(open(out_path, encoding="utf-8"))
            data["name"] = name
            data["wall_sec"] = wall
            print(f"[{name}] PASS in {wall}s | s/step={data.get('s_per_step')} | tok/s={data.get('tok_per_s')} | mem={data.get('per_gpu_mem')}", flush=True)
            return data
        else:
            tail = log_txt[-3000:]
            print(f"[{name}] FAIL rc={rc} in {wall}s\nTAIL:\n{tail}", flush=True)
            return {"name": name, "status": "FAIL", "returncode": rc, "wall_sec": wall, "error_tail": tail}
    except Exception as e:
        wall = round(time.time() - t0, 1)
        tb = traceback.format_exc()[-2000:]
        print(f"[{name}] EXCEPTION in {wall}s: {e}\n{tb}", flush=True)
        return {"name": name, "status": "FAIL", "wall_sec": wall, "error_tail": tb}


def main():
    t_start = time.time()
    install_sec = install_deps()
    hw = probe_hardware()
    n_seq, src_path = prepare_smoke_data()

    for fname, code in [
        ("/kaggle/temp/worker_plain.py", WORKER_PLAIN),
        ("/kaggle/temp/worker_unsloth.py", WORKER_UNSLOTH),
        ("/kaggle/temp/worker_gemma4.py", WORKER_GEMMA4),
    ]:
        with open(fname, "w", encoding="utf-8") as f:
            f.write(code)

    results = {
        "hardware": hw,
        "install_sec": install_sec,
        "dataset_src": src_path,
        "smoke_sequences": n_seq,
        "tests": {},
    }

    # Prefetch Qwen2.5-1.5B once
    try:
        results["qwen_prefetch_sec"] = prefetch_model(QWEN_MODEL)
    except Exception as e:
        results["qwen_prefetch_err"] = str(e)

    # Test A1: 1xT4 Plain transformers + peft + bnb
    results["tests"]["A1_1xT4_plain_qwen25"] = run_test(
        "A1_1xT4_plain_qwen25",
        [sys.executable, "/kaggle/temp/worker_plain.py", QWEN_MODEL, SMOKE_DATA,
         "/kaggle/temp/res_a1.json", str(BATCH_SIZE), str(MAX_SEQ_LEN), str(WARMUP_STEPS), str(MEASURE_STEPS)],
        {"CUDA_VISIBLE_DEVICES": "0"},
        "/kaggle/temp/res_a1.json",
        timeout_sec=180,
    )

    # Test A2: 1xT4 Unsloth
    results["tests"]["A2_1xT4_unsloth_qwen25"] = run_test(
        "A2_1xT4_unsloth_qwen25",
        [sys.executable, "/kaggle/temp/worker_unsloth.py", QWEN_MODEL, SMOKE_DATA,
         "/kaggle/temp/res_a2.json", str(BATCH_SIZE), str(MAX_SEQ_LEN), str(WARMUP_STEPS), str(MEASURE_STEPS)],
        {"CUDA_VISIBLE_DEVICES": "0"},
        "/kaggle/temp/res_a2.json",
        timeout_sec=180,
    )

    if hw["gpu_count"] >= 2:
        # Test B1: 2xT4 DDP Plain transformers + peft + bnb
        results["tests"]["B1_2xT4_ddp_plain_qwen25"] = run_test(
            "B1_2xT4_ddp_plain_qwen25",
            [sys.executable, "-m", "torch.distributed.run", "--nproc_per_node=2", "--standalone",
             "/kaggle/temp/worker_plain.py", QWEN_MODEL, SMOKE_DATA,
             "/kaggle/temp/res_b1.json", str(BATCH_SIZE), str(MAX_SEQ_LEN), str(WARMUP_STEPS), str(MEASURE_STEPS)],
            {"CUDA_VISIBLE_DEVICES": "0,1"},
            "/kaggle/temp/res_b1.json",
            timeout_sec=210,
        )

        # Test B2: 2xT4 DDP Unsloth (expected to potentially fail — capture exact error)
        results["tests"]["B2_2xT4_ddp_unsloth_qwen25"] = run_test(
            "B2_2xT4_ddp_unsloth_qwen25",
            [sys.executable, "-m", "torch.distributed.run", "--nproc_per_node=2", "--standalone",
             "/kaggle/temp/worker_unsloth.py", QWEN_MODEL, SMOKE_DATA,
             "/kaggle/temp/res_b2.json", str(BATCH_SIZE), str(MAX_SEQ_LEN), str(WARMUP_STEPS), str(MEASURE_STEPS)],
            {"CUDA_VISIBLE_DEVICES": "0,1"},
            "/kaggle/temp/res_b2.json",
            timeout_sec=150,
        )
    else:
        print(f"SKIPPING 2xT4 DDP tests — only {hw['gpu_count']} GPU(s) visible!", flush=True)
        results["tests"]["B1_2xT4_ddp_plain_qwen25"] = {"name": "B1_2xT4_ddp_plain_qwen25", "status": "SKIP", "reason": f"gpu_count={hw['gpu_count']}"}
        results["tests"]["B2_2xT4_ddp_unsloth_qwen25"] = {"name": "B2_2xT4_ddp_unsloth_qwen25", "status": "SKIP", "reason": f"gpu_count={hw['gpu_count']}"}

    # Test C: Gemma 4 E2B model-parallel device_map='auto' on 2xT4
    try:
        results["gemma_prefetch_sec"] = prefetch_model(GEMMA_MODEL)
    except Exception as e:
        results["gemma_prefetch_err"] = str(e)

    if hw["gpu_count"] >= 2:
        c1 = run_test(
            "C1_2xT4_auto_gemma4_e2b",
            [sys.executable, "/kaggle/temp/worker_gemma4.py", GEMMA_MODEL, SMOKE_DATA,
             "/kaggle/temp/res_c1.json", "auto", "2", str(MAX_SEQ_LEN)],
            {"CUDA_VISIBLE_DEVICES": "0,1"},
            "/kaggle/temp/res_c1.json",
            timeout_sec=240,
        )
        results["tests"]["C1_2xT4_auto_gemma4_e2b"] = c1
    else:
        results["tests"]["C1_2xT4_auto_gemma4_e2b"] = {"name": "C1_2xT4_auto_gemma4_e2b", "status": "SKIP", "reason": f"gpu_count={hw['gpu_count']}"}

    # Optional C2: 1xT4 Gemma 4 E2B baseline for direct speedup comparison if we have budget
    if time.time() - t_start < 480:
        results["tests"]["C2_1xT4_single_gemma4_e2b"] = run_test(
            "C2_1xT4_single_gemma4_e2b",
            [sys.executable, "/kaggle/temp/worker_gemma4.py", GEMMA_MODEL, SMOKE_DATA,
             "/kaggle/temp/res_c2.json", "single", "2", str(MAX_SEQ_LEN)],
            {"CUDA_VISIBLE_DEVICES": "0"},
            "/kaggle/temp/res_c2.json",
            timeout_sec=240,
        )

    results["total_seconds"] = round(time.time() - t_start, 1)
    with open(OUT_JSON, "w", encoding="utf-8") as f:
        json.dump(results, f, indent=2)

    print("\n==================== FINAL SUMMARY TABLE ====================", flush=True)
    print(f"{'Test':<30} {'Status':<8} {'s/step':<8} {'tok/s':<9} {'seq/s':<7} {'Wall(s)':<8}", flush=True)
    for k, v in results["tests"].items():
        print(f"{k:<30} {v.get('status','?'):<8} {str(v.get('s_per_step','-')):<8} {str(v.get('tok_per_s','-')):<9} {str(v.get('seq_per_s','-')):<7} {str(v.get('wall_sec','-')):<8}", flush=True)
    print(f"TOTAL RUNTIME: {results['total_seconds']}s | Saved -> {OUT_JSON}", flush=True)


if __name__ == "__main__":
    main()
