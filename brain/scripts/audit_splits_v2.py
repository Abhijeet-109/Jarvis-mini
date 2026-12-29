import collections, json, random

base = r"D:\N8N Automations\Jarvis\brain\data\v2"
for s in ("train", "val", "test"):
    rs = [json.loads(l) for l in open(rf"{base}\jarvis_v2_{s}.jsonl", encoding="utf-8")]
    kc = dict(collections.Counter(r["kind"] for r in rs))
    lc = dict(collections.Counter(r["lang"] for r in rs))
    print(f"{s:5s} ({len(rs):5d}): {kc} | langs={lc}")

rs = [json.loads(l) for l in open(rf"{base}\jarvis_v2_train.jsonl", encoding="utf-8")]
print("\n--- 15 RANDOM TRAIN SAMPLES ---")
for r in random.Random(7).sample(rs, 15):
    print(f"[{r['kind']:14s} | {r['lang']:8s}] {r['user']!r} -> {r['actions']} | {r['reply']}")
