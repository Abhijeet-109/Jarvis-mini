"""High-quality Jarvis v2.1 Shard Generator — Part 3 (19 tools: Travel, System Health, Online/Automation, Protocols/Meta/Demos)."""
import json
import os
import random

OUT_DIR = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "data", "shards"))
os.makedirs(OUT_DIR, exist_ok=True)
rng = random.Random(20261231)

PLACES = ["home", "college", "office", "Pune station", "airport", "gym", "the lab", "library",
          "nearest petrol pump", "nearest ATM", "coffee shop", "city center", "hospital", "metro station"]
CONTACTS = ["Mom", "Dad", "Rohan", "Priya", "Aarav", "Kabir", "Neha", "Vikram", "Alex", "Sam"]
FLOWS = ["backup", "morning", "deploy", "email_digest", "sync_notes", "ping_pc", "server_check", "cleanup"]
TOPICS = ["pytorch quantization", "zram zstd", "helio g95 benchmarks", "litert lm android",
          "sqlite vec vs room", "mtkclient brm", "lineageos salaa", "gemma 4 vs qwen 3"]
APPS = ["Instagram", "Chrome", "YouTube", "WhatsApp", "Gallery", "Meesho", "Twitter", "Telegram", "Jarvis"]


def load_seen():
    own = {"direct_08_travel.jsonl", "direct_09_health.jsonl", "direct_10_online_proto_meta.jsonl"}
    seen = set()
    for fn in os.listdir(OUT_DIR):
        if fn.endswith(".jsonl") and fn not in own and fn.startswith("direct_"):
            with open(os.path.join(OUT_DIR, fn), encoding="utf-8") as f:
                for line in f:
                    if line.strip():
                        r = json.loads(line)
                        k = " ".join("".join(c for c in r["user"].lower() if c.isalnum() or c.isspace()).split())
                        seen.add(k)
    return seen


def dedup_emit(rows, seen, item):
    k = " ".join("".join(c for c in item["user"].lower() if c.isalnum() or c.isspace()).split())
    if not k or k in seen:
        return False
    seen.add(k)
    rows.append(item)
    return True


def make_row(prefix, idx, fam, user, actions, reply, style="direct", confirm=False):
    return {
        "id": f"{prefix}_{idx:04d}",
        "turn": 1,
        "kind": "direct",
        "family": fam,
        "lang": "en",
        "style": style,
        "user": user,
        "actions": actions,
        "reply": reply,
        "requires_confirm": confirm,
    }


def expand(bases, prefixes=None, suffixes=None):
    prefixes = prefixes if prefixes is not None else ["", "jarvis ", "hey jarvis ", "please ", "can you ", "just "]
    suffixes = suffixes if suffixes is not None else ["", " please", " now", " for me", " jarvis"]
    out = []
    for b in bases:
        bl = b.lower()
        out.append((b, "direct"))
        for p in prefixes:
            if p and rng.random() < 0.55:
                if "jarvis" in p.lower() and "jarvis" in bl:
                    continue
                out.append((p + b, "polite" if ("please" in p or "can" in p) else "direct"))
        for s in suffixes:
            if s and rng.random() < 0.35:
                if "jarvis" in s.lower() and "jarvis" in bl:
                    continue
                out.append((b + s, "direct"))
    rng.shuffle(out)
    return out


def fill_tool(rows, seen, prefix, fam, candidates, actions, replies, target_n, confirm=False):
    added = 0
    for u, st in candidates:
        if added >= target_n:
            break
        if dedup_emit(rows, seen, make_row(prefix, len(rows) + 1, fam, u.strip(), actions, rng.choice(replies), style=st, confirm=confirm)):
            added += 1
    return added


