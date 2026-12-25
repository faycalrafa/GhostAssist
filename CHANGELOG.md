# Changelog

All notable changes to **GhostAssist** are documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.1.0] - 2026-12-25

Ghost Companion overhaul, Phonon Voices TTS, programmable Voice Actions, long-press voice listening, and Circle-to-Search Lens/Voice Q&A (`com.ghostassist.app`, `versionCode = 2`).

### Added
- **Phonon Voices Companion TTS (`voice/`, `ui/settings/`)**:
  - Added `PhononEngineManager`, `GhostTtsManager`, and `PhononTtsCard` in Settings with release parsing, state resolution, EN/FR/AR locale detection, and sentence-boundary speech chunking.
- **Programmable Voice Actions (`domain/`, `data/`, `voice/`, `ui/voice/`)**:
  - Added `VoiceActionModels`, `VoiceActionRepository`, `VoiceActionExecutor`, `VoiceActionsViewModel`, `VoiceActionsScreen`, `InstalledAppPickerDialog`, `VoiceActionEditorDialog`, and navigation drawer route (`AppScreen`, `AppNavHost`).
  - Supports longest-keyword matching, spoken tail capture, punctuation/disabled filtering, CRUD, and default reset.
- **Long-Press Voice Listening & STT Pipeline (`voice/`, `companion/overlay/`)**:
  - Added `GhostSpeechRecognizer` and `GhostOverlayVoiceController` wired to the Ghost overlay and Phonon reply routing.
- **New Ghost Moods, Props, Thunder SFX & Sandbox (`companion/`, `ui/ghost/`, `res/raw/`)**:
  - Added `GhostMood.TYPING` (mini-keyboard prop, decays back to keyboard peek) and `GhostMood.ON_CALL` (phone prop driven by `GhostCallMonitor`).
  - Added synthesized thunder sound effect (`res/raw/sfx_thunder.wav`, `GhostSoundEffects`) triggered on the `BOO` trick.
  - Added `GhostVectorProps` and `GhostSandboxCard` inside `GhostPlaygroundScreen`.
- **Overlay Tuck Notification, Outside-Tap Popups & First-Boot Onboarding (`companion/overlay/`, `ui/onboarding/`)**:
  - Added `GhostTuckNotificationHelper`, `GhostUntuckReceiver`, `GhostSecondaryWindows`, and `FirstBootOnboardingScreen` (with default overlay ON and updated `SetupPermissionsScreen`).
- **Google Lens Share Launcher & Tests (`companion/overlay/`, `res/values*/`, `test/`)**:
  - Added `CircleSearchLensLauncher` with encoded fallback search URL.
  - Added `strings_voice_tts.xml` with 100% EN/FR/AR parity and unit tests (`VoiceActionMatcherUnitTest`, `OverlayLifecycleUnitTest`, `PhononAndTtsUnitTest`).

### Changed
- **Overlay Re-Attach Lifecycle & Keyboard UX**:
  - Fixed overlay re-attach lifecycle (`ServiceLifecycleOwner`, `OverlayWindowLayoutHelper`, `GhostOverlayWindowManager`, `GhostAccessibilityService`) so tuck/untuck preserves `overlayEnabled`.
  - Enlarged Ghost display box, added typing position memory, moved `:cmd` badge above Ghost, and added outside-tap popup dismissal (`GhostBrainTypes`, `GhostCompanionBrain`, `GhostVectorCanvas`, `GhostOverlayMenuCard`, `GhostKeyboardPeekChip`).
- **Circle-to-Search Overhaul**:
  - Updated `CircleSearchOverlay` with Google Lens share, Voice Q&A routed via `GhostOverlayVoiceController`, and silent Phonon TTS replies.
- **Documentation Sync**:
  - Updated `android-app/CONTEXT.md` and `icm/docs/features.md` to reflect new packages and features.

### Removed
- Removed the in-app Ghost overlay layer (`InAppGhostLayer.kt` and `GhostSpeechBubble.kt`) in favor of the system-wide accessibility overlay.

## [1.0.0] - 2026-12-25

Complete clean-slate rebuild of TextMorph as **GhostAssist** (`com.ghostassist.app`, `versionCode = 1`).

### Added
- **Living Ghost Companion (`companion/`)**:
  - Pure-Kotlin `ScreenGeometry` and `GhostCompanionBrain` with spring-damper physics, obstacle avoidance, edge peeking, LTR/RTL reading-line eye sweep, idle sleep/wake, drag `HELD` state, reduced-motion stillness, and trick cycle (`BOO` with thunder flash, `UMBRELLA`, `POOF` teleport burst).
  - Jetpack Compose `GhostVectorCanvas` with dynamic 3-scallop rippling silhouette, blinking gaze-tracked eyes, reading glasses, rosy happy cheeks, orbiting `WORKING`/`THINKING` progress arc, and `LISTENING` halo.
  - `GhostSpeechBubble`, `GhostThunderEffect`, `GhostDialogueBank`, and `InAppGhostLayer`.
