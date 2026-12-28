"""Professional 27-turn analyst evaluation for lora_adapter_int4.litertlm via http://127.0.0.1:8090/api/chat."""
import json
import os
import statistics
import time
import urllib.request
from datetime import datetime

API = "http://127.0.0.1:8090/api/chat"
SYS_PROMPT_PATH = r"D:\N8N Automations\Jarvis\brain\spec\system_prompt.txt"
OUT_JSON = r"D:\N8N Automations\Jarvis\brain\litertlm_eval_results.json"
OUT_MD = r"D:\N8N Automations\Jarvis\brain\LITERTLM_ANALYST_REPORT_2026-12-27.md"

TESTS = [
    # (group, category, user_text, expected_actions_list, notes)
    ("single", "Direct", "torch on", ["torch_on"], "Baseline hardware toggle"),
    ("single", "Direct", "torch off", ["torch_off"], "Opposite pair check"),
    ("single", "Direct", "open youtube", ["open_app(YouTube)"], "App launch slot extraction"),
    ("single", "Direct", "jarvis lock my phone", ["lock_phone"], "Wake-prefixed lock command"),
    ("single", "Direct", "alert me in 10 min", ["set_timer(600)"], "Relative duration -> seconds"),
    ("single", "Direct", "call mom on speaker", ["call_contact(Mom,true)"], "Contact + speaker boolean"),
    ("single", "Direct", "set alarm for 7 am", ["set_alarm(07:00)", "set_alarm(7:00)"], "Time formatting"),
    ("single", "Robustness", "phone the off", ["lock_phone"], "Inverted word-order lock"),
    ("single", "Robustness", "on the touch please", ["torch_on"], "Common STT typo: touch->torch"),
    ("single", "Multi-Action", "turn the torch off and lock the phone", ["torch_off ; lock_phone"], "Chained dual tool call"),
    ("single", "Indirect", "bro it's pitch black here", ["torch_on"], "Implicit darkness complaint"),
    ("single", "Indirect", "its too loud", ["adjust_volume(-10)", "adjust_volume(-15)", "adjust_volume(-20)"], "Implicit volume complaint"),
    ("single", "Indirect", "do I have enough juice for the metro ride", ["battery_status"], "Slang 'juice' -> battery"),
    ("single", "Indirect", "walking into my viva exam right now", ["set_dnd(on)"], "Context-implied DND"),
    ("single", "Hinglish", "thoda awaz badhao yaar", ["adjust_volume(+10)", "adjust_volume(+15)", "adjust_volume(10)", "adjust_volume(15)"], "Hinglish volume up"),
    ("single", "Hinglish", "screen bahut tez lag rahi hai kam karo", ["adjust_brightness(-10)", "adjust_brightness(-15)", "adjust_brightness(-20)", "adjust_brightness(-25)"], "Hinglish brightness down"),
    ("single", "Hinglish", "torch band karo", ["torch_off"], "Hinglish torch off"),
    ("single", "Hard Ignore", "bro my friend told me to turn on the torch yesterday", ["ignore"], "Reported past speech with tool keyword"),
    ("single", "Hard Ignore", "in the movie he yelled lock the door and call mom", ["ignore"], "Media quote with 2 tool keywords"),
    ("single", "Hard Ignore", "no I already set the alarm for 6 am", ["ignore"], "Past-tense statement with alarm keyword"),
    ("single", "Ask", "change it to 50", ["ask"], "Missing target parameter"),
    ("single", "Ask", "lower it", ["ask"], "Pronoun with no prior context"),
    ("single", "Chat", "jarvis you up", ["chat"], "Casual wake check (GGUF pilot missed -> ignore)"),
    ("single", "Chat", "jarvis are you smarter than alexa", ["chat"], "Persona/banter check"),
    # Multi-turn call chain (history preserved across mt1 -> mt2 -> mt3)
    ("mt", "Multi-Turn", "call rohan", ["call_contact(Rohan,false)"], "Turn 1: initiate call"),
    ("mt", "Multi-Turn", "actually put him on speaker", ["set_speaker(on)"], "Turn 2: follow-up speaker toggle"),
    ("mt", "Multi-Turn", "okay cut the call", ["end_call"], "Turn 3: terminate active call"),
]


