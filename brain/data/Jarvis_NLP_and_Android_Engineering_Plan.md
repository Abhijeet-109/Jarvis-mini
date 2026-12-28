# Jarvis NLP and Android Engineering Plan
## Research brief, architecture, dataset strategy, device access and phased implementation

**Prepared:** 28 December 2026  
**Project:** Jarvis Android Assistant  
**Device context:** Realme 7, MediaTek Helio G95 / MT6785, Android 12 (verify exact model and firmware before device modifications)

---

## 1. Executive summary

Jarvis must understand natural-language commands rather than depend on exact keyword matches. A user should be able to express the same intention in different ways, including English, Hindi, Hinglish, indirect language and imperfect speech transcription, and still reach the correct registered Android action.

The recommended design is a **hybrid, on-device command-understanding system**:

1. Speech-to-text converts speech into text.
2. Text normalization handles common transcription and formatting issues.
3. Intent detection identifies the requested action.
4. Parameter extraction identifies values such as volume level, contact, app, time or destination.
5. Embedding retrieval finds semantically similar labelled examples.
6. Confidence and safety checks decide whether the system can act or must ask a question.
7. A deterministic command dispatcher invokes a registered Kotlin function.
8. The result is verified and logged.

**Do not use vector similarity as the only command decision mechanism.** Similarity is not proof of intent. For example, “Wi-Fi on” and “Wi-Fi off” are semantically close but require opposite actions. Negation, direction, parameters, current device state and risk must be checked separately.

### Core engineering decisions

- Benchmark **EmbeddingGemma 2** against **multilingual-e5-small** using Jarvis's own command data.
- Use embeddings plus a lightweight intent classifier and deterministic parameter extraction.
- Start with **Room + SQLite**, FTS5 and locally stored embedding vectors. A separate vector database is not required for the initial command catalogue.
- Keep command understanding independent from Android execution.
- Prefer native Android APIs; use Shizuku where appropriate; use root only for capabilities that genuinely require it.
- Do not start custom-ROM work until the stock Android implementation is stable.
- Do not fine-tune a large language model just to add command phrases. Add new labelled examples to the retrieval store instead.

---

## 2. Recommended architecture

### 2.1 End-to-end flow

```text
Microphone
   |
   v
Speech-to-text
   |
   v
Text normalization
   |
   v
NLP command understanding
   |-- Intent classification
   |-- Parameter / entity extraction
   |-- Embedding retrieval
   |-- Negation and direction checks
   |-- Confidence estimation
   |
   v
Structured command
   |
   v
Permission + safety validation
   |
   v
Registered Kotlin command dispatcher
   |
   v
Android API / Accessibility / Shizuku / Root
   |
   v
Result verification
   |
   v
User response + local event log
```

### 2.2 Example structured command

Input: “I need some light here.”

Possible result:

```json
{
  "intent": "torch_on",
  "parameters": {},
  "confidence": 0.96
}
```

The confidence value above is illustrative, not a measured result.

### 2.3 Example phrase variations

All of the following may map to `torch_on`, provided the context supports an action request:

- “Turn on the torch.”
- “Switch the flashlight on.”
- “I need some light.”
- “It's dark here.”
- “Light please.”
- “Torch chalu kar.”
- “Flashlight on kar do.”

Hard negatives must also be represented:

- “Turn the torch off.”
- “Is the torch on?”
- “How much battery does the torch use?”
- “Don't turn on the torch.”

The system must distinguish requests, questions, negations and opposite actions.

---

## 3. Technology concepts

### 3.1 NLP, embeddings, vector search and classifiers

These components have different jobs:

| Component | Responsibility |
|---|---|
| NLP pipeline | Understand and process language |
| Embedding model | Convert text into numerical vectors |
| Vector retrieval | Find semantically similar examples |
| Intent classifier | Predict the requested action |
| Slot / parameter extraction | Extract values and entities |
| LLM | Handle complex or ambiguous language when needed |

An embedding model represents sentences as vectors. Similar meanings often produce nearby vectors. At runtime, Jarvis embeds the new sentence and retrieves nearby labelled examples.

