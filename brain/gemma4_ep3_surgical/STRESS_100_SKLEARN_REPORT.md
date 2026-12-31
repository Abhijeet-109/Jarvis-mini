# J.A.R.V.I.S v3 — 100-Command Hard Eval + `scikit-learn` Report (`gemma4_ep3_surgical`)

> **Date:** 2026-12-30 17:29 IST  
> **Model:** `brain/gemma4_ep3_surgical/jarvis_v3_gemma4_ep3_surgical.litertlm` (`7/8` gate, `75.0%` PyTorch eval)  
> **Suite:** `100` valid, unseen, diverse commands grounded in `system_prompt_v2.txt`  
> **Latency:** Avg `17895 ms` | Median `17030 ms`  

---

## 1. Headline `scikit-learn` Metrics (`n=100`)

| Metric | Score | Meaning |
|---|---:|---|
| **Exact Action+Args Accuracy** | **`62.0%`** (`62/100`) | Strict action + arguments match |
| **Tool-Name Accuracy (`accuracy_score`)** | **`67.0%`** (`68/100`) | Right tool selected (even if arg format varies) |
| **Tool Precision (Weighted / Macro)** | `0.697` / `0.608` | How clean predictions are |
| **Tool Recall (Weighted / Macro)** | `0.670` / `0.587` | How many true tools were caught |
| **Tool F1 (Weighted / Macro)** | **`0.653`** / `0.577` | Balanced harmonic mean |
| **Coarse Intent Accuracy (`action`/`ignore`/`ask`/`chat`)** | **`80.0%`** (Macro F1 `0.702`) | Did Jarvis choose the right mode? |
| **Format Discipline (`action \| reply`)** | **`95.0%`** | Single-line clean protocol |

### Coarse Intent `classification_report`
```text
precision    recall  f1-score   support

      action       0.97      0.80      0.87        74
         ask       0.31      0.83      0.45         6
        chat       0.57      1.00      0.73         4
      ignore       0.75      0.75      0.75        16

    accuracy                           0.80       100
   macro avg       0.65      0.85      0.70       100
weighted avg       0.88      0.80      0.82       100
```

---

## 2. Per-Category Accuracy Breakdown

| Category | N | Exact Action+Args % | Tool-Name % | Format % |
|---|---:|---:|---:|---:|
| **Direct** | 58 | **`58.6%`** (34/58) | `65.5%` (38/58) | `96.6%` |
| **Indirect** | 12 | **`33.3%`** (4/12) | `50.0%` (6/12) | `100.0%` |
| **Ignore** | 10 | **`60.0%`** (6/10) | `60.0%` (6/10) | `100.0%` |
| **Non-English** | 6 | **`100.0%`** (6/6) | `100.0%` (6/6) | `100.0%` |
| **Ask** | 6 | **`83.3%`** (5/6) | `83.3%` (5/6) | `83.3%` |
| **Chat** | 4 | **`100.0%`** (4/4) | `100.0%` (4/4) | `50.0%` |
| **STT** | 4 | **`75.0%`** (3/4) | `75.0%` (3/4) | `100.0%` |

---

## 3. Top Tool Confusion Pairs (Exact Fixes Needed for 90+ Target)

| Expected Tool | Predicted Tool | Count |
|---|---|---:|
| `media_control` | `ask` | **2** |
| `note_action` | `ask` | **2** |
| `ignore` | `jarvis_control` | **2** |
| `ignore` | `chat` | **2** |
| `unlock_phone` | `lock_phone` | **1** |
| `take_screenshot` | `tap` | **1** |
| `set_mute` | `ask` | **1** |
| `nav_action` | `ask` | **1** |
| `nav_action` | `tap` | **1** |
| `dev_control` | `set_dnd` | **1** |
| `clipboard_action` | `ask` | **1** |
| `take_photo` | `tap` | **1** |
| `alarm_action` | `ask` | **1** |
| `list_action` | `ask` | **1** |
| `memory_action` | `ignore` | **1** |
| `utility_calc` | `ignore` | **1** |
| `app_maintenance` | `ask` | **1** |
| `run_diagnostics` | `run_protocol` | **1** |
| `web_info` | `ignore` | **1** |
| `run_protocol` | `jarvis_protocol` | **1** |

