# GhostAssist feature catalog

Canonical inventory of GhostAssist features. Updated in `icm/specs/04-verify` (`icm/_rules/12-feature-catalog.md`).

| Feature | Area | Purpose |
|---|---|---|
| Living Ghost Companion | `companion/` | Autonomous, draggable, animated system-overlay screen pet with spring physics, eye tracking, reading glasses, happy wiggle, BOO+thunder SFX, umbrella, POOF teleport, `TYPING` mini-keyboard, `ON_CALL` phone handset, sleep/zzz, obstacle avoidance, reduced-motion mode, temporary tuck notification, and keyboard peek with remembered typing position |
| Keyboard Mode & `:cmd` Engine | `companion/input/` | Docks center-right (center-left RTL) on soft keyboard, detects `:fix` (non-executing `<source_text>` proofread), `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`, custom `:cmd`, `:icm:<slug>`, replies in-place with multi-step Undo |
| Circle or Search | `companion/overlay/` | Freeze-frame lasso selection over any app: crops bitmap + hit-tests Accessibility nodes → Ask Ghost (Voice) / Google Lens Web Search / Copy |
| Screen Summarize & ProcessText | `companion/overlay/`, `ui/selection/` | One-tap screen summary, floating Q&A grounded in Accessibility hierarchy and clean API 30+ screenshots, and `ACTION_PROCESS_TEXT` transform dialog |
| In-App ICM Engine & Factories | `icm/` | On-disk Markdown/JSON workspaces, 5 starter factories (`software-feature`, `deep-research`, `writing-editing`, `screen-automation`, `study-summary`), Factory Studio builder, SAF ZIP import/export (Zip-Slip guarded), One-Active-Run & archive |
| System-Enforced Single-Task Subagents | `icm/runtime/` | `ThinOrchestrator`, `ContextAssembler` (8k token cap), `SubagentLeaseStore` (45s atomic leases), `LlmSessionFactory` (fresh zero-history session per slice), `StageCheckEvaluator` (`check.md` fail-stop gate), immutable audit trail |
| Multi-Engine Model Hub | `llm/`, `ui/models/` | On-device LiteRT-LM, llama.cpp (GGUF + `mmproj`), and stateless OpenAI-compatible Cloud API presets with internal storage isolation (`filesDir/models/`) and Start/Stop controls |
| Local Ktor API & SSE | `server/` | Embedded `127.0.0.1:8080` OpenAI-compatible endpoints (`/v1/models`, `/v1/chat/completions`) plus ICM Factory/Run SSE EventFeed (`/api/v1/factories`, `/api/v1/runs`, `/api/v1/runs/{id}/events`) |
| Voice, Phonon TTS & Wake Word | `voice/`, `ui/voice/` | Long-press speech-to-text listening, programmable keyword Voice Actions (call, email, open app, Chrome search, URL, ask Ghost), Phonon Voices companion TTS (`com.novelarrow.phonon`) for silent read-aloud replies, plus optional offline Sherpa-ONNX keyword spotting |
| Linear/Obsidian UI & EN/FR/AR i18n | `theme/`, `ui/` | Flat hairline Dark/Light design system, Noto Kufi Arabic RTL, full trilingual parity (`StringsParityUnitTest`), First-boot Onboarding, Factories Hub, Studio, Run Inspector, Ghost Playground, Voice Actions, Settings, Permissions, Dev Logs, About & Changelog |
| Atomic Repositories & Updater | `data/` | `AtomicJsonStore`, `SettingsRepository`, `CommandRepository`, `VoiceActionRepository`, and GitHub Releases updater (`faycalrafa/GhostAssist`) |
