"""Merge Qwen2.5-1.5B-Instruct + LoRA adapter on Kaggle CPU and export .litertlm via litert-torch."""
import glob
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time
from datetime import datetime, timezone

WORK_DIR = "/kaggle/temp"
MERGED_DIR = "/kaggle/temp/merged_qwen25"
EXPORT_DIR = "/kaggle/temp/litertlm_out"
SAVE_DIR = "/kaggle/working"
LOG_PATH = os.path.join(SAVE_DIR, "convert.log")
TARGET_FILENAME = "jarvis_v3_qwen25_1p5b.litertlm"
BASE_MODEL_FALLBACK = "Qwen/Qwen2.5-1.5B-Instruct"

os.makedirs(WORK_DIR, exist_ok=True)
os.makedirs(EXPORT_DIR, exist_ok=True)
os.makedirs(SAVE_DIR, exist_ok=True)
os.environ["HF_HOME"] = os.path.join(WORK_DIR, "hf_home")
os.environ["XDG_CACHE_HOME"] = os.path.join(WORK_DIR, "xdg_cache")
os.environ["PIP_CACHE_DIR"] = os.path.join(WORK_DIR, "pip_cache")
os.environ["TMPDIR"] = WORK_DIR
os.environ["PYTHONUNBUFFERED"] = "1"

log_fh = open(LOG_PATH, "w", encoding="utf-8", buffering=1)


def log(msg: str) -> None:
    print(msg, flush=True)
    log_fh.write(msg + "\n")
    log_fh.flush()


