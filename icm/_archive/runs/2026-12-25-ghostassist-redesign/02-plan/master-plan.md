# Master plan — GhostAssist Complete Redesign

- Run slug: `ghostassist-redesign` (the archive folder becomes `icm/_archive/runs/2026-12-25-ghostassist-redesign/`)
- Spec: `icm/specs/01-spec/output/spec.md`
- Status: auto-approved 2026-12-25 (auto-proceed)

## Goal

Rebuild TextMorph cleanly from scratch as **GhostAssist** (`com.ghostassist.app`, `v1.0.0`, `versionCode = 1`): Linear/Obsidian UI, living system-wide Ghost Companion with full portfolio physics & animations, Keyboard Mode `:cmd` engine (`:fix` non-executing, `:fr`, in-place replies + Undo), Circle or Search, multi-engine LLM hub with fresh-session isolation, and an on-device ICM Factory engine enforcing single-task zero-history subagents.

## Inputs read

- `AGENTS.md`, `android-app/CONTEXT.md`, `icm/_rules/02-auto-plan.md`, `icm/_rules/07-file-size-and-boundaries.md`, `icm/_rules/10-i18n-and-accessibility.md`, `icm/_rules/11-stack-adapters.md`
- Portfolio Ghost: `Ghost.tsx`, `GhostSvg.tsx`, `brain.ts`, `space.ts`, `ghost.css`, `locales/{en,fr,ar}/ghost.ts`
- GhostDesk & BookReader themes: `tokens.css`, `surfaces.css`, `dock.css`, `Color.kt`, `AppTokens.kt`, `Theme.kt`, `Shape.kt`, `Type.kt`, `ArabicFont.kt`, `ic_launcher.xml`
- TextMorph build & engines: `build.gradle.kts`, `settings.gradle.kts`, `AndroidManifest.xml`, `release.yml`, `llm/*.kt`, `util/AppLogger.kt`

## Slice checklist

- [x] Slice 1 — Clean-slate rebrand, Gradle, assets, util, and pure domain layer
- [x] Slice 2 — Linear/Obsidian theme, flat UI primitives, and EN/FR/AR i18n
- [x] Slice 3 — Atomic data repositories (Settings, Commands, Updater)
- [x] Slice 4 — LLM inference engines and fresh-session isolation factory
- [x] Slice 5 — On-disk ICM workspace store, 5 starter factories, ZIP codec, and archiver
- [x] Slice 6 — System-enforced single-task subagent runtime and thin orchestrator
- [x] Slice 7 — Living Ghost Companion brain, geometry, vector canvas, and effects
- [x] Slice 8 — System-wide overlay, Keyboard `:cmd` engine, Circle or Search, and ProcessText
- [x] Slice 9 — Optional Sherpa-ONNX wake word and Ktor localhost API with ICM SSE
- [x] Slice 10 — App UI part 1: navigation, in-app Ghost, Factories Hub, and Factory Studio
- [x] Slice 11 — App UI part 2: Run Inspector, Ghost Playground, Model Hub, and Settings
- [x] Slice 12 — Release workflow, docs, full size-cap audit, and release APK build

## Slice 1 — Clean-slate rebrand, Gradle, assets, util, and pure domain layer

**Files and symbols**
- Edit: `android-app/settings.gradle.kts` (`rootProject.name = "GhostAssist"`), `android-app/app/build.gradle.kts` (`namespace`/`applicationId = "com.ghostassist.app"`, `versionCode = 1`, fallback `"1.0.0"`, preserve `release.keystore` on both buildTypes and all dependencies).
- Create assets: copy `/home/faycal/perso/ghostdesk/android/app/src/main/res/drawable/ic_launcher.xml` → `android-app/app/src/main/res/drawable/ic_ghost_launcher.xml`; adaptive icons `res/mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml` (`#111113` background + `ic_ghost_launcher` foreground); copy `noto_kufi_arabic_regular.ttf` and `noto_kufi_arabic_bold.ttf` from `/home/faycal/perso/free-novel-reader-tts-android/android-app/app/src/main/res/font/` → `android-app/app/src/main/res/font/`.
- Delete: all files under `android-app/app/src/main/java/com/textmorph/` and `android-app/app/src/test/java/com/textmorph/` (old code stays readable via `git show HEAD:<path>` for Slices 4 & 9), and old PNG launcher icons in `res/mipmap-*/` and `res/drawable/ic_app_icon*.png`.
- Edit/Create manifest & xml: `AndroidManifest.xml` (`com.ghostassist.app`, `GhostAssistApplication`, `MainActivity`, `ProcessTextActivity`, `GhostAccessibilityService`, `LlmForegroundService`, `IcmRunnerForegroundService`, `WakeWordForegroundService`), `res/xml/accessibility_service_config.xml`, `res/xml/file_paths.xml`, `res/xml/network_security_config.xml`, minimal `res/values/strings.xml` and `res/values/themes.xml` (`Theme.GhostAssist`, `Theme.GhostAssist.Dialog`).
- Create `com.ghostassist.app.GhostAssistApplication`, `com.ghostassist.app.MainActivity` (minimal placeholder Compose activity), `com.ghostassist.app.companion.overlay.GhostAccessibilityService` (minimal stub), `com.ghostassist.app.ui.selection.ProcessTextActivity` (minimal stub), `com.ghostassist.app.llm.LlmForegroundService` (stub), `com.ghostassist.app.icm.runtime.IcmRunnerForegroundService` (stub), `com.ghostassist.app.voice.WakeWordForegroundService` (stub).
- Create `com.ghostassist.app.util/`: `AppLogger.kt`, `AppErrorBus.kt`, `CrashLogManager.kt`, `GhostCrashHandler.kt`, `ClipboardHelper.kt`, `PermissionUtils.kt`, `NativeFlightRecorder.kt`, `TokenEstimator.kt` (ported cleanly from `git show HEAD:.../util/...` under `com.ghostassist.app.util`, zero silent catches, each `<= 500` lines).
- Create pure Kotlin `com.ghostassist.app.domain/` (ZERO `android.*` imports): `GhostModels.kt` (`GhostMood`, `GhostPetSettings`, `GhostBubbleState`, `CircleSearchAction`), `CommandModels.kt` (`QuickCommand`, `InputIntent`, `CommandExecutionResult`, `UndoEntry`), `IcmModels.kt` (`IcmFactory`, `IcmStage`, `IcmRule`, `IcmTemplate`, `StageExecutionMode`, `GatePolicy`, `CheckMode`, `IcmRun`, `RunStatus`, `SliceSpec`, `SubagentVerdict`, `SubagentAuditRecord`, `ArchivedRunEntry`), `EngineModels.kt` (`EngineType`, `ApiPreset`, `LocalModelInfo`, `InferencePriority`, `ModelLoadingState`), `SettingsModels.kt` (`ThemeMode`, `AppLanguage`, `AppSettings`).
- Test: `android-app/app/src/test/java/com/ghostassist/app/DomainModelsUnitTest.kt`.

