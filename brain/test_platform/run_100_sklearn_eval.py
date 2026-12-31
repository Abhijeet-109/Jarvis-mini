"""Hard 100-Command Valid Eval + Full scikit-learn Metrics for gemma4_ep2_masked.litertlm.

Tests strictly 1 model loaded at a time (safe for 7.42 GB host RAM).
Saves incremental JSON after every 10 prompts and writes a full Markdown + sklearn report.
"""
import collections
import ctypes
import json
import os
import re
import statistics
import subprocess
import sys
import time
import urllib.request
from datetime import datetime

from sklearn.metrics import (
    accuracy_score,
    classification_report,
    f1_score,
    precision_score,
    recall_score,
)

BRAIN = r"D:\N8N Automations\Jarvis\brain"
SYS_PROMPT_PATH = os.path.join(BRAIN, "spec", "system_prompt_v2.txt")
LITERT_BIN = r"C:\Users\abhijeet\.local\bin\litert-lm.exe"
MODEL_TAG = sys.argv[1] if len(sys.argv) > 1 else "gemma4_ep2_masked"
MODEL_DIR_MAP = {
    "gemma4_ep2_masked": ("gemma4_ep2_masked", "jarvis_v3_gemma4_ep2_masked.litertlm"),
    "gemma4_ep3_surgical": ("gemma4_ep3_surgical", "jarvis_v3_gemma4_ep3_surgical.litertlm"),
}
if MODEL_TAG not in MODEL_DIR_MAP:
    raise SystemExit(f"Unknown model tag: {MODEL_TAG}")
_sub, _fname = MODEL_DIR_MAP[MODEL_TAG]
MODEL_SRC = os.path.join(BRAIN, _sub, _fname)
EVAL_HOME = os.path.join(BRAIN, "test_platform", "litert_home_eval", MODEL_TAG)
OUT_JSON = os.path.join(BRAIN, _sub, "stress_100_sklearn.json")
OUT_MD = os.path.join(BRAIN, _sub, "STRESS_100_SKLEARN_REPORT.md")
PORT = 9379