- **System-Wide Overlay, Keyboard `:cmd` Engine & Circle or Search (`companion/input/`, `companion/overlay/`)**:
  - `GhostAccessibilityService`, `GhostOverlayWindowManager`, `OverlayWindowLayoutHelper`, `GhostOverlayMenuCard`, and `GhostKeyboardPeekChip`.
  - `InputIntentResolver` with word-boundary `:cmd` parsing (`:fix` strictly wrapped in `<source_text>...</source_text>` non-execution prompt, `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`, custom `:cmd`, `:icm:<slug>`, and `DirectPromptReply` fallback) plus `InputUndoBuffer`.
  - `CircleSearchGeometry` and `CircleSearchOverlay` freeze-frame lasso selection with bitmap cropping, Accessibility node intersection, and Ask Ghost / Web Search / Translate / Copy actions.
  - `ScreenSummarizeCoordinator` for clean screen summaries and `ProcessTextActivity` for `ACTION_PROCESS_TEXT`.
- **On-Device ICM Factory Engine (`icm/`, `icm/runtime/`)**:
  - File-backed `IcmWorkspaceStore`, `IcmMarkdownCodec`, `IcmZipCodec` (with Zip-Slip protection), `FactoryRepository`, and `RunArchiver` enforcing One Active Run per factory and per-factory archive `INDEX.md` indexing.
  - 5 built-in starter factories: `software-feature` (`:icm:feature`), `deep-research` (`:icm:research`), `writing-editing` (`:icm:write`), `screen-automation` (`:icm:automate`), and `study-summary` (`:icm:study`).
  - System-enforced single-task isolation via `ContextAssembler` (8k-token cap pre-flight), `SubagentLeaseStore` (45s atomic leases with orphan sweeping), `StageCheckEvaluator` (`HUMAN_CHECK`, `SCHEMA_REGEX`, `MODEL_JUDGE`), `SubagentIsolationRuntime`, `ThinOrchestrator` (`HUMAN_APPROVAL` and `AUTO_PROCEED` gates, fail-stop fanout), and `IcmRunnerForegroundService`.
- **Fresh-Session Multi-Engine LLM Layer (`llm/`)**:
  - `LlmSession` and `LlmSessionFactory` guaranteeing unique `sessionId`, zero carryover, disposal guards, `GpuInferenceGate` mutual exclusion, and `sanitizeNoThinking`.
  - LiteRT-LM, llama.cpp (GGUF + optional `mmproj`), and stateless OpenAI-compatible Cloud API engines with internal `filesDir/models/` storage isolation.
- **Optional Wake Word & Local Ktor API (`voice/`, `server/`)**:
  - Offline Sherpa-ONNX wake word spotter (`WakeWordTrigger`, `WakeWordSpotter`, `VoiceCommandManager`, `WakeWordForegroundService`) triggering the Ghost `LISTENING` mood.
  - Embedded Ktor CIO server on `127.0.0.1:8080` exposing `/v1/models`, `/v1/chat/completions`, `/api/v1/factories`, `/api/v1/runs`, and `/api/v1/runs/{id}/events` (SSE).
- **Linear/Obsidian UI, EN/FR/AR i18n & Full App Screens (`theme/`, `ui/`, `res/values*/`)**:
  - Dark default (`#111113`) and Light (`#FAFAFA`) tokens, 1dp hairlines, zero Material tint, Noto Kufi Arabic RTL font, and 100% EN/FR/AR string parity (`StringsParityUnitTest`).
  - Navigation drawer, Factories Hub, Factory Studio (visual stage/rule/template builder + SAF ZIP import/export), Run Inspector (active run, gate controls, subagent audit cards, artifact viewer), Ghost Playground & `:cmd` manager, Model Hub, Settings, Setup Permissions, Dev Logs, About, and Changelog.
- **Atomic Persistence (`data/`) & Pure Domain (`domain/`)**:
  - `AtomicJsonStore`, `SettingsRepository`, `CommandRepository`, and `UpdateRepository` (`faycalrafa/GhostAssist`).
  - 54 unit tests across domain, string parity, repositories, LLM session isolation, ICM workspace/runtime, Ghost brain/geometry, input intent/Circle or Search, and local server/voice.

### Changed
- Rebranded application ID, namespace, Gradle root project, manifest, theme, icons, updater repository, and release workflow from TextMorph to **GhostAssist** (`com.ghostassist.app`, `v1.0.0`, `GhostAssist-v1.0.0.apk`, `GhostAssist-Release-APK`).
- Rebuilt documentation (`README.md`, `CHANGELOG.md`, `icm/docs/history.md`, `icm/docs/features.md`, `android-app/CONTEXT.md`) for GhostAssist.
- Preserved `android-app/app/keystore/release.keystore`, `android-app/repo/`, and `android-app/app/src/main/assets/kws/`.

### Removed
- Removed all legacy `com.textmorph.*` sources, tests, and old PNG launcher icons.
- Removed legacy TextMorph chat-session carryover, monolithic agent daemon/SQLite event-sourcing scaffolding, and legacy TextMorph release notes from `CHANGELOG.md`.