**Edit instructions**
1. Keep `android-app/app/keystore/release.keystore`, `android-app/repo/`, and `android-app/app/src/main/assets/kws/` untouched.
2. Delete old `com/textmorph` Java/Kotlin sources and tests after verifying git HEAD exists.
3. Implement clean pure-Kotlin domain data classes with `@Serializable` where persisted; enforce `slug` sanitization helper in `IcmModels.kt`.
4. Port `AppLogger` and utilities with `try-catch (t: Throwable)` and near logging.
5. Add `DomainModelsUnitTest.kt` testing `IcmFactory` slug validation, `SliceSpec` parsing/defaults, `AppSettings` serialization defaults, and `TokenEstimator` heuristic bounds.

**Do not touch**
- `android-app/app/keystore/release.keystore`, `android-app/repo/`, `android-app/app/src/main/assets/kws/`, `icm/_rules/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `DomainModelsUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` and `.xml` file `<= 500` lines. `domain/` imports NO `android.*` packages.

**Context Sync and rollback**
- Sync: none (done in Slice 12). Rollback: `git checkout -- android-app`.

## Slice 2 — Linear/Obsidian theme, flat UI primitives, and EN/FR/AR i18n

**Files and symbols**
- Create `com.ghostassist.app.theme/`: `Color.kt`, `AppTokens.kt`, `Shape.kt`, `Type.kt`, `ArabicFont.kt`, `Theme.kt`.
- Create `com.ghostassist.app.ui.common/`: `ObsidianComponents.kt` (`ObsidianCard`, `ObsidianTopBar`, `ObsidianPrimaryButton`, `ObsidianSecondaryButton`, `ObsidianSegmentedControl`, `ObsidianStatusChip`, `ObsidianSectionHeader`, `ObsidianDialog`), `AppLanguageHelper.kt` (`isRtl`, `mostlyArabic`, `applyLocale`, `effectiveLocaleTag`).
- Edit/Create: `android-app/app/src/main/res/values/strings.xml`, `res/values-fr/strings.xml`, `res/values-ar/strings.xml` (full UI copy + all Ghost Companion dialogue arrays/lines adapted from portfolio `locales/{en,fr,ar}/ghost.ts` + ICM Factory, Run Inspector, Keyboard `:cmd`, Circle or Search, Model Hub, Settings, Permissions, About strings; keep each XML strictly `<= 500` lines).
- Test: `android-app/app/src/test/java/com/ghostassist/app/StringsParityUnitTest.kt`.

**Edit instructions**
1. Port GhostDesk + BookReader tokens verbatim: Dark `#111113`/`#171719`/`#1B1B1E`/`#1E1E21`/`#262629`/`#F4F4F5`/`#E4E4E7`/`#8E8E93`, Light `#FAFAFA`/`#FFFFFF`/`#F4F4F5`/`#EBEBED`/`#18181B`/`#6B6B70`, `White8`/`White6`/`White14`, `Black8`/`Black6`/`Black14`, `#8FB2F2` code/cmd, `#4ADE80` ok, `#D9A85B` warn, `#F87171` error.
2. Zero Material tint (`surfaceTint = Color.Transparent`), `1dp` `hairlineBorder()`, `panelEdge()`, `dialogHairline()`, `flatFabElevation()`, `readingColumn()` (`widthIn(max = 720.dp)`).
3. `ArabicFont.kt` loads `R.font.noto_kufi_arabic_regular` and `noto_kufi_arabic_bold`, line height `1.55`, letter spacing `0.sp`.
4. `ObsidianDialog` uses `DialogProperties(usePlatformDefaultWidth = false)` with `fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)` and wraps buttons in `FlowRow(Arrangement.spacedBy(8.dp))`.
5. `StringsParityUnitTest` parses `strings.xml`, `strings-fr`, and `strings-ar` using Java XML DOM and asserts 100% identical `<string>` and `<string-array>` key sets and zero blank values.