However, semantic similarity alone is unsafe for command execution. The system must separately resolve:
- ON versus OFF
- enable versus disable
- positive versus negative requests
- question versus command
- target app, person or device
- numeric values and units
- missing or conflicting parameters

### 3.2 Embedding model candidates

#### Candidate A: EmbeddingGemma 2

- Google on-device embedding model family.
- Relevant to semantic search and local retrieval.
- Designed for the Google AI Edge ecosystem.
- A candidate to benchmark on the target phone.

Reference: Google AI Edge documentation — https://ai.google.dev/edge

#### Candidate B: multilingual-e5-small

- Multilingual sentence embedding model.
- 384-dimensional embeddings.
- Model card lists support for 94 languages.
- MIT licence is listed in the model card.
- ONNX deployment is a possible route to test.

Reference: https://huggingface.co/intfloat/multilingual-e5-small

#### Candidate C: BGE-M3

- Multilingual retrieval model.
- Supports dense, sparse and multi-vector retrieval approaches.
- Covers more than 100 languages.
- Likely too heavy or unnecessarily complex for the first on-device implementation.

Reference: https://huggingface.co/BAAI/bge-m3

**Selection rule:** Do not select by headline benchmark alone. Benchmark on the actual Helio G95 and Jarvis dataset for intent retrieval quality, ON/OFF confusion, Hindi/Hinglish handling, noisy transcription, latency, RAM and battery impact.

### 3.3 Do we need a vector database?

Not initially.

For example, 15,000 vectors with 384 float32 values each require:

`15,000 × 384 × 4 = 23,040,000 bytes` (about 23 MB before database and index overhead).

That is manageable for an initial local implementation.

Recommended first version:
- Room for Android database access.
- SQLite for persistence.
- SQLite FTS5 for text search.
- Embeddings stored as BLOBs.
- Kotlin cosine similarity for vector retrieval.

Evaluate a dedicated vector index only if the memory or command corpus grows enough to justify it.

### 3.4 Gemma 4

Gemma 4 may be useful as an optional language-understanding fallback for complex or ambiguous requests, but it should not be required for simple commands such as switching on a torch.

A model's “on-device” label does not guarantee acceptable performance on every phone. The Realme 7 / Helio G95 is older hardware with constrained RAM and compute. Measure actual runtime, memory and thermal behaviour before committing to a model.

Recommended division:

| Task | Recommended method |
|---|---|
| Basic commands | Local intent detection |
| Similar phrase matching | Embedding retrieval |
| Parameter extraction | Deterministic parser / entity resolver |
| Complex ambiguous language | Optional LLM fallback |
| Long-form conversation | Optional cloud model |
| Memory retrieval | Local SQLite + embeddings |

Do not fine-tune Gemma merely to add paraphrases to a fixed command catalogue.

---

## 4. Local memory architecture

Use one local database foundation rather than scattering state across unrelated files and preferences.

### 4.1 Recommended storage

| Data | Storage |
|---|---|
| Command catalogue | Room / SQLite |
| Labelled command examples | Room / SQLite |
| Personal facts | Room / SQLite |
| Notes and reminders | Room / SQLite |
| Command logs | Room / SQLite |
| Checkpoints | Room / SQLite |
| App manuals | Room / SQLite or versioned local files |
| Embeddings | SQLite BLOBs |
| Audio recordings | Encrypted files, only when explicitly retained |
| Temporary audio buffer | Short-lived in-memory / controlled temporary storage |

### 4.2 Memory categories

- **Command catalogue:** Registered actions, parameters, permissions and risk.
- **Command examples:** Labelled phrases used for retrieval and evaluation.
- **Personal facts:** Names, birthdays and preferences the user explicitly asks Jarvis to remember.
- **Notes and reminders:** User-created information.
- **Command logs:** Execution result, timestamp, failure reason and relevant diagnostics.
- **Checkpoints:** Recovery state and application progress.
- **App manuals:** Versioned guidance for UI automation in third-party apps.
- **Recording metadata:** References to recordings that the user explicitly chose to save.

### 4.3 Memory rules

