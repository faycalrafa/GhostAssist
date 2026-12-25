## Slice 1 — Clean-slate rebrand, Gradle, assets, util, and pure domain layer

- Files changed:
  - Edited: `android-app/settings.gradle.kts`, `android-app/app/build.gradle.kts`, `android-app/app/src/main/AndroidManifest.xml`, `android-app/app/src/main/res/values/strings.xml`, `android-app/app/src/main/res/values/themes.xml`
  - Deleted: legacy `android-app/app/src/main/java/com/textmorph/**`, `android-app/app/src/test/java/com/textmorph/**`, `android-app/app/src/main/res/mipmap-*/ic_launcher*.png`, `android-app/app/src/main/res/drawable/ic_app_icon*.png`
  - Assets created: `android-app/app/src/main/res/drawable/ic_ghost_launcher.xml`, `android-app/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `android-app/app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`, `android-app/app/src/main/res/font/noto_kufi_arabic_regular.ttf`, `android-app/app/src/main/res/font/noto_kufi_arabic_bold.ttf`
  - Created entry/stubs: `GhostAssistApplication.kt`, `MainActivity.kt`, `companion/overlay/GhostAccessibilityService.kt`, `ui/selection/ProcessTextActivity.kt`, `llm/LlmForegroundService.kt`, `icm/runtime/IcmRunnerForegroundService.kt`, `voice/WakeWordForegroundService.kt`
  - Created `util/`: `AppLogger.kt`, `AppErrorBus.kt`, `CrashLogManager.kt` (includes `CrashReport`), `GhostCrashHandler.kt`, `ClipboardHelper.kt`, `PermissionUtils.kt`, `NativeFlightRecorder.kt`, `TokenEstimator.kt`
  - Created `domain/`: `GhostModels.kt`, `CommandModels.kt`, `IcmModels.kt`, `EngineModels.kt`, `SettingsModels.kt`
- Tests added: `android-app/app/src/test/java/com/ghostassist/app/DomainModelsUnitTest.kt` (5/5 passed)
- Deviations: none (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` passed explicitly because neither was set in the default shell environment; `CrashReport` was folded into `CrashLogManager.kt` and legacy `ClipboardCaptureActivity`/chat-entity references removed from `ClipboardHelper.kt`/`TokenEstimator.kt`).
- Static checks: all `.kt`/`.xml` files `<= 500` lines, zero `android.*` imports in `domain/`, zero empty catch blocks; protected paths (`release.keystore`, `repo/`, `assets/kws/`) untouched.

## Slice 2 — Linear/Obsidian theme, flat UI primitives, and EN/FR/AR i18n

- Files changed:
  - Created `theme/`: `android-app/app/src/main/java/com/ghostassist/app/theme/{Color,AppTokens,Shape,Type,ArabicFont,Theme}.kt`
  - Created `ui/common/`: `android-app/app/src/main/java/com/ghostassist/app/ui/common/{ObsidianComponents,AppLanguageHelper}.kt`
  - Edited/Created resources: `android-app/app/src/main/res/values/{strings,ghost_strings}.xml`, `android-app/app/src/main/res/values-fr/{strings,ghost_strings}.xml`, `android-app/app/src/main/res/values-ar/{strings,ghost_strings}.xml`
- Tests added: `android-app/app/src/test/java/com/ghostassist/app/StringsParityUnitTest.kt` (1/1 passed — 100% EN/FR/AR `<string>` and `<string-array>` key parity, matching array lengths, zero blank values)
- Deviations: split Ghost dialogue strings into `ghost_strings.xml` across all 3 locales as permitted by the slice (`strings.xml` = 258 lines, `ghost_strings.xml` = 78 lines); all `.kt`/`.xml` files strictly `<= 500` lines; `domain/`, `util/`, `release.keystore`, `repo/` untouched.

## Slice 3 — Atomic data repositories (Settings, Commands, Updater)

- Files changed:
  - Created `data/`: `android-app/app/src/main/java/com/ghostassist/app/data/{AtomicJsonStore,SettingsRepository,CommandRepository,UpdateRepository}.kt`
