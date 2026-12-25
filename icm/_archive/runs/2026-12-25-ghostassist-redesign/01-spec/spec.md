# Specification — GhostAssist Complete Redesign

- Status: auto-approved 2026-12-25 (auto-proceed)

## Goal

Restructure TextMorph from the ground up into **GhostAssist** (`com.ghostassist.app`, `v1.0.0`, GitHub repo `faycalrafa/GhostAssist`): an Android app built around a **living, autonomous Ghost Companion** drawn over any screen (ported faithfully from `faycalrafa.github.io`), a **Linear/Obsidian flat UI** (matching GhostDesk and BookReader), a **Keyboard Mode `:cmd` engine**, **Circle or Search**, and a full **on-device ICM Factory engine with system-enforced fresh single-task subagents**.

## Requirements

1. **Rebrand & Repo Rename**:
   - Package `com.ghostassist.app`, app name `GhostAssist`, `versionCode = 1`, `versionName = "1.0.0"`, Ghost vector launcher icon from GhostDesk, permanent `release.keystore` preserved for both debug and release.
   - GitHub repository renamed to `faycalrafa/GhostAssist` after green verification. Local directory stays `/home/faycal/perso/TextMorph` during execution to avoid breaking active workspace paths.
2. **Linear / Obsidian UI/UX & Trilingual i18n**:
   - Dark theme default (`#111113` canvas, `#171719` bar, `#1B1B1E` card, `#1E1E21` elevated, `#262629` active, `#F4F4F5` monochrome CTA, `#E4E4E7` ink, `#8E8E93` muted); Light mirror (`#FAFAFA` / `#FFFFFF`).
   - Zero shadows, zero Material tint, flat `1dp` hairlines (`White8`/`Black8`), reserved semantic accents (`#8FB2F2` code/cmd, `#4ADE80` ok, `#D9A85B` warn, `#F87171` err).
   - 100% key parity across `en`, `fr`, `ar` (RTL + Noto Kufi Arabic) verified by `StringsParityUnitTest`.
   - Responsive `FlowRow(Arrangement.spacedBy(8.dp))`, `44dp–48dp` touch targets, `readingColumn()` max `720dp`.
3. **Living Ghost Companion (System-Wide + In-App)**:
   - Drawn over any app via `TYPE_ACCESSIBILITY_OVERLAY` with `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN` (never steals focus or dismisses soft keyboards) AND rendered inside GhostAssist itself.
   - Exact visual port of `GhostSvg.tsx` / `ghost.css`: rippling 3-scallop hem, `#38BDF8 → #0284C7 → #1D4ED8` gradient + facet + shade, 4.6s blink cycle, gaze-tracking pupils, moods: `CALM`, `READ` (round glasses + line sweep LTR/RTL), `HAPPY` (curved eyes, rosy cheeks, wiggle, waving arms), `BOO` (open mouth, jump, lightning flash), `UMBRELLA` (white scalloped umbrella + raised arm), `POOF`→`POP` (6 `#93C5FD` radiating mist circles + teleport), `SLEEP` (closed eyes + floating `z z`), `PEEK_KEYBOARD`, `THINKING`/`WORKING` (cobalt progress ring), `LISTENING` (halo).
   - Autonomous spring-damper physics (`GhostCompanionBrain`) + obstacle avoidance (`ScreenGeometry`) + edge peek pass-through + free dragging + drag-to-tuck + double-tap trick cycle + quiet/reduced-motion/size settings + trilingual dialogue bubbles.
4. **Exploring Mode Tap Menu (Keyboard Closed)**:
   - Single-tap opens a collision-aware Obsidian action bubble: **Summarize Screen**, **Circle or Search** (freeze screen → lasso/circle → crop bitmap + hit-test Accessibility text → Ask Ghost / Web Search / Translate / Copy), **Ask Ghost**, **Run ICM Factory**, **Play Trick / Tuck**.
5. **Keyboard Mode & `:cmd` Engine (Soft Keyboard Open)**:
   - Smoothly docks half-hidden at **center-right edge** (center-left in RTL) when `TYPE_INPUT_METHOD` is visible with a focused editable field.
   - Live `:cmd` detection displays a subtle badge pill (`:fix`, `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`, custom `:cmd`, `:icm:<slug>`).
   - Single-tap executes in-place (`ACTION_SET_TEXT` with clipboard+paste fallback) and offers **Undo**:
     - `:fix`: wraps user text in `<source_text>...</source_text>` with strict non-execution proofread prompt (fixes grammar/spelling **only**, never answers/executes or changes meaning/language).
     - `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`, custom `:cmd`: strips trigger, executes prompt, replaces in-place.
     - No `:cmd`: treats input as a prompt and writes the Ghost's reply in-place.
   - Long-press opens a quick `:cmd` chip strip without dismissing the keyboard.
