## Slice 1 — Domain models, settings defaults & i18n keys

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/domain/GhostModels.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/domain/SettingsModels.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/domain/VoiceActionModels.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/data/SettingsRepository.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/data/VoiceActionRepository.kt` (created)
  - `android-app/app/src/main/res/values/strings_voice_tts.xml` (created)
  - `android-app/app/src/main/res/values-fr/strings_voice_tts.xml` (created)
  - `android-app/app/src/main/res/values-ar/strings_voice_tts.xml` (created)
  - `android-app/app/src/test/java/com/ghostassist/app/VoiceActionMatcherUnitTest.kt` (created)
  - `android-app/app/src/test/java/com/ghostassist/app/DomainModelsUnitTest.kt`
  - `android-app/app/src/test/java/com/ghostassist/app/SettingsAndCommandsUnitTest.kt`
- Tests added/updated:
  - `VoiceActionMatcherUnitTest`: `matcher_longestKeywordWins`, `matcher_capturesSpokenTail`, `matcher_ignoresDisabledAndPunctuation`, `repository_crudAndResetDefaults`
  - `DomainModelsUnitTest`: updated `appSettings_defaultsAndSerializationRoundTrip`
  - `SettingsAndCommandsUnitTest`: updated `settingsAtomicRoundTripPersistsAcrossRepositoryInstances`
- Deviations:
  - `fail: deviation — adding GhostMood.TYPING and GhostMood.ON_CALL causes exhaustive 'when' compile error in android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt:210, which is listed under Do not touch for Slice 1 (handled in Slice 4).`

## Slice 1 — Domain models, settings defaults & i18n keys (pass)

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt` (added 1-line exhaustive stub branch for `GhostMood.TYPING, GhostMood.ON_CALL` in `triggerMood` per instruction 1b)
  - Verified existing Slice 1 files: `GhostModels.kt`, `SettingsModels.kt`, `VoiceActionModels.kt`, `SettingsRepository.kt`, `VoiceActionRepository.kt`, `values/strings_voice_tts.xml`, `values-fr/strings_voice_tts.xml`, `values-ar/strings_voice_tts.xml`, `VoiceActionMatcherUnitTest.kt`, `DomainModelsUnitTest.kt`, `SettingsAndCommandsUnitTest.kt`
- Tests added/updated:
  - `VoiceActionMatcherUnitTest` (4/4), `DomainModelsUnitTest` (5/5), `SettingsAndCommandsUnitTest` (5/5), `StringsParityUnitTest` (1/1), `GhostCompanionBrainUnitTest` (11/11) — 58/58 total unit tests passed
- Deviations:
  - None (resolved prior deviation via instruction 1b; `JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution).

## Slice 2 — Fix overlay re-attach lifecycle & temporary tuck notification

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/ServiceLifecycleOwner.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/OverlayWindowLayoutHelper.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostTuckNotificationHelper.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostUntuckReceiver.kt` (created)
  - `android-app/app/src/main/AndroidManifest.xml`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt`
  - `android-app/app/src/test/java/com/ghostassist/app/OverlayLifecycleUnitTest.kt` (created)
- Tests added/updated:
  - `OverlayLifecycleUnitTest`: `shouldAttachOverlay_matchesEnabledAndTucked`, `tuckAndUntuck_preservesOverlayEnabled` (2/2 passed)
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` passed for shell execution; all modified/created files <= 500 lines, `GhostOverlayWindowManager.kt` = 496 lines).


## Slice 3 — Bigger display box, typing position memory, above-Ghost cmd badge & outside-tap popups

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostBrainTypes.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorCanvas.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/OverlayWindowLayoutHelper.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayMenuCard.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostKeyboardPeekChip.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostSecondaryWindows.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt`
  - `android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt`
- Tests added/updated:
  - `GhostCompanionBrainUnitTest`: updated `keyboardDocking_ltrAndRtl` (expected Y = `288f`), added `keyboardDocking_remembersDraggedPosition`, added `GhostBrainTypes.kt` to `pureKotlinFiles_haveNoAndroidImports`
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; all modified/created files <= 500 lines: `GhostCompanionBrain.kt`=488, `GhostAccessibilityService.kt`=491, `GhostVectorCanvas.kt`=407, `GhostSecondaryWindows.kt`=339, `GhostOverlayWindowManager.kt`=325, `GhostOverlayMenuCard.kt`=286, `GhostKeyboardPeekChip.kt`=183, `OverlayWindowLayoutHelper.kt`=111, `GhostBrainTypes.kt`=27; renamed `GhostSecondaryWindows.isBusy` to `peekBusy` to avoid JVM setter clash with `fun setBusy(Boolean)`).


## Slice 4 — New moods (`TYPING` mini-keyboard & `ON_CALL` phone) + Thunder SFX on `BOO`

- Files changed:
  - `android-app/app/src/main/res/raw/sfx_thunder.wav` (created, 51K synthesized 1.6s 16kHz mono 16-bit PCM thunder crack + rolling rumble)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostSoundEffects.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorProps.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorCanvas.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostCallMonitor.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/ui/ghost/GhostSandboxCard.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/ghost/GhostPlaygroundScreen.kt`
  - `android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt`