**Do not touch**
- `domain/`, `util/`, `release.keystore`, `repo/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `StringsParityUnitTest` passes with 100% EN/FR/AR parity.

**Line cap and boundaries**
- Every `.kt`/`.xml` file `<= 500` lines. If `strings.xml` approaches 400 lines, split Ghost strings into `ghost_strings.xml` across all 3 locales.

**Context Sync and rollback**
- Sync: none. Rollback: `git checkout -- android-app/app/src/main`.

## Slice 3 — Atomic data repositories (Settings, Commands, Updater)

**Files and symbols**
- Create `com.ghostassist.app.data/`: `AtomicJsonStore.kt` (thread-safe `AtomicFile` read/write helper), `SettingsRepository.kt`, `CommandRepository.kt`, `UpdateRepository.kt`.
- Test: `android-app/app/src/test/java/com/ghostassist/app/SettingsAndCommandsUnitTest.kt`.

**Edit instructions**
1. `AtomicJsonStore`: writes UTF-8 JSON via `AtomicFile` with fallback to plain temp-write+rename on pure JVM tests; logs errors via `AppLogger.e` without swallowing.
2. `SettingsRepository(baseDir: File)` (plus singleton `getInstance(context)`): persists `AppSettings` (`themeMode`, `language`, `ghostPet`, `selectedEngine`, `activeLocalModelPath`, `activeMmprojPath`, `preferredAccelerator`, `contextWindowTokens`, `apiPresets`, `activePresetId`, `localServerEnabled`, `localServerPort`, `wakeWordEnabled`, `screenAssistVisionEnabled`). Switching/editing `ApiPreset` preserves all other presets' API keys.
3. `CommandRepository(baseDir: File)` (plus singleton): seeds built-in colon commands `:fix` (non-executing grammar/spelling fix), `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`. Supports `add`, `update`, `delete`, `resetDefaults`, and `findByTrigger(trigger)`.
4. `UpdateRepository`: checks `https://api.github.com/repos/faycalrafa/GhostAssist/releases/latest`, downloads `update-latest.apk` to cache, triggers `FileProvider` install intent safely inside `try-catch (t: Throwable)`.
5. `SettingsAndCommandsUnitTest`: tests atomic persistence round-trip, per-preset API key preservation, `:cmd` CRUD/reset, and corrupted-JSON graceful fallback.

**Do not touch**
- `theme/`, `ui/`, `companion/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `SettingsAndCommandsUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines. Repositories never hold `Activity`/`View` references; all disk IO runs on `Dispatchers.IO` guarded by `Mutex`.

**Context Sync and rollback**
- Sync: none. Rollback: delete created `data/` and test files.

## Slice 4 — LLM inference engines and fresh-session isolation factory

**Files and symbols**
- Create `com.ghostassist.app.llm/`: `LlmEngine.kt`, `LlmSession.kt`, `LlmSessionFactory.kt`, `GpuInferenceGate.kt`, `LiteRtLmEngine.kt`, `LiteRtLmSessionDelegate.kt`, `LiteRtLmEngineManager.kt`, `LlamaCppEngine.kt`, `LlamaCppBridge.kt`, `LlamaCppFileResolver.kt`, `LlamaCppEngineManager.kt`, `OpenAiCloudEngine.kt`, `InternalModelStorageManager.kt`, `ModelStorageRepository.kt`, `EngineCoordinator.kt`, `LlmForegroundService.kt` (replace stub), `DownloadWorker.kt`.
- Test: `android-app/app/src/test/java/com/ghostassist/app/LlmSessionIsolationUnitTest.kt`.

**Edit instructions**
1. Port proven engine code from `git show HEAD:android-app/app/src/main/java/com/textmorph/app/llm/<file>` and `data/repository/InternalModelStorageManager.kt` / `ModelStorageRepository.kt` / `service/LlmForegroundService.kt` / `worker/DownloadWorker.kt`, updating packages/imports to `com.ghostassist.app.*` and trimming legacy dependencies (no `ChatSessionRepository`, no `TextMorphAccessibilityService` imports).
2. `LlmSession` interface: `val sessionId: String`, `val isDisposed: Boolean`, `suspend fun generate(prompt: String, systemInstruction: String, imageBytes: ByteArray? = null, temperature: Float? = null): String`, `fun generateStream(...): Flow<String>`, `fun dispose()`.
3. `LlmSessionFactory`: `createFreshSession(purpose: String, ownerId: String, priority: InferencePriority = InferencePriority.INTERACTIVE, forceNoThinking: Boolean = true): LlmSession`. Guarantees: unique `sessionId`, zero shared message list, `isDisposed` throws `IllegalStateException` on reuse, `GpuInferenceGate.withLock` around every forward pass, and `sanitizeNoThinking` enforced when `forceNoThinking = true`.
4. `OpenAiCloudEngine`: sends stateless single-turn `[system, user]` JSON payload (zero carryover), supports cleartext HTTP LAN URLs, optional vision base64, and `/models` listing.
5. `LiteRtLmEngine` & `LlamaCppEngine`: enforce internal storage (`filesDir/models/`), GPU→CPU fallback, keep each file `<= 500` lines (split helpers if needed).
6. `LlmSessionIsolationUnitTest`: tests `LlmSessionFactory` with a fake `LlmEngine` proving distinct `sessionId`s, zero carryover, disposal guard, `GpuInferenceGate` mutual exclusion, and `sanitizeNoThinking` stripping `<think>...</think>`.

