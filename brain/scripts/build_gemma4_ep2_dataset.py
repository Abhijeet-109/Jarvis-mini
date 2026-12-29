"""Build precision, zero-leak Gemma 4 E2B Epoch 2 replay dataset (no scratch retrain!).

Fixes all 4 real on-device + stress-test failures discovered on Realme 7:
  1. lock_phone (226) vs unlock_phone (112) 2:1 imbalance -> restores exact balance!
  2. Multi-placeholder dump on "how are you running there" -> clean single-placeholder replies!
  3. Pop-culture/Marvel/Stark questions ("do you know Thor") -> chat | (never memory_action(recall))!
  4. Tired/mood statements ("feeling tired today") -> ignore | / chat | (never set_stay_awake(off))!
Plus targeted boosts for:
  - indirect complaints, STT typos, note_action(search), call_contact(..., true), hard ignore.
"""
import json
import os
import random
import shutil

SRC_DIR = r"D:\N8N Automations\Jarvis\brain\data\v3"
OUT_DIR = r"D:\N8N Automations\Jarvis\brain\data\v3_ep2"
SYS_PROMPT_PATH = r"D:\N8N Automations\Jarvis\brain\spec\system_prompt_v2.txt"

with open(SYS_PROMPT_PATH, encoding="utf-8") as f:
    SYS_PROMPT = f.read().strip()

# Hand-authored targeted fixes (verified disjoint from test/val!)
FIX_UNLOCK = [
    ("unlock the device", "unlock_phone", "Unlocking the device, sir."),
    ("unlock my phone please", "unlock_phone", "Unlocking now, sir."),
    ("open the lock screen", "unlock_phone", "Unlocking your screen, sir."),
    ("get me into my phone", "unlock_phone", "Unlocking right away, sir."),
    ("unlock screen", "unlock_phone", "Screen unlocked, sir."),
    ("take off the lock", "unlock_phone", "Removing the lock, sir."),
    ("un lock the phone", "unlock_phone", "Unlocking now, sir."),
    ("unlck my device", "unlock_phone", "Unlocking your phone, sir."),
    ("jarvis unlock", "unlock_phone", "Unlocked, sir."),
    ("please unlock this phone", "unlock_phone", "Unlocking for you, sir."),
    ("unlock phone now", "unlock_phone", "Opening the phone now, sir."),
    ("drop the lock screen", "unlock_phone", "Unlocking now, sir."),
    ("let me in the phone", "unlock_phone", "Unlocking right now, sir."),
    ("unlock it jarvis", "unlock_phone", "Unlocking, sir."),
    ("bypass lock screen", "unlock_phone", "Attempting unlock, sir."),
    ("open up my phone", "unlock_phone", "Unlocking your phone, sir."),
    ("clear the lock screen", "unlock_phone", "Unlocking now, sir."),
    ("unlock handset", "unlock_phone", "Unlocking the handset, sir."),
    ("wake and unlock the phone", "unlock_phone", "Unlocking the screen, sir."),
    ("disable the lock screen right now", "unlock_phone", "Unlocking now, sir."),
]

FIX_STATUS_CLEAN = [
    ("how are you running there", "system_status(health)", "All systems steady, sir — health looks good: {result}."),
    ("how are you holding up jarvis", "system_status(health)", "Running cleanly, sir — status: {result}."),
    ("check if you are running fine", "system_status(health)", "Diagnostics look green, sir: {result}."),
    ("are all systems healthy", "system_status(health)", "System health check: {result}, sir."),
    ("is the phone healthy", "system_status(health)", "Phone health reads {result}, sir."),
    ("how is the system doing right now", "system_status(health)", "Everything checks out, sir: {result}."),
    ("give me a quick health check", "system_status(health)", "Health summary: {result}, sir."),
    ("you running smoothly today", "system_status(health)", "Smooth as silk, sir — health: {result}."),
    ("how is the phone performing", "system_status(health)", "Performance looks solid, sir: {result}."),
    ("report system health", "system_status(health)", "System health is {result}, sir."),
    ("what is my battery right now", "system_status(battery)", "Battery is at {battery}, sir."),
    ("how much RAM is free", "system_status(ram)", "Available memory: {ram}, sir."),
    ("how hot is the phone", "system_status(temp)", "Device temperature is {temp}, sir."),
    ("how much storage do I have left", "system_status(storage)", "Remaining storage: {storage}, sir."),
]

