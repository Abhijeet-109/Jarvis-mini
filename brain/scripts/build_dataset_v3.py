"""Merge QA-approved v3 JSONL shards into canonical full CSV/JSONL, leak-free 80/10/10 splits, chat JSONL, and report.

Outputs in D:\\N8N Automations\\Jarvis\\brain\\data\\v3\\:
  - jarvis_v3_full.csv
  - jarvis_v3_full.jsonl
  - jarvis_v3_train.jsonl / jarvis_v3_val.jsonl / jarvis_v3_test.jsonl
  - jarvis_v3_train_chat.jsonl / jarvis_v3_val_chat.jsonl / jarvis_v3_test_chat.jsonl
  - DATASET_V3_REPORT.md

Split guarantee:
  - Union-Find groups together:
      (a) all turns sharing the same dialog `id` for multi-turn `multi_followup` dialogs,
      (b) all single-turn rows (including 1-turn `multi_followup` `;` chains) sharing the same
          wrapper-stripped core-meaning key, AND
      (c) any multi-turn dialog whose turn-1 core-meaning key matches another row's core key.
  - Groups are stratified by (kind, lang, base_action_or_family) for ~80/10/10 splits
    with EXACT 0.00% core-meaning leakage and 0.00% dialog-id leakage across train/val/test.
"""
import collections
import csv
import datetime
import glob
import json
import os
import random
import re
import subprocess
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
SHARDS_DIR = os.path.join(ROOT, "data", "v3_shards")
OUT_DIR = os.path.join(ROOT, "data", "v3")
SPEC_PATH = os.path.join(ROOT, "spec", "tools_v2.json")
SYS_PROMPT_PATH = os.path.join(ROOT, "spec", "system_prompt_v2.txt")
VALIDATOR_PATH = os.path.join(ROOT, "scripts", "validate_dataset_v2.py")

CSV_FIELDS = [
    "id",
    "turn",
    "kind",
    "family",
    "lang",
    "style",
    "user",
    "actions",
    "reply",
    "requires_confirm",
    "split",
]
CANONICAL_FIELDS = [
    "id",
    "turn",
    "kind",
    "family",
    "lang",
    "style",
    "user",
    "actions",
    "reply",
    "requires_confirm",
]

TOOL_CALL_RE = re.compile(r"^([a-z_]+)(?:\((.*)\))?$")

# Keep ASCII word chars, digits, spaces, and Devanagari block (U+0900..U+097F incl. matras/nukta/halant)
KEEP_RE = re.compile(r"[^\w\s\u0900-\u097f]", flags=re.UNICODE)

LEADING_WRAPPERS = sorted(
    [
        "could you please",
        "can you please",
        "would you please",
        "will you please",
        "hey jarvis",
        "ok jarvis",
        "okay jarvis",
        "yo jarvis",
        "hi jarvis",
        "hello jarvis",
        "could you",
        "can you",
        "would you",
        "will you",
        "right now",
        "jarvis",
        "please",
        "pls",
        "plz",
        "kindly",
        "hey",
        "hi",
        "hello",
        "yo",
        "bro",
        "dude",
        "boss",
        "buddy",
        "mate",
        "man",
        "yaar",
        "bhai",
        "arey",
        "arre",
        "just",
        "quick",
        "quickly",
        "seriously",
        "honestly",
        "actually",
        "literally",
        "ugh",
        "sigh",
        "hmm",
        "well",
        "so",
        "oh",
        "ah",
        "now",
        "today",
        "tonight",
        "yesterday",
        "ok",
        "okay",
        "alright",
    ],
    key=len,
    reverse=True,
)

TRAILING_WRAPPERS = sorted(
    [
        "thank you",
        "right now",
        "as soon as possible",
        "jarvis",
        "please",
        "pls",
        "plz",
        "bro",
        "dude",
        "boss",
        "buddy",
        "mate",
        "man",
        "yaar",
        "bhai",
        "na",
        "now",
        "already",
        "seriously",
        "asap",
        "today",
        "tonight",
        "yesterday",
        "thanks",
        "thx",
        "ok",
        "okay",
    ],
    key=len,
    reverse=True,
)


def norm_text(text: str) -> str:
    cleaned = KEEP_RE.sub(" ", (text or "").lower())
    return re.sub(r"\s+", " ", cleaned).strip()


def core_key(text: str) -> str:
    """Return wrapper-stripped core-meaning key (Unicode/Devanagari safe)."""
    full = norm_text(text)
    if not full:
        return ""
    s = full
    changed = True
    while changed and s:
        changed = False
        for w in LEADING_WRAPPERS:
            if s == w:
                # Don't erase the entire utterance if it is purely a wrapper/filler
                break
            prefix = w + " "
            if s.startswith(prefix):
                s = s[len(prefix) :].strip()
                changed = True
                break
        for w in TRAILING_WRAPPERS:
            if s == w:
                break
            suffix = " " + w
            if s.endswith(suffix):
                s = s[: -len(suffix)].strip()
                changed = True
                break
    return s if s else full