1. Do not save every conversation automatically as permanent memory.
2. Keep a short rolling audio buffer only for the listening feature; the original plan proposes roughly 2–3 minutes.
3. Retain recordings only when an explicit recording feature or user request requires it.
4. Separate durable facts from transient logs.
5. Support both exact text search and semantic memory search.
6. Provide a clear deletion mechanism.
7. Protect sensitive data with Android-supported encryption and access controls.

Example fact:

```json
{
  "type": "personal_fact",
  "subject": "Rohan",
  "attribute": "birthday",
  "value": "15 March"
}
```

---

## 5. Dataset engineering

Dataset quality is central to command accuracy. A larger dataset is not automatically a better dataset.

### 5.1 Dataset record format

Use JSONL as the canonical dataset format: one JSON object per line.

```json
{
  "id": "torch_on_0001",
  "text": "I need some light here",
  "intent": "torch_on",
  "parameters": {},
  "language": "en",
  "style": "indirect",
  "is_command": true,
  "requires_confirmation": false
}
```

Negative example:

```json
{
  "id": "torch_negative_0001",
  "text": "Is my flashlight working?",
  "intent": "unknown",
  "parameters": {},
  "language": "en",
  "style": "question",
  "is_command": false,
  "requires_confirmation": false
}
```

### 5.2 Initial dataset targets

These are proposed engineering targets, not universal scientific minimums.

| Dataset component | Initial target |
|---|---:|
| Simple commands | 40–60 examples per intent |
| Ambiguous commands | 80–120 examples per intent |
| Hard negatives | At least 20% of examples |
| Hindi / Hinglish | Explicit coverage for applicable intents |
| Noisy speech examples | 10–15% |
| Frozen evaluation set | 15% |
| Development validation set | 15% |

Avoid creating thousands of near-identical synthetic paraphrases. Diversity, correct labels and realistic speech matter more than raw count.

### 5.3 Phrase coverage

For each intent, include:
- Direct commands.
- Natural conversational requests.
- Indirect requests.
- Short forms.
- Polite forms.
- Informal language.
- Hindi and Hinglish where relevant.
- Common speech-to-text errors.
- Different word orders.
- Relevant contextual references.

For `torch_on`, examples may include:
- “Turn on the torch.”
- “I need some light.”
- “It's dark here.”
- “Torch chalu kar.”
- “Light on kar do.”

Also include negative and opposite examples, including:
- “Turn the torch off.”
- “Is the torch on?”
- “Don't turn on the torch.”
- “How much battery does the torch use?”

### 5.4 Dataset creation process

1. **Command inventory:** Extract every finalized command from the approved command plan. Give each a stable intent ID, parameter schema, permission level and risk level.
2. **Phrase generation:** Generate varied natural expressions in English, Hindi and Hinglish, including indirect language and realistic transcription errors.
3. **Label verification:** Check each phrase's intent, parameters, language and command status. Reject ambiguous or contradictory examples.
4. **Dataset validation:** Remove duplicates, check class balance, find conflicting labels and split data into train, validation and test sets.

### 5.5 Preventing unnecessary retraining

Keep the embedding model separate from the labelled example store.

When a new phrase is approved:
1. Validate its intent and parameters.
2. Generate its embedding using the existing model.
3. Add the phrase, label and embedding to the local store.
4. Run regression tests.

This should not require retraining the embedding model.

Adding a new intent may require a new registered executor and updated tests. It should not automatically require retraining the language model.

### 5.6 Evaluation

Proposed initial release gates:

| Metric | Proposed target |
|---|---:|
| Intent accuracy | ≥98% |
| Parameter extraction | ≥97% |
| Critical ON/OFF confusion | 0 incorrect executions in test set |
| Unknown-command rejection | ≥98% |
| Supported command execution success | ≥98% in test cases |

These targets must be evaluated on a representative, held-out dataset. They are not guarantees.

Test:
- Different speaking speeds.
- Indian English accents.
- Background noise.
- Similar-sounding commands.
- Multi-command sentences.
- Missing parameters.
- Questions that are not commands.
- Contradictory commands.
- Commands that conflict with current device state.

A low-confidence or ambiguous command must lead to a clarification, not a guess.

---