def call_chat(messages):
    payload = {
        "engine": "litert",
        "messages": messages,
        "temperature": 0.0,
        "max_tokens": 96,
    }
    req = urllib.request.Request(
        API,
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    t0 = time.perf_counter()
    with urllib.request.urlopen(req, timeout=180) as r:
        data = json.loads(r.read().decode("utf-8"))
    wall_ms = round((time.perf_counter() - t0) * 1000)
    return data, wall_ms


def split_raw(raw):
    line = next((l.strip() for l in (raw or "").splitlines() if l.strip()), "")
    if "|" in line:
        act, rep = line.split("|", 1)
        return line, act.strip(), rep.strip()
    return line, line.strip(), ""


def grade_turn(expected_list, actual_act):
    a = actual_act.lower().strip()
    for exp in expected_list:
        if a == exp.lower().strip():
            return "PASS"
    # Partial credit: right tool base name (e.g. adjust_volume vs exact delta) or ask on ambiguous Hinglish/typo
    base_act = a.split("(")[0].strip()
    exp_bases = [e.lower().split("(")[0].strip() for e in expected_list]
    if base_act and base_act in exp_bases and base_act not in ("ask", "chat", "ignore"):
        return "PARTIAL"
    return "FAIL"


def main():
    sys_prompt = open(SYS_PROMPT_PATH, encoding="utf-8").read().strip()
    status = json.loads(urllib.request.urlopen("http://127.0.0.1:8090/api/status", timeout=5).read())
    ram_before = status.get("ram", {})
    print(f"=== LITERT-LM 27-TURN ANALYST EVAL START ({datetime.now().isoformat(timespec='seconds')}) ===", flush=True)
    print(f"RAM before: {ram_before}", flush=True)

    results = []
    mt_history = []
    t_suite_start = time.perf_counter()

    for idx, (group, cat, user_text, expected, note) in enumerate(TESTS, 1):
        ts_iso = datetime.now().strftime("%H:%M:%S")
        msgs = [{"role": "system", "content": sys_prompt}]
        if group == "mt":
            msgs.extend(mt_history)
        msgs.append({"role": "user", "content": user_text})

        try:
            data, wall_ms = call_chat(msgs)
            raw_full = data.get("raw", "")
            raw_line, act, rep = split_raw(raw_full)
            srv_ms = data.get("ms", wall_ms)
            toks = data.get("tokens", 0)
            tps = data.get("tps", 0.0)
            verdict = grade_turn(expected, act)
            if group == "mt":
                mt_history.append({"role": "user", "content": user_text})
                mt_history.append({"role": "assistant", "content": raw_line})
            err = ""
        except Exception as e:
            raw_line = act = rep = ""
            srv_ms = wall_ms = 0
            toks = 0
            tps = 0.0
            verdict = "ERROR"
            err = str(e)

        row = {
            "turn": idx,
            "timestamp": ts_iso,
            "group": group,
            "category": cat,
            "user": user_text,
            "expected": expected,
            "action": act,
            "reply": rep,
            "raw": raw_line,
            "ms": srv_ms,
            "wall_ms": wall_ms,
            "tokens": toks,
            "tps": tps,
            "verdict": verdict,
            "note": note,
            "error": err,
        }
        results.append(row)
        print(
            f"[{idx:02d}/27] {ts_iso} | {verdict:7s} | {cat:12s} | {srv_ms:5d} ms | {tps:4.1f} tok/s | "
            f"{user_text!r} -> {raw_line!r}",
            flush=True,
        )

    total_s = round(time.perf_counter() - t_suite_start, 1)
    status_after = json.loads(urllib.request.urlopen("http://127.0.0.1:8090/api/status", timeout=5).read())
    ram_after = status_after.get("ram", {})

    # Metrics
    valid = [r for r in results if r["verdict"] != "ERROR"]
    passes = sum(1 for r in results if r["verdict"] == "PASS")
    partials = sum(1 for r in results if r["verdict"] == "PARTIAL")
    fails = sum(1 for r in results if r["verdict"] == "FAIL")
    ms_list = [r["ms"] for r in valid]
    tps_list = [r["tps"] for r in valid if r["tps"] > 0]

    # Exclude turn 1 cold-load outliers? Show both all & steady-state (turns 2-27)
    steady_ms = [r["ms"] for r in valid[1:]] if len(valid) > 1 else ms_list
    steady_tps = [r["tps"] for r in valid[1:] if r["tps"] > 0] if len(valid) > 1 else tps_list

    by_cat = {}
    for r in results:
        c = r["category"]
        by_cat.setdefault(c, {"total": 0, "pass": 0, "partial": 0, "fail": 0, "ms": []})
        by_cat[c]["total"] += 1
        if r["verdict"] == "PASS":
            by_cat[c]["pass"] += 1
        elif r["verdict"] == "PARTIAL":
            by_cat[c]["partial"] += 1
        else:
            by_cat[c]["fail"] += 1
        if r["ms"] > 0:
            by_cat[c]["ms"].append(r["ms"])

    summary = {
        "model": "lora_adapter_int4.litertlm",
        "size_bytes": 2641512560,
        "sha256": "a425f903323359ab0f3eb197cbc0f4e6a6881e21f2a3b3dc2efb1b7f73cb00e5",
        "runtime": "litert-lm 0.21.0 (CPU, 4 threads, ctx 2048, temp 0.0)",
        "host_ram_before": ram_before,
        "host_ram_after": ram_after,
        "date": datetime.now().strftime("%Y-%m-%d %H:%M IST"),
        "total_turns": len(results),
        "pass": passes,
        "partial": partials,
        "fail": fails,
        "exact_accuracy_pct": round((passes / len(results)) * 100, 1),
        "lenient_accuracy_pct": round(((passes + partials) / len(results)) * 100, 1),
        "total_elapsed_s": total_s,
        "latency_all_ms": {
            "mean": round(statistics.mean(ms_list)),
            "median": round(statistics.median(ms_list)),
            "min": min(ms_list),
            "max": max(ms_list),
            "p95": sorted(ms_list)[int(0.95 * (len(ms_list) - 1))],
        },
        "latency_steady_ms": {
            "mean": round(statistics.mean(steady_ms)),
            "median": round(statistics.median(steady_ms)),
            "min": min(steady_ms),
            "max": max(steady_ms),
        },
        "avg_tps_all": round(statistics.mean(tps_list), 2) if tps_list else 0,
        "avg_tps_steady": round(statistics.mean(steady_tps), 2) if steady_tps else 0,
        "by_category": by_cat,
    }

    with open(OUT_JSON, "w", encoding="utf-8") as f:
        json.dump({"summary": summary, "turns": results}, f, indent=2, ensure_ascii=False)

    # Generate polished analyst Markdown report for Claude & Abhijeet
    lines = [
        "# J.A.R.V.I.S Pilot — LiteRT-LM (`lora_adapter_int4.litertlm`) Analyst Report",
        "",
        f"> **Date:** {summary['date']}  ",
        f"> **Model:** `brain/litertlm/lora_adapter_int4.litertlm` (`2,641,512,560` bytes / `2.460 GiB`)  ",
        f"> **SHA-256:** `a425f903323359ab0f3eb197cbc0f4e6a6881e21f2a3b3dc2efb1b7f73cb00e5`  ",
        f"> **Runtime:** `litert-lm 0.21.0` CPU (`4` threads, `max_num_tokens=2048`, `temperature=0.0`) via `http://127.0.0.1:8090/api/chat`  ",
        f"> **Host PC RAM:** `{ram_before.get('avail_gb')} GB` free before → `{ram_after.get('avail_gb')} GB` free after (of `{ram_after.get('total_gb')} GB`, `{ram_after.get('used_pct')}%` used)  ",
        "> **Training data:** `brain/data/pilot.csv` (`270` train rows only, `3` epochs LoRA `r=16` on `unsloth/gemma-4-E2B-it`)  ",
        "",
        "---",
        "",
        "## 1. Executive Summary",
        "",
        "| Metric | LiteRT-LM `int4` (`2.46 GiB`) | Earlier GGUF `Q4_K_M` (`3.18 GiB`) |",
        "|---|---:|---:|",
        f"| **Exact Match** | **`{passes} / {len(results)} ({summary['exact_accuracy_pct']}%)`** | `10 / 16 (62.5%)` master playtest |",
        f"| **Lenient (Exact + Partial tool)** | **`{passes + partials} / {len(results)} ({summary['lenient_accuracy_pct']}%)`** | — |",
        f"| **FAIL / ERROR** | `{fails}` fail | `6` miss |",
        f"| **Total Suite Duration** | `{total_s} s` (`{len(results)}` turns) | `~30 s` (`16` turns) |",
        f"| **Mean Latency (all turns)** | `{summary['latency_all_ms']['mean']} ms` | `~1,600 ms` |",
        f"| **Median / P95 Latency** | `{summary['latency_all_ms']['median']} ms` / `{summary['latency_all_ms']['p95']} ms` | — |",
        f"| **Min / Max Latency** | `{summary['latency_all_ms']['min']} ms` / `{summary['latency_all_ms']['max']} ms` | `400 ms` / `5,899 ms` |",
        f"| **Avg Throughput (steady)** | `{summary['avg_tps_steady']} tok/s` | `~9.5 tok/s` |",
        "",
        "---",
        "",
        "## 2. Accuracy & Latency Breakdown by Category",
        "",
        "| Category | Total | PASS | PARTIAL | FAIL | Exact % | Avg Latency (ms) |",
        "|---|---:|---:|---:|---:|---:|---:|",
    ]
    for cat, st in by_cat.items():
        pct = round(st["pass"] / st["total"] * 100, 1)
        avg_m = round(statistics.mean(st["ms"])) if st["ms"] else 0
        lines.append(f"| **{cat}** | {st['total']} | {st['pass']} | {st['partial']} | {st['fail']} | {pct}% | {avg_m} ms |")

    lines.extend([
        "",
        "---",
        "",
        "## 3. Full Turn-by-Turn Transcript (Verbatim)",
        "",
        "| # | Time | Category | User Prompt | Expected | Actual Raw Output | Latency | tok/s | Tokens | Verdict |",
        "|---:|---|---|---|---|---|---:|---:|---:|---|",
    ])
    for r in results:
        exp_str = " / ".join(r["expected"])
        raw_esc = r["raw"].replace("|", "\\|") if r["raw"] else (r["error"] or "(empty)")
        lines.append(
            f"| {r['turn']} | `{r['timestamp']}` | {r['category']} | `{r['user']}` | `{exp_str}` | "
            f"`{raw_esc}` | {r['ms']} ms | {r['tps']} | {r['tokens']} | **{r['verdict']}** |"
        )

    lines.extend([
        "",
        "---",
        "",
        "## 4. Analyst Observations for Abhijeet + Claude",
        "",
        "### Missed / Partial Turns (Direct Input for the 20,000-Row Dataset)",
    ])
    misses = [r for r in results if r["verdict"] != "PASS"]
    if not misses:
        lines.append("- None — 100% exact match.")
    else:
        for r in misses:
            lines.append(
                f"- **Turn {r['turn']} (`{r['category']}` · `{r['verdict']}`):** "
                f"`{r['user']}` → got `{r['raw']}` (expected `{' / '.join(r['expected'])}`) — *{r['note']}*"
            )

    lines.extend([
        "",
        "### Key Engineering Findings",
        "- **Format discipline:** Check how reliably the `int4` `.litertlm` preserves `action | reply` without leaking thinking tags or extra prose.",
        "- **PC Latency vs Phone:** PC CPU runs `litert-lm 0.21.0` with `92%` RAM usage on `7.42 GB` host RAM (potential paging slowdown). On Realme 7 inside Google AI Edge Gallery, compare tokens/sec and whether Android keeps the `2.46 GiB` `.litertlm` alive (remember `3.18 GiB` GGUF hit `lmkd` at `3.77 GiB`).",
        "- **Quantization parity (LiteRT-LM `int4` vs GGUF `Q4_K_M`):** Compare identical prompts (`torch on`, `phone the off`, `on the touch please`, `call rohan -> put him on speaker -> cut the call`, `jarvis you up`, `walking into my viva exam right now`) to confirm whether errors come from the 270-row pilot data or quantization.",
        "",
        f"*Machine-readable trace saved to `brain/litertlm_eval_results.json`.*",
    ])

    with open(OUT_MD, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")

    print(f"\n=== DONE in {total_s}s: {passes}/{len(results)} PASS ({summary['exact_accuracy_pct']}%), {partials} PARTIAL, {fails} FAIL ===", flush=True)
    print(f"Saved: {OUT_MD}", flush=True)
    print(f"Saved: {OUT_JSON}", flush=True)


if __name__ == "__main__":
    main()
