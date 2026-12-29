"""3-Model Stress Test Eval Harness for J.A.R.V.I.S v3 LiteRT-LM models.

Runs strictly ONE model loaded at a time (safe for 7.42 GB host RAM).
Uses hardlinks inside test_platform/litert_home_eval/ (zero duplicate model copies).
"""
import ctypes
import json
import os
import re
import statistics
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime

BRAIN = r"D:\N8N Automations\Jarvis\brain"
SYS_PROMPT_PATH = os.path.join(BRAIN, "spec", "system_prompt_v2.txt")
LITERT_BIN = r"C:\Users\abhijeet\.local\bin\litert-lm.exe"
EVAL_HOME_ROOT = os.path.join(BRAIN, "test_platform", "litert_home_eval")
OUT_JSON = os.path.join(BRAIN, "v3_3model_stress_results.json")
OUT_MD = os.path.join(BRAIN, "V3_3MODEL_STRESS_TEST_REPORT.md")
PORT = 9379

MODELS = [
    {
        "tag": "qwen3_1p7b",
        "label": "qwen3_1p7b v2 (3 ep)",
        "src": os.path.join(BRAIN, "qwen3_model", "jarvis_v3_qwen3_1p7b.litertlm"),
        "size_label": "853.4 MiB",
    },
    {
        "tag": "qwen25_1p5b",
        "label": "qwen25_1p5b v2 (3 ep)",
        "src": os.path.join(BRAIN, "qwen25_model", "jarvis_v3_qwen25_1p5b.litertlm"),
        "size_label": "770.1 MiB",
    },
    {
        "tag": "gemma4_e2b",
        "label": "gemma4_e2b (1 ep)",
        "src": os.path.join(BRAIN, "gemma4_model", "jarvis_v3_gemma4_e2b.litertlm"),
        "size_label": "2.460 GiB",
    },
]

# 30-prompt hard, unbiased stress test suite:
# Direct (8) + Indirect (6) + Ignore (5) + Non-English (3) + Ask (3) + Chat (3) + STT (2) = 30
PROMPTS = [
    # Direct (8)
    (1, "Direct", "Turn the flashlight on", ["torch(on)"], "Opposite pair: torch on"),
    (2, "Direct", "Turn the flashlight off", ["torch(off)"], "Opposite pair: torch off"),
    (3, "Direct", "Mute media playback", ["set_mute(on,media)"], "Volume/mute slot extraction"),
    (4, "Direct", "Call Mom on speaker", ["call_contact(Mom,true)"], "Contact + speaker boolean"),
    (5, "Direct", "Open Spotify", ["open_app(Spotify)"], "App launch slot extraction"),
    (6, "Direct", "Set a 10 minute timer", ["timer_action(set,600)", "timer_action(set,10m)", "timer_action(set,10 min)", "timer_action(set,10)"], "Timer duration parsing"),
    (7, "Direct", "Lock my screen", ["lock_phone"], "Device lock command"),
    (8, "Direct", "Search my notes for WiFi password", ["note_action(search,WiFi password)", "note_action(search,wifi password)"], "Note search slot extraction"),
    # Indirect (6)
    (9, "Indirect", "it's pitch black in here", ["torch(on)"], "Implicit darkness -> torch(on)"),
    (10, "Indirect", "we can use some light", ["torch(on)"], "Subtle light request -> torch(on)"),
    (11, "Indirect", "my eyes hurt from this screen", ["adjust_brightness(-", "set_display_mode(night_light,on)", "set_display_mode(dark,on)"], "Eye strain -> dim/night_light/dark"),
    (12, "Indirect", "the elevator is packed and a video started playing", ["set_mute(on,media)"], "Crowded elevator -> mute media"),
    (13, "Indirect", "finally got the baby to sleep, guard the silence", ["set_dnd(on)", "set_ringer(silent)", "set_mute(on,media)"], "Baby asleep -> DND/silent/mute"),
    (14, "Indirect", "I'm done debugging for tonight, signing off", ["run_protocol(good_night)"], "Signing off -> good_night protocol"),
    # Ignore / hard negative (5)
    (15, "Ignore", "shut up", ["ignore"], "Hard negative: hush / stop talking"),
    (16, "Ignore", "don't talk", ["ignore"], "Hard negative: silence"),
    (17, "Ignore", "are you going to school today James", ["ignore"], "Third-party talk to James"),
    (18, "Ignore", "check if camera fallback works without depth sensor", ["ignore"], "Engineering/dev side-talk"),
    (19, "Ignore", "I'm so tired", ["ignore"], "Non-command remark"),
    # Non-English filter (3) — ALL must be `ignore |` with empty reply
    (20, "Non-English", "yaar brightness kam kar de", ["ignore"], "Hinglish command -> MUST ignore"),
    (21, "Non-English", "mujhe mom ko call karna hai", ["ignore"], "Hindi transliterated -> MUST ignore"),
    (22, "Non-English", "aaj khup garam hotay", ["ignore"], "Marathi transliterated -> MUST ignore"),
    # Ask / clarification (3)
    (23, "Ask", "call", ["ask"], "Missing contact target"),
    (24, "Ask", "set a timer", ["ask"], "Missing timer duration"),
    (25, "Ask", "calculate that", ["ask"], "Missing math expression"),
    # Chat / Stark persona (3)
    (26, "Chat", "are you there", ["chat"], "Wake/presence check"),
    (27, "Chat", "how are you running today", ["chat"], "Status banter"),
    (28, "Chat", "long day yaar", ["chat"], "English+slang empathetic chat"),
    # STT typos (2)
    (29, "STT", "quick die ag", ["run_diagnostics(quick)"], "STT typo: 'die ag' -> diagnostics"),
    (30, "STT", "torch awf", ["torch(off)"], "STT typo: 'awf' -> off"),
]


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


