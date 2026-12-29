"""High-quality Jarvis v2.1 Shard Generator — Part 2 (25 tools: Messaging, Connectivity/Dev, Camera/Media, Time/Notes/Memory/DB Sheets).

Includes app-agnostic play_media (Joytify, Spotify, YouTube Music, JioSaavn, Gaana, Apple Music, local player).
"""
import json
import os
import random

OUT_DIR = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "data", "shards"))
os.makedirs(OUT_DIR, exist_ok=True)
rng = random.Random(20261230)

CONTACTS = ["Mom", "Mum", "Dad", "Rohan", "Priya", "Aarav", "Kabir", "Neha", "Vikram", "Ananya",
            "Siddharth", "Karan", "Meera", "Arjun", "Tanvi", "Nikhil", "Ishaan", "Riya", "Dev", "Sneha",
            "Prof Sharma", "Alex", "Sam", "Boss", "Maya"]
SHORT_MSGS = ["running late", "on my way", "call me", "reached home", "done with the build",
              "check the repo", "be there in 10", "happy birthday", "meet at 5", "all good",
              "forgot my charger", "heading out now", "send the notes", "thanks man", "got it"]
MUSIC_APPS = ["Joytify", "Spotify", "YouTube Music", "JioSaavn", "Gaana", "Apple Music", "VLC", "Music Player"]
SONGS = ["blinding lights", "lo-fi beats", "coding playlist", "interstellar theme", "starboy",
         "believer", "ambient focus", "synthwave", "deep work mix", "rain sounds", "iron man soundtrack",
         "jazz instrumental", "electronic chill", "night drive mix", "acoustic guitar"]
WIFIS = ["Home_5G", "Lab_WiFi", "Hostel_Net", "Pixel_Hotspot", "Office_2G", "Library_Free", "Studio_Net"]
LIST_ITEMS = ["milk", "eggs", "coffee", "thermal paste", "usb-c cable", "push code", "fix gradle build",
              "buy charger", "review dataset", "read paper", "inception", "dune", "dark knight",
              "build local vector db", "charge power bank", "backup photos", "test 90hz battery"]
HABITS = ["water", "gym", "study", "coding", "reading", "sleep", "walk", "meditation"]
EXP_CATS = ["food", "chai", "travel", "metro", "coffee", "tech", "books", "snacks", "groceries", "misc"]


def dedup_emit(rows, seen, item):
    key = "".join(ch for ch in item["user"].lower() if ch.isalnum() or ch.isspace())
    key = " ".join(key.split())
    if not key or key in seen:
        return False
    seen.add(key)
    rows.append(item)
    return True


def make_row(prefix, idx, fam, user, actions, reply, style="direct", kind="direct", lang="en", confirm=False):
    return {
        "id": f"{prefix}_{idx:04d}",
        "turn": 1,
        "kind": kind,
        "family": fam,
        "lang": lang,
        "style": style,
        "user": user,
        "actions": actions,
        "reply": reply,
        "requires_confirm": confirm,
    }


def expand(bases, prefixes=None, suffixes=None, typos=None):
    prefixes = prefixes if prefixes is not None else ["", "jarvis ", "hey jarvis ", "please ", "can you ", "just "]
    suffixes = suffixes if suffixes is not None else ["", " please", " now", " for me", " jarvis"]
    out = []
    for b in bases:
        out.append((b, "direct"))
        for p in prefixes:
            if p and rng.random() < 0.5:
                st = "polite" if ("please" in p or "can" in p) else "direct"
                out.append((p + b, st))
        for s in suffixes:
            if s and rng.random() < 0.35:
                out.append((b + s, "rushed" if "now" in s else "direct"))
    if typos:
        for t in typos:
            out.append((t, "stt_typo"))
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


def load_existing_seen():
    seen = set()
    for fname in os.listdir(OUT_DIR):
        if fname.startswith(("direct_01", "direct_02", "direct_03")) and fname.endswith(".jsonl"):
            with open(os.path.join(OUT_DIR, fname), encoding="utf-8") as f:
                for line in f:
                    if line.strip():
                        r = json.loads(line)
                        k = " ".join("".join(c for c in r["user"].lower() if c.isalnum() or c.isspace()).split())
                        seen.add(k)
    return seen


