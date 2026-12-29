"""Strict validator for Jarvis v2.1 JSONL dataset shards."""
import collections
import glob
import json
import os
import re
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
SPEC_PATH = os.path.join(ROOT, "spec", "tools_v2.json")
SHARDS_DIR = os.path.join(ROOT, "data", "shards")
TEST_BLOCKLIST = os.path.join(ROOT, "data", "test_sentences.txt")

ALLOWED_SPECIAL = {"ignore", "chat", "ask"}
ALLOWED_KINDS = {"direct", "indirect", "ignore", "ask", "chat", "multi_followup"}
ALLOWED_LANGS = {"en", "hi", "mr", "hinglish"}
BAD_ARG_PATTERNS = [
    re.compile(r"\+/-"),
    re.compile(r"<[^>]+>"),
    re.compile(r"\[[^\]]+\]"),
]
NEG_WORDS = re.compile(r"\b(dim|dimmer|darker|lower|quieter|softer|decrease|reduce|drop|down|less|cut)\b", re.I)
POS_WORDS = re.compile(r"\b(brighter|raise|louder|increase|bump|higher|up|boost|more|crank)\b", re.I)
TOOL_CALL_RE = re.compile(r"^([a-z_]+)(?:\((.*)\))?$")


def split_args(arg_str):
    if arg_str is None or arg_str.strip() == "":
        return []
    parts, cur, in_q = [], [], None
    for ch in arg_str:
        if ch in ('"', "'") and in_q is None:
            in_q = ch
            cur.append(ch)
        elif ch == in_q:
            in_q = None
            cur.append(ch)
        elif ch == "," and in_q is None:
            parts.append("".join(cur).strip())
            cur = []
        else:
            cur.append(ch)
    parts.append("".join(cur).strip())
    return parts


def norm_text(s):
    return re.sub(r"\s+", " ", re.sub(r"[^\w\s]", "", (s or "").lower(), flags=re.UNICODE)).strip()


def validate_action_call(call_str, spec_tools, user_text, reply_text):
    errs = []
    cs = call_str.strip()
    if cs in ALLOWED_SPECIAL:
        if cs == "ignore" and reply_text != "":
            errs.append(f"ignore must have empty reply, got {reply_text!r}")
        if cs == "ask" and not reply_text.strip():
            errs.append("ask must have non-empty question reply")
        if cs == "chat" and not reply_text.strip():
            errs.append("chat must have non-empty reply")
        return errs

    m = TOOL_CALL_RE.match(cs)
    if not m:
        return [f"invalid action syntax: {cs!r}"]
    name, arg_str = m.group(1), m.group(2)
    if name not in spec_tools:
        return [f"unknown tool: {name!r}"]

    tdef = spec_tools[name]
    defs = tdef.get("args", [])
    req_count = sum(1 for d in defs if not d.get("optional"))
    max_count = len(defs)
    args = split_args(arg_str)

    if len(args) < req_count or len(args) > max_count:
        errs.append(f"{name}: expected {req_count}..{max_count} args, got {len(args)} ({cs!r})")
        return errs

    for i, val in enumerate(args):
        if val == "":
            errs.append(f"{name}: blank arg #{i+1} in {cs!r}")
            continue
        for pat in BAD_ARG_PATTERNS:
            if pat.search(val):
                errs.append(f"{name}: template leak {val!r} in {cs!r}")
        d = defs[i]
        if "enum" in d and val not in d["enum"]:
            errs.append(f"{name}.{d['name']}: {val!r} not in {d['enum']}")
        elif d.get("type") == "int":
            try:
                iv = int(val)
                if "min" in d and iv < d["min"]:
                    errs.append(f"{name}.{d['name']}: {iv} < {d['min']}")
                if "max" in d and iv > d["max"]:
                    errs.append(f"{name}.{d['name']}: {iv} > {d['max']}")
            except ValueError:
                errs.append(f"{name}.{d['name']}: expected int, got {val!r}")
        elif d.get("type") == "signed_int":
            if not re.match(r"^[+-]\d+$", val):
                errs.append(f"{name}.{d['name']}: signed_int must start with +/-, got {val!r}")
            else:
                iv = int(val)
                if iv == 0 or iv < d.get("min", -100) or iv > d.get("max", 100):
                    errs.append(f"{name}.{d['name']}: out-of-range signed_int {iv}")
                # Verb-vs-sign sanity check on single-clause clear replies
                if re.search(r"\b(dimming|lowering|decreasing|turning down|quieter|darker|reducing)\b", reply_text, re.I) and iv > 0:
                    errs.append(f"sign mismatch: reply says decrease but {cs!r}")
                if re.search(r"\b(brightening|raising|increasing|turning up|louder|boosted|cranking up)\b", reply_text, re.I) and iv < 0:
                    errs.append(f"sign mismatch: reply says increase but {cs!r}")
    return errs