def build_travel(seen):
    rows = []
    modes = ["bike", "drive", "transit", "walk"]
    c, att = 0, 0
    while c < 130 and att < 3000:
        att += 1
        pl = rng.choice(PLACES)
        if rng.random() < 0.65:
            md = rng.choice(modes)
            u = rng.choice([f"navigate to {pl} by {md}", f"take me to {pl} via {md}", f"directions to {pl} {md}", f"route to {pl} by {md}"])
            act = f"navigate({pl},{md})"
            rep = f"Routing to {pl} by {md}, sir."
        else:
            u = rng.choice([f"navigate to {pl}", f"take me to {pl}", f"directions to {pl}", f"route to {pl}", f"maps to {pl}"])
            act = f"navigate({pl})"
            rep = f"Setting course for {pl}, sir."
        if rng.random() < 0.3:
            u = rng.choice(["jarvis ", "please "]) + u
        if dedup_emit(rows, seen, make_row("trv_nav", len(rows) + 1, "navigate", u, act, rep)):
            c += 1
    fill_tool(rows, seen, "trv_stp", "nav_stop", expand(["stop navigation", "end navigation", "cancel route", "exit maps navigation", "stop directions"]), "navigate(current,stop)", ["Navigation stopped, sir."], 45)
    fill_tool(rows, seen, "trv_eta", "nav_eta", expand(["how long till I'm there", "eta", "what's my eta", "arrival time", "how far left", "time to destination"]), "navigate(current,eta)", ["Checking your ETA, sir."], 45)
    fill_tool(rows, seen, "trv_wai", "where_am_i", expand(["where am I", "current location", "what area is this", "my address right now", "pin my location"]), "where_am_i", ["Pinpointing your coordinates, sir."], 50)
    c, att = 0, 0
    while c < 50 and att < 2000:
        att += 1
        n = rng.choice(CONTACTS)
        u = rng.choice([f"share my location with {n}", f"send live location to {n}", f"share location to {n}", f"send my coordinates to {n}", f"drop my pin to {n}"])
        if rng.random() < 0.3:
            u = "jarvis " + u
        if dedup_emit(rows, seen, make_row("trv_shr", len(rows) + 1, "share_location", u, f"share_location({n})", f"Confirm sharing live location with {n}, sir?", confirm=True)):
            c += 1
    return rows