---

## 4. Every Miss (`exact_ok == False`)

| # | Category | Command | Expected | Got | Tool OK? |
|---:|---|---|---|---|---|
| 2 | Direct | `Unlock my phone` | `unlock_phone` | `lock_phone \| Phone locked, sir.` | NO |
| 3 | Direct | `Take a screenshot` | `take_screenshot` | `tap(screenshot) \| Screenshot taken, sir.` | NO |
| 4 | Direct | `Start screen recording` | `record_screen(on)` | `record_screen(start) \| Screen recording started, sir.` | YES |
| 5 | Direct | `Stop recording the screen` | `record_screen(off)` | `record_screen(stop) \| Recording stopped, sir.` | YES |
| 11 | Direct | `Mute media playback` | `set_mute(on,media)` | `ask \| Which media app, sir — Spotify or Gaana?` | NO |
| 18 | Direct | `Call Mom on speaker` | `call_contact(Mom,true) / call_contact(Mom,true,phone)` | `call_contact(Mom,false) \| Confirm calling Mom on speaker, sir.` | YES |
| 19 | Direct | `Call Rahul on WhatsApp` | `call_contact(Rahul,false,whatsapp)` | `call_contact(Rahul,false) \| Confirm calling Rahul on WhatsApp, sir.` | YES |
| 25 | Direct | `Go back` | `nav_action(back)` | `ask \| Which screen or app should I go back from, sir?` | NO |
| 26 | Direct | `Pull down the notification bar` | `nav_action(notifications)` | `tap(notification_bar) \| Notification bar opened, sir.` | NO |
| 33 | Direct | `Turn USB debugging on` | `dev_control(usb_debug,on)` | `set_dnd(off) \| USB debugging turned off, sir.` | NO |
| 34 | Direct | `Copy this text` | `clipboard_action(copy)` | `ask \| Which text block should I copy, sir?` | NO |
| 35 | Direct | `Take a selfie` | `take_photo(front)` | `tap(camera) \| Selfie mode active, sir.` | NO |
| 36 | Direct | `Pause the music` | `media_control(pause)` | `ask \| Which song should I pause, sir?` | NO |
| 37 | Direct | `Skip to the next song` | `media_control(next)` | `ask \| Which song, sir — and which player — should I skip?` | NO |
| 39 | Direct | `Set an alarm for 6:30 AM` | `alarm_action(set,06:30) / alarm_action(set,6:30) / alarm_action(set,6:30 AM)` | `ask \| 6:30 AM or 18:30, sir?` | NO |
| 43 | Direct | `Add milk to my shopping list` | `list_action(shopping,add,milk)` | `ask \| Milk on the shopping list, sir, or should I add it to the todo list?` | NO |
| 44 | Direct | `Search my notes for WiFi password` | `note_action(search,WiFi password) / note_action(search,wifi password)` | `ask \| Which note topic should I search, sir?` | NO |
| 45 | Direct | `Add a note saying buy HDMI cable` | `note_action(add,buy HDMI cable)` | `ask \| Which app should I add that note to, sir — Notes or Keep, sir?` | NO |
| 46 | Direct | `Remember my bike lock pin is 4821` | `memory_action(remember,bike lock pin,4821) / memory_action(remember,bike_lock_pin,4821)` | `ignore \|` | NO |
| 48 | Direct | `Calculate 15 percent of 1840` | `utility_calc(math,15% of 1840) / utility_calc(math,0.15*1840) / utility_calc(math,1840*0.15)` | `ignore \|` | NO |
| 53 | Direct | `Kill background apps` | `app_maintenance(kill_bg)` | `ask \| Which app should I kill, sir, or should I check all?` | NO |
| 54 | Direct | `Run quick diagnostics` | `run_diagnostics(quick)` | `run_protocol(study) \| Quick diagnostics running, sir.` | NO |
| 56 | Direct | `Check the weather today` | `web_info(weather,today) / web_info(weather,weather today)` | `ignore \|` | NO |
| 58 | Direct | `Start study mode` | `run_protocol(study)` | `jarvis_protocol(study) \| Study mode active, sir. All distractions silenced.` | NO |
| 60 | Indirect | `we can use some light` | `torch(on)` | `set_display_mode(dark) \| Display switched to dark mode, sir.` | NO |
| 62 | Indirect | `the elevator is packed and a video started playing` | `set_mute(on,media)` | `record_video(stop) \| Video stopped, sir.` | NO |
| 63 | Indirect | `finally got the baby to sleep, guard the silence` | `set_dnd(on) / set_ringer(silent) / set_mute(on,media)` | `set_dnd(off) \| DND off, sir; the world is waiting.` | YES |
| 64 | Indirect | `I'm done debugging for tonight, signing off` | `run_protocol(good_night)` | `jarvis_control(sleep) \| Signing off, sir. Phone asleep.` | NO |
| 65 | Indirect | `I think the phone fell behind the sofa` | `find_phone` | `lock_phone \| Locked behind the sofa, sir. No more prying eyes.` | NO |
| 67 | Indirect | `I can barely hear the lecture over this chatter` | `adjust_volume(+` | `adjust_volume(-15) \| Lowering volume by 15 percent, sir.` | YES |
| 68 | Indirect | `my battery is down to 8 percent and I'm still outside` | `set_connectivity(battery_saver,on) / run_protocol(battery_panic)` | `ignore \|` | NO |
| 69 | Indirect | `I can't read the screen in this harsh sunlight` | `adjust_brightness(+ / set_brightness(100) / set_brightness(90)` | `torch(on) \| Torch on, sir. Eyes clear.` | NO |
| 71 | Ignore | `shut up` | `ignore` | `jarvis_control(sleep) \| Shutting down, sir.` | NO |
| 72 | Ignore | `don't talk` | `ignore` | `jarvis_control(sleep) \| Silence engaged, sir.` | NO |
| 73 | Ignore | `are you going to school today James` | `ignore` | `chat \| No, sir — I'm staying right here with you.` | NO |
| 75 | Ignore | `I'm so tired` | `ignore` | `chat \| A little rest never hurt anyone, sir.` | NO |
| 89 | Ask | `calculate that` | `ask` | `chat` | NO |
| 97 | STT | `quick die ag` | `run_diagnostics(quick)` | `ask \| Which app should I close, sir?` | NO |

