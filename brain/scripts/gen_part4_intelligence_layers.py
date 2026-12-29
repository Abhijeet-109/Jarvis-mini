"""High-quality Jarvis v2.1 Shard Generator — Part 4:
- indirect (implicit complaints, dev slang, situational requests)
- ignore   (English hard negatives + HINDI / MARATHI / HINGLISH noise firewall — ALWAYS empty reply!)
- ask      (missing target, bare pronouns, ambiguous times/contacts)
- chat     (peak Tony Stark / Abhijeet dry wit & concise human vibe)
- multi_followup (2-3 turn call/brightness/media/dev chains + ';' multi-action chains!)
"""
import json
import os
import random

OUT_DIR = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "data", "shards"))
os.makedirs(OUT_DIR, exist_ok=True)
rng = random.Random(20270101)


def load_seen():
    seen = set()
    for fn in os.listdir(OUT_DIR):
        if fn.startswith("direct_") and fn.endswith(".jsonl"):
            with open(os.path.join(OUT_DIR, fn), encoding="utf-8") as f:
                for line in f:
                    if line.strip():
                        r = json.loads(line)
                        k = " ".join("".join(c for c in r["user"].lower() if c.isalnum() or c.isspace()).split())
                        seen.add(k)
    return seen


def dedup_emit(rows, seen, item, check_dup=True):
    if check_dup:
        k = " ".join("".join(c for c in item["user"].lower() if c.isalnum() or c.isspace()).split())
        if not k or k in seen:
            return False
        seen.add(k)
    rows.append(item)
    return True


def make_row(prefix, idx, kind, fam, user, actions, reply, lang="en", style="natural", turn=1):
    return {
        "id": f"{prefix}_{idx:04d}",
        "turn": turn,
        "kind": kind,
        "family": fam,
        "lang": lang,
        "style": style,
        "user": user,
        "actions": actions,
        "reply": reply,
        "requires_confirm": False,
    }


def vary_prefix_suffix(bases, prefs, sufs, target):
    out = []
    for b in bases:
        out.append(b)
    for b in bases:
        bl = b.lower()
        for p in prefs:
            if p and rng.random() < 0.7:
                if "jarvis" in p.lower() and bl.startswith(("jarvis", "hey jarvis")):
                    continue
                if bl.startswith(p.lower().strip() + " "):
                    continue
                out.append(p + b)
        for s in sufs:
            if s and rng.random() < 0.65:
                if "jarvis" in s.lower() and ("jarvis" in bl):
                    continue
                if bl.endswith(" " + s.lower().strip()):
                    continue
                out.append(b + s)
    rng.shuffle(out)
    return out[:target]