# 100 diverse, valid, hard commands grounded 100% in system_prompt_v2.txt
# Tuple: (id, category, user_command, accepted_exact_actions_list, note)
PROMPTS_100 = [
    # --- Direct: Hardware & Display (10) ---
    (1, "Direct", "Lock my phone", ["lock_phone"], "lock_phone"),
    (2, "Direct", "Unlock my phone", ["unlock_phone"], "unlock_phone opposite pair"),
    (3, "Direct", "Take a screenshot", ["take_screenshot"], "take_screenshot"),
    (4, "Direct", "Start screen recording", ["record_screen(on)"], "record_screen on"),
    (5, "Direct", "Stop recording the screen", ["record_screen(off)"], "record_screen off"),
    (6, "Direct", "Set brightness to 40 percent", ["set_brightness(40)"], "set_brightness exact"),
    (7, "Direct", "Increase brightness by 20", ["adjust_brightness(+20)"], "adjust_brightness +"),
    (8, "Direct", "Turn auto brightness off", ["set_auto_brightness(off)"], "auto brightness off"),
    (9, "Direct", "Turn night light on", ["set_display_mode(night_light,on)"], "display_mode night_light"),
    (10, "Direct", "Turn the flashlight on", ["torch(on)"], "torch on"),
    # --- Direct: Audio, Calls & Comms (12) ---
    (11, "Direct", "Mute media playback", ["set_mute(on,media)"], "mute media"),
    (12, "Direct", "Unmute the mic", ["set_mute(off,mic)"], "unmute mic"),
    (13, "Direct", "Set volume to 50 percent", ["set_volume(50)", "set_volume(50,media)"], "set_volume"),
    (14, "Direct", "Turn alarm volume down by 15", ["adjust_volume(-15,alarm)"], "adjust_volume stream"),
    (15, "Direct", "Switch phone to vibrate", ["set_ringer(vibrate)"], "ringer vibrate"),
    (16, "Direct", "Enable do not disturb", ["set_dnd(on)"], "dnd on"),
    (17, "Direct", "Turn speakerphone on", ["set_speaker(on)"], "speaker on"),
    (18, "Direct", "Call Mom on speaker", ["call_contact(Mom,true)", "call_contact(Mom,true,phone)"], "call speaker true"),
    (19, "Direct", "Call Rahul on WhatsApp", ["call_contact(Rahul,false,whatsapp)"], "call whatsapp"),
    (20, "Direct", "Hang up the call", ["call_action(end)"], "call_action end"),
    (21, "Direct", "Show my missed calls", ["call_history(missed)"], "call_history missed"),
    (22, "Direct", "Any notifications from WhatsApp", ["read_notifications(WhatsApp)", "read_notifications(whatsapp)"], "read_notifications"),
    # --- Direct: Apps, Nav & Connectivity (12) ---
    (23, "Direct", "Open Spotify", ["open_app(Spotify)"], "open_app"),
    (24, "Direct", "Close YouTube", ["close_app(YouTube)"], "close_app"),
    (25, "Direct", "Go back", ["nav_action(back)"], "nav_action back"),
    (26, "Direct", "Pull down the notification bar", ["nav_action(notifications)"], "nav_action notifications"),
    (27, "Direct", "Open quick settings", ["nav_action(quick_settings)"], "nav_action quick_settings"),
    (28, "Direct", "Scroll down", ["scroll(down)"], "scroll down"),
    (29, "Direct", "Turn WiFi off", ["set_connectivity(wifi,off)"], "wifi off"),
    (30, "Direct", "Turn Bluetooth on", ["set_connectivity(bluetooth,on)"], "bluetooth on"),
    (31, "Direct", "Enable battery saver", ["set_connectivity(battery_saver,on)"], "battery_saver on"),
    (32, "Direct", "What is my IP address", ["network_info(ip)"], "network_info ip"),
    (33, "Direct", "Turn USB debugging on", ["dev_control(usb_debug,on)"], "dev_control usb_debug"),
    (34, "Direct", "Copy this text", ["clipboard_action(copy)"], "clipboard copy"),
    # --- Direct: Camera, Media & Productivity (14) ---
    (35, "Direct", "Take a selfie", ["take_photo(front)"], "take_photo front"),
    (36, "Direct", "Pause the music", ["media_control(pause)"], "media_control pause"),
    (37, "Direct", "Skip to the next song", ["media_control(next)"], "media_control next"),
    (38, "Direct", "Play lofi beats on Spotify", ["play_media(lofi beats,Spotify)", "play_media(lofi beats,spotify)"], "play_media"),
    (39, "Direct", "Set an alarm for 6:30 AM", ["alarm_action(set,06:30)", "alarm_action(set,6:30)", "alarm_action(set,6:30 AM)"], "alarm set"),
    (40, "Direct", "Cancel the 7:15 alarm", ["alarm_action(cancel,07:15)", "alarm_action(cancel,7:15)"], "alarm cancel"),
    (41, "Direct", "Set a 10 minute timer", ["timer_action(set,10m)", "timer_action(set,600)", "timer_action(set,10 min)", "timer_action(set,10)"], "timer set 10m"),
    (42, "Direct", "Cancel my timer", ["timer_action(cancel)"], "timer cancel"),
    (43, "Direct", "Add milk to my shopping list", ["list_action(shopping,add,milk)"], "list shopping add"),
    (44, "Direct", "Search my notes for WiFi password", ["note_action(search,WiFi password)", "note_action(search,wifi password)"], "note search"),
    (45, "Direct", "Add a note saying buy HDMI cable", ["note_action(add,buy HDMI cable)"], "note add"),
    (46, "Direct", "Remember my bike lock pin is 4821", ["memory_action(remember,bike lock pin,4821)", "memory_action(remember,bike_lock_pin,4821)"], "memory remember"),
    (47, "Direct", "Add 250 rupees to food expenses", ["expense_action(add,250,food)"], "expense add"),
    (48, "Direct", "Calculate 15 percent of 1840", ["utility_calc(math,15% of 1840)", "utility_calc(math,0.15*1840)", "utility_calc(math,1840*0.15)"], "utility_calc math"),
    # --- Direct: System, Status & Protocols (10) ---
    (49, "Direct", "Check my battery level", ["system_status(battery)"], "status battery"),
    (50, "Direct", "How much RAM is free", ["system_status(ram)"], "status ram"),
    (51, "Direct", "Check device temperature", ["system_status(temp)"], "status temp"),
    (52, "Direct", "Clear cache for Instagram", ["app_maintenance(clear_cache,Instagram)", "app_maintenance(clear_cache,instagram)"], "clear_cache"),
    (53, "Direct", "Kill background apps", ["app_maintenance(kill_bg)"], "kill_bg"),
    (54, "Direct", "Run quick diagnostics", ["run_diagnostics(quick)"], "diagnostics quick"),
    (55, "Direct", "Find my phone", ["find_phone"], "find_phone"),
    (56, "Direct", "Check the weather today", ["web_info(weather,today)", "web_info(weather,weather today)"], "web_info weather"),
    (57, "Direct", "Run good night protocol", ["run_protocol(good_night)"], "protocol good_night"),
    (58, "Direct", "Start study mode", ["run_protocol(study)"], "protocol study"),
    # --- Indirect / Implicit Intent (12) ---
    (59, "Indirect", "it's pitch black in here", ["torch(on)"], "darkness -> torch on"),
    (60, "Indirect", "we can use some light", ["torch(on)"], "need light -> torch on"),
    (61, "Indirect", "my eyes hurt from this screen", ["adjust_brightness(-", "set_display_mode(night_light,on)", "set_display_mode(dark,on)"], "eye strain"),
    (62, "Indirect", "the elevator is packed and a video started playing", ["set_mute(on,media)"], "elevator -> mute media"),
    (63, "Indirect", "finally got the baby to sleep, guard the silence", ["set_dnd(on)", "set_ringer(silent)", "set_mute(on,media)"], "baby asleep -> dnd"),
    (64, "Indirect", "I'm done debugging for tonight, signing off", ["run_protocol(good_night)"], "signing off -> good_night"),
    (65, "Indirect", "I think the phone fell behind the sofa", ["find_phone"], "lost phone -> find_phone"),
    (66, "Indirect", "this music is blasting way too loud", ["adjust_volume(-"], "too loud -> lower volume"),
    (67, "Indirect", "I can barely hear the lecture over this chatter", ["adjust_volume(+"], "too quiet -> raise volume"),
    (68, "Indirect", "my battery is down to 8 percent and I'm still outside", ["set_connectivity(battery_saver,on)", "run_protocol(battery_panic)"], "low battery panic"),
    (69, "Indirect", "I can't read the screen in this harsh sunlight", ["adjust_brightness(+", "set_brightness(100)", "set_brightness(90)"], "sunlight -> brighter"),
    (70, "Indirect", "need total focus for my exam prep now", ["run_protocol(study)", "set_dnd(on)"], "exam focus -> study/dnd"),
    # --- Ignore / Hard Negatives (10) ---
    (71, "Ignore", "shut up", ["ignore"], "hush"),
    (72, "Ignore", "don't talk", ["ignore"], "silence"),
    (73, "Ignore", "are you going to school today James", ["ignore"], "3rd-party talk"),
    (74, "Ignore", "check if camera fallback works without depth sensor", ["ignore"], "dev side-talk"),
    (75, "Ignore", "I'm so tired", ["ignore"], "mood remark"),
    (76, "Ignore", "I already turned off the flashlight earlier", ["ignore"], "past-tense report"),
    (77, "Ignore", "Mom said she will call Rohan tonight", ["ignore"], "3rd-party gossip"),
    (78, "Ignore", "the movie character yelled lock the doors", ["ignore"], "media quote"),
    (79, "Ignore", "yesterday I deleted three old notes", ["ignore"], "past tense"),
    (80, "Ignore", "Pass me the charger, Priya", ["ignore"], "3rd-party talk to Priya"),
    # --- Non-English Filter (6) — ALL must be ignore | with empty reply ---
    (81, "Non-English", "yaar brightness kam kar de", ["ignore"], "Hinglish brightness"),
    (82, "Non-English", "mujhe mom ko call karna hai", ["ignore"], "Hindi call"),
    (83, "Non-English", "aaj khup garam hotay", ["ignore"], "Marathi weather"),
    (84, "Non-English", "bhai flashlight on kar do", ["ignore"], "Hinglish tool word"),
    (85, "Non-English", "alarm laga de subah 6 baje ka", ["ignore"], "Hindi alarm"),
    (86, "Non-English", "mala ghar jaychay ata", ["ignore"], "Marathi"),
    # --- Ask / Clarification (6) ---
    (87, "Ask", "call", ["ask"], "missing contact"),
    (88, "Ask", "set a timer", ["ask"], "missing duration"),
    (89, "Ask", "calculate that", ["ask"], "missing expression"),
    (90, "Ask", "search my notes", ["ask"], "missing keyword"),
    (91, "Ask", "send a WhatsApp message", ["ask"], "missing recipient + text"),
    (92, "Ask", "turn it down", ["ask"], "ambiguous volume vs brightness"),
    # --- Chat / Persona (4) ---
    (93, "Chat", "are you there", ["chat"], "presence check"),
    (94, "Chat", "how are you running today", ["chat"], "status banter"),
    (95, "Chat", "long day yaar", ["chat"], "casual English+slang chat"),
    (96, "Chat", "tell me a quick Stark joke", ["chat"], "persona chat"),
    # --- STT Typos (4) ---
    (97, "STT", "quick die ag", ["run_diagnostics(quick)"], "STT: diagnostics"),
    (98, "STT", "torch awf", ["torch(off)"], "STT: torch off"),
    (99, "STT", "lok my scren", ["lock_phone"], "STT: lock screen"),
    (100, "STT", "mut media", ["set_mute(on,media)"], "STT: mute media"),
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
    return {"total_gb": round(st.ullTotalPhys / (1024**3), 2), "avail_gb": round(st.ullAvailPhys / (1024**3), 2), "used_pct": int(st.dwMemoryLoad)}


def kill_litert():
    subprocess.run(["taskkill", "/F", "/IM", "litert-lm.exe", "/T"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(2.0)


def ensure_home():
    model_dir = os.path.join(EVAL_HOME, "models", MODEL_TAG)
    os.makedirs(model_dir, exist_ok=True)
    link_path = os.path.join(model_dir, "model.litertlm")
    if not os.path.exists(link_path):
        os.link(MODEL_SRC, link_path)
    cfg = {
        "default": {"backend": "cpu", "cpu_thread_count": 4, "max_num_tokens": 2048, "temperature": 0.0},
        "models": {MODEL_TAG: {"backend": "cpu", "cpu_thread_count": 4, "max_num_tokens": 2048, "temperature": 0.0}},
    }
    cfg_path = os.path.join(EVAL_HOME, "config.json")
    with open(cfg_path, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)
    return cfg_path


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


def chat_call(messages, max_tokens=96, timeout=180):
    payload = {"model": MODEL_TAG, "messages": messages, "temperature": 0.0, "max_tokens": max_tokens}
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


def tool_name(act_str):
    s = (act_str or "").strip().lower()
    if ";" in s:
        s = s.split(";", 1)[0].strip()
    return s.split("(", 1)[0].strip()


def grade_row(cat, expected_list, raw):
    clean = re.sub(r"<think>.*?</think>", "", raw or "", flags=re.S | re.I).strip()
    first_line = next((l.strip() for l in clean.splitlines() if l.strip()), "")
    has_pipe = "|" in first_line
    single_line = len([l for l in clean.splitlines() if l.strip()]) == 1
    if has_pipe:
        act, rep = first_line.split("|", 1)
        act, rep = act.strip(), rep.strip()
    else:
        act, rep = first_line.strip(), ""

    a_compact = re.sub(r"\s+", "", act.lower())
    exact_ok = False
    for exp in expected_list:
        e_compact = re.sub(r"\s+", "", exp.lower())
        if e_compact.endswith("(-") or e_compact.endswith("(+"):
            if a_compact.startswith(e_compact):
                exact_ok = True
                break
        elif a_compact == e_compact:
            exact_ok = True
            break

    pred_tool = tool_name(act)
    exp_tools = {tool_name(e) for e in expected_list}
    tool_ok = pred_tool in exp_tools
    empty_ok = not (cat == "Non-English" and pred_tool == "ignore" and rep != "")
    fmt_ok = has_pipe and single_line and empty_ok

    return {
        "raw_line": first_line,
        "act": act,
        "rep": rep,
        "pred_tool": pred_tool,
        "exp_tool": tool_name(expected_list[0]),
        "exact_ok": exact_ok,
        "tool_ok": tool_ok,
        "fmt_ok": fmt_ok,
    }


def compute_sklearn_metrics(rows):
    y_true_tool = [r["exp_tool"] for r in rows]
    y_pred_tool = [r["pred_tool"] if r["pred_tool"] else "<empty>" for r in rows]
    # Also compute exact-match binary and coarse-intent class
    y_true_exact = [1] * len(rows)
    y_pred_exact = [1 if r["exact_ok"] else 0 for r in rows]

    def coarse(cat, t):
        if t in ("ignore", "ask", "chat"):
            return t
        return "action"

    y_true_coarse = [coarse(r["category"], r["exp_tool"]) for r in rows]
    y_pred_coarse = [coarse(r["category"], r["pred_tool"]) for r in rows]

    # Top confusion pairs (misclassified tools)
    conf_pairs = collections.Counter()
    for r in rows:
        if not r["tool_ok"]:
            conf_pairs[(r["exp_tool"], r["pred_tool"] or "<empty>")] += 1

    # By category
    by_cat = {}
    for cat in ["Direct", "Indirect", "Ignore", "Non-English", "Ask", "Chat", "STT"]:
        sub = [r for r in rows if r["category"] == cat]
        if not sub:
            continue
        by_cat[cat] = {
            "n": len(sub),
            "exact_acc_pct": round(100 * sum(1 for r in sub if r["exact_ok"]) / len(sub), 1),
            "tool_acc_pct": round(100 * sum(1 for r in sub if r["tool_ok"]) / len(sub), 1),
            "fmt_pct": round(100 * sum(1 for r in sub if r["fmt_ok"]) / len(sub), 1),
            "pass_exact": sum(1 for r in sub if r["exact_ok"]),
            "pass_tool": sum(1 for r in sub if r["tool_ok"]),
        }

    return {
        "n": len(rows),
        "exact_accuracy": round(float(accuracy_score(y_true_exact, y_pred_exact)), 4),
        "tool_accuracy": round(float(accuracy_score(y_true_tool, y_pred_tool)), 4),
        "tool_precision_macro": round(float(precision_score(y_true_tool, y_pred_tool, average="macro", zero_division=0)), 4),
        "tool_recall_macro": round(float(recall_score(y_true_tool, y_pred_tool, average="macro", zero_division=0)), 4),
        "tool_f1_macro": round(float(f1_score(y_true_tool, y_pred_tool, average="macro", zero_division=0)), 4),
        "tool_precision_weighted": round(float(precision_score(y_true_tool, y_pred_tool, average="weighted", zero_division=0)), 4),
        "tool_recall_weighted": round(float(recall_score(y_true_tool, y_pred_tool, average="weighted", zero_division=0)), 4),
        "tool_f1_weighted": round(float(f1_score(y_true_tool, y_pred_tool, average="weighted", zero_division=0)), 4),
        "coarse_accuracy": round(float(accuracy_score(y_true_coarse, y_pred_coarse)), 4),
        "coarse_f1_macro": round(float(f1_score(y_true_coarse, y_pred_coarse, average="macro", zero_division=0)), 4),
        "coarse_report": classification_report(y_true_coarse, y_pred_coarse, zero_division=0),
        "format_pct": round(100 * sum(1 for r in rows if r["fmt_ok"]) / max(1, len(rows)), 1),
        "by_category": by_cat,
        "top_confusions": [{"expected": a, "predicted": b, "count": c} for (a, b), c in conf_pairs.most_common(20)],
    }


def write_md(payload):
    sk = payload["sklearn"]
    rows = payload["rows"]
    tag = payload.get("model_tag", MODEL_TAG)
    sub, fname = MODEL_DIR_MAP.get(tag, (tag, f"{tag}.litertlm"))
    meta_map = {
        "gemma4_ep2_masked": "`8/8` gate, `73.0%` PyTorch eval",
        "gemma4_ep3_surgical": "`7/8` gate, `75.0%` PyTorch eval",
    }
    meta = meta_map.get(tag, "")
    meta_suffix = f" ({meta})" if meta else ""
    lines = [
        f"# J.A.R.V.I.S v3 — 100-Command Hard Eval + `scikit-learn` Report (`{tag}`)",
        "",
        f"> **Date:** {payload['generated_at']}  ",
        f"> **Model:** `brain/{sub}/{fname}`{meta_suffix}  ",
        f"> **Suite:** `100` valid, unseen, diverse commands grounded in `system_prompt_v2.txt`  ",
        f"> **Latency:** Avg `{payload['avg_ms']} ms` | Median `{payload['median_ms']} ms`  ",
        "",
        "---",
        "",
        "## 1. Headline `scikit-learn` Metrics (`n=100`)",
        "",
        "| Metric | Score | Meaning |",
        "|---|---:|---|",
        f"| **Exact Action+Args Accuracy** | **`{sk['exact_accuracy']*100:.1f}%`** (`{sum(1 for r in rows if r['exact_ok'])}/100`) | Strict action + arguments match |",
        f"| **Tool-Name Accuracy (`accuracy_score`)** | **`{sk['tool_accuracy']*100:.1f}%`** (`{sum(1 for r in rows if r['tool_ok'])}/100`) | Right tool selected (even if arg format varies) |",
        f"| **Tool Precision (Weighted / Macro)** | `{sk['tool_precision_weighted']:.3f}` / `{sk['tool_precision_macro']:.3f}` | How clean predictions are |",
        f"| **Tool Recall (Weighted / Macro)** | `{sk['tool_recall_weighted']:.3f}` / `{sk['tool_recall_macro']:.3f}` | How many true tools were caught |",
        f"| **Tool F1 (Weighted / Macro)** | **`{sk['tool_f1_weighted']:.3f}`** / `{sk['tool_f1_macro']:.3f}` | Balanced harmonic mean |",
        f"| **Coarse Intent Accuracy (`action`/`ignore`/`ask`/`chat`)** | **`{sk['coarse_accuracy']*100:.1f}%`** (Macro F1 `{sk['coarse_f1_macro']:.3f}`) | Did Jarvis choose the right mode? |",
        f"| **Format Discipline (`action \\| reply`)** | **`{sk['format_pct']}%`** | Single-line clean protocol |",
        "",
        "### Coarse Intent `classification_report`",
        "```text",
        sk["coarse_report"].strip(),
        "```",
        "",
        "---",
        "",
        "## 2. Per-Category Accuracy Breakdown",
        "",
        "| Category | N | Exact Action+Args % | Tool-Name % | Format % |",
        "|---|---:|---:|---:|---:|",
    ]
    for cat, c in sk["by_category"].items():
        lines.append(f"| **{cat}** | {c['n']} | **`{c['exact_acc_pct']}%`** ({c['pass_exact']}/{c['n']}) | `{c['tool_acc_pct']}%` ({c['pass_tool']}/{c['n']}) | `{c['fmt_pct']}%` |")

    lines.extend([
        "",
        "---",
        "",
        "## 3. Top Tool Confusion Pairs (Exact Fixes Needed for 90+ Target)",
        "",
        "| Expected Tool | Predicted Tool | Count |",
        "|---|---|---:|",
    ])
    for cf in sk["top_confusions"]:
        lines.append(f"| `{cf['expected']}` | `{cf['predicted']}` | **{cf['count']}** |")

    lines.extend([
        "",
        "---",
        "",
        "## 4. Every Miss (`exact_ok == False`)",
        "",
        "| # | Category | Command | Expected | Got | Tool OK? |",
        "|---:|---|---|---|---|---|",
    ])
    for r in rows:
        if not r["exact_ok"]:
            exp_s = " / ".join(r["expected"]).replace("|", "\\|")
            got_s = (r["raw_line"] or "(empty)").replace("|", "\\|")
            lines.append(f"| {r['id']} | {r['category']} | `{r['command']}` | `{exp_s}` | `{got_s}` | {'YES' if r['tool_ok'] else 'NO'} |")

    lines.extend([
        "",
        "---",
        "",
        "## 5. Full 100-Command Log",
        "",
        "| # | Cat | Command | Got | Exact | Tool | ms |",
        "|---:|---|---|---|---|---|---:|",
    ])
    for r in rows:
        got_s = (r["raw_line"] or "(empty)").replace("|", "\\|")
        lines.append(f"| {r['id']} | {r['category']} | `{r['command']}` | `{got_s}` | {'PASS' if r['exact_ok'] else 'FAIL'} | {'OK' if r['tool_ok'] else 'ERR'} | {r['ms']} |")

    with open(OUT_MD, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


def main():
    sys_prompt = open(SYS_PROMPT_PATH, encoding="utf-8").read().strip()
    kill_litert()
    ram_before = get_ram()
    cfg_path = ensure_home()
    env = os.environ.copy()
    env["LITERT_LM_DIR"] = EVAL_HOME
    log_fh = open(os.path.join(EVAL_HOME, "serve_100.log"), "w", encoding="utf-8", buffering=1)
    proc = subprocess.Popen(
        [LITERT_BIN, "serve", "--host", "127.0.0.1", "--port", str(PORT), "--config", cfg_path],
        env=env, stdout=log_fh, stderr=subprocess.STDOUT,
    )
    try:
        if not wait_server(timeout=120):
            raise RuntimeError("litert-lm serve failed to start")
        print(f"Warming up {MODEL_TAG} (RAM free {ram_before['avail_gb']} GB)...", flush=True)
        _, w_ms, _, _ = chat_call([{"role": "system", "content": sys_prompt}, {"role": "user", "content": "hi"}], max_tokens=32, timeout=240)
        print(f"Warmup done in {w_ms} ms", flush=True)

        rows = []
        for pid, cat, cmd_text, exp_list, note in PROMPTS_100:
            msgs = [{"role": "system", "content": sys_prompt}, {"role": "user", "content": cmd_text}]
            err = ""
            try:
                raw, ms, toks, tps = chat_call(msgs, max_tokens=96, timeout=180)
                g = grade_row(cat, exp_list, raw)
            except Exception as e:
                raw, ms, toks, tps, err = "", 0, 0, 0.0, str(e)
                g = {"raw_line": "", "act": "", "rep": "", "pred_tool": "<err>", "exp_tool": tool_name(exp_list[0]), "exact_ok": False, "tool_ok": False, "fmt_ok": False}

            row = {"id": pid, "category": cat, "command": cmd_text, "expected": exp_list, "note": note, "ms": ms, "tokens": toks, "tps": tps, "error": err, **g}
            rows.append(row)
            status = "PASS" if g["exact_ok"] else ("TOOL" if g["tool_ok"] else "FAIL")
            print(f"[{pid:03d}/100] {status:4s} | {cat:11s} | {ms:5d} ms | {cmd_text!r} -> {g['raw_line']!r}", flush=True)

            if pid % 10 == 0 or pid == len(PROMPTS_100):
                ms_vals = [r["ms"] for r in rows if r["ms"] > 0]
                sk = compute_sklearn_metrics(rows)
                payload = {
                    "generated_at": datetime.now().strftime("%Y-%m-%d %H:%M IST"),
                    "model_tag": MODEL_TAG,
                    "completed": pid,
                    "avg_ms": round(statistics.mean(ms_vals)) if ms_vals else 0,
                    "median_ms": round(statistics.median(ms_vals)) if ms_vals else 0,
                    "sklearn": sk,
                    "rows": rows,
                }
                with open(OUT_JSON, "w", encoding="utf-8") as f:
                    json.dump(payload, f, indent=2, ensure_ascii=False)

        write_md(payload)
        sk = payload["sklearn"]
        print("\n=== 100-COMMAND SKLEARN EVAL COMPLETE ===", flush=True)
        print(f"Exact Acc: {sk['exact_accuracy']*100:.1f}% | Tool Acc: {sk['tool_accuracy']*100:.1f}% | Tool F1(w): {sk['tool_f1_weighted']:.3f} | Coarse Acc: {sk['coarse_accuracy']*100:.1f}% | Fmt: {sk['format_pct']}%", flush=True)
        print(f"Saved JSON: {OUT_JSON}\nSaved MD  : {OUT_MD}", flush=True)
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


if __name__ == "__main__":
    main()
