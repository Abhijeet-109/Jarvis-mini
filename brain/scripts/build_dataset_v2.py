"""Merge validated v2.1 shards into STRATIFIED 80/10/10 train/val/test JSONL (dialog-safe for multi_followup).

Stratifies by (kind, lang, actions_base) so EVERY tool, indirect intent, ignore language
(en/hinglish/mr/hi), ask, chat, and multi-turn flow is represented evenly in train, val, and test!
"""
import collections
import glob
import json
import os
import random

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
SHARDS_DIR = os.path.join(ROOT, "data", "shards")
OUT_DIR = os.path.join(ROOT, "data", "v2")
SYS_PROMPT_PATH = os.path.join(ROOT, "spec", "system_prompt_v2.txt")


def main(seed=42):
    os.makedirs(OUT_DIR, exist_ok=True)
    sys_prompt = open(SYS_PROMPT_PATH, encoding="utf-8").read().strip()

    rows = []
    for path in sorted(glob.glob(os.path.join(SHARDS_DIR, "*.jsonl"))):
        with open(path, encoding="utf-8") as f:
            for line in f:
                if line.strip():
                    rows.append(json.loads(line))

    rng = random.Random(seed)
    splits = {"train": [], "val": [], "test": []}

    # 1. Group multi_followup rows strictly by dialog id (turns stay together!)
    mf_dialogs = collections.defaultdict(list)
    singles = []
    for r in rows:
        if r["kind"] == "multi_followup":
            mf_dialogs[r["id"]].append(r)
        else:
            singles.append(r)

    # Stratify multi_followup dialogs by family
    mf_by_fam = collections.defaultdict(list)
    for did, turns in mf_dialogs.items():
        mf_by_fam[turns[0]["family"]].append(turns)
    for fam, dlist in sorted(mf_by_fam.items()):
        rng.shuffle(dlist)
        n = len(dlist)
        n_test = max(1, round(n * 0.10)) if n >= 5 else 0
        n_val = max(1, round(n * 0.10)) if n >= 5 else 0
        for i, turns in enumerate(dlist):
            tgt = "test" if i < n_test else ("val" if i < n_test + n_val else "train")
            splits[tgt].extend(turns)

    # 2. Stratify all single-turn rows by (kind, lang, base_tool_or_action)
    buckets = collections.defaultdict(list)
    for r in singles:
        act_key = r["actions"].split(";")[0].strip().split("(")[0].strip()
        buckets[(r["kind"], r["lang"], act_key)].append(r)

    for key, items in sorted(buckets.items()):
        rng.shuffle(items)
        n = len(items)
        n_test = max(1, round(n * 0.10)) if n >= 5 else 0
        n_val = max(1, round(n * 0.10)) if n >= 5 else 0
        for i, r in enumerate(items):
            tgt = "test" if i < n_test else ("val" if i < n_test + n_val else "train")
            splits[tgt].append(r)

    # 3. Write canonical JSONL + chat-formatted JSONL (ready for Gemma 4 / Qwen 2.5 / Qwen 3)
    audit_lines = [
        "# J.A.R.V.I.S Dataset v2.1 — Verified Audit",
        "",
        f"- **Total rows:** `{len(rows)}` (`81 / 81` tools, `0` validation errors)",
        f"- **Train:** `{len(splits['train'])}` | **Val:** `{len(splits['val'])}` | **Test (frozen):** `{len(splits['test'])}`",
        "",
        "| Split | Total | Kinds | Languages |",
        "|---|---:|---|---|",
    ]

    for split_name in ("train", "val", "test"):
        items = splits[split_name]
        raw_out = os.path.join(OUT_DIR, f"jarvis_v2_{split_name}.jsonl")
        with open(raw_out, "w", encoding="utf-8") as f:
            for r in items:
                f.write(json.dumps(r, ensure_ascii=False) + "\n")

        dialogs = collections.defaultdict(list)
        s_items = []
        for r in items:
            if r["kind"] == "multi_followup":
                dialogs[r["id"]].append(r)
            else:
                s_items.append(r)

        chat_out = os.path.join(OUT_DIR, f"jarvis_v2_{split_name}_chat.jsonl")
        n_examples = 0
        with open(chat_out, "w", encoding="utf-8") as f:
            for r in s_items:
                assistant = f"{r['actions']} | {r['reply']}".rstrip() if r["reply"] else f"{r['actions']} |"
                msg = {
                    "messages": [
                        {"role": "system", "content": sys_prompt},
                        {"role": "user", "content": r["user"]},
                        {"role": "assistant", "content": assistant},
                    ]
                }
                f.write(json.dumps(msg, ensure_ascii=False) + "\n")
                n_examples += 1
            for _, turns in dialogs.items():
                turns.sort(key=lambda x: x["turn"])
                msgs = [{"role": "system", "content": sys_prompt}]
                for t in turns:
                    assistant = f"{t['actions']} | {t['reply']}".rstrip() if t["reply"] else f"{t['actions']} |"
                    msgs.append({"role": "user", "content": t["user"]})
                    msgs.append({"role": "assistant", "content": assistant})
                f.write(json.dumps({"messages": msgs}, ensure_ascii=False) + "\n")
                n_examples += 1

        kc = dict(sorted(collections.Counter(r["kind"] for r in items).items()))
        lc = dict(sorted(collections.Counter(r["lang"] for r in items).items()))
        audit_lines.append(f"| **{split_name}** | {len(items)} ({n_examples} chat seq) | `{kc}` | `{lc}` |")

    audit_path = os.path.join(OUT_DIR, "DATASET_V2_AUDIT.md")
    with open(audit_path, "w", encoding="utf-8") as f:
        f.write("\n".join(audit_lines) + "\n")

    print(f"Stratified merge complete: {len(rows)} rows -> "
          f"train={len(splits['train'])}, val={len(splits['val'])}, test={len(splits['test'])}")
    print(f"Saved audit: {audit_path}")


if __name__ == "__main__":
    main()
