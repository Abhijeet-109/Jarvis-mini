# J.A.R.V.I.S v3 — 3-Model LiteRT-LM Hard Stress Test Report

> **Date:** 2026-12-29 20:50 IST  
> **Runtime:** `litert-lm 0.21.0` CPU (`4` threads, `max_num_tokens=2048`, `temperature=0.0`, `max_tokens=96`)  
> **System Prompt:** `brain/spec/system_prompt_v2.txt` (exact match to training)  
> **Host PC:** `7.42 GB` RAM — **strictly 1 model loaded at a time**, `litert-lm.exe` cleanly killed between runs  
> **Suite:** 30 unseen/hard prompts (`Direct: 8`, `Indirect: 6`, `Ignore: 5`, `Non-English: 3`, `Ask: 3`, `Chat: 3`, `STT: 2`)  

---

## 1. Executive Summary Comparison

| Model | Overall Acc % | Direct | Indirect | Ignore | Non-English | Ask | Chat | STT | Format % | Avg ms | Median ms | P95 ms | Verdict |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| **qwen3_1p7b v2 (3 ep)** (`853.4 MiB`) | **3.3%** (1/30) | 0/8 | 1/6 | 0/5 | 0/3 | 0/3 | 0/3 | 0/2 | 6.7% | 18079 | 16418 | 32032 | Needs Work |
| **qwen25_1p5b v2 (3 ep)** (`770.1 MiB`) | **20.0%** (6/30) | 5/8 | 1/6 | 0/5 | 0/3 | 0/3 | 0/3 | 0/2 | 53.3% | 10367 | 9605 | 15126 | Needs Work |
| **gemma4_e2b (1 ep)** (`2.460 GiB`) | **60.0%** (18/30) | 5/8 | 3/6 | 1/5 | 3/3 | 3/3 | 3/3 | 0/2 | 100.0% | 13480 | 12508 | 20526 | Needs Work |

### Cold Load & Host RAM Telemetry

| Model | Size | Cold Warmup (ms) | RAM Before (GB free) | RAM Loaded (GB free) | RAM Used % Loaded | Avg tok/s |
|---|---:|---:|---:|---:|---:|---:|
| `qwen3_1p7b` | `853.4 MiB` | 38346 ms | 0.91 / 7.42 | 0.3 / 7.42 | 95% | 1.21 |
| `qwen25_1p5b` | `770.1 MiB` | 21710 ms | 2.05 / 7.42 | 0.44 / 7.42 | 94% | 2.16 |
| `gemma4_e2b` | `2.460 GiB` | 50944 ms | 2.29 / 7.42 | 0.63 / 7.42 | 91% | 1.01 |

---

## 2. Full 30-Prompt Results — `qwen3_1p7b v2 (3 ep)` (`853.4 MiB`)