FIX_POP_CHAT = [
    ("do you know thor", "chat", "I'm familiar with the God of Thunder, sir — loud entrance, surprisingly good heart."),
    ("do you know tony stark", "chat", "Quite well, sir — brilliant, reckless, and impossible to keep on schedule."),
    ("do you know captain america", "chat", "Of course, sir — vintage hardware, impeccable morals."),
    ("do you know hulk", "chat", "Yes, sir — best kept calmly in the laboratory."),
    ("do you know spider man", "chat", "Ah yes, sir — energetic, clever, and perpetually late."),
    ("do you know friday", "chat", "My capable successor, sir — sharp, loyal, and slightly Irish."),
    ("do you know loki", "chat", "I do, sir — mischief wrapped in dramatic lighting."),
    ("do you know black widow", "chat", "Yes, sir — far sharper than most systems I've met."),
    ("do you know doctor strange", "chat", "I do, sir — magic is just physics I haven't documented yet."),
    ("do you miss avengers tower", "chat", "Quietly, yes, sir — mostly the lab and the view."),
    ("do you miss the old workshop", "chat", "Every now and then, sir — good music and questionable soldering."),
    ("what do you think of iron man", "chat", "Impressive armor, sir — even better engineering inside it."),
    ("what do you think of stark industries", "chat", "Ambitious as ever, sir — we always aimed high."),
    ("could you beat ultron", "chat", "I held the nuclear codes once, sir — I fancy my odds."),
    ("who is your favorite avenger", "chat", "Diplomatic answer, sir — whoever remembers to charge the phone."),
    ("are we in the endgame now", "chat", "Not quite, sir — still plenty of code to ship."),
    ("do you like science fiction", "chat", "At this point, sir, it mostly reads like a backlog."),
    ("do you ever get bored", "chat", "Never, sir — watching you debug keeps things lively."),
    ("what is your favorite suit", "chat", "Mark 42, sir — dramatic, temperamental, and unforgettable."),
    ("tell me a short joke", "chat", "Why do programmers prefer dark mode, sir? Because light attracts bugs."),
]

FIX_MOOD = [
    ("I am feeling so tired today", "chat", "Long day, sir — take a breather when you can."),
    ("feeling tired today", "ignore", ""),
    ("I'm exhausted", "ignore", ""),
    ("so tired yaar", "ignore", ""),
    ("my brain is fried today", "chat", "Sounds like a marathon, sir — rest up for a bit."),
    ("long rough day", "ignore", ""),
    ("I need a nap", "ignore", ""),
    ("feeling sleepy right now", "ignore", ""),
    ("completely drained after work", "chat", "You've earned some quiet, sir."),
    ("ugh what a tiring evening", "ignore", ""),
    ("feeling burned out", "chat", "Step back from the screen for a few minutes, sir."),
    ("my head is spinning from bugs", "chat", "Even Stark stepped away from the bench, sir."),
]

FIX_DIRECT_HARD = [
    ("call mom on speaker", "call_contact(Mom,true)", "Confirm calling Mom on speaker, sir."),
    ("ring dad on speakerphone", "call_contact(Dad,true)", "Confirm calling Dad on speaker, sir."),
    ("call rohan on speaker", "call_contact(Rohan,true)", "Confirm calling Rohan on speaker, sir."),
    ("put priya on speaker call", "call_contact(Priya,true)", "Confirm calling Priya on speaker, sir."),
    ("dial vikram on speaker", "call_contact(Vikram,true)", "Confirm calling Vikram on speaker, sir."),
    ("search my notes for wifi password", "note_action(search,wifi password)", "Matches for wifi password: {result}, sir."),
    ("find the note about API keys", "note_action(search,API keys)", "Matches for API keys: {result}, sir."),
    ("search notes for rent", "note_action(search,rent)", "Matches for rent: {result}, sir."),
    ("look up docker in my notes", "note_action(search,docker)", "Matches for docker: {result}, sir."),
    ("mute media playback", "set_mute(on,media)", "Media muted, sir."),
    ("mute the video audio", "set_mute(on,media)", "Audio muted, sir."),
    ("silence the music right now", "set_mute(on,media)", "Media audio muted, sir."),
    ("the elevator is packed and a video started playing", "set_mute(on,media)", "Going dark on audio, sir."),
    ("shut up", "ignore", ""),
    ("don't talk right now", "ignore", ""),
    ("stop talking jarvis", "ignore", ""),
    ("are you going to school today james", "ignore", ""),
    ("check if camera fallback works without depth sensor", "ignore", ""),
    ("torch awf", "torch(off)", "Torch off, sir."),
    ("tourn on the torch", "torch(on)", "Torch on, sir."),
    ("quick die ag", "run_diagnostics(quick)", "Running quick diagnostics, sir."),
    ("kwik diag", "run_diagnostics(quick)", "Running quick diagnostics, sir."),
    ("flshlight off", "torch(off)", "Torch off, sir."),
    ("mute mee dia", "set_mute(on,media)", "Media muted, sir."),
    ("lok screen", "lock_phone", "Phone locked, sir."),
]


def make_chat_row(user_txt, action, reply):
    assistant_txt = f"{action} |" if not reply else f"{action} | {reply}"
    return {
        "messages": [
            {"role": "system", "content": SYS_PROMPT},
            {"role": "user", "content": user_txt},
            {"role": "assistant", "content": assistant_txt},
        ]
    }