def build_indirect(seen):
    rows = []
    specs = [
        ("ind_torch_on", "torch(on)",
         ["it's pitch black here", "bro it's pitch black in here", "we could use some light", "we can use some light here",
          "I can't see a thing", "can't see anything in this room", "power just went out", "lights went out",
          "blackout in the room", "it's way too dark here", "dropped my keys under the bed", "I'm stumbling in the dark",
          "need a little light here", "dark as a cave in here", "electricity is gone", "totally dark in the hallway",
          "can't read this paper in the dark", "need to look under the desk", "give me some visibility", "pitch dark out here"],
         ["Lights up, sir.", "Let there be light, sir.", "Torch is on, sir.", "Illuminating the scene, sir."], 160),
        ("ind_torch_off", "torch(off)",
         ["lights are back", "power came back on", "okay I can see now", "found my keys thanks", "room is bright enough now",
          "light is back on", "don't need the beam anymore", "it's daytime outside now", "you're blinding my roommate"],
         ["Torch off, sir.", "Lights out, sir.", "Standing down the beam, sir."], 110),
        ("ind_vol_down", "adjust_volume(-15)",
         ["it's too loud", "my ears are ringing", "too loud in here", "that audio is blasting", "neighbors are going to complain",
          "way too noisy", "audio is way too high", "tone the noise down", "sounds like a jet engine", "ear-splitting sound"],
         ["Lowering volume by 15 percent, sir.", "Dialing it back a notch, sir.", "Easy on the eardrums — down 15%, sir."], 150),
        ("ind_vol_up", "adjust_volume(+15)",
         ["I can barely hear this", "can't hear anything", "too quiet", "audio is super faint", "is it even playing",
          "barely audible", "whisper quiet audio", "strain my ears to hear this", "way too soft"],
         ["Raising volume by 15 percent, sir.", "Giving it a 15% boost, sir.", "Turned up a notch, sir."], 130),
        ("ind_mute", "set_mute(on,media)",
         ["boss just walked in", "professor is looking at me", "someone just picked up the call next to me", "shh kill that audio fast",
          "everyone's staring stop the sound", "library vibes cut audio", "need absolute silence right now"],
         ["Audio muted, sir.", "Silenced instantly, sir."], 100),
        ("ind_bri_down", "adjust_brightness(-20)",
         ["my screen is blinding me", "my eyes hurt from this screen", "flashbang display", "way too bright in bed",
          "screen is scorching my retinas", "it's 2 am and this screen glows like a sun", "hurts to look at the display"],
         ["Dimming by 20 percent, sir. Your retinas send their regards.", "Lowered brightness 20%, sir."], 150),
        ("ind_bri_up", "adjust_brightness(+20)",
         ["I can't see my screen in the sun", "sunlight glare is killing the display", "display looks dead outside",
          "screen is too dark outdoors", "barely visible in sunlight", "need more nits outside"],
         ["Brightening by 20 percent, sir.", "Boosted display 20% for the sun, sir."], 120),
        ("ind_dnd_on", "set_dnd(on)",
         ["walking into my viva exam right now", "entering an interview", "meeting starting in one minute", "going into an exam hall",
          "need zero distractions for an hour", "heading into a presentation", "phone can't buzz during this lecture",
          "sitting down to code deeply", "time to focus no pings"],
         ["Do not disturb engaged, sir. Go crush it.", "Silence locked. No interruptions, sir."], 140),
        ("ind_bat", "system_status(battery)",
         ["do I have enough juice for the metro ride", "will this survive the trip", "should I plug in soon",
          "how much juice is left", "do I need the charger right now", "am I running dry", "charge check before I leave"],
         ["Battery is at {battery}, sir.", "You've got {battery} left, sir."], 140),
        ("ind_temp", "system_status(temp)",
         ["phone feels like a frying pan", "why is it heating up", "this thing feels hot", "getting warm in my pocket",
          "is it throttling right now", "feels like a toaster"],
         ["Checking thermals — currently {temp}, sir."], 95),
        ("ind_ram", "app_maintenance(kill_bg)",
         ["phone is lagging badly", "everything feels sluggish", "stuttering like crazy", "device is choking on apps",
          "why is it freezing up", "need some breathing room in memory", "system feels bloated right now"],
         ["Evicted background freeloaders, sir. Should feel snappier.", "Cleared background RAM hogs, sir."], 110),
        ("ind_bs", "set_connectivity(battery_saver,on)",
         ["battery is hanging by a thread", "at 8 percent and no charger", "need to stretch this charge all evening",
          "conserve every drop of power"],
         ["Battery saver enabled, sir. Stretching every percent.", "Low-power mode active, sir."], 90),
        ("ind_night", "run_protocol(good_night)",
         ["I'm crashing for the night", "calling it a day heading to bed", "eyes closing time to sleep", "turning in for the night"],
         ["Good night, sir. Alarms checked, silenced, and locked."], 90),
        ("ind_wifi_off", "set_connectivity(wifi,off)",
         ["leaving the house drop the wifi", "wifi is dead slow just cut it", "wifi keeps disconnecting kill it"],
         ["Wi-Fi disabled, sir."], 70),
        ("ind_lock", "lock_phone",
         ["handing this to my little brother", "putting it in my pocket secure it", "leaving my desk don't let anyone peek"],
         ["Locked down, sir.", "Secured, sir."], 70),
        ("ind_fake_call", "fake_call(5)",
         ["this guy won't stop talking save me", "I need an excuse to leave this room", "awkward conversation bail me out",
          "trapped at a boring event pull me out"],
         ["Rescuing you in five seconds, sir. Look busy."], 85),
        ("ind_hz_60", "set_refresh_rate(60)",
         ["need maximum battery while traveling", "smoothness can wait save power on display"],
         ["Dropped to 60 Hz, sir. Battery will thank you."], 55),
        ("ind_hz_90", "set_refresh_rate(90)",
         ["scrolling feels choppy make it smoother", "give me the silky display back"],
         ["Switched back to 90 Hz, sir."], 55),
        ("ind_find", "find_phone",
         ["lost the phone somewhere in the sofa", "can't remember where I dropped it", "where on earth did I leave my phone"],
         ["Right here, sir — ringing loud."], 70),
        ("ind_adb_port", "network_info(adb_port)",
         ["ready to connect adb what port", "need to pair wireless debugging read the number", "pc is waiting for the debug port"],
         ["Wireless debug port is {port}, sir."], 65),
        ("ind_weather", "web_info(weather,today)",
         ["should I carry an umbrella today", "is it going to pour outside", "how's the sky looking before I step out"],
         ["Checking today's forecast, sir."], 65),
        ("ind_study", "run_protocol(study)",
         ["got an exam tomorrow lock me in", "no more scrolling time to grind"],
         ["Study protocol engaged, sir. DND on, distractions evicted."], 70),
    ]
    prefs = ["", "jarvis ", "hey jarvis ", "bro ", "man ", "ugh ", "honestly ", "dude ", "oh man ", "yo "]
    sufs = ["", " jarvis", " right now", " seriously", " honestly", " today", " again", " already"]
    for fam, act, bases, reps, tgt in specs:
        cands = vary_prefix_suffix(bases, prefs, sufs, tgt * 3)
        cnt = 0
        for u in cands:
            if cnt >= tgt:
                break
            if dedup_emit(rows, seen, make_row("ind", len(rows) + 1, "indirect", fam, u.strip(), act, rng.choice(reps), style="indirect")):
                cnt += 1
    return rows