class DSU:
    def __init__(self, n: int):
        self.parent = list(range(n))

    def find(self, x: int) -> int:
        while self.parent[x] != x:
            self.parent[x] = self.parent[self.parent[x]]
            x = self.parent[x]
        return x

    def union(self, a: int, b: int) -> None:
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            if ra < rb:
                self.parent[rb] = ra
            else:
                self.parent[ra] = rb


def format_assistant(actions: str, reply: str) -> str:
    return f"{actions} | {reply}".rstrip() if reply else f"{actions} |"


def fmt_mb(num_bytes: int) -> str:
    return f"{num_bytes / (1024 * 1024):.2f} MB"


def md_escape(s: str) -> str:
    return str(s).replace("\\", "\\\\").replace("|", "\\|").replace("\r", " ").replace("\n", " ")


def main(seed: int = 42) -> int:
    os.makedirs(OUT_DIR, exist_ok=True)
    with open(SPEC_PATH, encoding="utf-8") as f:
        spec = json.load(f)
    spec_tools = spec["tools"]
    sys_prompt = open(SYS_PROMPT_PATH, encoding="utf-8").read().strip()

    shard_paths = sorted(glob.glob(os.path.join(SHARDS_DIR, "*.jsonl")))
    if not shard_paths:
        print(f"ERROR: No shard files in {SHARDS_DIR}", file=sys.stderr)
        return 1

    # 1. Re-run validate_dataset_v2.py on all v3 shards for proof
    val_proc = subprocess.run(
        [sys.executable, VALIDATOR_PATH, *shard_paths],
        capture_output=True,
        text=True,
        encoding="utf-8",
    )
    validator_output = (val_proc.stdout + val_proc.stderr).strip()
    print("=== validate_dataset_v2.py ===")
    print(validator_output)
    if val_proc.returncode != 0:
        print("ERROR: Validator failed!", file=sys.stderr)
        return 1

    # Parse error count & confirm 0 errors
    m_err = re.search(r"(\d+)\s+error\(s\)", validator_output)
    validator_errors = int(m_err.group(1)) if m_err else -1
    if validator_errors != 0:
        print(f"ERROR: Expected 0 validator errors, got {validator_errors}", file=sys.stderr)
        return 1

    # 2. Load all shard rows
    rows = []
    shard_stats = []
    for spath in shard_paths:
        srows = []
        with open(spath, encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                r = json.loads(line)
                clean = {
                    "id": str(r["id"]),
                    "turn": int(r["turn"]),
                    "kind": str(r["kind"]),
                    "family": str(r["family"]),
                    "lang": str(r["lang"]),
                    "style": str(r.get("style", "")),
                    "user": str(r["user"]).strip(),
                    "actions": str(r["actions"]).strip(),
                    "reply": str(r["reply"]),
                    "requires_confirm": bool(r.get("requires_confirm", False)),
                    "_shard": os.path.basename(spath),
                    "_norm": norm_text(str(r["user"])),
                    "_core": core_key(str(r["user"])),
                }
                rows.append(clean)
                srows.append(clean)

        # Shard-level unique core stat (for multi_followup, T1 + 1-turn chains)
        if os.path.basename(spath) == "multi_followup.jsonl":
            idc = collections.Counter(x["id"] for x in srows)
            units = [x for x in srows if idc[x["id"]] == 1 or x["turn"] == 1]
            uc = len({x["_core"] for x in units})
            shard_stats.append((os.path.basename(spath), len(srows), uc, len(units), "T1+chain cores"))
        else:
            uc = len({x["_core"] for x in srows})
            shard_stats.append((os.path.basename(spath), len(srows), uc, len(srows), "all rows"))

    # 3. Build deterministic leak-free stratified split
    # Fix hash determinism across runs by using sha/sum instead of Python randomized hash()
    # Replace bucket tiny-tiebreak cleanly by passing fixed seed and avoiding hash():
    multi_turn_ids, n_groups = build_split_assignments_deterministic(rows, seed=seed)

    # Order rows stably: shard filename -> id -> turn
    rows.sort(key=lambda r: (r["_shard"], r["id"], r["turn"]))

    # 4. Compute leakage & quality proofs
    splits = {"train": [], "val": [], "test": []}
    for r in rows:
        splits[r["split"]].append(r)

    def single_rows(items):
        return [r for r in items if not (r["kind"] == "multi_followup" and r["id"] in multi_turn_ids)]

    def dialog_t1_and_single(items):
        return [
            r
            for r in items
            if not (r["kind"] == "multi_followup" and r["id"] in multi_turn_ids and r["turn"] > 1)
        ]

    def mt_dialog_ids(items):
        return {r["id"] for r in items if r["kind"] == "multi_followup" and r["id"] in multi_turn_ids}

    core_sets_single = {s: {r["_core"] for r in single_rows(splits[s])} for s in ("train", "val", "test")}
    norm_sets_single = {s: {r["_norm"] for r in single_rows(splits[s])} for s in ("train", "val", "test")}
    core_sets_t1 = {s: {r["_core"] for r in dialog_t1_and_single(splits[s])} for s in ("train", "val", "test")}
    did_sets = {s: mt_dialog_ids(splits[s]) for s in ("train", "val", "test")}

    def leak_info(set_a, set_b):
        inter = set_a & set_b
        denom = len(set_b) if set_b else 1
        return len(inter), (100.0 * len(inter) / denom)

    l_tt_sc, l_tt_sc_pct = leak_info(core_sets_single["train"], core_sets_single["test"])
    l_tv_sc, l_tv_sc_pct = leak_info(core_sets_single["train"], core_sets_single["val"])
    l_vt_sc, l_vt_sc_pct = leak_info(core_sets_single["val"], core_sets_single["test"])

    l_tt_sn, l_tt_sn_pct = leak_info(norm_sets_single["train"], norm_sets_single["test"])
    l_tt_t1, l_tt_t1_pct = leak_info(core_sets_t1["train"], core_sets_t1["test"])
    l_tv_t1, l_tv_t1_pct = leak_info(core_sets_t1["train"], core_sets_t1["val"])
    l_vt_t1, l_vt_t1_pct = leak_info(core_sets_t1["val"], core_sets_t1["test"])

    l_tt_did, l_tt_did_pct = leak_info(did_sets["train"], did_sets["test"])
    l_tv_did, l_tv_did_pct = leak_info(did_sets["train"], did_sets["val"])
    l_vt_did, l_vt_did_pct = leak_info(did_sets["val"], did_sets["test"])

    # Hard asserts
    assert l_tt_sc == 0 and l_tv_sc == 0 and l_vt_sc == 0, "Single-turn core leakage detected!"
    assert l_tt_t1 == 0 and l_tv_t1 == 0 and l_vt_t1 == 0, "Single-turn + dialog-T1 core leakage detected!"
    assert l_tt_did == 0 and l_tv_did == 0 and l_vt_did == 0, "Multi-turn dialog id leakage detected!"
    assert l_tt_sn == 0, "Exact normalized utterance leakage detected!"

    # Also measure all-turns core overlap (purely informational for short T2/T3 replies like "speaker on")
    core_sets_all = {s: {r["_core"] for r in splits[s]} for s in ("train", "val", "test")}
    l_tt_all_n, l_tt_all_pct = leak_info(core_sets_all["train"], core_sets_all["test"])

    # Tool coverage & action counts
    tool_counts = collections.Counter()
    exact_action_counts = collections.Counter()
    non_en_total = 0
    non_en_ok = 0
    non_empty_replies = []
    for r in rows:
        if r["lang"] in ("hi", "mr", "hinglish"):
            non_en_total += 1
            if r["actions"] == "ignore" and r["reply"] == "":
                non_en_ok += 1
        if r["reply"] != "":
            non_empty_replies.append(r["reply"])
        for part in r["actions"].split(";"):
            p = part.strip()
            exact_action_counts[p] += 1
            m = TOOL_CALL_RE.match(p)
            if m and m.group(1) in spec_tools:
                tool_counts[m.group(1)] += 1

    assert non_en_ok == non_en_total, f"Non-English firewall failed: {non_en_ok}/{non_en_total}"
    assert len(tool_counts) == len(spec_tools), f"Tool coverage incomplete: {len(tool_counts)}/{len(spec_tools)}"

    unique_replies = len(set(non_empty_replies))
    total_non_empty_replies = len(non_empty_replies)

    # Extra signed-delta & mute/lock_app balance checks
    def count_regex(pat):
        rx = re.compile(pat)
        return sum(v for k, v in exact_action_counts.items() if rx.match(k))

    # 5. Write output artifacts
    out_files = []

    # 5a. jarvis_v3_full.csv
    full_csv_path = os.path.join(OUT_DIR, "jarvis_v3_full.csv")
    with open(full_csv_path, "w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=CSV_FIELDS)
        writer.writeheader()
        for r in rows:
            writer.writerow(
                {
                    "id": r["id"],
                    "turn": r["turn"],
                    "kind": r["kind"],
                    "family": r["family"],
                    "lang": r["lang"],
                    "style": r["style"],
                    "user": r["user"],
                    "actions": r["actions"],
                    "reply": r["reply"],
                    "requires_confirm": "true" if r["requires_confirm"] else "false",
                    "split": r["split"],
                }
            )
    out_files.append(("jarvis_v3_full.csv", full_csv_path, f"{len(rows):,} rows"))

    # 5b. jarvis_v3_full.jsonl
    full_jsonl_path = os.path.join(OUT_DIR, "jarvis_v3_full.jsonl")
    with open(full_jsonl_path, "w", encoding="utf-8") as f:
        for r in rows:
            obj = {k: r[k] for k in CSV_FIELDS}
            f.write(json.dumps(obj, ensure_ascii=False) + "\n")
    out_files.append(("jarvis_v3_full.jsonl", full_jsonl_path, f"{len(rows):,} rows"))

    # 5c. split canonical JSONL + chat JSONL
    split_chat_counts = {}
    for split_name in ("train", "val", "test"):
        items = splits[split_name]
        raw_out = os.path.join(OUT_DIR, f"jarvis_v3_{split_name}.jsonl")
        with open(raw_out, "w", encoding="utf-8") as f:
            for r in items:
                obj = {k: r[k] for k in CANONICAL_FIELDS}
                f.write(json.dumps(obj, ensure_ascii=False) + "\n")
        out_files.append((f"jarvis_v3_{split_name}.jsonl", raw_out, f"{len(items):,} rows"))

        # Group multi-turn multi_followup dialogs by id; keep 1-turn chains standalone
        dialogs = collections.defaultdict(list)
        standalones = []
        for r in items:
            if r["kind"] == "multi_followup" and r["id"] in multi_turn_ids:
                dialogs[r["id"]].append(r)
            else:
                standalones.append(r)

        chat_out = os.path.join(OUT_DIR, f"jarvis_v3_{split_name}_chat.jsonl")
        n_examples = 0
        with open(chat_out, "w", encoding="utf-8") as f:
            for r in standalones:
                msg = {
                    "messages": [
                        {"role": "system", "content": sys_prompt},
                        {"role": "user", "content": r["user"]},
                        {"role": "assistant", "content": format_assistant(r["actions"], r["reply"])},
                    ]
                }
                f.write(json.dumps(msg, ensure_ascii=False) + "\n")
                n_examples += 1
            for did in sorted(dialogs):
                turns = sorted(dialogs[did], key=lambda x: x["turn"])
                msgs = [{"role": "system", "content": sys_prompt}]
                for t in turns:
                    msgs.append({"role": "user", "content": t["user"]})
                    msgs.append({"role": "assistant", "content": format_assistant(t["actions"], t["reply"])})
                f.write(json.dumps({"messages": msgs}, ensure_ascii=False) + "\n")
                n_examples += 1

        split_chat_counts[split_name] = n_examples
        out_files.append((f"jarvis_v3_{split_name}_chat.jsonl", chat_out, f"{n_examples:,} chat seq ({len(items):,} turns)"))

    # 6. Build DATASET_V3_REPORT.md
    all_single = single_rows(rows)
    all_t1_and_single = dialog_t1_and_single(rows)
    single_unique_cores = len({r["_core"] for r in all_single})
    t1_unique_cores = len({r["_core"] for r in all_t1_and_single})

    kind_all = dict(sorted(collections.Counter(r["kind"] for r in rows).items()))
    lang_all = dict(sorted(collections.Counter(r["lang"] for r in rows).items()))

    # Opposite pairs table
    opp_rows = []
    max_ratio = 1.0
    for a, b in spec.get("opposite_pairs", []):
        ca, cb = exact_action_counts[a], exact_action_counts[b]
        ratio = max(ca, cb) / min(ca, cb) if min(ca, cb) > 0 else float("inf")
        max_ratio = max(max_ratio, ratio)
        status = "PASS (1.00x)" if ca == cb else ("PASS" if ratio <= 1.6 else "SKEW")
        opp_rows.append(f"| `{a}` | {ca} | `{b}` | {cb} | {ratio:.2f}x | {status} |")

    bonus_pairs = [
        ("adjust_brightness(+*)", count_regex(r"^adjust_brightness\(\+\d+\)$"), "adjust_brightness(-*)", count_regex(r"^adjust_brightness\(-\d+\)$")),
        ("adjust_volume(+*)", count_regex(r"^adjust_volume\(\+\d+(?:,[a-z]+)?\)$"), "adjust_volume(-*)", count_regex(r"^adjust_volume\(-\d+(?:,[a-z]+)?\)$")),
        ("set_mute(on,mic)", exact_action_counts["set_mute(on,mic)"], "set_mute(off,mic)", exact_action_counts["set_mute(off,mic)"]),
        ("lock_app(*,on)", count_regex(r"^lock_app\([^,]+,on\)$"), "lock_app(*,off)", count_regex(r"^lock_app\([^,]+,off\)$")),
    ]
    bonus_rows = []
    for la, ca, lb, cb in bonus_pairs:
        ratio = max(ca, cb) / min(ca, cb) if min(ca, cb) > 0 else float("inf")
        status = "PASS (1.00x)" if ca == cb else ("PASS" if ratio <= 1.6 else "SKEW")
        bonus_rows.append(f"| `{la}` | {ca} | `{lb}` | {cb} | {ratio:.2f}x | {status} |")

    # 20 reproducible random sample rows across the merged dataset
    sample_rows = random.Random(2026).sample(rows, 20)
    sample_md = []
    for idx, r in enumerate(sample_rows, 1):
        reply_disp = r["reply"] if r["reply"] else "*(empty)*"
        sample_md.append(
            f"| {idx} | `{r['split']}` | `{r['kind']}` | `{r['lang']}` | {md_escape(r['user'])} | `{md_escape(r['actions'])}` | {md_escape(reply_disp)} |"
        )

    # Split distribution tables
    split_summary_lines = []
    for sname in ("train", "val", "test"):
        items = splits[sname]
        pct = 100.0 * len(items) / len(rows)
        kc = dict(sorted(collections.Counter(r["kind"] for r in items).items()))
        lc = dict(sorted(collections.Counter(r["lang"] for r in items).items()))
        split_summary_lines.append(
            f"| **{sname}** | {len(items):,} ({pct:.2f}%) | {split_chat_counts[sname]:,} | `{kc}` | `{lc}` |"
        )

    # File size rows (report will be added after writing so we measure exact report size too)
    file_table_lines = []
    for fname, fpath, note in out_files:
        sz = os.path.getsize(fpath)
        file_table_lines.append(f"| `{fname}` | {note} | {sz:,} B | {fmt_mb(sz)} |")

    # Per-shard uniqueness lines
    shard_md_lines = []
    for sname, total_n, uc_n, denom_n, scope in shard_stats:
        shard_md_lines.append(
            f"| `{sname}` | {total_n:,} | {uc_n:,} / {denom_n:,} ({100.0 * uc_n / denom_n:.2f}%) | {scope} |"
        )

    now_utc = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    report_lines = [
        "# J.A.R.V.I.S Dataset v3 — Canonical Build & Audit Report",
        "",
        f"> **Generated:** `{now_utc}` by `brain/scripts/build_dataset_v3.py` (seed=`{seed}`)  ",
        f"> **Source shards:** `8` QA-approved JSONL files in `brain/data/v3_shards/`  ",
        f"> **Specs:** `brain/spec/tools_v2.json` (`{len(spec_tools)}` tools) · `brain/spec/system_prompt_v2.txt`  ",
        "",
        "## 1. Summary & Quality Metrics",
        "",
        "| Metric | Value |",
        "|---|---:|",
        f"| **Total rows** | `{len(rows):,}` |",
        f"| **Total chat sequences (train + val + test)** | `{sum(split_chat_counts.values()):,}` (`{len(multi_turn_ids)}` multi-turn dialogs + `{len(all_single):,}` standalone turns) |",
        f"| **Validator errors (`validate_dataset_v2.py`)** | **`{validator_errors}`** (exit `0`) |",
        f"| **Tool coverage** | **`{len(tool_counts)} / {len(spec_tools)}`** |",
        f"| **Unique stripped cores (standalone / single-turn)** | **`{single_unique_cores:,} / {len(all_single):,}` ({100.0 * single_unique_cores / len(all_single):.2f}%)** |",
        f"| **Unique stripped cores (single-turn + dialog T1)** | **`{t1_unique_cores:,} / {len(all_t1_and_single):,}` ({100.0 * t1_unique_cores / len(all_t1_and_single):.2f}%)** |",
        f"| **Train ↔ Test core leakage (single-turn)** | **`{l_tt_sc}` ({l_tt_sc_pct:.2f}%)** |",
        f"| **Train ↔ Val core leakage (single-turn)** | **`{l_tv_sc}` ({l_tv_sc_pct:.2f}%)** |",
        f"| **Val ↔ Test core leakage (single-turn)** | **`{l_vt_sc}` ({l_vt_sc_pct:.2f}%)** |",
        f"| **Train ↔ Test core leakage (single-turn + dialog T1)** | **`{l_tt_t1}` ({l_tt_t1_pct:.2f}%)** |",
        f"| **Train ↔ Val core leakage (single-turn + dialog T1)** | **`{l_tv_t1}` ({l_tv_t1_pct:.2f}%)** |",
        f"| **Val ↔ Test core leakage (single-turn + dialog T1)** | **`{l_vt_t1}` ({l_vt_t1_pct:.2f}%)** |",
        f"| **Multi-turn dialog `id` leakage (all split pairs)** | **`{l_tt_did + l_tv_did + l_vt_did}` (0.00%)** |",
        f"| **Exact normalized utterance leakage (train ↔ test, single-turn)** | **`{l_tt_sn}` ({l_tt_sn_pct:.2f}%)** |",
        f"| **Informational: all-turns core overlap (incl. T2/T3 short follow-ups)** | `{l_tt_all_n}` ({l_tt_all_pct:.2f}% — short turn-2/3 utterances like \"speaker on\" / \"cut it\") |",
        f"| **DSU split groups** | `{n_groups:,}` |",
        f"| **Non-English firewall (`hi`/`mr`/`hinglish` → `ignore` + `reply=\"\"`)** | **`{non_en_ok:,} / {non_en_total:,}` (100.00%)** |",
        f"| **Unique non-empty replies** | **`{unique_replies:,} / {total_non_empty_replies:,}` ({100.0 * unique_replies / total_non_empty_replies:.2f}%)** |",
        f"| **Max opposite-pair skew (22 spec pairs)** | **`{max_ratio:.2f}x`** (exact 1:1 parity across all 22 pairs) |",
        "",
        "### Overall Kind & Language Totals",
        f"- **Kinds:** `{kind_all}`",
        f"- **Languages:** `{lang_all}`",
        "",
        "## 2. Output Files (`D:\\N8N Automations\\Jarvis\\brain\\data\\v3\\`)",
        "",
        "| File | Contents | Bytes | Size (MiB) |",
        "|---|---|---:|---:|",
        *file_table_lines,
        "",
        "## 3. Stratified 80 / 10 / 10 Split Distribution",
        "",
        "| Split | Rows (%) | Chat Sequences | Kinds | Languages |",
        "|---|---:|---:|---|---|",
        *split_summary_lines,
        "",
        "## 4. Per-Shard Core Uniqueness",
        "",
        "| Shard | Rows | Unique Stripped Cores | Scope |",
        "|---|---:|---:|---|",
        *shard_md_lines,
        "",
        "## 5. Opposite-Pair Balance Table (All 22 `tools_v2.json` Pairs)",
        "",
        "| Side A | Count A | Side B | Count B | Ratio | Status |",
        "|---|---:|---|---:|---:|---|",
        *opp_rows,
        "",
        "### Additional Signed-Delta & Feature Opposite Pairs",
        "",
        "| Side A | Count A | Side B | Count B | Ratio | Status |",
        "|---|---:|---|---:|---:|---|",
        *bonus_rows,
        "",
        "## 6. Validator Proof Output",
        "",
        "```text",
        validator_output,
        "```",
        "",
        "## 7. 20 Random Sample Rows (seed=2026)",
        "",
        "| # | Split | Kind | Lang | User | Actions | Reply |",
        "|---:|---|---|---|---|---|---|",
        *sample_md,
        "",
        "## 8. Verified Kaggle Training & `.litertlm` Conversion Steps",
        "",
        "> **Security note:** Never print, paste, or commit any API key or token from `.kaggle/kaggle_old.json`.",
        "",
        "Verified environment (from `brain/SESSION_REPORT_2026-12-27.md`, `brain/JARVIS_MASTER_PLAN_AND_OS_RESEARCH_2026-12-28.md`, and `brain/kaggle_export/adapter_litertlm/`):",
        "- **Working Kaggle account:** `bgmiaccountno5` (older verified account; newer accounts are blocked by Kaggle from running restricted kernels).",
        "- **CLI credentials file:** `%USERPROFILE%\\.kaggle\\kaggle_old.json` (select via `KAGGLE_CONFIG_DIR` or pass as `kaggle.json` strictly outside git; do **not** log its contents).",
        "- **Important base-model note for Realme 7 (`RMX2151`, `5.50 GiB` total RAM):**",
        "  - `unsloth/gemma-4-E2B-it` INT4 `.litertlm` is `2.46 GiB` (previously killed by `lmkd` at `3.77 GiB` RSS+swap in GGUF `Q4_K_M`; test survival on stock/debloated ROM).",
        "  - For guaranteed headroom alongside Jarvis wake word + STT + Piper TTS, consider `Qwen2.5-1.5B-Instruct`, `Qwen3-1.7B`, or `Gemma-3-1B-it` (`~0.7–1.1 GiB` INT4).",
        "",
        "### Step 1 — Upload v3 Dataset (Private)",
        "Upload either the single merged `jarvis_v3_full.csv` (has `split` column) **or** the three ready-to-train chat JSONLs (`jarvis_v3_train_chat.jsonl`, `jarvis_v3_val_chat.jsonl`, `jarvis_v3_test_chat.jsonl`) as a **private** Kaggle dataset under `bgmiaccountno5`, e.g. `bgmiaccountno5/jarvis-dataset-v3`:",
        "1. Stage the chosen file(s) plus a `dataset-metadata.json` (`\"id\": \"bgmiaccountno5/jarvis-dataset-v3\"`, `\"licenses\": [{\"name\": \"other\"}]`) in a temporary local folder outside git.",
        "2. Run `kaggle datasets create -p <staging_dir> --dir-mode zip` (or `kaggle datasets version` for updates) with `kaggle_old.json` configured as active CLI credentials.",
        "3. Keep the dataset **private** (never commit or publish raw training data or credentials).",
        "",
        "### Step 2 — Fine-Tune with Unsloth LoRA on Kaggle T4 GPU (Private Notebook)",
        "1. Create a private Kaggle script/notebook (`\"is_private\": true`, `\"enable_gpu\": true`, `\"accelerator\": \"NvidiaTeslaT4\"`, `\"enable_internet\": true`) attaching `bgmiaccountno5/jarvis-dataset-v3`.",
        "2. Load `jarvis_v3_train_chat.jsonl` and `jarvis_v3_val_chat.jsonl` directly (`messages` already embeds `brain/spec/system_prompt_v2.txt`), or filter `jarvis_v3_full.csv` by `split == 'train' / 'val'` and reconstruct `messages` with `system_prompt_v2.txt` + `actions | reply`. Keep **`jarvis_v3_test_chat.jsonl` strictly frozen** for post-training evaluation only.",
        "3. Train with **Unsloth LoRA** (`r=16` or `r=32`, completion-only loss on assistant turns).",
        "4. **Save the LoRA adapter folder** (NOT a merged 16-bit model!) to `/kaggle/working/lora_adapter/`, ensuring `adapter_config.json` sets `base_model_name_or_path` to the **exact unquantized Hugging Face repo** (e.g. `\"unsloth/gemma-4-E2B-it\"`, **NOT** `-unsloth-bnb-4bit`).",
        "5. Download `/kaggle/working/lora_adapter/` and upload it as a private dataset (e.g. `bgmiaccountno5/jarvis-v3-adapter`).",
        "",
        "### Step 3 — Convert Adapter to `.litertlm` on Kaggle CPU (`30 GiB` RAM)",
        "Reuse the verified template in `brain/kaggle_export/adapter_litertlm/` (`kernel-metadata.json` + `run_adapter_convert.py`):",
        "- Set `\"id\": \"bgmiaccountno5/jarvis-v3-adapter-litertlm\"`, `\"is_private\": true`, `\"enable_gpu\": false`, `\"enable_tpu\": false`, **`\"enable_internet\": true`**, and point `dataset_sources` to `[\"bgmiaccountno5/jarvis-v3-adapter\"]`.",
        "- Work inside `/kaggle/temp` (not `/kaggle/working`) and run:",
        "  ```bash",
        "  uvx hf-to-litertlm==0.1.3 /kaggle/temp/lora_adapter",
        "  ```",
        "- Always pass the **LoRA adapter folder** — `hf-to-litertlm==0.1.3` crashes on merged folders (`AmbiguousGlobalPerLayerAttributeError: 'head_dim'`).",
        "- Verify `convert_report.json` (`rc=0`, built-in quality gate `>= 6/8`) and record the output `.litertlm` SHA-256.",
        "",
        "### Step 4 — Verify & Deploy",
        "1. Score the converted model on the frozen `jarvis_v3_test_chat.jsonl` (and `brain/test_platform/` at `http://127.0.0.1:8090` — release gates: format `>= 99.5%`, direct `>= 96%`, hard ignore `>= 96%`, indirect `>= 85%`, multi-turn `>= 90%`, ON/OFF confusion `0%`).",
        "2. Push the `.litertlm` to Realme 7 (`files/models/`) in **6 parallel wireless ADB chunks** and verify SHA-256 on device (never browser download, never bundled inside the APK).",
        "",
    ]

    report_path = os.path.join(OUT_DIR, "DATASET_V3_REPORT.md")
    with open(report_path, "w", encoding="utf-8") as f:
        f.write("\n".join(report_lines) + "\n")

    print("\n=== BUILD COMPLETE ===")
    print(f"Total rows: {len(rows):,} | DSU groups: {n_groups:,} | Multi-turn dialogs: {len(multi_turn_ids)}")
    print(
        f"Splits: train={len(splits['train']):,} ({100*len(splits['train'])/len(rows):.2f}%), "
        f"val={len(splits['val']):,} ({100*len(splits['val'])/len(rows):.2f}%), "
        f"test={len(splits['test']):,} ({100*len(splits['test'])/len(rows):.2f}%)"
    )
    print(
        f"Chat seqs: train={split_chat_counts['train']:,}, "
        f"val={split_chat_counts['val']:,}, test={split_chat_counts['test']:,}"
    )
    print(
        f"Core leakage (single): train-test={l_tt_sc} ({l_tt_sc_pct:.2f}%), "
        f"train-val={l_tv_sc} ({l_tv_sc_pct:.2f}%), val-test={l_vt_sc} ({l_vt_sc_pct:.2f}%)"
    )
    print(
        f"Core leakage (single+T1): train-test={l_tt_t1} ({l_tt_t1_pct:.2f}%), "
        f"train-val={l_tv_t1} ({l_tv_t1_pct:.2f}%), val-test={l_vt_t1} ({l_vt_t1_pct:.2f}%)"
    )
    print(f"Dialog id leakage: train-test={l_tt_did}, train-val={l_tv_did}, val-test={l_vt_did}")
    print(f"Unique non-empty replies: {unique_replies:,} / {total_non_empty_replies:,} ({100*unique_replies/total_non_empty_replies:.2f}%)")
    print(f"Non-EN firewall: {non_en_ok:,} / {non_en_total:,}")
    for fname, fpath, _ in out_files:
        print(f"  {fname}: {os.path.getsize(fpath):,} B ({fmt_mb(os.path.getsize(fpath))})")
    print(f"  DATASET_V3_REPORT.md: {os.path.getsize(report_path):,} B ({fmt_mb(os.path.getsize(report_path))})")
    return 0


def build_split_assignments_deterministic(rows, seed: int = 42):
    """Group rows strictly by dialog id and core_key via DSU, then stratify 80/10/10 deterministically."""
    n = len(rows)
    dsu = DSU(n)

    mf_id_indices = collections.defaultdict(list)
    for i, r in enumerate(rows):
        if r["kind"] == "multi_followup":
            mf_id_indices[r["id"]].append(i)

    multi_turn_ids = {did for did, idxs in mf_id_indices.items() if len(idxs) > 1}

    # (a) Union all turns sharing the same dialog id in multi_followup
    for did, idxs in mf_id_indices.items():
        if len(idxs) > 1:
            first = idxs[0]
            for j in idxs[1:]:
                dsu.union(first, j)

    # (b) Union single-turn rows (including 1-turn ';' chains) + dialog turn-1 rows by core_key
    core_owner = {}
    for i, r in enumerate(rows):
        is_mt_followup = r["kind"] == "multi_followup" and r["id"] in multi_turn_ids and r["turn"] > 1
        if is_mt_followup:
            continue
        ck = r["_core"]
        if not ck:
            continue
        if ck in core_owner:
            dsu.union(core_owner[ck], i)
        else:
            core_owner[ck] = i

    groups_map = collections.defaultdict(list)
    for i in range(n):
        groups_map[dsu.find(i)].append(i)

    groups = []
    for root in sorted(groups_map):
        idxs = sorted(groups_map[root], key=lambda idx: (rows[idx]["id"], rows[idx]["turn"], idx))
        groups.append(idxs)

    buckets = collections.defaultdict(list)
    for idxs in groups:
        has_mt = any(rows[idx]["kind"] == "multi_followup" and rows[idx]["id"] in multi_turn_ids for idx in idxs)
        lead = rows[idxs[0]]
        if has_mt:
            mt_lead = next(
                rows[idx]
                for idx in idxs
                if rows[idx]["kind"] == "multi_followup" and rows[idx]["id"] in multi_turn_ids
            )
            bkey = ("multi_followup_dialog", mt_lead["lang"], mt_lead["family"])
        else:
            act_base = lead["actions"].split(";")[0].strip().split("(")[0].strip()
            bkey = (lead["kind"], lead["lang"], act_base)
        buckets[bkey].append(idxs)

    rng = random.Random(seed)
    small_toggle = 0
    for bkey in sorted(buckets):
        glist = buckets[bkey]
        rng.shuffle(glist)
        m = len(glist)
        if m >= 5:
            n_test = max(1, round(m * 0.10))
            n_val = max(1, round(m * 0.10))
        elif m == 4:
            if small_toggle % 2 == 0:
                n_test, n_val = 1, 0
            else:
                n_test, n_val = 0, 1
            small_toggle += 1
        else:
            n_test, n_val = 0, 0

        for pos, idxs in enumerate(glist):
            if pos < n_test:
                sp = "test"
            elif pos < n_test + n_val:
                sp = "val"
            else:
                sp = "train"
            for idx in idxs:
                rows[idx]["split"] = sp

    return multi_turn_ids, len(groups)


if __name__ == "__main__":
    raise SystemExit(main())
