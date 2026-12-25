#!/usr/bin/env python3
"""
J.A.R.V.I.S v4 Voice Pack Generator (Cartesia Sonic).

Usage (one command to regenerate with any voice):
    $env:CARTESIA_API_KEY = "sk_car_..."
    python tools/gen_voice_pack.py --voice-id 3c0f09d6-e0d7-499c-a594-70c5b7b93048 --samples

Options:
    --voice-id ID        Cartesia voice ID (default: Benedict 3c0f09d6-e0d7-499c-a594-70c5b7b93048)
    --model-id ID        Cartesia model ID (default: sonic-3.6)
    --max-chars N        Stop before exceeding N characters (records highest-priority lines first)
    --out DIR            Output directory (default: app/src/main/assets/voice_pack)
    --samples            Also generate 3 British male voice comparison samples (outside APK assets)
    --dry-run            Print character counts and plan without calling the API
"""

from __future__ import annotations

import argparse
import json
import math
import os
import struct
import sys
import urllib.error
import urllib.request
from pathlib import Path

ENDPOINT = "https://api.cartesia.ai/tts/bytes"
API_VERSION = "2024-11-13"
SAMPLE_RATE = 24000

DEFAULT_VOICE_ID = "3c0f09d6-e0d7-499c-a594-70c5b7b93048"  # Benedict (British butler)
SAMPLE_VOICES = [
    ("benedict", "3c0f09d6-e0d7-499c-a594-70c5b7b93048"),
    ("alistair", "ee7ea9f8-c0c1-498c-9279-764d6b56d189"),
    ("clive", "79a125e8-cd45-4c13-8a67-188112f4dd22"),
]

# Ordered by priority: most-used lines come FIRST so credit caps degrade gracefully.
def build_pack_lines() -> list[tuple[str, str, str]]:
    """Returns list of (key, text, emotion) tuples in priority order."""
    lines: list[tuple[str, str, str]] = [
        # Priority 1: Greetings & acknowledgements (3+ variants)
        ("greet_morning_1", "Good morning, sir.", "calm"),
        ("greet_morning_2", "Morning, sir. At your service.", "warm"),
        ("greet_morning_3", "Good morning, sir. How may I assist?", "calm"),
        ("greet_afternoon_1", "Good afternoon, sir.", "calm"),
        ("greet_afternoon_2", "At your service, sir.", "warm"),
        ("greet_afternoon_3", "Yes, sir?", "calm"),
        ("greet_evening_1", "Good evening, sir.", "calm"),
        ("greet_evening_2", "Evening, sir. Ready when you are.", "warm"),
        ("greet_evening_3", "Right here, sir.", "calm"),
        ("ack_thinking_1", "One moment, sir.", "calm"),
        ("ack_thinking_2", "Checking now, sir.", "calm"),
        ("ack_thinking_3", "Working on it, sir.", "calm"),
        ("ack_done_1", "Done, sir.", "calm"),
        ("ack_done_2", "Consider it done, sir.", "warm"),
        ("ack_done_3", "All set, sir.", "calm"),
        # Priority 2: Device actions
        ("torch_on_1", "Torch on, sir.", "calm"),
        ("torch_on_2", "Light's on, sir.", "calm"),
        ("torch_on_3", "Illuminating now, sir.", "calm"),
        ("torch_off_1", "Torch off, sir.", "calm"),
        ("torch_off_2", "Light's off, sir.", "calm"),
        ("torch_off_3", "Torch extinguished, sir.", "calm"),
        ("mute_1", "Muted, sir.", "calm"),
        ("mute_2", "Media volume muted, sir.", "calm"),
        ("mute_3", "Silenced, sir.", "calm"),
        ("media_play_1", "Toggled playback, sir.", "calm"),
        ("media_next_1", "Skipping ahead, sir.", "calm"),
        ("media_prev_1", "Previous track, sir.", "calm"),
        ("vol_set_prefix", "Volume set to", "calm"),
        ("vol_raised_prefix", "Raised volume to", "calm"),
        ("vol_lowered_prefix", "Lowered volume to", "calm"),
        ("percent_sir", "percent, sir.", "calm"),
        ("battery_prefix", "Battery is at", "calm"),
        ("and_charging", "and charging", "calm"),
        # Priority 3: Errors, offline, permissions, calls
        ("offline_1", "I am offline at the moment, sir.", "calm"),
        ("offline_2", "I can't reach the server right now, sir.", "calm"),
        ("offline_3", "No connection available, sir.", "calm"),
        ("err_blocked", "Android blocked that action, sir.", "concerned"),
        ("err_overlay", "Please allow display over other apps so I can open apps from the background, sir.", "calm"),
        ("err_uncertain", "Could you repeat that a little more clearly, sir?", "calm"),
        ("app_opening_prefix", "Opening", "calm"),
        ("app_failed_prefix", "I couldn't open", "concerned"),
        ("call_confirm_prefix", "Shall I call", "calm"),
        ("call_cancelled", "Call cancelled, sir.", "calm"),
        ("call_which", "I found several matches, sir. Which one should I call?", "calm"),
        ("alarm_set", "Alarm set, sir.", "calm"),
        ("timer_set", "Timer started, sir.", "calm"),
        ("ride_on", "Ride mode enabled, sir.", "calm"),
        ("ride_off", "Ride mode disabled, sir.", "calm"),
        ("sir_suffix", "sir.", "calm"),
        # Priority 4: Generic reminder lead-ins (for offline alert creation)
        ("rem_lead_1", "Reminder sir, you have a scheduled task.", "calm"),
        ("rem_lead_2", "Second reminder sir, your scheduled task is due.", "concerned"),
        ("rem_prefix_1", "Reminder sir, please", "calm"),
        ("rem_prefix_2", "Second reminder sir, please", "concerned"),
        ("rem_done", "Marked as done, sir.", "warm"),
        ("rem_cancelled", "Reminder cancelled, sir.", "calm"),
        ("rem_rescheduled", "Rescheduled, sir.", "calm"),
    ]

    # Priority 5: Numbers 0-100 (for clean clip stitching of volume, battery, times)
    for n in range(101):
        lines.append((f"num_{n}", str(n), "calm"))

    # Priority 6: Time words, days, months
    for word in ["am", "pm", "o'clock", "half past", "quarter past", "quarter to", "today", "tomorrow", "at"]:
        key = "time_" + word.replace("'", "").replace(" ", "_")
        lines.append((key, word, "calm"))

    for day in ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]:
        lines.append((f"day_{day.lower()}", day, "calm"))

    for month in [
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    ]:
        lines.append((f"month_{month.lower()}", month, "calm"))

    return lines