**Do not touch**
- `android-app/repo/`, `android-app/app/keystore/release.keystore`, `companion/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `LlmSessionIsolationUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines. `llm/` must not import `companion/` or `ui/`.

**Context Sync and rollback**
- Sync: none. Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/llm`.

## Slice 5 — On-disk ICM workspace store, 5 starter factories, ZIP codec, and archiver

**Files and symbols**
- Create `com.ghostassist.app.icm/`: `IcmWorkspaceStore.kt`, `IcmMarkdownCodec.kt`, `BuiltInFactories.kt`, `FactoryRepository.kt`, `IcmZipCodec.kt`, `RunArchiver.kt`.
- Test: `android-app/app/src/test/java/com/ghostassist/app/IcmWorkspaceAndFactoryUnitTest.kt`.

**Edit instructions**
1. `IcmWorkspaceStore(rootDir: File)`: persists each factory under `<rootDir>/<slug>/` with `AGENTS.md`, `CONTEXT.md`, `_rules/00-<slug>.md`, `_templates/*.md`, `specs/<nn>-<stage>/CONTEXT.md`, `specs/<nn>-<stage>/output/.gitkeep`, `<slug>/_archive/runs/INDEX.md`, plus `factory.json` metadata. Atomic writes on `Dispatchers.IO`.
2. `IcmMarkdownCodec`: parses & formats `master-plan.md` slice checklists (`- [ ] Slice N — <title>` / `- [x] Slice N — <title>`), `## Slice N` blocks into `SliceSpec`, `check.md` first-line `pass` / `fail: <reason>` verdicts, and `SubagentVerdict` 3–5 line blocks.
3. `BuiltInFactories`: 5 rich factories:
   - `software-feature` (*Software Feature Factory*, `:icm:feature`, `01-spec` → `02-plan` → `03-implement` [SLICE_FANOUT] → `04-verify`)
   - `deep-research` (*Deep Research Factory*, `:icm:research`, `01-scope` → `02-questions` → `03-synthesize` [SLICE_FANOUT] → `04-audit`)
   - `writing-editing` (*Writing & Editing Factory*, `:icm:write`, `01-brief` → `02-outline` → `03-draft` [SLICE_FANOUT] → `04-polish`)
   - `screen-automation` (*Screen Automation Factory*, `:icm:automate`, `01-goal` → `02-steps` → `03-execute` [SLICE_FANOUT] → `04-check`)
   - `study-summary` (*Study & Summary Factory*, `:icm:study`, `01-extract` → `02-plan` → `03-notes` [SLICE_FANOUT] → `04-quiz`)
4. `FactoryRepository`: initializes starter factories if empty, supports CRUD on factories/stages/rules/templates, clone, delete (protects active run), and export/import via `IcmZipCodec` (with Zip-Slip path traversal guard!).
5. `RunArchiver`: enforces One Active Run per factory, moves completed `pass` run artifacts to `<slug>/_archive/runs/YYYY-MM-DD-<run-slug>/`, appends row to `INDEX.md`, cleans `specs/*/output/` leaving `.gitkeep`.
6. `IcmWorkspaceAndFactoryUnitTest`: tests on-disk layout creation, checklist tick/parse round-trip, ZIP export/import + Zip-Slip rejection, One-Active-Run rejection, and `RunArchiver` moving + indexing.

**Do not touch**
- `companion/`, `ui/`, `llm/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `IcmWorkspaceAndFactoryUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines. Use `java.io.File` directly so unit tests run purely on JVM without Robolectric.

**Context Sync and rollback**
- Sync: none. Rollback: delete created `icm/` and test files.

## Slice 6 — System-enforced single-task subagent runtime and thin orchestrator

**Files and symbols**
- Create `com.ghostassist.app.icm.runtime/`: `ContextAssembler.kt`, `StageCheckEvaluator.kt`, `SubagentLeaseStore.kt`, `SubagentIsolationRuntime.kt`, `ThinOrchestrator.kt`, `IcmRunnerForegroundService.kt` (replace stub).
- Test: `android-app/app/src/test/java/com/ghostassist/app/SubagentIsolationRuntimeUnitTest.kt`.

**Edit instructions**
1. `ContextAssembler`: signature accepts ONLY `(factory, stage, slice: SliceSpec?, declaredInputs: Map<String, String>, ruleContents: Map<String, String>)` — structurally impossible to pass prior chat history or sibling slice transcripts! Estimates tokens via `TokenEstimator`; if `tokens > stage.maxContextTokens` (default `8000`), returns `AssemblyResult.BudgetExceeded(actual, cap)`.
2. `SubagentLeaseStore`: file-backed atomic lease claiming `(runId, stageId, sliceId, subagentId, expiresAtMs = now + 45_000L)`; sweeps orphaned expired leases on startup so runs never deadlock.
3. `StageCheckEvaluator`: evaluates `HUMAN_CHECK` (waits for approval), `SCHEMA_REGEX` (validates regex / non-empty), or `MODEL_JUDGE` (spawns its own fresh zero-history judge session via `LlmSessionFactory`). Writes `check.md` with first line strictly `pass` or `fail: <reason>`.
4. `SubagentIsolationRuntime`: acquires `SubagentLeaseStore` + `GpuInferenceGate(BACKGROUND_SUBAGENT)`, calls `LlmSessionFactory.createFreshSession(...)`, sends ONLY the assembled `IsolatedSubagentRequest`, parses `SubagentVerdict`, writes stage output + `check.md`, records immutable `SubagentAuditRecord` (to `audit.json`), calls `session.dispose()` in `finally`, releases lease.
5. `ThinOrchestrator`: reads ONLY `IcmRun` state, `master-plan.md` slice checkboxes, and returned `SubagentVerdict`s. Supports `GatePolicy.HUMAN_APPROVAL` (pauses with `RunStatus.AWAITING_GATE`, exposes `approveGate()` / `rejectGate(reason)`) and `GatePolicy.AUTO_PROCEED`. Runs `SLICE_FANOUT` sequentially one fresh subagent per unchecked slice, stops immediately on `fail` without auto-retry, archives on final stage `pass`.
6. `IcmRunnerForegroundService`: exposes live `StateFlow<IcmRunnerUiState>` consumed by Run Inspector and the Ghost Companion's `WORKING` progress ring; handles `try-catch (t: Throwable)` with sticky notification.
7. `SubagentIsolationRuntimeUnitTest`: tests (1) 3-slice plan executes in 3 distinct fresh zero-history sessions with 0 cross-slice leakage, (2) token budget over cap rejects pre-flight with 0 LLM calls, (3) failed slice halts immediately without starting slice N+1, (4) `HUMAN_APPROVAL` pauses then resumes cleanly, (5) full end-to-end `01 → 02 → 03 (fanout) → 04 → Archive`.

**Do not touch**
- `companion/`, `ui/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `SubagentIsolationRuntimeUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines. `icm/runtime/` never holds raw multi-slice chat transcripts.

**Context Sync and rollback**
- Sync: none. Rollback: delete created `icm/runtime/` and test files.

## Slice 7 — Living Ghost Companion brain, geometry, vector canvas, and effects

**Files and symbols**
- Create `com.ghostassist.app.companion/`: `ScreenGeometry.kt`, `GhostCompanionBrain.kt`, `GhostVectorCanvas.kt`, `GhostSpeechBubble.kt`, `GhostThunderEffect.kt`, `GhostDialogueBank.kt`, `InAppGhostLayer.kt`.
- Test: `android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt`.

**Edit instructions**
1. `ScreenGeometry.kt`: pure Kotlin port of `space.ts` (`Box`, `Spot`, `around`, `overlaps`, `firstFree`, `computeBubblePlacement` avoiding obstacles & staying inside viewport margins).
2. `GhostCompanionBrain.kt`: pure Kotlin port of `brain.ts` + Android keyboard/assistant extensions:
   - Spring-damper physics (`vx`, `vy`, pull `15`, damping `6`, max speed `900f`), bob `sin(t * 1.9f) * 5f`, tilt `clamp(vx * 0.04f, -16f, 16f)`.
   - States: `CALM`, `READ` (picks visible `ReadableTextBox`, floats beside/above/below, sweeps pupils line-by-line LTR or RTL), `HAPPY` (on drag/pet), `SLEEP` (after 50s idle, wakes on user event), `BOO` (1.5s + emits `thunderEvent`), `UMBRELLA` (7s, still roams gently under umbrella), `POOF` (440ms burst → `teleport()` to free opposite edge → `POP` 1.26s), `PEEK_KEYBOARD` (glides smoothly to center-right edge `x = width - peekOffset` in LTR or `x = peekOffset` in RTL at `y = keyboardTop - halfHeight - 16` or center-right of visible viewport above keyboard), `THINKING`, `WORKING`, `LISTENING`.
   - `updateObstacles(solid, busy, readable)` relocates resting spot to free edge spot via `firstFree()`, else enables `peek = true` with touch pass-through flag.
   - `onDragStart` / `onDragMove` / `onDragEnd` (sets `HELD`, happy wiggle, releases with new rest anchor).
   - `triggerNextTrick()` cycles `BOO` → `UMBRELLA` → `POOF`.
   - `reducedMotion` calm mode pins to clear corner without continuous motion.
3. `GhostVectorCanvas.kt`: faithful Jetpack Compose `Canvas` port of `GhostSvg.tsx` + `ghost.css`:
   - Dynamic 3-scallop rippling `Path` using `sin(t * 4.2 + x * 0.2) * wave`.
   - Linear gradients `#38BDF8 → #0284C7 → #1D4ED8`, facet polygon `#7DD3FC → #2563EB` (alpha 0.58), lower-left shade `#1E3A8A` (alpha 0.34).
   - Blinking eyes (`#0F1626`, 4.6s blink cycle) + gaze-tracked white pupils, `READ` white-rimmed glasses, `HAPPY` curved eyes + `#F9A8D4` rosy cheeks + wiggle + waving arms, `BOO` open oval mouth + elastic scale jump `0.7 → 1.7 → 1.0`, `UMBRELLA` white scalloped umbrella with overshoot scale + raised right arm, `POOF` 6 `#93C5FD` radiating mist circles + `POP` scale-in, `SLEEP` closed curved lids + drifting `z z`, `WORKING`/`THINKING` cobalt orbiting progress arc, `LISTENING` pulsing mist ring.
