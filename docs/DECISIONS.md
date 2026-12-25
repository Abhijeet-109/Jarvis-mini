# J.A.R.V.I.S v4.1.0 — Design & Implementation Decisions

1. **Deletion / temp-file cleanup (user override):** Per user review on `jarvis_v41_master_plan.md`, temp/cache cleanup tools are allowed **strictly when explicitly approved by the user** (`confirm = true`). UPI, banking, and payment apps remain hard-blocked in `PolicyGate`.
2. **Continuous soft limiter (A1):** Uses `knee = 0.75f`, `room = 0.94f - 0.75f`, `y = sign(x) * (knee + room * tanh((abs(x) - knee) / room))` for mathematically C¹-continuous saturation with zero tearing.
3. **Long-reply TTS cutoff fix:** Splits long replies into sentence chunks, removes the tight pre-synthesis timeout killing playback mid-reply, and waits for `AudioTrack.playbackHeadPosition` drain (bounded timeout) before releasing.
4. **Unlock fallback order:** `docs/lock.xml` is absent, so `ScreenUnlockController` resolves `com.android.systemui:id/key0..key9` / `key_enter` -> digit text/contentDescription inside SystemUI -> saved calibration coordinates.
5. **VoiceInteractionService:** Registered in manifest so user may optionally set J.A.R.V.I.S as default assistant; app remains fully functional if not selected.
6. **Cache versioning:** Bumped alert & reply cache version to `2` to purge any previously torn normalized PCM once on upgrade.
7. **Alert/chime stream:** Preserves `USAGE_ASSISTANT` so alert volume matches the user's normal mobile/Jarvis voice level as previously requested.
