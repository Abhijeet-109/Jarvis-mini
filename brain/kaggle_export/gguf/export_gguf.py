import glob, os, shutil, subprocess, sys, time, zipfile

print("=== KAGGLE 30 GiB GGUF Q4_K_M EXPORT ===", flush=True)
print(subprocess.run(["free", "-h"], capture_output=True, text=True).stdout, flush=True)

# 1. Locate datasets (Kaggle mounts under /kaggle/input/datasets/<user>/<slug>/)
model_cands = glob.glob("/kaggle/input/**/config.json", recursive=True)
assert model_cands, "Model config.json not found"
MODEL_DIR = os.path.dirname(model_cands[0])
print("MODEL_DIR:", MODEL_DIR, flush=True)

tool_cands = glob.glob("/kaggle/input/**/gguf_tools.zip", recursive=True)
if tool_cands:
    TOOLS = "/kaggle/temp/gguf_tools"
    os.makedirs(TOOLS, exist_ok=True)
    with zipfile.ZipFile(tool_cands[0]) as z:
        z.extractall(TOOLS)
else:
    conv_cands = glob.glob("/kaggle/input/**/convert_hf_to_gguf.py", recursive=True)
    assert conv_cands, f"gguf tools not found under /kaggle/input: {list(os.walk('/kaggle/input'))[:6]}"
    TOOLS = os.path.dirname(conv_cands[0])
print("TOOLS:", TOOLS, "| items:", sorted(os.listdir(TOOLS)), flush=True)

# Make llama-quantize executable + add bin/ to LD_LIBRARY_PATH
BIN_DIR = os.path.join(TOOLS, "bin")
QUANT_BIN = os.path.join(BIN_DIR, "llama-quantize")
for f in os.listdir(BIN_DIR):
    fp = os.path.join(BIN_DIR, f)
    if os.path.isfile(fp):
        os.chmod(fp, 0o755)

env = os.environ.copy()
env["PYTHONPATH"] = os.path.join(TOOLS, "gguf-py") + (":" + env["PYTHONPATH"] if env.get("PYTHONPATH") else "")
env["LD_LIBRARY_PATH"] = BIN_DIR + (":" + env["LD_LIBRARY_PATH"] if env.get("LD_LIBRARY_PATH") else "")
TMP_DIR = "/kaggle/temp/gguf_tmp"
os.makedirs(TMP_DIR, exist_ok=True)
env["TMPDIR"] = TMP_DIR

# 2. Convert merged HF -> F16 GGUF (fits easily in 30 GiB RAM!)
Q8 = "/kaggle/temp/jarvis_pilot_q8_0.gguf"
Q4 = "/kaggle/working/jarvis_pilot_Q4_K_M.gguf"

print("\n=== CONVERTING -> Q8_0 GGUF (30 GiB RAM) ===", flush=True)
t0 = time.time()
r_c = subprocess.run([
    sys.executable, os.path.join(TOOLS, "convert_hf_to_gguf.py"),
    MODEL_DIR,
    "--outfile", Q8,
    "--outtype", "q8_0",
    "--use-temp-file",
], env=env, capture_output=True, text=True)
print(f"convert rc={r_c.returncode} in {time.time()-t0:.1f}s", flush=True)
if r_c.returncode != 0:
    print("CONV STDERR:", r_c.stderr[-2500:], flush=True)
    raise SystemExit(1)
print(f"Q8_0 size: {os.path.getsize(Q8)/(1024**3):.2f} GB", flush=True)

# 3. Quantize Q8_0 -> Q4_K_M (~2.5-3.0 GB single file!)
print("\n=== QUANTIZING Q8_0 -> Q4_K_M ===", flush=True)
t1 = time.time()
r_q = subprocess.run([QUANT_BIN, Q8, Q4, "Q4_K_M"], env=env, capture_output=True, text=True)
print(f"quantize rc={r_q.returncode} in {time.time()-t1:.1f}s", flush=True)
print(r_q.stdout[-1200:], flush=True)
if r_q.returncode != 0:
    print("QUANT STDERR:", r_q.stderr[-2000:], flush=True)
    raise SystemExit(1)

os.remove(Q8)
sz_gb = os.path.getsize(Q4) / (1024**3)
print(f"\n=== SUCCESS! {Q4} = {sz_gb:.2f} GB ===", flush=True)
