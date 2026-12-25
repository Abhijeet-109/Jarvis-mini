# J.A.R.V.I.S v4.1.0 — Phase 1 Progress

Base: `main` at `5230c46` (tag `v4.0.0.1`), 64/64 unit tests passing.
Device: Realme 7 (`RMX2151`, Android 12 / API 31) at `192.168.14.4:38629`.
`docs/lock.xml`: not present (using 3-tier key lookup fallback: view IDs -> text/contentDesc -> calibration).

- [x] 3. Step zero: baseline verified (`v4.0.0.1`, 64/64 tests, bugs confirmed in code)
- [ ] 4. Workstream A: fix what is broken (A1 continuous limiter + chime fades + drain + cache v2, A2 sticky service + watchdog + backoff + VoiceInteractionService, A3 top-5 STT en-IN + silence config)
- [ ] 5. Workstream B: brain (B1 `tools.json`, B2 interfaces, B3 router + PolicyGate w/ approval-gated delete, B4 ModelSlot/ModelStore, B5 timing + 400ms partial dedup, B6 EventLog Room DB + CorrectionMemory + JSONL export)
- [ ] 6. Workstream C: unlock and lock (C1 AccessibilityService, C2 Keystore PIN + salted passphrase + backup exclusions, C3 SpeakerVerifier ring buffer, C4 UnlockActivity + 2-attempt limit + dry-run, C5 Lock w/ confirm)
- [ ] 7. Workstream D: sound, display, favourites, calls (D1 brightness/DND/ringer/time/repeat/help, D2 FavoritesStore + short-name exact + numbered choices, D3 speaker calls, call log, answer/reject/hangup)
- [ ] 8. Workstream E: simple 3-tab UI (Home, Commands, Settings w/ setup checklist, no clipped chips, Piper copy, Health check)
- [ ] 9. Unit tests for all new components (all earlier 64 tests kept intact)
- [ ] 10. Version 4.1.0, local tag `v4.1.0` (NOT pushed), install on Realme 7, `docs/PHASE1_REPORT.md`