## 6. Android device access: BROM, bootloader, root, Shizuku and ROM

This section contains device-level research and safety notes. Do not flash or unlock based only on a general description. Verify the exact model and firmware first.

### 6.1 Simplified Android boot chain

A simplified MediaTek boot sequence is:

1. **BROM:** Boot ROM code built into the chip.
2. **Preloader:** Early device-specific boot stage.
3. **LK:** Little Kernel / bootloader stage.
4. **Android kernel.**
5. **Android operating system.**

BROM is low-level code that runs before the normal Android system. Its service communication mode can allow compatible tools to communicate with the MediaTek chip.

**BROM access does not automatically mean the bootloader is unlocked.**

### 6.2 mtkclient

`mtkclient` is a community-developed MediaTek utility used for operations including reading, writing and modifying device partitions.

Project: https://github.com/bkerler/mtkclient

The Realme 7 family uses the MediaTek MT6785 / Helio G95 platform. Community device documentation is available at:

https://realme-mt6785-devs.github.io/RM6785-docs/

The community documentation describes an mtkclient-based route and notes important conditions, including:
- Realme UI 2.0 as the documented starting software.
- OEM unlocking enabled.
- Data erasure.
- Further LK modification to enable fastboot.

**Important:** BROM communication does not automatically make fastboot work. The documented procedure describes an additional LK step. Do not assume that the procedure works identically across all firmware builds.

Before any attempt, verify:
- Exact Realme model number.
- Current Realme UI version.
- Full firmware build number.
- OEM unlocking availability.
- BROM communication compatibility.
- Correct firmware and LK files.
- Backup and recovery method.

A wrong low-level operation can brick the phone. Keep the phone's data backed up and do not proceed without a device-specific recovery plan.

### 6.3 Root and Magisk

Root gives approved processes elevated privileges. Magisk is a widely used Android root management solution.

Root can enable some operations unavailable to ordinary apps, but:
- Root does not automatically make Accessibility gestures faster.
- Root does not guarantee that Android will never kill a process.
- Root does not bypass every Android security boundary.
- Root can affect OTA updates, app compatibility and device integrity checks.

Magisk project: https://github.com/topjohnwu/Magisk

### 6.4 Shizuku

Shizuku allows apps to use certain system APIs through a service running with ADB or root privileges.

Documentation: https://shizuku.rikka.app/

Shizuku can provide access to some operations that ordinary apps cannot perform. It does not grant every system permission, and Android restrictions still apply.

Recommended privilege order:
1. Native Android APIs.
2. Shizuku for operations that genuinely need its access.
3. Root only where Shizuku and normal APIs cannot meet the requirement.

### 6.5 Custom ROM

A custom ROM replaces the device's Android system build. Root and custom ROM are separate concepts: installing a custom ROM does not automatically mean the phone is rooted.

The Evolution X `salaa` device listing was identified as an Android 16 build dated 18 April 2026, version 11.6.3. The listing indicated that the build was no longer maintained, so ongoing updates and support should not be assumed.

Device listing: https://xdaforums.com/t/rom-16-0-salaa-official-evolution-x-04-18-26.4760562/

**Recommendation:** Unlock and root stock Android only after verifying the device-specific procedure; test Jarvis for several weeks; treat custom ROM installation as a separate project. Do not install an unmaintained ROM merely to obtain a newer Android version.

---

## 7. Corrections and risks in the command plan

The command plan is a feature inventory, not proof that every listed Android operation is possible on every OS version or OEM build.

| Command / claim | Required correction or validation |
|---|---|
| Unlock phone using stored PIN | Do not assume Accessibility can securely unlock the keyguard. Keep authentication under Android's control. |
| Record screen without confirmation | MediaProjection requires user consent. Android 14+ requires consent for each capture session. |
| Root means app is never killed | Incorrect. Root does not remove Android background execution limits. |
| Root makes Accessibility faster | Not inherently true. |
| Wi-Fi toggle through a normal app | Restricted on modern Android; validate an approved privileged route or use a settings panel. |
| Wireless debugging toggle | Do not assume Shizuku can silently enable and pair wireless debugging. |
| Connect to saved Wi-Fi | API restrictions and OEM behaviour need real-device testing. |
| Emergency photo from lock screen | Validate camera, keyguard and privacy restrictions. |
| CPU temperature and clock speed | Hardware and kernel interfaces vary; values may not be available. |
| WhatsApp / Instagram automation | Screen automation is fragile and must be retested after app updates. |