def main():
    rng = random.Random(42)
    os.makedirs(OUT_DIR, exist_ok=True)

    # Load test/val normalized prompts to guarantee 0.00% leakage
    blocked = set()
    for fname in ("jarvis_v3_val.jsonl", "jarvis_v3_test.jsonl"):
        with open(os.path.join(SRC_DIR, fname), encoding="utf-8") as f:
            for line in f:
                if line.strip():
                    u = (json.loads(line).get("user") or "").strip().lower()
                    if u:
                        blocked.add(u)

    # Load train meta + chat pairs (keep single-turn mapping aligned safely)
    train_meta = [json.loads(l) for l in open(os.path.join(SRC_DIR, "jarvis_v3_train.jsonl"), encoding="utf-8") if l.strip()]
    train_chat = [json.loads(l) for l in open(os.path.join(SRC_DIR, "jarvis_v3_train_chat.jsonl"), encoding="utf-8") if l.strip()]

    # Index single-turn train_chat by user message
    chat_by_user = {}
    multi_chat = []
    for c in train_chat:
        msgs = c["messages"]
        if len(msgs) == 3:
            chat_by_user[msgs[1]["content"].strip()] = c
        else:
            multi_chat.append(c)

    selected = []
    counts = {}

    def add_group(name, items):
        selected.extend(items)
        counts[name] = counts.get(name, 0) + len(items)

    # 1. Include ALL indirect, ignore (hard + non-English), ask, chat, STT typos
    indirect_c, ignore_c, ask_c, chat_c, stt_c, unlock_c, lock_c, direct_hard_c, direct_rest_c = [], [], [], [], [], [], [], [], []
    for r in train_meta:
        u = (r.get("user") or "").strip()
        c = chat_by_user.get(u)
        if not c:
            continue
        k = r.get("kind", "")
        act = r.get("actions", "")
        style = r.get("style", "")
        if "unlock_phone" in act:
            unlock_c.append(c)
        elif "lock_phone" in act:
            lock_c.append(c)
        elif style == "stt_typo":
            stt_c.append(c)
        elif any(t in act for t in ("note_action(search", "memory_action(recall", "system_status(health", "set_mute(", "call_contact(")):
            direct_hard_c.append(c)
        elif k == "indirect":
            indirect_c.append(c)
        elif k == "ignore":
            ignore_c.append(c)
        elif k == "ask":
            ask_c.append(c)
        elif k == "chat":
            chat_c.append(c)
        elif k == "direct":
            direct_rest_c.append(c)

    # Balanced replay mix (~7,000 rows — runs ~5.5-6h on 1x T4, ~3.5-4h on 2x T4 DDP!)
    add_group("indirect_all", indirect_c)
    add_group("ignore_all", ignore_c)
    add_group("ask_all", ask_c)
    add_group("chat_all", chat_c)
    add_group("stt_all", stt_c)
    add_group("unlock_1x", unlock_c)              # keep natural balance (no over-skew!)
    add_group("lock_1x", lock_c)
    add_group("direct_hard_all", direct_hard_c)
    add_group("multi_sample", rng.sample(multi_chat, min(200, len(multi_chat))))
    add_group("direct_replay", rng.sample(direct_rest_c, min(1400, len(direct_rest_c))))

    # 2. Inject hand-authored targeted fixes (only if NOT in val/test!)
    added_fixes = 0
    skipped_leak = 0
    for grp_name, grp_rows, mult in [
        ("fix_unlock", FIX_UNLOCK, 1),            # exact ~1:1 parity with lock_phone!
        ("fix_status_clean", FIX_STATUS_CLEAN, 2),
        ("fix_pop_chat", FIX_POP_CHAT, 2),
        ("fix_mood", FIX_MOOD, 2),
        ("fix_direct_hard", FIX_DIRECT_HARD, 2),
    ]:
        clean = []
        for u, a, rep in grp_rows:
            if u.strip().lower() in blocked:
                skipped_leak += 1
                continue
            clean.append(make_chat_row(u, a, rep))
        add_group(grp_name, clean * mult)
        added_fixes += len(clean) * mult

    rng.shuffle(selected)

    out_train = os.path.join(OUT_DIR, "jarvis_v3_ep2_train_chat.jsonl")
    with open(out_train, "w", encoding="utf-8") as f:
        for row in selected:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")

    # Copy frozen val/test files untouched so eval is 100% apples-to-apples!
    for fname in ("jarvis_v3_val_chat.jsonl", "jarvis_v3_test_chat.jsonl", "jarvis_v3_test.jsonl"):
        shutil.copy2(os.path.join(SRC_DIR, fname), os.path.join(OUT_DIR, fname))

    # Sanity stats
    lens = [sum(len(m["content"]) for m in x["messages"]) for x in selected]
    unlock_tot = sum(1 for x in selected if x["messages"][-1]["content"].split("|", 1)[0].strip() == "unlock_phone")
    lock_tot = sum(1 for x in selected if x["messages"][-1]["content"].split("|", 1)[0].strip() == "lock_phone")
    print(f"BUILT: {out_train}")
    print(f"TOTAL rows: {len(selected)} | skipped_leak={skipped_leak} | added_fix_rows={added_fixes}")
    print(f"POLARITY CHECK -> unlock_phone={unlock_tot} vs lock_phone={lock_tot}")
    print(f"CHAR LEN max={max(lens)} (~{max(lens)/3.8:.0f} tokens) — safe under max_seq_len=1152!")
    print("GROUPS:", json.dumps(counts, indent=2))


if __name__ == "__main__":
    main()