def build_messaging(seen):
    rows = []
    # send_message(sms|whatsapp|instagram|email, name, text)
    for app, verbs in [
        ("sms", ["text {n}: {t}", "sms {n} {t}", "send sms to {n} saying {t}", "message {n} {t}"]),
        ("whatsapp", ["whatsapp {n}: {t}", "send whatsapp to {n} saying {t}", "ping {n} on whatsapp {t}", "wa {n} {t}"]),
        ("instagram", ["dm {n} on instagram {t}", "insta dm {n} {t}", "message {n} on ig {t}", "send instagram dm to {n} saying {t}"]),
        ("email", ["email {n} about {t}", "send email to {n} saying {t}", "mail {n}: {t}", "drop an email to {n} about {t}"]),
    ]:
        c, att = 0, 0
        while c < 55 and att < 2000:
            att += 1
            n = rng.choice(CONTACTS)
            t = rng.choice(SHORT_MSGS)
            u = rng.choice(verbs).format(n=n, t=t)
            if rng.random() < 0.3:
                u = rng.choice(["jarvis ", "please "]) + u
            if dedup_emit(rows, seen, make_row(f"msg_s_{app[:2]}", len(rows) + 1, f"send_{app}", u,
                                               f"send_message({app},{n},{t})",
                                               f"Ready to send via {app} to {n}, sir. Confirm?", confirm=True)):
                c += 1

    # read_messages(sms|whatsapp|all, from?)
    for app in ["sms", "whatsapp", "all"]:
        c, att = 0, 0
        while c < 40 and att < 2000:
            att += 1
            use_from = rng.random() < 0.5
            n = rng.choice(CONTACTS)
            if use_from:
                u = rng.choice([f"any {app} message from {n}", f"read {app} from {n}", f"check {app} messages from {n}"]) if app != "all" else rng.choice([f"any message from {n}", f"read texts from {n}"])
                act = f"read_messages({app},{n})"
            else:
                u = rng.choice([f"read my {app} messages", f"check {app}", f"any new {app} texts"]) if app != "all" else rng.choice(["read my messages", "any new texts", "check my inbox", "read unread messages"])
                act = f"read_messages({app})"
            if dedup_emit(rows, seen, make_row(f"msg_r_{app[:2]}", len(rows) + 1, f"read_{app}", u, act, "Checking your messages, sir.")):
                c += 1

    # read_notifications(app?)
    fill_tool(rows, seen, "msg_rn", "read_notifications",
              expand(["read notifications", "read my notifications", "any notifications", "what did I miss",
                      "check notifications", "latest alerts", "new pings"]),
              "read_notifications", ["{notifications}"], 60)
    for app in ["WhatsApp", "Instagram", "Gmail", "Telegram", "Discord", "Messages", "Chrome"]:
        fill_tool(rows, seen, "msg_rna", f"read_notif_{app.lower()}",
                  expand([f"read {app} notifications", f"any {app} alerts", f"what did {app} say"], prefixes=["", "jarvis "], suffixes=[""]),
                  f"read_notifications({app})", [f"Checking {app} notifications: {{notifications}}"], 8)

    # notification_action(reply|dismiss|open|clear_all)
    fill_tool(rows, seen, "msg_na_clr", "notif_clear",
              expand(["clear notifications", "clear all notifications", "wipe notification shade", "dismiss all alerts", "nuke notifications"]),
              "notification_action(clear_all)", ["Notification shade cleared, sir.", "All quiet now, sir."], 55)
    for app in ["Chrome", "Instagram", "WhatsApp", "YouTube", "Telegram", "Gmail"]:
        fill_tool(rows, seen, "msg_na_dis", "notif_dismiss",
                  expand([f"dismiss {app}", f"clear {app} notification", f"swipe away {app}"], prefixes=["", "jarvis "], suffixes=[""]),
                  f"notification_action(dismiss,{app})", [f"Dismissed {app}, sir."], 7)
        fill_tool(rows, seen, "msg_na_opn", "notif_open",
                  expand([f"open {app} notification", f"tap {app} alert"], prefixes=["", "jarvis "], suffixes=[""]),
                  f"notification_action(open,{app})", [f"Opening {app} alert, sir."], 5)
    c, att = 0, 0
    while c < 45 and att < 2000:
        att += 1
        t = rng.choice(SHORT_MSGS)
        u = rng.choice([f"reply {t}", f"reply to that saying {t}", f"quick reply {t}", f"respond {t}", f"send reply {t}"])
        if rng.random() < 0.35:
            u = rng.choice(["jarvis ", "please "]) + u
        if dedup_emit(rows, seen, make_row("msg_na_rep", len(rows) + 1, "notif_reply", u,
                                           f"notification_action(reply,latest,{t})", f"Sending reply: '{t}', sir.", confirm=True)):
            c += 1
    return rows


