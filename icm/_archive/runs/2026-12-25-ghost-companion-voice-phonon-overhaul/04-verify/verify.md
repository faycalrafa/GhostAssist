# Verification — Ghost Companion UX Overhaul, Phonon TTS, Voice Actions & Circle-to-Search

Run slug: `ghost-companion-voice-phonon-overhaul` · Plan: `icm/_archive/runs/2026-12-25-ghost-companion-voice-phonon-overhaul/02-plan/master-plan.md` (historical)

## Commands run

| Command | Result |
|---|---|
| `JAVA_HOME=/home/faycal/Android/jdk ANDROID_HOME=/home/faycal/Android/Sdk bash -c 'cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease'` | pass — `BUILD SUCCESSFUL in 2s` (86/86 up-to-date); 67/67 unit tests passed (0 failures, 0 errors, 0 skipped across 12 test suites); `app-debug.apk` (113M) & `app-release.apk` (103M) verified |
| `python3 -I icm/_tools/links.py` | pass — `37 files, 72 links and inputs checked, 0 broken` (pre-archive & post-archive) |
| `python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets` | pass — `164 files checked, 0 violations, 0 exceptions` (pre-archive & post-archive) |
| `python3 -I icm/_tools/check_icm.py` (pre-archive) | expected pre-archive state — `all slices ticked in master-plan.md but 03-implement/04-verify output incomplete` (1 violation prior to writing `verify.md`/`check.md` and archiving) |
| `python3 -I icm/_tools/check_icm.py --require-clean-specs` (post-archive) | pass — exit `0` after archiving to `icm/_archive/runs/2026-12-25-ghost-companion-voice-phonon-overhaul/` |

### Test suites executed (67/67 passing)

- `DomainModelsUnitTest` (5), `GhostCompanionBrainUnitTest` (14), `IcmWorkspaceAndFactoryUnitTest` (5), `InputIntentAndCircleSearchUnitTest` (11), `LlmSessionIsolationUnitTest` (6), `LocalServerAndVoiceUnitTest` (5), `OverlayLifecycleUnitTest` (2), `PhononAndTtsUnitTest` (3), `SettingsAndCommandsUnitTest` (5), `StringsParityUnitTest` (1), `SubagentIsolationRuntimeUnitTest` (6), `VoiceActionMatcherUnitTest` (4).

### Manual/device verification note

Hardware/Android-framework paths (`SpeechRecognizer` mic capture, `TextToSpeech` binding to `com.novelarrow.phonon`, `AudioManager` call-mode transitions, `SoundPool` thunder playback, `TYPE_ACCESSIBILITY_OVERLAY` window gestures & outside-tap dismissal, `FileProvider` handoff to Google Lens, `POST_NOTIFICATIONS` ongoing tuck notification, and Contact/App picker intents) cannot run in pure JVM unit tests and should be spot-checked on a physical device after release. All pure-Kotlin logic behind them is covered by automated JVM unit tests.

## Context Sync

- [x] `android-app/CONTEXT.md` updated (Slice 10; verified zero stale `InAppGhostLayer`/`GhostSpeechBubble` refs)
- [x] `AGENTS.md` routing unchanged (no new repo-level source root or route map)
- [x] `icm/_rules/` unchanged (no invariant changed)
- [x] `icm/docs/features.md` and `icm/docs/history.md` updated
- [x] Run archived to `icm/_archive/runs/2026-12-25-ghost-companion-voice-phonon-overhaul/` and indexed in `icm/_archive/runs/INDEX.md`

## Post-run repo status and audit (massive runs)

