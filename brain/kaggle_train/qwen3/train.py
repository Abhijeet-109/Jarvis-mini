"""Kaggle T4 Unsloth LoRA trainer — Model 3: Qwen/Qwen3-1.7B (Jarvis v3, thinking disabled!)."""
import glob
import json
import os
import random
import subprocess
import sys
import time

MODEL_TAG = "qwen3_1p7b"
LOAD_MODEL = "unsloth/Qwen3-1.7B-unsloth-bnb-4bit"
BASE_MODEL_UNQUANT = "Qwen/Qwen3-1.7B"
MAX_SEQ_LEN = 1536
EPOCHS = 1
BATCH_SIZE = 4
GRAD_ACC = 4
LR = 2e-4
LORA_R = 16
EVAL_N = 60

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


def main():
    t_start = time.time()
    install_deps()

    import torch
    from datasets import Dataset
    from unsloth import FastLanguageModel
    from trl import SFTTrainer, SFTConfig

    print(f"CUDA: {torch.cuda.is_available()} | Device: {torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'none'}", flush=True)

    train_raw = load_chat_jsonl(find_file("jarvis_v3_train_chat.jsonl"))
    val_raw = load_chat_jsonl(find_file("jarvis_v3_val_chat.jsonl"))
    test_raw = load_chat_jsonl(find_file("jarvis_v3_test_chat.jsonl"))
    print(f"Counts -> train_seq={len(train_raw)}, val_seq={len(val_raw)}, test_seq={len(test_raw)}", flush=True)

    model, tokenizer = FastLanguageModel.from_pretrained(
        model_name=LOAD_MODEL,
        max_seq_length=MAX_SEQ_LEN,
        load_in_4bit=True,
        dtype=None,
    )
    model = FastLanguageModel.get_peft_model(
        model,
        r=LORA_R,
        lora_alpha=LORA_R,
        lora_dropout=0,
        bias="none",
        use_gradient_checkpointing="unsloth",
        random_state=42,
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
    )

    def fmt_text(item):
        try:
            txt = tokenizer.apply_chat_template(
                item["messages"], tokenize=False, add_generation_prompt=False, enable_thinking=False
            )
        except TypeError:
            txt = tokenizer.apply_chat_template(
                item["messages"], tokenize=False, add_generation_prompt=False
            )
        return {"text": txt}

    train_ds = Dataset.from_list([fmt_text(x) for x in train_raw])
    val_ds = Dataset.from_list([fmt_text(x) for x in val_raw[:300]])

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
            eval_steps=350,
            save_strategy="epoch",
            fp16=not use_bf16,
            bf16=use_bf16,
            optim="adamw_8bit",
            seed=42,
            report_to="none",
            packing=False,
        ),
    )

    t_tr = time.time()
    stats = trainer.train()
    tr_sec = time.time() - t_tr
    print(f"Training done in {tr_sec:.1f}s | loss={stats.training_loss:.4f}", flush=True)

    os.makedirs(OUT_DIR, exist_ok=True)
    model.save_pretrained(OUT_DIR)
    tokenizer.save_pretrained(OUT_DIR)

    ac_path = os.path.join(OUT_DIR, "adapter_config.json")
    with open(ac_path, encoding="utf-8") as f:
        ac = json.load(f)
    ac["base_model_name_or_path"] = BASE_MODEL_UNQUANT
    with open(ac_path, "w", encoding="utf-8") as f:
        json.dump(ac, f, indent=2)

    FastLanguageModel.for_inference(model)
    singles = [x for x in test_raw if len(x["messages"]) == 3]
    sample = random.Random(42).sample(singles, min(EVAL_N, len(singles)))
    exact, act_match, fmt_ok = 0, 0, 0
    ev_rows = []
    for item in sample:
        prompt_msgs = item["messages"][:2]
        expected = item["messages"][2]["content"].strip()
        exp_act = expected.split("|", 1)[0].strip().lower()
        try:
            p_txt = tokenizer.apply_chat_template(prompt_msgs, tokenize=False, add_generation_prompt=True, enable_thinking=False)
        except TypeError:
            p_txt = tokenizer.apply_chat_template(prompt_msgs, tokenize=False, add_generation_prompt=True)
        inputs = tokenizer([p_txt], return_tensors="pt").to(model.device)
        with torch.no_grad():
            out = model.generate(**inputs, max_new_tokens=64, do_sample=False, pad_token_id=tokenizer.eos_token_id)
        gen = tokenizer.decode(out[0][inputs.input_ids.shape[1]:], skip_special_tokens=True).strip()
        first = next((l.strip() for l in gen.splitlines() if l.strip()), "")
        has_pipe = "|" in first
        act = first.split("|", 1)[0].strip().lower() if has_pipe else first.lower()
        if has_pipe: fmt_ok += 1
        if act == exp_act: act_match += 1
        if first.lower() == expected.lower(): exact += 1
        ev_rows.append({"user": prompt_msgs[1]["content"], "expected": expected, "got": first, "act_ok": act == exp_act})

    peak_vram = torch.cuda.max_memory_allocated() / (1024**3) if torch.cuda.is_available() else 0.0
    summary = {
        "model_tag": MODEL_TAG,
        "load_model": LOAD_MODEL,
        "base_model_unquant": BASE_MODEL_UNQUANT,
        "epochs": EPOCHS,
        "train_loss": round(float(stats.training_loss), 4),
        "train_seconds": round(tr_sec, 1),
        "total_seconds": round(time.time() - t_start, 1),
        "peak_vram_gb": round(peak_vram, 2),
        "eval_n": len(sample),
        "eval_action_acc_pct": round(act_match / max(1, len(sample)) * 100, 1),
        "eval_exact_pct": round(exact / max(1, len(sample)) * 100, 1),
        "eval_format_pct": round(fmt_ok / max(1, len(sample)) * 100, 1),
        "eval_samples": ev_rows[:20],
    }
    with open(SUMMARY_PATH, "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2, ensure_ascii=False)
    print(f"SUMMARY: action_acc={summary['eval_action_acc_pct']}% | format={summary['eval_format_pct']}% | vram={summary['peak_vram_gb']} GB | total={summary['total_seconds']}s", flush=True)


if __name__ == "__main__":
    main()