def build_connectivity_dev(seen):
    rows = []
    # set_connectivity — exact balanced on/off for ALL 7 radios!
    radios = [
        ("wifi", "wi-fi", ["hi fi", "why fi", "wify"]),
        ("data", "mobile data", ["moble data", "cell data"]),
        ("airplane", "airplane mode", ["aeroplane mode", "flight mode"]),
        ("hotspot", "hotspot", ["hot spot", "tethering"]),
        ("bluetooth", "bluetooth", ["blue tooth", "bt"]),
        ("location", "location", ["gps", "loc"]),
        ("battery_saver", "battery saver", ["power saver", "low power mode"]),
    ]
    for radio, label, alts in radios:
        for st, verbs in [
            ("on", ["{r} on", "turn on {r}", "enable {r}", "switch on {r}", "fire up {r}", "activate {r}", "start {r}"]),
            ("off", ["{r} off", "turn off {r}", "disable {r}", "switch off {r}", "kill {r}", "deactivate {r}", "stop {r}"]),
        ]:
            bases = [v.format(r=radio.replace("_", " ")) for v in verbs] + [f"{label} {st}", f"turn {st} {label}"] + [f"{a} {st}" for a in alts]
            fill_tool(rows, seen, f"con_{radio[:2]}_{st}", f"conn_{radio}_{st}",
                      expand(bases), f"set_connectivity({radio},{st})",
                      [f"{label.title()} {'enabled' if st=='on' else 'disabled'}, sir.",
                       f"{label.title()} is {st}, sir."], 55)

    # connect_wifi(ssid)
    for ssid in WIFIS:
        fill_tool(rows, seen, "con_cw", f"connect_wifi_{ssid.lower()}",
                  expand([f"connect to {ssid}", f"switch wifi to {ssid}", f"join {ssid}", f"connect wifi {ssid}"],
                         prefixes=["", "jarvis ", "please "], suffixes=[""]),
                  f"connect_wifi({ssid})", [f"Connecting to {ssid}, sir."], 10)

    # set_private_dns
    for mode, bases in [
        ("adblock", ["adblock dns", "enable adblock dns", "turn on ad blocker dns", "private dns adblock", "block ads dns"]),
        ("off", ["private dns off", "disable private dns", "turn off dns", "kill private dns", "adblock dns off"]),
        ("auto", ["auto dns", "private dns auto", "automatic dns", "default dns"]),
        ("custom", ["custom dns", "set custom private dns", "use my dns"]),
    ]:
        fill_tool(rows, seen, f"con_dns_{mode[:3]}", f"dns_{mode}",
                  expand(bases), f"set_private_dns({mode})", [f"Private DNS set to {mode}, sir."], 30)

    # dev_control — developer options superpower!
    dev_specs = [
        ("wireless_debug", "wireless debug", ["adb wifi", "wifi debugging", "wireless adb", "wireless debugging"]),
        ("usb_debug", "usb debug", ["usb debugging", "adb usb", "wired debugging"]),
        ("animations", "animations", ["window animations", "ui animations", "system animations"]),
        ("show_taps", "show taps", ["touch indicator", "tap dots", "pointer taps"]),
        ("gpu_overdraw", "gpu overdraw", ["overdraw debug", "debug gpu overdraw"]),
        ("stay_awake", "dev stay awake", ["charging awake", "keep awake dev"]),
    ]
    for feat, lbl, alts in dev_specs:
        for st in ["on", "off"]:
            bases = [f"{lbl} {st}", f"turn {st} {lbl}", f"{'enable' if st=='on' else 'disable'} {lbl}"] + [f"{a} {st}" for a in alts]
            fill_tool(rows, seen, f"dev_{feat[:3]}_{st}", f"dev_{feat}_{st}",
                      expand(bases), f"dev_control({feat},{st})",
                      [f"{lbl.title()} turned {st}, sir."], 30)

    # network_info (adb_port, ip, wifi_name, speed, data_usage)
    ni_specs = [
        ("adb_port", ["what's my debug port", "adb port", "wireless debug port", "read out debug port", "give me the adb port", "wireless adb port number"],
         ["Wireless debug port is {port}, sir.", "Port {port}, sir. Ready to connect."]),
        ("ip", ["what's my ip", "give me my ip", "local ip address", "phone ip", "read my ip", "wlan ip"],
         ["Your local IP is {ip}, sir.", "IP is {ip}, sir."]),
        ("wifi_name", ["what wifi am I on", "connected network", "wifi ssid", "which network", "current wifi name"],
         ["Connected to {wifi}, sir."]),
        ("speed", ["internet speed", "network speed", "how fast is my wifi", "link speed", "check connection speed"],
         ["Checking network speed, sir."]),
        ("data_usage", ["what's using my data", "data usage", "mobile data consumed", "how much data used", "check data usage"],
         ["Pulling data usage stats, sir."]),
    ]
    for q, bases, reps in ni_specs:
        fill_tool(rows, seen, f"net_{q[:3]}", f"network_info_{q}",
                  expand(bases), f"network_info({q})", reps, 45)

    # qr_scan
    fill_tool(rows, seen, "con_qr", "qr_scan",
              expand(["scan qr", "scan a qr", "open qr scanner", "read this qr code", "qr code scan", "scan barcode"]),
              "qr_scan", ["QR scanner open, sir. Point away."], 45)
    return rows