6. **In-App ICM Engine & Factories**:
   - Persisted on disk as real Markdown + YAML frontmatter under `filesDir/icm_workspaces/<factory-slug>/` (`AGENTS.md`, `CONTEXT.md`, `_rules/`, `_templates/`, `specs/01-..04-/output/`, `<factory-slug>/_archive/runs/INDEX.md`).
   - 5 built-in starter factories (*Software Feature*, *Deep Research*, *Writing & Editing*, *Screen Automation*, *Study & Summary*); full CRUD for factories, stages, rules, templates; ZIP import/export.
   - One active run per factory; finished `pass` runs archive to `<factory-slug>/_archive/runs/YYYY-MM-DD-<slug>/` and rebuild `INDEX.md`.
7. **System-Enforced Single-Task Subagent Runtime**:
   - `ThinOrchestrator` reads only `master-plan.md` slice checklist and 3–5 line `SubagentVerdict`s.
   - `ContextAssembler` accepts no conversation history or sibling outputs; enforces `TokenBudgetGuard` (default 8,000 tokens).
   - `SubagentIsolationRuntime` acquires `GpuInferenceGate(BACKGROUND_SUBAGENT)` + 45s lease claim, forces a **fresh zero-history LLM session** via `LlmSessionFactory.createFreshSession(subagentId)`, runs exactly one slice, validates via `StageCheckEvaluator`, writes `check.md`, records immutable `SubagentAuditRecord`, ticks `- [x]` on `pass` or halts on `fail`, and disposes the session.
8. **Multi-Engine LLM Hub, Optional Local Ktor Server & Wake Word**:
   - Migrated LiteRT-LM (`filesDir/models/` isolation, GPU→CPU fallback), llama.cpp (GGUF), and OpenAI-compatible Cloud API (cleartext LAN, preserved per-preset keys, vision support) behind `LlmSessionFactory` and `GpuInferenceGate`.
   - Slimmed Ktor localhost server (`127.0.0.1:8080`: `/v1/models`, `/v1/chat/completions`, `/api/v1/factories`, `/api/v1/runs`, SSE events) and optional Sherpa-ONNX offline wake word.

## Edge cases

- **No model loaded**: Ghost Companion remains playful and interactive; tapping Summarize/Ask/`:cmd`/ICM shows a clear localized message linking to Model Hub without crashing.
- **No Accessibility/Overlay permission**: In-app Ghost still floats inside GhostAssist; `SetupPermissionsScreen` guides enabling Accessibility and Overlay cleanly.
- **Dense screens**: Obstacle avoidance hides the Ghost half behind the nearest edge with touch pass-through (`peek`).
- **Screenshot failure / API < 30**: Gracefully falls back to Accessibility tree text extraction for Summarize Screen and Circle or Search.
- **Input text empty on Keyboard Mode tap**: Shows a gentle localized bubble instead of calling the LLM.
- **Token budget exceeded in ICM slice**: `ContextAssembler` rejects pre-flight with `ContextBudgetExceeded` and writes `fail: token budget exceeded` in `check.md` without calling the LLM.
- **Failed ICM slice**: Halts immediately without advancing or auto-retrying; keeps state on disk for inspection.
- **Duplicate factory slug / invalid ZIP import**: Returns structured error, leaves existing workspaces intact.

## Out of scope

- Renaming the local filesystem folder `/home/faycal/perso/TextMorph` during this run.
- Legacy TextMorph Builder mode, legacy ad-hoc agent chats, and legacy benchmark suites.
- Play Store publishing or remote backend infrastructure.

## Acceptance

- `cd android-app && ./gradlew :app:testDebugUnitTest` exits `0` (covering domain, EN/FR/AR parity, repositories, `LlmSessionFactory` isolation, ICM workspace & single-task subagent enforcement, `GhostCompanionBrain` physics/tricks/keyboard docking, `:cmd` `:fix` non-execution & Circle-or-Search geometry, server/voice).
- `cd android-app && ./gradlew :app:assembleRelease` exits `0`, producing signed `app-release.apk`.
- `python3 -I icm/_tools/links.py`, `python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets`, and `python3 -I icm/_tools/check_icm.py --require-clean-specs` exit `0` after archiving.
- GitHub repo renamed to `faycalrafa/GhostAssist`, commit pushed to `origin main`.
