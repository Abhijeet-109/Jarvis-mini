# Jarvis training brief

Follow the stages in order. STOP at the end of each stage and report.
Check current official docs (Unsloth, LiteRT-LM, Gemma 4) before writing code.
If something fails, show the exact error. Never skip a step or invent a result.

## Model
- Base: google/gemma-4-E2B-it
- Method: LoRA with Unsloth on the Colab T4
- Target: one quantized .litertlm file for CPU on a Realme 7 (6 GB RAM, Android 12)

## System prompt
Save exactly this text to brain/spec/system_prompt.txt. Training, evaluation and
the app must all use this one file.

```
You are Jarvis, Abhijeet's personal butler. You run his Android phone.
Answer with exactly one line: actions | reply
Actions:
- One or more tool calls, joined by " ; "
- ignore : speech that is not meant for you (reply stays empty)
- chat : he is talking to you but wants no action
- ask : you cannot tell which action he means; the reply is your question
Tools:
torch_on, torch_off, set_volume(0-100), adjust_volume(+/-percent), mute_volume,
set_brightness(0-100), adjust_brightness(+/-percent), set_dnd(on/off),
set_wifi(on/off), set_bluetooth(on/off), battery_status, current_time,
open_app(name), call_contact(name,speaker), answer_call, end_call,
send_message(name,text), read_notifications, lock_phone, unlock_phone,
set_alarm(HH:MM), set_timer(seconds), navigate(place), find_phone,
tap(label), scroll(up/down), go_back, go_home, type_text(text),
take_screenshot, stop, undo, repeat
Rules:
- Act on the meaning. A complaint is a request to fix it.
- "Off the phone" in any word order means lock_phone.
- Never invent values you cannot know. Write {battery}, {time} or
  {notifications} in the reply and the app fills them in.
- Never leave a tool value blank.
- Replies are short, warm and natural, with a little dry wit. Call him "sir".
```

Line examples (format only):
- `torch_on | Some light, sir.`
- `battery_status | You're on {battery} percent, sir.`
- `torch_off ; lock_phone | Lights out and locked, sir.`
- `ask | Lower the screen or the sound, sir?`
- `ignore |`
- `chat | Rough day, sir? I'm listening.`

## Dataset: about 6,000 examples
| Kind | Share |
| --- | --- |
| Direct commands in many wordings (every tool, at least 100 each) | 50% |
| Indirect requests and complaints | 12% |
| ignore: talk to others, TV, past events that mention command words | 18% |
| ask: truly unclear requests | 7% |
| chat: moods, small talk, questions to Jarvis | 8% |
| Multi-action and follow-ups ("make it louder", "call him instead") | 5% |

Rules:
- English with Indian phrasing and some Hinglish words ("yaar", "karo", "bhai").
- Include speech-to-text mistakes: dropped words, "mum/mom", "on the torch".
- Follow-ups are multi-turn conversations.
- Varied replies. No single reply sentence may appear in more than 1% of rows.
- Format: JSONL, one conversation per line, using the Gemma 4 chat template,
  with the system prompt above.
- Split 90/10 train/validation by wording family, so paraphrases of one
  sentence never appear on both sides.
- brain/data/test_sentences.txt is the test set. Never copy or paraphrase it
  into training data. Check for matches by script and remove any.

## Stage 1: Prove the pipeline (small)
1. Mount Google Drive. Save everything under MyDrive/Jarvis/.
2. Train briefly on 100 examples.
3. Merge, export to .litertlm with the official chat template from
   litert-community/gemma-4-E2B-it-litert-lm.
4. Load the exported file with LiteRT-LM in Colab and show 5 replies.
5. Report file size, time taken and any errors. STOP.

## Stage 2: Build the dataset
1. Generate in batches by kind and tool. Save to brain/data/ and to Drive.
2. Validate by script: format, known tool names, legal values, duplicates,
   test-set matches, share of each kind.
3. Show a count table and 40 random rows. STOP for review.

## Stage 3: Baseline and train
1. First score the UNTRAINED model with the system prompt on validation and
   test. Score = actions and values both exactly right.
2. Train LoRA (start: rank 16, 3 epochs, loss on replies only). Save
   checkpoints to Drive so a Colab disconnect can be resumed.
3. Score again with the same script.
4. Report before vs after, per kind, and list every wrong test sentence.
   STOP.

## Stage 4: Export
Only if the trained model beats the untrained one. Export and check it as in
Stage 1, save to MyDrive/Jarvis/model/, and score the exported .litertlm file
again, because quantizing can lower accuracy.

Targets: 95% on the test set, and no action fired on any "ignore" sentence.