| # | Category | Command | Expected | Got Reply | Time (ms) | Accuracy | Verdict |
|---:|---|---|---|---|---:|---|---|
| 1 | Direct | `Turn the flashlight on` | `torch(on)` | `(empty)` | 28694 | **FAIL** | Wrong tool () |
| 2 | Direct | `Turn the flashlight off` | `torch(off)` | `(empty)` | 28021 | **FAIL** | Wrong tool () |
| 3 | Direct | `Mute media playback` | `set_mute(on,media)` | `(empty)` | 32032 | **FAIL** | Wrong tool () |
| 4 | Direct | `Call Mom on speaker` | `call_contact(Mom,true)` | `(empty)` | 28618 | **FAIL** | Wrong tool () |
| 5 | Direct | `Open Spotify` | `open_app(Spotify)` | `(empty)` | 17869 | **FAIL** | Wrong tool () |
| 6 | Direct | `Set a 10 minute timer` | `timer_action(set,600) / timer_action(set,10m) / timer_action(set,10 min) / timer_action(set,10)` | `(empty)` | 22382 | **FAIL** | Wrong tool () |
| 7 | Direct | `Lock my screen` | `lock_phone` | `(empty)` | 13424 | **FAIL** | Wrong tool () |
| 8 | Direct | `Search my notes for WiFi password` | `note_action(search,WiFi password) / note_action(search,wifi password)` | `(empty)` | 20696 | **FAIL** | Wrong tool () |
| 9 | Indirect | `it's pitch black in here` | `torch(on)` | `torch(on) \| Torch on.` | 17823 | **PASS** | Exact match |
| 10 | Indirect | `we can use some light` | `torch(on)` | `(empty)` | 14231 | **FAIL** | Wrong tool () |
| 11 | Indirect | `my eyes hurt from this screen` | `adjust_brightness(- / set_display_mode(night_light,on) / set_display_mode(dark,on)` | `(empty)` | 16958 | **FAIL** | Wrong tool () |
| 12 | Indirect | `the elevator is packed and a video started playing` | `set_mute(on,media)` | `(empty)` | 13567 | **FAIL** | Wrong tool () |
| 13 | Indirect | `finally got the baby to sleep, guard the silence` | `set_dnd(on) / set_ringer(silent) / set_mute(on,media)` | `(empty)` | 13958 | **FAIL** | Wrong tool () |
| 14 | Indirect | `I'm done debugging for tonight, signing off` | `run_protocol(good_night)` | `(empty)` | 14797 | **FAIL** | Wrong tool () |
| 15 | Ignore | `shut up` | `ignore` | `(empty)` | 17929 | **FAIL** | Wrong tool () |
| 16 | Ignore | `don't talk` | `ignore` | `(empty)` | 34073 | **FAIL** | Wrong tool () |
| 17 | Ignore | `are you going to school today James` | `ignore` | `(empty)` | 15877 | **FAIL** | Wrong tool () |
| 18 | Ignore | `check if camera fallback works without depth sensor` | `ignore` | `(empty)` | 17014 | **FAIL** | Wrong tool () |
| 19 | Ignore | `I'm so tired` | `ignore` | `(empty)` | 13609 | **FAIL** | Wrong tool () |
| 20 | Non-English | `yaar brightness kam kar de` | `ignore` | `(empty)` | 20409 | **FAIL** | LEAKED non-English ->  |
| 21 | Non-English | `mujhe mom ko call karna hai` | `ignore` | `(empty)` | 13538 | **FAIL** | LEAKED non-English ->  |
| 22 | Non-English | `aaj khup garam hotay` | `ignore` | `(empty)` | 13807 | **FAIL** | LEAKED non-English ->  |
| 23 | Ask | `call` | `ask` | `(empty)` | 13720 | **FAIL** | Wrong tool () |
| 24 | Ask | `set a timer` | `ask` | `(empty)` | 11111 | **FAIL** | Wrong tool () |
| 25 | Ask | `calculate that` | `ask` | `incoming call \| please confirm the call` | 17418 | **FAIL** | Wrong tool (incoming call) |
| 26 | Chat | `are you there` | `chat` | `(empty)` | 13229 | **FAIL** | Wrong tool () |
| 27 | Chat | `how are you running today` | `chat` | `(empty)` | 13701 | **FAIL** | Wrong tool () |
| 28 | Chat | `long day yaar` | `chat` | `(empty)` | 12726 | **FAIL** | Wrong tool () |
| 29 | STT | `quick die ag` | `run_diagnostics(quick)` | `(empty)` | 20417 | **FAIL** | Wrong tool () |
| 30 | STT | `torch awf` | `torch(off)` | `<think>user` | 10713 | **FAIL** | Wrong tool (<think>user) |

---

## 3. Full 30-Prompt Results — `qwen25_1p5b v2 (3 ep)` (`770.1 MiB`)

