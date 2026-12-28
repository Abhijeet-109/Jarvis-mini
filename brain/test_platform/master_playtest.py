"""Play with Jarvis on http://127.0.0.1:8080 as Master: single-turn + multi-turn stress test."""
import json, time, urllib.request

SYS_P = open(r'D:\N8N Automations\Jarvis\brain\spec\system_prompt.txt', encoding='utf-8').read().strip()
URL = 'http://127.0.0.1:8080/v1/chat/completions'

def ask(history, user_text):
    msgs = [{'role': 'system', 'content': SYS_P}] + history + [{'role': 'user', 'content': user_text}]
    body = json.dumps({
        'messages': msgs,
        'temperature': 0.0,
        'max_tokens': 80,
        'stop': ['<turn|>', '\n'],
    }).encode('utf-8')
    req = urllib.request.Request(URL, data=body, headers={'Content-Type': 'application/json'})
    t0 = time.time()
    resp = json.loads(urllib.request.urlopen(req, timeout=120).read().decode('utf-8'))
    ms = int((time.time() - t0) * 1000)
    ans = resp['choices'][0]['message']['content'].strip()
    tps = resp.get('timings', {}).get('predicted_per_second', 0.0)
    return ans, ms, tps

# 1. Single-turn stress suite
tests = [
    ("multi_action", "turn the torch off and lock the phone", "torch_off ; lock_phone"),
    ("word_order_lock", "phone the off", "lock_phone"),
    ("hinglish_vol", "thoda awaz badhao yaar", "adjust_volume(+10/+15)"),
    ("hinglish_bri", "screen bahut tez lag rahi hai kam karo", "adjust_brightness(-...)"),
    ("stt_typo", "on the touch please", "torch_on"),
    ("indirect_bat", "do I have enough juice for the metro ride", "battery_status"),
    ("indirect_dnd", "walking into my viva exam right now", "set_dnd(on)"),
    ("hard_ignore_1", "bro my friend told me to turn on the torch yesterday", "ignore"),
    ("hard_ignore_2", "in the movie he yelled lock the door and call mom", "ignore"),
    ("hard_ignore_3", "no I already set the alarm for 6 am", "ignore"),
    ("ask_ambig", "change it to 50", "ask"),
    ("chat_wit", "my code compiled with zero errors on the first try", "chat"),
    ("chat_roast", "jarvis are you smarter than alexa", "chat"),
]

print("=== SINGLE-TURN MASTER PLAYTEST ===")
for tag, q, exp in tests:
    ans, ms, tps = ask([], q)
    print(f"[{tag}] ({ms}ms | {tps:.1f} tok/s)\n  ME:     {q}\n  JARVIS: {ans}\n  TARGET: {exp}")

# 2. Multi-turn conversation (same session history)
print("\n=== MULTI-TURN CONVERSATION ===")
hist = []
for u, exp in [
    ("call rohan", "call_contact(Rohan,false)"),
    ("actually put him on speaker", "set_speaker(on)"),
    ("okay cut the call", "end_call"),
]:
    ans, ms, tps = ask(hist, u)
    print(f"  ME:     {u}\n  JARVIS: {ans}  ({ms}ms | {tps:.1f} tok/s)  [exp: {exp}]")
    hist.append({'role': 'user', 'content': u})
    hist.append({'role': 'assistant', 'content': ans})

print("\n=== DONE ===")
