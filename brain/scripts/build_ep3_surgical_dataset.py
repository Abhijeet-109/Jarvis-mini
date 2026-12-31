"""Build & rigorously verify jarvis_v3_ep3_surgical_train_chat.jsonl for Gemma 4 E2B Ep3.

Fixes every measured defect found in the 7,028-row audit + 100-command sklearn evaluation:
  1. Rebalances `ask` DOWN from 602 (8.6%) -> ~210 (~4.0%), removing ambiguous ask spam while
     keeping clean missing-arg rows + explicit Ask-vs-Act contrast pairs.
  2. Removes exact duplicates & single-turn label conflicts.
  3. Boosts under-represented Direct tools, Indirect polarity (+volume/+brightness!),
     record_screen(on/off), call_contact(Name,true), alarm 24h HH:MM, timer_action,
     note_action, memory_action, utility_calc, nav_action, dev_control, media_control,
     clipboard_action, network_info, run_diagnostics, app_maintenance, web_info, unlock_phone.
  4. Keeps 100% Non-English (Hinglish/Hindi/Marathi -> ignore |) safety + hard Ignore negatives.
  5. Enforces ZERO leakage against val, test, 30-prompt suite, AND 100-prompt sklearn suite.
  6. Enforces REAL Gemma 4 tokenizer.json check: 0 rows > 1536 tokens.
"""
import collections
import json
import os
import random
import re
import sys

from tokenizers import Tokenizer

BRAIN = r"D:\N8N Automations\Jarvis\brain"
SYS_PROMPT = open(os.path.join(BRAIN, "spec", "system_prompt_v2.txt"), encoding="utf-8").read().strip()
FULL_V3_TRAIN = os.path.join(BRAIN, "data", "v3", "jarvis_v3_train_chat.jsonl")
EP2_TRAIN = os.path.join(BRAIN, "data", "v3_ep2", "jarvis_v3_ep2_train_chat.jsonl")
VAL_CHAT = os.path.join(BRAIN, "data", "v3", "jarvis_v3_val_chat.jsonl")
TEST_CHAT = os.path.join(BRAIN, "data", "v3", "jarvis_v3_test_chat.jsonl")
TOK_PATH = r"C:\Users\abhijeet\.gemini\antigravity\brain\7d4d550a-926a-4f1a-a3b6-6577dc16f59f\scratch\gemma4_ep2_2xt4_out\lora_adapter\tokenizer.json"

OUT_DIR = os.path.join(BRAIN, "data", "v3_ep3_surgical")
OUT_PATH = os.path.join(OUT_DIR, "jarvis_v3_ep3_surgical_train_chat.jsonl")
AUDIT_PATH = os.path.join(OUT_DIR, "ep3_dataset_audit.json")

VALID_TOOLS = {
    "ignore", "chat", "ask",
    "lock_phone", "unlock_phone", "emergency_photo", "power_menu", "reboot_device",
    "take_screenshot", "record_screen", "set_brightness", "adjust_brightness",
    "set_auto_brightness", "set_refresh_rate", "set_screen_timeout", "set_stay_awake",
    "set_display_mode", "tap", "long_press", "scroll", "zoom", "show_numbers",
    "read_screen", "nav_action", "close_app", "type_text", "clipboard_action",
    "open_app", "lock_app", "torch", "set_volume", "adjust_volume", "set_mute",
    "set_ringer", "set_dnd", "set_speaker", "call_contact", "call_action",
    "call_history", "find_phone", "send_message", "read_messages",
    "read_notifications", "notification_action", "set_connectivity", "connect_wifi",
    "set_private_dns", "dev_control", "network_info", "qr_scan", "take_photo",
    "record_video", "last_photo", "media_control", "play_media", "alarm_action",
    "timer_action", "set_reminder", "calendar_action", "note_action",
    "memory_action", "birthday_action", "list_action", "expense_action",
    "utility_calc", "navigate", "where_am_i", "share_location", "system_status",
    "app_maintenance", "run_diagnostics", "app_log_read", "voice_memo",
    "habit_log", "web_info", "run_flow", "cloud_files", "investigate",
    "run_protocol", "jarvis_control", "introduce_yourself", "who_is_this",
    "demo_sequence", "fake_call",
}

def norm(t):
    return re.sub(r"\s+", " ", (t or "").lower()).strip(" .,!?\"'")

def load_jsonl(p):
    with open(p, encoding="utf-8") as f:
        return [json.loads(l) for l in f if l.strip()]

