"""Create exact 270 train / 30 val split from pilot.csv (keeping multi-turn IDs intact)."""
import csv, json, os, random

random.seed(42)

sys_prompt = open(r'd:\N8N Automations\Jarvis\brain\spec\system_prompt.txt', encoding='utf-8').read().strip()
with open(r'd:\N8N Automations\Jarvis\brain\data\pilot.csv', encoding='utf-8', newline='') as f:
    rows = list(csv.DictReader(f))

# Group by id so multi_followup stays intact
groups = {}
for r in rows:
    groups.setdefault(r['id'], []).append(r)

# Pick single-turn groups per kind to total exactly 30 val rows
val_quota = {'direct': 16, 'indirect': 4, 'ignore': 5, 'ask': 2, 'chat': 3}
val_ids = set()
for k, q in val_quota.items():
    cands = [gid for gid, g in groups.items() if len(g) == 1 and g[0]['kind'] == k]
    random.shuffle(cands)
    val_ids.update(cands[:q])

train_rows, val_rows = [], []
for gid, g in groups.items():
    g.sort(key=lambda x: int(x['turn']))
    if gid in val_ids:
        val_rows.extend(g)
    else:
        train_rows.extend(g)

assert len(val_rows) == 30, f"Expected 30 val rows, got {len(val_rows)}"
assert len(train_rows) == 270, f"Expected 270 train rows, got {len(train_rows)}"

out_dir = r'd:\N8N Automations\Jarvis\brain\data'
def save_json(path, data):
    with open(path, 'w', encoding='utf-8') as f:
        json.dump(data, f, ensure_ascii=False, indent=2)

# Build conversations (for multi-turn, each turn sees prior turns in the same id)
def to_conv_records(selected_rows):
    by_id = {}
    for r in selected_rows:
        by_id.setdefault(r['id'], []).append(r)
    recs = []
    for gid, g in by_id.items():
        g.sort(key=lambda x: int(x['turn']))
        history = [{"role": "system", "content": sys_prompt}]
        for r in g:
            target = "ignore |" if r['actions'].strip() == 'ignore' else f"{r['actions'].strip()} | {r['reply'].strip()}"
            prompt_msgs = list(history) + [{"role": "user", "content": r['user'].strip()}]
            full_msgs = prompt_msgs + [{"role": "assistant", "content": target}]
            recs.append({
                "id": r['id'],
                "turn": int(r['turn']),
                "kind": r['kind'],
                "family": r['family'],
                "user": r['user'].strip(),
                "expected_actions": r['actions'].strip(),
                "expected_reply": r['reply'].strip(),
                "expected_line": target,
                "prompt_messages": prompt_msgs,
                "messages": full_msgs,
            })
            history = full_msgs
    return recs

train_recs = to_conv_records(train_rows)
val_recs = to_conv_records(val_rows)
save_json(os.path.join(out_dir, 'pilot_train.json'), train_recs)
save_json(os.path.join(out_dir, 'pilot_val.json'), val_recs)

import collections
print(f"Train: {len(train_recs)} rows | Val: {len(val_recs)} rows")
print("Val kinds:", dict(collections.Counter(r['kind'] for r in val_recs)))
print("Train kinds:", dict(collections.Counter(r['kind'] for r in train_recs)))
