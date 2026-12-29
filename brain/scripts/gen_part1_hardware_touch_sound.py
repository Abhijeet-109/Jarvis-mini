"""High-quality Jarvis v2.1 Shard Generator — Part 1 (37 tools: Power/Display, Touch/Nav, Sound/Calling).

Focus: Abhijeet's crisp English / developer / Tony-Stark register, balanced opposite pairs,
~15% realistic STT noise & word-order flips, zero template leaks, fictional contacts only.
"""
import json
import os
import random

OUT_DIR = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "data", "shards"))
os.makedirs(OUT_DIR, exist_ok=True)
rng = random.Random(20261229)

CONTACTS = ["Mom", "Mum", "Dad", "Rohan", "Priya", "Aarav", "Kabir", "Neha", "Vikram", "Ananya",
            "Siddharth", "Karan", "Meera", "Arjun", "Tanvi", "Nikhil", "Ishaan", "Riya", "Dev", "Sneha",
            "Prof Sharma", "Alex", "Sam", "Boss", "Maya"]
APPS = ["YouTube", "Chrome", "WhatsApp", "Instagram", "Termux", "Spotify", "Joytify", "YouTube Music",
        "JioSaavn", "Gaana", "Settings", "Camera", "Maps", "Gmail", "Calendar", "Calculator",
        "Telegram", "Discord", "GitHub", "Files", "Clock", "Gallery", "Reddit", "X", "Notes", "VS Code"]
TAP_TARGETS = ["send", "allow", "deny", "ok", "okay", "next", "cancel", "save", "submit", "skip",
               "retry", "back", "confirm", "continue", "done", "accept", "dismiss", "reply", "search",
               "the first one", "the second one", "the third one", "the top result", "number 1",
               "number 2", "number 3", "number 4", "number 5", "number 6", "play", "pause", "share",
               "settings", "menu", "more options", "close", "install", "open", "delete", "edit",
               "attach", "call button", "speaker icon", "download", "like", "subscribe", "comment"]
SAMPLE_TEXTS = [
    "running late be there in 10", "on my way sir", "check the latest commit", "meet at the lab",
    "done with the build", "call me when free", "looks solid ship it", "give me five minutes",
    "heading home now", "send the report please", "all tests passed", "reviewing the PR now",
    "see you tomorrow morning", "stuck in traffic", "grabbing coffee first", "forgot my charger",
    "pushing the hotfix", "battery is low texting fast", "ready when you are", "let's sync at 8",
    "need the wifi password", "lunch at 1?", "check whatsapp", "happy birthday!", "got it thanks",
    "please share the slides", "good morning", "good night", "I'll call you back", "almost there"
]

STYLES = ["direct", "clipped", "polite", "casual", "rushed", "stt_typo", "word_order"]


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


def expand_phrases(bases, prefixes=None, suffixes=None, typos=None):
    """Build natural varied English utterances without dull template stamping."""
    prefixes = prefixes if prefixes is not None else ["", "jarvis ", "hey jarvis ", "yo jarvis ", "please ", "can you ", "could you ", "just "]
    suffixes = suffixes if suffixes is not None else ["", " please", " now", " right now", " for me", " jarvis", " asap", " quickly"]
    out = []
    for b in bases:
        out.append((b, "direct"))
        for p in prefixes:
            if p and rng.random() < 0.55:
                st = "polite" if "please" in p or "could" in p or "can you" in p else ("casual" if "yo" in p or "hey" in p else "direct")
                out.append((p + b, st))
        for s in suffixes:
            if s and rng.random() < 0.42:
                st = "rushed" if s.strip() in ("now", "right now", "asap", "quickly") else ("polite" if "please" in s else "direct")
                out.append((b + s, st))
    if typos:
        for t in typos:
            out.append((t, "stt_typo"))
    rng.shuffle(out)
    return out


def fill_tool(rows, seen, prefix, fam, candidates, actions, replies, target_n, confirm=False):
    added = 0
    for user, style in candidates:
        if added >= target_n:
            break
        u = user.strip()
        if not u:
            continue
        if dedup_emit(rows, seen, make_row(prefix, len(rows) + 1, fam, u, actions, rng.choice(replies), style=style, confirm=confirm)):
            added += 1
    return added


