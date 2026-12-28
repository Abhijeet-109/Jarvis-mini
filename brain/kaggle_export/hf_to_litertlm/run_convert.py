import glob
import hashlib
import os
import shutil
import subprocess
import sys
import time
import urllib.request
from datetime import datetime, timezone

WORK_DIR = "/kaggle/temp"
SAVE_DIR = "/kaggle/working"
REPORT_PATH = os.path.join(SAVE_DIR, "report.txt")

os.makedirs(WORK_DIR, exist_ok=True)
os.makedirs(SAVE_DIR, exist_ok=True)

report_lines = []


def log(msg: str) -> None:
    print(msg, flush=True)
    report_lines.append(msg)


def write_report() -> None:
    with open(REPORT_PATH, "w", encoding="utf-8") as f:
        f.write("\n".join(report_lines) + "\n")


def sha256_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(8 * 1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    t_start = time.time()
    log(f"=== hf-to-litertlm==0.1.3 ONE ATTEMPT START ({datetime.now(timezone.utc).isoformat()}) ===")
    log(f"Python: {sys.version.splitlines()[0]}")
    log(f"CWD: {WORK_DIR}")

    # 1. Print free RAM & disk
    log("\n--- FREE RAM ---")
    log(subprocess.run(["free", "-h"], capture_output=True, text=True).stdout.strip())
    log("\n--- DISK ---")
    log(subprocess.run(["df", "-h", WORK_DIR, SAVE_DIR], capture_output=True, text=True).stdout.strip())

    # 2. Test internet connectivity
    log("\n--- INTERNET CHECK ---")
    try:
        req = urllib.request.Request(
            "https://pypi.org/simple/hf-to-litertlm/",
            method="GET",
            headers={"User-Agent": "jarvis-kaggle-check/1.0"},
        )
        with urllib.request.urlopen(req, timeout=20) as resp:
            body = resp.read(2048).decode("utf-8", errors="replace")
            has_013 = "0.1.3" in body
            log(f"Internet OK: HTTP {resp.status} from pypi.org (0.1.3 listed: {has_013})")
    except Exception as e:
        log(f"FAIL: Internet check failed: {type(e).__name__}: {e}")
        write_report()
        return 1

    # 3. Locate jarvis-gemma4-e2b-merged input folder
    log("\n--- INPUT MODEL ---")
    candidates = glob.glob("/kaggle/input/**/config.json", recursive=True)
    if not candidates:
        log(f"FAIL: Could not find config.json under /kaggle/input: {list(os.walk('/kaggle/input'))[:10]}")
        write_report()
        return 1
    model_dir = os.path.dirname(candidates[0])
    items = sorted(os.listdir(model_dir))
    log(f"MODEL_DIR: {model_dir}")
    log(f"Items ({len(items)}): {items}")

    # 4. Install uv
    log("\n--- INSTALL UV ---")
    uvx_bin = shutil.which("uvx")
    if not uvx_bin:
        r_uv = subprocess.run(
            [sys.executable, "-m", "pip", "install", "-q", "--no-cache-dir", "uv"],
            capture_output=True,
            text=True,
        )
        log(f"pip install uv rc={r_uv.returncode}")
        if r_uv.returncode != 0:
            log(f"FAIL: pip install uv failed: {r_uv.stderr.strip()[-1000:]}")
            write_report()
            return 1
        uvx_bin = shutil.which("uvx")
        if not uvx_bin:
            for p in ("/usr/local/bin/uvx", os.path.expanduser("~/.local/bin/uvx")):
                if os.path.isfile(p):
                    uvx_bin = p
                    break
    if not uvx_bin:
        log("FAIL: uvx binary not found after installing uv")
        write_report()
        return 1
    uv_ver = subprocess.run([uvx_bin, "--version"], capture_output=True, text=True)
    log(f"uvx: {uvx_bin} | {uv_ver.stdout.strip() or uv_ver.stderr.strip()}")

    # 5. Run exact conversion command (ONE attempt, no litert-torch override, no patching, no retry)
    env = os.environ.copy()
    env["TMPDIR"] = WORK_DIR
    env["TEMP"] = WORK_DIR
    env["TMP"] = WORK_DIR
    env["UV_CACHE_DIR"] = os.path.join(WORK_DIR, "uv_cache")
    env["UV_TOOL_DIR"] = os.path.join(WORK_DIR, "uv_tools")
    env["HF_HOME"] = os.path.join(WORK_DIR, "hf_home")
    env["XDG_CACHE_HOME"] = os.path.join(WORK_DIR, "xdg_cache")
    env["PIP_CACHE_DIR"] = os.path.join(WORK_DIR, "pip_cache")
    env["PYTHONUNBUFFERED"] = "1"
    for key in ("TMPDIR", "UV_CACHE_DIR", "UV_TOOL_DIR", "HF_HOME", "XDG_CACHE_HOME", "PIP_CACHE_DIR"):
        os.makedirs(env[key], exist_ok=True)

    cmd = [uvx_bin, "hf-to-litertlm==0.1.3", model_dir]
    log("\n--- RUNNING CONVERSION ---")
    log("CMD: " + " ".join(cmd))
    t_cmd = time.time()

    all_out_lines = []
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
        print(stripped, flush=True)
        all_out_lines.append(stripped)
    rc = proc.wait()
    elapsed = time.time() - t_cmd
    log(f"\nCONVERSION EXIT: rc={rc} elapsed={elapsed:.1f}s ({len(all_out_lines)} output lines)")

    # 6. Collect only .litertlm files into /kaggle/working
    found_litertlm = []
    for root, _, files in os.walk(WORK_DIR):
        for fname in sorted(files):
            if fname.endswith(".litertlm"):
                src = os.path.join(root, fname)
                dst = os.path.join(SAVE_DIR, fname)
                if os.path.abspath(src) != os.path.abspath(dst):
                    if os.path.exists(dst):
                        base, ext = os.path.splitext(fname)
                        idx = 1
                        while os.path.exists(os.path.join(SAVE_DIR, f"{base}_{idx}{ext}")):
                            idx += 1
                        dst = os.path.join(SAVE_DIR, f"{base}_{idx}{ext}")
                    shutil.copy2(src, dst)
                found_litertlm.append(dst)

    # Also check if any .litertlm landed directly in /kaggle/working
    for fname in sorted(os.listdir(SAVE_DIR)):
        fp = os.path.join(SAVE_DIR, fname)
        if fname.endswith(".litertlm") and fp not in found_litertlm and os.path.isfile(fp):
            found_litertlm.append(fp)

    log("\n--- FREE RAM AFTER ---")
    log(subprocess.run(["free", "-h"], capture_output=True, text=True).stdout.strip())

    # 7. Check result & write final summary
    fail_lines = [l for l in all_out_lines if "FAIL" in l]
    check_lines = [
        l for l in all_out_lines
        if any(k in l for k in ("PASS", "CHECK", "OK", "VERIFY", "SIZE", "SAVED", "WROTE", "OUT"))
    ]

    if rc != 0 or not found_litertlm:
        log("\n--- FAILURE SUMMARY ---")
        if fail_lines:
            for fl in fail_lines:
                log(f"FAIL_LINE: {fl}")
        else:
            log(f"FAIL: rc={rc}, litertlm_files={len(found_litertlm)} (no literal 'FAIL' line emitted)")
        log("\n--- LAST 30 LOG LINES ---")
        for tail_line in all_out_lines[-30:]:
            log(tail_line)
        log(f"\nTotal runtime: {time.time() - t_start:.1f}s")
        write_report()
        return rc if rc != 0 else 1

    log("\n--- SUCCESS SUMMARY ---")
    for fp in found_litertlm:
        size_b = os.path.getsize(fp)
        digest = sha256_file(fp)
        log(f"FILE: {fp}")
        log(f"SIZE: {size_b} bytes ({size_b / (1024**3):.3f} GiB / {size_b / (1024**2):.1f} MB)")
        log(f"SHA256: {digest}")
    if check_lines:
        log("\n--- TOOL CHECK LINES (last 20) ---")
        for cl in check_lines[-20:]:
            log(cl)
    log("\n--- LAST 30 LOG LINES ---")
    for tail_line in all_out_lines[-30:]:
        log(tail_line)
    log(f"\nTotal runtime: {time.time() - t_start:.1f}s")
    write_report()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
