# Design System: Jarvis — Acoustic Obsidian

## 1. Visual Theme & Atmosphere
An ultra-restrained, tactile darkroom acoustic instrument inspired by Braun, Bang & Olufsen, and Leica industrial craft — not a sci-fi movie HUD and not a conventional chatbot app. Generous negative space, surgical typographic hierarchy, hairline rules instead of repetitive cards, and a living organic liquid-metal/amber-obsidian blob as the single emotional centrepiece.

- **Density:** Airy & focused (3/10 on home stage, 5/10 on history & settings)
- **Variance:** Quiet asymmetric precision (6/10)
- **Motion:** Fluid, physically weighted, acoustic-reactive (6/10 on active states, calm 2/10 on idle, 0/10 on inactive)
- **Target display:** Realme 7 (6.5" IPS LCD, 1080x2400, 20:9 tall ratio) — warm obsidian charcoal avoids backlit true-black LCD haze while preserving crisp contrast.

## 2. Color Palette & Roles
One singular warm accent color (`Burnished Amber`, saturation ~58%) on a calibrated warm charcoal neutral ramp. Never pure black (`#000000`). Zero blue, purple, cyan, or neon gradients.

- **Obsidian Canvas** (`#0F0F11`) — Primary full-screen background
- **Graphite Elevated** (`#17171A`) — Bottom composer sheet, modal drawers, elevated surfaces
- **Anodized Surface** (`#1F1F23`) — Pressed controls, pill toggles, subtle active row fills
- **Hairline Rule** (`#262522`) — 1px structural dividers, subtle rim borders (never glowing borders)
- **Alabaster Bone** (`#F2EFE9`) — Primary headlines, active text, crisp icons (~16.5:1 contrast on `#0F0F11`)
- **Muted Ash** (`#9A958C`) — Secondary body copy, timestamps, inactive labels (~6.3:1 WCAG AA+)
- **Dim Slate** (`#68645D`) — Disabled controls, placeholder hints, subdued Inactive blob ink
- **Burnished Amber** (`#D4A359`) — Singular primary accent: active listening/speaking signal, active toggle thumb/state, focus rings, blob core highlight (~8.3:1 on `#0F0F11`)
- **Amber Deep** (`#8C662E`) — Secondary blob caustic shading, pressed amber fill
- **Muted Signal Red** (`#C76B5F`) — Error, permission denied, backend unreachable states only (desaturated)
- **Muted Sage** (`#7FA08A`) — Connected backend status dot only (restrained semantic cue)

## 3. Typography Rules
- **Display / State Headlines:** `Space Grotesk` — Tight letter-spacing (`-0.02em` to `-0.03em`), medium weight (`500`/`600`), confident architectural clarity
- **Body / Transcripts / Controls:** `DM Sans` — Relaxed leading (`1.45`–`1.55`), clean open apertures, minimum `14sp` for readable body copy
- **Micro Labels / Status / Timestamps:** `JetBrains Mono` — Tabular precision, sparingly used for timestamps, acoustic level descriptors, endpoint health labels
- **Banned:** `Inter`, generic serifs, neon gradient text, all-caps `LABEL // YEAR` clichés, emojis.

## 4. Component Stylings
- **Buttons:** Flat tactile surfaces with subtle scale/tonal press feedback (`0.97` scale or surface shift to `#1F1F23`). No outer neon glows. Primary action uses `Burnished Amber` (`#D4A359`) with `#0F0F11` dark ink text. Minimum touch target `48dp`.
- **Always-Listening Toggle:** Obvious, high-trust horizontal pill switch with clear icon + text state (`Listening ON` in amber vs. `Listening OFF` in muted slate) so microphone state is never ambiguous.
- **Containers & Lists:** Prefer negative space and `1px` `#262522` horizontal dividers over repetitive rounded cards. Reserve rounded containers (`16dp`–`24dp`) only for bottom sheets, modal dialogs, and the bottom text composer.
- **Text Input Composer:** Anchored at bottom thumb-reach zone, `Graphite Elevated` (`#17171A`) surface, hairline border `#262522` shifting to `#D4A359` on focus, clean send icon + mic handoff.
- **Status Indicators:** Minimal `6dp` semantic dot paired with plain text (`Ready`, `Backend offline`, `Mic permission needed`) — never hidden microphone activity.
- **Empty & Error States:** Calm inline compositions with clear explanation and one direct recovery button (`Grant permission`, `Retry connection`, `Open settings`).

## 5. Layout Principles
- Single-column mobile layout optimized for one-handed operation on 20:9 displays (`1080x2400` / `~360–412dp` width).
- **Primary Screen Vertical Rhythm:**
  - Top bar (~12%): Minimal `jarvis` wordmark + tiny connection dot on left; History and Settings icon buttons (`48dp` targets) on right.
  - Hero Stage (~54%): Generous negative space framing the sculptural **Jarvis Blob** as the unmistakable centrepiece, with a single crisp state headline below and optional live caption line when active.
  - Thumb Zone (~34%): Obvious Always-Listening pill switch, tactile primary Talk/Stop button, and compact rounded text-composer bar anchored safely above the Android navigation bar.
- Respect Android edge-to-edge status bar and gesture navigation insets.
- Horizontal screen padding: `20dp` (`24dp` on airy hero/modal text).

## 6. Jarvis Blob Visual Specification
An original, sculptural, organic liquid-mercury / ferrofluid-obsidian entity — NOT a generic circle, NOT a microphone glyph, NOT a glowing neon orb:
- Multi-layered organic bezier / simplex-noise silhouette in deep charcoal-bronze (`#1C1B18` → `#342C20`) with soft warm-ivory rim highlights (`#F2EFE9` at low opacity) and internal `Burnished Amber` (`#D4A359` / `#8C662E`) subsurface caustics.
- **Idle:** Calm slow breathing morph (6–8s cycle), subtle amber core ember, poised and quiet.
- **Listening:** Perimeter ripples smoothly along organic lobes responding to mic amplitude; warm amber rim intensifies cleanly to prove active microphone capture.
- **Processing:** Smooth, cohesive counter-rotating internal fold/vortex rhythm; luminous amber filament coalescing toward the center — thoughtful, never chaotic.
- **Speaking:** Expressive concentric liquid swelling synchronized with TTS speech amplitude, richer ivory-amber caustic sheen.
- **Inactive:** Still, matte dark-charcoal sculptural pebble with hairline `#262522` rim and zero animation (unmistakably off / mic closed).

## 7. Motion & Interaction
- Spring physics default: `stiffness = 120`, `damping = 22` — tactile, weighty, calm.
- Smooth state morphing across all 5 blob states (no hard jumps).
- Hardware-accelerated transforms/Canvas/RuntimeShader (AGSL on API 33+, Canvas fallback on API 26–32 for Realme 7 compatibility).
- Zero continuous animation when in `Inactive` state to protect battery life.

## 8. Anti-Patterns (Strictly Banned)
- Generic blue/purple AI gradients or cyan sci-fi HUD rings
- Pure black `#000000` backgrounds
- Neon outer glows or glowing borders around every card
- Glassmorphism everywhere
- Repetitive card grids or dashboard widget clutter
- Generic chatbot bubbles dominating the primary screen
- Decorative particle clouds or fake telemetry/uptime numbers (`99.9%`, `12ms`, etc.)
- `Inter` font, emojis, or `SYSTEM // 2026` formatting
- Hidden microphone activity or ambiguous ON/OFF state