def build_power_screen(seen):
    rows = []
    # lock_phone (target ~160 — high frequency + inverted word order!)
    lock_bases = [
        "lock it", "lock phone", "lock my phone", "lock the phone", "lock screen",
        "lock the screen", "lock my device", "lock device", "off the phone", "phone off",
        "phone the off", "turn the phone off", "turn off the phone", "put the phone to sleep",
        "screen off", "sleep screen", "sleep the device", "kill the screen", "shut the screen",
        "lock up", "lock everything", "secure the phone", "secure my device", "blank the screen",
        "go to sleep screen", "put it to sleep", "shut it down screen", "screen lock",
        "device off", "lock this", "lock right now", "lock my handset", "lock the mobile",
        "mobile lock", "off screen", "screen the off", "turn off screen", "switch off screen",
        "lock down the screen", "lock away", "close the screen", "blackout screen", "nap time screen",
        "sleep phone", "lock phone now", "turn screen dark and lock", "lock it up", "put screen off",
    ]
    lock_typos = [
        "lok phone", "loc the phone", "lock fone", "off da phone", "phoen the off",
        "lock my fone", "screen lok", "lok screen", "lock my devic", "off my phone",
        "lck it", "lock scren", "sleep the fone", "lock the fone", "lok it up",
    ]
    fill_tool(rows, seen, "pwr_lock", "lock_phone",
              expand_phrases(lock_bases, typos=lock_typos),
              "lock_phone",
              ["Locked, sir.", "Phone locked, sir.", "Secured, sir.", "Screen off and locked, sir.",
               "Going dark, sir.", "All locked up, sir.", "Done. Safe and sound, sir.", "Lights out on the display, sir."],
              160)

    # unlock_phone (exact opposite balance ~160!)
    unlock_bases = [
        "unlock", "unlock it", "unlock phone", "unlock my phone", "unlock the phone",
        "unlock screen", "unlock my device", "unlock the device", "let me in", "open the phone",
        "open my phone", "open the screen", "wake and unlock", "wake up the phone", "wake my phone",
        "remove lock", "bypass lock screen", "open lock screen", "get me in", "access my phone",
        "unlock handset", "unlock mobile", "turn screen on and unlock", "open up my device",
        "wake screen and let me in", "drop the lock", "open the lock", "let me into the phone",
        "unlock this device", "grant access", "open Sesame phone", "wake it up", "bring the screen up",
        "unlock my mobile", "open my lock", "unlock device please", "show home screen from lock",
        "let me past lock", "clear the lock", "enter my phone", "open device lock",
        "wake phone and unlock", "unlock it now", "open phone lock", "lift the lock",
        "unlock immediately", "wake and open phone", "unlock my screen",
    ]
    unlock_typos = [
        "unlok phone", "unlock my fone", "unloc it", "unlok screen", "unlok my devic",
        "let me inn", "open my fone", "un lock phone", "unlock scren", "wake and unlok",
        "unlk it", "unlock da phone", "open fone", "unlock moble", "unlok my phone",
    ]
    fill_tool(rows, seen, "pwr_unlock", "unlock_phone",
              expand_phrases(unlock_bases, typos=unlock_typos),
              "unlock_phone",
              ["Unlocking now, sir. Confirm when prompted.", "Ready to unlock, sir.",
               "Opening access, sir. PIN confirmation required.", "Waking and awaiting confirmation, sir.",
               "Right away, sir. Security check active."],
              160, confirm=True)

    # emergency_photo (ZERO humor — urgent tone!)
    emg_bases = [
        "emergency photo", "snap proof", "quick capture", "take emergency photo",
        "snap something quick I need proof", "snap proof now", "urgent photo", "capture proof",
        "take a photo right now urgent", "quick photo evidence", "grab a proof shot",
        "capture evidence", "snap it fast", "emergency snap", "take evidence photo",
        "capture right now", "quick urgent capture", "need a photo immediately",
        "snap fast proof", "panic photo", "record proof shot", "instant photo capture",
        "fast capture evidence", "shoot proof", "snap now emergency", "urgent camera snap",
        "grab evidence now", "emergency shot", "quick shot for proof", "take fast proof photo",
    ]
    fill_tool(rows, seen, "pwr_emg", "emergency_photo",
              expand_phrases(emg_bases, typos=["emergancy photo", "emrgency snap", "snap pruf", "urgent foto"]),
              "emergency_photo",
              ["Captured, sir.", "Photo taken, sir.", "Saved immediately, sir.", "Done. Evidence captured, sir."],
              90)

    # power_menu
    pm_bases = [
        "power menu", "show power menu", "open power menu", "show shutdown options",
        "open shutdown menu", "bring up power options", "power dialog", "show restart options",
        "display power menu", "power button menu", "show me the power menu", "open power dialog",
        "shutdown menu", "restart menu", "power choices", "long press power button",
        "show reboot options", "system power menu", "open power options", "power screen",
    ]
    fill_tool(rows, seen, "pwr_menu", "power_menu",
              expand_phrases(pm_bases, typos=["powr menu", "pwer menu", "shut down menu", "shw power menu"]),
              "power_menu",
              ["Power menu is up, sir.", "Showing power options, sir.", "Here you go, sir."],
              65)

    # reboot_device(mode)
    for mode, bases, reps in [
        ("normal", ["reboot", "reboot phone", "restart phone", "restart my phone", "restart device",
                    "reboot the device", "restart yourself", "do a reboot", "power cycle the phone",
                    "soft reboot", "cycle power", "reboot android", "restart system", "bounce the phone"],
         ["Confirm reboot, sir?", "Reboot requested. Please confirm, sir.", "Ready to restart. Confirm, sir."]),
        ("recovery", ["reboot to recovery", "boot into recovery", "restart to recovery", "recovery mode",
                      "enter recovery mode", "reboot recovery", "boot recovery partition", "go to recovery",
                      "restart in recovery", "open recovery mode", "boot twrp", "boot orangefox"],
         ["Confirm reboot into recovery, sir?", "Recovery mode queued. Please confirm, sir."]),
        ("bootloader", ["reboot to bootloader", "boot to bootloader", "reboot fastboot", "fastboot mode",
                        "enter fastboot", "boot into fastboot", "restart to bootloader", "open bootloader",
                        "reboot lk", "bootloader mode", "drop to fastboot"],
         ["Confirm reboot into bootloader, sir?", "Fastboot mode queued. Confirm to proceed, sir."]),
    ]:
        fill_tool(rows, seen, f"pwr_reb_{mode[:3]}", f"reboot_{mode}",
                  expand_phrases(bases, typos=[f"rebot {mode}" if mode != "normal" else "rebot phone"]),
                  f"reboot_device({mode})", reps, 45 if mode == "normal" else 30, confirm=True)

    # take_screenshot
    ss_bases = [
        "screenshot", "take a screenshot", "take screenshot", "screenshot that", "capture screen",
        "capture the screen", "grab a screenshot", "grab the screen", "cap this", "snap the screen",
        "screen capture", "save this screen", "screenshot this", "take screen cap", "screen grab",
        "capture this page", "snap my screen", "get a screenshot", "screenshot right now",
        "shoot the screen", "take a cap", "screen shot please", "save screen image", "copy screen image",
    ]
    fill_tool(rows, seen, "pwr_ss", "take_screenshot",
              expand_phrases(ss_bases, typos=["screnshot", "screen shot", "scren shot", "tak screenshot", "captur screen"]),
              "take_screenshot",
              ["Captured, sir.", "Screenshot saved, sir.", "Got it on record, sir.", "Snapped and saved, sir.", "Done. Framed for posterity, sir."],
              100)

    # record_screen(on/off) — exact balanced pair
    for state, bases, reps in [
        ("on", ["record screen", "record the screen", "start screen recording", "start recording screen",
                "screen record on", "capture video of screen", "begin screen capture", "record my screen",
                "turn on screen recorder", "enable screen recording", "start capturing my display",
                "record this display", "screen rec on", "start video capture of screen", "record display"],
         ["Screen recording started, sir.", "Recording the display, sir.", "Rolling screen capture, sir."]),
        ("off", ["stop screen recording", "stop recording screen", "screen record off", "end screen recording",
                 "finish recording screen", "turn off screen recorder", "halt screen capture",
                 "stop capturing screen", "screen rec off", "disable screen recording", "stop display recording",
                 "save screen recording", "stop recording my screen", "cut screen capture", "end video capture"],
         ["Screen recording stopped, sir.", "Recording saved, sir.", "Display capture ended, sir."]),
    ]:
        fill_tool(rows, seen, f"pwr_rs_{state}", f"record_screen_{state}",
                  expand_phrases(bases), f"record_screen({state})", reps, 70)

    # set_brightness(0-100)
    bri_vals = [0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60, 65, 70, 75, 80, 85, 90, 95, 100]
    bri_templates = [
        "brightness {v}", "set brightness to {v}", "set brightness {v} percent", "screen brightness {v}",
        "put brightness at {v}", "screen to {v}", "make brightness {v}", "brightness level {v}",
        "dial brightness to {v}", "display at {v} percent", "set display brightness to {v}",
        "jarvis brightness {v}", "drop screen to {v}", "crank brightness to {v}", "brightness {v} percent please",
    ]
    bri_added = 0
    while bri_added < 160:
        v = rng.choice(bri_vals)
        t = rng.choice(bri_templates)
        if v > 50 and "drop" in t:
            continue
        if v < 50 and "crank" in t:
            continue
        u = t.format(v=v)
        if dedup_emit(rows, seen, make_row("pwr_sb", len(rows) + 1, "set_brightness", u,
                                           f"set_brightness({v})",
                                           rng.choice([f"Brightness set to {v} percent, sir.",
                                                       f"Display at {v}%, sir.",
                                                       f"Dialed to {v} percent, sir."]))):
            bri_added += 1
    for u, v in [("full bright", 100), ("max brightness", 100), ("full brightness", 100), ("brightness full", 100),
                 ("minimum brightness", 5), ("lowest brightness", 5), ("brightness min", 5), ("half brightness", 50),
                 ("brightness mid", 50), ("dimmest screen possible", 1)]:
        dedup_emit(rows, seen, make_row("pwr_sb", len(rows) + 1, "set_brightness", u,
                                        f"set_brightness({v})", f"Brightness set to {v} percent, sir."))

    # adjust_brightness(+/-delta) — strict balanced +/-!
    for sign, words, deltas, reps in [
        ("+", ["brightness up", "turn up brightness", "increase brightness", "brighter", "make it brighter",
               "screen brighter", "raise brightness", "boost brightness", "bump brightness up", "lighter screen",
               "crank brightness up", "a bit brighter", "more brightness", "turn the display up", "brighten screen"],
         [10, 15, 20, 25, 30],
         ["Brightening by {d} percent, sir.", "Raised brightness {d}%, sir.", "Letting a bit more light in — up {d}%, sir."]),
        ("-", ["brightness down", "turn down brightness", "decrease brightness", "dimmer", "dim the screen",
               "dim it", "make it dimmer", "screen dimmer", "lower brightness", "reduce brightness",
               "drop brightness", "a bit dimmer", "less brightness", "darker screen", "soften the display"],
         [10, 15, 20, 25, 30],
         ["Dimming by {d} percent, sir.", "Lowered brightness {d}%, sir.", "Easy on the eyes — down {d}%, sir."]),
    ]:
        c = 0
        while c < 110:
            w = rng.choice(words)
            d = rng.choice(deltas)
            use_num = rng.random() < 0.45
            u = f"{w} by {d}" if use_num else w
            if rng.random() < 0.35:
                u = rng.choice(["jarvis ", "please ", "hey jarvis "]) + u
            if dedup_emit(rows, seen, make_row(f"pwr_ab{'p' if sign=='+' else 'm'}", len(rows) + 1,
                                               f"adjust_brightness_{'up' if sign=='+' else 'down'}",
                                               u, f"adjust_brightness({sign}{d})",
                                               rng.choice(reps).format(d=d))):
                c += 1

    # set_auto_brightness(on/off) — exact balanced pair
    for state, bases, reps in [
        ("on", ["auto brightness on", "turn on auto brightness", "enable auto brightness", "adaptive brightness on",
                "automatic brightness", "let the phone handle brightness", "auto dim on", "sensor brightness on"],
         ["Auto brightness enabled, sir.", "Adaptive brightness is on, sir."]),
        ("off", ["auto brightness off", "turn off auto brightness", "disable auto brightness", "adaptive brightness off",
                 "manual brightness", "stop auto adjusting brightness", "auto dim off", "manual screen mode"],
         ["Auto brightness disabled, sir.", "Manual brightness control active, sir."]),
    ]:
        fill_tool(rows, seen, f"pwr_auto_{state}", f"set_auto_brightness_{state}",
                  expand_phrases(bases), f"set_auto_brightness({state})", reps, 65)

    # set_refresh_rate(60|90|auto) — RMX2151 90Hz gem!
    for hz, bases, reps in [
        ("90", ["90 hertz", "90hz", "switch to 90hz", "set refresh rate to 90", "high refresh rate",
                "smooth mode", "enable 90 hertz", "max refresh rate", "fast screen mode", "fluid display"],
         ["Switched to 90 Hz, sir. Silky smooth.", "90 Hz active, sir."]),
        ("60", ["60 hertz", "60hz", "drop to 60", "set refresh rate to 60", "low refresh rate",
                "standard refresh rate", "battery saving refresh rate", "save battery screen", "lock 60hz"],
         ["Dropped to 60 Hz, sir. Battery will thank you.", "60 Hz active, sir."]),
        ("auto", ["auto refresh rate", "dynamic refresh rate", "adaptive refresh rate", "refresh rate auto",
                  "let display pick hertz", "automatic refresh rate", "smart refresh rate"],
         ["Refresh rate set to auto, sir.", "Adaptive Hz enabled, sir."]),
    ]:
        fill_tool(rows, seen, f"pwr_hz_{hz}", f"set_refresh_rate_{hz}",
                  expand_phrases(bases), f"set_refresh_rate({hz})", reps, 55)

    # set_screen_timeout(seconds)
    to_pairs = [(15, "15 seconds"), (30, "30 seconds"), (60, "1 minute"), (120, "2 minutes"),
                (300, "5 minutes"), (600, "10 minutes"), (900, "15 minutes"), (1800, "30 minutes")]
    c = 0
    while c < 100:
        sec, lbl = rng.choice(to_pairs)
        tmpl = rng.choice([
            "screen timeout {l}", "set screen timeout to {l}", "keep screen on for {l}",
            "auto lock after {l}", "sleep after {l}", "turn off screen after {l}",
            "display timeout {l}", "lock timeout {l}",
        ])
        u = tmpl.format(l=lbl)
        if rng.random() < 0.3:
            u = "jarvis " + u
        if dedup_emit(rows, seen, make_row("pwr_to", len(rows) + 1, "set_screen_timeout", u,
                                           f"set_screen_timeout({sec})",
                                           f"Screen timeout set to {lbl}, sir.")):
            c += 1

    # set_stay_awake(on/off) — dev mode charging gem!
    for state, bases, reps in [
        ("on", ["stay awake on", "stay awake while charging", "keep screen awake on usb", "dev awake on",
                "never sleep when plugged in", "disable sleep while charging", "keep display on charging"],
         ["Stay awake enabled, sir. Handy for debugging.", "Display will stay lit while charging, sir."]),
        ("off", ["stay awake off", "dev awake off", "allow sleep while charging", "let screen sleep on charger",
                 "stop staying awake", "disable stay awake", "normal sleep on usb"],
         ["Stay awake disabled, sir. Normal sleep restored.", "Off, sir."]),
    ]:
        fill_tool(rows, seen, f"pwr_aw_{state}", f"set_stay_awake_{state}",
                  expand_phrases(bases), f"set_stay_awake({state})", reps, 60)

    # set_display_mode(dark|rotation|night_light, on/off) — all 6 balanced!
    dm_specs = [
        ("dark", "on", ["dark mode on", "enable dark mode", "turn on dark mode", "dark theme on", "night theme on", "go dark", "switch to dark mode"], ["Dark mode engaged, sir.", "Going dark, sir. Much easier on the eyes."]),
        ("dark", "off", ["dark mode off", "disable dark mode", "turn off dark mode", "light mode on", "switch to light mode", "bright theme", "day theme"], ["Light mode restored, sir.", "Dark mode off, sir."]),
        ("rotation", "on", ["auto rotate on", "enable rotation", "unlock rotation", "turn on rotation", "allow screen rotation", "rotate freely"], ["Auto-rotate enabled, sir.", "Rotation unlocked, sir."]),
        ("rotation", "off", ["auto rotate off", "lock rotation", "disable rotation", "freeze orientation", "turn off rotation", "stop rotating screen"], ["Rotation locked, sir.", "Orientation frozen, sir."]),
        ("night_light", "on", ["night light on", "blue light filter on", "eye comfort on", "warm screen on", "reading mode on", "enable night light"], ["Night light on, sir. Less blue, more sleep.", "Warm filter active, sir."]),
        ("night_light", "off", ["night light off", "blue light filter off", "eye comfort off", "warm screen off", "reading mode off", "disable night light"], ["Night light off, sir.", "Color temperature restored, sir."]),
    ]
    for feat, st, bases, reps in dm_specs:
        fill_tool(rows, seen, f"pwr_dm_{feat[:2]}{st}", f"display_{feat}_{st}",
                  expand_phrases(bases), f"set_display_mode({feat},{st})", reps, 55)

    return rows