def sha256_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(8 * 1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def run_stream(cmd, cwd=WORK_DIR):
    log(f"CMD: {' '.join(cmd)}")
    t0 = time.time()
    proc = subprocess.Popen(
        cmd, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        text=True, bufsize=1, env=os.environ.copy(),
    )
    lines = []
    assert proc.stdout is not None
    for line in proc.stdout:
        s = line.rstrip("\r\n")
        lines.append(s)
        print(s, flush=True)
        log_fh.write(s + "\n")
    log_fh.flush()
    rc = proc.wait()
    log(f"EXIT rc={rc} elapsed={time.time()-t0:.1f}s ({len(lines)} lines)")
    return rc, lines


def main() -> int:
    t_start = time.time()
    log(f"=== JARVIS QWEN2.5 MERGE + LITERT-TORCH EXPORT ({datetime.now(timezone.utc).isoformat()}) ===")
    log(f"Python: {sys.version.splitlines()[0]}")
    log(subprocess.run(["free", "-h"], capture_output=True, text=True).stdout.strip())
    log(subprocess.run(["df", "-h", WORK_DIR, SAVE_DIR], capture_output=True, text=True).stdout.strip())

    # 1. Locate adapter folder
    matches = glob.glob("/kaggle/input/**/adapter_config.json", recursive=True)
    if not matches:
        log("FAIL: adapter_config.json not found under /kaggle/input")
        return 1
    adapter_dir = os.path.dirname(matches[0])
    with open(matches[0], encoding="utf-8") as f:
        ac = json.load(f)
    base_model = ac.get("base_model_name_or_path") or BASE_MODEL_FALLBACK
    log(f"Adapter dir: {adapter_dir}")
    log(f"Base model from adapter_config.json: {base_model}")

    # 2. Install merge deps + litert-torch
    log("\n--- STEP 1: INSTALL DEPS ---")
    rc, _ = run_stream([
        sys.executable, "-m", "pip", "install", "-q", "--no-cache-dir",
        "peft", "accelerate", "safetensors",
    ])
    if rc != 0:
        log("WARN: peft/accelerate/safetensors install returned nonzero, continuing...")

    rc_lt, _ = run_stream([
        sys.executable, "-m", "pip", "install", "--no-cache-dir", "--pre",
        "litert-torch", "ai-edge-litert",
    ])
    if rc_lt != 0:
        log("RETRY: trying litert-torch without --pre")
        rc_lt, _ = run_stream([
            sys.executable, "-m", "pip", "install", "--no-cache-dir",
            "litert-torch",
        ])
    log(f"litert-torch install rc={rc_lt}")

    # 3. Merge LoRA adapter into base model on CPU
    log("\n--- STEP 2: MERGE LORA ON CPU ---")
    t_m = time.time()
    import torch
    from transformers import AutoModelForCausalLM, AutoTokenizer
    from peft import PeftModel

    log(f"torch={torch.__version__}")
    tokenizer = AutoTokenizer.from_pretrained(adapter_dir, trust_remote_code=False)
    model = AutoModelForCausalLM.from_pretrained(
        base_model,
        torch_dtype=torch.float16,
        device_map="cpu",
        low_cpu_mem_usage=True,
    )
    model = PeftModel.from_pretrained(model, adapter_dir)
    model = model.merge_and_unload()
    if os.path.exists(MERGED_DIR):
        shutil.rmtree(MERGED_DIR)
    os.makedirs(MERGED_DIR, exist_ok=True)
    model.save_pretrained(MERGED_DIR, safe_serialization=True)
    tokenizer.save_pretrained(MERGED_DIR)
    del model
    log(f"Merged model saved to {MERGED_DIR} in {time.time()-t_m:.1f}s")
    for fname in sorted(os.listdir(MERGED_DIR)):
        fp = os.path.join(MERGED_DIR, fname)
        if os.path.isfile(fp):
            log(f"  {fname}: {os.path.getsize(fp)} bytes")

    # 4. Run litert-torch export_hf
    log("\n--- STEP 3: LITERT-TORCH EXPORT_HF ---")
    rc_help, help_lines = run_stream([sys.executable, "-m", "litert_torch.generative.export_hf", "--help"])
    cli_bin = shutil.which("litert-torch")
    if cli_bin:
        log(f"Found litert-torch CLI: {cli_bin}")
        cmd_export = [
            cli_bin, "export_hf",
            f"--model={MERGED_DIR}",
            f"--output_dir={EXPORT_DIR}",
            "--quantization_recipe=dynamic_wi4_afp32",
            "--prefill_lengths=[256, 512]",
            "--cache_length=4096",
        ]
    else:
        cmd_export = [
            sys.executable, "-m", "litert_torch.generative.export_hf",
            f"--model={MERGED_DIR}",
            f"--output_dir={EXPORT_DIR}",
            "--quantization_recipe=dynamic_wi4_afp32",
            "--prefill_lengths=[256, 512]",
            "--cache_length=4096",
        ]

    # Try CLI first; fallback to Python API if CLI fails
    rc_exp, exp_lines = run_stream(cmd_export)
    if rc_exp != 0:
        log("\n--- STEP 3b: PYTHON API FALLBACK ---")
        py_snippet = (
            "import inspect, litert_torch.generative.export_hf as ehf\n"
            "print('export_hf attrs:', [x for x in dir(ehf) if not x.startswith('_')])\n"
            "fn = getattr(ehf, 'export', None)\n"
            "if fn is not None:\n"
            "    print('signature:', inspect.signature(fn))\n"
            f"    fn(model='{MERGED_DIR}', output_dir='{EXPORT_DIR}', "
            "quantization_recipe='dynamic_wi4_afp32', prefill_lengths=[256, 512], cache_length=4096)\n"
            "else:\n"
            "    raise RuntimeError('No export() found in litert_torch.generative.export_hf')\n"
        )
        rc_exp, exp_lines = run_stream([sys.executable, "-c", py_snippet])

    # 5. Collect .litertlm artifacts
    log("\n--- STEP 4: COLLECT ARTIFACTS ---")
    found = []
    for root, _, files in os.walk(EXPORT_DIR):
        for fname in sorted(files):
            src = os.path.join(root, fname)
            log(f"  export_out: {src} ({os.path.getsize(src)} bytes)")
            if fname.endswith(".litertlm"):
                dst = os.path.join(SAVE_DIR, TARGET_FILENAME if not found else fname)
                shutil.copy2(src, dst)
                sz = os.path.getsize(dst)
                digest = sha256_file(dst)
                found.append({"file": os.path.basename(dst), "bytes": sz, "sha256": digest})
                log(f"SAVED LITERTLM: {dst} | {sz} bytes ({sz/(1024**3):.3f} GiB) | SHA256={digest}")

    report = {
        "model_tag": "qwen25_1p5b",
        "base_model": base_model,
        "quantization_recipe": "dynamic_wi4_afp32",
        "export_rc": rc_exp,
        "artifacts": found,
        "total_seconds": round(time.time() - t_start, 1),
    }
    with open(os.path.join(SAVE_DIR, "export_report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2)
    log(f"Total runtime: {report['total_seconds']}s | litertlm_count={len(found)}")
    return 0 if found else (rc_exp if rc_exp != 0 else 1)


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    finally:
        log_fh.close()
