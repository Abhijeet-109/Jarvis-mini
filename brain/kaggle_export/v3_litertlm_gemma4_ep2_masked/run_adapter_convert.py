import glob
import hashlib
import os
import shutil
import subprocess
import sys
import time
from datetime import datetime, timezone

WORK_DIR = "/kaggle/temp"
ADAPTER_DST = "/kaggle/temp/lora_adapter"
SAVE_DIR = "/kaggle/working"
LOG_PATH = os.path.join(SAVE_DIR, "convert.log")

os.makedirs(WORK_DIR, exist_ok=True)
os.makedirs(SAVE_DIR, exist_ok=True)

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


def get_available_ram_gib() -> float:
    with open("/proc/meminfo", "r", encoding="utf-8") as f:
        for line in f:
            if line.startswith("MemAvailable:"):
                kb = int(line.split()[1])
                return kb / (1024 * 1024)
    return -1.0


def main() -> int:
    t_start = time.time()
    log(f"=== JARVIS ADAPTER -> .litertlm START ({datetime.now(timezone.utc).isoformat()}) ===")
    log(f"Python: {sys.version.splitlines()[0]}")

    # Step 6a: Find the folder holding adapter_config.json under /kaggle/input
    log("\n--- STEP 6a: LOCATE adapter_config.json ---")
    matches = glob.glob("/kaggle/input/**/adapter_config.json", recursive=True)
    if not matches:
        log(f"FAIL: adapter_config.json not found under /kaggle/input: {list(os.walk('/kaggle/input'))[:10]}")
        return 1
    adapter_src = os.path.dirname(matches[0])
    log(f"Found adapter_config.json at: {matches[0]}")
    log(f"Source folder: {adapter_src}")
    for fname in sorted(os.listdir(adapter_src)):
        fp = os.path.join(adapter_src, fname)
        sz = os.path.getsize(fp) if os.path.isfile(fp) else -1
        log(f"  {fname}: {sz} bytes")

    # Step 6b: Copy it to /kaggle/temp/lora_adapter
    log("\n--- STEP 6b: COPY TO /kaggle/temp/lora_adapter ---")
    if os.path.exists(ADAPTER_DST):
        shutil.rmtree(ADAPTER_DST)
    shutil.copytree(adapter_src, ADAPTER_DST)
    log(f"Copied to {ADAPTER_DST}:")
    for fname in sorted(os.listdir(ADAPTER_DST)):
        fp = os.path.join(ADAPTER_DST, fname)
        sz = os.path.getsize(fp) if os.path.isfile(fp) else -1
        log(f"  {fname}: {sz} bytes")

    # Step 6c: Print free RAM and disk. Stop if available RAM is under 22 GiB
    log("\n--- STEP 6c: RAM AND DISK CHECK ---")
    log(subprocess.run(["free", "-h"], capture_output=True, text=True).stdout.strip())
    log(subprocess.run(["df", "-h", WORK_DIR, SAVE_DIR], capture_output=True, text=True).stdout.strip())
    avail_gib = get_available_ram_gib()
    log(f"MemAvailable: {avail_gib:.2f} GiB (required >= 22.00 GiB)")
    if avail_gib < 22.0:
        log(f"FAIL: Available RAM {avail_gib:.2f} GiB is under 22 GiB — stopping.")
        return 1

    # Step 6d: Set HF_HOME and XDG_CACHE_HOME to folders inside /kaggle/temp
    log("\n--- STEP 6d: CACHE ENV SETUP ---")
    hf_home = os.path.join(WORK_DIR, "hf_home")
    xdg_cache = os.path.join(WORK_DIR, "xdg_cache")
    uv_cache = os.path.join(WORK_DIR, "uv_cache")
    uv_tools = os.path.join(WORK_DIR, "uv_tools")
    pip_cache = os.path.join(WORK_DIR, "pip_cache")
    for d in (hf_home, xdg_cache, uv_cache, uv_tools, pip_cache):
        os.makedirs(d, exist_ok=True)
    env = os.environ.copy()
    env["HF_HOME"] = hf_home
    env["XDG_CACHE_HOME"] = xdg_cache
    env["UV_CACHE_DIR"] = uv_cache
    env["UV_TOOL_DIR"] = uv_tools
    env["PIP_CACHE_DIR"] = pip_cache
    env["TMPDIR"] = WORK_DIR
    env["TEMP"] = WORK_DIR
    env["TMP"] = WORK_DIR
    env["PYTHONUNBUFFERED"] = "1"
    log(f"HF_HOME={env['HF_HOME']}")
    log(f"XDG_CACHE_HOME={env['XDG_CACHE_HOME']}")

    # Ensure uv / uvx is installed
    uvx_bin = shutil.which("uvx")
    if not uvx_bin:
        log("Installing uv...")
        r_uv = subprocess.run(
            [sys.executable, "-m", "pip", "install", "-q", "--no-cache-dir", "uv"],
            capture_output=True,
            text=True,
        )
        log(f"pip install uv rc={r_uv.returncode}")
        if r_uv.returncode != 0:
            log(f"FAIL: pip install uv failed: {r_uv.stderr.strip()[-1000:]}")
            return 1
        uvx_bin = shutil.which("uvx")
        if not uvx_bin:
            for p in ("/usr/local/bin/uvx", os.path.expanduser("~/.local/bin/uvx")):
                if os.path.isfile(p):
                    uvx_bin = p
                    break
    if not uvx_bin:
        log("FAIL: uvx binary not found after installing uv")
        return 1
    uv_ver = subprocess.run([uvx_bin, "--version"], capture_output=True, text=True)
    log(f"uvx: {uvx_bin} | {(uv_ver.stdout or uv_ver.stderr).strip()}")

    # Step 6e & 6f: From /kaggle/temp run uvx hf-to-litertlm==0.1.3 /kaggle/temp/lora_adapter
    # and save full output to /kaggle/working/convert.log
    cmd = [uvx_bin, "hf-to-litertlm==0.1.3", ADAPTER_DST]
    log("\n--- STEP 6e: RUN CONVERSION ---")
    log("CWD: " + WORK_DIR)
    log("CMD: " + " ".join(cmd))
    t_cmd = time.time()
    all_lines = []
    proc = subprocess.Popen(
        cmd,
        cwd=WORK_DIR,
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        bufsize=1,
    )
    assert proc.stdout is not None
    for line in proc.stdout:
        stripped = line.rstrip("\r\n")
        all_lines.append(stripped)
        print(stripped, flush=True)
        log_fh.write(stripped + "\n")
    log_fh.flush()
    rc = proc.wait()
    elapsed = time.time() - t_cmd
    log(f"\nCONVERSION EXIT: rc={rc} elapsed={elapsed:.1f}s ({len(all_lines)} lines)")

    # Step 6g: Copy any .litertlm and report JSON to /kaggle/working, even if built-in check fails
    log("\n--- STEP 6g: COLLECT ARTIFACTS ---")
    copied_litertlm = []
    copied_reports = []
    skip_dirs = {
        os.path.abspath(hf_home),
        os.path.abspath(xdg_cache),
        os.path.abspath(uv_cache),
        os.path.abspath(uv_tools),
        os.path.abspath(pip_cache),
        os.path.abspath(ADAPTER_DST),
    }
    for root, dirs, files in os.walk(WORK_DIR):
        abs_root = os.path.abspath(root)
        # Skip cache trees for JSON search, still check anywhere for .litertlm
        in_skip = any(abs_root == s or abs_root.startswith(s + os.sep) for s in skip_dirs)
        for fname in sorted(files):
            src = os.path.join(root, fname)
            if fname.endswith(".litertlm"):
                dst = os.path.join(SAVE_DIR, fname)
                if os.path.exists(dst) and os.path.abspath(src) != os.path.abspath(dst):
                    base, ext = os.path.splitext(fname)
                    idx = 1
                    while os.path.exists(os.path.join(SAVE_DIR, f"{base}_{idx}{ext}")):
                        idx += 1
                    dst = os.path.join(SAVE_DIR, f"{base}_{idx}{ext}")
                if os.path.abspath(src) != os.path.abspath(dst):
                    shutil.copy2(src, dst)
                sz = os.path.getsize(dst)
                digest = sha256_file(dst)
                copied_litertlm.append((dst, sz, digest))
                log(f"COPIED LITERTLM: {dst} | {sz} bytes ({sz/(1024**3):.3f} GiB) | SHA256={digest}")
            elif not in_skip and fname.endswith(".json"):
                low = fname.lower()
                if any(k in low for k in ("report", "eval", "check", "verify", "score", "result", "summary")):
                    dst = os.path.join(SAVE_DIR, fname)
                    if os.path.exists(dst) and os.path.abspath(src) != os.path.abspath(dst):
                        base, ext = os.path.splitext(fname)
                        idx = 1
                        while os.path.exists(os.path.join(SAVE_DIR, f"{base}_{idx}{ext}")):
                            idx += 1
                        dst = os.path.join(SAVE_DIR, f"{base}_{idx}{ext}")
                    if os.path.abspath(src) != os.path.abspath(dst):
                        shutil.copy2(src, dst)
                    copied_reports.append((dst, os.path.getsize(dst)))
                    log(f"COPIED REPORT JSON: {dst} | {os.path.getsize(dst)} bytes")

    log(f"\n--- SUMMARY ---")
    log(f"RAM after: MemAvailable={get_available_ram_gib():.2f} GiB")
    log(f"litertlm count: {len(copied_litertlm)} | report json count: {len(copied_reports)}")
    fail_lines = [l for l in all_lines if "FAIL" in l]
    if fail_lines:
        log("FAIL_LINES:")
        for fl in fail_lines:
            log(f"  {fl}")
    log(f"Total runtime: {time.time() - t_start:.1f}s")

    # Also exit 0 if a .litertlm was saved? Wait: preserve truthful exit code if no file;
    # if a .litertlm exists even when built-in check failed, exit 0 so Kaggle cleanly publishes outputs,
    # while recording exact tool rc in convert.log.
    if copied_litertlm:
        if rc != 0:
            log(f"NOTE: .litertlm exists despite tool rc={rc}; exiting 0 so Kaggle preserves outputs.")
        return 0
    return rc if rc != 0 else 1


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    finally:
        log_fh.close()