def build_health(seen):
    rows = []
    ss_specs = [
        ("battery", ["battery", "battery status", "battery level", "how much battery", "charge level", "percent left"], ["Battery is at {battery}, sir."]),
        ("health", ["battery health", "how's my battery health", "battery condition", "cell health"], ["Checking battery health, sir."]),
        ("temp", ["how hot are you", "temperature", "phone temperature", "check thermals", "thermal status", "are you overheating"], ["Running at {temp}, sir."]),
        ("cpu", ["cpu status", "cpu load", "clock speed", "processor usage", "core speeds", "cpu check"], ["Checking CPU clocks and load, sir."]),
        ("ram", ["ram status", "free ram", "memory usage", "how much ram free", "check memory", "ram check"], ["Available RAM: {ram}, sir."]),
        ("storage", ["storage status", "free space", "disk space", "how much storage left", "check storage"], ["Free storage: {storage}, sir."]),
        ("usage", ["what's eating battery", "app usage", "battery hogs", "screen time stats", "top apps usage"], ["Pulling usage stats, sir."]),
        ("estimate", ["how long will battery last", "battery estimate", "remaining runtime", "estimated battery life"], ["Estimating remaining runtime, sir."]),
        ("full", ["full system report", "status report", "full status", "system overview", "all vitals"], ["Battery {battery}, RAM {ram}, storage {storage}, temp {temp}, sir."]),
    ]
    for metric, bases, reps in ss_specs:
        fill_tool(rows, seen, f"hlt_{metric[:3]}", f"sys_status_{metric}",
                  expand(bases), f"system_status({metric})", reps, 45)

    # app_maintenance
    fill_tool(rows, seen, "mnt_kill", "kill_bg", expand(["free up ram", "kill background apps", "evict background hogs", "clear background processes", "ram boost", "free memory"]), "app_maintenance(kill_bg)", ["Evicted the freeloaders, sir. Breathing room restored.", "Background hogs cleared, sir."], 55)
    fill_tool(rows, seen, "mnt_clr_all", "clear_cache_all", expand(["clear cache", "trim caches", "clean temp files", "wipe app cache", "clear junk cache"]), "app_maintenance(clear_cache)", ["Caches trimmed, sir. Lighter on its feet."], 50)
    for app in APPS:
        fill_tool(rows, seen, "mnt_csz", "cache_size", expand([f"how big is {app} cache", f"{app} cache size", f"check {app} cache"], prefixes=["", "jarvis "], suffixes=[""]), f"app_maintenance(cache_size,{app})", [f"Checking {app} cache size, sir."], 7)
        fill_tool(rows, seen, "mnt_clra", "clear_cache_app", expand([f"clear {app} cache", f"clean {app} cache"], prefixes=["", "jarvis "], suffixes=[""]), f"app_maintenance(clear_cache,{app})", [f"{app} cache cleared, sir."], 6)
        fill_tool(rows, seen, "mnt_uni", "uninstall_app", expand([f"uninstall {app}", f"remove {app}", f"delete {app} app"], prefixes=["", "jarvis "], suffixes=[""]), f"app_maintenance(uninstall,{app})", [f"Confirm uninstalling {app}, sir?"], 6, confirm=True)

    # run_diagnostics
    for sc, bases in [
        ("quick", ["check yourself out", "quick diagnostics", "quick check", "are you healthy", "self check"]),
        ("full", ["run diagnostics", "full diagnostics", "full self diagnosis", "diagnostic sweep", "run full diagnostic"]),
        ("ai", ["check ai status", "is the model loaded", "model diagnostics", "check brain status", "llm status"]),
        ("mic", ["check mic", "mic diagnostics", "test microphone", "is mic working"]),
        ("shizuku", ["is shizuku alive", "check shizuku", "shizuku status", "shell privilege check"]),
    ]:
        fill_tool(rows, seen, f"dgn_{sc[:3]}", f"diag_{sc}", expand(bases), f"run_diagnostics({sc})", [f"Running {sc} diagnostics, sir."], 35)

    # app_log_read
    fill_tool(rows, seen, "log_c", "log_crash", expand(["any crash logs", "read crash log", "check crashes", "show crash dump"]), "app_log_read(all,crash)", ["Scanning crash buffer, sir."], 30)
    fill_tool(rows, seen, "log_j", "log_jarvis", expand(["read jarvis logs", "show your logs", "tail jarvis logcat", "check jarvis errors"]), "app_log_read(com.jarvis.assistant,error)", ["Reading my own logcat, sir."], 30)

    # voice_memo
    for act, bases, reps in [
        ("start", ["take a voice memo", "start voice memo", "record memo", "record voice note"], ["Recording voice memo, sir."]),
        ("stop", ["stop memo", "stop voice memo", "save voice memo", "finish memo"], ["Voice memo saved, sir."]),
        ("last", ["play last memo", "open last memo", "last voice note"], ["Playing your latest memo, sir."]),
        ("transcribe", ["transcribe last memo", "transcribe my memo", "turn last memo into text"], ["Transcribing your latest memo, sir."]),
    ]:
        fill_tool(rows, seen, f"vm_{act[:3]}", f"voice_memo_{act}", expand(bases), f"voice_memo({act})", reps, 32)

    # habit_log
    for hb, val in [("water", "2L"), ("water", "500ml"), ("gym", "done"), ("study", "50min"), ("coding", "2h"), ("reading", "30min"), ("sleep", "7h")]:
        fill_tool(rows, seen, "hab_lg", "habit_log", expand([f"log {val} {hb}", f"log {hb} {val}", f"{hb} done"], prefixes=["", "jarvis "], suffixes=[""]), f"habit_log(log,{hb},{val})", [f"Logged {hb} ({val}), sir. Respect."], 8)
    fill_tool(rows, seen, "hab_st", "habit_streak", expand(["my study streak", "check streaks", "habit streak", "how's my streak"]), "habit_log(streak)", ["Pulling your streak data, sir."], 35)
    fill_tool(rows, seen, "hab_sm", "habit_summary", expand(["habit summary", "today's habits", "daily habit report"]), "habit_log(summary)", ["Summarizing today's habits, sir."], 30)
    return rows