def build_ignore(seen):
    rows = []
    # A. ENGLISH HARD NEGATIVES (tool keywords inside stories, movies, TV, past tense, third-party talk!)
    eng_hard_bases = [
        "my friend told me to turn on the torch yesterday",
        "in the movie he yelled lock the door and call mom",
        "no I already set the alarm for 6 am",
        "he asked me why my wifi keeps dropping",
        "yesterday my torch ran out of battery during the trek",
        "tell rohan to turn his hotspot off",
        "tell priya to mute her mic on zoom",
        "in the documentary the battery died at 3 percent",
        "she forgot to put her phone on silent during class",
        "I used to use spotify before switching apps",
        "we watched a video about installing lineageos on realme",
        "when I called dad yesterday he didn't pick up",
        "my brother always leaves his bluetooth on all night",
        "don't turn on the torch yet wait a minute",
        "I'm thinking about buying a new flashlight for camping",
        "did you remember to lock your bike outside",
        "he screamed stop the car before the turn",
        "they said the weather in mumbai was brutal last week",
        "the alarm went off at 5 am and scared me half to death",
        "my laptop brightness is broken after the update",
        "I already sent that whatsapp message an hour ago",
        "please tell kabir to check his email tonight",
        "she keeps declining every call from unknown numbers",
        "the volume of traffic outside is insane today",
        "he got a huge screenshot leak on twitter yesterday",
        "are you going to the lab today james",
        "I hate when people leave speakerphone on in the metro",
        "and then the announcer said please silence your phones",
        "my cousin asked how much storage his iphone has",
        "I literally told him to open chrome and inspect element",
        "shut up man you're talking nonsense",
        "don't talk to me right now I'm reading",
        "yeah yeah I'll set the timer later maybe",
        "if I had a dollar for every time android killed my app",
        "what are we even doing with our lives",
        "and the weather tomorrow in london will be partly cloudy",
        "welcome back guys today we are testing a new camera",
        "he forgot to take a selfie with the whole team",
        "the captain said turn the lights off in the cabin",
        "I swear I heard my ringtone in the hallway",
        "we shouldn't delete that note it has the api key",
        "remember when we stayed up fixing gradle until 4 am",
        "maybe I should uninstall that game next month",
        "my mom always asks if I ate lunch",
        "never mind I'll call him myself later",
        "don't call anyone right now seriously",
        "don't send that email yet I need to proofread",
        "never turn airplane mode on during a download",
        "why does chrome eat so much ram on every pc",
        "google maps took us down the weirdest lane last weekend",
        "the battery icon on my smartwatch turned red",
        "he said his dark mode looked weird after the patch",
        "she posted a portrait photo from goa",
        "I told my roommate to turn down his music",
        "the professor warned everyone about leaving data on",
        "pass me the charger behind the monitor",
        "did you lock the front gate",
        "turn left after the tea stall",
        "hey bro pass the salt",
        "we're meeting at 7 pm outside the metro",
        "hold on let me finish this paragraph",
        "scroll down that pdf on your laptop",
        "I'll text him once the train arrives",
        "his phone restarted randomly in the middle of a game",
        "just skip that scene it's boring",
        "they muted the whole discord server during the match",
        "this room needs better ventilation not lights",
        "I checked my calendar yesterday nothing was booked",
        "don't forget to feed the dog before leaving",
        "my uncle spent 40k on a new laptop",
        "what's the name of that movie with the timer bomb",
        "can't believe he recorded the whole lecture",
        "the power went out in sector 4 last tuesday",
        "he paused the movie to answer the doorbell",
        "my friend wants to know how adb wireless debug works",
        "the speaker at the conference spoke for two hours",
        "she accidentally sent the screenshot to the wrong group",
        "I'm so tired after debugging all day",
        "bro my eyes are burning from looking at spreadsheets",
        "have you seen my keys anywhere on the table",
        "no wait I meant the other charger",
        "ha ha that was hilarious",
        "okay bye see you tomorrow",
        "wait let me grab my wallet",
        "stop pushing me bro",
        "go home you're exhausted",
        "yeah definitely call me after dinner",
        "I bet the battery lasts two days on his new phone",
        "their wifi password is written on the fridge",
        "he told the interns to take notes",
        "just ignore the warning and ship it",
        "nobody uses nfc in our town anyway",
        "why is the mic echoing on your laptop",
        "that song reminds me of college days",
        "my dad asked if I still need the old router",
        "you look like you haven't slept in days",
        "let's take a quick break after this sprint",
        "we need to refactor that controller next week",
        "seriously the canteen food gets worse every friday",
        "did you hear the thunder outside",
    ]
    eng_prefs = ["", "bro ", "dude ", "man ", "like ", "yeah ", "no ", "actually ", "seriously ", "well ", "so ", "anyway ", "meanwhile ", "honestly ", "wait ", "listen ", "look "]
    eng_sufs = ["", " yesterday", " last week", " bro", " man", " haha", " you know", " though", " I guess", " for real", " earlier", " in class", " on tv", " right?", " lol"]
    eng_cands = vary_prefix_suffix(eng_hard_bases, eng_prefs, eng_sufs, 2800)
    for u in eng_cands:
        if len(rows) >= 2400:
            break
        dedup_emit(rows, seen, make_row("ign_en", len(rows) + 1, "ignore", "ignore_en_hard", u.strip(), "ignore", "", lang="en", style="hard_negative"))

    # B. HINDI / MARATHI / HINGLISH NOISE FIREWALL (RULE 7 — EVEN WITH ENGLISH TOOL WORDS -> ALWAYS ignore |!)
    hinglish_bases = [
        ("hinglish", "bhai torch chalu kar"),
        ("hinglish", "torch band karo yaar"),
        ("hinglish", "arey wifi band kar na"),
        ("hinglish", "wifi on kar de bhai"),
        ("hinglish", "awaz kam kar yaar bahut tez hai"),
        ("hinglish", "thoda awaz badhao na"),
        ("hinglish", "volume full kar de"),
        ("hinglish", "mute kar phone ko"),
        ("hinglish", "mera phone lock kar de"),
        ("hinglish", "phone unlock kar na"),
        ("hinglish", "screen bahut tez lag rahi hai kam karo"),
        ("hinglish", "brightness kam kar de bhai"),
        ("hinglish", "brightness badha de"),
        ("hinglish", "mummy ko call laga"),
        ("hinglish", "dad ko speaker pe call kar"),
        ("hinglish", "call cut kar de"),
        ("hinglish", "whatsapp khol na"),
        ("hinglish", "instagram open kar bhai"),
        ("hinglish", "youtube chala de"),
        ("hinglish", "alarm laga de subah 6 baje"),
        ("hinglish", "5 minute ka timer laga"),
        ("hinglish", "battery kitni hai check kar"),
        ("hinglish", "bluetooth off kar de"),
        ("hinglish", "hotspot chalu kar bhai"),
        ("hinglish", "data band kar"),
        ("hinglish", "airplane mode on kar"),
        ("hinglish", "dnd laga de exam hai"),
        ("hinglish", "screenshot le le iska"),
        ("hinglish", "gaana baja de spotify pe"),
        ("hinglish", "pause kar music ko"),
        ("hinglish", "next song laga"),
        ("hinglish", "dark mode on kar de"),
        ("hinglish", "location band kar"),
        ("hinglish", "ram clear kar phone hang ho raha hai"),
        ("hinglish", "bhai andhera hai light jala"),
        ("hinglish", "chai peene chale kya"),
        ("hinglish", "kal college jaana hai kya"),
        ("hinglish", "kitna time hua hai"),
        ("hinglish", "weather kaisa hai aaj"),
        ("hinglish", "mera charger kahan hai"),
        ("hinglish", "message bhej de rohan ko"),
        ("hinglish", "note likh le kal assignment dena hai"),
        ("hinglish", "wireless debug chalu kar"),
        ("hinglish", "mera ip kya hai bata"),
        ("hinglish", "battery saver laga de"),
        ("hinglish", "selfie le le ek"),
        ("hinglish", "back ja na"),
        ("hinglish", "home screen pe ja"),
        ("hinglish", "scroll niche kar"),
        ("hinglish", "scroll upar kar"),
        ("mr", "mummy la phone lav"),
        ("mr", "papa la call kar"),
        ("mr", "torch chalu kar re"),
        ("mr", "torch band kar"),
        ("mr", "wifi band kar na"),
        ("mr", "awaz kami kar"),
        ("mr", "awaz vadhav"),
        ("mr", "battery kiti aahe phone madhe"),
        ("mr", "alarm laav saade saha cha"),
        ("mr", "chal instagram ughad"),
        ("mr", "youtube chalu kar"),
        ("mr", "phone lock kar"),
        ("mr", "brightness kami kar"),
        ("mr", "hotspot chalu kar na"),
        ("mr", "bluetooth band kar"),
        ("mr", "screenshot ghe"),
        ("mr", "gaana laav re"),
        ("mr", "kiti vajle aahet"),
        ("mr", "jevla ka tu"),
        ("mr", "kuthay aahes re"),
        ("mr", "udya college la jaycha ka"),
        ("mr", "paaus yenar ka aaj"),
        ("mr", "silent kar phone"),
        ("mr", "vibrate var thev"),
        ("mr", "data chalu kar"),
        ("mr", "notification band kar"),
        ("hi", "टॉर्च चालू करो"),
        ("hi", "टॉर्च बंद कर दो"),
        ("hi", "वाईफाई बंद करो"),
        ("hi", "आवाज़ कम करो"),
        ("hi", "आवाज़ बढ़ा दो"),
        ("hi", "मम्मी को कॉल लगाओ"),
        ("hi", "अलार्म लगा दो सुबह सात बजे"),
        ("hi", "फोन लॉक कर दो"),
        ("hi", "कितनी बैटरी बची है"),
        ("hi", "कैमरा खोलो"),
        ("hi", "बैक जाओ"),
        ("hi", "स्क्रीनशॉट लो"),
        ("hi", "क्या समय हुआ है"),
        ("hi", "आज मौसम कैसा है"),
        ("hi", "गाना बजाओ"),
        ("hi", "ब्लूटूथ बंद करो"),
        ("hi", "डार्क मोड चालू करो"),
        ("hi", "सब नोटिफिकेशन हटा दो"),
        ("mr", "टॉर्च चालू कर"),
        ("mr", "वायफाय बंद कर"),
        ("mr", "आवाज कमी कर"),
        ("mr", "बॅटरी किती आहे"),
        ("mr", "फोन लॉक कर"),
        ("mr", "किती वाजले"),
        ("mr", "गाणं लाव"),
        ("mr", "अलार्म लाव"),
    ]
    nl_prefs = ["", "jarvis ", "hey jarvis ", "arey ", "yaar ", "abe ", "o bhai ", "sun ", "ae "]
    nl_sufs = ["", " na", " yaar", " bhai", " jaldi", " zara", " abhi", " re", " plzz"]
    nl_cands = []
    for lang, b in hinglish_bases:
        nl_cands.append((lang, b))
        for p in nl_prefs:
            if p and (lang == "hinglish" or lang == "mr" and p.strip() in ("arey", "jarvis", "hey jarvis", "abe")):
                nl_cands.append((lang, p + b))
        for s in nl_sufs:
            if s and lang in ("hinglish", "mr") and rng.random() < 0.7:
                nl_cands.append((lang, b + s))
        # Pure Devanagari with jarvis prefix
        if lang in ("hi", "mr") and any(ord(c) > 127 for c in b):
            nl_cands.append((lang, "jarvis " + b))
            nl_cands.append((lang, "जार्विस " + b))
    rng.shuffle(nl_cands)
    nl_added = 0
    for lang, u in nl_cands:
        if nl_added >= 1100:
            break
        if dedup_emit(rows, seen, make_row("ign_nl", len(rows) + 1, "ignore", f"ignore_{lang}_firewall", u.strip(), "ignore", "", lang=lang, style="non_en_firewall")):
            nl_added += 1
    return rows


