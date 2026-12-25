# GhostAssist

> System-wide living Ghost Companion and on-device ICM Factory engine for Android (`com.ghostassist.app`).

GhostAssist combines a draggable, animated system-wide **Ghost Companion** with an on-device **Iterative Context Management (ICM) Factory engine** that enforces single-task, zero-history subagents. It runs local models via **LiteRT-LM** and **llama.cpp (GGUF)**, or connects to **OpenAI-compatible Cloud APIs**, inside a flat Linear/Obsidian Jetpack Compose UI with full English, French, and Arabic (RTL) parity.

---

## Core Capabilities

- **Living Ghost Companion (`companion/`)** — Draggable, autonomous screen pet built with spring-damper physics, obstacle avoidance, edge peeking, gaze-tracked eyes, reading glasses (LTR/RTL line sweep), happy wiggle & cheeks, `BOO` + lightning flash, scalloped `UMBRELLA`, `POOF` teleport burst, `SLEEP`/`z z`, orbiting `WORKING`/`THINKING` ring, `LISTENING` halo, and reduced-motion stillness.
- **Keyboard Mode & `:cmd` Engine (`companion/input/`)** — Docks smoothly to the center-right (or center-left in RTL) edge when the soft keyboard opens. Parses prefix/suffix/middle word-boundary triggers:
  - `:fix` — Strict non-executing proofread wrapped in `<source_text>...</source_text>` (fixes grammar, spelling, and punctuation only; never answers or runs instructions inside the source text).
  - `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`, and custom `:cmd` entries — In-place transforms with multi-step **Undo**.
  - `:icm:<slug>` — Launches a matching ICM Factory directly from any text field.
  - Plain text without a `:cmd` — Replies in-place (`DirectPromptReply`).
- **Circle or Search & Screen Assist (`companion/overlay/`)** — Freeze-frame lasso selection over any app that crops the screenshot and hit-tests Accessibility nodes for **Ask Ghost**, **Web Search**, **Translate**, or **Copy**. Includes one-tap **Summarize Screen**, clean API 30+ screenshots (overlay hidden briefly during capture), and `ACTION_PROCESS_TEXT` selection support.
- **On-Device ICM Factory Engine (`icm/`, `icm/runtime/`)** — File-backed Markdown/JSON factory workspaces with 5 starter factories (`software-feature`, `deep-research`, `writing-editing`, `screen-automation`, `study-summary`), visual **Factory Studio**, ZIP export/import with Zip-Slip protection, **One Active Run** enforcement, and run archiving (`INDEX.md` ledger per factory).
- **System-Enforced Single-Task Subagents (`icm/runtime/`, `llm/`)** — Every stage and `SLICE_FANOUT` slice runs inside a fresh zero-history `LlmSessionFactory` session guarded by `GpuInferenceGate` and file-backed 45-second leases (`SubagentLeaseStore`). `ContextAssembler` enforces an 8k-token cap pre-flight; `StageCheckEvaluator` writes `check.md` (`pass` / `fail: <reason>`) with fail-stop execution and `HUMAN_APPROVAL` / `AUTO_PROCEED` gate policies.
- **Multi-Engine Model Hub (`llm/`)** — LiteRT-LM (`.litertlm`), llama.cpp (`.gguf` + optional `mmproj`), and stateless OpenAI-compatible Cloud API presets (per-preset API key preservation and `/models` discovery), stored privately in `filesDir/models/`.
- **Optional Local Server & Wake Word (`server/`, `voice/`)** — Embedded Ktor CIO localhost server on `127.0.0.1:8080` (`/v1/models`, `/v1/chat/completions`, `/api/v1/factories`, `/api/v1/runs`, `/api/v1/runs/{id}/events` SSE) and optional offline Sherpa-ONNX keyword spotting (`assets/kws/`).
- **Linear/Obsidian UI & EN/FR/AR Parity (`theme/`, `ui/`)** — Dark default (`#111113`) and Light (`#FAFAFA`) themes with 1dp hairlines, zero Material elevation tint, Noto Kufi Arabic typography with RTL layout, and 100% EN/FR/AR key parity verified by `StringsParityUnitTest`.

---

## Architecture

| Layer | Package / Path | Responsibility |
|---|---|---|
| Domain | `com.ghostassist.app.domain` | Pure Kotlin models (`GhostModels`, `CommandModels`, `IcmModels`, `EngineModels`, `SettingsModels`), zero `android.*` imports |
| Utilities | `com.ghostassist.app.util` | `AppLogger`, crash handler, native flight recorder, clipboard, permissions, `TokenEstimator` |
| Data | `com.ghostassist.app.data` | `AtomicJsonStore`, `SettingsRepository`, `CommandRepository`, `UpdateRepository` |
| LLM Engines | `com.ghostassist.app.llm` | `LlmSessionFactory`, `GpuInferenceGate`, LiteRT-LM, llama.cpp, OpenAI Cloud API, internal storage |
| ICM Store | `com.ghostassist.app.icm` | `IcmWorkspaceStore`, `IcmMarkdownCodec`, `BuiltInFactories`, `FactoryRepository`, `IcmZipCodec`, `RunArchiver` |
| ICM Runtime | `com.ghostassist.app.icm.runtime` | `ContextAssembler`, `StageCheckEvaluator`, `SubagentLeaseStore`, `SubagentIsolationRuntime`, `ThinOrchestrator`, `IcmRunnerForegroundService` |
| Companion | `com.ghostassist.app.companion` | `ScreenGeometry`, `GhostCompanionBrain`, `GhostVectorCanvas`, `GhostSpeechBubble`, `GhostThunderEffect`, `InAppGhostLayer`, `input/`, `overlay/` |
| Voice | `com.ghostassist.app.voice` | Optional Sherpa-ONNX wake word spotter & foreground service |
| Server | `com.ghostassist.app.server` | Optional Ktor CIO localhost OpenAI & ICM SSE server |
| Theme & UI | `com.ghostassist.app.theme`, `com.ghostassist.app.ui` | Linear/Obsidian tokens, Navigation, Factories Hub, Factory Studio, Run Inspector, Ghost Playground, Model Hub, Settings |

---

## Documentation

- Agent & workspace rules: [`AGENTS.md`](AGENTS.md)
- Android module context: [`android-app/CONTEXT.md`](android-app/CONTEXT.md)
- ICM workspace overview: [`icm/CONTEXT.md`](icm/CONTEXT.md)
- Feature catalog: [`icm/docs/features.md`](icm/docs/features.md)
- Change ledger: [`icm/docs/history.md`](icm/docs/history.md)
- Release notes: [`CHANGELOG.md`](CHANGELOG.md)

---

## Building & Verification

Unit tests and APKs:

```bash
cd android-app
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Repository integrity checks (run from the repository root):

```bash
python3 -I icm/_tools/links.py
python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets
python3 -I icm/_tools/check_icm.py
```

Signed release builds are produced by [`.github/workflows/release.yml`](.github/workflows/release.yml) and use the preserved keystore at `android-app/app/keystore/release.keystore`.