def normalize_and_limit_pcm(pcm: bytes, target_rms: float = 0.22, ceiling: float = 0.94) -> bytes:
    count = len(pcm) // 2
    if count < 4:
        return pcm
    samples = struct.unpack(f"<{count}h", pcm[: count * 2])
    floats = [s / 32768.0 for s in samples]
    rms = math.sqrt(sum(x * x for x in floats) / count)
    if rms < 1e-4:
        return pcm
    gain = max(0.5, min(3.5, target_rms / rms))
    knee = 0.75
    room = ceiling - knee
    out = bytearray(count * 2)
    for i, x in enumerate(floats):
        y = x * gain
        a = abs(y)
        if a > knee:
            y = math.copysign(knee + room * math.tanh((a - knee) / room), y)
        y = max(-ceiling, min(ceiling, y))
        struct.pack_into("<h", out, i * 2, int(y * 32767))
    return bytes(out)


def fetch_cartesia_pcm(api_key: str, voice_id: str, model_id: str, text: str, emotion: str) -> bytes:
    body = json.dumps({
        "model_id": model_id,
        "transcript": text,
        "language": "en",
        "voice": {"mode": "id", "id": voice_id},
        "output_format": {
            "container": "raw",
            "encoding": "pcm_s16le",
            "sample_rate": SAMPLE_RATE,
        },
        "generation_config": {
            "emotion": emotion,
            "speed": 0.96,
            "volume": 1.25,
        },
    }).encode("utf-8")

    req = urllib.request.Request(
        ENDPOINT,
        data=body,
        headers={
            "Authorization": f"Bearer {api_key}",
            "X-API-Key": api_key,
            "Cartesia-Version": API_VERSION,
            "Content-Type": "application/json",
        },
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=25) as resp:
        return resp.read()


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate J.A.R.V.I.S v4 Cartesia voice pack.")
    parser.add_argument("--voice-id", default=DEFAULT_VOICE_ID)
    parser.add_argument("--model-id", default="sonic-3.6")
    parser.add_argument("--out", default="app/src/main/assets/voice_pack")
    parser.add_argument("--max-chars", type=int, default=0, help="0 = no cap")
    parser.add_argument("--samples", action="store_true", help="Save 3 British male comparison samples")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    lines = build_pack_lines()

    pending = [(k, t, e) for (k, t, e) in lines if not (out_dir / f"{k}.pcm").exists()]
    total_chars = sum(len(t) for (_, t, _) in lines)
    pending_chars = sum(len(t) for (_, t, _) in pending)
    print(f"Voice ID: {args.voice_id} | Model: {args.model_id}")
    print(f"Total pack lines: {len(lines)} ({total_chars} chars) | Pending: {len(pending)} ({pending_chars} chars)")
    if args.max_chars > 0:
        print(f"Credit cap enabled: max {args.max_chars} chars (priority order).")

    if args.dry_run:
        return 0

    api_key = os.environ.get("CARTESIA_API_KEY", "").strip()
    if not api_key:
        print("ERROR: Set CARTESIA_API_KEY environment variable first.", file=sys.stderr)
        return 1

    spent_chars = 0
    manifest: dict[str, str] = {}
    for key, text, emotion in lines:
        target = out_dir / f"{key}.pcm"
        manifest[key] = text
        if target.exists() and target.stat().st_size >= 64:
            continue
        if args.max_chars > 0 and (spent_chars + len(text)) > args.max_chars:
            print(f"Stopping before cap ({spent_chars}/{args.max_chars} chars used). Remaining lines skipped.")
            break
        try:
            raw = fetch_cartesia_pcm(api_key, args.voice_id, args.model_id, text, emotion)
            norm = normalize_and_limit_pcm(raw)
            target.write_bytes(norm)
            spent_chars += len(text)
            print(f"  [OK] {key} ({len(text)} chars, {len(norm)} bytes)")
        except urllib.error.HTTPError as e:
            print(f"  [HTTP {e.code}] {key}: stopping.", file=sys.stderr)
            break

    (out_dir / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")

    if args.samples:
        sample_dir = Path("tools/voice_samples")
        sample_dir.mkdir(parents=True, exist_ok=True)
        sample_text = "Good evening, sir. All systems are operating within normal parameters."
        for name, vid in SAMPLE_VOICES:
            out_file = sample_dir / f"{name}.pcm"
            if out_file.exists():
                continue
            try:
                raw = fetch_cartesia_pcm(api_key, vid, args.model_id, sample_text, "calm")
                out_file.write_bytes(normalize_and_limit_pcm(raw))
                print(f"  [SAMPLE] {out_file}")
            except Exception as err:
                print(f"  [SAMPLE ERR] {name}: {err}", file=sys.stderr)

    print(f"Done. Characters synthesized this run: {spent_chars}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
