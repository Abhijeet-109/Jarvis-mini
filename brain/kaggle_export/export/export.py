import glob, os, shutil, subprocess, sys, time

print("=== KAGGLE 30 GiB EXPORT START ===", flush=True)
print(subprocess.run(["free", "-h"], capture_output=True, text=True).stdout, flush=True)

# 1. Locate attached datasets recursively (Kaggle mounts under /kaggle/input/datasets/<user>/<slug>/)
wheel_candidates = glob.glob("/kaggle/input/**/litert_torch*.whl", recursive=True)
if not wheel_candidates:
    wheel_candidates = glob.glob("/kaggle/input/**/*.whl", recursive=True)
assert wheel_candidates, f"No wheel files found under /kaggle/input: {list(os.walk('/kaggle/input'))[:5]}"
WHEEL_DIR = os.path.dirname(wheel_candidates[0])
print("WHEEL_DIR:", WHEEL_DIR, "| count:", len(glob.glob(os.path.join(WHEEL_DIR, "*.whl"))), flush=True)

model_candidates = glob.glob("/kaggle/input/**/config.json", recursive=True)
assert model_candidates, f"No model config.json found under /kaggle/input: {list(os.walk('/kaggle/input'))[:5]}"
MODEL_DIR = os.path.dirname(model_candidates[0])
print("MODEL_DIR:", MODEL_DIR, "| items:", sorted(os.listdir(MODEL_DIR)), flush=True)

# 2. Install offline from local wheelhouse
print("\n=== INSTALLING OFFLINE WHEELS ===", flush=True)
t0 = time.time()
r_pip = subprocess.run([
    sys.executable, "-m", "pip", "install", "--no-index",
    "--find-links", WHEEL_DIR,
    "litert-torch==0.12.0", "litert-lm==0.21.0", "protobuf>=7.36.1"
], capture_output=True, text=True)
print(f"pip rc={r_pip.returncode} in {time.time()-t0:.1f}s", flush=True)
if r_pip.returncode != 0:
    print("PIP STDERR:", r_pip.stderr[-2000:], flush=True)
    raise SystemExit(1)

# 3. Export to .litertlm with low-RAM flags (per litert-torch Gemma 4 guidance)
OUT_DIR = "/kaggle/working/jarvis_litert"
TMP_OUT = "/kaggle/temp/litert_out"
os.makedirs(OUT_DIR, exist_ok=True)
os.makedirs(TMP_OUT, exist_ok=True)
TEMPLATE_PATH = os.path.join(MODEL_DIR, "chat_template.jinja")
cmd = [
    "litert-torch", "export_hf",
    f"--model={MODEL_DIR}",
    f"--output_dir={TMP_OUT}",
    "--task=text_generation",
    "--externalize_embedder",
    "--experimental_lightweight_conversion=True",
    "--use_profiler_based_calibration=False",
    "--prefill_lengths=[128]",
    f"--jinja_chat_template_override={TEMPLATE_PATH}",
]
print("\n=== RUNNING EXPORT ===", flush=True)
print(" ".join(cmd), flush=True)
t1 = time.time()
r_exp = subprocess.run(cmd, capture_output=True, text=True)
print(f"export rc={r_exp.returncode} in {time.time()-t1:.1f}s", flush=True)
print("--- STDOUT TAIL ---\n" + r_exp.stdout[-2500:], flush=True)
if r_exp.stderr:
    print("--- STDERR TAIL ---\n" + r_exp.stderr[-2000:], flush=True)

# Copy final .litertlm file(s) from /kaggle/temp to /kaggle/working/jarvis_litert
for root, _, files in os.walk(TMP_OUT):
    for f in sorted(files):
        if f.endswith(".litertlm"):
            src = os.path.join(root, f)
            dst = os.path.join(OUT_DIR, f)
            shutil.copy2(src, dst)
            print(f"COPIED TO WORKING: {dst} ({os.path.getsize(dst)/(1024*1024):.1f} MB)", flush=True)

# 4. List exported artifacts
litert_files = []
print("\n=== EXPORTED FILES ===", flush=True)
for root, _, files in os.walk(OUT_DIR):
    for f in sorted(files):
        fp = os.path.join(root, f)
        sz_mb = os.path.getsize(fp) / (1024 * 1024)
        print(f"  {fp}: {sz_mb:.1f} MB", flush=True)
        if f.endswith(".litertlm"):
            litert_files.append(fp)

if r_exp.returncode != 0 or not litert_files:
    raise SystemExit(f"Export failed or produced no .litertlm file (rc={r_exp.returncode})")

# 5. Smoke-test loading and replying with litert-lm CLI
TARGET = litert_files[0]
print(f"\n=== SMOKE TEST: {TARGET} ===", flush=True)
for prompt in ["Jarvis, turn on the torch", "what is my battery", "yesterday I turned the torch on"]:
    r_run = subprocess.run(["litert-lm", "run", TARGET, f"--prompt={prompt}"], capture_output=True, text=True, timeout=120)
    print(f"PROMPT: {prompt}\n  rc={r_run.returncode} OUT: {(r_run.stdout or r_run.stderr).strip()[:300]}", flush=True)

print("\n=== DONE! ===", flush=True)