- Tests added: `android-app/app/src/test/java/com/ghostassist/app/SettingsAndCommandsUnitTest.kt` (5/5 passed — atomic round-trip, per-preset API key preservation, `:cmd` CRUD/reset including strict non-executing `:fix`, corrupted-JSON fallback, and semver update comparison)
- Deviations: none (`AtomicJsonStore` uses `android.util.AtomicFile` with temp-write + `fd.sync()` + rename fallback for pure JVM tests where `AtomicFile.startWrite()` returns `null`; internal `logData*` helpers delegate to `AppLogger` with `System.err` fallback when unmocked on JVM; all `.kt` files strictly `<= 500` lines; zero empty catches; `theme/`, `ui/`, `companion/` untouched).

## Slice 4 — LLM inference engines and fresh-session isolation factory

- Files changed:
  - Created `llm/`: `android-app/app/src/main/java/com/ghostassist/app/llm/{LlmEngine,LlmSession,LlmSessionFactory,GpuInferenceGate,LiteRtLmEngine,LiteRtLmSessionDelegate,LiteRtLmEngineManager,LlamaCppEngine,LlamaCppBridge,LlamaCppFileResolver,LlamaCppEngineManager,OpenAiCloudEngine,InternalModelStorageManager,ModelStorageRepository,EngineCoordinator,DownloadWorker}.kt`
  - Replaced stub: `android-app/app/src/main/java/com/ghostassist/app/llm/LlmForegroundService.kt`
- Tests added: `android-app/app/src/test/java/com/ghostassist/app/LlmSessionIsolationUnitTest.kt` (6/6 passed — distinct `sessionId`s, zero carryover, disposal guard on `generate`/`generateStream`, `GpuInferenceGate` mutual exclusion, session-level gate serialization, `sanitizeNoThinking` one-shot & streaming cross-chunk stripping, `forceNoThinking = false` passthrough, and strict single-turn OpenAI JSON payload)
- Deviations: none (`InferenceMetrics`, `ModelSessionState`, `ModelLoadingProgress`, and `ModelFileType` were folded into `LlmEngine.kt` to avoid unlisted files; `GpuInferenceGate` reuses `com.ghostassist.app.domain.InferencePriority`; `OpenAiCloudEngine` uses `java.util.Base64` for pure-JVM compatibility on API 26+; `LlmForegroundService` defers `LocalHttpServer` wiring until Slice 9 creates `server/`; `LiteRtLmEngine` and `LlamaCppEngine` enforce internal storage `filesDir/models/` and GPU→CPU fallback; all `.kt` files `<= 500` lines, max 388; zero `companion/` or `ui/` imports; zero empty catches; `android-app/repo/`, `release.keystore`, and `companion/` untouched).

## Slice 5 — On-disk ICM workspace store, 5 starter factories, ZIP codec, and archiver

- Files changed:
  - Created `icm/`: `android-app/app/src/main/java/com/ghostassist/app/icm/{IcmWorkspaceStore,IcmMarkdownCodec,BuiltInFactories,FactoryRepository,IcmZipCodec,RunArchiver}.kt`
- Tests added: `android-app/app/src/test/java/com/ghostassist/app/IcmWorkspaceAndFactoryUnitTest.kt` (5/5 passed — all 5 starter factories & workspace layout, `IcmMarkdownCodec` checklist/slice/`check.md`/`SubagentVerdict` round-trip, ZIP export/import + Zip-Slip rejection, One-Active-Run enforcement & active-run delete protection, and `RunArchiver` moving artifacts/cleaning outputs/updating `INDEX.md` + path traversal guard)
- Deviations: none (all files pure JVM via `java.io.File` with zero direct `android.*` imports; atomic writes delegate to `AtomicJsonStore`; Zip-Slip protection validates entry names, canonical target paths, and decompression limits inside an isolated temp staging directory; all `.kt` files strictly `<= 500` lines, max 476; zero empty catch blocks; `companion/`, `ui/`, and `llm/` untouched).

## Slice 6 — System-enforced single-task subagent runtime and thin orchestrator

- Files changed:
  - Created `icm/runtime/`: `android-app/app/src/main/java/com/ghostassist/app/icm/runtime/{ContextAssembler,StageCheckEvaluator,SubagentLeaseStore,SubagentIsolationRuntime,ThinOrchestrator}.kt`
  - Replaced stub: `android-app/app/src/main/java/com/ghostassist/app/icm/runtime/IcmRunnerForegroundService.kt`