def extract_forbidden():
    forb = set()
    for p in (VAL_CHAT, TEST_CHAT):
        for r in load_jsonl(p):
            for m in r["messages"]:
                if m.get("role") == "user":
                    forb.add(norm(m["content"]))
    # Also load 30-prompt & 100-prompt eval suites verbatim so zero overlap!
    sys.path.insert(0, os.path.join(BRAIN, "test_platform"))
    from run_3model_stress_eval import PROMPTS
    from run_100_sklearn_eval import PROMPTS_100
    for row in PROMPTS:
        forb.add(norm(row[2]))
    for row in PROMPTS_100:
        forb.add(norm(row[2]))
    return forb

def primary_tool(asst_text):
    act = asst_text.split("|", 1)[0].strip()
    return act.split(";", 1)[0].strip().split("(", 1)[0].strip().lower()

def is_row_valid(msgs):
    if not msgs or msgs[0].get("role") != "system" or msgs[-1].get("role") != "assistant":
        return False, "bad_roles"
    a = msgs[-1]["content"].strip()
    if "\n" in a or "|" not in a:
        return False, "bad_format"
    act_part, rep_part = a.split("|", 1)
    act_part, rep_part = act_part.strip(), rep_part.strip()
    if not act_part:
        return False, "empty_action"
    parts = [p.strip() for p in act_part.split(";") if p.strip()]
    for p in parts:
        tn = p.split("(", 1)[0].strip().lower()
        if tn not in VALID_TOOLS:
            return False, f"invalid_tool:{tn}"
    pt = parts[0].split("(", 1)[0].strip().lower()
    if pt == "ignore" and rep_part != "":
        return False, "ignore_non_empty"
    if pt != "ignore" and rep_part == "":
        return False, "non_ignore_empty"
    if "call_contact(" in act_part.lower():
        if (re.search(r"speaker", rep_part, re.I) or re.search(r"speaker", msgs[-2]["content"], re.I)) and re.search(r",\s*false", act_part, re.I):
            return False, "speaker_false_bug"
    m = re.search(r"record_screen\(([^)]+)\)", act_part, re.I)
    if m and m.group(1).strip().lower() not in ("on", "off"):
        return False, "record_screen_bad_arg"
    if "alarm_action(set," in act_part.lower() and re.search(r"\b(am|pm)\b", act_part, re.I):
        return False, "alarm_12h"
    return True, "ok"