- Tests added/updated:
  - `GhostCompanionBrainUnitTest`: `typingActivity_transitionsAndDecaysToPeekKeyboard`, `inCall_setsAndClearsOnCallMood`
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; all modified/created files <= 500 lines: `GhostSoundEffects.kt`=78, `GhostVectorProps.kt`=223, `GhostVectorCanvas.kt`=297, `GhostCompanionBrain.kt`=482, `GhostCallMonitor.kt`=112, `GhostOverlayWindowManager.kt`=336, `GhostAccessibilityService.kt`=481, `GhostSandboxCard.kt`=195, `GhostPlaygroundScreen.kt`=344).


## Slice 5 — Remove in-app companion, default overlay ON & first-boot onboarding

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/companion/InAppGhostLayer.kt` (deleted)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/GhostSpeechBubble.kt` (deleted)
  - `android-app/app/src/main/java/com/ghostassist/app/util/PermissionUtils.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/ui/onboarding/FirstBootOnboardingScreen.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/MainActivity.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/ui/settings/SetupPermissionsScreen.kt`
- Tests added/updated:
  - None (verified zero references to `InAppGhostLayer` / `GhostSpeechBubble` remain in `android-app/app/src/`, full unit tests & debug APK build passed)
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; all modified/created files <= 500 lines: `PermissionUtils.kt`=173, `FirstBootOnboardingScreen.kt`=317, `MainActivity.kt`=195, `SetupPermissionsScreen.kt`=252).


## Slice 6 — Phonon Voices companion TTS integration & Settings UI

- Files changed:
  - `android-app/app/src/main/AndroidManifest.xml`
  - `android-app/app/src/main/java/com/ghostassist/app/voice/PhononEngineManager.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/voice/GhostTtsManager.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/settings/PhononTtsCard.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/settings/SettingsScreen.kt`
  - `android-app/app/src/test/java/com/ghostassist/app/PhononAndTtsUnitTest.kt` (created)
- Tests added/updated:
  - `PhononAndTtsUnitTest`: `phononParseRelease_andResolveStates`, `ttsDetectLocaleTag_handlesEnFrAr`, `ttsChunkForSpeech_splitsAtSentenceBounds` (3/3 passed)
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; all modified/created files <= 500 lines: `AndroidManifest.xml`=158, `PhononEngineManager.kt`=286, `GhostTtsManager.kt`=314, `PhononTtsCard.kt`=273, `SettingsScreen.kt`=454, `PhononAndTtsUnitTest.kt`=91; reused existing `R.string.action_cancel`, `R.string.action_retry`, `R.string.about_download_install`, `R.string.state_active`/`state_enabled`/`state_missing`).


## Slice 7 — Programmable Voice Actions executor & management page

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/voice/VoiceActionExecutor.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/voice/VoiceActionsViewModel.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/voice/InstalledAppPickerDialog.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/voice/VoiceActionEditorDialog.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/voice/VoiceActionsScreen.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppScreen.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppNavHost.kt`
- Tests added/updated:
  - None (all existing unit tests pass and debug APK builds cleanly with all new UI, pickers, and drawer route)
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; all modified/created files <= 500 lines: `VoiceActionExecutor.kt`=187, `VoiceActionsViewModel.kt`=162, `InstalledAppPickerDialog.kt`=155, `VoiceActionEditorDialog.kt`=290, `VoiceActionsScreen.kt`=278, `AppScreen.kt`=100, `AppNavHost.kt`=142; `VoiceActionExecutor.kt` has zero `companion/` or `ui/` imports).


## Slice 8 — Long-press voice listening & speech-to-text overlay pipeline

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/voice/GhostSpeechRecognizer.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayVoiceController.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt`
- Tests added/updated:
  - None (all existing unit tests pass and debug APK builds cleanly with voice listening + Phonon reply routing wired)
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; all modified/created files <= 500 lines: `GhostSpeechRecognizer.kt`=167, `GhostOverlayVoiceController.kt`=236, `GhostOverlayWindowManager.kt`=340, `GhostAccessibilityService.kt`=469; `GhostSpeechRecognizer.kt` has zero `companion/` or `ui/` imports).


## Slice 9 — Circle-to-Search overhaul (Google Lens share + Voice Q&A + Silent Phonon reply)

- Files changed:
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchLensLauncher.kt` (created)
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchOverlay.kt`
  - `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt`
  - `android-app/app/src/test/java/com/ghostassist/app/InputIntentAndCircleSearchUnitTest.kt`
- Tests added/updated:
  - `InputIntentAndCircleSearchUnitTest`: `circleLensLauncher_buildsEncodedFallbackSearchUrl`
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; all modified/created files <= 500 lines: `CircleSearchLensLauncher.kt`=108, `CircleSearchOverlay.kt`=302, `GhostAccessibilityService.kt`=464, `InputIntentAndCircleSearchUnitTest.kt`=255; kept `answerText`/`errorText`/`isBusy` parameters with defaults on `CircleSearchOverlay` to preserve compatibility without editing `GhostSecondaryWindows.kt`; called `voiceController.startVoiceListening(PendingCircleContext(...))` matching instruction 3 and Slice 8).


## Slice 10 — Integration verification, Context Sync & documentation update

- Files changed:
  - `android-app/CONTEXT.md`
  - `icm/docs/features.md`
- Tests added/updated:
  - None (doc-only slice; full integration verification passed across unit tests, debug APK, release APK, links, line caps, and ICM checks)
- Deviations:
  - None (`JAVA_HOME=/home/faycal/Android/jdk` and `ANDROID_HOME=/home/faycal/Android/Sdk` exported for shell execution; `check_caps.py`: 164 files checked, 0 violations; `links.py`: 37 files, 72 links checked, 0 broken; `check_icm.py`: 1 archived runs, 0 violations).