def build_touch_nav(seen):
    rows = []
    # tap(target)
    c = 0
    while c < 140:
        tgt = rng.choice(TAP_TARGETS)
        tmpl = rng.choice(["tap {t}", "click {t}", "hit {t}", "press {t}", "select {t}", "touch {t}", "go ahead and tap {t}", "tap on {t}"])
        u = tmpl.format(t=tgt)
        if rng.random() < 0.25:
            u = rng.choice(["jarvis ", "please "]) + u
        if dedup_emit(rows, seen, make_row("tch_tap", len(rows) + 1, "tap", u, f"tap({tgt})",
                                           rng.choice([f"Tapped {tgt}, sir.", f"On it — {tgt}, sir.", "Done, sir."]))):
            c += 1

    # long_press(target)
    c = 0
    while c < 90:
        tgt = rng.choice(TAP_TARGETS + ["that", "this", "the message", "the image", "the icon"])
        tmpl = rng.choice(["long press {t}", "hold {t}", "press and hold {t}", "hold down {t}", "keep holding {t}"])
        u = tmpl.format(t=tgt)
        if dedup_emit(rows, seen, make_row("tch_lp", len(rows) + 1, "long_press", u, f"long_press({tgt})",
                                           f"Long-pressed {tgt}, sir.")):
            c += 1

    # scroll(dir) — balanced up/down/left/right/top/bottom
    sc_specs = [
        ("down", ["scroll down", "swipe down", "go down", "move down", "next page down", "keep scrolling", "down a bit", "scroll further"]),
        ("up", ["scroll up", "swipe up", "go up", "move up", "up a bit", "scroll back up", "back up the page", "higher up"]),
        ("left", ["scroll left", "swipe left", "move left", "go left", "next slide left", "page left"]),
        ("right", ["scroll right", "swipe right", "move right", "go right", "previous slide right", "page right"]),
        ("top", ["scroll to top", "go to the top", "jump to top", "back to top", "all the way up"]),
        ("bottom", ["scroll to bottom", "go to the bottom", "jump to bottom", "all the way down", "scroll to end"]),
    ]
    for d, bases in sc_specs:
        fill_tool(rows, seen, f"tch_sc_{d}", f"scroll_{d}",
                  expand_phrases(bases), f"scroll({d})",
                  [f"Scrolling {d}, sir.", f"Moved {d}, sir."],
                  55 if d in ("up", "down") else 32)

    # zoom(in/out) — balanced
    for d, bases in [
        ("in", ["zoom in", "pinch in", "magnify", "enlarge this", "zoom closer", "closer look", "make it bigger"]),
        ("out", ["zoom out", "pinch out", "step back", "shrink view", "zoom wider", "wider view", "make it smaller"]),
    ]:
        fill_tool(rows, seen, f"tch_zm_{d}", f"zoom_{d}",
                  expand_phrases(bases), f"zoom({d})",
                  [f"Zoomed {d}, sir."], 55)

    # show_numbers(on/off) — balanced
    for st, bases, reps in [
        ("on", ["show numbers", "show me the numbers", "overlay numbers", "grid labels on", "label buttons", "number mode on", "show tap labels"],
         ["Number overlay active, sir. Call any index.", "Labels up, sir."]),
        ("off", ["hide numbers", "clear numbers", "numbers off", "remove overlay", "grid labels off", "number mode off", "hide tap labels"],
         ["Overlay cleared, sir.", "Numbers hidden, sir."]),
    ]:
        fill_tool(rows, seen, f"tch_num_{st}", f"show_numbers_{st}",
                  expand_phrases(bases), f"show_numbers({st})", reps, 60)

    # read_screen(summary|all|focused)
    for mode, bases, reps in [
        ("summary", ["read screen", "read the screen", "what's on screen", "summarize this screen", "tell me what this says", "overview of screen"],
         ["Scanning and summarizing, sir.", "Reading the essentials, sir."]),
        ("all", ["read everything on screen", "read whole page", "read all text", "verbatim screen read", "read full screen"],
         ["Reading the full screen, sir.", "Starting full readout, sir."]),
        ("focused", ["read selected item", "read what's focused", "read this box", "read active element", "what is highlighted"],
         ["Reading the focused item, sir."]),
    ]:
        fill_tool(rows, seen, f"tch_rd_{mode[:3]}", f"read_screen_{mode}",
                  expand_phrases(bases), f"read_screen({mode})", reps, 45)

    # nav_action(back|home|recents|notifications|quick_settings)
    nav_specs = [
        ("back", ["go back", "back", "back button", "previous screen", "step back", "return"], ["Going back, sir.", "Back, sir."]),
        ("home", ["go home", "home screen", "home button", "take me home", "back to home", "exit to desktop"], ["Home screen, sir.", "Done, sir."]),
        ("recents", ["recent apps", "open recents", "app switcher", "multitasking view", "show open apps", "switch apps"], ["Opening recents, sir.", "App switcher up, sir."]),
        ("notifications", ["open notifications", "show notifications", "pull down notifications", "notification shade", "pull down shade"], ["Notifications open, sir."]),
        ("quick_settings", ["quick settings", "open quick settings", "pull down toggles", "control panel", "system toggles"], ["Quick settings down, sir."]),
    ]
    for act, bases, reps in nav_specs:
        fill_tool(rows, seen, f"tch_nav_{act[:3]}", f"nav_{act}",
                  expand_phrases(bases), f"nav_action({act})", reps, 55)

    # close_app(name)
    for app in ["current"] * 12 + APPS:
        if app == "current":
            bases = ["close this", "close this app", "kill this app", "exit this app", "shut this app", "quit current app", "get rid of this app"]
        else:
            bases = [f"close {app}", f"kill {app}", f"force stop {app}", f"quit {app}", f"shut down {app}"]
        fill_tool(rows, seen, "tch_cls", f"close_app_{app.lower().replace(' ','_')}",
                  expand_phrases(bases, prefixes=["", "jarvis ", "please "], suffixes=["", " now"]),
                  f"close_app({app})",
                  [f"Closing {app}, sir." if app != "current" else "App closed, sir.",
                   f"{app} terminated, sir." if app != "current" else "Closed, sir."],
                  6 if app != "current" else 6)

    # type_text(text)
    c = 0
    while c < 110:
        t = rng.choice(SAMPLE_TEXTS)
        tmpl = rng.choice(["type {t}", "type: {t}", "write {t}", "enter {t}", "put text {t}", "dictate {t}"])
        u = tmpl.format(t=t)
        if dedup_emit(rows, seen, make_row("tch_typ", len(rows) + 1, "type_text", u,
                                           f"type_text({t})", "Typed, sir.")):
            c += 1

    # clipboard_action
    cb_specs = [
        ("select_all", ["select all", "highlight everything", "select the whole text", "grab all text"]),
        ("copy", ["copy", "copy that", "copy this", "copy selection", "put that on clipboard"]),
        ("paste", ["paste", "paste it", "paste here", "drop clipboard here", "insert clipboard"]),
        ("read", ["read clipboard", "what's in my clipboard", "show clipboard", "check clipboard"]),
        ("save", ["save clipboard", "save clipboard to note", "vault clipboard", "store what I copied"]),
        ("undo", ["undo text", "undo typing", "ctrl z", "revert text"]),
        ("redo", ["redo text", "redo typing", "ctrl y", "restore undone text"]),
    ]
    for act, bases in cb_specs:
        fill_tool(rows, seen, f"tch_cb_{act[:3]}", f"clipboard_{act}",
                  expand_phrases(bases), f"clipboard_action({act})",
                  [f"Clipboard {act.replace('_',' ')} done, sir." if act != "read" else "Checking clipboard, sir."], 35)

    # open_app(name) — incl. Joytify, YouTube Music, Spotify, Termux, etc.!
    c = 0
    for app in APPS:
        bases = [f"open {app}", f"launch {app}", f"fire up {app}", f"start {app}", f"pull up {app}", f"boot {app}"]
        added = fill_tool(rows, seen, "tch_opn", f"open_app_{app.lower().replace(' ','_')}",
                          expand_phrases(bases, prefixes=["", "jarvis ", "hey jarvis ", "please "], suffixes=["", " for me", " now"]),
                          f"open_app({app})",
                          [f"Opening {app}, sir.", f"Launching {app}, sir.", f"{app} coming right up, sir."],
                          6)
        c += added

    # lock_app(name, on/off)
    for app in ["Instagram", "WhatsApp", "YouTube", "Chrome", "Gallery", "Telegram", "Discord", "Reddit", "X", "Files"]:
        for st, verbs in [("on", ["block", "lock", "restrict"]), ("off", ["unlock", "unblock", "allow"])]:
            bases = [f"{v} {app}" for v in verbs]
            fill_tool(rows, seen, f"tch_la_{st}", f"lock_app_{st}",
                      expand_phrases(bases, prefixes=["", "jarvis ", "please "], suffixes=["", " app"]),
                      f"lock_app({app},{st})",
                      [f"{app} blocked, sir. No mercy." if st == "on" else f"{app} unlocked, sir."], 8)

    return rows