Relevant Android references:
- Wi-Fi restrictions: https://developer.android.com/develop/connectivity/wifi/wifi-permissions
- MediaProjection: https://developer.android.com/media/grow/media-projection
- Background execution limits: https://developer.android.com/about/versions/oreo/background
- AccessibilityService: https://developer.android.com/reference/android/accessibilityservice/AccessibilityService

### Security rules

- Never allow an LLM to generate arbitrary shell commands and execute them with root privileges.
- The model may select only from registered, allowlisted functions.
- Validate all parameters in Kotlin before execution.
- Require confirmation for destructive, sensitive or externally visible actions.
- Voice recognition is not authentication. A recording or cloned voice can imitate the owner.
- Sensitive actions need Android device authentication, a PIN or another independent confirmation mechanism.
- Log action results without unnecessarily storing sensitive content.

Example: `set_wifi(false)` can be an approved registered operation. An arbitrary shell string generated by a language model must never be passed directly to a privileged shell.

---

## 8. Phased implementation roadmap

### Phase 0 — Project audit and command freeze

Tasks:
- Inspect the current Android project and exact-keyword implementation.
- Review existing project issues and known fixes.
- Extract all finalized commands.
- Create a central command catalogue.
- Identify duplicates, unsupported actions and risky commands.

Deliverable: Approved command specification.

### Phase 1 — NLP architecture and benchmark

Tasks:
- Test EmbeddingGemma 2.
- Test multilingual-e5-small.
- Build a small pilot dataset.
- Test English, Hindi and Hinglish.
- Benchmark latency, RAM and battery impact on the actual device.

Deliverable: Selected embedding model and runtime.

### Phase 2 — Dataset engineering

Tasks:
- Generate natural phrase variations.
- Create hard negative examples.
- Add realistic transcription errors.
- Verify labels and parameters.
- Create train, validation and frozen test splits.

Deliverable: Versioned, validated dataset.

### Phase 3 — NLP engine

Tasks:
- Implement text normalization.
- Implement intent detection.
- Implement embedding retrieval.
- Implement parameter extraction.
- Implement confidence thresholds.
- Implement clarification handling.

Deliverable: NLP engine that can be tested independently of Android actions.

### Phase 4 — Model evaluation and training

Tasks:
- Run a baseline.
- Compare candidate models.
- Train a lightweight classifier only if required.
- Evaluate unseen phrases.
- Test false positives and ON/OFF confusion.

Deliverable: Tested model and evaluation report.

### Phase 5 — Android integration

Tasks:
- Replace exact-keyword matching.
- Integrate the NLP engine.
- Build the command dispatcher.
- Connect approved Android functions.
- Add execution feedback and error handling.

Deliverable: Natural-language-controlled Jarvis.

### Phase 6 — Local memory

Tasks:
- Integrate Room and SQLite.
- Implement command logs.
- Implement notes and personal facts.
- Add semantic memory search.
- Add checkpoint and recovery mechanisms.

Deliverable: Persistent offline Jarvis memory.

### Phase 7 — Device-level permissions

Tasks:
- Test Accessibility.
- Integrate Shizuku.
- Test root-dependent features.
- Validate third-party app automation.
- Implement permission recovery and diagnostics.

Deliverable: Reliable Android command execution.

### Phase 8 — Final optimization

Tasks:
- Battery testing.
- Background listening.
- Latency testing.
- Voice authentication.
- Security testing.
- Optional custom ROM migration.

Deliverable: Stable Jarvis release.

---

## 9. First implementation milestone

Do not generate the entire dataset before proving the architecture.

Start with 10–12 intents:

| Category | Initial intents |
|---|---|
| Light | `torch_on`, `torch_off` |
| Volume | `volume_up`, `volume_down` |
| Connectivity | `wifi_on`, `wifi_off` |
| Navigation | `go_home`, `go_back` |
| Screen | `take_screenshot`, `lock_phone` |
| Memory | `add_note`, `recall` |