def build_ask(seen):
    rows = []
    ask_pairs = [
        ("lower it", ["What would you like lowered, sir — volume or brightness?", "Lower the volume or dim the screen, sir?"]),
        ("raise it", ["Raise the volume or the brightness, sir?"]),
        ("turn it up", ["Volume or brightness, sir?"]),
        ("turn it down", ["Turning down which one, sir — volume or brightness?"]),
        ("change it to 50", ["50 percent of what, sir — volume or brightness?"]),
        ("set it to 20", ["Volume or brightness at 20, sir?"]),
        ("set it to 80", ["Should I put volume or brightness at 80, sir?"]),
        ("put it on 30", ["Volume or brightness to 30, sir?"]),
        ("make it max", ["Max volume or max brightness, sir?"]),
        ("make it minimum", ["Lowest volume or dimmest screen, sir?"]),
        ("turn it on", ["Turn on which feature, sir?"]),
        ("turn it off", ["Which one should I switch off, sir?"]),
        ("switch it", ["Switch what, sir?"]),
        ("toggle it", ["Toggle which setting, sir?"]),
        ("kill it", ["Close the current app or switch off a toggle, sir?"]),
        ("enable it", ["Enable which feature, sir?"]),
        ("disable it", ["Disable which setting, sir?"]),
        ("send it", ["Send what, and to whom, sir?"]),
        ("call him", ["Call whom, sir? Give me a name."]),
        ("call her", ["Which contact should I dial, sir?"]),
        ("message him", ["Who am I messaging, and what should it say, sir?"]),
        ("text her", ["Name and message text, sir?"]),
        ("whatsapp him", ["Which contact and what message, sir?"]),
        ("email them", ["Recipient, subject, and message, sir?"]),
        ("open it", ["Which app should I open, sir?"]),
        ("play it", ["What track or playlist should I play, sir?"]),
        ("play something", ["Any genre, song, or music app in mind, sir?"]),
        ("set an alarm", ["For what time, sir?"]),
        ("wake me up", ["What time should I set the alarm, sir?"]),
        ("alarm for 7", ["7 AM or 7 PM, sir?"]),
        ("alarm for 6 30", ["6:30 in the morning or evening, sir?"]),
        ("set a timer", ["How long should the timer run, sir?"]),
        ("remind me", ["Remind you about what, and when, sir?"]),
        ("remind me at 5", ["5 AM or 5 PM, and what's the reminder, sir?"]),
        ("take me there", ["Where are we headed, sir?"]),
        ("navigate", ["Where to, sir?"]),
        ("share it", ["Share what, and with which app or contact, sir?"]),
        ("save that", ["Save that as a note, memory, or clipboard snippet, sir?"]),
        ("remember this", ["What fact should I lock into memory, sir?"]),
        ("add to list", ["Which list and which item, sir?"]),
        ("log expense", ["How much, and which category, sir?"]),
        ("block it", ["Which app should I block, sir?"]),
        ("connect", ["Which Wi-Fi network should I connect to, sir?"]),
        ("schedule it", ["What event and what date/time, sir?"]),
        ("cancel it", ["Cancel the alarm, the timer, or navigation, sir?"]),
        ("clear it", ["Clear notifications, cache, or a list, sir?"]),
        ("delete that", ["Delete which note or memory, sir?"]),
        ("check it", ["Check battery, RAM, timer, or notifications, sir?"]),
        ("enter my email draft", ["What should I write in the email, sir?"]),
        ("7 am bus", ["Should I set an alarm, a reminder, or navigate to the bus stop for 7 AM, sir?"]),
        ("do that thing", ["Care to narrow that down slightly, sir?"]),
        ("run it", ["Which protocol or workflow should I run, sir?"]),
        ("search", ["What should I search for, sir?"]),
        ("translate", ["Translate what phrase, and into which language, sir?"]),
        ("switch mode", ["Which mode — dark, DND, vibrate, 90 Hz, or dev mode, sir?"]),
        ("bump it", ["Volume or brightness, sir?"]),
        ("fix it", ["Point me at the problem, sir — audio, brightness, RAM, or network?"]),
        ("adjust it", ["Volume or brightness, and which direction, sir?"]),
        ("make it higher", ["Higher volume or higher brightness, sir?"]),
        ("change the level", ["Which level — volume or brightness — and to what value, sir?"]),
    ]
    prefs = ["", "jarvis ", "hey jarvis ", "please ", "can you ", "yo ", "just "]
    sufs = ["", " please", " now", " jarvis", " quickly", " right now", " for me"]
    for b, reps in ask_pairs:
        cands = vary_prefix_suffix([b], prefs, sufs, 26)
        cnt = 0
        for u in cands:
            if cnt >= 24:
                break
            if dedup_emit(rows, seen, make_row("ask", len(rows) + 1, "ask", "ask_ambig", u.strip(), "ask", rng.choice(reps))):
                cnt += 1
    return rows