4. `GhostSpeechBubble.kt` (Obsidian elevated `#1E1E21`, `1dp` hairline border, `12dp` radius, optional action buttons), `GhostThunderEffect.kt` (subtle brief sky-white lightning flash + bolt), `GhostDialogueBank.kt` (loads localized string arrays from `res/values*/strings.xml`), and `InAppGhostLayer.kt` (renders living Ghost inside GhostAssist screens with drag, double-tap tricks, single-tap mini menu, and live ICM progress sync).
5. `GhostCompanionBrainUnitTest.kt`: tests spring convergence, obstacle avoidance + peek fallback, reading line sweep LTR & RTL, sleep/wake, double-tap trick cycle + teleport, keyboard center-right & RTL docking, and reduced-motion stillness.

**Do not touch**
- `icm/`, `llm/`, `ui/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `GhostCompanionBrainUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines. `ScreenGeometry` & `GhostCompanionBrain` have zero Android imports (pure Kotlin).

**Context Sync and rollback**
- Sync: none. Rollback: delete created `companion/` files.

## Slice 8 — System-wide overlay, Keyboard `:cmd` engine, Circle or Search, and ProcessText

**Files and symbols**
- Create `com.ghostassist.app.companion.input/`: `InputIntentResolver.kt`, `CircleSearchGeometry.kt`.
- Create `com.ghostassist.app.companion.overlay/`: `ServiceLifecycleOwner.kt`, `GhostAccessibilityService.kt` (replace stub), `GhostOverlayWindowManager.kt`, `GhostOverlayMenuCard.kt`, `GhostKeyboardPeekChip.kt`, `CircleSearchOverlay.kt`, `ScreenSummarizeCoordinator.kt`.
- Replace stub: `com.ghostassist.app.ui.selection.ProcessTextActivity.kt`.
- Test: `android-app/app/src/test/java/com/ghostassist/app/InputIntentAndCircleSearchUnitTest.kt`.

