# Jarvis Research Report: From Film to Phone

Abhijeet Lahade · 27 December 2026

## What this covers, and what it cannot

- I did not watch the films. The film tables are paraphrased from fan and encyclopedia wikis, plus my own knowledge, marked †.
- This is a list of the **kinds** of things JARVIS is asked to do, not every spoken line. A line-by-line transcript is not something I can verify or copy out.
- The Android catalogue is a design list. Each item still has to be built and tested on a real phone.

## JARVIS film by film

| Film | What JARVIS does | Your phone version |
| --- | --- | --- |
| Iron Man (2008) | Morning wake-up with time and weather † | Morning briefing |
| Iron Man | Loads Tony’s home preferences into the suit | Sync your profile to a new phone |
| Iron Man | Helps design, test and simulate the armour, estimates build time † | Timers, progress and time estimates |
| Iron Man | Runs suit diagnostics, warns about altitude and icing | Self-check, low battery and heat warnings |
| Iron Man 2 | Tracks blood toxicity and vitals | Battery and usage health (no body sensors) |
| Iron Man 2 | Background search on a person, research from old notes | Search your notes and the web |
| Iron Man 2 | Battle advice on suit status, tracks an enemy signal | Live status, find my phone |
| The Avengers | Announces a visitor and screens him | Caller announce, screen or decline |
| The Avengers | Sends the Mark VII to catch Tony | Emergency action on one phrase |
| The Avengers | Suggests phoning Pepper at a critical moment | Offers to call the right person |
| The Avengers | Breaks into SHIELD files | Left out: we only touch your own data |
| Iron Man 3 | Reconstructs a bombing scene to find clues | Rebuild “what happened today” from your logs |
| Iron Man 3 | Flies an unconscious Tony to the last place they discussed | Remembers the last place: “take me there” |
| Iron Man 3 | Admits he is malfunctioning and needs rest | Honest reports: “I’m low on power, sir” |
| Iron Man 3 | Commands the whole Iron Legion (House Party) | One phrase runs many devices through n8n |
| Iron Man 3 | Clean Slate: destroys the suits | Wipe routine, always confirmed |
| Age of Ultron | Locates and assembles the team | Group message to a saved list |
| Age of Ultron | Reports what he sees at a base, analyses an artefact | Later, with camera vision |
| Age of Ultron | Guards codes against an intruder | Voice lock and intruder alert |

## Behaviour, voice and relationship

| Trait | Rule for your Jarvis |
| --- | --- |
| Calm British butler | Short, composed, says “sir”, never panics |
| Dry wit | One light remark at most, never during urgent things |
| Loyal and caring | Notices late nights and low battery |
| Honest | Says what failed and why. Never fakes “done” |
| Pushes back, then obeys | States the risk once, then does it |
| Anticipates | Offers, and waits for a yes |
| Familiar with his master | Uses your habits, names and running jokes |
| Reads mood | Tired or stressed: shorter replies, fewer jokes |

His voice in the films is actor Paul Bettany’s. We copy the manner, and keep the voice you already like.

Original example lines:

- “Some light, sir.”
- “Twelve percent. I admire the optimism.”
- “That’s the third snooze, sir. The exam will not snooze.”
- “I couldn’t reach the Wi-Fi switch. Shizuku has stopped.”

## Android control: how far it can go

| Level | Means | Gives |
| --- | --- | --- |
| A | Normal app permissions and intents | Torch, calls, alarms, maps, apps, media |
| B | Accessibility service | Taps, swipes, typing, back, home, lock, screenshot |
| C | Shizuku (shell rights, no root) | Wi-Fi, data, airplane mode, permissions |
| X | Root or a custom ROM | Replacing Android’s own core |