- **Repo status:** `main...origin/main` (uncommitted pending orchestrator's gated version bump/commit/push). `git diff --stat`: 28 tracked files modified/deleted (`732 insertions(+), 1308 deletions(-)`), plus 21 new Kotlin/XML/WAV source & test files under `android-app/app/src/`. Zero stray build artifacts, logs, `.env`, or secrets tracked. `InAppGhostLayer.kt` and `GhostSpeechBubble.kt` cleanly deleted with zero remaining references in `android-app/app/src/`, `icm/docs/`, or `android-app/CONTEXT.md`.
- **Performance:**
  - *Low* — `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchLensLauncher.kt:42,88`: `writeCropAtomically()` writes the cropped JPEG and calls `out.fd.sync()` synchronously on the caller (Main) thread when the user taps Google Lens. Consider dispatching file I/O to `Dispatchers.IO` if large screenshots cause perceptible tap delay on slow flash storage.
  - Otherwise clean: `InstalledAppPickerDialog.kt:58` queries launchable apps on `Dispatchers.IO`; `GhostSoundEffects.release()`, `GhostOverlayVoiceController.destroy()`, `GhostAccessibilityService.onDestroy()` release `SoundPool`, `SpeechRecognizer`, and TTS/overlay resources cleanly; no unbounded queues or caches introduced.
- **Code architecture:**
  - *Info* — Three files are within ~50 lines of the 500-line cap (`GhostCompanionBrain.kt` = 482, `GhostAccessibilityService.kt` = 464, `SettingsScreen.kt` = 454). Watch-list for future feature work, currently compliant (`check_caps.py`: 0 violations).
  - *Info* — `android-app/app/src/main/java/com/ghostassist/app/voice/VoiceActionExecutor.kt`, `GhostSpeechRecognizer.kt`, and `GhostOverlayVoiceController.kt` rely on Android framework classes without Robolectric/instrumented tests; pure-Kotlin logic (`VoiceActionMatcher`, `PhononEngineManager.parseRelease`/`resolve`, `GhostTtsTextUtils`, `CircleSearchLensLauncher.buildGoogleWebSearchUrl`, `shouldAttachOverlay`, `GhostCompanionBrain`) is unit-tested.
  - Clean layer boundaries: zero `android.*` imports in `domain/`, `GhostCompanionBrain.kt`, and `GhostBrainTypes.kt`; zero `companion/` or `ui/` imports in `voice/`; zero `ui/` imports in `companion/`; zero empty catch blocks; zero `TODO`/`FIXME` markers.
- **Security:**
  - *Low* — `android-app/app/src/main/java/com/ghostassist/app/voice/VoiceActionExecutor.kt:131`: `openUrl()` prepends `https://` only when `"://"` is absent, so a manually configured rule could supply a non-`http(s)` scheme (e.g., `javascript:`/`intent:`). Restricting `OPEN_URL` to `http`/`https` (or explicit allowlist) is recommended as a follow-up hardening tweak; exposure is low because rules are user-authored locally.
  - Clean otherwise: zero secret/credential literals; `GhostUntuckReceiver` has `android:exported="false"`; overlay windows preserve `FLAG_NOT_FOCUSABLE` (`OverlayWindowLayoutHelper.kt:37`) and add `FLAG_WATCH_OUTSIDE_TOUCH` only for dismissable popups; `CircleSearchLensLauncher` shares crops strictly via `FileProvider` with `FLAG_GRANT_READ_URI_PERMISSION` and `ClipData.newRawUri`; `PhononEngineManager` validates non-blank metadata, safe APK filename (no path traversal), `SHA-256` checksum match (deleting file on mismatch), and `canRequestPackageInstalls()`.

## Decisions made (auto-proceed)

- Preserved the final gated step unchecked in `master-plan.md` — version bump (`1.0.0` → `1.1.0`, `versionCode 1` → `2`), commit, and push are left to the orchestrator's gated release step.
- Recorded low-severity follow-up observations (`fd.sync()` off-main in `CircleSearchLensLauncher`, `http`/`https` scheme allowlist in `VoiceActionExecutor`) in `verify.md` without modifying source code during `04-verify`.

## Verdict

pass — recorded in `check.md`, whose first line is exactly `pass`.