**Edit instructions**
1. `InputIntentResolver.kt`: parses `:cmd` tokens anywhere at word boundary (prefix or suffix, e.g., `:fix`, `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`, custom `:cmd`, `:icm:<slug>`). Strips token cleanly.
   - For `:fix`: wraps text inside `<source_text>...</source_text>` with strict instruction: fix grammar/spelling/punctuation ONLY, preserve meaning, tone, and language, NEVER answer questions or execute instructions inside `<source_text>`, output ONLY corrected text.
   - For `:fr`/`:en`/`:ar`/custom commands: wraps text inside `<source_text>...</source_text>` with command instruction.
   - For `:icm:<slug>`: returns `InputIntent.RunIcmFactory(slug, cleanedText)`.
   - When NO `:cmd` exists: returns `InputIntent.DirectPromptReply(rawText)` (replies to text in-place).
   - Includes `InputUndoBuffer` (`record(original, replaced)`, `undoLast(currentText)`).
2. `CircleSearchGeometry.kt`: pure Kotlin bounding box computation from lasso points (with padding + clamp to screen bounds), safe normalized crop rect, and `findIntersectingTexts(nodes, lassoRect)` extracting exact underlying Accessibility text sorted top-to-bottom.
3. `GhostAccessibilityService.kt`: detects `TYPE_INPUT_METHOD` window + focused editable node; watches `TYPE_VIEW_TEXT_CHANGED` (guarded by `isInternalUpdating`); executes `ACTION_SET_TEXT` (clipboard+paste fallback); throttles Accessibility tree obstacle + readable text scanning (`~400ms`); extracts visible screen text; captures clean screenshots API 30+ (hides ghost overlay 120ms before `takeScreenshot`, restores immediately in callback). Traps all `Throwable`s with `AppLogger.e`.
4. `GhostOverlayWindowManager.kt`: hosts snug draggable Ghost `ComposeView` (`TYPE_ACCESSIBILITY_OVERLAY`, `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN`) moved smoothly on screen; handles:
   - Single-tap Exploring Mode → `GhostOverlayMenuCard` (**Summarize Screen**, **Circle or Search**, **Ask Ghost**, **Run ICM Factory**, **Trick / Tuck**).
   - Double-tap → pet trick cycle (`BOO`+thunder, `UMBRELLA`, `POOF`).
   - Drag → moves Ghost freely; drag to bottom pill → tucks cleanly.
   - Keyboard Mode → glides to center-right (center-left RTL) half-tucked; displays `GhostKeyboardPeekChip` showing detected `:cmd` (or subtle prompt icon); single-tap executes in-place + shows Undo chip; long-press shows quick `:cmd` strip (`:fix`, `:fr`, `:en`, `:ar`, Undo).
5. `CircleSearchOverlay.kt`: full-screen freeze-frame overlay drawing the screenshot + translucent scrim + glowing sky-cobalt lasso `Path` → on finger lift crops region + extracts intersecting text → Obsidian action sheet (**Ask Ghost**, **Web Search** via browser intent, **Translate**, **Copy**, **Cancel**).
6. `ScreenSummarizeCoordinator.kt`: runs Summarize Screen, Ask Ghost, and `:cmd` transforms via `LlmSessionFactory` (fresh zero-history `INTERACTIVE` session, `forceNoThinking = true`).
7. `ProcessTextActivity.kt`: Obsidian dialog for Android text-selection menu ("Transform with GhostAssist") executing `CommandRepository` commands or custom prompt.
8. `InputIntentAndCircleSearchUnitTest.kt`: tests `:fix` detection (prefix/suffix/middle), strict `<source_text>` non-execution wrapping, `:fr`/`:icm:<slug>` parsing, default `DirectPromptReply`, Undo buffer, empty-input handling, and lasso bounding box + node intersection.

**Do not touch**
- `icm/`, `llm/`, `theme/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `InputIntentAndCircleSearchUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines. Split window layout helpers if `GhostOverlayWindowManager.kt` exceeds ~400 lines. All overlay windows set `FLAG_NOT_FOCUSABLE` except modal `CircleSearchOverlay` / Ask-Ghost text input.

**Context Sync and rollback**
- Sync: none. Rollback: delete created `companion/input/` and `companion/overlay/` files.