- Accessibility gives [gestures, global actions and screenshots](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService). Screenshots need Android 11.
- Apps cannot switch Wi-Fi themselves since Android 10; [Shizuku can](https://github.com/Narek-versatile/android-IP-hopping). Without root it must be restarted after a reboot.
- Jarvis can be set as the phone’s **default assistant**. That is the closest to “replacing” the system without a custom ROM.
- **Across phones:** each command goes through a capability layer that checks what this phone allows. A new phone needs testing, not retraining, though brands behave differently.

## Command catalogue

This becomes the tool list in training. Level in brackets.

### Power, lock and screen

| Commands | Level |
| --- | --- |
| lock\_phone, power\_menu, take\_screenshot | B |
| unlock\_phone (wake, swipe, PIN) | B |
| reboot, power\_off | C |
| set\_brightness, adjust\_brightness, set\_auto\_brightness, set\_screen\_timeout | A |
| set\_rotation, set\_dark\_mode, record\_screen | C or B |

### Touch, so you never need the screen

| Commands | Level |
| --- | --- |
| tap(label), long\_press, double\_tap, scroll, swipe, zoom | B |
| show\_numbers, tap\_number(n), read\_screen | B |
| go\_back, go\_home, open\_recents, close\_app | B |
| type\_text, delete\_text, select\_all, copy, paste, press\_enter | B |
| open\_notifications, open\_quick\_settings | B |

### Sound and light

| Commands | Level |
| --- | --- |
| torch\_on, torch\_off | A |
| set\_volume, adjust\_volume, mute, unmute (media, call, ring, alarm) | A |
| set\_ringer(ring, vibrate, silent), set\_dnd, set\_speaker, mute\_mic | A |

### Connections

| Commands | Level |
| --- | --- |
| set\_wifi, set\_data, set\_airplane, set\_hotspot, set\_nfc | C |
| set\_bluetooth, set\_location, set\_battery\_saver | C |
| connect\_wifi(name), connect\_device(name) | C |

### Calls and messages

| Commands | Level |
| --- | --- |
| call\_contact, redial, answer\_call, reject\_call, end\_call | A |
| send\_sms, read\_sms | A |
| send\_whatsapp, send\_email | A and B |
| read\_notifications, reply\_notification, clear\_notifications | A (notification access) |

### Camera and media

| Commands | Level |
| --- | --- |
| take\_photo(front or back), record\_video(start, stop) | A, B for other camera apps |
| show\_last\_photo, share\_last\_photo | A and B |
| play\_media(query), pause, next, previous, seek | A |
| search\_in\_app(app, query) | A and B |

### Time, notes and memory

| Commands | Level |
| --- | --- |
| set\_alarm, cancel\_alarm, set\_timer, cancel\_timer, stopwatch | A and B |
| set\_reminder, add\_event, read\_agenda | A |
| add\_note, read\_notes, search\_notes, add\_to\_list | A (our own storage) |
| remember(fact), recall(topic), forget(topic) | A |
| calculate(expression), current\_time, current\_date | A |

### Travel

| Commands | Level |
| --- | --- |
| navigate(place, car, bike, walk or transit) | A |
| change\_mode, stop\_navigation, eta | A and B |
| share\_location(contact), find\_phone, where\_am\_i | A |

Offline maps and a saved place list are needed for navigation without internet.

### Health of the system

| Commands | Level |
| --- | --- |
| battery\_status, battery\_health, temperature | A |
| storage\_status, ram\_status, network\_status | A |
| app\_usage, clear\_cache, uninstall\_app, stop\_app | A or C |
| self\_diagnosis (model, mic, permissions, Shizuku, n8n) | A |
| full\_report | A and C |

Android gives a coarse battery health state; true remaining capacity is often unavailable.

### Online and automation

| Commands | Level |
| --- | --- |
| web\_search, weather, news, translate | Internet |
| run\_flow(name) on n8n, drive\_search, keep\_sync | Internet |
| protocol(name) | Runs your saved list of commands |

### Always confirm first

Sending messages or email, deleting, uninstalling, wiping, rebooting and anything involving money. The app enforces this, not the model. Payments are left out. Text from websites or incoming messages is treated as information, never as a command.

## Commands to show your friends

| Say | He does |
| --- | --- |
| “Good morning, Jarvis” | Time, weather, battery, alarms, messages |
| “Study protocol” | DND on, brightness down, 50 minute timer |
| “Good night” | Alarm check, silent, lock |
| “Run diagnostics” | Spoken system report |
| “Who is this?” (a friend speaks) | “Not my sir. I’ll wait for him.” |
| “Show them what you can do” | A short rehearsed demo |
| “Get me out of here” | A fake incoming call |
| “I’m leaving” | Maps to the usual place, message home after your yes |

## Making him feel human

- **State line:** every request carries time, battery, call state and open app. Then “pick it up” means answer the call.
- **Follow-ups:** “louder”, “call her instead”, “by bike”.
- **Interrupting:** he stops talking when you speak.
- **Proactive offers:** from habits, at most a few a day.
- **Mood:** from your words first; tone of voice later.

## Voice and voice lock

| Part | Plan |
| --- | --- |
| Speech to text | Android on-device first; compare with sherpa-onnx |
| Only your voice | Speaker check before anything runs; enrol in quiet and noisy places |
| Daily replies | Pre-recorded **whole sentences and clauses**, never single words stitched |
| New sentences | An offline voice (Piper) |
| Phrase store | Ordinary database: intent, mood, text, audio file |
| Memory search | A vector index, for notes and facts only |

A recording of you can fool a voice check, so unlock and delete also need a PIN or spoken phrase.

Before training any voice to imitate your current one, read [Cartesia’s terms](https://cartesia.ai/legal/terms-of-service). Do not assume that training on its audio is allowed.

## Learning over time

1. A correction is saved on the phone and works immediately.
2. Habits are counted from the action log.
3. Once a week or month, reviewed corrections join the dataset and a new adapter is trained on Colab.
4. It replaces the old one only if it scores higher on the same test set.
5. A simulator generates situations (low battery during a call, unclear command) and scores the answers.

Training updates a small adapter (about 97 MB). Gemma’s billions of weights stay as they are, which is what protects its general language ability.

## Dataset plan

| Kind | Rows |
| --- | --- |
| Direct commands, about 150 per tool | 18,000 |
| Indirect and complaints | 4,000 |
| With state line and follow-ups | 4,000 |
| Multi-step and protocols | 1,500 |
| Not for Jarvis | 3,000 |
| Unclear, must ask | 1,000 |
| Conversation, mood, wit | 2,500 |
| **Total** | **34,000** |

- **Coverage beats size.** A hundred near-copies teach less than ten different ways of saying it.
- **Long tool lists cost speed.** Your trained model reads about 57 tokens a second, so 1,000 tokens of instructions takes about 18 seconds when not cached. Train with a short system prompt and let the model learn the tools.
- **Training time matters.** 270 rows for 3 epochs took under 8 minutes. Scaled directly, 34,000 rows for 2 epochs is over 10 hours. It needs bigger batches, checkpoints saved to Drive and resuming. Measure the rate first.
- **Test set:** your own sentences, never used in training.

## Where you are now

| On your phone | Stock Gemma | Your trained Gemma |
| --- | --- | --- |
| Tokens per second | 7.34 | 5.04 |
| First token | 4.0 s | 4.9 s |

The route works. The trained file is slower, so speed is a task of its own.

## Build order

1. Approve this catalogue: add or remove commands.
2. Write 100 test sentences in your own words.
3. Generate 500 rows, review them, then the full set.
4. Train, convert, compare on the test set.
5. App: model, level A commands, then B, then C.
6. Voice lock, speech, memory, learning loop.
7. Camera vision later.

## Sources

- [MCU Wiki: J.A.R.V.I.S.](https://marvelcinematicuniverse.fandom.com/wiki/J.A.R.V.I.S.)
- [Wikipedia: J.A.R.V.I.S.](https://en.wikipedia.org/wiki/J.A.R.V.I.S.)
- [Android AccessibilityService reference](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)
- [Shizuku-based switching commands](https://github.com/nd4y/netswitcher)
