"""Local HTTP server, API proxy, and engine manager for J.A.R.V.I.S Eval Bench (http://127.0.0.1:8090)."""
import ctypes
import functools
import http.server
import json
import os
import subprocess
import threading
import time
import urllib.error
import urllib.request

ROOT = os.path.dirname(os.path.abspath(__file__))
BRAIN = os.path.normpath(os.path.join(ROOT, ".."))
SYS_PROMPT = os.path.join(BRAIN, "spec", "system_prompt.txt")
LITERT_BIN = r"C:\Users\abhijeet\.local\bin\litert-lm.exe"
LITERT_HOME = os.path.join(ROOT, "litert_home")
LITERT_MODEL_FILE = os.path.join(BRAIN, "litertlm", "lora_adapter_int4.litertlm")
LLAMA_BIN = os.path.join(ROOT, "llama", "llama-server.exe")
GGUF_MODEL_FILE = os.path.join(BRAIN, "test_model", "jarvis_pilot_Q4_K_M.gguf")

ENGINES = {
    "litert": {
        "id": "litert",
        "label": "LiteRT-LM",
        "port": 9379,
        "model_id": "jarvis-pilot-litertlm",
        "model_file": "lora_adapter_int4.litertlm",
        "model_path": LITERT_MODEL_FILE,
        "size_label": "2.46 GB",
        "endpoint": "http://127.0.0.1:9379/v1/chat/completions",
        "health_url": "http://127.0.0.1:9379/v1/models",
        "backend_tag": "LiteRT-LM :9379",
        "context": 2048,
    },
    "gguf": {
        "id": "gguf",
        "label": "GGUF",
        "port": 8080,
        "model_id": "jarvis_pilot_Q4_K_M.gguf",
        "model_file": "jarvis_pilot_Q4_K_M.gguf",
        "model_path": GGUF_MODEL_FILE,
        "size_label": "3.18 GB",
        "endpoint": "http://127.0.0.1:8080/v1/chat/completions",
        "health_url": "http://127.0.0.1:8080/health",
        "backend_tag": "GGUF :8080",
        "context": 1024,
    },
}

_state_lock = threading.Lock()
_active_engine = "litert"
_engine_procs = {}
_switching = False
_last_error = ""


class MEMORYSTATUSEX(ctypes.Structure):
    _fields_ = [
        ("dwLength", ctypes.c_ulong),
        ("dwMemoryLoad", ctypes.c_ulong),
        ("ullTotalPhys", ctypes.c_ulonglong),
        ("ullAvailPhys", ctypes.c_ulonglong),
        ("ullTotalPageFile", ctypes.c_ulonglong),
        ("ullAvailPageFile", ctypes.c_ulonglong),
        ("ullTotalVirtual", ctypes.c_ulonglong),
        ("ullAvailVirtual", ctypes.c_ulonglong),
        ("ullAvailExtendedVirtual", ctypes.c_ulonglong),
    ]


def get_ram_info():
    try:
        st = MEMORYSTATUSEX()
        st.dwLength = ctypes.sizeof(MEMORYSTATUSEX)
        ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(st))
        return {
            "total_gb": round(st.ullTotalPhys / (1024 ** 3), 2),
            "avail_gb": round(st.ullAvailPhys / (1024 ** 3), 2),
            "used_pct": int(st.dwMemoryLoad),
        }
    except Exception:
        return {"total_gb": 0, "avail_gb": 0, "used_pct": 0}


def probe_url(url, timeout=1.2):
    try:
        req = urllib.request.Request(url, method="GET")
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status == 200
    except Exception:
        return False


def stop_engine(engine_id):
    proc = _engine_procs.pop(engine_id, None)
    if proc and proc.poll() is None:
        try:
            proc.terminate()
            proc.wait(timeout=5)
        except Exception:
            try:
                proc.kill()
            except Exception:
                pass
    # Ensure orphaned child binaries are closed cleanly on Windows
    exe = "litert-lm.exe" if engine_id == "litert" else "llama-server.exe"
    subprocess.run(
        ["taskkill", "/F", "/IM", exe, "/T"],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )


def start_engine(engine_id):
    global _active_engine, _last_error
    cfg = ENGINES[engine_id]
    if not os.path.isfile(cfg["model_path"]):
        _last_error = f"Model file not found: {cfg['model_path']}"
        return False

    env = os.environ.copy()
    if engine_id == "litert":
        if not os.path.isfile(LITERT_BIN):
            _last_error = f"litert-lm binary not found: {LITERT_BIN}"
            return False
        env["LITERT_LM_DIR"] = LITERT_HOME
        cmd = [
            LITERT_BIN, "serve",
            "--host", "127.0.0.1",
            "--port", str(cfg["port"]),
            "--cors-origin", "http://127.0.0.1:8090",
        ]
        log_path = os.path.join(ROOT, "litert_serve.log")
    else:
        if not os.path.isfile(LLAMA_BIN):
            _last_error = f"llama-server binary not found: {LLAMA_BIN}"
            return False
        cmd = [
            LLAMA_BIN,
            "-m", cfg["model_path"],
            "--host", "127.0.0.1",
            "--port", str(cfg["port"]),
            "-c", str(cfg["context"]),
            "-t", "4",
            "--jinja",
        ]
        log_path = os.path.join(ROOT, "llama_serve.log")

    log_fh = open(log_path, "w", encoding="utf-8", buffering=1)
    proc = subprocess.Popen(
        cmd,
        env=env,
        stdout=log_fh,
        stderr=subprocess.STDOUT,
        creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
    )
    _engine_procs[engine_id] = proc
    _active_engine = engine_id
    _last_error = ""
    return True