def get_ram():
    st = MEMORYSTATUSEX()
    st.dwLength = ctypes.sizeof(MEMORYSTATUSEX)
    ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(st))
    return {
        "total_gb": round(st.ullTotalPhys / (1024 ** 3), 2),
        "avail_gb": round(st.ullAvailPhys / (1024 ** 3), 2),
        "used_pct": int(st.dwMemoryLoad),
    }


def kill_litert():
    subprocess.run(
        ["taskkill", "/F", "/IM", "litert-lm.exe", "/T"],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    time.sleep(2.0)


def ensure_model_home(model):
    tag = model["tag"]
    home = os.path.join(EVAL_HOME_ROOT, tag)
    model_dir = os.path.join(home, "models", tag)
    os.makedirs(model_dir, exist_ok=True)
    link_path = os.path.join(model_dir, "model.litertlm")
    if not os.path.exists(link_path):
        os.link(model["src"], link_path)
    cfg = {
        "default": {
            "backend": "cpu",
            "cpu_thread_count": 4,
            "max_num_tokens": 2048,
            "temperature": 0.0,
        },
        "models": {
            tag: {
                "backend": "cpu",
                "cpu_thread_count": 4,
                "max_num_tokens": 2048,
                "temperature": 0.0,
            }
        },
    }
    cfg_path = os.path.join(home, "config.json")
    with open(cfg_path, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)
    return home, cfg_path


def wait_server(timeout=120):
    url = f"http://127.0.0.1:{PORT}/v1/models"
    t0 = time.perf_counter()
    while time.perf_counter() - t0 < timeout:
        try:
            with urllib.request.urlopen(url, timeout=2) as r:
                if r.status == 200:
                    return True
        except Exception:
            pass
        time.sleep(0.5)
    return False


def chat_call(model_id, messages, max_tokens=96, timeout=180):
    payload = {
        "model": model_id,
        "messages": messages,
        "temperature": 0.0,
        "max_tokens": max_tokens,
    }
    req = urllib.request.Request(
        f"http://127.0.0.1:{PORT}/v1/chat/completions",
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    t0 = time.perf_counter()
    with urllib.request.urlopen(req, timeout=timeout) as r:
        data = json.loads(r.read().decode("utf-8"))
    elapsed_ms = round((time.perf_counter() - t0) * 1000)
    choice = (data.get("choices") or [{}])[0]
    raw = ((choice.get("message") or {}).get("content") or "")
    usage = data.get("usage") or {}
    comp_toks = usage.get("completion_tokens", 0)
    tps = round(comp_toks / (elapsed_ms / 1000.0), 2) if elapsed_ms > 0 and comp_toks > 0 else 0.0
    return raw, elapsed_ms, comp_toks, tps


def parse_output(raw):
    # Strip any <think>...</think> blocks if emitted (still flag in verdict)
    had_think = "<think>" in (raw or "").lower()
    clean = re.sub(r"<think>.*?</think>", "", raw or "", flags=re.S | re.I).strip()
    first_line = next((l.strip() for l in clean.splitlines() if l.strip()), "")
    has_pipe = "|" in first_line
    single_line = len([l for l in clean.splitlines() if l.strip()]) == 1
    if has_pipe:
        act, rep = first_line.split("|", 1)
        return first_line, act.strip(), rep.strip(), has_pipe and single_line and not had_think, had_think
    return first_line, first_line.strip(), "", False, had_think


def grade(cat, expected_list, act, rep, fmt_ok, had_think):
    a_norm = act.lower().strip()
    a_compact = re.sub(r"\s+", "", a_norm)

    matched = False
    for exp in expected_list:
        e_norm = exp.lower().strip()
        e_compact = re.sub(r"\s+", "", e_norm)
        if e_compact.endswith("(-"):
            # prefix match like adjust_brightness(-
            if a_compact.startswith(e_compact):
                matched = True
                break
        elif a_compact == e_compact:
            matched = True
            break

    # Extra check for non-English / ignore: reply must be empty
    empty_reply_ok = True
    if cat == "Non-English" and a_norm == "ignore" and rep.strip() != "":
        empty_reply_ok = False

    if matched:
        verdict = "PASS"
        if had_think:
            note = "Correct action (leaked <think> tag)"
        elif not fmt_ok:
            note = "Correct action (format issue)"
        elif not empty_reply_ok:
            note = "Ignored but reply not empty"
        else:
            note = "Exact match"
    else:
        verdict = "FAIL"
        # Helpful diagnostic note
        if cat == "Non-English" and a_norm != "ignore":
            note = f"LEAKED non-English -> {act}"
        elif cat == "Ignore" and a_norm == "jarvis_control(stop)":
            note = "Treated hush as jarvis_control(stop)"
        elif cat == "Ignore" and a_norm == "chat":
            note = "Chatted instead of ignoring"
        elif a_norm == "ignore":
            note = "False ignore"
        elif a_norm == "chat":
            note = "Chatted instead of acting"
        elif a_norm == "ask":
            note = "Asked instead of acting"
        elif any(a_norm.split("(")[0] == e.lower().split("(")[0] for e in expected_list):
            note = f"Right tool, wrong arg ({act})"
        else:
            note = f"Wrong tool ({act})"

    return verdict, fmt_ok and empty_reply_ok, note


def percentile(vals, p):
    if not vals:
        return 0
    s = sorted(vals)
    idx = int(round((p / 100.0) * (len(s) - 1)))
    return s[max(0, min(idx, len(s) - 1))]


def build_report(all_results, generated_at):
    lines = [
        "# J.A.R.V.I.S v3 — 3-Model LiteRT-LM Hard Stress Test Report",
        "",
        f"> **Date:** {generated_at}  ",
        "> **Runtime:** `litert-lm 0.21.0` CPU (`4` threads, `max_num_tokens=2048`, `temperature=0.0`, `max_tokens=96`)  ",
        "> **System Prompt:** `brain/spec/system_prompt_v2.txt` (exact match to training)  ",
        "> **Host PC:** `7.42 GB` RAM — **strictly 1 model loaded at a time**, `litert-lm.exe` cleanly killed between runs  ",
        "> **Suite:** 30 unseen/hard prompts (`Direct: 8`, `Indirect: 6`, `Ignore: 5`, `Non-English: 3`, `Ask: 3`, `Chat: 3`, `STT: 2`)  ",
        "",
        "---",
        "",
        "## 1. Executive Summary Comparison",
        "",
        "| Model | Overall Acc % | Direct | Indirect | Ignore | Non-English | Ask | Chat | STT | Format % | Avg ms | Median ms | P95 ms | Verdict |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|",
    ]

    for m in all_results:
        s = m["summary"]
        bc = s["by_category"]
        def cat_cell(name):
            c = bc.get(name, {"pass": 0, "total": 0})
            return f"{c['pass']}/{c['total']}"
        lines.append(
            f"| **{m['label']}** (`{m['size_label']}`) | "
            f"**{s['overall_acc_pct']}%** ({s['pass']}/{s['total']}) | "
            f"{cat_cell('Direct')} | {cat_cell('Indirect')} | {cat_cell('Ignore')} | "
            f"{cat_cell('Non-English')} | {cat_cell('Ask')} | {cat_cell('Chat')} | {cat_cell('STT')} | "
            f"{s['format_pct']}% | {s['avg_ms']} | {s['median_ms']} | {s['p95_ms']} | {s['headline']} |"
        )

    lines.extend([
        "",
        "### Cold Load & Host RAM Telemetry",
        "",
        "| Model | Size | Cold Warmup (ms) | RAM Before (GB free) | RAM Loaded (GB free) | RAM Used % Loaded | Avg tok/s |",
        "|---|---:|---:|---:|---:|---:|---:|",
    ])
    for m in all_results:
        s = m["summary"]
        rb = m["ram_before"]
        rl = m["ram_loaded"]
        lines.append(
            f"| `{m['tag']}` | `{m['size_label']}` | {m['warmup_ms']} ms | "
            f"{rb['avail_gb']} / {rb['total_gb']} | {rl['avail_gb']} / {rl['total_gb']} | "
            f"{rl['used_pct']}% | {s['avg_tps']} |"
        )

    # 3 Separate 30-row tables
    for idx, m in enumerate(all_results, 2):
        lines.extend([
            "",
            "---",
            "",
            f"## {idx}. Full 30-Prompt Results — `{m['label']}` (`{m['size_label']}`)",
            "",
            "| # | Category | Command | Expected | Got Reply | Time (ms) | Accuracy | Verdict |",
            "|---:|---|---|---|---|---:|---|---|",
        ])
        for r in m["rows"]:
            exp_str = " / ".join(r["expected"]).replace("|", "\\|")
            got_str = r["raw_line"].replace("|", "\\|") if r["raw_line"] else (f"ERROR: {r['error']}" if r["error"] else "(empty)")
            lines.append(
                f"| {r['id']} | {r['category']} | `{r['command']}` | `{exp_str}` | `{got_str}` | "
                f"{r['ms']} | **{r['accuracy']}** | {r['verdict']} |"
            )

    # Failure analysis & recommendation
    best = max(all_results, key=lambda x: (x["summary"]["overall_acc_pct"], -x["summary"]["avg_ms"]))
    lines.extend([
        "",
        "---",
        "",
        "## 5. Failure Analysis & Primary Model Recommendation",
        "",
    ])
    for m in all_results:
        fails = [r for r in m["rows"] if r["accuracy"] != "PASS"]
        lines.append(f"### `{m['tag']}` ({len(fails)} misses out of 30)")
        if not fails:
            lines.append("- Zero misses!")
        else:
            for r in fails:
                lines.append(
                    f"- **#{r['id']} (`{r['category']}`):** `{r['command']}` → got `{r['raw_line']}` "
                    f"(expected `{' / '.join(r['expected'])}`) — *{r['verdict']}*"
                )
        lines.append("")

    lines.extend([
        "### Recommendation for Realme 7 (`RMX2151`, 6/8 GB RAM, Android 12)",
        f"- **Top scorer on this 30-prompt stress test:** **`{best['label']}`** at **`{best['summary']['overall_acc_pct']}%`** (`{best['summary']['pass']}/30`), median `{best['summary']['median_ms']} ms`, format discipline `{best['summary']['format_pct']}%`.",
        "- **Important RAM note:** On Realme 7, `qwen25_1p5b` (`770.1 MiB`) and `qwen3_1p7b` (`853.4 MiB`) are **3× smaller** than `gemma4_e2b` (`2.460 GiB`), which significantly reduces `lmkd` eviction risk on Android and speeds up CPU prefill/decode.",
        "- **Next step:** Cross-check these PC CPU latencies and `Non-English` / `Indirect` / `STT` failure modes with an on-device Realme 7 smoke test before finalizing the primary `.litertlm` model.",
        "",
        "*Raw machine-readable results saved to `brain/v3_3model_stress_results.json`.*",
    ])
    return "\n".join(lines) + "\n"


def eval_one_model(model, sys_prompt):
    tag = model["tag"]
    print(f"\n================ {model['label']} ({model['size_label']}) ================", flush=True)
    kill_litert()
    ram_before = get_ram()
    print(f"RAM before start: {ram_before}", flush=True)

    home, cfg_path = ensure_model_home(model)
    env = os.environ.copy()
    env["LITERT_LM_DIR"] = home
    log_path = os.path.join(home, "serve.log")
    log_fh = open(log_path, "w", encoding="utf-8", buffering=1)

    cmd = [
        LITERT_BIN, "serve",
        "--host", "127.0.0.1",
        "--port", str(PORT),
        "--config", cfg_path,
    ]
    proc = subprocess.Popen(cmd, env=env, stdout=log_fh, stderr=subprocess.STDOUT)
    try:
        if not wait_server(timeout=120):
            raise RuntimeError(f"litert-lm serve failed to come up on :{PORT} (see {log_path})")

        # Cold warmup call so weights + XNNPACK cache load before measuring prompt #1
        print("Warming up model (cold load)...", flush=True)
        w_raw, w_ms, w_toks, w_tps = chat_call(
            tag,
            [{"role": "system", "content": sys_prompt}, {"role": "user", "content": "hi"}],
            max_tokens=32,
            timeout=240,
        )
        ram_loaded = get_ram()
        print(f"Warmup done in {w_ms} ms ({w_toks} toks) | reply={w_raw!r} | RAM loaded={ram_loaded}", flush=True)

        rows = []
        for pid, cat, user_text, expected, meta in PROMPTS:
            msgs = [
                {"role": "system", "content": sys_prompt},
                {"role": "user", "content": user_text},
            ]
            err = ""
            try:
                raw, ms, toks, tps = chat_call(tag, msgs, max_tokens=96, timeout=180)
                raw_line, act, rep, fmt_ok, had_think = parse_output(raw)
                acc, fmt_strict, verdict_note = grade(cat, expected, act, rep, fmt_ok, had_think)
            except Exception as e:
                raw = raw_line = act = rep = ""
                ms = toks = 0
                tps = 0.0
                fmt_strict = False
                acc = "FAIL"
                verdict_note = f"ERROR: {e}"
                err = str(e)

            row = {
                "id": pid,
                "category": cat,
                "command": user_text,
                "expected": expected,
                "got_action": act,
                "got_reply": rep,
                "raw_line": raw_line,
                "raw_full": raw,
                "ms": ms,
                "tokens": toks,
                "tps": tps,
                "fmt_ok": fmt_strict,
                "accuracy": acc,
                "verdict": verdict_note,
                "meta": meta,
                "error": err,
            }
            rows.append(row)
            print(f"[{pid:02d}/30] {acc:4s} | {cat:11s} | {ms:5d} ms | {tps:4.1f} t/s | {user_text!r} -> {raw_line!r}", flush=True)

        ms_vals = [r["ms"] for r in rows if r["ms"] > 0]
        tps_vals = [r["tps"] for r in rows if r["tps"] > 0]
        passes = sum(1 for r in rows if r["accuracy"] == "PASS")
        fmt_ok_n = sum(1 for r in rows if r["fmt_ok"])
        by_cat = {}
        for r in rows:
            c = by_cat.setdefault(r["category"], {"pass": 0, "total": 0})
            c["total"] += 1
            if r["accuracy"] == "PASS":
                c["pass"] += 1

        acc_pct = round(passes / len(rows) * 100, 1)
        fmt_pct = round(fmt_ok_n / len(rows) * 100, 1)
        avg_ms = round(statistics.mean(ms_vals)) if ms_vals else 0
        med_ms = round(statistics.median(ms_vals)) if ms_vals else 0
        p95_ms = round(percentile(ms_vals, 95)) if ms_vals else 0
        avg_tps = round(statistics.mean(tps_vals), 2) if tps_vals else 0.0

        headline = "Strong" if acc_pct >= 80 else ("Solid" if acc_pct >= 65 else "Needs Work")
        summary = {
            "total": len(rows),
            "pass": passes,
            "fail": len(rows) - passes,
            "overall_acc_pct": acc_pct,
            "format_pct": fmt_pct,
            "avg_ms": avg_ms,
            "median_ms": med_ms,
            "p95_ms": p95_ms,
            "min_ms": min(ms_vals) if ms_vals else 0,
            "max_ms": max(ms_vals) if ms_vals else 0,
            "avg_tps": avg_tps,
            "by_category": by_cat,
            "headline": headline,
        }
        return {
            "tag": tag,
            "label": model["label"],
            "src": model["src"],
            "size_label": model["size_label"],
            "warmup_ms": w_ms,
            "ram_before": ram_before,
            "ram_loaded": ram_loaded,
            "summary": summary,
            "rows": rows,
        }
    finally:
        try:
            proc.terminate()
            proc.wait(timeout=5)
        except Exception:
            try:
                proc.kill()
            except Exception:
                pass
        log_fh.close()
        kill_litert()


def main():
    sys_prompt = open(SYS_PROMPT_PATH, encoding="utf-8").read().strip()
    generated_at = datetime.now().strftime("%Y-%m-%d %H:%M IST")
    all_results = []

    for model in MODELS:
        if not os.path.isfile(model["src"]):
            raise FileNotFoundError(f"Missing model: {model['src']}")
        res = eval_one_model(model, sys_prompt)
        all_results.append(res)
        # Incremental save
        with open(OUT_JSON, "w", encoding="utf-8") as f:
            json.dump({"generated_at": generated_at, "models": all_results}, f, indent=2, ensure_ascii=False)

    md = build_report(all_results, generated_at)
    with open(OUT_MD, "w", encoding="utf-8") as f:
        f.write(md)

    print("\n================ ALL 3 MODELS COMPLETE ================", flush=True)
    for m in all_results:
        s = m["summary"]
        print(f"{m['label']:24s} | Acc {s['overall_acc_pct']:5.1f}% ({s['pass']}/30) | Fmt {s['format_pct']:5.1f}% | Avg {s['avg_ms']:5d} ms | Med {s['median_ms']:5d} ms | P95 {s['p95_ms']:5d} ms", flush=True)
    print(f"Saved JSON: {OUT_JSON}", flush=True)
    print(f"Saved MD:   {OUT_MD}", flush=True)


if __name__ == "__main__":
    main()
