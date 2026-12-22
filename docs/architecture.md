# Jarvis Android Architecture

## Overview

Jarvis is a modular, voice-first personal AI assistant. The Android app handles the UI, local audio processing, listening state management, and secure communication with a remote n8n automation backend.

AI intelligence and PC automation remain decoupled from the Android app.

## Layer Responsibilities

1. **Android Application (this repository)**
   - Jetpack Compose UI and listening ON/OFF controls
   - Local wake-word detection, audio capture, STT, and TTS (future phases)
   - Background listening foreground service and battery optimization (Phase 4)
   - Secure HTTPS client for the existing n8n Jarvis workflow (Phase 5)
2. **Backend (existing n8n Jarvis workflow)**
   - Task management, finance, and workflow automations
   - Exposed through configurable, authenticated HTTPS endpoints (never hardcoded)
3. **AI Intelligence**
   - Decoupled from Android so AI providers can change without app rewrites
4. **Windows Desktop Agent (future separate project)**
   - Approved desktop automation and command execution (out of scope for Android Phase 1)

## Phase 1 Structure

Single Gradle module (`:app`) with clean package separation instead of premature multi-module overhead:

```text
app/src/main/java/com/jarvis/assistant/
├── JarvisApp.kt                 # Application subclass owning AppContainer
├── MainActivity.kt              # Launcher Activity hosting Compose UI
├── di/
│   └── AppContainer.kt          # Manual dependency container (no Hilt/KSP overhead)
├── core/
│   └── model/
│       └── AssistantState.kt    # Immutable state model & AssistantStatus enum
└── feature/
    └── home/
        ├── HomeScreen.kt        # Compose UI (placeholder in Phase 1)
        └── HomeViewModel.kt     # ViewModel exposing StateFlow<AssistantState>
```

### Data Flow (MVVM + Unidirectional Data Flow)

- `HomeViewModel` owns a private `MutableStateFlow<AssistantState>` and exposes a read-only `StateFlow<AssistantState>`.
- `HomeScreen` collects state lifecycle-safely via `collectAsStateWithLifecycle()`.
- `HomeContent` is a stateless composable taking `AssistantState` directly, making previews and testing straightforward.
- `AppContainer` handles manual dependency wiring so components stay testable and replaceable.

## Core Design Principles

- **Battery efficiency:** Lightweight local wake-word detection only when armed; full STT runs only after activation.
- **Privacy:** Local-first audio processing, no continuous uploads, clear microphone status, and explicit ON/OFF control.
- **Minimal dependencies:** Add libraries only when the corresponding phase requires them.
- **No speculative abstractions:** Introduce `voice/`, `service/`, and `data/` packages when Phases 3–5 begin.

## Roadmap

1. **Phase 1 — Project Foundation** *(current)*: Tooling, Git, docs, Gradle wrapper, minimal MVVM skeleton.
2. **Phase 2 — Interface**: Visual design exploration (Google Stitch) and Compose implementation.
3. **Phase 3 — Voice Foundation**: Microphone permissions, audio capture, manual listening, local STT/TTS evaluation.
4. **Phase 4 — Always-Listening System**: Local wake-word detection, microphone foreground service, battery profiling.
5. **Phase 5 — Backend Integration**: Configurable HTTPS API integration with the existing n8n Jarvis workflow.
6. **Phase 6 — Expansion**: Memory, additional tools, and Windows desktop agent communication.
