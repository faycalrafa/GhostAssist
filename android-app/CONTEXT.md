# android-app — GhostAssist Android Application

One job: deliver the signed GhostAssist Android APK (`com.ghostassist.app`, `v1.1.0`) built around the living Ghost Companion and an on-device, system-enforced ICM Factory engine.

## Inputs

- Requirements and stack facts: [`icm/_rules/11-stack-adapters.md`](../icm/_rules/11-stack-adapters.md)
- Localization rules: [`icm/_rules/10-i18n-and-accessibility.md`](../icm/_rules/10-i18n-and-accessibility.md)
- Preserved assets: `app/keystore/release.keystore`, `repo/` (Sherpa-ONNX Maven), `app/src/main/assets/kws/`

## Layers (inner → outer)

| Package | Job |
|---|---|
| `domain/` | Pure Kotlin models & ports (`GhostModels`, `CommandModels`, `IcmModels`, `EngineModels`, `SettingsModels`, `VoiceActionModels`; zero `android.*` imports) |
| `util/` | `AppLogger`, crash handling, `NativeFlightRecorder`, clipboard, permissions, `TokenEstimator` |
| `data/` | `AtomicJsonStore`, `SettingsRepository`, `CommandRepository`, `UpdateRepository`, `VoiceActionRepository` |
| `llm/` | `LlmEngine`, `LlmSessionFactory` (fresh zero-history sessions), `GpuInferenceGate`, LiteRT-LM, llama.cpp, OpenAI Cloud API, internal model storage, `LlmForegroundService` |
| `icm/` | `IcmWorkspaceStore`, `IcmMarkdownCodec`, `BuiltInFactories`, `FactoryRepository`, `IcmZipCodec`, `RunArchiver` |
| `icm/runtime/` | `ContextAssembler`, `StageCheckEvaluator`, `SubagentLeaseStore`, `SubagentIsolationRuntime`, `ThinOrchestrator`, `IcmRunnerForegroundService` |
| `companion/` | `ScreenGeometry`, `GhostBrainTypes`, `GhostCompanionBrain`, `GhostVectorCanvas`, `GhostVectorProps`, `GhostSoundEffects`, `GhostThunderEffect`, `GhostDialogueBank` |
| `companion/input/` | Pure-Kotlin `InputIntentResolver` (`:cmd`, strict `:fix`, `InputUndoBuffer`) and `CircleSearchGeometry` |
| `companion/overlay/` | `GhostAccessibilityService`, `ServiceLifecycleOwner`, `GhostOverlayWindowManager`, `GhostSecondaryWindows`, `GhostTuckNotificationHelper`, `GhostUntuckReceiver`, `GhostCallMonitor`, `GhostOverlayVoiceController`, `OverlayWindowLayoutHelper`, `GhostOverlayMenuCard`, `GhostKeyboardPeekChip`, `CircleSearchOverlay`, `CircleSearchLensLauncher`, `ScreenSummarizeCoordinator` |
| `voice/` | `PhononEngineManager` (Phonon Voices companion TTS), `GhostTtsManager`, `GhostSpeechRecognizer`, `VoiceActionExecutor`, plus optional Sherpa-ONNX wake word spotter (`WakeWordTrigger`, `WakeWordSpotter`, `VoiceCommandManager`, `WakeWordForegroundService`) |
| `server/` | Optional Ktor CIO localhost OpenAI & ICM SSE API (`LocalHttpServer`) |
| `theme/` | Linear/Obsidian Dark/Light tokens, hairlines, Noto Kufi Arabic |
| `ui/` | `navigation/`, `onboarding/` (`FirstBootOnboardingScreen`), `home/` (Factories Hub), `studio/` (Factory Studio), `runs/` (Run Inspector), `ghost/` (Ghost Playground, `GhostSandboxCard` & `:cmd` manager), `voice/` (Voice Actions manager & pickers), `models/` (Model Hub), `settings/` (Settings, `PhononTtsCard`, Permissions, Dev Logs, About, Changelog), `selection/` (`ProcessTextActivity`), `common/` |

## Constraints

- Every `.kt` and `.xml` source file stays strictly `<= 500` lines (`check_caps.py`).
- Zero empty catch blocks; log failures via `AppLogger` inside `try-catch (t: Throwable)`.
- 100% EN/FR/AR key parity across `values/`, `values-fr/`, and `values-ar/` (`StringsParityUnitTest`).

## Verification

```bash
cd android-app && ./gradlew :app:testDebugUnitTest
cd android-app && ./gradlew :app:assembleDebug
cd android-app && ./gradlew :app:assembleRelease
```