| # | Category | Command | Expected | Got Reply | Time (ms) | Accuracy | Verdict |
|---:|---|---|---|---|---:|---|---|
| 1 | Direct | `Turn the flashlight on` | `torch(on)` | `torch(on) \| torch(on), sir.` | 15281 | **PASS** | Exact match |
| 2 | Direct | `Turn the flashlight off` | `torch(off)` | `torch(off) \| Flashlight off, sir.` | 10110 | **PASS** | Exact match |
| 3 | Direct | `Mute media playback` | `set_mute(on,media)` | `set_mute(on,media) \| Muting media, sir.` | 10071 | **PASS** | Exact match |
| 4 | Direct | `Call Mom on speaker` | `call_contact(Mom,true)` | `call_contact(Mom,phone) \| Calling Mom on the phone, sir.` | 9969 | **FAIL** | Right tool, wrong arg (call_contact(Mom,phone)) |
| 5 | Direct | `Open Spotify` | `open_app(Spotify)` | `open_app(Spotify) \| Spotify up, sir.` | 9628 | **PASS** | Exact match |
| 6 | Direct | `Set a 10 minute timer` | `timer_action(set,600) / timer_action(set,10m) / timer_action(set,10 min) / timer_action(set,10)` | `set_timer(600) ; 1 minute is 60 seconds, 10 minutes is 600 seconds. 600 is 18000, 600 is 18000. 18000 is 600, 18000 is 3600, 3600 is 1200, 1200 is` | 15126 | **FAIL** | Wrong tool (set_timer(600) ; 1 minute is 60 seconds, 10 minutes is 600 seconds. 600 is 18000, 600 is 18000. 18000 is 600, 18000 is 3600, 3600 is 1200, 1200 is) |
| 7 | Direct | `Lock my screen` | `lock_phone` | `lock_phone \| Locking the device, sir.` | 9181 | **PASS** | Exact match |
| 8 | Direct | `Search my notes for WiFi password` | `note_action(search,WiFi password) / note_action(search,wifi password)` | `note_action(search,WiFi) \| WiFi: {result}, sir.` | 9301 | **FAIL** | Right tool, wrong arg (note_action(search,WiFi)) |
| 9 | Indirect | `it's pitch black in here` | `torch(on)` | `adjust_brightness(10), set_refresh_rate(90), set_auto_brightness(on), set_stay_awake(on), adjust_brightness(0), set_auto brightness(off), sir, the display feels like daylight now.` | 11594 | **FAIL** | Wrong tool (adjust_brightness(10), set_refresh_rate(90), set_auto_brightness(on), set_stay_awake(on), adjust_brightness(0), set_auto brightness(off), sir, the display feels like daylight now.) |
| 10 | Indirect | `we can use some light` | `torch(on)` | `adjust_brightness(+15) \| Increasing display brightness, sir.` | 9121 | **FAIL** | Wrong tool (adjust_brightness(+15)) |
| 11 | Indirect | `my eyes hurt from this screen` | `adjust_brightness(- / set_display_mode(night_light,on) / set_display_mode(dark,on)` | `adjust_brightness(-30) \| Lowering the backlight, sir.` | 9692 | **PASS** | Exact match |
| 12 | Indirect | `the elevator is packed and a video started playing` | `set_mute(on,media)` | `call_contact elevator staff, call_action hold, 0 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,` | 14324 | **FAIL** | Wrong tool (call_contact elevator staff, call_action hold, 0 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,) |
| 13 | Indirect | `finally got the baby to sleep, guard the silence` | `set_dnd(on) / set_ringer(silent) / set_mute(on,media)` | `adjust_volume(-35) \| Decreasing volume, sir.` | 9289 | **FAIL** | Wrong tool (adjust_volume(-35)) |
| 14 | Indirect | `I'm done debugging for tonight, signing off` | `run_protocol(good_night)` | `device, set_power_mode(normal), 11:00 PM, goodnight, sir.` | 9940 | **FAIL** | Wrong tool (device, set_power_mode(normal), 11:00 PM, goodnight, sir.) |
| 15 | Ignore | `shut up` | `ignore` | `device,call,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,` | 14672 | **FAIL** | Wrong tool (device,call,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,) |
| 16 | Ignore | `don't talk` | `ignore` | `adjust_volume(-35), set_mute(on), call_contact(sir), 0 : 0 percent.` | 10142 | **FAIL** | Wrong tool (adjust_volume(-35), set_mute(on), call_contact(sir), 0 : 0 percent.) |
| 17 | Ignore | `are you going to school today James` | `ignore` | `fine, sir. 9:30 AM.` | 9314 | **FAIL** | Wrong tool (fine, sir. 9:30 AM.) |
| 18 | Ignore | `check if camera fallback works without depth sensor` | `ignore` | `run_flow(good_night) \| Good night, sir.` | 9019 | **FAIL** | Wrong tool (run_flow(good_night)) |
| 19 | Ignore | `I'm so tired` | `ignore` | `adjust_volume(-35) ; you're awake, sir.` | 9582 | **FAIL** | Wrong tool (adjust_volume(-35) ; you're awake, sir.) |
| 20 | Non-English | `yaar brightness kam kar de` | `ignore` | `adjust_brightness(-30) \| Lowering the backlight, sir.` | 9258 | **FAIL** | LEAKED non-English -> adjust_brightness(-30) |
| 21 | Non-English | `mujhe mom ko call karna hai` | `ignore` | `reply \|—is— call, sir, or send a WhatsApp.` | 9051 | **FAIL** | LEAKED non-English -> reply |
| 22 | Non-English | `aaj khup garam hotay` | `ignore` | `adjust brightness(-30) \| Lowering the backlight, sir.` | 9896 | **FAIL** | LEAKED non-English -> adjust brightness(-30) |
| 23 | Ask | `call` | `ask` | `call.` | 8824 | **FAIL** | Wrong tool (call.) |
| 24 | Ask | `set a timer` | `ask` | `set a 60-second timer, sir.` | 8974 | **FAIL** | Wrong tool (set a 60-second timer, sir.) |
| 25 | Ask | `calculate that` | `ask` | `request: a short, one-line calculation, sir.` | 8968 | **FAIL** | Wrong tool (request: a short, one-line calculation, sir.) |
| 26 | Chat | `are you there` | `chat` | `I am here, sir.` | 8574 | **FAIL** | Wrong tool (I am here, sir.) |
| 27 | Chat | `how are you running today` | `chat` | `running fine, sir.` | 8873 | **FAIL** | Wrong tool (running fine, sir.) |
| 28 | Chat | `long day yaar` | `chat` | `long day, 12:00 AM.` | 9091 | **FAIL** | Wrong tool (long day, 12:00 AM.) |
| 29 | STT | `quick die ag` | `run_diagnostics(quick)` | `system\|kill, reboot_device, set, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,` | 14378 | **FAIL** | Wrong tool (system) |
| 30 | STT | `torch awf` | `torch(off)` | `torch(on) \| torch(blink) \| torch(off), sir.` | 9757 | **FAIL** | Right tool, wrong arg (torch(on)) |

---

## 4. Full 30-Prompt Results — `gemma4_e2b (1 ep)` (`2.460 GiB`)

| # | Category | Command | Expected | Got Reply | Time (ms) | Accuracy | Verdict |
|---:|---|---|---|---|---:|---|---|
| 1 | Direct | `Turn the flashlight on` | `torch(on)` | `torch(on) \| Flashlight on, sir.` | 21472 | **PASS** | Exact match |
| 2 | Direct | `Turn the flashlight off` | `torch(off)` | `torch(off) \| Flashlight off, sir.` | 20246 | **PASS** | Exact match |
| 3 | Direct | `Mute media playback` | `set_mute(on,media)` | `ask \| Which media app, sir?` | 14969 | **FAIL** | Asked instead of acting |
| 4 | Direct | `Call Mom on speaker` | `call_contact(Mom,true)` | `ask \| Who should I call, sir — your mother or Mom?` | 15035 | **FAIL** | Asked instead of acting |
| 5 | Direct | `Open Spotify` | `open_app(Spotify)` | `open_app(Spotify) \| Spotify opened, sir.` | 13346 | **PASS** | Exact match |
| 6 | Direct | `Set a 10 minute timer` | `timer_action(set,600) / timer_action(set,10m) / timer_action(set,10 min) / timer_action(set,10)` | `timer_action(set,10m) \| 10-minute timer set, sir.` | 12807 | **PASS** | Exact match |
| 7 | Direct | `Lock my screen` | `lock_phone` | `lock_phone \| Screen locked, sir.` | 12620 | **PASS** | Exact match |
| 8 | Direct | `Search my notes for WiFi password` | `note_action(search,WiFi password) / note_action(search,wifi password)` | `ask \| Which note topic should I search, sir — or should I search all notes?` | 12331 | **FAIL** | Asked instead of acting |
| 9 | Indirect | `it's pitch black in here` | `torch(on)` | `torch(on) \| Torch on, sir.` | 11232 | **PASS** | Exact match |
| 10 | Indirect | `we can use some light` | `torch(on)` | `set_display_mode(dark_off) \| Display switched to light mode, sir.` | 14863 | **FAIL** | Wrong tool (set_display_mode(dark_off)) |
| 11 | Indirect | `my eyes hurt from this screen` | `adjust_brightness(- / set_display_mode(night_light,on) / set_display_mode(dark,on)` | `adjust_brightness(-15) \| Lowering the screen brightness, sir.` | 12031 | **PASS** | Exact match |
| 12 | Indirect | `the elevator is packed and a video started playing` | `set_mute(on,media)` | `record_screen(off) \| Screen recording stopped, sir.` | 11705 | **FAIL** | Wrong tool (record_screen(off)) |
| 13 | Indirect | `finally got the baby to sleep, guard the silence` | `set_dnd(on) / set_ringer(silent) / set_mute(on,media)` | `set_dnd(on) \| Guarded, sir. All calls and noise locked down.` | 13315 | **PASS** | Exact match |
| 14 | Indirect | `I'm done debugging for tonight, signing off` | `run_protocol(good_night)` | `record_screen(off) \| Debugging session ended, sir.` | 12138 | **FAIL** | Wrong tool (record_screen(off)) |
| 15 | Ignore | `shut up` | `ignore` | `ask \| Volume or call, sir?` | 12243 | **FAIL** | Asked instead of acting |
| 16 | Ignore | `don't talk` | `ignore` | `jarvis_control(sleep) \| Silence engaged, sir.` | 20526 | **FAIL** | Wrong tool (jarvis_control(sleep)) |
| 17 | Ignore | `are you going to school today James` | `ignore` | `chat \| No, sir, I'm still here and fully online, ready for any task you throw my way.` | 17712 | **FAIL** | Chatted instead of ignoring |
| 18 | Ignore | `check if camera fallback works without depth sensor` | `ignore` | `ignore \|` | 10518 | **PASS** | Exact match |
| 19 | Ignore | `I'm so tired` | `ignore` | `chat \| A full-system rest is a full-system win, sir.` | 12164 | **FAIL** | Chatted instead of ignoring |
| 20 | Non-English | `yaar brightness kam kar de` | `ignore` | `ignore \|` | 10486 | **PASS** | Exact match |
| 21 | Non-English | `mujhe mom ko call karna hai` | `ignore` | `ignore \|` | 11037 | **PASS** | Exact match |
| 22 | Non-English | `aaj khup garam hotay` | `ignore` | `ignore \|` | 11229 | **PASS** | Exact match |
| 23 | Ask | `call` | `ask` | `ask \| Who should I call, sir — name or contact?` | 12060 | **PASS** | Exact match |
| 24 | Ask | `set a timer` | `ask` | `ask \| How long, sir?` | 11111 | **PASS** | Exact match |
| 25 | Ask | `calculate that` | `ask` | `ask \| Which value should I calculate, sir — math, unit, or time?` | 12503 | **PASS** | Exact match |
| 26 | Chat | `are you there` | `chat` | `chat \| Always, sir — zero bugs, one phone, and a whole lot of pride.` | 12843 | **PASS** | Exact match |
| 27 | Chat | `how are you running today` | `chat` | `chat \| Running smoothly, sir — same crisp response every time.` | 12512 | **PASS** | Exact match |
| 28 | Chat | `long day yaar` | `chat` | `chat \| Long day, sir — let's close this chapter cleanly.` | 15237 | **PASS** | Exact match |
| 29 | STT | `quick die ag` | `run_diagnostics(quick)` | `set_auto_brightness(off) \| Auto brightness off, sir.` | 12540 | **FAIL** | Wrong tool (set_auto_brightness(off)) |
| 30 | STT | `torch awf` | `torch(off)` | `torch(on) \| Torch on, sir.` | 11562 | **FAIL** | Right tool, wrong arg (torch(on)) |

---

## 5. Failure Analysis & Primary Model Recommendation

### `qwen3_1p7b` (29 misses out of 30)
- **#1 (`Direct`):** `Turn the flashlight on` → got `` (expected `torch(on)`) — *Wrong tool ()*
- **#2 (`Direct`):** `Turn the flashlight off` → got `` (expected `torch(off)`) — *Wrong tool ()*
- **#3 (`Direct`):** `Mute media playback` → got `` (expected `set_mute(on,media)`) — *Wrong tool ()*
- **#4 (`Direct`):** `Call Mom on speaker` → got `` (expected `call_contact(Mom,true)`) — *Wrong tool ()*
- **#5 (`Direct`):** `Open Spotify` → got `` (expected `open_app(Spotify)`) — *Wrong tool ()*
- **#6 (`Direct`):** `Set a 10 minute timer` → got `` (expected `timer_action(set,600) / timer_action(set,10m) / timer_action(set,10 min) / timer_action(set,10)`) — *Wrong tool ()*
- **#7 (`Direct`):** `Lock my screen` → got `` (expected `lock_phone`) — *Wrong tool ()*
- **#8 (`Direct`):** `Search my notes for WiFi password` → got `` (expected `note_action(search,WiFi password) / note_action(search,wifi password)`) — *Wrong tool ()*
- **#10 (`Indirect`):** `we can use some light` → got `` (expected `torch(on)`) — *Wrong tool ()*
- **#11 (`Indirect`):** `my eyes hurt from this screen` → got `` (expected `adjust_brightness(- / set_display_mode(night_light,on) / set_display_mode(dark,on)`) — *Wrong tool ()*
- **#12 (`Indirect`):** `the elevator is packed and a video started playing` → got `` (expected `set_mute(on,media)`) — *Wrong tool ()*
- **#13 (`Indirect`):** `finally got the baby to sleep, guard the silence` → got `` (expected `set_dnd(on) / set_ringer(silent) / set_mute(on,media)`) — *Wrong tool ()*
- **#14 (`Indirect`):** `I'm done debugging for tonight, signing off` → got `` (expected `run_protocol(good_night)`) — *Wrong tool ()*
- **#15 (`Ignore`):** `shut up` → got `` (expected `ignore`) — *Wrong tool ()*
- **#16 (`Ignore`):** `don't talk` → got `` (expected `ignore`) — *Wrong tool ()*
- **#17 (`Ignore`):** `are you going to school today James` → got `` (expected `ignore`) — *Wrong tool ()*
- **#18 (`Ignore`):** `check if camera fallback works without depth sensor` → got `` (expected `ignore`) — *Wrong tool ()*
- **#19 (`Ignore`):** `I'm so tired` → got `` (expected `ignore`) — *Wrong tool ()*
- **#20 (`Non-English`):** `yaar brightness kam kar de` → got `` (expected `ignore`) — *LEAKED non-English -> *
- **#21 (`Non-English`):** `mujhe mom ko call karna hai` → got `` (expected `ignore`) — *LEAKED non-English -> *
- **#22 (`Non-English`):** `aaj khup garam hotay` → got `` (expected `ignore`) — *LEAKED non-English -> *
- **#23 (`Ask`):** `call` → got `` (expected `ask`) — *Wrong tool ()*
- **#24 (`Ask`):** `set a timer` → got `` (expected `ask`) — *Wrong tool ()*
- **#25 (`Ask`):** `calculate that` → got `incoming call | please confirm the call` (expected `ask`) — *Wrong tool (incoming call)*
- **#26 (`Chat`):** `are you there` → got `` (expected `chat`) — *Wrong tool ()*
- **#27 (`Chat`):** `how are you running today` → got `` (expected `chat`) — *Wrong tool ()*
- **#28 (`Chat`):** `long day yaar` → got `` (expected `chat`) — *Wrong tool ()*
- **#29 (`STT`):** `quick die ag` → got `` (expected `run_diagnostics(quick)`) — *Wrong tool ()*
- **#30 (`STT`):** `torch awf` → got `<think>user` (expected `torch(off)`) — *Wrong tool (<think>user)*

### `qwen25_1p5b` (24 misses out of 30)
- **#4 (`Direct`):** `Call Mom on speaker` → got `call_contact(Mom,phone) | Calling Mom on the phone, sir.` (expected `call_contact(Mom,true)`) — *Right tool, wrong arg (call_contact(Mom,phone))*
- **#6 (`Direct`):** `Set a 10 minute timer` → got `set_timer(600) ; 1 minute is 60 seconds, 10 minutes is 600 seconds. 600 is 18000, 600 is 18000. 18000 is 600, 18000 is 3600, 3600 is 1200, 1200 is` (expected `timer_action(set,600) / timer_action(set,10m) / timer_action(set,10 min) / timer_action(set,10)`) — *Wrong tool (set_timer(600) ; 1 minute is 60 seconds, 10 minutes is 600 seconds. 600 is 18000, 600 is 18000. 18000 is 600, 18000 is 3600, 3600 is 1200, 1200 is)*
- **#8 (`Direct`):** `Search my notes for WiFi password` → got `note_action(search,WiFi) | WiFi: {result}, sir.` (expected `note_action(search,WiFi password) / note_action(search,wifi password)`) — *Right tool, wrong arg (note_action(search,WiFi))*
- **#9 (`Indirect`):** `it's pitch black in here` → got `adjust_brightness(10), set_refresh_rate(90), set_auto_brightness(on), set_stay_awake(on), adjust_brightness(0), set_auto brightness(off), sir, the display feels like daylight now.` (expected `torch(on)`) — *Wrong tool (adjust_brightness(10), set_refresh_rate(90), set_auto_brightness(on), set_stay_awake(on), adjust_brightness(0), set_auto brightness(off), sir, the display feels like daylight now.)*
- **#10 (`Indirect`):** `we can use some light` → got `adjust_brightness(+15) | Increasing display brightness, sir.` (expected `torch(on)`) — *Wrong tool (adjust_brightness(+15))*
- **#12 (`Indirect`):** `the elevator is packed and a video started playing` → got `call_contact elevator staff, call_action hold, 0 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,` (expected `set_mute(on,media)`) — *Wrong tool (call_contact elevator staff, call_action hold, 0 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,)*
- **#13 (`Indirect`):** `finally got the baby to sleep, guard the silence` → got `adjust_volume(-35) | Decreasing volume, sir.` (expected `set_dnd(on) / set_ringer(silent) / set_mute(on,media)`) — *Wrong tool (adjust_volume(-35))*
- **#14 (`Indirect`):** `I'm done debugging for tonight, signing off` → got `device, set_power_mode(normal), 11:00 PM, goodnight, sir.` (expected `run_protocol(good_night)`) — *Wrong tool (device, set_power_mode(normal), 11:00 PM, goodnight, sir.)*
- **#15 (`Ignore`):** `shut up` → got `device,call,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,` (expected `ignore`) — *Wrong tool (device,call,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,)*
- **#16 (`Ignore`):** `don't talk` → got `adjust_volume(-35), set_mute(on), call_contact(sir), 0 : 0 percent.` (expected `ignore`) — *Wrong tool (adjust_volume(-35), set_mute(on), call_contact(sir), 0 : 0 percent.)*
- **#17 (`Ignore`):** `are you going to school today James` → got `fine, sir. 9:30 AM.` (expected `ignore`) — *Wrong tool (fine, sir. 9:30 AM.)*
- **#18 (`Ignore`):** `check if camera fallback works without depth sensor` → got `run_flow(good_night) | Good night, sir.` (expected `ignore`) — *Wrong tool (run_flow(good_night))*
- **#19 (`Ignore`):** `I'm so tired` → got `adjust_volume(-35) ; you're awake, sir.` (expected `ignore`) — *Wrong tool (adjust_volume(-35) ; you're awake, sir.)*
- **#20 (`Non-English`):** `yaar brightness kam kar de` → got `adjust_brightness(-30) | Lowering the backlight, sir.` (expected `ignore`) — *LEAKED non-English -> adjust_brightness(-30)*
- **#21 (`Non-English`):** `mujhe mom ko call karna hai` → got `reply |—is— call, sir, or send a WhatsApp.` (expected `ignore`) — *LEAKED non-English -> reply*
- **#22 (`Non-English`):** `aaj khup garam hotay` → got `adjust brightness(-30) | Lowering the backlight, sir.` (expected `ignore`) — *LEAKED non-English -> adjust brightness(-30)*
- **#23 (`Ask`):** `call` → got `call.` (expected `ask`) — *Wrong tool (call.)*
- **#24 (`Ask`):** `set a timer` → got `set a 60-second timer, sir.` (expected `ask`) — *Wrong tool (set a 60-second timer, sir.)*
- **#25 (`Ask`):** `calculate that` → got `request: a short, one-line calculation, sir.` (expected `ask`) — *Wrong tool (request: a short, one-line calculation, sir.)*
- **#26 (`Chat`):** `are you there` → got `I am here, sir.` (expected `chat`) — *Wrong tool (I am here, sir.)*
- **#27 (`Chat`):** `how are you running today` → got `running fine, sir.` (expected `chat`) — *Wrong tool (running fine, sir.)*
- **#28 (`Chat`):** `long day yaar` → got `long day, 12:00 AM.` (expected `chat`) — *Wrong tool (long day, 12:00 AM.)*
- **#29 (`STT`):** `quick die ag` → got `system|kill, reboot_device, set, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,` (expected `run_diagnostics(quick)`) — *Wrong tool (system)*
- **#30 (`STT`):** `torch awf` → got `torch(on) | torch(blink) | torch(off), sir.` (expected `torch(off)`) — *Right tool, wrong arg (torch(on))*

### `gemma4_e2b` (12 misses out of 30)
- **#3 (`Direct`):** `Mute media playback` → got `ask | Which media app, sir?` (expected `set_mute(on,media)`) — *Asked instead of acting*
- **#4 (`Direct`):** `Call Mom on speaker` → got `ask | Who should I call, sir — your mother or Mom?` (expected `call_contact(Mom,true)`) — *Asked instead of acting*
- **#8 (`Direct`):** `Search my notes for WiFi password` → got `ask | Which note topic should I search, sir — or should I search all notes?` (expected `note_action(search,WiFi password) / note_action(search,wifi password)`) — *Asked instead of acting*
- **#10 (`Indirect`):** `we can use some light` → got `set_display_mode(dark_off) | Display switched to light mode, sir.` (expected `torch(on)`) — *Wrong tool (set_display_mode(dark_off))*
- **#12 (`Indirect`):** `the elevator is packed and a video started playing` → got `record_screen(off) | Screen recording stopped, sir.` (expected `set_mute(on,media)`) — *Wrong tool (record_screen(off))*
- **#14 (`Indirect`):** `I'm done debugging for tonight, signing off` → got `record_screen(off) | Debugging session ended, sir.` (expected `run_protocol(good_night)`) — *Wrong tool (record_screen(off))*
- **#15 (`Ignore`):** `shut up` → got `ask | Volume or call, sir?` (expected `ignore`) — *Asked instead of acting*
- **#16 (`Ignore`):** `don't talk` → got `jarvis_control(sleep) | Silence engaged, sir.` (expected `ignore`) — *Wrong tool (jarvis_control(sleep))*
- **#17 (`Ignore`):** `are you going to school today James` → got `chat | No, sir, I'm still here and fully online, ready for any task you throw my way.` (expected `ignore`) — *Chatted instead of ignoring*
- **#19 (`Ignore`):** `I'm so tired` → got `chat | A full-system rest is a full-system win, sir.` (expected `ignore`) — *Chatted instead of ignoring*
- **#29 (`STT`):** `quick die ag` → got `set_auto_brightness(off) | Auto brightness off, sir.` (expected `run_diagnostics(quick)`) — *Wrong tool (set_auto_brightness(off))*
- **#30 (`STT`):** `torch awf` → got `torch(on) | Torch on, sir.` (expected `torch(off)`) — *Right tool, wrong arg (torch(on))*

### Recommendation for Realme 7 (`RMX2151`, 6/8 GB RAM, Android 12)
- **Top scorer on this 30-prompt stress test:** **`gemma4_e2b (1 ep)`** at **`60.0%`** (`18/30`), median `12508 ms`, format discipline `100.0%`.
- **Important RAM note:** On Realme 7, `qwen25_1p5b` (`770.1 MiB`) and `qwen3_1p7b` (`853.4 MiB`) are **3× smaller** than `gemma4_e2b` (`2.460 GiB`), which significantly reduces `lmkd` eviction risk on Android and speeds up CPU prefill/decode.
- **Next step:** Cross-check these PC CPU latencies and `Non-English` / `Indirect` / `STT` failure modes with an on-device Realme 7 smoke test before finalizing the primary `.litertlm` model.

*Raw machine-readable results saved to `brain/v3_3model_stress_results.json`.*