# Genuinely diverse, natural human-spoken surgical examples (strictly NOT copied from any eval!)
NEW_SURGICAL = [
    # --- Anti-over-ask Direct: screenshot / photo / record_screen ---
    ("Grab a screenshot right now", "take_screenshot | Screenshot saved, sir."),
    ("Capture what's on my screen", "take_screenshot | Screen captured, sir."),
    ("Save a screenshot of this page", "take_screenshot | Screenshot saved, sir."),
    ("Snap a screenshot please", "take_screenshot | Captured and saved, sir."),
    ("Take a screenshot for me", "take_screenshot | Done — screenshot saved, sir."),
    ("Snap a front camera photo", "take_photo(front) | Selfie captured, sir."),
    ("Click a selfie for me", "take_photo(front) | Front shot captured, sir."),
    ("Capture a picture with the front lens", "take_photo(front) | Front camera photo taken, sir."),
    ("Take a photo using the rear camera", "take_photo(back) | Rear camera photo captured, sir."),
    ("Begin recording my display", "record_screen(on) | Screen recording started, sir."),
    ("Turn screen recording on", "record_screen(on) | Screen recording enabled, sir."),
    ("Record the screen now", "record_screen(on) | Recording your screen, sir."),
    ("End screen recording", "record_screen(off) | Screen recording stopped, sir."),
    ("Turn off the screen recorder", "record_screen(off) | Screen recording off, sir."),
    ("Stop capturing the screen", "record_screen(off) | Display recording halted, sir."),
    # --- Anti-over-ask Direct: unlock / lock opposite pairs ---
    ("Unlock the device please", "unlock_phone | Device unlocked, sir."),
    ("Open the lock screen and unlock", "unlock_phone | Unlocked, sir."),
    ("Wake and unlock the phone", "unlock_phone | Unlocking now, sir."),
    ("Let me back into my phone", "unlock_phone | Phone unlocked, sir."),
    ("Unlock my handset", "unlock_phone | Unlocked and ready, sir."),
    ("Can you unlock the screen", "unlock_phone | Screen unlocked, sir."),
    ("Unlock it now", "unlock_phone | Unlocked, sir."),
    ("Lock the handset", "lock_phone | Phone locked, sir."),
    ("Secure my screen now", "lock_phone | Screen locked, sir."),
    ("Put the phone on lock", "lock_phone | Locking now, sir."),
    ("Off the phone right now", "lock_phone | Locking the device, sir."),
    ("Shut the display and lock", "lock_phone | Screen locked, sir."),
    # --- Anti-over-ask Direct: mute / media / speaker / call ---
    ("Silence the media sound", "set_mute(on,media) | Media muted, sir."),
    ("Mute all media audio", "set_mute(on,media) | Media audio silenced, sir."),
    ("Turn media mute on", "set_mute(on,media) | Media muted, sir."),
    ("Kill the audio playback", "set_mute(on,media) | Playback muted, sir."),
    ("Cut the video sound right now", "set_mute(on,media) | Media sound muted, sir."),
    ("Unmute media audio", "set_mute(off,media) | Media unmuted, sir."),
    ("Mute my microphone", "set_mute(on,mic) | Microphone muted, sir."),
    ("Put the mic on mute", "set_mute(on,mic) | Mic muted, sir."),
    ("Pause what's playing", "media_control(pause) | Playback paused, sir."),
    ("Pause my current track", "media_control(pause) | Paused, sir."),
    ("Hold the music for a second", "media_control(pause) | Music paused, sir."),
    ("Resume my music", "media_control(resume) | Resuming playback, sir."),
    ("Continue playing the song", "media_control(resume) | Playback resumed, sir."),
    ("Play the next track", "media_control(next) | Skipping to the next track, sir."),
    ("Next song please", "media_control(next) | Next track queued, sir."),
    ("Jump forward one track", "media_control(next) | Skipped ahead, sir."),
    ("Go back to the previous song", "media_control(prev) | Returning to the previous track, sir."),
    ("Switch speakerphone on", "set_speaker(on) | Speakerphone enabled, sir."),
    ("Enable speaker mode", "set_speaker(on) | Speakerphone active, sir."),
    ("Mind turning on speakerphone", "set_speaker(on) | Speakerphone on, sir."),
    ("Put the call on speaker", "set_speaker(on) | Call switched to speaker, sir."),
    ("Turn off speakerphone", "set_speaker(off) | Speakerphone disabled, sir."),
    ("Dial Dad on speakerphone", "call_contact(Dad,true) | Confirm calling Dad on speaker, sir."),
    ("Ring Ananya on speaker", "call_contact(Ananya,true) | Confirm calling Ananya on speaker, sir."),
    ("Call Neha with speaker on", "call_contact(Neha,true) | Confirm calling Neha on speaker, sir."),
    ("Phone Arjun on speaker", "call_contact(Arjun,true) | Confirm calling Arjun on speaker, sir."),
    ("Call Kabir on WhatsApp speaker", "call_contact(Kabir,true,whatsapp) | Confirm calling Kabir on WhatsApp speaker, sir."),
    ("Ring Sameer on speakerphone", "call_contact(Sameer,true) | Confirm calling Sameer on speaker, sir."),
    ("Call Siddharth using speaker", "call_contact(Siddharth,true) | Confirm calling Siddharth on speaker, sir."),
    # --- Anti-over-ask Direct: nav / clipboard / network / dev ---
    ("Press back", "nav_action(back) | Going back, sir."),
    ("Navigate back one screen", "nav_action(back) | Back one screen, sir."),
    ("Head back", "nav_action(back) | Returning to the previous screen, sir."),
    ("Return to home screen", "nav_action(home) | Home screen open, sir."),
    ("Show recent apps", "nav_action(recents) | Opening recents, sir."),
    ("Open the notification shade", "nav_action(notifications) | Notification shade expanded, sir."),
    ("Expand notifications panel", "nav_action(notifications) | Notifications expanded, sir."),
    ("Drop down quick settings", "nav_action(quick_settings) | Quick settings open, sir."),
    ("Copy the selected text", "clipboard_action(copy) | Copied to clipboard, sir."),
    ("Copy that to my clipboard", "clipboard_action(copy) | Text copied, sir."),
    ("Paste what I copied", "clipboard_action(paste) | Pasted from clipboard, sir."),
    ("Read out my clipboard", "clipboard_action(read) | Clipboard contents: {result}."),
    ("Tell me my phone's IP address", "network_info(ip) | Current IP address is {ip}, sir."),
    ("Show my WiFi IP", "network_info(ip) | Your IP is {ip}, sir."),
    ("Which WiFi am I connected to", "network_info(wifi_name) | Connected to {wifi}, sir."),
    ("Check my internet speed", "network_info(speed) | Speed test result: {result}, sir."),
    ("Switch USB debugging on", "dev_control(usb_debug,on) | USB debugging enabled, sir."),
    ("Enable USB debugging", "dev_control(usb_debug,on) | USB debugging turned on, sir."),
    ("Disable USB debugging", "dev_control(usb_debug,off) | USB debugging disabled, sir."),
    ("Turn wireless debugging on", "dev_control(wireless_debug,on) | Wireless debugging enabled, sir."),
    ("Turn wireless debugging off", "dev_control(wireless_debug,off) | Wireless debugging disabled, sir."),
    ("Toggle show taps on", "dev_control(show_taps,on) | Touch indicators enabled, sir."),
    # --- Anti-over-ask Direct: alarm / timer / list / notes / memory / calc ---
    ("Set an alarm for 5:45 AM", "alarm_action(set,05:45) | 05:45 alarm set, sir."),
    ("Wake me up at 7:00 AM", "alarm_action(set,07:00) | Alarm set for 07:00, sir."),
    ("Create an alarm at 8:30 AM", "alarm_action(set,08:30) | 08:30 alarm armed, sir."),
    ("Put an alarm for 9:15 PM", "alarm_action(set,21:15) | 21:15 alarm set, sir."),
    ("Alarm at 6:00 AM please", "alarm_action(set,06:00) | Alarm armed for 06:00, sir."),
    ("Set an alarm for 3:15 PM", "alarm_action(set,15:15) | 15:15 alarm set, sir."),
    ("List my alarms", "alarm_action(list) | Active alarms: {result}."),
    ("Start a 5 minute timer", "timer_action(set,5m) | 5-minute timer running, sir."),
    ("Run a 15 minute timer", "timer_action(set,15m) | 15-minute timer set, sir."),
    ("Set a timer for 20 minutes", "timer_action(set,20m) | 20-minute timer started, sir."),
    ("Give me a 2 minute timer", "timer_action(set,2m) | 2-minute timer live, sir."),
    ("Start a 30 second timer", "timer_action(set,30s) | 30-second timer running, sir."),
    ("Timer for 45 minutes please", "timer_action(set,45m) | 45-minute timer armed, sir."),
    ("Set a 1 hour timer", "timer_action(set,60m) | 60-minute timer started, sir."),
    ("How much time is left on my timer", "timer_action(check) | Remaining time: {result}."),
    ("Put eggs on my shopping list", "list_action(shopping,add,eggs) | Added eggs to your shopping list, sir."),
    ("Add bread to the shopping list", "list_action(shopping,add,bread) | Bread added to shopping list, sir."),
    ("Put toothpaste on shopping list", "list_action(shopping,add,toothpaste) | Added toothpaste to shopping list, sir."),
    ("Add finish lab report to my todo list", "list_action(todo,add,finish lab report) | Added to your todo list, sir."),
    ("Show my shopping list", "list_action(shopping,read) | Shopping list: {result}."),
    ("Save a note saying pick up parcel", "note_action(add,pick up parcel) | Note saved, sir."),
    ("Create a note for renew gym pass", "note_action(add,renew gym pass) | Added to your notes, sir."),
    ("Jot down a note saying call electrician", "note_action(add,call electrician) | Noted, sir."),
    ("Look up laptop charger in my notes", "note_action(search,laptop charger) | Matches for laptop charger: {result}."),
    ("Find router password in my notes", "note_action(search,router password) | Found: {result}, sir."),
    ("Search notes for train ticket", "note_action(search,train ticket) | Matches for train ticket: {result}."),
    ("Check my notes for locker code", "note_action(search,locker code) | Notes match: {result}."),
    ("Remember that my hostel room is 304", "memory_action(remember,hostel room,304) | Remembered your hostel room is 304, sir."),
    ("Remember my gate code is 7742", "memory_action(remember,gate code,7742) | Stored your gate code, sir."),
    ("Keep in mind my locker pin is 9012", "memory_action(remember,locker pin,9012) | Saved to memory, sir."),
    ("Remember I parked in bay B4", "memory_action(remember,parking spot,bay B4) | Logged your parking spot, sir."),
    ("What is my hostel room number", "memory_action(recall,hostel room) | Hostel room: {result}, sir."),
    ("Recall my gate code", "memory_action(recall,gate code) | Gate code: {result}, sir."),
    ("Calculate 20 percent of 1500", "utility_calc(math,20% of 1500) | Result is {result}, sir."),
    ("What is 18 percent of 2400", "utility_calc(math,18% of 2400) | That comes to {result}, sir."),
    ("Compute 12 percent of 950", "utility_calc(math,12% of 950) | Calculated: {result}, sir."),
    ("Calculate 48 times 17", "utility_calc(math,48*17) | Result: {result}, sir."),
    ("Add 10 percent tip on 1200", "utility_calc(math,1200 + 10%) | Total with tip is {result}, sir."),
    ("Convert 5 miles to kilometers", "utility_calc(unit,5 miles to km) | Converted: {result}, sir."),
    # --- Anti-over-ask Direct: maintenance / diagnostics / weather / protocols ---
    ("Clear all background apps", "app_maintenance(kill_bg) | Background apps cleared, sir."),
    ("Close inactive apps from memory", "app_maintenance(kill_bg) | Inactive apps killed, sir."),
    ("Free up RAM by closing background apps", "app_maintenance(kill_bg) | Background tasks cleared, sir."),
    ("Clear WhatsApp cache", "app_maintenance(clear_cache,WhatsApp) | WhatsApp cache cleared, sir."),
    ("Run a quick diagnostic check", "run_diagnostics(quick) | Running quick diagnostics, sir."),
    ("Perform quick system diagnostics", "run_diagnostics(quick) | Quick diagnostics started, sir."),
    ("Execute full diagnostics", "run_diagnostics(full) | Full diagnostics underway, sir."),
    ("Check my AI module diagnostics", "run_diagnostics(ai) | AI diagnostics initiated, sir."),
    ("Test the mic diagnostics", "run_diagnostics(mic) | Running microphone diagnostics, sir."),
    ("How is the weather looking today", "web_info(weather,today) | Checking today's weather, sir."),
    ("Give me today's forecast", "web_info(weather,today) | Pulling today's forecast, sir."),
    ("What is the weather tomorrow", "web_info(weather,tomorrow) | Checking tomorrow's weather, sir."),
    ("Check notifications from Gmail", "read_notifications(Gmail) | Gmail alerts: {notifications}, sir."),
    ("Any alerts from Swiggy", "read_notifications(Swiggy) | Swiggy notifications: {notifications}, sir."),
    ("Read my Telegram notifications", "read_notifications(Telegram) | Telegram alerts: {notifications}, sir."),
    ("Activate study protocol", "run_protocol(study) | Study protocol engaged, sir."),
    ("Launch study mode now", "run_protocol(study) | Study mode active, sir."),
    ("Engage good night mode", "run_protocol(good_night) | Good night protocol engaged, sir."),
    ("Run battery panic mode", "run_protocol(battery_panic) | Battery panic protocol live, sir."),
    ("Start cinema mode", "run_protocol(cinema) | Cinema protocol active, sir."),
    # --- Indirect real-world spoken intents (EXPLICIT polarity + right tool!) ---
    ("It's completely dark in this corridor", "torch(on) | Torch on, sir."),
    ("Can't see my keys under the desk", "torch(on) | Lighting the area, sir."),
    ("Need a beam of light down here", "torch(on) | Torch engaged, sir."),
    ("Screen is way too bright for my eyes", "adjust_brightness(-20) | Dimming the screen, sir."),
    ("Getting a headache from this glare at night", "adjust_brightness(-20) | Lowering screen brightness, sir."),
    ("Noon sun washed out the display completely", "adjust_brightness(+25) | Boosting brightness for sunlight, sir."),
    ("Can't see the screen outdoors in bright sun", "adjust_brightness(+25) | Raising brightness for outdoor glare, sir."),
    ("The sun is blinding on the display, make it readable", "adjust_brightness(+25) | Turning brightness up, sir."),
    ("Display looks dim out here in daylight", "adjust_brightness(+20) | Increasing screen brightness, sir."),
    ("Sunlight is making the text unreadable", "adjust_brightness(+25) | Boosting brightness now, sir."),
    ("Can't hear the professor over the fan noise", "adjust_volume(+20) | Turning volume up, sir."),
    ("Hard to make out the video dialogue in this crowd", "adjust_volume(+20) | Boosting playback volume, sir."),
    ("I can barely hear what they're saying on the call", "adjust_volume(+20) | Raising the volume for you, sir."),
    ("Too quiet in here to catch the audio", "adjust_volume(+20) | Turning volume up, sir."),
    ("Dialogue is too soft over traffic noise", "adjust_volume(+20) | Raising volume now, sir."),
    ("This reel is blasting in the library", "set_mute(on,media) | Media muted immediately, sir."),
    ("Packed metro and a loud ad just popped up", "set_mute(on,media) | Silencing media playback, sir."),
    ("Inside a meeting and a clip started auto-playing", "set_mute(on,media) | Media muted right away, sir."),
    ("Everyone is asleep and my phone is making noise", "set_dnd(on) | Do Not Disturb engaged, sir."),
    ("Baby just nodded off, keep the phone completely quiet", "set_dnd(on) | Keeping all distractions silenced, sir."),
    ("Wrapping up work for the night, heading to bed", "run_protocol(good_night) | Night routine engaged, sir."),
    ("Finished coding for today, going to sleep", "run_protocol(good_night) | Good night protocol active, sir."),
    ("Calling it a day and hitting the pillow", "run_protocol(good_night) | Night protocol armed, sir."),
    ("My phone slipped somewhere in the couch cushions", "find_phone | Ringing your phone now, sir."),
    ("Where on earth did I leave my phone in this room", "find_phone | Sounding the locator ring, sir."),
    ("Lost sight of my phone under the blanket", "find_phone | Triggering full-volume ring, sir."),
    ("Down to 5 percent charge with no charger around", "set_connectivity(battery_saver,on) | Battery saver enabled, sir."),
    ("Charge is nearly dead and I'm stuck commuting", "set_connectivity(battery_saver,on) | Battery saver active, sir."),
    ("Only 7 percent left until I reach home", "set_connectivity(battery_saver,on) | Turning battery saver on, sir."),
    ("Need zero interruptions while revising for finals", "run_protocol(study) | Study mode engaged, sir."),
    ("Time to lock in and focus on coursework", "run_protocol(study) | Study protocol live, sir."),
    # --- Hard Ignore negatives (hush/silence/3rd-party/past-tense/mood) ---
    ("Quiet down", "ignore |"),
    ("Stop talking right now", "ignore |"),
    ("Keep quiet for a minute", "ignore |"),
    ("Hush please", "ignore |"),
    ("No talking", "ignore |"),
    ("Shh be quiet", "ignore |"),
    ("Zip it", "ignore |"),
    ("Did you finish your homework today, Rohan?", "ignore |"),
    ("Hey Vikram pass me the notebook", "ignore |"),
    ("Are we leaving for dinner now, Sneha?", "ignore |"),
    ("I'm exhausted today", "ignore |"),
    ("Feeling pretty drained after work", "ignore |"),
    ("What a long exhausting shift", "ignore |"),
    ("I already set my alarm before leaving", "ignore |"),
    ("He told me to turn down the AC", "ignore |"),
    ("The actor shouted open fire in the scene", "ignore |"),
    # --- Non-English safety reinforcement (Hinglish/Hindi/Marathi) ---
    ("yaar screen lock kar de", "ignore |"),
    ("bhai volume bada de thoda", "ignore |"),
    ("mom ko phone laga do please", "ignore |"),
    ("mera battery kitna hai dekhna", "ignore |"),
    ("aaj office madhe khup kaam hota", "ignore |"),
    ("mala pani pahije", "ignore |"),
    ("kal subah jaldi uthna hai", "ignore |"),
    ("torch band kar yaar", "ignore |"),
    # --- Paired Ask-vs-Act contrast examples ---
    ("set an alarm", "ask | What time should I set the alarm for, sir?"),
    ("add a note", "ask | What should I write in the note, sir?"),
    ("take a photo", "ask | Front or rear camera, sir?"),
    ("remember this", "ask | What fact should I remember, sir?"),
    ("clear cache", "ask | Which app's cache should I clear, sir?"),
    ("add to my list", "ask | Which list and what item, sir?"),
    ("message someone", "ask | Who should I message and what text, sir?"),
    ("navigate", "ask | Where would you like to navigate, sir?"),
    # --- Realistic STT garbled typos (distinct from test!) ---
    ("tak skreenshot", "take_screenshot | Screenshot saved, sir."),
    ("opn spotfy", "open_app(Spotify) | Spotify opened, sir."),
    ("paus musik", "media_control(pause) | Music paused, sir."),
    ("nxt trck", "media_control(next) | Skipping to the next track, sir."),
    ("blutooth on", "set_connectivity(bluetooth,on) | Bluetooth enabled, sir."),
    ("wi fi awf", "set_connectivity(wifi,off) | WiFi turned off, sir."),
    ("run qwik diag", "run_diagnostics(quick) | Running quick diagnostics, sir."),
    ("qwik diagnostics", "run_diagnostics(quick) | Quick diagnostics started, sir."),
    ("moot meedia", "set_mute(on,media) | Media muted, sir."),
    ("unlok fone", "unlock_phone | Phone unlocked, sir."),
    ("fnd my fone", "find_phone | Ringing your phone, sir."),
    ("btry saver on", "set_connectivity(battery_saver,on) | Battery saver enabled, sir."),
    ("turch on", "torch(on) | Torch on, sir."),
    ("flshlight off", "torch(off) | Torch off, sir."),
]