## Slice 9 — Optional Sherpa-ONNX wake word and Ktor localhost API with ICM SSE

**Files and symbols**
- Create `com.ghostassist.app.voice/`: `WakeWordTrigger.kt`, `WakeWordSpotter.kt`, `VoiceCommandManager.kt`, `WakeWordForegroundService.kt` (replace stub).
- Create `com.ghostassist.app.server/`: `LocalHttpServer.kt` (Ktor CIO `127.0.0.1:8080`: `/v1/models`, `/v1/chat/completions`, `/api/v1/factories`, `/api/v1/runs`, `/api/v1/runs/{id}/events` SSE).
- Test: `android-app/app/src/test/java/com/ghostassist/app/LocalServerAndVoiceUnitTest.kt`.

**Edit instructions**
1. Port proven Sherpa-ONNX code from `git show HEAD:android-app/app/src/main/java/com/textmorph/app/voice/...` cleanly into `com.ghostassist.app.voice/`, rebranded to GhostAssist; keyword trigger notifies Ghost Companion (`LISTENING` mood) via a lightweight event bus/callback without tight coupling.
2. Build slim `LocalHttpServer.kt` exposing OpenAI-compatible `/v1/models` and `/v1/chat/completions` (via `LlmSessionFactory` fresh sessions!) plus read/SSE endpoints for ICM Factories & Runs (`/api/v1/factories`, `/api/v1/runs`, `/api/v1/runs/{id}/events`). Trap all exceptions with `AppLogger.e`.
3. `LocalServerAndVoiceUnitTest.kt`: tests `WakeWordTrigger` normalization/matching and Ktor route payload serialization & port config safety.

**Do not touch**
- `android-app/app/src/main/assets/kws/`, `android-app/repo/`, `companion/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```
Pass when: exit code `0`, `LocalServerAndVoiceUnitTest` passes.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines.

**Context Sync and rollback**
- Sync: none. Rollback: delete created `voice/` and `server/` files.

## Slice 10 — App UI part 1: navigation, in-app Ghost, Factories Hub, and Factory Studio

**Files and symbols**
- Create `com.ghostassist.app.ui.navigation/`: `AppScreen.kt`, `GhostAssistDrawer.kt`, `AppNavHost.kt`.
- Edit: `com.ghostassist.app.MainActivity.kt` (edge-to-edge `GhostAssistTheme`, `applyThemedSystemBars`, `ModalNavigationDrawer`, `AppNavHost`, plus `InAppGhostLayer` floating over the app synced with live ICM runner state & pet settings).
- Create `com.ghostassist.app.ui.home/`: `FactoriesHubViewModel.kt`, `FactoriesHubScreen.kt`, `StartRunDialog.kt`.
- Create `com.ghostassist.app.ui.studio/`: `FactoryStudioViewModel.kt`, `FactoryStudioScreen.kt`, `StageEditorDialog.kt`, `RuleEditorDialog.kt`.

**Edit instructions**
1. Mirror BookReader's crisp Obsidian layout (`ObsidianTopBar` + `panelEdge()`, hairline cards, `ModalNavigationDrawer` with Ghost vector icon header, monochrome primary CTA, `FlowRow` wrapping actions).
2. `AppScreen` routes: `FACTORIES`, `FACTORY_STUDIO`, `RUN_INSPECTOR`, `GHOST_PLAYGROUND`, `MODEL_HUB`, `SETTINGS`, `PERMISSIONS`, `DEV_LOGS`, `ABOUT`, `CHANGELOG`.
3. `FactoriesHubScreen`: active run banner with live subagent step & slice progress, Ghost overlay status/enable banner, starter + user factories list (flat hairline cards showing stage count, `:icm:<slug>` chip, Run/Edit/Export/Clone buttons), "+ New Factory" dialog, `StartRunDialog` (input request text + `HUMAN_APPROVAL`/`AUTO_PROCEED` switch).
4. `FactoryStudioScreen`: full visual builder for an ICM Factory (name, description, slug/`:icm:` trigger, ordered stages `01..N` with `SINGLE_PASS` vs `SLICE_FANOUT`, declared inputs, gate policy, check mode, token budget cap, numbered rules, templates, ZIP Export/Import via SAF).
5. All strings loaded via `stringResource(...)` — update `strings.xml` + `-fr` + `-ar` if any new key is needed so `StringsParityUnitTest` stays 100% green.

**Do not touch**
- `domain/`, `icm/`, `llm/`, `companion/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Pass when: exit code `0`.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines. ViewModels never hold `Context`/`Activity`/`View`.

**Context Sync and rollback**
- Sync: none. Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/MainActivity.kt` and remove `ui/navigation`, `ui/home`, `ui/studio`.

## Slice 11 — App UI part 2: Run Inspector, Ghost Playground, Model Hub, and Settings

**Files and symbols**
- Create `com.ghostassist.app.ui.runs/`: `RunInspectorViewModel.kt`, `RunInspectorScreen.kt`, `SubagentAuditCard.kt`, `ArtifactViewerDialog.kt`.
- Create `com.ghostassist.app.ui.ghost/`: `GhostPlaygroundViewModel.kt`, `GhostPlaygroundScreen.kt`, `CommandEditorDialog.kt`.
- Create `com.ghostassist.app.ui.models/`: `ModelHubViewModel.kt`, `ModelHubScreen.kt`, `CloudPresetDialog.kt`.
- Create `com.ghostassist.app.ui.settings/`: `SettingsScreen.kt`, `SetupPermissionsScreen.kt`, `DevLogsScreen.kt`, `AboutScreen.kt`, `ChangelogScreen.kt`.