def switch_engine_async(target_id):
    global _switching, _last_error
    with _state_lock:
        if _switching:
            return False, "Switch already in progress"
        if target_id not in ENGINES:
            return False, f"Unknown engine: {target_id}"
        _switching = True

    def worker():
        global _switching, _last_error
        try:
            other = "gguf" if target_id == "litert" else "litert"
            stop_engine(other)
            if not probe_url(ENGINES[target_id]["health_url"], timeout=1.0):
                stop_engine(target_id)
                time.sleep(0.5)
                ok = start_engine(target_id)
                if not ok:
                    return
                # Wait up to 45s for server readiness
                deadline = time.time() + 45
                while time.time() < deadline:
                    if probe_url(ENGINES[target_id]["health_url"], timeout=1.0):
                        break
                    proc = _engine_procs.get(target_id)
                    if proc and proc.poll() is not None:
                        _last_error = f"{ENGINES[target_id]['label']} exited with code {proc.returncode}"
                        break
                    time.sleep(0.8)
            else:
                global _active_engine
                _active_engine = target_id
        except Exception as e:
            _last_error = str(e)
        finally:
            with _state_lock:
                _switching = False

    threading.Thread(target=worker, daemon=True).start()
    return True, "Switching"


def build_status():
    statuses = {}
    for eid, cfg in ENGINES.items():
        statuses[eid] = {
            **cfg,
            "exists": os.path.isfile(cfg["model_path"]),
            "online": probe_url(cfg["health_url"], timeout=0.8),
            "size_bytes": os.path.getsize(cfg["model_path"]) if os.path.isfile(cfg["model_path"]) else 0,
        }
    return {
        "active": _active_engine,
        "switching": _switching,
        "last_error": _last_error,
        "ram": get_ram_info(),
        "engines": statuses,
    }


class Handler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, format, *args):
        # Suppress noisy polling logs for /api/status
        if self.path == "/api/status":
            return
        super().log_message(format, *args)

    def send_json(self, code, payload):
        data = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == "/system_prompt.txt":
            with open(SYS_PROMPT, "rb") as f:
                data = f.read()
            self.send_response(200)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return
        if self.path == "/api/status":
            self.send_json(200, build_status())
            return
        return super().do_GET()

    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length > 0 else b"{}"
        try:
            body = json.loads(raw.decode("utf-8"))
        except Exception as e:
            self.send_json(400, {"error": f"Invalid JSON: {e}"})
            return

        if self.path == "/api/switch":
            target = body.get("engine", "litert")
            ok, msg = switch_engine_async(target)
            self.send_json(200 if ok else 409, {"ok": ok, "message": msg, "target": target})
            return

        if self.path == "/api/chat":
            eid = body.get("engine") or _active_engine
            if eid not in ENGINES:
                self.send_json(400, {"error": f"Unknown engine: {eid}"})
                return
            cfg = ENGINES[eid]
            messages = body.get("messages", [])
            temperature = float(body.get("temperature", 0.0))
            max_tokens = int(body.get("max_tokens", 96))

            payload = {
                "messages": messages,
                "temperature": temperature,
            }
            if eid == "litert":
                payload["model"] = cfg["model_id"]
                payload["max_completion_tokens"] = max_tokens
                payload["stream"] = False
            else:
                payload["max_tokens"] = max_tokens
                payload["stop"] = ["<turn|>", "\n"]

            t0 = time.perf_counter()
            try:
                req = urllib.request.Request(
                    cfg["endpoint"],
                    data=json.dumps(payload).encode("utf-8"),
                    headers={"Content-Type": "application/json"},
                    method="POST",
                )
                with urllib.request.urlopen(req, timeout=180) as resp:
                    resp_data = json.loads(resp.read().decode("utf-8"))
                ms = round((time.perf_counter() - t0) * 1000)
                content = (resp_data.get("choices") or [{}])[0].get("message", {}).get("content") or ""
                content = content.strip()
                usage = resp_data.get("usage") or {}
                comp_toks = usage.get("completion_tokens") or max(1, len(content.split()))
                timings = resp_data.get("timings") or {}
                pred_ms = timings.get("predicted_ms") or ms
                tps = round(comp_toks / max(0.001, pred_ms / 1000.0), 1)
                self.send_json(200, {
                    "engine": eid,
                    "backend": cfg["backend_tag"],
                    "raw": content,
                    "ms": ms,
                    "tokens": comp_toks,
                    "tps": tps,
                })
            except urllib.error.HTTPError as e:
                err_txt = e.read().decode("utf-8", errors="replace")[:500]
                self.send_json(502, {"error": f"{cfg['label']} HTTP {e.code}: {err_txt}"})
            except Exception as e:
                self.send_json(502, {"error": f"{cfg['label']} unavailable: {e}"})
            return

        self.send_json(404, {"error": "Not found"})


if __name__ == "__main__":
    # Auto-launch LiteRT-LM if neither server is currently online
    if probe_url(ENGINES["litert"]["health_url"], timeout=0.6):
        _active_engine = "litert"
    elif probe_url(ENGINES["gguf"]["health_url"], timeout=0.6):
        _active_engine = "gguf"
    else:
        switch_engine_async("litert")

    h = functools.partial(Handler, directory=ROOT)
    srv = http.server.ThreadingHTTPServer(("127.0.0.1", 8090), h)
    print("J.A.R.V.I.S Eval Bench running at http://127.0.0.1:8090", flush=True)
    try:
        srv.serve_forever()
    finally:
        for eid in list(_engine_procs):
            stop_engine(eid)
