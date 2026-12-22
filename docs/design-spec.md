# Jarvis — Phase 2 UI/UX Design Specification

**Stitch Project:** `Jarvis — Personal AI Assistant` (`projects/17634792193703440094`)  
**Design System Asset:** `Acoustic Obsidian — Jarvis` (`assets/13401678883557155706`)  
**Source of Truth Tokens:** [.stitch/DESIGN.md](../.stitch/DESIGN.md)  
**Target Device:** Realme 7 (6.5" IPS LCD, 1080×2400, 20:9 aspect ratio)  
**Code Status:** Design & specification only — **no Android source code or Gradle dependencies were modified.**

---

## 1. Creative Exploration (3 Directions Evaluated)

| Direction | Palette & Character | Strengths | Weaknesses / Verdict |
| :--- | :--- | :--- | :--- |
| **A. Acoustic Obsidian** *(Selected)* | Warm obsidian charcoal (`#0F0F11`), alabaster bone (`#F2EFE9`), singular burnished amber (`#D4A359`) | Feels like a Braun / Bang & Olufsen / Leica darkroom acoustic instrument; zero blue/purple AI clichés; rich charcoal avoids pure-black LCD haze on Realme 7; ideal stage for luminous liquid-metal blob caustics | **Winner.** Strongest visual identity, calmest night/day usability, highest blob legibility |
| **B. Ceramic Daylight** | Warm porcelain alabaster (`#F4F1EA`), raw carbon ink (`#171717`), vermilion-terracotta (`#C8553D`) | Tactile, distinctive, bright editorial feel | Glaring in dim rooms; harder to showcase subtle inner liquid caustics of the living blob — good future light-theme option, not flagship default |
| **C. Botanical Titanium** | Deep slate-moss (`#101715`), mist parchment (`#E8ECEA`), oxidized verdigris (`#6FA898`) | Soothing, unusual, non-cliché | Too close to meditation/sleep apps (Calm/Headspace) rather than a sharp, decisive personal assistant |

---

## 2. Final Visual Direction — *Acoustic Obsidian*

An ultra-restrained, tactile **darkroom acoustic instrument**: generous negative space, surgical typography, `1px` hairline structural rules instead of repetitive card grids, and a sculptural **ferrofluid-obsidian Jarvis Blob** with warm champagne-amber inner caustics as the single living centrepiece.

### Explicitly Rejected Patterns
- Generic blue/purple gradients, cyan sci-fi HUD rings, or neon outer glows
- Pure black `#000000` (looks washed/backlit gray on IPS LCD panels like Realme 7)
- Glassmorphism everywhere or glowing borders around every card
- Repetitive rounded card grids, dashboard clutter, or chat-bubble dominance
- Decorative particle clouds, emojis, `Inter`, or fake telemetry/uptime numbers

---

## 3. Color Palette & Contrast

| Token | Hex | Role | Contrast on `#0F0F11` |
| :--- | :--- | :--- | :--- |
| **Obsidian Canvas** | `#0F0F11` | Primary app background | — |
| **Graphite Elevated** | `#17171A` | Bottom composer bar, inline banners, grouped settings planes | — |
| **Anodized Surface** | `#1F1F23` | Active pill toggle, pressed controls, secondary buttons | — |
| **Hairline Rule** | `#262522` | `1px` dividers, subtle rims, non-glowing borders | — |
| **Alabaster Bone** | `#F2EFE9` | Primary headlines, spoken response text, main icons | ~16.5:1 (AAA) |
| **Muted Ash** | `#9A958C` | Secondary descriptions, user query echo, subtle icons | ~6.3:1 (AA+) |
| **Dim Slate** | `#68645D` | Disabled labels, placeholders, inactive `mic off` metadata | Decorative / disabled only |
| **Burnished Amber** | `#D4A359` | **Singular accent:** active blob core, `MIC ACTIVE`, primary CTAs, focus rings | ~8.3:1 (AAA) |
| **Amber Deep** | `#8C662E` | Internal blob caustic shadows, pressed amber tone | Accent depth |
| **Muted Sage** | `#7FA08A` | `6dp` connected/allowed semantic status dot & tag text only | Subtle semantic |
| **Muted Signal Red** | `#C76B5F` | Desaturated error dot, permission slash, offline strip accent only | Semantic warning |

*(In `app/src/main/java/com/jarvis/assistant/ui/theme/` during implementation, map these directly into a custom Material 3 `darkColorScheme` with `dynamicColor = false` so OEM Material You palettes never dilute Jarvis's identity.)*

---

## 4. Typography System

| Role | Font Family | Size / Weight / Line Height / Tracking | Usage |
| :--- | :--- | :--- | :--- |
| **Wordmark** | `Space Grotesk` | `20sp` / Medium (500) / `1.0` / `-0.02em` | Lowercase `jarvis` in top bar |
| **State Headline** | `Space Grotesk` | `22–24sp` / Medium (500) / `1.25` / `-0.02em` | `Waiting for "Jarvis"`, `Listening is off`, `Microphone access needed` |
| **Live Transcript** | `Space Grotesk` | `24–26sp` / Medium (500) / `1.28` / `-0.02em` | Active voice transcript, editorial spoken response |
| **Screen Title** | `Space Grotesk` | `20sp` / Medium (500) / `1.2` / `-0.01em` | `History`, `Settings` |
| **Body / Control** | `DM Sans` | `14–16sp` / Regular–Medium / `1.45–1.55` / `0` | Settings rows, history entries, button labels, explanations |
| **Micro Label / Meta** | `JetBrains Mono` | `11–12sp` / Medium (500) / `1.2` / `+0.06em` | `LISTENING`, `THINKING`, `SPEAKING`, `MIC ACTIVE`, timestamps, `n8n · tasks` |

*Bundle the 3 static/variable TTF fonts in `app/src/main/res/font/` during Phase 2 implementation (offline-safe, zero runtime Google Fonts download dependency).*

---

## 5. Spacing & Component Guidelines

- **Horizontal Screen Padding:** `20dp` (`32dp` on hero empty/permission copy blocks)
- **Vertical Rhythm (20:9 One-Handed Home):**
  - Top bar: ~`64dp` below status bar inset
  - Hero blob stage: centered in open canvas (~`50–54%` of height)
  - Thumb zone: bottom `~32–34%` safely above Android gesture bar (`navigationBarsPadding()`)
- **Touch Targets:** Minimum `48dp × 48dp` for every icon button, toggle, and row
- **Corner Radii:** `24dp–28dp` (full capsule) for pills, primary buttons, and text composer; `16dp` for grouped settings surfaces; `0dp` (hairline divider) for history entries
- **Elevation:** Tonal stepping (`#0F0F11` → `#17171A` → `#1F1F23`) + `1dp` `#262522` hairlines — zero heavy drop shadows, zero neon glows

### Core Reusable Components
1. **Top Bar (`JarvisTopBar`)**: `jarvis` + `6dp` semantic dot (`#7FA08A` ready, `#D4A359` mic active badge, `#68645D` hollow mic off) on left; History & Settings outline icons on right.
2. **Always-Listening Toggle**: Horizontal pill switch clearly pairing dot + label (`Always listening · ON`) with amber switch thumb so mic state is never ambiguous.
3. **Text Composer (`CommandComposer`)**: `#17171A` pill, `1dp` `#262522` border (`#D4A359` on focus), placeholder `Type a command...`, trailing compact mic trigger or circular amber send arrow.
4. **Inline Status Strip**: Slim `#17171A` strip beneath top bar for non-blocking backend errors (`#C76B5F` dot + `Backend unreachable — offline` + amber `Retry`).
5. **Editorial Entry Row**: Date eyebrow (`TODAY`, `YESTERDAY`) + right-aligned `JetBrains Mono` timestamp + muted user prompt + alabaster response + optional sage tag + `1dp` hairline divider.

---

## 6. Jarvis Blob — Visual & Procedural Motion Specification

**Identity:** A single, continuous, sculptural **ferrofluid-obsidian organic body** with folded silk-like contours, soft ivory specular rims (`#F2EFE9`), and deep amber subsurface caustics (`#D4A359` / `#8C662E`). Never a static circle, microphone icon, or glowing sci-fi sphere.

*(Honesty note: Stitch renders static artistic concept plates for each state. In Jetpack Compose, this must be implemented as **one unified procedural shape** that morphs smoothly between states — not swapping disconnected bitmaps.)*

| State | Silhouette & Surface | Color Energy | Motion & Cadence | Audio Reactivity |
| :--- | :--- | :--- | :--- | :--- |
| **Idle (Armed)** | Smooth asymmetrical multi-lobed organic fold | Obsidian charcoal body, subtle warm ember core (`#8C662E` at ~35%) | Slow breathing morph (`6–8s` sine cycle), slight drift (`±3%` radius) | None (mic in low-power wake-word path only) |
| **Listening** | Expands ~10–14%; perimeter develops harmonic organic lobes | Molten amber rim & internal veins brighten (`#D4A359`) | Smooth continuous radial wave + subtle vertical waveform bars beneath | Directly modulated by normalized mic RMS amplitude (`0f..1f`) with exponential smoothing |
| **Processing** | Slightly condensed cohesive inward fold | Concentrated golden-amber vortex core fading into dark bronze outer shell | Calm counter-rotating internal phase swirl (`3.5s` cycle) — never chaotic | None (deterministic calm motion + 3 horizontal progress pips) |
| **Speaking** | Expressive concentric liquid swelling & soft crest ripples | Brightest warm ivory-amber caustic sheen (`#F2EFE9` + `#D4A359`) | Dynamic layered pulse synchronized with TTS speech envelope | Driven by TTS amplitude / playback envelope (`0f..1f`) |
| **Inactive** | Settled matte dark-anodized pebble (`#19191C` → `#21201E`), hairline `#2E2D29` rim | Zero amber glow, zero caustics | **Static (`0 fps` animation loop)** — saves battery and guarantees honest OFF state | None (microphone closed) |

### Transition Physics
- State morphing uses spring interpolation (`stiffness = 120f`, `dampingRatio = 0.85f` — tactile, weighty, zero bounce overshoot).
- Transitions between `Idle` → `Listening` → `Processing` → `Speaking` → `Idle` happen in-place without flashing or screen jumps.
- When entering `Inactive`, the blob smoothly damps to rest over `~600ms`, then stops its frame loop entirely.

---

## 7. Designed Screens Inventory (`.stitch/designs/`)

| # | Screen | File | Key Elements |
| :--- | :--- | :--- | :--- |
| 1 | **Idle / Armed Home** | [01-home-idle.png](../.stitch/designs/01-home-idle.png) | Seamless floating blob, `jarvis · ready`, `Waiting for "Jarvis"`, `Always listening · ON`, bottom composer |
| 2 | **Active Listening & Live Transcription** | [02-active-listening.png](../.stitch/designs/02-active-listening.png) | Honest `MIC ACTIVE` pill, rippled amber blob, live transcript with caret, slender amber equalizer, `Done listening` / `Cancel` |
| 3 | **Processing / Thinking** | [03-processing.png](../.stitch/designs/03-processing.png) | Inward swirling amber-core blob, `THINKING` + 3 horizontal pips, command echo, workflow routing note, `Cancel` |
| 4 | **Assistant Speaking & Response** | [04-speaking.png](../.stitch/designs/04-speaking.png) | Expressive ripple blob, `SPEAKING` + progress line, editorial response with reading fade, `Task created / n8n · tasks`, `Stop speaking` / `Ask follow-up` |
| 5 | **Inactive / Listening Disabled** | [05-inactive.png](../.stitch/designs/05-inactive.png) | Matte static charcoal blob, `mic off`, battery reassurance, primary amber `Turn listening on`, muted text composer |
| 6 | **Conversation History & Text Interaction** | [06-history.png](../.stitch/designs/06-history.png) | Editorial hairline transcript log (`TODAY` / `YESTERDAY`), `JetBrains Mono` timestamps, `finance`/`tasks` sage tags, anchored composer |
| 7 | **Settings & Backend Connection** | [07-settings.png](../.stitch/designs/07-settings.png) | Always-listening switch, wake phrase, Realme UI battery optimization, mic permission, local STT/TTS slots (`Not configured`), n8n URL & auth (`Test`) |
| 8 | **Microphone Permission & Error Recovery** | [08-permission-recovery.png](../.stitch/designs/08-permission-recovery.png) | Inline `Backend unreachable — offline` strip + `Retry`, organic wireframe contour + terracotta slash, `Grant microphone access`, `Continue with text only` |

### Refinement Pass Completed
During visual review of the initial Stitch generation, we caught and fixed:
1. A broken image placeholder on `08-permission-recovery.png` (replaced with a clean organic hairline contour SVG + terracotta slash and aligned status dot to the right of `jarvis`).
2. Visible square backdrop rectangles/seams behind the blob plates on `02`, `03`, `04`, and `05` (blended seamlessly onto `#0F0F11` via radial masking).
3. Inconsistent top-bar status dots on `04` (standardized to `6dp` solid `#7FA08A` dot matching Home).
4. Copy polish on `01-home-idle.png` (`"Tap the orb to speak anytime"` → `"Tap to speak anytime"`).

---

## 8. Navigation Structure & State Machine

Minimal 3-route navigation (no bottom tab bar clutter, no nested drawers):

```text
Home (Single Assistant Stage — hosts Idle, Listening, Processing, Speaking, Inactive, Permission Recovery states)
 ├── Top-right History icon  ──► History & Text Screen (back returns to Home; composer can submit directly)
 └── Top-right Settings icon ──► Settings & Backend Screen (back returns to Home)
```

- Voice states **do not push separate back-stack screens** — they morph cleanly inside `Home` based on `AssistantState`, keeping transitions fluid and ensuring Back never leaves Jarvis stuck mid-listening.
- `Permission Recovery` renders in-place on `Home` when the user attempts to enable listening without `RECORD_AUDIO` permission (while still allowing `Continue with text only`).
- `Backend unreachable` renders as a non-blocking slim inline banner so History, Settings, and local states stay usable offline.

---

## 9. Jetpack Compose Implementation Notes (Future Steps)

- **Blob Rendering (Target Compatibility: API 26–36, Realme 7):**
  - **API 33+ (Android 13+):** Custom **AGSL `RuntimeShader`** rendering layered 3D-like simplex noise contour folds, specular rim shading, and burnished amber internal caustics at 60fps on the GPU.
  - **API 26–32 (including Realme 7 stock Android 10–12):** Pure **Jetpack Compose `Canvas` fallback** using 3–4 phase-shifted smooth cubic Bezier closed paths + layered `Brush.radialGradient` fills and translucent ivory rim strokes (`alpha` modulation). Zero external 3D/OpenGL dependencies needed!
  - **Battery guard:** Tie the `withFrameNanos` / `InfiniteTransition` loop strictly to `status != INACTIVE` and `Lifecycle.State.STARTED` so rendering consumes **0% CPU** when inactive or backgrounded.
- **Fonts:** Add `Space Grotesk`, `DM Sans`, and `JetBrains Mono` into `app/src/main/res/font/` and expose via `Typography`.
- **Android System Expectations:**
  - Use `enableEdgeToEdge()` with `statusBarsPadding()`, `navigationBarsPadding()`, and `imePadding()` on composers.
  - Keep a dedicated persistent notification design when Phase 4 introduces `foregroundServiceType="microphone"` (`Jarvis is listening · Stop`).
  - Handle Realme UI aggressive background killing honestly via the Settings → Battery optimization row directing users to the standard Android battery exemption screen.
- **Extensibility for n8n & Future Tools:**
  - `HomeContent` renders response tags like `n8n · tasks` / `finance` from a generic optional `sourceTag: String?` field so new workflows or future Windows PC actions require **zero UI redesign**.
- **Design Review Gate:** Approve the Stitch screens and spec above before modifying any Compose UI files in `app/src/main/java/com/jarvis/assistant/`.