def build_camera_media(seen):
    rows = []
    # take_photo(back|front, mode?)
    tp_specs = [
        ("back", "auto", ["take a photo", "take photo", "snap a picture", "click a photo", "shoot a photo", "capture photo"]),
        ("front", "auto", ["selfie", "take a selfie", "front camera photo", "snap a selfie", "click a selfie"]),
        ("back", "portrait", ["portrait shot", "take a portrait", "bokeh photo", "portrait mode shot"]),
        ("back", "bw", ["black and white photo", "monochrome shot", "bw photo", "take it in black and white"]),
        ("back", "zoom", ["zoomed photo", "telephoto shot", "zoom in and shoot", "close up photo"]),
    ]
    for lens, mode, bases in tp_specs:
        act = f"take_photo({lens})" if mode == "auto" else f"take_photo({lens},{mode})"
        fill_tool(rows, seen, f"cam_{lens[0]}{mode[0]}", f"take_photo_{lens}_{mode}",
                  expand(bases), act, [f"Capturing {mode if mode!='auto' else lens} shot, sir."],
                  55 if mode == "auto" else 35)

    # record_video(start/stop) — balanced!
    for st, bases, reps in [
        ("start", ["record video", "record a video", "start recording", "shoot a video", "start video", "roll camera"],
         ["Recording video, sir. Action.", "Rolling, sir."]),
        ("stop", ["stop video", "stop recording", "end video", "cut recording", "finish video", "save video"],
         ["Cut. Video saved, sir.", "Recording stopped, sir."]),
    ]:
        fill_tool(rows, seen, f"cam_rv_{st}", f"record_video_{st}",
                  expand(bases), f"record_video({st})", reps, 60)

    # last_photo(show|share, target?)
    fill_tool(rows, seen, "cam_lp_shw", "last_photo_show",
              expand(["show last photo", "show me the last photo", "open latest picture", "last shot", "recent photo"]),
              "last_photo(show)", ["Opening your latest shot, sir."], 50)
    for tgt in ["WhatsApp", "Instagram", "Telegram", "Gmail", "Quick Share"]:
        fill_tool(rows, seen, "cam_lp_shr", f"last_photo_share_{tgt.lower().replace(' ','_')}",
                  expand([f"share last photo to {tgt}", f"send that to {tgt}", f"share it on {tgt}"], prefixes=["", "jarvis "], suffixes=[""]),
                  f"last_photo(share,{tgt})", [f"Sharing latest photo to {tgt}, sir."], 11)

    # media_control
    mc_specs = [
        ("play", ["play", "start music", "resume playback", "hit play"]),
        ("pause", ["pause", "pause music", "hold playback", "pause track", "freeze music"]),
        ("resume", ["resume", "resume music", "continue playing", "unpause"]),
        ("next", ["next song", "next track", "skip", "skip track", "skip this one"]),
        ("prev", ["previous song", "previous track", "go back track", "skip back", "last song"]),
        ("restart", ["restart song", "replay track", "from the top", "start song over"]),
    ]
    for act, bases in mc_specs:
        fill_tool(rows, seen, f"med_{act[:3]}", f"media_{act}",
                  expand(bases), f"media_control({act})", [f"Media: {act}, sir."], 45)

    # play_media(query, app?) — APP-AGNOSTIC (Joytify, Spotify, YT Music, JioSaavn, Gaana, Apple Music, VLC...)!
    c, att = 0, 0
    while c < 180 and att < 4000:
        att += 1
        q = rng.choice(SONGS)
        use_app = rng.random() < 0.72
        if use_app:
            app = rng.choice(MUSIC_APPS)
            u = rng.choice([
                f"fire music on {app}",
                f"play {q} on {app}",
                f"play music on {app}",
                f"put on {q} using {app}",
                f"search {q} on {app}",
                f"start {q} in {app}",
            ])
            if u.startswith("fire music") or u.startswith("play music"):
                q_final = "music"
            else:
                q_final = q
            act = f"play_media({q_final},{app})"
            rep = f"Firing up {q_final} on {app}, sir."
        else:
            u = rng.choice([f"play {q}", f"put on {q}", f"play some {q}", f"start {q}"])
            act = f"play_media({q})"
            rep = f"Playing {q}, sir."
        if rng.random() < 0.25:
            u = rng.choice(["jarvis ", "please "]) + u
        if dedup_emit(rows, seen, make_row("med_pm", len(rows) + 1, "play_media", u, act, rep)):
            c += 1
    return rows