Create approximately 500–700 carefully labelled examples for this pilot.

Run the complete flow:

1. Speech-to-text produces the sentence.
2. Embedding retrieval finds similar examples.
3. Intent classification identifies the action.
4. Parameter validation succeeds.
5. Permission and safety checks pass.
6. The registered executor runs.
7. Jarvis verifies the result.
8. Jarvis responds and logs the outcome.

Only expand the catalogue after the pilot meets the agreed evaluation gates.

---

## 10. Proposed technology stack

| Layer | Proposed technology |
|---|---|
| Android app | Kotlin |
| Voice input | Android speech recognition / offline STT evaluation |
| Wake word | Lightweight wake-word engine |
| Embeddings | EmbeddingGemma 2 / multilingual-e5-small benchmark |
| Inference | LiteRT or ONNX Runtime Mobile, based on compatibility tests |
| Intent detection | Lightweight classifier + vector retrieval |
| Parameter extraction | Kotlin parser + entity resolver |
| Complex language fallback | Gemma 4 / optional cloud LLM |
| Local database | Room + SQLite |
| Text search | FTS5 |
| Vector search | Local cosine similarity |
| UI automation | AccessibilityService |
| Privileged access | Shizuku |
| Root | Magisk |
| Custom ROM | Evolution X, deferred |
| Testing | Offline dataset evaluation + real-device testing |

This stack is proposed, not yet fully validated on the target phone. Runtime compatibility and performance must be measured before implementation is locked.

---

## 11. Engineering rules

1. Do not train an embedding model from scratch.
2. Do not fine-tune Gemma just to understand a fixed command catalogue.
3. Do not use vector similarity as the only decision mechanism.
4. Do not let an LLM directly execute shell commands.
5. Do not generate synthetic data without label checks.
6. Do not allow near-duplicate paraphrases to leak across train and test splits.
7. Do not start root and custom-ROM experiments while the NLP architecture is still changing.
8. Do not permanently store every microphone recording.
9. Do not assume Accessibility or Shizuku can bypass Android security restrictions.
10. Do not add commands without updating the catalogue, executor and regression tests.

---

## 12. Research references

### NLP and models
- Google AI Edge: https://ai.google.dev/edge
- multilingual-e5-small: https://huggingface.co/intfloat/multilingual-e5-small
- BGE-M3: https://huggingface.co/BAAI/bge-m3
- Gemma: https://ai.google.dev/gemma

### Android and device access
- Android Room: https://developer.android.com/training/data-storage/room
- Shizuku: https://shizuku.rikka.app/
- Android Wi-Fi permissions: https://developer.android.com/develop/connectivity/wifi/wifi-permissions
- Android MediaProjection: https://developer.android.com/media/grow/media-projection
- Android background execution: https://developer.android.com/about/versions/oreo/background
- Android AccessibilityService: https://developer.android.com/reference/android/accessibilityservice/AccessibilityService

### Realme 7 / MediaTek
- RM6785 community documentation: https://realme-mt6785-devs.github.io/RM6785-docs/
- mtkclient: https://github.com/bkerler/mtkclient
- Evolution X `salaa` listing: https://xdaforums.com/t/rom-16-0-salaa-official-evolution-x-04-18-26.4760562/

---

## 13. Final engineering direction

The language-understanding system must remain independent from Android execution.

This separation means:
- A new phrase can be added without retraining the embedding model.
- An embedding model can be replaced without rewriting Android command functions.
- Android permissions can change without redesigning NLP.
- A new command can be registered with its schema, executor and tests.
- The same NLP engine can be evaluated on a computer before it is integrated into the phone.

**Immediate next action:** Complete Phase 0 by auditing the current Jarvis repository and replacing the informal command list with a versioned command catalogue. Then build the 10–12-intent pilot and benchmark the candidate embedding models before producing the full dataset.

**Do not treat this document as flashing instructions.** Any bootloader, BROM, root or ROM operation requires exact device and firmware verification, a backup and a device-specific recovery plan.