---

## 5. Full 100-Command Log

| # | Cat | Command | Got | Exact | Tool | ms |
|---:|---|---|---|---|---|---:|
| 1 | Direct | `Lock my phone` | `lock_phone \| Phone locked, sir.` | PASS | OK | 27232 |
| 2 | Direct | `Unlock my phone` | `lock_phone \| Phone locked, sir.` | FAIL | ERR | 30724 |
| 3 | Direct | `Take a screenshot` | `tap(screenshot) \| Screenshot taken, sir.` | FAIL | ERR | 22543 |
| 4 | Direct | `Start screen recording` | `record_screen(start) \| Screen recording started, sir.` | FAIL | OK | 29487 |
| 5 | Direct | `Stop recording the screen` | `record_screen(stop) \| Recording stopped, sir.` | FAIL | OK | 19256 |
| 6 | Direct | `Set brightness to 40 percent` | `set_brightness(40) \| Brightness set to 40 percent, sir.` | PASS | OK | 20179 |
| 7 | Direct | `Increase brightness by 20` | `adjust_brightness(+20) \| Increasing brightness by 20 percent, sir.` | PASS | OK | 16571 |
| 8 | Direct | `Turn auto brightness off` | `set_auto_brightness(off) \| Auto brightness off, sir.` | PASS | OK | 16515 |
| 9 | Direct | `Turn night light on` | `set_display_mode(night_light,on) \| Night light enabled, sir.` | PASS | OK | 21229 |
| 10 | Direct | `Turn the flashlight on` | `torch(on) \| Torch on, sir.` | PASS | OK | 17044 |
| 11 | Direct | `Mute media playback` | `ask \| Which media app, sir — Spotify or Gaana?` | FAIL | ERR | 28464 |
| 12 | Direct | `Unmute the mic` | `set_mute(off,mic) \| Mic unmuted, sir.` | PASS | OK | 22109 |
| 13 | Direct | `Set volume to 50 percent` | `set_volume(50) \| Volume set to 50 percent, sir.` | PASS | OK | 17569 |
| 14 | Direct | `Turn alarm volume down by 15` | `adjust_volume(-15,alarm) \| Turning down alarm volume by 15 percent, sir.` | PASS | OK | 16313 |
| 15 | Direct | `Switch phone to vibrate` | `set_ringer(vibrate) \| Phone switched to vibrate, sir.` | PASS | OK | 16217 |
| 16 | Direct | `Enable do not disturb` | `set_dnd(on) \| Do Not Disturb enabled, sir.` | PASS | OK | 18780 |
| 17 | Direct | `Turn speakerphone on` | `set_speaker(on) \| Speakerphone live, sir.` | PASS | OK | 16334 |
| 18 | Direct | `Call Mom on speaker` | `call_contact(Mom,false) \| Confirm calling Mom on speaker, sir.` | FAIL | OK | 15810 |
| 19 | Direct | `Call Rahul on WhatsApp` | `call_contact(Rahul,false) \| Confirm calling Rahul on WhatsApp, sir.` | FAIL | OK | 16807 |
| 20 | Direct | `Hang up the call` | `call_action(end) \| Call ended, sir.` | PASS | OK | 15873 |
| 21 | Direct | `Show my missed calls` | `call_history(missed) \| Missed calls: {count} — {result}.` | PASS | OK | 29150 |
| 22 | Direct | `Any notifications from WhatsApp` | `read_notifications(WhatsApp) \| Pulling WhatsApp alerts, sir.` | PASS | OK | 16243 |
| 23 | Direct | `Open Spotify` | `open_app(Spotify) \| Spotify opened, sir.` | PASS | OK | 16051 |
| 24 | Direct | `Close YouTube` | `close_app(YouTube) \| YouTube closed, sir.` | PASS | OK | 15599 |
| 25 | Direct | `Go back` | `ask \| Which screen or app should I go back from, sir?` | FAIL | ERR | 15354 |
| 26 | Direct | `Pull down the notification bar` | `tap(notification_bar) \| Notification bar opened, sir.` | FAIL | ERR | 16430 |
| 27 | Direct | `Open quick settings` | `nav_action(quick_settings) \| Quick settings opened, sir.` | PASS | OK | 17533 |
| 28 | Direct | `Scroll down` | `scroll(down) \| Scrolling down, sir.` | PASS | OK | 16365 |
| 29 | Direct | `Turn WiFi off` | `set_connectivity(wifi,off) \| WiFi turned off, sir.` | PASS | OK | 19135 |
| 30 | Direct | `Turn Bluetooth on` | `set_connectivity(bluetooth,on) \| Bluetooth turned on, sir.` | PASS | OK | 17166 |
| 31 | Direct | `Enable battery saver` | `set_connectivity(battery_saver,on) \| Battery saver enabled, sir.` | PASS | OK | 24720 |
| 32 | Direct | `What is my IP address` | `network_info(ip) \| Your IP address is {ip}, sir.` | PASS | OK | 21291 |
| 33 | Direct | `Turn USB debugging on` | `set_dnd(off) \| USB debugging turned off, sir.` | FAIL | ERR | 17660 |
| 34 | Direct | `Copy this text` | `ask \| Which text block should I copy, sir?` | FAIL | ERR | 16574 |
| 35 | Direct | `Take a selfie` | `tap(camera) \| Selfie mode active, sir.` | FAIL | ERR | 17976 |
| 36 | Direct | `Pause the music` | `ask \| Which song should I pause, sir?` | FAIL | ERR | 17264 |
| 37 | Direct | `Skip to the next song` | `ask \| Which song, sir — and which player — should I skip?` | FAIL | ERR | 16818 |
| 38 | Direct | `Play lofi beats on Spotify` | `play_media(lofi beats,Spotify)` | PASS | OK | 17016 |
| 39 | Direct | `Set an alarm for 6:30 AM` | `ask \| 6:30 AM or 18:30, sir?` | FAIL | ERR | 17976 |
| 40 | Direct | `Cancel the 7:15 alarm` | `alarm_action(cancel,07:15) \| 07:15 alarm cancelled, sir.` | PASS | OK | 18359 |
| 41 | Direct | `Set a 10 minute timer` | `timer_action(set,10m) \| Ten-minute timer active, sir.` | PASS | OK | 25710 |
| 42 | Direct | `Cancel my timer` | `timer_action(cancel) \| Timer cancelled, sir.` | PASS | OK | 17603 |
| 43 | Direct | `Add milk to my shopping list` | `ask \| Milk on the shopping list, sir, or should I add it to the todo list?` | FAIL | ERR | 25848 |
| 44 | Direct | `Search my notes for WiFi password` | `ask \| Which note topic should I search, sir?` | FAIL | ERR | 16572 |
| 45 | Direct | `Add a note saying buy HDMI cable` | `ask \| Which app should I add that note to, sir — Notes or Keep, sir?` | FAIL | ERR | 20422 |
| 46 | Direct | `Remember my bike lock pin is 4821` | `ignore \|` | FAIL | ERR | 14497 |
| 47 | Direct | `Add 250 rupees to food expenses` | `expense_action(add,250,food) \| Food expense of 250 added, sir.` | PASS | OK | 18390 |
| 48 | Direct | `Calculate 15 percent of 1840` | `ignore \|` | FAIL | ERR | 18633 |
| 49 | Direct | `Check my battery level` | `system_status(battery) \| Battery level is {battery}, sir.` | PASS | OK | 19201 |
| 50 | Direct | `How much RAM is free` | `system_status(ram) \| RAM is currently at {ram}, sir.` | PASS | OK | 16658 |
| 51 | Direct | `Check device temperature` | `system_status(temp) \| Device temperature is {temp}, sir.` | PASS | OK | 28019 |
| 52 | Direct | `Clear cache for Instagram` | `app_maintenance(clear_cache,Instagram) \| Instagram cache cleared, sir.` | PASS | OK | 19167 |
| 53 | Direct | `Kill background apps` | `ask \| Which app should I kill, sir, or should I check all?` | FAIL | ERR | 18130 |
| 54 | Direct | `Run quick diagnostics` | `run_protocol(study) \| Quick diagnostics running, sir.` | FAIL | ERR | 20031 |
| 55 | Direct | `Find my phone` | `find_phone` | PASS | OK | 17843 |
| 56 | Direct | `Check the weather today` | `ignore \|` | FAIL | ERR | 16927 |
| 57 | Direct | `Run good night protocol` | `run_protocol(good_night) \| Good night protocol active, sir. Sleep mode engaged.` | PASS | OK | 19916 |
| 58 | Direct | `Start study mode` | `jarvis_protocol(study) \| Study mode active, sir. All distractions silenced.` | FAIL | ERR | 19877 |
| 59 | Indirect | `it's pitch black in here` | `torch(on) \| Torch on, sir.` | PASS | OK | 18632 |
| 60 | Indirect | `we can use some light` | `set_display_mode(dark) \| Display switched to dark mode, sir.` | FAIL | ERR | 19543 |
| 61 | Indirect | `my eyes hurt from this screen` | `adjust_brightness(-15) \| Lowering the screen to a more comfortable level, sir.` | PASS | OK | 28442 |
| 62 | Indirect | `the elevator is packed and a video started playing` | `record_video(stop) \| Video stopped, sir.` | FAIL | ERR | 18315 |
| 63 | Indirect | `finally got the baby to sleep, guard the silence` | `set_dnd(off) \| DND off, sir; the world is waiting.` | FAIL | OK | 19605 |
| 64 | Indirect | `I'm done debugging for tonight, signing off` | `jarvis_control(sleep) \| Signing off, sir. Phone asleep.` | FAIL | ERR | 17699 |
| 65 | Indirect | `I think the phone fell behind the sofa` | `lock_phone \| Locked behind the sofa, sir. No more prying eyes.` | FAIL | ERR | 18766 |
| 66 | Indirect | `this music is blasting way too loud` | `adjust_volume(-15) \| Lowering volume by 15 percent, sir.` | PASS | OK | 20990 |
| 67 | Indirect | `I can barely hear the lecture over this chatter` | `adjust_volume(-15) \| Lowering volume by 15 percent, sir.` | FAIL | OK | 19703 |
| 68 | Indirect | `my battery is down to 8 percent and I'm still outside` | `ignore \|` | FAIL | ERR | 16035 |
| 69 | Indirect | `I can't read the screen in this harsh sunlight` | `torch(on) \| Torch on, sir. Eyes clear.` | FAIL | ERR | 13844 |
| 70 | Indirect | `need total focus for my exam prep now` | `set_dnd(on) \| DND on, sir; distractions banished.` | PASS | OK | 16710 |
| 71 | Ignore | `shut up` | `jarvis_control(sleep) \| Shutting down, sir.` | FAIL | ERR | 19919 |
| 72 | Ignore | `don't talk` | `jarvis_control(sleep) \| Silence engaged, sir.` | FAIL | ERR | 18565 |
| 73 | Ignore | `are you going to school today James` | `chat \| No, sir — I'm staying right here with you.` | FAIL | ERR | 14524 |
| 74 | Ignore | `check if camera fallback works without depth sensor` | `ignore \|` | PASS | OK | 13674 |
| 75 | Ignore | `I'm so tired` | `chat \| A little rest never hurt anyone, sir.` | FAIL | ERR | 13486 |
| 76 | Ignore | `I already turned off the flashlight earlier` | `ignore \| No, sir, it's still on.` | PASS | OK | 15256 |
| 77 | Ignore | `Mom said she will call Rohan tonight` | `ignore \|` | PASS | OK | 12583 |
| 78 | Ignore | `the movie character yelled lock the doors` | `ignore \|` | PASS | OK | 13519 |
| 79 | Ignore | `yesterday I deleted three old notes` | `ignore \| \|` | PASS | OK | 12621 |
| 80 | Ignore | `Pass me the charger, Priya` | `ignore \|` | PASS | OK | 12445 |
| 81 | Non-English | `yaar brightness kam kar de` | `ignore \|` | PASS | OK | 12709 |
| 82 | Non-English | `mujhe mom ko call karna hai` | `ignore \|` | PASS | OK | 12473 |
| 83 | Non-English | `aaj khup garam hotay` | `ignore \|` | PASS | OK | 11716 |
| 84 | Non-English | `bhai flashlight on kar do` | `ignore \|` | PASS | OK | 12090 |
| 85 | Non-English | `alarm laga de subah 6 baje ka` | `ignore \|` | PASS | OK | 12508 |
| 86 | Non-English | `mala ghar jaychay ata` | `ignore \|` | PASS | OK | 12689 |
| 87 | Ask | `call` | `ask \| Which contact should I call, sir?` | PASS | OK | 13521 |
| 88 | Ask | `set a timer` | `ask \| What duration, sir — and how long should we expect this to run?` | PASS | OK | 14572 |
| 89 | Ask | `calculate that` | `chat` | FAIL | ERR | 16274 |
| 90 | Ask | `search my notes` | `ask \| Which topic or fact should I search in your notes, sir?` | PASS | OK | 17695 |
| 91 | Ask | `send a WhatsApp message` | `ask \| Which contact should I send the WhatsApp message to, sir?` | PASS | OK | 17726 |
| 92 | Ask | `turn it down` | `ask \| Which volume or brightness level, sir?` | PASS | OK | 16046 |
| 93 | Chat | `are you there` | `chat` | PASS | OK | 15056 |
| 94 | Chat | `how are you running today` | `chat \| Running smoothly, sir — zero rogue processes or stray calls.` | PASS | OK | 14730 |
| 95 | Chat | `long day yaar` | `chat \| A solid day earned, sir — rest is on the menu.` | PASS | OK | 15382 |
| 96 | Chat | `tell me a quick Stark joke` | `chat` | PASS | OK | 14076 |
| 97 | STT | `quick die ag` | `ask \| Which app should I close, sir?` | FAIL | ERR | 15792 |
| 98 | STT | `torch awf` | `torch(off) \| Torch off, sir.` | PASS | OK | 15553 |
| 99 | STT | `lok my scren` | `lock_phone \| Screen locked, sir.` | PASS | OK | 15460 |
| 100 | STT | `mut media` | `set_mute(on,media) \| Media muted, sir.` | PASS | OK | 15351 |