def build_time_notes_memory(seen):
    rows = []
    # alarm_action
    times = ["05:30", "06:00", "06:30", "07:00", "07:30", "08:00", "08:30", "09:00", "10:00", "14:00", "18:00", "21:30"]
    c, att = 0, 0
    while c < 90 and att < 2500:
        att += 1
        tm = rng.choice(times)
        hr, mn = tm.split(":")
        h = int(hr)
        disp = f"{h if h<=12 else h-12}:{mn} {'am' if h<12 else 'pm'}" if mn != "00" else f"{h if h<=12 else h-12} {'am' if h<12 else 'pm'}"
        u = rng.choice([f"set alarm for {disp}", f"wake me at {disp}", f"alarm {disp}", f"put an alarm at {disp}"])
        if rng.random() < 0.3:
            u = rng.choice(["jarvis ", "please "]) + u
        if dedup_emit(rows, seen, make_row("tim_al_set", len(rows) + 1, "alarm_set", u, f"alarm_action(set,{tm})", f"Alarm set for {tm}, sir.")):
            c += 1
    fill_tool(rows, seen, "tim_al_can", "alarm_cancel", expand(["cancel alarm", "delete alarm", "remove my alarm", "turn off alarm", "clear alarm"]), "alarm_action(cancel)", ["Alarm cancelled, sir."], 45)
    fill_tool(rows, seen, "tim_al_snz", "alarm_snooze", expand(["snooze", "snooze alarm", "five more minutes", "snooze it", "hit snooze"]), "alarm_action(snooze)", ["Snoozed, sir. Don't make a habit of it."], 45)
    fill_tool(rows, seen, "tim_al_lst", "alarm_list", expand(["list alarms", "what alarms are set", "show my alarms", "check alarms", "next alarm"]), "alarm_action(list)", ["Checking your alarms, sir."], 45)

    # timer_action
    durs = [("30", "30 seconds"), ("45", "45 seconds"), ("60", "1 minute"), ("120", "2 minutes"),
            ("180", "3 minutes"), ("240", "4 minutes"), ("300", "5 minutes"), ("420", "7 minutes"),
            ("600", "10 minutes"), ("720", "12 minutes"), ("900", "15 minutes"), ("1200", "20 minutes"),
            ("1500", "25 minutes"), ("1800", "30 minutes"), ("2700", "45 minutes"), ("3000", "50 minutes"),
            ("3600", "60 minutes"), ("5400", "90 minutes")]
    c, att = 0, 0
    while c < 85 and att < 3000:
        att += 1
        sec, lbl = rng.choice(durs)
        u = rng.choice([f"set timer for {lbl}", f"{lbl} timer", f"alert me in {lbl}", f"countdown {lbl}",
                        f"timer {lbl}", f"start a {lbl} timer", f"ping me in {lbl}", f"notify me after {lbl}"])
        if rng.random() < 0.35:
            u = rng.choice(["jarvis ", "please ", "hey jarvis "]) + u
        if dedup_emit(rows, seen, make_row("tim_tm_set", len(rows) + 1, "timer_set", u, f"timer_action(set,{sec})", f"{lbl.title()} timer started, sir.")):
            c += 1
    fill_tool(rows, seen, "tim_tm_can", "timer_cancel", expand(["cancel timer", "stop timer", "kill the timer", "clear timer"]), "timer_action(cancel)", ["Timer cancelled, sir."], 40)
    fill_tool(rows, seen, "tim_tm_pau", "timer_pause", expand(["pause timer", "freeze timer", "hold the timer"]), "timer_action(pause)", ["Timer paused, sir."], 30)
    fill_tool(rows, seen, "tim_tm_chk", "timer_check", expand(["how much time left", "check timer", "timer status", "time remaining on timer"]), "timer_action(check)", ["Checking the timer, sir."], 40)

    # set_reminder
    rems = [("call mom", "5 pm"), ("push code", "tonight"), ("drink water", "1 hour"), ("submit lab", "tomorrow 9 am"),
            ("check kaggle run", "20 minutes"), ("buy charger", "evening"), ("pay wifi bill", "friday"), ("charge phone", "10 pm")]
    for txt, whn in rems:
        fill_tool(rows, seen, "tim_rem", "set_reminder",
                  expand([f"remind me to {txt} at {whn}", f"remind me to {txt} in {whn}", f"reminder: {txt} {whn}"],
                         prefixes=["", "jarvis ", "please "], suffixes=[""]),
                  f"set_reminder({txt},{whn})", [f"Reminder locked: {txt} ({whn}), sir."], 10)

    # calendar_action
    fill_tool(rows, seen, "tim_cal_rd", "calendar_read", expand(["what's on my calendar", "read my agenda", "today's schedule", "any events today", "check calendar"]), "calendar_action(read)", ["Pulling your schedule, sir."], 45)
    fill_tool(rows, seen, "tim_cal_nx", "calendar_next", expand(["next event", "what's next on my calendar", "upcoming meeting", "when is my next class"]), "calendar_action(next)", ["Checking your next event, sir."], 40)
    for ev in ["viva tomorrow 10am", "team sync friday 3pm", "exam monday 9am", "demo next tuesday", "dentist saturday 11am"]:
        fill_tool(rows, seen, "tim_cal_ad", "calendar_add", expand([f"add event {ev}", f"schedule {ev}", f"put {ev} on calendar"], prefixes=["", "jarvis "], suffixes=[""]), f"calendar_action(add,{ev})", [f"Added to calendar: {ev}, sir."], 9)

    # note_action (DB)
    notes = ["buy thermal paste", "fix gradle memory flag", "test opencl on mali", "backup preloader first",
             "compare qwen vs gemma", "bring lab notebook", "pick up parcel", "update dataset validator"]
    for nt in notes:
        fill_tool(rows, seen, "db_note_ad", "note_add", expand([f"note this: {nt}", f"save a note {nt}", f"jot down {nt}"], prefixes=["", "jarvis "], suffixes=[""]), f"note_action(add,{nt})", [f"Noted: {nt}, sir."], 6)
        fill_tool(rows, seen, "db_note_sr", "note_search", expand([f"find note about {nt.split()[0]}", f"search notes for {nt.split()[-1]}"], prefixes=["", "jarvis "], suffixes=[""]), f"note_action(search,{nt.split()[-1]})", ["Searching your notes, sir."], 5)
    fill_tool(rows, seen, "db_note_rd", "note_read", expand(["read my notes", "show all notes", "check my notes", "list notes"]), "note_action(read)", ["Reading your notes, sir."], 40)
    fill_tool(rows, seen, "db_note_dl", "note_delete", expand(["delete last note", "remove that note", "wipe that note"]), "note_action(delete,last)", ["Note removed, sir."], 25)

    # memory_action (DB)
    facts = [("bike", "tyre pressure is 32"), ("mom", "birthday is in March"), ("dad", "shoe size is 9"),
             ("server", "runs on port 8090"), ("rohan", "prefers calls after 8 pm"), ("wifi", "router reset pin is on bottom")]
    for top, fc in facts:
        fill_tool(rows, seen, "db_mem_rm", "mem_remember", expand([f"remember {top}: {fc}", f"keep in mind {top} {fc}"], prefixes=["", "jarvis "], suffixes=[""]), f"memory_action(remember,{top},{fc})", [f"Locked into memory, sir."], 7)
        fill_tool(rows, seen, "db_mem_rc", "mem_recall", expand([f"what do you know about {top}", f"recall {top}", f"check memory for {top}"], prefixes=["", "jarvis "], suffixes=[""]), f"memory_action(recall,{top})", [f"Searching memory for {top}, sir."], 6)
        fill_tool(rows, seen, "db_mem_fg", "mem_forget", expand([f"forget {top}", f"delete memory about {top}"], prefixes=["", "jarvis "], suffixes=[""]), f"memory_action(forget,{top})", [f"Forgotten, sir. Never heard of it."], 5)
    fill_tool(rows, seen, "db_mem_ls", "mem_list", expand(["list your memories", "what do you remember", "show stored facts"]), "memory_action(list)", ["Listing saved facts, sir."], 25)

    # birthday_action (DB)
    fill_tool(rows, seen, "db_bd_up", "bday_upcoming", expand(["whose birthday is coming up", "birthdays this week", "birthdays this month", "upcoming birthdays", "any birthdays soon"]), "birthday_action(upcoming,month)", ["Checking the birthday sheet, sir."], 50)
    for n, dt in [("Rohan", "March 15"), ("Priya", "July 22"), ("Kabir", "November 4"), ("Mom", "May 10"), ("Dad", "August 19")]:
        fill_tool(rows, seen, "db_bd_ad", "bday_add", expand([f"add {n}'s birthday {dt}", f"save birthday {n} {dt}"], prefixes=["", "jarvis "], suffixes=[""]), f"birthday_action(add,{n} {dt})", [f"Birthday saved: {n} ({dt}), sir."], 7)
        fill_tool(rows, seen, "db_bd_ws", "bday_wish", expand([f"wish {n} happy birthday", f"send birthday wish to {n}"], prefixes=["", "jarvis "], suffixes=[""]), f"birthday_action(wish,{n})", [f"Drafted a wish for {n}, sir. Confirm to send?"], 6, confirm=True)

    # list_action (shopping|todo|ideas|watch) — category-realistic items!
    list_item_map = {
        "shopping": ["milk", "eggs", "coffee", "thermal paste", "usb-c cable", "bread", "oatmeal", "batteries", "protein powder"],
        "todo": ["push code", "fix gradle build", "review dataset", "read paper", "backup photos", "test 90hz battery", "pair wireless adb", "reply to prof"],
        "ideas": ["build local vector db", "add thermal graph widget", "automate nightly backup", "offline voice memo index", "gesture quick launcher", "battery drain notifier"],
        "watch": ["inception", "dune", "dark knight", "interstellar", "oppenheimer", "silicon valley", "mr robot", "iron man"],
    }
    for lst, items_pool in list_item_map.items():
        c, att = 0, 0
        while c < 25 and att < 1500:
            att += 1
            it = rng.choice(items_pool)
            act = rng.choice(["add", "read", "check_off", "clear"])
            if act == "add":
                u = f"add {it} to {lst} list"
                a = f"list_action({lst},add,{it})"
            elif act == "read":
                u = rng.choice([f"read my {lst} list", f"what's on my {lst} list", f"show {lst} list"])
                a = f"list_action({lst},read)"
            elif act == "check_off":
                u = f"check off {it} from {lst}"
                a = f"list_action({lst},check_off,{it})"
            else:
                u = f"clear my {lst} list"
                a = f"list_action({lst},clear)"
            if rng.random() < 0.3:
                u = "jarvis " + u
            if dedup_emit(rows, seen, make_row("db_lst", len(rows) + 1, f"list_{lst}_{act}", u, a, f"{lst.title()} list updated, sir.")):
                c += 1

    # expense_action (DB)
    c, att = 0, 0
    while c < 60 and att < 2000:
        att += 1
        amt = rng.choice([20, 40, 60, 80, 120, 150, 250, 400, 500, 999, 1200])
        cat = rng.choice(EXP_CATS)
        u = rng.choice([f"spent {amt} on {cat}", f"log expense {amt} {cat}", f"paid {amt} for {cat}", f"add {amt} expense for {cat}"])
        if dedup_emit(rows, seen, make_row("db_exp_a", len(rows) + 1, "expense_add", u, f"expense_action(add,{amt},{cat})", f"Logged {amt} under {cat}, sir.")):
            c += 1
    fill_tool(rows, seen, "db_exp_s", "expense_summary", expand(["how much did I spend this week", "expense summary", "monthly spending", "total expenses", "check my spending", "budget check"]), "expense_action(summary,week)", ["Pulling your spending summary, sir."], 45)

    # utility_calc
    calcs = [("math", "18% of 2400"), ("math", "256 * 8"), ("math", "1500 / 12"), ("math", "45 + 78"),
             ("unit", "100 miles in km"), ("unit", "5 gb in mb"), ("unit", "72 f in c"), ("unit", "2.5 kg in lbs"),
             ("countdown", "exam"), ("countdown", "hackathon"), ("countdown", "my birthday")]
    for tp, ex in calcs:
        fill_tool(rows, seen, f"utl_{tp[:3]}", f"util_{tp}", expand([f"calculate {ex}" if tp=="math" else (f"convert {ex}" if tp=="unit" else f"days until {ex}"), ex], prefixes=["", "jarvis ", "what is "], suffixes=[""]), f"utility_calc({tp},{ex})", ["{result}"], 6)
    fill_tool(rows, seen, "utl_tim", "util_time", expand(["what time is it", "current time", "tell me the time", "time please", "what's the clock say"]), "utility_calc(time)", ["It's {time}, sir."], 50)
    fill_tool(rows, seen, "utl_dat", "util_date", expand(["what date is it", "today's date", "what day is today", "tell me the date"]), "utility_calc(date)", ["Today is {date}, sir."], 45)

    return rows


def write_jsonl(name, rows):
    p = os.path.join(OUT_DIR, name)
    with open(p, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Wrote {name}: {len(rows)} rows")


def main():
    seen = load_existing_seen()
    m = build_messaging(seen)
    c = build_connectivity_dev(seen)
    cam = build_camera_media(seen)
    t = build_time_notes_memory(seen)
    write_jsonl("direct_04_messaging.jsonl", m)
    write_jsonl("direct_05_connectivity_dev.jsonl", c)
    write_jsonl("direct_06_camera_media.jsonl", cam)
    write_jsonl("direct_07_time_notes_memory.jsonl", t)
    print(f"Part 2 total: {len(m) + len(c) + len(cam) + len(t)} unique rows")


if __name__ == "__main__":
    main()