def build_online_proto_meta(seen):
    rows = []
    # web_info
    for t in TOPICS:
        fill_tool(rows, seen, "web_sr", "web_search", expand([f"search {t}", f"google {t}", f"look up {t}"], prefixes=["", "jarvis "], suffixes=[""]), f"web_info(search,{t})", [f"Searching the web for {t}, sir."], 8)
        fill_tool(rows, seen, "web_rs", "web_research", expand([f"quick research on {t}", f"research {t}", f"brief me on {t}"], prefixes=["", "jarvis "], suffixes=[""]), f"web_info(research,{t})", [f"Spinning up a quick brief on {t}, sir."], 7)
    fill_tool(rows, seen, "web_wx", "web_weather", expand(["weather", "what's the weather", "will it rain today", "weather forecast", "outside weather", "temperature outside"]), "web_info(weather,today)", ["Checking the forecast, sir."], 50)
    fill_tool(rows, seen, "web_nw", "web_news", expand(["news", "latest news", "tech news", "morning headlines", "what's happening in the world"]), "web_info(news,top)", ["Pulling today's headlines, sir."], 45)
    for phrase, lang in [("thank you", "french"), ("good morning", "japanese"), ("hello", "spanish"), ("where is the station", "hindi")]:
        fill_tool(rows, seen, "web_tr", "web_translate", expand([f"translate {phrase} to {lang}", f"how do you say {phrase} in {lang}"], prefixes=["", "jarvis "], suffixes=[""]), f"web_info(translate,{phrase} to {lang})", ["Translating now, sir."], 8)

    # run_flow
    for fl in FLOWS:
        fill_tool(rows, seen, "aut_fl", f"flow_{fl}", expand([f"run my {fl.replace('_',' ')} flow", f"trigger {fl.replace('_',' ')}", f"execute {fl.replace('_',' ')} workflow"], prefixes=["", "jarvis "], suffixes=[""]), f"run_flow({fl})", [f"Triggering {fl} workflow, sir."], 11)

    # cloud_files
    for q in ["resume", "dataset notes", "kaggle report", "lab pdf", "jarvis backup", "slides"]:
        fill_tool(rows, seen, "cld_dr", "drive_search", expand([f"find {q} in drive", f"search drive for {q}"], prefixes=["", "jarvis "], suffixes=[""]), f"cloud_files(drive_search,{q})", [f"Scanning Drive for {q}, sir."], 8)
    fill_tool(rows, seen, "cld_kp", "keep_sync", expand(["sync keep notes", "sync my keep", "pull google keep", "refresh keep notes"]), "cloud_files(keep_sync)", ["Syncing Keep notes, sir."], 35)

    # investigate
    for tgt in ["open source tts models", "edge ai chips 2026", "rmx2151 custom kernels", "on device vector db", "lora quantization"]:
        fill_tool(rows, seen, "inv", "investigate", expand([f"initialise investigation sequence on {tgt}", f"investigate {tgt}", f"deep dive on {tgt}"], prefixes=["", "jarvis "], suffixes=[""]), f"investigate({tgt})", [f"Investigation initialized on {tgt}, sir. Stand by."], 9)

    # run_protocol — all 8!
    protos = [
        ("study", ["study protocol", "start study mode", "exam prep mode", "focus session protocol", "lock in study mode"], ["Study protocol engaged, sir. DND on, distractions evicted."]),
        ("good_night", ["good night", "good night jarvis", "bedtime protocol", "night routine", "shut down for the night"], ["Good night, sir. Alarms checked, phone silenced and locked."]),
        ("good_morning", ["good morning", "good morning jarvis", "morning briefing", "morning protocol", "start my day"], ["Good morning, sir. Running your daily briefing now."]),
        ("house_party", ["house party protocol", "run house party", "launch everything morning", "all routines at once"], ["House party protocol active, sir. Buckle up."]),
        ("lockdown", ["lockdown", "jarvis lockdown", "lockdown protocol", "security lockdown", "hand off mode"], ["Lockdown engaged. Passphrase required to disengage."]),
        ("dev_mode", ["dev mode", "developer protocol", "coding setup", "enable dev mode", "build mode"], ["Dev mode online, sir. Awake, 90 Hz, wireless debug ready."]),
        ("battery_panic", ["battery panic", "emergency battery mode", "survive on 5 percent", "extreme battery protocol"], ["Battery panic engaged, sir. Stripping everything non-essential."]),
        ("cinema", ["cinema mode", "movie protocol", "movie mode", "watch mode"], ["Cinema mode set, sir. Dim, quiet, and uninterrupted."]),
    ]
    for pname, bases, reps in protos:
        fill_tool(rows, seen, f"pro_{pname[:4]}", f"proto_{pname}", expand(bases), f"run_protocol({pname})", reps, 42)

    # jarvis_control — all 10 meta actions!
    jc_specs = [
        ("stop", ["stop", "cancel", "halt", "abort", "nevermind", "freeze", "quit that", "stop talking"], ["Stopped, sir."]),
        ("undo", ["undo", "undo that", "revert last action", "take that back", "reverse that"], ["Undone, sir."]),
        ("repeat", ["repeat", "say that again", "repeat last reply", "what did you say", "come again"], ["Repeating, sir."]),
        ("help", ["help", "what can you do", "list commands", "show capabilities", "commands"], ["Systems online — lighting, calls, dev controls, memory, protocols, and dry sarcasm, sir."]),
        ("sleep", ["go to sleep", "pause listening", "stand down", "sleep jarvis", "take a nap"], ["Standing down, sir. Call when needed."]),
        ("wake", ["wake up", "resume listening", "back online", "jarvis wake up", "stand by ready"], ["Online and listening, sir."]),
        ("voice_only_on", ["voice command activate", "strict command mode", "command mode only", "no small talk mode"], ["Strict command mode active, sir. Zero chatter."]),
        ("voice_only_off", ["voice command deactivate", "normal conversation mode", "exit command mode", "chat mode back"], ["Standard conversation mode restored, sir."]),
        ("quiet", ["quiet mode", "whisper mode", "keep replies short", "be concise"], ["Quiet mode engaged, sir. Brief and subtle."]),
        ("normal_voice", ["normal voice mode", "full replies", "exit quiet mode", "speak normally"], ["Normal voice restored, sir."]),
    ]
    for act, bases, reps in jc_specs:
        fill_tool(rows, seen, f"jct_{act[:4]}", f"jctrl_{act}", expand(bases), f"jarvis_control({act})", reps, 40)

    # Friend showpieces
    fill_tool(rows, seen, "dem_int", "introduce_yourself",
              expand(["introduce yourself", "jarvis introduce yourself", "meet my friends", "say hi to everyone", "give your intro", "who are you jarvis"]),
              "introduce_yourself",
              ["Good evening. I am J.A.R.V.I.S — Abhijeet's on-device assistant. Yes, I run locally, and no, I don't work for free.",
               "At your service. J.A.R.V.I.S — fully local, modestly sarcastic, and occasionally smarter than the owner."], 45)
    fill_tool(rows, seen, "dem_who", "who_is_this",
              expand(["who's this", "who is talking", "unrecognized speaker", "not my voice check"]),
              "who_is_this", ["Not my sir. I'll wait for him."], 28)
    fill_tool(rows, seen, "dem_seq", "demo_sequence",
              expand(["show them what you've got", "run the demo", "impress my friends", "demo sequence", "show off jarvis", "party trick"]),
              "demo_sequence", ["Launching demonstration sequence, sir. Try to look surprised."], 40)
    fill_tool(rows, seen, "dem_fkc", "fake_call",
              expand(["get me out of here", "fake call", "bail me out", "fake incoming call", "escape call", "save me from this conversation", "fake call in 10 seconds"]),
              "fake_call(5)", ["Rescuing you in five seconds, sir. Look busy.", "Incoming emergency call queued, sir."], 45)
    return rows


def write_jsonl(name, rows):
    p = os.path.join(OUT_DIR, name)
    with open(p, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Wrote {name}: {len(rows)} rows")


def main():
    seen = load_seen()
    tr = build_travel(seen)
    hl = build_health(seen)
    om = build_online_proto_meta(seen)
    write_jsonl("direct_08_travel.jsonl", tr)
    write_jsonl("direct_09_health.jsonl", hl)
    write_jsonl("direct_10_online_proto_meta.jsonl", om)
    print(f"Part 3 total: {len(tr) + len(hl) + len(om)} unique rows")


if __name__ == "__main__":
    main()
