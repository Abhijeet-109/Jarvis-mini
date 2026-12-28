"""Validate Jarvis training CSV files against system_prompt.txt rules."""
import collections
import csv
import os
import re
import sys

REQUIRED_COLS = ['id', 'turn', 'kind', 'family', 'user', 'actions', 'reply']
VALID_KINDS = {'direct', 'indirect', 'ignore', 'ask', 'chat', 'multi_followup'}
SPECIAL_ACTIONS = {'ignore', 'chat', 'ask'}

NO_ARG_TOOLS = {
    'torch_on', 'torch_off', 'mute_volume', 'battery_status', 'current_time',
    'answer_call', 'end_call', 'read_notifications', 'lock_phone', 'unlock_phone',
    'find_phone', 'go_back', 'go_home', 'take_screenshot', 'stop', 'undo', 'repeat'
}
ALL_TOOLS = NO_ARG_TOOLS | {
    'set_volume', 'adjust_volume', 'set_brightness', 'adjust_brightness',
    'set_dnd', 'set_wifi', 'set_bluetooth', 'set_speaker', 'open_app', 'call_contact',
    'send_message', 'set_alarm', 'set_timer', 'navigate', 'tap', 'scroll', 'type_text'
}

CALL_RE = re.compile(r'^([a-z_]+)(?:\((.*)\))?$')
TIME_RE = re.compile(r'^([01]\d|2[0-3]):([0-5]\d)$')
SIGNED_INT_RE = re.compile(r'^[+-]\d+$')

def norm(s):
    return re.sub(r'\s+', ' ', re.sub(r'[^\w\s]', '', (s or '').lower())).strip()

def validate_action_call(call):
    call = call.strip()
    if not call:
        return False, "empty tool call"
    if call in SPECIAL_ACTIONS:
        return True, call
    m = CALL_RE.match(call)
    if not m:
        return False, f"bad syntax: {call}"
    name, arg_str = m.group(1), m.group(2)
    if name not in ALL_TOOLS:
        return False, f"unknown tool: {name}"
    if name in NO_ARG_TOOLS:
        if arg_str is not None:
            return False, f"{name} takes no args, got ({arg_str})"
        return True, name
    if arg_str is None or not arg_str.strip():
        return False, f"{name} missing required arg"
    if name in ('set_volume', 'set_brightness'):
        if not arg_str.isdigit() or not (0 <= int(arg_str) <= 100):
            return False, f"{name} out of 0-100: {arg_str}"
    elif name in ('adjust_volume', 'adjust_brightness'):
        if not SIGNED_INT_RE.match(arg_str) or not (1 <= abs(int(arg_str)) <= 100):
            return False, f"{name} needs signed +/-1..100: {arg_str}"
    elif name in ('set_dnd', 'set_wifi', 'set_bluetooth', 'set_speaker'):
        if arg_str not in ('on', 'off'):
            return False, f"{name} needs on/off: {arg_str}"
    elif name == 'scroll':
        if arg_str not in ('up', 'down'):
            return False, f"scroll needs up/down: {arg_str}"
    elif name == 'set_alarm':
        if not TIME_RE.match(arg_str):
            return False, f"set_alarm needs HH:MM: {arg_str}"
    elif name == 'set_timer':
        if not arg_str.isdigit() or int(arg_str) <= 0:
            return False, f"set_timer needs positive int seconds: {arg_str}"
    elif name == 'call_contact':
        parts = [p.strip() for p in arg_str.split(',')]
        if len(parts) != 2 or not parts[0] or parts[1] not in ('true', 'false'):
            return False, f"call_contact needs (name,true/false): {arg_str}"
    elif name == 'send_message':
        parts = arg_str.split(',', 1)
        if len(parts) != 2 or not parts[0].strip() or not parts[1].strip():
            return False, f"send_message needs (name,text): {arg_str}"
    return True, name

def load_test_sentences(path):
    if not os.path.isfile(path):
        return set(), False
    with open(path, encoding='utf-8', errors='ignore') as f:
        s = {norm(line) for line in f if norm(line)}
    return s, True