def validate_files(paths):
    with open(SPEC_PATH, encoding="utf-8") as f:
        spec = json.load(f)
    spec_tools = spec["tools"]

    blocklist = set()
    if os.path.isfile(TEST_BLOCKLIST):
        with open(TEST_BLOCKLIST, encoding="utf-8") as f:
            blocklist = {norm_text(line) for line in f if line.strip()}

    total = 0
    errors = []
    seen_single = {}  # norm_user -> (actions, file, line)
    kind_counts = collections.Counter()
    lang_counts = collections.Counter()
    tool_counts = collections.Counter()
    exact_action_counts = collections.Counter()

    for path in sorted(paths):
        with open(path, encoding="utf-8") as f:
            for ln, line in enumerate(f, 1):
                if not line.strip():
                    continue
                total += 1
                try:
                    row = json.loads(line)
                except Exception as e:
                    errors.append(f"{path}:{ln}: JSON error: {e}")
                    continue

                for req in ("id", "turn", "kind", "family", "lang", "user", "actions", "reply"):
                    if req not in row:
                        errors.append(f"{path}:{ln}: missing field {req!r}")
                kind = row.get("kind")
                lang = row.get("lang", "en")
                user = str(row.get("user", "")).strip()
                actions = str(row.get("actions", "")).strip()
                reply = str(row.get("reply", ""))
                turn = row.get("turn", 1)

                if kind not in ALLOWED_KINDS:
                    errors.append(f"{path}:{ln}: bad kind {kind!r}")
                if lang not in ALLOWED_LANGS:
                    errors.append(f"{path}:{ln}: bad lang {lang!r}")
                if not user:
                    errors.append(f"{path}:{ln}: empty user text")
                if not actions:
                    errors.append(f"{path}:{ln}: empty actions")

                # English-only firewall enforcement!
                if lang in ("hi", "mr", "hinglish") and actions != "ignore":
                    errors.append(f"{path}:{ln}: non-English lang={lang!r} MUST map to ignore, got {actions!r}")

                if kind == "ignore" and actions != "ignore":
                    errors.append(f"{path}:{ln}: kind=ignore has actions={actions!r}")
                if kind == "ask" and actions != "ask":
                    errors.append(f"{path}:{ln}: kind=ask has actions={actions!r}")
                if kind == "chat" and actions != "chat":
                    errors.append(f"{path}:{ln}: kind=chat has actions={actions!r}")

                # Check each chained action
                parts = [p.strip() for p in actions.split(";")]
                for p in parts:
                    for e in validate_action_call(p, spec_tools, user, reply):
                        errors.append(f"{path}:{ln}: {e}")
                    m = TOOL_CALL_RE.match(p)
                    if m and m.group(1) in spec_tools:
                        tool_counts[m.group(1)] += 1
                    exact_action_counts[p] += 1

                # Unapproved {placeholders}
                allowed_ph = set(spec["placeholders"])
                for ph in re.findall(r"\{[a-z_]+\}", reply):
                    if ph not in allowed_ph:
                        errors.append(f"{path}:{ln}: unapproved placeholder {ph!r} in reply")

                # Duplicate & conflict check on standalone turn==1 rows
                if turn == 1 and kind != "multi_followup":
                    nt = norm_text(user)
                    if nt in blocklist:
                        errors.append(f"{path}:{ln}: matches test_sentences.txt blocklist: {user!r}")
                    if nt in seen_single:
                        prev_act, prev_f, prev_ln = seen_single[nt]
                        if prev_act != actions:
                            errors.append(f"{path}:{ln}: CONFLICT duplicate {user!r}: {actions!r} vs {prev_act!r} ({prev_f}:{prev_ln})")
                        else:
                            errors.append(f"{path}:{ln}: DUPLICATE {user!r} (same as {prev_f}:{prev_ln})")
                    else:
                        seen_single[nt] = (actions, os.path.basename(path), ln)

                kind_counts[kind] += 1
                lang_counts[lang] += 1

    print(f"Validated {len(paths)} file(s), {total} rows, {len(errors)} error(s)")
    print("Kinds:", dict(kind_counts))
    print("Langs:", dict(lang_counts))
    print(f"Tools covered: {len(tool_counts)} / {len(spec_tools)}")
    missing = sorted(set(spec_tools) - set(tool_counts))
    if missing:
        print(f"Uncovered tools ({len(missing)}): {missing}")

    # Opposite pairs check
    pair_notes = []
    for a, b in spec.get("opposite_pairs", []):
        ca, cb = exact_action_counts[a], exact_action_counts[b]
        if ca or cb:
            pair_notes.append(f"  {a}: {ca}  |  {b}: {cb}")
    if pair_notes:
        print("Opposite pairs:")
        for pn in pair_notes:
            print(pn)

    if errors:
        print("\nERRORS (first 40):")
        for e in errors[:40]:
            print("  -", e)
        return 1
    return 0


if __name__ == "__main__":
    targets = sys.argv[1:] if len(sys.argv) > 1 else glob.glob(os.path.join(SHARDS_DIR, "*.jsonl"))
    if not targets:
        print("No shard files found.")
        raise SystemExit(0)
    raise SystemExit(validate_files(targets))
