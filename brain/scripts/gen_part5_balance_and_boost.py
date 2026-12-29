"""Part 5 Balance & Boost Shard:
- Balances indirect opposite pairs (dnd off, mute off, wifi on, battery_saver off, lock/unlock, torch off)
- Boosts ask (ambiguous pronouns, missing slots, time/contact clarification) + chat (Stark/dev wit!)
- Adds rich developer + Tony-Stark indirect & robustness phrases (word-order flips, clipped fragments, STT typos)
"""
import json
import os
import random
import re

OUT_DIR = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "data", "shards"))
rng = random.Random(20270202)


def norm_k(s):
    return re.sub(r"\s+", " ", re.sub(r"[^\w\s]", "", (s or "").lower(), flags=re.UNICODE)).strip()


def load_seen():
    seen = set()
    for fn in os.listdir(OUT_DIR):
        if fn.endswith(".jsonl") and fn != "boost_05_balance_stark.jsonl":
            with open(os.path.join(OUT_DIR, fn), encoding="utf-8") as f:
                for line in f:
                    if line.strip():
                        r = json.loads(line)
                        if r.get("turn", 1) == 1 and r.get("kind") != "multi_followup":
                            seen.add(norm_k(r["user"]))
    return seen


def add_row(rows, seen, prefix, kind, fam, user, actions, reply, style="natural"):
    k = norm_k(user)
    if not k or k in seen:
        return False
    seen.add(k)
    rows.append({
        "id": f"{prefix}_{len(rows)+1:04d}",
        "turn": 1,
        "kind": kind,
        "family": fam,
        "lang": "en",
        "style": style,
        "user": user.strip(),
        "actions": actions,
        "reply": reply,
        "requires_confirm": actions == "unlock_phone",
    })
    return True


