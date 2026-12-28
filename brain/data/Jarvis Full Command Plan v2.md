# Jarvis Full Command Plan — v2

Abhijeet Lahade · 28 December 2026

Columns in every table: **Command** (how you’d actually say it) · **Tool/function** · **Level** · **Tech** (how it’s built) · **Notes**.

Levels: **A** normal app permission/intent · **B** Accessibility Service · **C** Shizuku (shell rights, no root) · **R** root/custom ROM.

## Root, explained simply

Your phone’s chip (MediaTek Helio G95) has a tiny built-in guard called the **bootloader**. Its job is to refuse to start any Android system that isn’t signed by Realme. “Unlocking the bootloader” means switching that guard off, so it’ll boot anything, including a system you built yourself.

Realme used to give an app for this (“Deep Testing”). For your chip family, Realme has now switched that server off, so the app no longer works.

The workaround is a tool called **mtkclient**. Every MediaTek chip has a very low-level “repair mode” called **BROM**, meant for factory repair, reachable by holding both volume buttons while plugging in the cable. mtkclient talks to the chip directly in that mode, before Android or Realme’s lock even loads, and flips the unlock flag by force. This is a known, actively used method for your exact chip, not a theory.

Once unlocked, two more words matter:

- **Root (Magisk):** Android itself still runs as usual, but one app (“su”) can grant other apps full system rights when you approve it. This is what lets Jarvis flip settings Android normally hides from apps.
- **Custom ROM (LineageOS, Evolution X):** you replace Android itself with a different build of it. [Both exist for your exact chip family, on Android 14–16](https://xdaforums.com/t/rom-16-0-salaa-official-evolution-x-04-18-26.4760562/), far newer than your Android 12.

**Order matters:** unlock the bootloader first, root the phone you already have, use Jarvis for weeks, and only then try a custom ROM as its own project. A custom ROM replaces more at once and is more likely to need redone work on Jarvis’s hooks.

**The honest risk:** a wrong step at the BROM stage can brick the phone (it won’t turn on at all). Given the phone’s condition, that is an acceptable loss, not a reckless one. It does **not** risk your photos or messages beyond what any reset already would, since that’s step one anyway.

## Root unlocks three real things for Jarvis

| What root adds | Example |
| --- | --- |
| Direct file access anywhere | Reading another app’s private files for “what does this app know about me” |
| System settings apps can’t touch even via Shizuku | Changing the DNS, CPU performance mode, boot animation |
| Running as a true background service that never gets killed | Jarvis survives being swiped away or Android’s battery saver |

It does **not** make taps faster or more accurate than Accessibility already does — that part of your brief was a misconception, and I’m not fixing the plan around a claim I don’t believe. The speed problem is the AI model being slow, not the touch method.

## Power, lock and screen

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Lock it” / “Off the phone” | lock\_phone | B | performGlobalAction(LOCK\_SCREEN) |  |
| “Unlock it” / “Let me in” | unlock\_phone | B | Wake + swipe + stored PIN entry | PIN stored encrypted on device only |
| “Snap something quick, I need proof” | emergency\_photo | B | Fixed gesture: wake → camera shortcut → shutter | Works from lock screen only for this one phrase |
| “Show me the power menu” | power\_menu | B | performGlobalAction(POWER\_DIALOG) |  |
| “Screenshot that” | take\_screenshot | B | AccessibilityService.takeScreenshot() | Needs Android 11+ (you have 12) |
| “Reboot” / “Restart yourself” | reboot | R | reboot shell command | Root only; always confirmed |
| “Brightness up/down/to 40” | adjust\_brightness / set\_brightness | A | Settings.System write |  |
| “Auto brightness on” | set\_auto\_brightness | A | Settings.System write |  |
| “Keep the screen on longer” | set\_screen\_timeout | A | Settings.System write |  |
| “Rotate it” / “Lock rotation” | set\_rotation | A | Settings.System write |  |
| “Dark mode on/off” | set\_dark\_mode | A | UiModeManager |  |
| “Record the screen” | record\_screen | B | MediaProjection, triggered without the confirm dialog |  |
| “Night light on” | set\_night\_light | C | Shizuku settings put secure |  |

## Touch, so you never need the screen

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Tap send” / “Tap the third one” | tap(label\_or\_number) | B | dispatchGesture at node bounds |  |
| “Hold that” | long\_press | B | dispatchGesture, longer duration |  |
| “Scroll down/up” | scroll | B | dispatchGesture swipe |  |
| “Zoom in” | zoom | B | dispatchGesture pinch |  |
| “Show me the numbers” | show\_numbers | B | Overlay labelling every tappable node | Your own idea, kept |
| “Read me the screen” | read\_screen | B | AccessibilityNodeInfo text walk |  |
| “Go back” / “Home” / “Recent apps” | go\_back / go\_home / open\_recents | B | performGlobalAction |  |
| “Close this” | close\_app | B | performGlobalAction(RECENTS) + swipe |  |
| “Type: running late” | type\_text | B | ACTION\_SET\_TEXT on focused node |  |
| “Select all, copy that, paste it here” | select\_all / copy / paste | B | AccessibilityNodeInfo.ACTION\_\* | Works in any app, not just ours |
| “Undo / redo that” | undo / redo | B | Ctrl+Z equivalent gesture, app-dependent | Not every app supports this |
| “Open notifications” / “Quick settings” | open\_notifications / open\_quick\_settings | B | performGlobalAction |  |

### App manuals: how Jarvis learns WhatsApp, Instagram etc.

For each app, we write a short “manual” file: the screen layout, where the send button sits, what a reply thread looks like. Jarvis reads the manual plus the live screen content together, so “send that to Rohan on WhatsApp” becomes a sequence of taps grounded in the real layout. This is brittle against app updates, so each manual needs re-checking occasionally, not retraining the model.

## Sound and light

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Torch on/off” | torch\_on / torch\_off | A | CameraManager.setTorchMode |  |
| “Volume up/down/to 30” | adjust\_volume / set\_volume | A | AudioManager, per stream (media, call, ring, alarm) |  |
| “Mute” / “Unmute” | mute\_volume / unmute\_volume | A | AudioManager |  |
| “Ring / vibrate / silent” | set\_ringer | A | AudioManager.setRingerMode |  |
| “Do not disturb on/off” | set\_dnd | A | NotificationManager (needs policy access grant) |  |
| “Put it on speaker” | set\_speaker | A | AudioManager.setSpeakerphoneOn |  |
| “Mute the mic” | mute\_mic | A | During an active call only |  |

## Connectivity, from your notification drawer

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Wifi on/off” | set\_wifi | C | cmd wifi set-wifi-enabled, via Shizuku | Apps can’t do this themselves since Android 10 |
| “Mobile data on/off” | set\_data | C | svc data enable/disable |  |
| “Airplane mode on/off” | set\_airplane | C | cmd connectivity airplane-mode |  |
| “Hotspot on/off” | set\_hotspot | C | WifiManager.startTetheredHotspot (newer API, no Shizuku needed) |  |
| “Bluetooth on/off” | set\_bluetooth | C | svc bluetooth |  |
| “NFC on/off” | set\_nfc | C | svc nfc | Your phone has no NFC; kept for your next device |
| “Location on/off” | set\_location | C | cmd location set-location-enabled |  |
| “Battery saver on/off” | set\_battery\_saver | C | settings put global low\_power |  |
| “Connect wifi to \[saved wifi name\]” | connect\_wifi | C | cmd wifi connect-network |  |
| Control developer options settings | wireless debug on off, other all possible settings in developer option |  |  | for eg can turn on wireless debug and spell out the port no to connect |
|  |  |  |  |  |

## Calls and messages

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Call Rohan” / “Call him on speaker” | call\_contact | A | Intent.ACTION\_CALL |  |
| “Call Rohan on WhatsApp” | call\_contact(whatsapp) | A + B | WhatsApp intent, or tap if no direct intent exists |  |
| “Redial” | redial | A | Last outgoing number |  |
| “Pick it up” / “Decline” / “Hang up” | answer\_call / reject\_call / end\_call | A | TelecomManager |  |
| “Text Rohan: on my way” | send\_sms | A | SmsManager |  |
| “Read my messages” | read\_sms | A | Content provider, your own messages only |  |
| “WhatsApp Rohan: running late” | send\_whatsapp | A + B | Intent to WhatsApp, typed and sent via Accessibility |  |
| “DM \[name\] on Instagram” | send\_instagram | B | Full screen-based flow; no public send intent exists | More fragile than WhatsApp |
| “Email \[person\] about X” | send\_email | A | Intent.ACTION\_SEND |  |
| “Read my notifications” | read\_notifications | A | NotificationListenerService |  |
| “Reply to that” | reply\_notification | A | Direct-reply action on the notification |  |
| “Clear notifications” | clear\_notifications | A | performGlobalAction(NOTIFICATIONS) or listener dismiss |  |

## Camera and media

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Take a photo” / “Selfie” | take\_photo(front/back) | A | CameraX capture |  |
| “Take it in black and white / portrait / zoomed in” | take\_photo(mode) | A + B | CameraX filter, or tapping the stock camera’s own mode | Depends on your camera app’s features |
| “Record a video” / “Stop recording” | record\_video | A | CameraX |  |
| “Show me the last photo” | show\_last\_photo | A | MediaStore query |  |
| “Share that” / “Share it to WhatsApp” | share\_last\_photo(target) | A + B | Intent.ACTION\_SEND with target app |  |
| “Play \[song\]” | play\_media(query) | A | MediaBrowser / Joytify intent if it exposes one |  |
| “Pause / next / skip back” | pause / next / previous | A | MediaSession controls |  |
| “Search \[song\] on \[app\]” | search\_in\_app | A + B | App search intent, or typed search if none exists |  |

## Time, notes and memory

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Wake me at 6:30” | set\_alarm | A | AlarmClock intent |  |
| “Cancel the alarm” | cancel\_alarm | A | AlarmManager |  |
| “5 minute timer” | set\_timer | A | AlarmClock.ACTION\_SET\_TIMER |  |
| “Remind me to call mum at 5” | set\_reminder | A | Calendar or alarm-based reminder |  |
| “Add an event: viva tomorrow 10am” | add\_event | A | CalendarContract insert |  |
| “What’s on my calendar” | read\_agenda | A | CalendarContract query |  |
| “Note this: buy milk” | add\_note | A | Our own on-device note store |  |
| “Read my notes” / “Find the note about X” | read\_notes / search\_notes | A | Local store, simple text search |  |
| “Remember: Mum’s birthday is in March” | remember(fact) | A | Local key-value memory |  |
| “What do you know about X” | recall(topic) | A | Local memory lookup |  |
| “Forget that” | forget(topic) | A | Deletes the stored fact |  |
| “What’s 18% of 2400” | calculate | A | Local expression evaluator |  |
| “What time / date is it” | current\_time / current\_date | A | System clock |  |
| “ Whos birthday coming this week/month “ |  |  | A a birthday sheet with Stored names and DOB | to message them on Whatsapp for wishes by automatic jarvis send message |

## Travel

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Navigate home, by bike” | navigate(place, mode) | A | Google Maps navigation intent with travel mode |  |
| “Switch to public transport” | change\_mode | A + B | Maps intent if supported, else a tap sequence |  |
| “Stop navigating” | stop\_navigation | B | Tap exit, Maps has no public intent for this |  |
| “How long till I’m there” | eta | B | Read it off the live Maps screen |  |
| “Share my location with Rohan” | share\_location(contact) | A | Maps/WhatsApp live location intent, needs his consent on the other end |  |
| “Where’s my phone” | find\_phone | A | Google Find My Device intent |  |
| “Where am I” | where\_am\_i | A | FusedLocationProvider, reverse geocode |  |

I’ve left out tracking your parents’ or your bike’s location by default: that needs their own explicit yes, not just a shared Google login, so it isn’t something to wire up quietly. If they agree, it’s a small add-on later, not a blocker now.

## System health

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Battery status” / “Battery health” | battery\_status / battery\_health | A | BatteryManager | Android gives a coarse health state, not true remaining capacity |
| “How hot are you running” | temperature | A | BatteryManager thermal |  |
| “Clock speed” / “CPU load” | cpu\_status | R | /proc/cpuinfo, /sys/class/thermal | Needs root to read cleanly |
| “Storage status” / “RAM status” | storage\_status / ram\_status | A | StorageManager / ActivityManager |  |
| “What’s using my data” | network\_status | A | NetworkStatsManager |  |
| “What’s eating my battery/storage” | app\_usage | A | UsageStatsManager |  |
| “Clear this app’s cache” | clear\_cache | A or C | pm trim-caches via Shizuku for full control |  |
| “Uninstall X” | uninstall\_app | A | Intent.ACTION\_DELETE, always confirmed |  |
| “Stop X” | stop\_app | C | am force-stop via Shizuku |  |
| “Check yourself out” | self\_diagnosis | A | Model loaded? Mic ok? Permissions ok? Shizuku alive? |  |
| “Full system report” | full\_report | A + C | Combines all of the above | Can be spoken aloud, not just shown |
| “How much longer will the battery last” | battery\_estimate | A | Trend from recent battery\_status log | Rough, not exact |
| “Read me the app logs” | app\_log\_read | R | logcat filtered to one app | Root only; mainly for your own debugging |

## Online and automation

| Command | Tool/function | Level | Tech | Notes |
| --- | --- | --- | --- | --- |
| “Search the web for X” | web\_search | Internet | Search API |  |
| “Weather” / “News” / “Translate X” | weather / news / translate | Internet | Respective APIs |  |
| “Run my \[name\] flow” | run\_flow(name) | Internet | Webhook to your n8n |  |
| “Find that file in Drive” | drive\_search | Internet | Drive API |  |
| “Sync my Keep notes” | keep\_sync | Internet | Keep API (unofficial, token-based) |  |
| “Initialise investigation sequence on \[name\]” | investigate(target) | Internet | Chained web\_search + summarise, bounded by rules you set in the prompt | You define what’s in-bounds once, in the system prompt |
| “Do a quick research on \[topic\]” |  |  |  | Uses Internet, chatgpt, gemini and other research tools |

## Protocols: one phrase, many steps

| Command | What runs |
| --- | --- |
| “Study protocol” | DND on, brightness down, 50-minute timer |
| “Good night” | Check tomorrow’s alarms, silent, lock |
| “Good morning, Jarvis” | Time, weather, battery, today’s agenda |
| “House party protocol” | Your own name for “run every daily routine at once” — open your 3 morning apps, check messages, read agenda |
| “Jarvis, lockdown” | Lock the phone, mute, and require a spoken phrase (not just face/voice) to undo — for handing the phone to someone else |
| “Clean slate” / we are not gonna use this its too risky for voice we will manage factory data through pc and wireless debug | Your own name for a confirmed factory-style wipe of Jarvis’s own data, never the phone |

## Commands for your friends

| Say | He does |
| --- | --- |
| “Jarvis, introduce yourself” | A short formal line, then one dry joke to close it |
| “Who’s this?” (a friend talks to him) | “Not my sir. I’ll wait for him.” |
| “Show them what you’ve got” | A short rehearsed demo sequence |
| “Get me out of here” | Fakes an incoming call in a few seconds |
| “Run diagnostics” | Spoken system report, out loud |

## Voice, listening and security

| Part | Plan |
| --- | --- |
| Daily replies | Pre-recorded whole sentences and clauses in your current voice, never stitched single words |
| New sentences | A cloned version of your current voice, trained from your own recordings |
| “Voice command activate” / “Deactivate” | A strict listening mode: only commands, no small talk, chains allowed |
| Only your voice acts | Speaker check before any action; a recording of you can still fool this, so unlock/delete also need a spoken passphrase or PIN |
| Listening window | Keep roughly the last 2–3 minutes of audio only; older audio is deleted, not stored |
| Memory search | A vector index, for notes and facts, not for raw audio |

Training your own voice clone from your own recordings doesn’t run into Cartesia’s terms — those only stop you using their generated audio to train a rival product. Using your own voice is simply voice cloning, which plenty of open-source projects already do; it just needs enough clean recordings of you and a model built for it (we’ll pick one when we get there).

## What’s deferred, not dropped

- Replacing WhatsApp/Instagram/Maps/Photos/Chrome with your own apps: a separate project, after Jarvis controls the stock apps reliably.
- Camera vision: after you have final hardware specs.
- Custom ROM: after root + Jarvis is solid on your current Android 12.
- Family location tracking: only with their explicit yes.

## Your review task

Go table by table and mark each row: **keep**, **cut**, or **change wording**. Once this list is final, it becomes the tool list for training — adding a tool afterward means retraining.