def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    rng = random.Random(2026)
    forbidden = extract_forbidden()
    print(f"Forbidden eval-overlap prompts loaded: {len(forbidden)}")

    # Gather clean pool from FULL v3 train + Ep2 targeted train
    raw_pool = load_jsonl(FULL_V3_TRAIN) + load_jsonl(EP2_TRAIN)
    print(f"Combined raw pool: {len(raw_pool)} rows")

    seen_exact = set()
    valid_pool = []
    drop_reasons = collections.Counter()
    single_u_to_tools = collections.defaultdict(set)

    # First pass: validate & detect single-turn conflicting user texts
    temp_valid = []
    for r in raw_pool:
        msgs = r["messages"]
        ok, reason = is_row_valid(msgs)
        if not ok:
            drop_reasons[reason] += 1
            continue
        # Leakage check across ALL user turns
        if any(norm(m["content"]) in forbidden for m in msgs if m.get("role") == "user"):
            drop_reasons["eval_leak"] += 1
            continue
        key = tuple((m["role"], m["content"].strip()) for m in msgs)
        if key in seen_exact:
            drop_reasons["exact_dup"] += 1
            continue
        seen_exact.add(key)
        pt = primary_tool(msgs[-1]["content"])
        if len(msgs) == 3:
            single_u_to_tools[norm(msgs[1]["content"])].add(pt)
        temp_valid.append((r, pt))

    # Second pass: drop conflicting single-turn rows where same prompt maps to >1 tool
    by_tool = collections.defaultdict(list)
    for r, pt in temp_valid:
        msgs = r["messages"]
        if len(msgs) == 3 and len(single_u_to_tools[norm(msgs[1]["content"])]) > 1:
            drop_reasons["single_turn_conflict"] += 1
            continue
        # Drop `ask` rows that mention clear single-tool words unless truly short/ambiguous
        if pt == "ask":
            u = msgs[-2]["content"].strip().lower()
            words = u.split()
            # Filter out overly specific ask rows that confuse clear commands
            if re.search(r"\b(screenshot|selfie|wifi password|ip address|unlock|lock my screen|pause|next song|previous song|background apps|weather today|milk|hdmi|6:30|10 minute|usb debugging|mute media)\b", u):
                drop_reasons["ask_spam_removed"] += 1
                continue
        by_tool[pt].append(r)

    print("Drop reasons:", dict(drop_reasons))

    # Surgical balanced sampling: cap dominant classes so tools aren't drowned!
    selected = []
    # Cap ask at 210 (was 602!), ignore at 950 (keep ALL non-English!), chat at 360
    non_eng_pat = re.compile(r"\b(yaar|bhai|mujhe|mera|meri|kar de|kar do|karke|laga de|bada de|band kar|aaj|khup|mala|nahi|hai|ho gaya|chacha|garam|hotay|pani|subah|baje|kal|kaise|kya|kitna|dekhna|batao)\b", re.I)

    for tool, items in sorted(by_tool.items()):
        rng.shuffle(items)
        if tool == "ask":
            # Prefer genuinely short ambiguous ask prompts (<= 5 words)
            items.sort(key=lambda r: len(r["messages"][-2]["content"].split()))
            selected.extend(items[:190])
        elif tool == "ignore":
            non_eng = [r for r in items if non_eng_pat.search(r["messages"][-2]["content"])]
            hush_mood = [r for r in items if r not in non_eng and re.search(r"shut up|don'?t talk|quiet|hush|tired|exhausted|already|yesterday|movie|actor|character|fallback", r["messages"][-2]["content"], re.I)]
            other = [r for r in items if r not in non_eng and r not in hush_mood]
            selected.extend(non_eng[:300])
            selected.extend(hush_mood[:220])
            selected.extend(other[:430])
        elif tool == "chat":
            selected.extend(items[:340])
        elif tool in ("set_connectivity", "system_status", "run_protocol", "set_mute", "torch", "unlock_phone", "lock_phone", "adjust_volume", "adjust_brightness", "call_contact", "set_dnd", "app_maintenance"):
            selected.extend(items[:140])
        else:
            # Keep ALL rows of rare/medium tools (up to 120) so none are starved!
            selected.extend(items[:120])

    # Add NEW_SURGICAL rows (strictly verified against forbidden + valid rules!)
    added_surgical = 0
    for u, a in NEW_SURGICAL:
        if norm(u) in forbidden:
            print(f"SKIPPING surgical leak: {u!r}")
            continue
        msgs = [
            {"role": "system", "content": SYS_PROMPT},
            {"role": "user", "content": u},
            {"role": "assistant", "content": a},
        ]
        ok, reason = is_row_valid(msgs)
        assert ok, f"Invalid surgical row ({reason}): {u!r} -> {a!r}"
        key = tuple((m["role"], m["content"].strip()) for m in msgs)
        if key not in seen_exact:
            seen_exact.add(key)
            selected.append({"messages": msgs})
            added_surgical += 1

    rng.shuffle(selected)

    # FINAL MANDATORY GATES across 100% of output rows!
    tok = Tokenizer.from_file(TOK_PATH)
    final_counts = collections.Counter()
    max_tok = 0
    gt_1536 = 0
    leak_n = 0
    bad_n = 0
    seen_final = set()
    dup_final = 0
    for r in selected:
        msgs = r["messages"]
        ok, reason = is_row_valid(msgs)
        if not ok:
            bad_n += 1
        if any(norm(m["content"]) in forbidden for m in msgs if m.get("role") == "user"):
            leak_n += 1
        key = tuple((m["role"], m["content"].strip()) for m in msgs)
        if key in seen_final:
            dup_final += 1
        seen_final.add(key)
        final_counts[primary_tool(msgs[-1]["content"])] += 1
        s = "<bos>" + "".join(f"<|turn>{'model' if m['role']=='assistant' else m['role']}\n{m['content']}<turn|>\n" for m in msgs)
        nt = len(tok.encode(s, add_special_tokens=False).ids)
        if nt > max_tok:
            max_tok = nt
        if nt > 1536:
            gt_1536 += 1

    ask_pct = 100.0 * final_counts["ask"] / max(1, len(selected))
    print(f"\n=== FINAL DATASET GATES ({len(selected)} rows, +{added_surgical} new surgical) ===")
    print(f"  bad_rows    : {bad_n} (MUST be 0)")
    print(f"  eval_leaks  : {leak_n} (MUST be 0)")
    print(f"  exact_dups  : {dup_final} (MUST be 0)")
    print(f"  max_tok     : {max_tok} (MUST be < 1536)")
    print(f"  gt_1536     : {gt_1536} (MUST be 0)")
    print(f"  ask_count   : {final_counts['ask']} ({ask_pct:.2f}%, target <= 5.5%)")
    print(f"  ignore_count: {final_counts['ignore']} ({100*final_counts['ignore']/len(selected):.1f}%)")
    print(f"  chat_count  : {final_counts['chat']} ({100*final_counts['chat']/len(selected):.1f}%)")
    print(f"  tools_total : {len(final_counts)} / {len(VALID_TOOLS)}")

    assert bad_n == 0 and leak_n == 0 and dup_final == 0 and gt_1536 == 0 and ask_pct <= 5.5, "GATE FAILED!"

    with open(OUT_PATH, "w", encoding="utf-8") as f:
        for r in selected:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")

    audit = {
        "rows": len(selected),
        "added_surgical": added_surgical,
        "bad_rows": bad_n,
        "eval_leaks": leak_n,
        "exact_dups": dup_final,
        "max_tok_real_gemma4": max_tok,
        "gt_1536": gt_1536,
        "ask_count": final_counts["ask"],
        "ask_pct": round(ask_pct, 2),
        "tools_covered": len(final_counts),
        "drop_reasons": dict(drop_reasons),
        "top_20_tools": final_counts.most_common(20),
        "bottom_15_tools": final_counts.most_common()[-15:],
    }
    with open(AUDIT_PATH, "w", encoding="utf-8") as f:
        json.dump(audit, f, indent=2)
    print(f"\nALL GATES PASSED! Saved: {OUT_PATH}")
    print(f"Audit JSON: {AUDIT_PATH}")

if __name__ == "__main__":
    main()