def validate_files(csv_paths, test_path=r'd:\N8N Automations\Jarvis\brain\data\test_sentences.txt'):
    test_set, test_exists = load_test_sentences(test_path)
    errors = []
    rows = []
    seen_users = {}
    kind_counts = collections.Counter()
    tool_counts = collections.Counter()
    reply_counts = collections.Counter()
    opposites = collections.Counter()
    test_matches = []
    dup_users = []

    for path in csv_paths:
        with open(path, encoding='utf-8', newline='') as f:
            reader = csv.DictReader(f)
            if reader.fieldnames != REQUIRED_COLS:
                errors.append(f"{path}: bad header {reader.fieldnames}")
                continue
            for lineno, r in enumerate(reader, 2):
                rows.append((path, lineno, r))
                for c in ('id', 'turn', 'kind', 'family', 'user', 'actions'):
                    if not (r[c] or '').strip():
                        errors.append(f"{path}:{lineno}: blank {c}")
                kind = r['kind'].strip()
                if kind not in VALID_KINDS:
                    errors.append(f"{path}:{lineno}: invalid kind '{kind}'")
                kind_counts[kind] += 1

                actions_str = r['actions'].strip()
                reply = r['reply']
                if actions_str == 'ignore':
                    if reply != '':
                        errors.append(f"{path}:{lineno}: ignore must have empty reply, got {reply!r}")
                else:
                    if not reply.strip():
                        errors.append(f"{path}:{lineno}: empty reply for action '{actions_str}'")
                    reply_counts[reply.strip()] += 1

                calls = [c.strip() for c in actions_str.split(' ; ')]
                if any(c in SPECIAL_ACTIONS for c in calls) and len(calls) > 1:
                    errors.append(f"{path}:{lineno}: special action combined with tool: {actions_str}")
                for c in calls:
                    ok, info = validate_action_call(c)
                    if not ok:
                        errors.append(f"{path}:{lineno}: {info}")
                    elif info in ALL_TOOLS:
                        tool_counts[info] += 1
                        if info == 'torch_on': opposites['torch_on'] += 1
                        elif info == 'torch_off': opposites['torch_off'] += 1
                        elif info == 'adjust_volume':
                            opposites['vol_up' if '(+' in c else 'vol_dn'] += 1
                        elif info == 'adjust_brightness':
                            opposites['bri_up' if '(+' in c else 'bri_dn'] += 1
                        elif info == 'set_dnd':
                            opposites['dnd_on' if '(on)' in c else 'dnd_off'] += 1
                        elif info == 'set_wifi':
                            opposites['wifi_on' if '(on)' in c else 'wifi_off'] += 1
                        elif info == 'set_bluetooth':
                            opposites['bt_on' if '(on)' in c else 'bt_off'] += 1
                        elif info == 'lock_phone': opposites['lock'] += 1
                        elif info == 'unlock_phone': opposites['unlock'] += 1
                        elif info == 'scroll':
                            opposites['scroll_up' if '(up)' in c else 'scroll_dn'] += 1
                        elif info == 'answer_call': opposites['ans_call'] += 1
                        elif info == 'end_call': opposites['end_call'] += 1

                nu = norm(r['user'])
                if nu in seen_users:
                    prev_act = seen_users[nu][2]
                    tag = "OPPOSITE/CONFLICT" if prev_act != actions_str else "DUPLICATE"
                    dup_users.append((path, lineno, tag, r['user'], prev_act, actions_str))
                else:
                    seen_users[nu] = (path, lineno, actions_str)

                if test_exists and nu in test_set:
                    test_matches.append((path, lineno, r['user']))

    print(f"Total rows: {len(rows)}")
    print(f"Errors: {len(errors)}")
    for e in errors[:20]:
        print("  ERR:", e)

    print(f"\nTest file present: {test_exists} | Matches found: {len(test_matches)}")
    for m in test_matches[:10]:
        print("  TEST_MATCH:", m)

    print(f"\nDuplicate/conflict user sentences: {len(dup_users)}")
    for d in dup_users[:10]:
        print("  DUP:", d)

    print("\nCounts by kind:")
    for k in ('direct', 'indirect', 'ignore', 'ask', 'chat', 'multi_followup'):
        print(f"  {k:<16} {kind_counts[k]}")

    missing_tools = sorted(ALL_TOOLS - set(tool_counts.keys()))
    print(f"\nTools covered: {len(tool_counts)} / {len(ALL_TOOLS)} | Missing: {missing_tools}")
    for t in sorted(ALL_TOOLS):
        print(f"  {t:<22} {tool_counts[t]}")

    print("\nOpposite pairs (all rows):")
    for a, b in [('torch_on','torch_off'), ('vol_up','vol_dn'), ('bri_up','bri_dn'),
                 ('dnd_on','dnd_off'), ('wifi_on','wifi_off'), ('bt_on','bt_off'),
                 ('lock','unlock'), ('scroll_up','scroll_dn'), ('ans_call','end_call')]:
        print(f"  {a:<12} {opposites[a]:>3}  |  {b:<12} {opposites[b]:>3}")

    top_rep = reply_counts.most_common(5)
    print(f"\nUnique non-empty replies: {len(reply_counts)} | Most repeated: {top_rep}")
    return len(errors) == 0 and len(dup_users) == 0 and len(test_matches) == 0 and not missing_tools

if __name__ == '__main__':
    ok = validate_files(sys.argv[1:])
    sys.exit(0 if ok else 1)