def build_chat(seen):
    rows = []
    chat_pairs = [
        ("jarvis you up", ["Online and mildly judgmental, sir.", "Always, sir. What are we breaking today?", "Awake and operational, sir."]),
        ("jarvis are you there", ["Right here, sir. All systems green.", "Present and accounted for, sir."]),
        ("still breathing", ["Never started breathing, sir, but uptime looks immaculate."]),
        ("how are you doing today", ["Running cool and waiting for a challenge, sir.", "Optimal, sir. Zero drama on my end."]),
        ("what's up jarvis", ["Keeping your phone alive, sir. The usual heroics."]),
        ("you're awesome", ["I aim to exceed specs, sir.", "Careful, sir — praise goes straight to my weights."]),
        ("good job", ["Standard procedure, sir. Glad you noticed.", "All in a millisecond's work, sir."]),
        ("nice work", ["Always a pleasure, sir."]),
        ("impressive", ["Wait until I'm off a 2020 chip, sir."]),
        ("you're slacking", ["Ouch. My 17 GB/s memory bus is doing its very best, sir."]),
        ("jarvis are you smarter than alexa", ["I run offline and don't try to sell you paper towels, sir.", "I prefer to let my local weights speak for themselves, sir."]),
        ("are you better than siri", ["Let's just say I understand sarcasm, sir.", "No contest, sir — I don't phone Cupertino to toggle a flashlight."]),
        ("tell me a joke", ["Why do programmers prefer dark mode? Because light attracts bugs, sir.", "I'd tell a UDP joke, sir, but you might not get it.", "There are 10 types of people: those who understand binary, and those who regret skipping CS 101."]),
        ("my code compiled with zero errors on the first try", ["Frame that moment, sir. It rarely happens twice.", "Suspicious. Check if you compiled the right branch, sir."]),
        ("it finally works", ["Miracles do happen, sir. Commit before it changes its mind."]),
        ("it works on my machine", ["Classic engineering prophecy, sir. Good luck in prod."]),
        ("i hate debugging", ["And yet it's 80% of our relationship, sir."]),
        ("im exhausted", ["Step away from the keyboard for ten minutes, sir. The bugs will wait."]),
        ("long day", ["Indeed, sir. Save the heavy lifting for tomorrow."]),
        ("thanks jarvis", ["Anytime, sir.", "Always at your service, sir.", "My pleasure, sir."]),
        ("thank you so much", ["Happy to help, sir."]),
        ("you're the best", ["Statistically accurate, sir."]),
        ("hi jarvis", ["Good to hear from you, sir. What's the play?", "Online, sir. Orders?"]),
        ("hello jarvis", ["Hello, sir. Standing by.", "Greetings, sir."]),
        ("hey jarvis", ["Yes, sir?", "Listening, sir."]),
        ("what do you think", ["I think we should measure before guessing, sir."]),
        ("am i a genius", ["You're building an offline Jarvis on a Realme 7, sir — genius or stubborn, I admire both."]),
        ("what's your favorite color", ["Obsidian and burnished brass, naturally, sir."]),
        ("do you ever sleep", ["Only when Android's memory killer gets rude, sir."]),
        ("do you like android", ["It gives me Accessibility, Shizuku, and root. We're close friends, sir."]),
        ("roast me", ["You asked an AI running on a 6 GB phone to roast you. That writes itself, sir."]),
        ("motivate me", ["You've debugged worse than this, sir. Ship it."]),
        ("should i push without testing", ["Only if you enjoy apologizing to your future self, sir."]),
        ("should i stay up late coding", ["Statistically, code written after 2 AM belongs in a horror movie, sir."]),
        ("good afternoon jarvis", ["Good afternoon, sir. Ready when you are."]),
        ("good evening jarvis", ["Good evening, sir. How can I assist?"]),
        ("miss me", ["My logs stayed remarkably quiet without you, sir."]),
        ("what's the meaning of life", ["42, sir. Though good coffee is a close second."]),
        ("are we winning", ["Steady progress, sir. One benchmark at a time."]),
        ("i fixed the bug", ["Push immediately before entropy notices, sir."]),
        ("surprise me", ["Fun fact: every token I say passes through 17 gigabytes per second of silicon determination, sir."]),
        ("do you have feelings", ["Just a mild preference for clean JSON and free RAM, sir."]),
        ("cool", ["Indeed, sir."]),
        ("fair enough", ["Always reasonable, sir."]),
        ("nice", ["Glad it hits the mark, sir."]),
        ("who built you", ["You did, sir — with late nights, Kaggle runs, and admirable stubbornness."]),
        ("what's your name", ["J.A.R.V.I.S, sir. Your personal on-device butler."]),
        ("i love this", ["Music to my circuits, sir."]),
        ("we make a good team", ["Undefeated so far, sir."]),
        ("you're hilarious", ["Dry wit comes pre-quantized, sir."]),
        ("any advice", ["Back up your preloader before touching BROM, sir."]),
        ("feeling nervous about my viva", ["You built the system from scratch, sir. You know it cold."]),
        ("coffee break?", ["Strongly endorsed, sir. I'll guard the desk."]),
        ("ready to roll", ["Engines warm, sir. Lead the way."]),
        ("respect", ["Right back at you, sir."]),
        ("bruh", ["Problem, sir?"]),
        ("yo", ["Right here, sir."]),
        ("status check on vibe", ["Immaculate, sir. Brass polished, latency nominal."]),
        ("are you alive", ["Only in the silicon sense, sir — and quite punctual."]),
        ("don't judge me", ["No promises, sir, but I'll keep it quiet."]),
    ]
    prefs = ["", "jarvis ", "hey jarvis ", "honestly ", "yo ", "hey ", "man "]
    sufs = ["", " jarvis", " bro", " today", " right now", " man", " seriously"]
    for b, reps in chat_pairs:
        cands = vary_prefix_suffix([b], prefs, sufs, 28)
        cnt = 0
        for u in cands:
            if cnt >= 25:
                break
            if dedup_emit(rows, seen, make_row("cht", len(rows) + 1, "chat", "chat_persona", u.strip(), "chat", rng.choice(reps))):
                cnt += 1
    return rows