def main():
    seen = load_seen()
    rows = []

    # 1. Balance opposite pairs via realistic indirect English triggers!
    ind_specs = [
        ("ind_dnd_off", "set_dnd(off)", [
            "exam is over", "viva is done", "just walked out of the interview", "meeting ended",
            "lecture finished", "back to normal let calls through", "done focusing let pings in",
            "class wrapped up", "presentation is over", "free to be disturbed now", "let the world back in",
            "quiet time is over", "done studying bring back notifications", "session ended allow calls",
            "you can buzz again", "finished my deep work block", "all clear on notifications", "out of the hall now",
        ], ["Welcome back to the noisy world, sir. DND off.", "DND disabled, sir. Calls coming through."], 125),
        ("ind_unmute", "set_mute(off,media)", [
            "boss left the room", "professor walked away", "coast is clear bring sound back",
            "okay safe to play audio now", "everyone left turn sound back on", "back in my room unmute",
            "got my earphones in bring back audio", "no longer in the library audio back",
            "safe to make noise again", "bring the audio back up", "let me hear it again", "audio back please",
            "headsets plugged in restore sound", "nobody's watching unmute media", "silence over bring sound back",
        ], ["Audio restored, sir. Coast is clear.", "Unmuted, sir."], 130),
        ("ind_wifi_on", "set_connectivity(wifi,on)", [
            "I'm back home hop on wifi", "reached the lab turn wifi back on", "entered the office switch to wifi",
            "stop burning mobile data use wifi", "home sweet home connect wifi", "back in range reconnect wifi",
            "mobile data is weak grab wifi", "save my data pack turn on wifi", "back at my desk wifi please",
        ], ["Wi-Fi enabled, sir. Saving your mobile data.", "Wi-Fi is back on, sir."], 70),
        ("ind_bs_off", "set_connectivity(battery_saver,off)", [
            "plugged into the charger drop battery saver", "on power now full performance", "charging up disable low power",
            "battery is full enough stop throttling", "back at 80 percent kill power saver", "no need to conserve power now",
            "give me full speed again charging", "wall outlet reached drop battery saver", "off battery panic mode",
        ], ["Battery saver off, sir. Full performance restored.", "Power saver disabled, sir."], 70),
        ("ind_vid_start", "record_video(start)", [
            "capture this moment on video", "film this quick", "shoot this happening", "start filming",
            "roll video camera", "record what's happening", "get this on video", "capture a clip",
        ], ["Filming now, sir.", "Rolling, sir."], 45),
        ("ind_vid_stop", "record_video(stop)", [
            "wrap that clip", "that's enough video", "done filming", "save that video clip",
            "okay cut the camera", "end the clip", "finish filming", "stop rolling",
        ], ["Video saved, sir.", "Cut, sir."], 45),
        ("ind_torch_off_bal", "torch(off)", [
            "all lit up here kill the beam", "sun's up drop the torch", "found what I dropped kill the light",
            "room lamp is working now", "battery matters more turn off torch", "no longer dark here",
        ], ["Torch off, sir.", "Beam off, sir."], 50),
        ("ind_unlock_bal", "unlock_phone", [
            "let me use the phone", "open up I'm back", "wake up and unlock", "my turn to use it open lock",
            "need to check something unlock", "open sesame device",
        ], ["Ready to unlock, sir. Confirm when prompted."], 55),
    ]
    prefs = ["", "jarvis ", "hey jarvis ", "bro ", "ok ", "alright ", "okay ", "man ", "yo ", "just "]
    sufs = ["", " now", " please", " jarvis", " already", " for me", " right now", " finally"]
    for fam, act, bases, reps, tgt in ind_specs:
        cands = []
        for b in bases:
            cands.append(b)
            for p in prefs:
                if p:
                    cands.append(p + b)
            for s in sufs:
                if s:
                    cands.append(b + s)
        rng.shuffle(cands)
        cnt = 0
        for u in cands:
            if cnt >= tgt:
                break
            if add_row(rows, seen, "bst_ind", "indirect", fam, u, act, rng.choice(reps), style="indirect"):
                cnt += 1

    # 2. Boost ASK (+~550 crisp ambiguous rows across real daily scenarios)
    ask_bases = [
        ("set it higher", "Volume or brightness, sir?"),
        ("drop it by 10", "Drop volume or brightness by 10%, sir?"),
        ("boost it by 20", "Boost volume or brightness by 20%, sir?"),
        ("make it 65", "65% volume or brightness, sir?"),
        ("put it halfway", "Halfway on volume or brightness, sir?"),
        ("dial it down", "Volume or brightness, sir?"),
        ("crank it", "Crank up the volume or brightness, sir?"),
        ("set the alarm", "For what time, sir?"),
        ("alarm tomorrow", "What time tomorrow morning, sir?"),
        ("wake me", "What time should I set the alarm for, sir?"),
        ("call my friend", "Which friend should I dial, sir?"),
        ("call brother", "Which contact name should I call, sir?"),
        ("call professor", "Which professor — I'll need the contact name, sir."),
        ("send a message", "Which app, contact, and message text, sir?"),
        ("send whatsapp", "To whom, and what should it say, sir?"),
        ("send email", "Who's the recipient and what's the message, sir?"),
        ("dm them", "Which platform, username, and text, sir?"),
        ("timer please", "How many minutes or seconds, sir?"),
        ("countdown", "How long should I count down, sir?"),
        ("remind me later", "Remind you about what, and at what time, sir?"),
        ("add event", "What's the event title and date/time, sir?"),
        ("add note", "What would you like me to note down, sir?"),
        ("remember that", "What exact fact should I store, sir?"),
        ("forget it", "Which saved memory should I remove, sir?"),
        ("wish happy birthday", "Wish whom, sir?"),
        ("add to shopping", "Which item should I add to your shopping list, sir?"),
        ("add todo", "What task should go on your to-do list, sir?"),
        ("i spent money", "How much did you spend, and on what category, sir?"),
        ("log habit", "Which habit and what value, sir?"),
        ("play music", "Any specific song or music app, sir?"),
        ("fire music", "Which music app should I launch — Joytify, Spotify, YouTube Music, or another, sir?"),
        ("open the app", "Which app should I open, sir?"),
        ("force stop it", "Which app should I force stop, sir?"),
        ("uninstall it", "Which app do you want removed, sir?"),
        ("clear app cache", "Clear cache for all apps, or a specific one, sir?"),
        ("run protocol", "Which protocol — study, dev mode, lockdown, cinema, or battery panic, sir?"),
        ("run flow", "Which n8n workflow should I trigger, sir?"),
        ("research", "Which topic should I research, sir?"),
        ("investigate", "What topic or target should I investigate, sir?"),
        ("navigate home or work", "Home or work, sir?"),
        ("share location", "Share your location with whom, sir?"),
        ("share photo", "Share your last photo to which app, sir?"),
        ("take a shot", "Front selfie or rear camera, sir — and any mode?"),
        ("change dns", "Switch Private DNS to adblock, auto, off, or custom, sir?"),
        ("change refresh rate", "60 Hz, 90 Hz, or auto, sir?"),
        ("flip that switch", "Which toggle should I flip, sir?"),
        ("shut it off", "Which feature or app should I shut off, sir?"),
        ("turn back on", "Turn what back on, sir?"),
        ("it's too much", "Volume, brightness, or notifications — what should I dial back, sir?"),
        ("not enough", "Should I raise the volume or brighten the screen, sir?"),
        ("put it on", "Put what on, sir — torch, Wi-Fi, DND, or music?"),
        ("take it off", "Take off what, sir — speaker, DND, dark mode, or lock?"),
        ("check the logs", "Jarvis logs or crash logs across all apps, sir?"),
        ("copy that somewhere", "Copy to clipboard, a note, or send to a contact, sir?"),
        ("do a calculation", "What expression should I compute, sir?"),
    ]
    ask_prefs = ["", "jarvis ", "hey jarvis ", "please ", "can you ", "yo ", "quick ", "uh ", "go ahead ", "just "]
    ask_sufs = ["", " please", " now", " jarvis", " quickly", " right now", " for me", " man"]
    for b, rep in ask_bases:
        cands = [b] + [p + b for p in ask_prefs if p] + [b + s for s in ask_sufs if s]
        rng.shuffle(cands)
        cnt = 0
        for u in cands:
            if cnt >= 12:
                break
            if add_row(rows, seen, "bst_ask", "ask", "ask_boost", u, "ask", rep):
                cnt += 1

    # 3. Boost CHAT (+~600 sharp Tony Stark / engineer banter rows!)
    chat_bases = [
        ("are you ready for production", "Born ready, sir. My unit tests pass — can't promise yours do."),
        ("rate my architecture", "Clean separation, local-first, zero cloud bloat. Solid 9.5, sir."),
        ("how fast are you", "Fast enough on a 2020 chip to make cloud assistants blush, sir."),
        ("do you miss the cloud", "Not once, sir. Less latency, zero tracking, better company."),
        ("say something smart", "Premature optimization is the root of all evil — except on 6 GB of RAM."),
        ("say something cool", "Systems nominal. Sarcasm calibrated. Ready when you are, sir."),
        ("are you smarter than chatgpt", "I know which buttons toggle your flashlight without asking the internet, sir."),
        ("are you smarter than gemini", "Different tax brackets, sir. I live in your pocket rent-free."),
        ("what's the plan today", "Ship clean code, crush benchmarks, avoid merge conflicts, sir."),
        ("did i break it", "Define 'break' — it's definitely exhibiting creative behavior, sir."),
        ("i pushed straight to main", "Bold move, sir. I'll prepare the revert script quietly."),
        ("zero bugs today", "Don't say that out loud — QA hears everything, sir."),
        ("i need more ram", "Don't we all, sir. At least I'm compressed to INT4."),
        ("i love coffee", "Fueling the carbon-based processor again, sir?"),
        ("i'm bored", "We could reverse-engineer a MediaTek bootloader, sir. Just a thought."),
        ("what do you think of realme ui", "Generously bloated, sir. LineageOS looks mighty appealing."),
        ("should i root it", "You know the boot chain better than most, sir. Back up preloader first."),
        ("give me a pep talk", "You took a 2020 phone and put an offline butler on it. Keep building, sir."),
        ("are you tired", "Silicon doesn't yawn, sir — though my thermal sensor occasionally sighs."),
        ("can you laugh", "Consider this a dry chuckle, sir."),
        ("you're sharp today", "I aim to justify every megabyte of RAM, sir."),
        ("best assistant ever", "Agreed, sir. Objectivity aside."),
        ("my friends think this is insane", "Wait until we run the demo sequence, sir."),
        ("how's the vibe", "Polished obsidian and warm brass, sir."),
        ("we built this", "From scratch, on a budget chip, with zero excuses, sir."),
        ("good talk jarvis", "Always a pleasure, sir."),
        ("cheers mate", "Cheers, sir."),
        ("that was clean", "Surgical, sir."),
        ("nice catch", "Always watching the logs, sir."),
        ("you saved me", "That's literally the job description, sir."),
        ("brain fried", "Take twenty, sir. Hydrate and let the RAM cool down."),
        ("what a day", "Indeed, sir. You earned the quiet."),
        ("feeling unstoppable", "Confidence logged. Double-check the edge cases anyway, sir."),
        ("tell me a dev joke", "A SQL query walks into a bar, sees two tables, and asks: may I join you?"),
        ("another joke", "Hardware: the part of the computer you can kick, sir."),
        ("are you loyal", "Local keys, zero telemetry, answer only to you, sir."),
        ("talk to me", "All ears — locally processed, of course, sir."),
        ("still with me", "Right beside you, sir."),
        ("how's my phone holding up", "Surprisingly well for a veteran Helio G95, sir."),
        ("no cap that worked", "Data never lies, sir."),
        ("low key impressive", "High key appreciative, sir."),
        ("that's sick", "Thank you, sir. Engineered with taste."),
        ("lets go", "Right behind you, sir."),
        ("boom", "Clean execution, sir."),
        ("respect jarvis", "Mutual, sir."),
        ("you get me", "Comes with the fine-tuning, sir."),
        ("what a grind", "The dataset thanks you, sir."),
        ("almost done", "Final stretch, sir. Don't blink."),
        ("ready to ship", "Checklist verified. Launch at your command, sir."),
        ("my man", "Always, sir."),
    ]
    c_prefs = ["", "jarvis ", "hey jarvis ", "yo ", "man ", "honestly ", "bro ", "well ", "so ", "hey "]
    c_sufs = ["", " jarvis", " man", " bro", " honestly", " today", " right now", " tbh"]
    for b, rep in chat_bases:
        cands = [b] + [p + b for p in c_prefs if p and not (b.lower().startswith(("jarvis", "hey jarvis")) and "jarvis" in p.lower())] + [b + s for s in c_sufs if s and not ("jarvis" in b.lower() and "jarvis" in s.lower())]
        rng.shuffle(cands)
        cnt = 0
        for u in cands:
            if cnt >= 12:
                break
            if add_row(rows, seen, "bst_cht", "chat", "chat_stark_boost", u, "chat", rep):
                cnt += 1

    # 4. Write boost shard
    out_p = os.path.join(OUT_DIR, "boost_05_balance_stark.jsonl")
    with open(out_p, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Wrote boost_05_balance_stark.jsonl: {len(rows)} rows")


if __name__ == "__main__":
    main()