def build_sound_call(seen):
    rows = []
    # torch(on/off/blink/sos) — balanced on/off!
    for st, bases, typos, reps in [
        ("on", ["torch on", "turn on torch", "turn the torch on", "flashlight on", "turn on flashlight",
                "light on", "switch on the torch", "give me light", "torch please", "enable flashlight",
                "fire up the torch", "lamp on", "beam on", "light it up", "pop the torch", "need torch on",
                "switch flashlight on", "turn lamp on", "activate torch", "activate flashlight"],
         ["touch on", "on the touch please", "torc on", "flashlite on", "trch on", "turn on da torch", "on torch"],
         ["Torch is on, sir.", "Lights up, sir.", "Beam active, sir.", "Flashlight engaged, sir."]),
        ("off", ["torch off", "turn off torch", "turn the torch off", "flashlight off", "turn off flashlight",
                 "light off", "switch off the torch", "kill the torch", "kill the light", "disable flashlight",
                 "lamp off", "beam off", "cut the torch", "shut off torch", "lights out", "torch down",
                 "switch flashlight off", "deactivate torch", "deactivate flashlight", "stop the torch"],
         ["touch off", "off the touch please", "torc off", "flashlite off", "trch off", "kill da torch", "off torch"],
         ["Torch off, sir.", "Lights out, sir.", "Beam killed, sir.", "Flashlight off, sir."]),
        ("blink", ["blink torch", "flash the torch", "strobe torch", "flicker flashlight", "torch strobe",
                   "blink the light", "pulse the flashlight", "flash light rapidly"],
         ["blink touch", "strob torch"],
         ["Blinking torch, sir.", "Strobe active, sir."]),
        ("sos", ["sos flash", "flash sos", "torch sos", "emergency sos light", "signal sos", "send sos with torch",
                 "morse sos flash", "distress light"],
         ["sos touch"],
         ["SOS signal active, sir.", "Flashing SOS now, sir."]),
    ]:
        fill_tool(rows, seen, f"snd_tor_{st}", f"torch_{st}",
                  expand_phrases(bases, typos=typos), f"torch({st})", reps,
                  140 if st in ("on", "off") else 45)

    # set_volume(0-100, stream?)
    streams = [None, "media", "ring", "alarm", "call"]
    c = 0
    while c < 150:
        v = rng.choice([0, 5, 10, 15, 20, 25, 30, 40, 50, 60, 70, 75, 80, 90, 100])
        st = rng.choice(streams)
        if st:
            u = rng.choice([f"{st} volume {v}", f"set {st} volume to {v}", f"put {st} at {v} percent", f"{st} to {v}"])
            act = f"set_volume({v},{st})"
            rep = f"{st.title()} volume set to {v} percent, sir."
        else:
            u = rng.choice([f"volume {v}", f"set volume to {v}", f"volume to {v} percent", f"put volume at {v}", f"sound level {v}"])
            act = f"set_volume({v})"
            rep = f"Volume set to {v} percent, sir."
        if rng.random() < 0.3:
            u = rng.choice(["jarvis ", "please "]) + u
        if dedup_emit(rows, seen, make_row("snd_sv", len(rows) + 1, "set_volume", u, act, rep)):
            c += 1

    # adjust_volume(+/-delta, stream?) — strict balanced +/-!
    for sign, words, reps in [
        ("+", ["volume up", "turn up volume", "louder", "make it louder", "raise volume", "increase volume",
               "bump volume", "crank it up", "boost sound", "more volume", "turn it up", "higher volume"],
         ["Volume up {d} percent, sir.", "Raising volume by {d}%, sir.", "Louder by {d} percent, sir."]),
        ("-", ["volume down", "turn down volume", "quieter", "make it quieter", "lower volume", "decrease volume",
               "drop volume", "softer", "less volume", "turn it down", "reduce volume", "dip volume"],
         ["Volume down {d} percent, sir.", "Lowering volume by {d}%, sir.", "Quieter by {d} percent, sir."]),
    ]:
        c = 0
        while c < 110:
            w = rng.choice(words)
            d = rng.choice([5, 10, 15, 20, 25, 30])
            st = rng.choice([None, None, "media", "ring", "alarm", "call"])
            u = f"{w} by {d}" if rng.random() < 0.45 else w
            if st and st not in u:
                u = f"{st} {u}"
            if rng.random() < 0.3:
                u = rng.choice(["jarvis ", "please "]) + u
            act = f"adjust_volume({sign}{d},{st})" if st else f"adjust_volume({sign}{d})"
            if dedup_emit(rows, seen, make_row(f"snd_av{'p' if sign=='+' else 'm'}", len(rows) + 1,
                                               f"adjust_volume_{'up' if sign=='+' else 'down'}",
                                               u, act, rng.choice(reps).format(d=d))):
                c += 1

    # set_mute(on/off, media|mic) — balanced!
    mute_specs = [
        ("on", "media", ["mute", "mute volume", "silence", "mute media", "kill the sound", "shut the audio", "go silent media"], ["Muted, sir.", "Audio silenced, sir."]),
        ("off", "media", ["unmute", "unmute volume", "restore sound", "bring audio back", "unmute media", "sound back on"], ["Unmuted, sir.", "Audio restored, sir."]),
        ("on", "mic", ["mute mic", "mute the mic", "mute microphone", "cut my mic", "silence mic", "turn off mic"], ["Mic muted, sir. Talk freely.", "Microphone off, sir."]),
        ("off", "mic", ["unmute mic", "unmute the mic", "unmute microphone", "open my mic", "turn on mic", "mic back on"], ["Mic live, sir.", "Microphone unmuted, sir."]),
    ]
    for st, tgt, bases, reps in mute_specs:
        fill_tool(rows, seen, f"snd_mu_{tgt[:2]}{st}", f"mute_{tgt}_{st}",
                  expand_phrases(bases, typos=["mute mike"] if (tgt == "mic" and st == "on") else None),
                  f"set_mute({st},{tgt})", reps, 65)

    # set_ringer(ring|vibrate|silent)
    for mode, bases, reps in [
        ("ring", ["ring mode", "ringer on", "put phone on ring", "normal ring mode", "sound mode ring"], ["Ringer active, sir."]),
        ("vibrate", ["vibrate mode", "put it on vibrate", "switch to vibrate", "vibrate only", "buzz mode"], ["Vibrate mode set, sir."]),
        ("silent", ["silent mode", "put phone on silent", "silent ringer", "switch to silent", "hush the ringer"], ["Ringer silenced, sir."]),
    ]:
        fill_tool(rows, seen, f"snd_rg_{mode[:3]}", f"ringer_{mode}",
                  expand_phrases(bases), f"set_ringer({mode})", reps, 55)

    # set_dnd(on/off) — balanced!
    for st, bases, reps in [
        ("on", ["dnd on", "do not disturb on", "turn on dnd", "enable do not disturb", "focus mode on", "block interruptions", "quiet everything dnd"],
         ["Do not disturb enabled, sir. Peace and quiet.", "DND active, sir."]),
        ("off", ["dnd off", "do not disturb off", "turn off dnd", "disable do not disturb", "focus mode off", "allow notifications again", "end dnd"],
         ["Do not disturb disabled, sir. World reconnected.", "DND off, sir."]),
    ]:
        fill_tool(rows, seen, f"snd_dnd_{st}", f"dnd_{st}",
                  expand_phrases(bases, typos=["deep nd on" if st == "on" else "deep nd off"]),
                  f"set_dnd({st})", reps, 70)

    # set_speaker(on/off) — balanced!
    for st, bases, reps in [
        ("on", ["speaker on", "put on speaker", "put him on speaker", "put her on speaker", "switch to speakerphone", "loudspeaker on", "enable speaker"],
         ["Speakerphone on, sir.", "Switched to speaker, sir."]),
        ("off", ["speaker off", "turn off speaker", "take off speaker", "switch to earpiece", "handset mode", "loudspeaker off", "disable speaker"],
         ["Back to earpiece, sir.", "Speakerphone off, sir."]),
    ]:
        fill_tool(rows, seen, f"snd_spk_{st}", f"speaker_{st}",
                  expand_phrases(bases), f"set_speaker({st})", reps, 75)

    # call_contact(name, true/false, phone|whatsapp?)
    c = 0
    while c < 180:
        nm = rng.choice(CONTACTS)
        spk = rng.choice(["true", "false"])
        app = rng.choice([None, None, "phone", "whatsapp"])
        if app == "whatsapp":
            if spk == "true":
                u = rng.choice([f"whatsapp call {nm} on speaker", f"call {nm} on whatsapp speaker", f"ring {nm} on whatsapp loudspeaker"])
            else:
                u = rng.choice([f"call {nm} on whatsapp", f"whatsapp call {nm}", f"ring {nm} on whatsapp"])
            act = f"call_contact({nm},{spk},whatsapp)"
            rep = f"Calling {nm} on WhatsApp{' on speaker' if spk=='true' else ''}, sir. Confirm?"
        else:
            if spk == "true":
                u = rng.choice([f"call {nm} on speaker", f"dial {nm} speaker", f"ring {nm} on loudspeaker", f"put {nm} on speaker call"])
            else:
                u = rng.choice([f"call {nm}", f"dial {nm}", f"ring {nm}", f"phone {nm}", f"give {nm} a call"])
            act = f"call_contact({nm},{spk})" if app is None else f"call_contact({nm},{spk},phone)"
            rep = f"Calling {nm}{' on speaker' if spk=='true' else ''}, sir. Confirm?"
        if rng.random() < 0.3:
            u = rng.choice(["jarvis ", "please ", "hey jarvis "]) + u
        if dedup_emit(rows, seen, make_row("snd_call", len(rows) + 1, "call_contact", u, act, rep, confirm=True)):
            c += 1

    # call_action(answer|reject|end|redial|hold)
    ca_specs = [
        ("answer", ["answer", "answer call", "pick up", "pick it up", "accept call", "take the call", "answer phone"], ["Answering, sir.", "Connected, sir."]),
        ("reject", ["reject", "reject call", "decline", "decline call", "ignore call", "send to voicemail", "dismiss call"], ["Call declined, sir.", "Sent away, sir."]),
        ("end", ["hang up", "end call", "cut the call", "disconnect", "drop the call", "terminate call", "end it"], ["Call ended, sir.", "Disconnected, sir."]),
        ("redial", ["redial", "call back", "call last number", "dial last person", "redial last call", "ring again"], ["Redialing last number, sir."]),
        ("hold", ["hold call", "put call on hold", "hold the line", "park this call", "freeze the call"], ["Call placed on hold, sir."]),
    ]
    for act, bases, reps in ca_specs:
        fill_tool(rows, seen, f"snd_ca_{act[:3]}", f"call_action_{act}",
                  expand_phrases(bases), f"call_action({act})", reps, 60)

    # call_history(missed|last|today)
    for filt, bases, reps in [
        ("missed", ["any missed calls", "missed calls", "who did I miss", "check missed calls", "show missed calls"], ["Checking missed calls, sir."]),
        ("last", ["who called last", "last caller", "last incoming call", "last call", "who rang just now"], ["Checking last call, sir."]),
        ("today", ["calls today", "today's call log", "who called today", "show call history", "recent calls"], ["Pulling today's call log, sir."]),
    ]:
        fill_tool(rows, seen, f"snd_ch_{filt[:3]}", f"call_history_{filt}",
                  expand_phrases(bases), f"call_history({filt})", reps, 45)

    # find_phone
    fp_bases = ["find my phone", "where is my phone", "ring my phone", "ping my phone", "locate phone",
                "ring yourself", "make a sound phone", "sound the alarm find phone", "where'd my phone go",
                "help me find phone", "beacon mode", "chirp so I can find you"]
    fill_tool(rows, seen, "snd_fp", "find_phone",
              expand_phrases(fp_bases), "find_phone",
              ["Ringing at max volume, sir. Follow the noise.", "Right here, sir — chiming now."], 65)

    return rows


def write_jsonl(name, rows):
    p = os.path.join(OUT_DIR, name)
    with open(p, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Wrote {name}: {len(rows)} rows")


def main():
    seen = set()
    p1 = build_power_screen(seen)
    p2 = build_touch_nav(seen)
    p3 = build_sound_call(seen)
    write_jsonl("direct_01_power_screen.jsonl", p1)
    write_jsonl("direct_02_touch_nav.jsonl", p2)
    write_jsonl("direct_03_sound_call.jsonl", p3)
    print(f"Part 1 total: {len(p1) + len(p2) + len(p3)} unique rows")


if __name__ == "__main__":
    main()