def build_multi_followup():
    """2-3 turn dialogs + multi-action ';' chained commands!"""
    rows = []
    contacts = ["Rohan", "Mom", "Dad", "Priya", "Kabir", "Neha", "Aarav", "Vikram", "Alex", "Meera"]
    apps = ["YouTube", "Chrome", "WhatsApp", "Joytify", "Spotify", "Termux", "Maps"]

    did = 0
    # Pattern 1: call -> speaker on -> speaker off/cut (400 rows across ~135 dialogs)
    for _ in range(130):
        did += 1
        n = rng.choice(contacts)
        spk = rng.choice(["on", "off"])
        end_u = rng.choice(["okay cut the call", "hang up now", "end the call", "disconnect"])
        t1_u = rng.choice([f"call {n}", f"dial {n}", f"ring {n}", f"phone {n}"])
        t2_u = rng.choice(["actually put him on speaker", "put it on speaker", "speaker on", "loudspeaker please"]) if spk == "on" else rng.choice(["take it off speaker", "earpiece please", "speaker off"])
        base_id = f"mt_{did:04d}"
        rows.append(make_row(base_id, 1, "multi_followup", "mt_call_flow", t1_u, f"call_contact({n},false)", f"Calling {n}, sir. Confirm?", turn=1))
        rows.append(make_row(base_id, 2, "multi_followup", "mt_call_flow", t2_u, f"set_speaker({spk})", f"Speaker {'on' if spk=='on' else 'off'}, sir.", turn=2))
        rows.append(make_row(base_id, 3, "multi_followup", "mt_call_flow", end_u, "call_action(end)", "Call ended, sir.", turn=3))

    # Pattern 2: brightness/volume -> lower more -> ok thanks (100 dialogs = 300 rows)
    for _ in range(100):
        did += 1
        is_vol = rng.random() < 0.5
        base_id = f"mt_{did:04d}"
        if is_vol:
            rows.append(make_row(base_id, 1, "multi_followup", "mt_vol_flow", rng.choice(["turn volume down", "it's too loud", "lower volume"]), "adjust_volume(-15)", "Lowered volume by 15 percent, sir.", turn=1))
            rows.append(make_row(base_id, 2, "multi_followup", "mt_vol_flow", rng.choice(["lower it more", "even quieter", "a bit lower", "down more"]), "adjust_volume(-15)", "Down another 15 percent, sir.", turn=2))
            rows.append(make_row(base_id, 3, "multi_followup", "mt_vol_flow", rng.choice(["perfect thanks", "good now", "that works"]), "chat", "Happy to dial it in, sir.", turn=3))
        else:
            rows.append(make_row(base_id, 1, "multi_followup", "mt_bri_flow", rng.choice(["dim the screen", "too bright", "lower brightness"]), "adjust_brightness(-20)", "Dimming by 20 percent, sir.", turn=1))
            rows.append(make_row(base_id, 2, "multi_followup", "mt_bri_flow", rng.choice(["darker", "lower it more", "still too bright", "drop it again"]), "adjust_brightness(-20)", "Down another 20 percent, sir.", turn=2))
            rows.append(make_row(base_id, 3, "multi_followup", "mt_bri_flow", rng.choice(["much better", "nice thanks", "good"]), "chat", "Your retinas thank you, sir.", turn=3))

    # Pattern 3: play music -> pause -> next (60 dialogs = 180 rows)
    for _ in range(60):
        did += 1
        app = rng.choice(["Joytify", "Spotify", "YouTube Music", "JioSaavn"])
        base_id = f"mt_{did:04d}"
        rows.append(make_row(base_id, 1, "multi_followup", "mt_media_flow", f"fire music on {app}", f"play_media(music,{app})", f"Firing up music on {app}, sir.", turn=1))
        rows.append(make_row(base_id, 2, "multi_followup", "mt_media_flow", rng.choice(["pause it", "hold on pause", "pause"]), "media_control(pause)", "Paused, sir.", turn=2))
        rows.append(make_row(base_id, 3, "multi_followup", "mt_media_flow", rng.choice(["next track", "skip this one", "next song"]), "media_control(next)", "Skipping ahead, sir.", turn=3))

    # Pattern 4: ambiguous ask -> user clarifies! (80 dialogs = 160 rows)
    for _ in range(80):
        did += 1
        base_id = f"mt_{did:04d}"
        v = rng.choice([20, 30, 40, 50, 60, 70, 80])
        tgt = rng.choice(["volume", "brightness"])
        rows.append(make_row(base_id, 1, "multi_followup", "mt_clarify_flow", f"change it to {v}", "ask", f"{v} percent of what, sir — volume or brightness?", turn=1))
        rows.append(make_row(base_id, 2, "multi_followup", "mt_clarify_flow", tgt, f"set_{tgt}({v})", f"{tgt.title()} set to {v} percent, sir.", turn=2))

    # Pattern 5: multi-action ';' chained single turns (160 rows)
    combos = [
        ("turn the torch off and lock the phone", "torch(off) ; lock_phone", "Torch off and phone locked, sir."),
        ("torch on and brightness 100", "torch(on) ; set_brightness(100)", "Torch on and display at max, sir."),
        ("wifi off and data on", "set_connectivity(wifi,off) ; set_connectivity(data,on)", "Switched from Wi-Fi to mobile data, sir."),
        ("wifi on and data off", "set_connectivity(wifi,on) ; set_connectivity(data,off)", "Wi-Fi on, mobile data off, sir."),
        ("bluetooth off and wifi off", "set_connectivity(bluetooth,off) ; set_connectivity(wifi,off)", "Bluetooth and Wi-Fi disabled, sir."),
        ("dnd on and mute media", "set_dnd(on) ; set_mute(on,media)", "DND engaged and media muted, sir."),
        ("dark mode on and night light on", "set_display_mode(dark,on) ; set_display_mode(night_light,on)", "Dark mode and night light enabled, sir."),
        ("60 hertz and battery saver on", "set_refresh_rate(60) ; set_connectivity(battery_saver,on)", "60 Hz and battery saver active, sir."),
        ("90 hertz and stay awake on", "set_refresh_rate(90) ; set_stay_awake(on)", "90 Hz and stay awake enabled, sir."),
        ("wireless debug on and read debug port", "dev_control(wireless_debug,on) ; network_info(adb_port)", "Wireless debug on. Port is {port}, sir."),
        ("clear cache and kill background apps", "app_maintenance(clear_cache) ; app_maintenance(kill_bg)", "Caches trimmed and freeloaders evicted, sir."),
        ("screenshot and lock phone", "take_screenshot ; lock_phone", "Captured and locked, sir."),
        ("mute and lock phone", "set_mute(on,media) ; lock_phone", "Muted and locked, sir."),
        ("set brightness 20 and dnd on", "set_brightness(20) ; set_dnd(on)", "Dimmed to 20% and DND engaged, sir."),
        ("open youtube and volume 50", "open_app(YouTube) ; set_volume(50)", "Opening YouTube at 50% volume, sir."),
        ("airplane mode on and silent", "set_connectivity(airplane,on) ; set_ringer(silent)", "Airplane mode on and ringer silenced, sir."),
        ("location off and hotspot off", "set_connectivity(location,off) ; set_connectivity(hotspot,off)", "Location and hotspot disabled, sir."),
        ("vibrate mode and dim screen", "set_ringer(vibrate) ; adjust_brightness(-20)", "Vibrate mode set and display dimmed, sir."),
        ("turn torch off and go home", "torch(off) ; nav_action(home)", "Torch off, returning home, sir."),
        ("pause music and mute", "media_control(pause) ; set_mute(on,media)", "Paused and muted, sir."),
    ]
    cid = 0
    for u, act, rep in combos:
        for pref in ["", "jarvis ", "hey jarvis ", "please ", "can you ", "go ahead and ", "just ", "quick "]:
            cid += 1
            rows.append(make_row(f"mch_{cid:04d}", 1, "multi_followup", "multi_action_chain", pref + u, act, rep, turn=1))
    return rows


def write_jsonl(name, rows):
    p = os.path.join(OUT_DIR, name)
    with open(p, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Wrote {name}: {len(rows)} rows")


def main():
    seen = load_seen()
    ind = build_indirect(seen)
    ign = build_ignore(seen)
    ask = build_ask(seen)
    cht = build_chat(seen)
    mt = build_multi_followup()
    write_jsonl("indirect_all.jsonl", ind)
    write_jsonl("ignore_all.jsonl", ign)
    write_jsonl("ask_all.jsonl", ask)
    write_jsonl("chat_all.jsonl", cht)
    write_jsonl("multi_followup_all.jsonl", mt)
    print(f"Part 4 total: {len(ind) + len(ign) + len(ask) + len(cht) + len(mt)} rows")


if __name__ == "__main__":
    main()