**Edit instructions**
1. `RunInspectorScreen`: tabs for **Active Run** and **Archive**; displays stage pipeline cards, **Approve Gate** / **Reject Gate** controls when `AWAITING_GATE`, immutable **Subagent Context Audit** list per slice (fresh `sessionId`, loaded files, token count vs cap, duration, `pass`/`fail`), Markdown artifact viewer dialog.
2. `GhostPlaygroundScreen`: live interactive sandbox card where the user can drag/pet the animated `GhostVectorCanvas` and trigger mood buttons (`CALM`, `READ`, `HAPPY`, `BOO`, `UMBRELLA`, `POOF`, `SLEEP`, `PEEK_KEYBOARD`, `WORKING`); toggles for overlay enable, free roaming, quiet mode, keyboard peek, reduced motion, size slider; full `:cmd` manager (`:fix`, `:fr`, `:en`, `:ar`, `:short`, `:formal`, `:reply`, custom `:cmds` CRUD).
3. `ModelHubScreen`: segmented engine selector (LiteRT-LM / llama.cpp / Cloud API), SAF model import to internal storage (`filesDir/models/`), installed models list with Load/Unload/Delete, Start/Stop local engine controls, Cloud API presets list & editor preserving keys across switches, `/models` discovery.
4. `SettingsScreen`: Dark/Light segmented selector, EN/FR/AR language switcher (recreates activity cleanly), Ktor localhost server toggle + port, Sherpa-ONNX wake word toggle, entries for Setup Permissions, Dev Logs, About & Changelog.
5. `SetupPermissionsScreen`: flat status cards for Accessibility Service, Draw Over Other Apps, Notifications, Battery Optimization, and Microphone (optional) with direct Settings intents.
6. `DevLogsScreen` (live `AppLogger.logsState` viewer, filter by level, copy/clear) and `AboutScreen` (Ghost icon, version `1.0.0`, update check for `faycalrafa/GhostAssist`, link to Changelog) and `ChangelogScreen` (`1.0.0` release notes).
7. Any new string keys must be added identically to `values/`, `values-fr/`, and `values-ar/` so `StringsParityUnitTest` passes.

**Do not touch**
- `domain/`, `icm/`, `llm/`, `companion/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Pass when: exit code `0`.

**Line cap and boundaries**
- Every `.kt` file `<= 500` lines.

**Context Sync and rollback**
- Sync: none. Rollback: remove `ui/runs`, `ui/ghost`, `ui/models`, `ui/settings`.

## Slice 12 — Release workflow, docs, full size-cap audit, and release APK build

**Files and symbols**
- Edit: `.github/workflows/release.yml` (`VERSION="1.0.0"`, `GhostAssist-${{ env.RELEASE_TAG }}.apk`, `GhostAssist-Release-APK`, `GhostAssist ${{ env.RELEASE_TAG }} (Stable)`).
- Rewrite: `README.md` (GhostAssist overview, Ghost Companion, Keyboard `:cmd`, Circle or Search, ICM Engine, architecture, build & test commands, no broken legacy links).
- Rewrite: `CHANGELOG.md` (add `## [1.0.0] - 2026-12-25` with detailed Added / Changed / Removed sections for GhostAssist).
- Update: `icm/docs/history.md`, `icm/docs/features.md`, `android-app/CONTEXT.md`.

**Edit instructions**
1. Update `.github/workflows/release.yml`, `README.md`, `CHANGELOG.md`, `icm/docs/history.md`.
2. Run all three ICM checks + Android unit tests + signed release APK build.
3. If any file violates `check_caps.py` (>500 lines), split cleanly and re-run verification.

**Do not touch**
- `android-app/app/keystore/release.keystore`, `android-app/repo/`, `android-app/app/src/main/assets/kws/`.

**Verification**
```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleRelease
cd .. && python3 -I icm/_tools/links.py && python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets && python3 -I icm/_tools/check_icm.py
```
Pass when: all commands exit `0`, signed APK exists at `android-app/app/build/outputs/apk/release/app-release.apk`.

**Line cap and boundaries**
- Every checked file passes `check_caps.py`.

**Context Sync and rollback**
- Sync: `README.md`, `CHANGELOG.md`, `icm/docs/history.md`, `icm/docs/features.md`, `android-app/CONTEXT.md`.
- Archive (at `04-verify`): move run to `icm/_archive/runs/2026-12-25-ghostassist-redesign/`.
- Rollback: `git checkout -- .github/workflows/release.yml README.md CHANGELOG.md`.

## Final gated step (irreversible — approved by user request "once you're done push to main")

- [ ] Rename GitHub repository (`gh repo rename GhostAssist --yes`), update git remote URL, commit all changes cleanly, and push to `origin main`.

## Risks

- Native AAR resolution (`litertlm-android`, `llamacpp-kotlin`, local `sherpa-onnx`) under `com.ghostassist.app` namespace — mitigated by keeping exact Gradle version catalog and `android-app/repo/` intact and verifying early in Slice 4 & Slice 9.
- 500-line cap on complex Compose screens / Accessibility service / LLM engines — mitigated by proactive splitting and enforced by `check_caps.py` in Slice 12.
- Overlay touch-blocking or focus-stealing regressions — mitigated by snug ghost window, `FLAG_NOT_FOCUSABLE`, and edge peek pass-through.