- Tests added: `android-app/app/src/test/java/com/ghostassist/app/SubagentIsolationRuntimeUnitTest.kt` (6/6 passed — 3-slice fanout isolation across 3 fresh sessions with 0 cross-slice leakage, pre-flight token budget rejection with 0 LLM calls, fail-fast halting without auto-retry, `HUMAN_APPROVAL` pause/approve/reject flow, full end-to-end `01 → 02 → 03 (fanout) → 04 (MODEL_JUDGE) → Archive`, and lease conflict/expiry sweeping)
- Deviations: none (`SubagentIsolationRuntime` passes `InferencePriority.BACKGROUND_SUBAGENT` to `LlmSessionFactory.createFreshSession(...)` so `GpuInferenceGate.withLock` is acquired exactly once per forward pass without deadlocking on the non-reentrant `Mutex`; `ThinOrchestrator.finalizeAndArchive` snapshots `audit.json` immediately before `RunArchiver` moves it so `OrchestratorState.auditRecords` stays populated after archive; `ThinOrchestrator.extractPlanHeaderOnly` strips sibling `## Slice` sections and checklist lines during `SLICE_FANOUT`; all `.kt` files strictly `<= 500` lines, max 494; zero empty catch blocks; `companion/` and `ui/` untouched).


## Slice 7 — Living Ghost Companion brain, geometry, vector canvas, and effects
- Files changed:
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/ScreenGeometry.kt` (144 lines, pure Kotlin, zero `android.*` imports)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt` (484 lines, pure Kotlin, zero `android.*` imports)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorCanvas.kt` (397 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/GhostSpeechBubble.kt` (117 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/GhostThunderEffect.kt` (69 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/GhostDialogueBank.kt` (90 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/InAppGhostLayer.kt` (328 lines)
  - Created `android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt` (274 lines)
- Tests added:
  - `GhostCompanionBrainUnitTest` (11 tests): `geometry_around_overlaps_firstFree`, `bubblePlacement_avoidsObstacle_andRespectsReadingMargin`, `springPhysics_convergesWithoutExceedingMaxSpeed`, `obstacleAvoidance_relocatesOrPeeksWhenFull`, `readingLineSweep_ltrAndRtl`, `sleepAfterIdle_andWakeOnInput`, `trickCycle_booUmbrellaPoof_andTeleport`, `dragLifecycle_setsHeldAndUpdatesAnchor`, `keyboardDocking_ltrAndRtl`, `reducedMotion_pinsToCornerWithZeroMotion`, `pureKotlinFiles_haveNoAndroidImports`
- Verification: `cd android-app && JAVA_HOME=/home/faycal/Android/jdk ANDROID_HOME=/home/faycal/Android/Sdk ./gradlew :app:testDebugUnitTest` → exit 0 (39/39 total, `GhostCompanionBrainUnitTest` 11/11 passed).
- Deviations: none (faithful port of portfolio `Ghost.tsx`, `GhostSvg.tsx`, `brain.ts`, `space.ts`, and `ghost.css` with Android keyboard docking, drag `HELD` mood, `WORKING`/`THINKING` cobalt orbiting progress ring, and `LISTENING` halo; all `.kt` files strictly `<= 500` lines, max 484; zero empty catch blocks; `icm/`, `llm/`, and `ui/` untouched).


## Slice 8 — System-wide overlay, Keyboard `:cmd` engine, Circle or Search, and ProcessText
- Files changed:
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/input/InputIntentResolver.kt` (224 lines, pure Kotlin, zero `android.*` imports; strict `<source_text>` non-execution wrapping for `:fix`, tag neutralization, `:cmd`/`:icm:<slug>` word-boundary parsing, `DirectPromptReply` fallback, `InputUndoBuffer`)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/input/CircleSearchGeometry.kt` (158 lines, pure Kotlin, zero `android.*` imports; lasso bounding box + clamp, normalized crop rect, intersecting node text sort/dedupe)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/ServiceLifecycleOwner.kt` (113 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/ScreenSummarizeCoordinator.kt` (231 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayMenuCard.kt` (290 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostKeyboardPeekChip.kt` (177 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchOverlay.kt` (326 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/OverlayWindowLayoutHelper.kt` (93 lines — window layout helper split per slice instruction to keep `GhostOverlayWindowManager.kt <= 500` lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt` (496 lines)
  - Replaced stub `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt` (457 lines)
  - Replaced stub `android-app/app/src/main/java/com/ghostassist/app/ui/selection/ProcessTextActivity.kt` (342 lines)
  - Created `android-app/app/src/test/java/com/ghostassist/app/InputIntentAndCircleSearchUnitTest.kt` (238 lines)
- Tests added:
  - `InputIntentAndCircleSearchUnitTest` (10 tests): `fixCommand_detectedAtPrefixMiddleSuffix_andStrippedCleanly`, `fixCommand_wrapsSourceTextStrictly_withNonExecutionGuardAndTagNeutralization`, `translateAndCustomCommands_parseAndWrapProperly`, `icmTrigger_routesToRunIcmFactory_withSanitizedSlug`, `noCommand_urls_timestamps_unknown_routeToDirectPromptReply`, `emptyAndBlankInputs_handledSafely`, `undoBuffer_recordsMultiStep_checksCurrentText_andClears`, `circleSearchGeometry_boundsClampAndNormalizedCrop`, `circleSearchGeometry_findIntersectingTexts_sortsAndDeduplicates`, `pureKotlinFiles_haveNoAndroidImports`
- Verification: `cd android-app && JAVA_HOME=/home/faycal/Android/jdk ANDROID_HOME=/home/faycal/Android/Sdk ./gradlew :app:testDebugUnitTest` → exit 0 (`InputIntentAndCircleSearchUnitTest` 10/10 passed, 49/49 total).
- Deviations: split `OverlayWindowLayoutHelper.kt` (93 lines) out of `GhostOverlayWindowManager.kt` (496 lines) as explicitly permitted by Slice 8 to stay `<= 500` lines; zero empty catch blocks; all `.kt` files strictly `<= 500` lines (max 496); `icm/`, `llm/`, and `theme/` untouched.


## Slice 9 — Optional Sherpa-ONNX wake word and Ktor localhost API with ICM SSE
- Files changed:
  - Created `android-app/app/src/main/java/com/ghostassist/app/voice/WakeWordTrigger.kt` (54 lines; normalized matching for `Ghost`, `Computer`, `HeyTamim`, and `Custom` triggers)
  - Created `android-app/app/src/main/java/com/ghostassist/app/voice/VoiceCommandManager.kt` (145 lines; lightweight event bus + decoupled `registerMoodCallback` for Ghost Companion `LISTENING` mood without importing `companion/`)
  - Created `android-app/app/src/main/java/com/ghostassist/app/voice/WakeWordSpotter.kt` (348 lines; Sherpa-ONNX KWS reading `assets/kws/`, 16kHz `AudioRecord` loop, native `ptr` guard)
  - Replaced stub `android-app/app/src/main/java/com/ghostassist/app/voice/WakeWordForegroundService.kt` (221 lines; GhostAssist rebrand, `FOREGROUND_SERVICE_TYPE_MICROPHONE` on API 30+, notification status updates)
  - Created `android-app/app/src/main/java/com/ghostassist/app/server/LocalHttpServer.kt` (434 lines; Ktor CIO bound to `127.0.0.1`, `/v1/models`, `/v1/chat/completions` using fresh `LlmSessionFactory` sessions disposed in `finally`, `/api/v1/factories`, `/api/v1/runs`, `/api/v1/runs/{id}/events` SSE, pure-JVM `LocalServerConfig` and `LocalServerPayloads`)
  - Created `android-app/app/src/test/java/com/ghostassist/app/LocalServerAndVoiceUnitTest.kt` (184 lines)
- Tests added:
  - `LocalServerAndVoiceUnitTest` (5 tests): `wakeWordTriggerNormalizesAndMatchesKnownPhrases`, `localServerPortAndHostConfigAreSafe`, `openAiModelsAndChatPayloadsSerializeCorrectly`, `parseChatRequestHandlesMessagesAndInvalidJson`, `icmFactoriesRunsAndEventPayloadsRoundTrip`
- Verification: `cd android-app && JAVA_HOME=/home/faycal/Android/jdk ANDROID_HOME=/home/faycal/Android/Sdk ./gradlew :app:testDebugUnitTest` → exit 0 (`LocalServerAndVoiceUnitTest` 5/5 passed, 54/54 total).
- Deviations: none (all `.kt` files strictly `<= 500` lines, max 434; zero empty catch blocks; `WakeWordSpotter` drops removed legacy `WakeWordRepository` dependency in favor of optional `initialKeywordsOverride` + `updateActiveKeywords`; `LocalHttpServer` uses `java.util.Base64` for pure-JVM compatibility; `assets/kws/`, `android-app/repo/`, and `companion/` untouched).


## Slice 10 — App UI part 1: navigation, in-app Ghost, Factories Hub, and Factory Studio
- Files changed:
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppScreen.kt` (93 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/GhostAssistDrawer.kt` (209 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppNavHost.kt` (161 lines; includes clean Obsidian placeholders for Slice 11 routes)
  - Edited `android-app/app/src/main/java/com/ghostassist/app/MainActivity.kt` (206 lines; edge-to-edge `GhostAssistTheme`, `applyThemedSystemBars`, saved locale in `attachBaseContext`, `ModalNavigationDrawer`, `AppNavHost`, and `InAppGhostLayer` synced with `IcmRunnerForegroundService.uiState` & pet settings)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/home/FactoriesHubViewModel.kt` (213 lines; zero `Context`/`Activity`/`View`)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/home/StartRunDialog.kt` (114 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/home/FactoriesHubScreen.kt` (480 lines; active run banner, overlay permission banner, flat hairline factory cards, FlowRow actions, new/clone/delete dialogs, SAF ZIP import/export + shared internal SAF stream helpers)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/studio/FactoryStudioViewModel.kt` (250 lines; zero `Context`/`Activity`/`View`)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/studio/StageEditorDialog.kt` (245 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/studio/RuleEditorDialog.kt` (88 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/studio/FactoryStudioScreen.kt` (404 lines; identity/trigger editor, ordered stages with reorder/edit/delete, rules, templates + inline `TemplateEditorDialog`, SAF ZIP import/export)
  - Edited `android-app/app/src/main/res/values{,-fr,-ar}/strings.xml` (297 lines each; added identical EN/FR/AR keys for Hub, Studio, and placeholder screens)
- Tests added: none (existing `StringsParityUnitTest` 1/1 and full suite 54/54 verified)
- Verification: `cd android-app && JAVA_HOME=/home/faycal/Android/jdk ANDROID_HOME=/home/faycal/Android/Sdk ./gradlew :app:testDebugUnitTest :app:assembleDebug` → exit 0 (`54/54` tests passed, debug APK built cleanly).
- Deviations: none (shared `internal suspend fun` SAF ZIP helpers live in `FactoriesHubScreen.kt` to avoid extra files and stay under 500 lines; `TemplateEditorDialog` is kept inline inside `FactoryStudioScreen.kt`; all `.kt` and `.xml` files strictly `<= 500` lines, max 480; zero empty catch blocks; `domain/`, `icm/`, `llm/`, `companion/` untouched).


## Slice 11 — App UI part 2: Run Inspector, Ghost Playground, Model Hub, and Settings
- Files changed:
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/runs/`: `RunInspectorViewModel.kt` (231 lines), `SubagentAuditCard.kt` (171 lines), `ArtifactViewerDialog.kt` (91 lines), `RunInspectorScreen.kt` (419 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/ghost/`: `GhostPlaygroundViewModel.kt` (136 lines), `CommandEditorDialog.kt` (201 lines; includes `CommandCard`), `GhostPlaygroundScreen.kt` (477 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/models/`: `ModelHubViewModel.kt` (200 lines), `CloudPresetDialog.kt` (233 lines; includes `CloudPresetCard`), `ModelHubScreen.kt` (450 lines)
  - Created `android-app/app/src/main/java/com/ghostassist/app/ui/settings/`: `SettingsScreen.kt` (447 lines), `SetupPermissionsScreen.kt` (222 lines), `DevLogsScreen.kt` (238 lines), `AboutScreen.kt` (229 lines), `ChangelogScreen.kt` (118 lines)
  - Edited `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppNavHost.kt` (134 lines; replaced all placeholder screens with real Slice 11 implementations while preserving `AppNavHost` signature)
  - Created `android-app/app/src/main/res/values{,-fr,-ar}/strings_ui.xml` (96 lines each; 100% EN/FR/AR key parity)
- Tests added: none (`StringsParityUnitTest` verified new `strings_ui.xml` keys across all 3 locales)
- Verification: `cd android-app && JAVA_HOME=/home/faycal/Android/jdk ANDROID_HOME=/home/faycal/Android/Sdk ./gradlew :app:testDebugUnitTest :app:assembleDebug` → exit 0 (BUILD SUCCESSFUL in 7s).
- Deviations: none (new Slice 11 string keys placed in `strings_ui.xml` across all 3 locales to keep `strings.xml` under 400 lines; `CommandCard` lives in `CommandEditorDialog.kt` and `CloudPresetCard` in `CloudPresetDialog.kt` so every `.kt`/`.xml` file stays strictly `<= 500` lines, max 477; zero empty catch blocks; `ViewModel`s hold no `Context`/`Activity`/`View`; `LocalServerHost` process-local holder in `SettingsScreen.kt` starts/stops `LocalHttpServer` without touching unlisted files; `domain/`, `icm/`, `llm/`, `companion/` untouched).


## Slice 12 — Release workflow, docs, full size-cap audit, and release APK build
- Files changed:
  - Edited: `.github/workflows/release.yml` (`VERSION="1.0.0"`, `GhostAssist-${{ env.RELEASE_TAG }}.apk`, `GhostAssist-Release-APK`, `GhostAssist ${{ env.RELEASE_TAG }} (Stable)`, GhostAssist release-notes header/fallback)
  - Rewritten: `README.md` (GhostAssist overview, Ghost Companion, Keyboard `:cmd`, Circle or Search, ICM Engine, architecture, docs links, build & verification commands)
  - Rewritten: `CHANGELOG.md` (`## [1.0.0] - 2026-12-25` with Added / Changed / Removed sections for GhostAssist)
  - Updated: `icm/docs/history.md` (added `2026-12-25` GhostAssist v1.0.0 redesign row), `icm/docs/features.md` (aligned feature catalog with shipped Slices 1–11), `android-app/CONTEXT.md` (updated layer table, constraints, and `:app:assembleRelease` command)
- Tests added: none (full unit test suite and signed release APK verified)
- Verification:
  - `cd android-app && JAVA_HOME=/home/faycal/Android/jdk ANDROID_HOME=/home/faycal/Android/Sdk ./gradlew :app:testDebugUnitTest :app:assembleRelease` → exit 0 (`BUILD SUCCESSFUL in 1m 4s`; `android-app/app/build/outputs/apk/release/app-release.apk` exists, `103M`)
  - `python3 -I icm/_tools/links.py` → exit 0 (`37 files, 72 links and inputs checked, 0 broken`)
  - `python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets` → exit 0 (`141 files checked, 0 violations, 0 exceptions`)
  - `python3 -I icm/_tools/check_icm.py` → exit 1 (`0 archived runs, 4 violations` — pre-existing unprefixed `_archive/runs` strings in `icm/specs/01-spec/output/spec.md:34`, `:36` and `icm/specs/02-plan/output/master-plan.md:161`, `:170`; 0 violations in Slice 12 files)
- Deviations: `fail: deviation — check_icm.py failed on 4 pre-existing unprefixed _archive/runs paths in unlisted files (spec.md:34,36 and Slice 5 prose in master-plan.md:161,170); left those files untouched and Slice 12 unchecked (- [ ]) per 03-implement/CONTEXT.md`. Removed unprefixed `_archive/runs` references from our own `README.md` and `CHANGELOG.md`. Protected paths (`release.keystore`, `repo/`, `assets/kws/`) untouched.

### Slice 12 follow-up (stale-path regex fix)
- Qualified 4 in-app workspace archive paths in `icm/specs/01-spec/output/spec.md` (lines 34, 36) and `icm/specs/02-plan/output/master-plan.md` (lines 161, 170) as `<factory-slug>/_archive/runs/...` and `<slug>/_archive/runs/...`.
- `python3 -I icm/_tools/check_icm.py` now passes with 0 violations; ticked `- [x] Slice 12` in `master-plan.md` and set `check.md` first line to `pass`.
