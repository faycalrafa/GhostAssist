# Master plan — Ghost Companion UX Overhaul, Phonon TTS, Voice Actions & Circle-to-Search

- Run slug: `ghost-companion-voice-phonon-overhaul` (archive folder becomes `icm/_archive/runs/YYYY-MM-DD-ghost-companion-voice-phonon-overhaul/`)
- Spec: `icm/specs/01-spec/output/spec.md`
- Status: approved 2026-12-25 by user (auto-proceed)

## Goal

Deliver all 17 requirements from `icm/specs/01-spec/output/spec.md`: fix the `ServiceLifecycleOwner` re-attach crash when tucked and re-enabled, add temporary tuck with a persistent tap-to-return notification, remove the redundant in-app Ghost in favor of default-on system overlay with first-boot permission onboarding, expand the overlay display box so `UMBRELLA`/`BOO` and new props never clip, persist typing-mode drag position and place the `:cmd` badge directly above the Ghost with zero `"Prompt"` label, auto-dismiss overlay popups on outside tap and trim `GhostOverlayMenuCard`, add `TYPING` (mini-keyboard) and `ON_CALL` (phone handset) moods plus thunder SFX on `BOO`, integrate BookReader's Phonon Voices companion (`com.novelarrow.phonon`) for silent read-aloud replies, add long-press voice listening and a programmable Voice Actions page, and overhaul Circle-to-Search for Google Lens visual search and voice-first Ghost Q&A.

## Inputs read

- `AGENTS.md`
- `android-app/CONTEXT.md`
- `icm/_rules/01-change-pipeline.md`
- `icm/_rules/02-auto-plan.md`
- `icm/_rules/11-stack-adapters.md`
- `icm/_templates/spec.md`, `icm/_templates/plan.md`
- Source inspected: `ServiceLifecycleOwner.kt`, `OverlayWindowLayoutHelper.kt`, `GhostOverlayWindowManager.kt`, `GhostAccessibilityService.kt`, `GhostOverlayMenuCard.kt`, `GhostKeyboardPeekChip.kt`, `CircleSearchOverlay.kt`, `ScreenSummarizeCoordinator.kt`, `GhostCompanionBrain.kt`, `GhostVectorCanvas.kt`, `GhostThunderEffect.kt`, `InAppGhostLayer.kt`, `GhostModels.kt`, `SettingsModels.kt`, `CommandModels.kt`, `SettingsRepository.kt`, `UpdateRepository.kt`, `PermissionUtils.kt`, `MainActivity.kt`, `SetupPermissionsScreen.kt`, `SettingsScreen.kt`, `GhostPlaygroundScreen.kt`, `GhostPlaygroundViewModel.kt`, `AppNavHost.kt`, `AppScreen.kt`, `GhostAssistDrawer.kt`, `AndroidManifest.xml`, `accessibility_service_config.xml`, `file_paths.xml`, `build.gradle.kts`, `StringsParityUnitTest.kt`, `DomainModelsUnitTest.kt`, `GhostCompanionBrainUnitTest.kt`, `SettingsAndCommandsUnitTest.kt`
- Companion reference inspected: `/home/faycal/perso/free-novel-reader-tts-android/android-app/app/src/main/java/com/novelarrow/reader/data/updater/PhononEngineManager.kt`, `.../ui/settings/PhononEngineCard.kt`, `.../playback/TtsManager.kt`, `/home/faycal/perso/phononAndroid/app/src/main/AndroidManifest.xml`

## Slice checklist

Executed top to bottom, one fresh subagent or session per slice (`icm/_rules/01-change-pipeline.md` §4). The executor ticks a box only after that slice's verification passes.

- [x] Slice 1 — Domain models, settings defaults & i18n keys
- [x] Slice 2 — Fix overlay re-attach lifecycle & temporary tuck notification
- [x] Slice 3 — Bigger display box, typing position memory, above-Ghost cmd badge & outside-tap popups
- [x] Slice 4 — New moods (`TYPING` mini-keyboard & `ON_CALL` phone) + Thunder SFX on `BOO`
- [x] Slice 5 — Remove in-app companion, default overlay ON & first-boot onboarding
- [x] Slice 6 — Phonon Voices companion TTS integration & Settings UI
- [x] Slice 7 — Programmable Voice Actions executor & management page
- [x] Slice 8 — Long-press voice listening & speech-to-text overlay pipeline
- [x] Slice 9 — Circle-to-Search overhaul (Google Lens share + Voice Q&A + Silent Phonon reply)
- [x] Slice 10 — Integration verification, Context Sync & documentation update

---

## Slice 1 — Domain models, settings defaults & i18n keys

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/java/com/ghostassist/app/domain/GhostModels.kt` | edit | `GhostMood` (`TYPING`, `ON_CALL`), `GhostPetSettings` (`overlayEnabled`, `typingPosXFraction`, `typingPosYFraction`, `soundEffectsEnabled`) |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt` | edit | `triggerMood` (1-line exhaustive stub for `TYPING` / `ON_CALL`) |
| `android-app/app/src/main/java/com/ghostassist/app/domain/SettingsModels.kt` | edit | `AppSettings` (`hasCompletedOnboarding`, `ttsEnginePackage`, `ttsSpeechRate`) |
| `android-app/app/src/main/java/com/ghostassist/app/domain/VoiceActionModels.kt` | create | `VoiceActionType`, `VoiceActionRule`, `VoiceActionMatch`, `VoiceActionMatcher`, `defaultVoiceActions()` |
| `android-app/app/src/main/java/com/ghostassist/app/data/SettingsRepository.kt` | edit | `setOnboardingCompleted`, `setTtsEnginePackage`, `setTtsSpeechRate`, `normalize` |
| `android-app/app/src/main/java/com/ghostassist/app/data/VoiceActionRepository.kt` | create | `VoiceActionRepository`, `VOICE_ACTIONS_FILE_NAME` |
| `android-app/app/src/main/res/values/strings_voice_tts.xml` | create | EN strings for tuck notification, onboarding, Phonon TTS, Voice Actions, new moods, Circle-to-Search Lens/Voice, Call/Contacts permissions |
| `android-app/app/src/main/res/values-fr/strings_voice_tts.xml` | create | FR strings matching EN keys 1:1 |
| `android-app/app/src/main/res/values-ar/strings_voice_tts.xml` | create | AR strings matching EN keys 1:1 |
| `android-app/app/src/test/java/com/ghostassist/app/VoiceActionMatcherUnitTest.kt` | create | `matcher_longestKeywordWins`, `matcher_capturesSpokenTail`, `matcher_ignoresDisabledAndPunctuation`, `repository_crudAndResetDefaults` |
| `android-app/app/src/test/java/com/ghostassist/app/DomainModelsUnitTest.kt` | edit | `appSettings_defaultsAndSerializationRoundTrip` (assert `hasCompletedOnboarding == false`, `ttsEnginePackage == null`, `ttsSpeechRate == 1.0f`, `ghostPet.overlayEnabled == true`) |
| `android-app/app/src/test/java/com/ghostassist/app/SettingsAndCommandsUnitTest.kt` | edit | `settingsAtomicRoundTripPersistsAcrossRepositoryInstances` (persist and reload onboarding, TTS package/rate, typing position fractions, `soundEffectsEnabled`) |

**Edit instructions**

1. In `GhostModels.kt`, add `TYPING` and `ON_CALL` to `enum class GhostMood`. In `GhostPetSettings`, change default `overlayEnabled: Boolean = true`, and add `val typingPosXFraction: Float? = null`, `val typingPosYFraction: Float? = null`, and `val soundEffectsEnabled: Boolean = true`.
1b. In `GhostCompanionBrain.kt`, `triggerMood`: add exhaustive stub branch `GhostMood.TYPING, GhostMood.ON_CALL -> setMoodInternal(target)` so Kotlin compilation succeeds (full typing-decay and in-call logic is implemented in Slice 4).
2. In `SettingsModels.kt`, add `val hasCompletedOnboarding: Boolean = false`, `val ttsEnginePackage: String? = null`, and `val ttsSpeechRate: Float = 1.0f` to `AppSettings`.
3. Create `VoiceActionModels.kt` (zero `android.*` imports) containing:
   - `@Serializable enum class VoiceActionType { CALL_CONTACT, SEND_EMAIL, OPEN_APP, SEARCH_CHROME, OPEN_URL, ASK_GHOST }`
   - `@Serializable data class VoiceActionRule(val id: String, val keyword: String, val label: String, val actionType: VoiceActionType, val targetValue: String = "", val displayTarget: String = "", val extraSubject: String = "", val extraBody: String = "", val enabled: Boolean = true)`
   - `data class VoiceActionMatch(val rule: VoiceActionRule, val spokenTail: String)`
   - `object VoiceActionMatcher` with `normalize(text: String): String` (lowercase, strip punctuation except whitespace/letters/digits across Unicode `\p{L}\p{N}`, collapse spaces) and `match(spokenText: String, rules: List<VoiceActionRule>): VoiceActionMatch?` (checks enabled rules with non-blank normalized keywords sorted by descending normalized keyword length; matches exact equality or `normalizedSpoken.startsWith("$kw ")` or substring word-boundary match, returning the trailing text after the matched keyword as `spokenTail`).
   - `fun defaultVoiceActions(): List<VoiceActionRule>` seeding 3 disabled-or-ready starter examples (`"search"` → `SEARCH_CHROME`, `"open chrome"` → `OPEN_APP` targeting `com.android.chrome`, `"ask ghost"` → `ASK_GHOST`).
4. In `SettingsRepository.kt`, add `suspend fun setOnboardingCompleted(completed: Boolean)`, `suspend fun setTtsEnginePackage(packageName: String?)` (converting blank to `null`), and `suspend fun setTtsSpeechRate(rate: Float)` (clamped `0.5f..2.0f`). In `normalize(settings)`, clamp `ttsSpeechRate = settings.ttsSpeechRate.coerceIn(0.5f, 2.0f)` and clamp `typingPosXFraction`/`typingPosYFraction` to `0.05f..0.95f` / `0.08f..0.90f` when non-null.
5. Create `VoiceActionRepository.kt` using `AtomicJsonStore(File(baseDir, "voice_actions.json"))` guarded by `Mutex` on `Dispatchers.IO`, exposing `rules: StateFlow<List<VoiceActionRule>>`, `current`, `load()`, `add(rule)` (reject duplicate normalized keyword with `IllegalArgumentException("Voice action keyword already exists: $kw")`), `update(rule)` (reject blank or colliding normalized keyword), `delete(id): Boolean`, `toggleEnabled(id, enabled)`, `resetDefaults()`, and singleton `getInstance(context)`.
6. Create `strings_voice_tts.xml` in `values/`, `values-fr/`, and `values-ar/` with identical `<string>` keys (zero blanks) covering:
   - `ghost_tucked_channel_name`, `ghost_tucked_notif_title`, `ghost_tucked_notif_text`, `ghost_untuck_action`
   - `ghost_mood_typing`, `ghost_mood_on_call`, `ghost_toggle_sfx`
   - `onboarding_title`, `onboarding_subtitle`, `onboarding_enable_companion`, `onboarding_enable_companion_desc`, `onboarding_continue`, `onboarding_skip`
   - `perm_call_phone_title`, `perm_call_phone_desc`, `perm_contacts_title`, `perm_contacts_desc`
   - `phonon_section_title`, `phonon_note`, `phonon_get`, `phonon_get_size`, `phonon_update`, `phonon_use`, `phonon_active`, `phonon_disable`, `phonon_manage_voices`, `phonon_test_voice`, `phonon_speech_rate`, `phonon_silent_mode_hint`, `phonon_download_failed`, `phonon_checksum_failed`, `phonon_unavailable`, `phonon_install_failed`
   - `nav_voice_actions`, `voice_actions_title`, `voice_actions_subtitle`, `voice_actions_add`, `voice_actions_empty`, `voice_actions_reset`, `voice_actions_test`, `voice_action_keyword`, `voice_action_label`, `voice_action_type`, `voice_action_target`, `voice_action_pick_contact`, `voice_action_pick_app`, `voice_action_email_subject`, `voice_action_email_body`, `voice_action_type_call`, `voice_action_type_email`, `voice_action_type_app`, `voice_action_type_chrome`, `voice_action_type_url`, `voice_action_type_ask`, `voice_action_delete_confirm`, `voice_listening_hint`, `voice_mic_permission_needed`, `voice_no_match`, `voice_error_generic`, `voice_executed_fmt`, `voice_app_picker_title`, `voice_app_picker_search`
   - `circle_action_lens`, `circle_action_ask_voice`, `circle_lens_unavailable`
7. Add unit tests in `VoiceActionMatcherUnitTest.kt`, and update `DomainModelsUnitTest.kt` and `SettingsAndCommandsUnitTest.kt` to cover all new fields, clamping, and repository persistence.

**Do not touch**

- `values/strings.xml`, `values-fr/strings.xml`, `values-ar/strings.xml` — keep all new keys isolated in `strings_voice_tts.xml` (do not delete existing strings yet until callers move in Slices 3 & 9).
- Any `companion/` file other than the 1-line exhaustive branch in `GhostCompanionBrain.triggerMood`, and any `voice/` or `ui/` files — handled in Slices 2–9.

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest
```

Pass when: exit code 0; `StringsParityUnitTest`, `VoiceActionMatcherUnitTest`, `DomainModelsUnitTest`, and `SettingsAndCommandsUnitTest` all pass with 0 failures.

**Line cap and boundaries**

- `GhostModels.kt`: ~60 lines (cap 500). `SettingsModels.kt`: ~60 lines. `VoiceActionModels.kt`: ~110 lines. `SettingsRepository.kt`: ~225 lines. `VoiceActionRepository.kt`: ~160 lines. Each `strings_voice_tts.xml`: ~95 lines.
- Layer: `domain/` (`GhostModels`, `SettingsModels`, `VoiceActionModels`) must have zero `android.*` imports.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/domain/GhostModels.kt android-app/app/src/main/java/com/ghostassist/app/domain/SettingsModels.kt android-app/app/src/main/java/com/ghostassist/app/data/SettingsRepository.kt android-app/app/src/test/java/com/ghostassist/app/DomainModelsUnitTest.kt android-app/app/src/test/java/com/ghostassist/app/SettingsAndCommandsUnitTest.kt && rm -f android-app/app/src/main/java/com/ghostassist/app/domain/VoiceActionModels.kt android-app/app/src/main/java/com/ghostassist/app/data/VoiceActionRepository.kt android-app/app/src/main/res/values/strings_voice_tts.xml android-app/app/src/main/res/values-fr/strings_voice_tts.xml android-app/app/src/main/res/values-ar/strings_voice_tts.xml android-app/app/src/test/java/com/ghostassist/app/VoiceActionMatcherUnitTest.kt`.

---

## Slice 2 — Fix overlay re-attach lifecycle & temporary tuck notification

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/ServiceLifecycleOwner.kt` | edit | `isDestroyed`, `onCreate`, `onStart`, `onResume`, `onPause`, `onStop`, `onDestroy` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/OverlayWindowLayoutHelper.kt` | edit | constructor `lifecycleProvider: () -> ServiceLifecycleOwner?`, `makeComposeView` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostTuckNotificationHelper.kt` | create | `CHANNEL_ID`, `NOTIFICATION_ID`, `show(context)`, `cancel(context)` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostUntuckReceiver.kt` | create | `ACTION_UNTUCK_GHOST`, `onReceive(context, intent)` |
| `android-app/app/src/main/AndroidManifest.xml` | edit | register `<receiver android:name=".companion.overlay.GhostUntuckReceiver" android:exported="false" />` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt` | edit | `lifecycleOwner: ServiceLifecycleOwner?`, `wasTucked`, `attach`, `detach`, `applySettings`, `shouldAttachOverlay` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt` | edit | `onTuckChanged`, `untuckNow`, `onServiceConnected`, `onDestroy` |
| `android-app/app/src/test/java/com/ghostassist/app/OverlayLifecycleUnitTest.kt` | create | `shouldAttachOverlay_matchesEnabledAndTucked`, `tuckAndUntuck_preservesOverlayEnabled` |

**Edit instructions**

1. In `ServiceLifecycleOwner.kt`, add `var isDestroyed: Boolean = false; private set`. At the top of `onCreate()`, `onStart()`, and `onResume()`, return early with `AppLogger.w(TAG, "Ignoring lifecycle transition on destroyed ServiceLifecycleOwner")` if `isDestroyed`. In `onDestroy()`, set `isDestroyed = true` after transitioning to `Lifecycle.State.DESTROYED` and calling `store.clear()`, and make it idempotent if called again. Add KDoc clarifying each `ServiceLifecycleOwner` is single-use per `attach()`.
2. In `OverlayWindowLayoutHelper.kt`, replace `private val lifecycleOwner: ServiceLifecycleOwner` with `private val lifecycleProvider: () -> ServiceLifecycleOwner?`. Inside `makeComposeView`, call `lifecycleProvider()?.attachTo(this)` before `setContent(content)`.
3. Create `GhostTuckNotificationHelper.kt`:
   - `const val CHANNEL_ID = "ghost_tucked"`, `const val NOTIFICATION_ID = 4109`.
   - `show(context: Context)`: create `NotificationChannel(CHANNEL_ID, context.getString(R.string.ghost_tucked_channel_name), NotificationManager.IMPORTANCE_LOW)` on API 26+, build a `NotificationCompat.Builder` with `R.drawable.ic_ghost_launcher`, title `R.string.ghost_tucked_notif_title`, text `R.string.ghost_tucked_notif_text`, `setOngoing(true)`, `setAutoCancel(false)`, `PRIORITY_LOW`, and `contentIntent` as an immutable `PendingIntent.getBroadcast` targeting `GhostUntuckReceiver` with action `GhostUntuckReceiver.ACTION_UNTUCK_GHOST`. Wrap `nm.notify(...)` in `try-catch (t: Throwable)` logging warning via `AppLogger` (handles missing `POST_NOTIFICATIONS` on API 33+).
   - `cancel(context: Context)`: cancel `NOTIFICATION_ID` inside `try-catch (t: Throwable)` with `AppLogger`.
4. Create `GhostUntuckReceiver.kt` extending `BroadcastReceiver` with `const val ACTION_UNTUCK_GHOST = "com.ghostassist.app.ACTION_UNTUCK_GHOST"`. In `onReceive`, verify action matches, call `val pending = goAsync()`, launch on `CoroutineScope(Dispatchers.IO)` to run `SettingsRepository.getInstance(context).updateGhostPet { it.copy(tucked = false) }`, call `GhostTuckNotificationHelper.cancel(context)`, invoke `GhostAccessibilityService.instance?.untuckNow()` on Main thread, and call `pending.finish()` in `finally`.
5. Register `GhostUntuckReceiver` inside `<application>` in `AndroidManifest.xml` with `android:exported="false"`.
6. In `GhostOverlayWindowManager.kt`:
   - Change `private val lifecycleOwner = ServiceLifecycleOwner()` to `private var lifecycleOwner: ServiceLifecycleOwner? = null`.
   - Pass `{ lifecycleOwner }` to `OverlayWindowLayoutHelper(service) { lifecycleOwner }`.
   - In `attach()`: create `val owner = ServiceLifecycleOwner()`, assign `lifecycleOwner = owner`, call `owner.onCreate(); owner.onStart(); owner.onResume()`, build the Ghost window, set `isVisible = true`, and if `wasTucked` was `true`, trigger `brain.triggerMood(GhostMood.POP)` and clear `wasTucked = false`.
   - In `detach()`: remove secondary windows and `ghostView`, set `isVisible = false`, capture `val owner = lifecycleOwner; lifecycleOwner = null`, call `owner?.onPause(); owner?.onStop(); owner?.onDestroy()`.
   - Add pure companion helper `fun shouldAttachOverlay(overlayEnabled: Boolean, tucked: Boolean): Boolean = overlayEnabled && !tucked`. In `applySettings(...)`, when `!shouldAttachOverlay(settings.overlayEnabled, settings.tucked)` set `wasTucked = settings.overlayEnabled && settings.tucked` and call `detach()`; else if `!isVisible` call `attach()`; else call `resizeGhostWindow()`.
7. In `GhostAccessibilityService.kt`:
   - Update `onTuckChanged(tucked: Boolean)` to run `settingsRepo.updateGhostPet { it.copy(tucked = tucked) }` ONLY (do NOT set `overlayEnabled = !tucked`).
   - Inside the `settingsRepo.settings.collectLatest` block after `overlayManager.applySettings(...)`: if `s.ghostPet.overlayEnabled && s.ghostPet.tucked`, call `GhostTuckNotificationHelper.show(this@GhostAccessibilityService)`; else call `GhostTuckNotificationHelper.cancel(this@GhostAccessibilityService)`.
   - Add `fun untuckNow()` running `overlayManager.applySettings(settingsRepo.current.ghostPet.copy(tucked = false), settingsRepo.current.themeMode)` and `GhostTuckNotificationHelper.cancel(this)` on Main thread.
   - In `onDestroy()`, call `GhostTuckNotificationHelper.cancel(this)` after detaching overlay.
8. Create `OverlayLifecycleUnitTest.kt` testing `GhostOverlayWindowManager.shouldAttachOverlay` truth table and `SettingsRepository.updateGhostPet { it.copy(tucked = true) }` preserving `overlayEnabled == true`, then untucking back to `tucked == false`.

**Do not touch**

- `GhostVectorCanvas.kt`, `GhostCompanionBrain.kt`, `GhostOverlayMenuCard.kt`, `GhostKeyboardPeekChip.kt`, `CircleSearchOverlay.kt` — modified in Slices 3, 4, and 9.

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; `OverlayLifecycleUnitTest` passes and debug APK builds cleanly.

**Line cap and boundaries**

- `ServiceLifecycleOwner.kt`: ~125 lines. `OverlayWindowLayoutHelper.kt`: ~98 lines. `GhostTuckNotificationHelper.kt`: ~70 lines. `GhostUntuckReceiver.kt`: ~45 lines. `GhostOverlayWindowManager.kt`: ~500 lines max (keep comments terse; if over 495 lines, move `shouldAttachOverlay` / tuck notification helper calls directly without inflating). `GhostAccessibilityService.kt`: ~470 lines.
- Layer: `companion/overlay/` may import `data/`, `domain/`, `util/`, `theme/`; must not import `ui/`.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/AndroidManifest.xml android-app/app/src/main/java/com/ghostassist/app/companion/overlay/ && rm -f android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostTuckNotificationHelper.kt android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostUntuckReceiver.kt android-app/app/src/test/java/com/ghostassist/app/OverlayLifecycleUnitTest.kt`.

---

## Slice 3 — Bigger display box, typing position memory, above-Ghost cmd badge & outside-tap popups

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostBrainTypes.kt` | create | `GhostPlan`, `GhostBrainEvent` (add `TypingPositionSaved`), `GhostSnapshot` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt` | edit | `DEFAULT_TYPING_ABOVE_KBD_PX`, `typingPosXFraction`, `typingPosYFraction`, `typingClearancePx`, `updateSettings`, `onDragEnd`, `goal` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorCanvas.kt` | edit | `paddedCanvas: Boolean = false`, `LOGICAL_CANVAS_SIZE = 150f`, `BODY_OFFSET_X = 43f`, `BODY_OFFSET_Y = 52f` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/OverlayWindowLayoutHelper.kt` | edit | `dismissablePopupParams`, `makeDismissableComposeView` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayMenuCard.kt` | edit | remove `onAskGhost`, `onRunIcmFactory` parameters and rows |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostKeyboardPeekChip.kt` | edit | remove `R.string.overlay_quick_prompt` fallback; render badge only when `!badgeText.isNullOrBlank() || isBusy` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostSecondaryWindows.kt` | create | extracted menu, peek chip, quick strip, tuck zone, thunder, ask card, circle search window manager |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt` | edit | `WINDOW_CANVAS_SCALE = 2.35f`, `ghostWindowPx()`, `bodyHalfPx()`, delegate secondary windows to `GhostSecondaryWindows`, emit `onTypingPositionChanged` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt` | edit | implement `onTypingPositionChanged(xFrac, yFrac)`; update `Callbacks` |
| `android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt` | edit | update `keyboardDocking_ltrAndRtl`; add `keyboardDocking_remembersDraggedPosition` |

**Edit instructions**

1. Create `GhostBrainTypes.kt` (zero `android.*` imports) moving `GhostPlan`, `GhostBrainEvent`, and `GhostSnapshot` out of `GhostCompanionBrain.kt`. Add `data class TypingPositionSaved(val xFraction: Float, val yFraction: Float) : GhostBrainEvent` to `GhostBrainEvent`.
2. In `GhostCompanionBrain.kt`:
   - Add `private var typingPosXFraction: Float? = null`, `private var typingPosYFraction: Float? = null`, `private var typingClearancePx: Float = DEFAULT_TYPING_ABOVE_KBD_PX` (constant `120f`).
   - Accept optional `typingPosXFraction: Float? = this.typingPosXFraction`, `typingPosYFraction: Float? = this.typingPosYFraction`, `typingClearancePx: Float = this.typingClearancePx` in `updateSettings(...)`.
   - In `goal()`, when `keyboardVisible && keyboardPeekEnabled`:
     - `val maxY = max(96f, keyboardTopY - ghostHalfHeight - KEYBOARD_GAP_PX)`
     - If `typingPosXFraction != null && typingPosYFraction != null`, return `Spot((typingPosXFraction!! * viewportWidth).coerceIn(ghostHalfHeight, max(ghostHalfHeight, viewportWidth - ghostHalfHeight)), (typingPosYFraction!! * viewportHeight).coerceIn(min(96f, maxY), maxY))`.
     - Otherwise return default above-center position: `val dockX = if (isRtl) peekOffsetPx else viewportWidth - peekOffsetPx`; `val defaultY = min(viewportHeight * 0.36f, keyboardTopY - ghostHalfHeight - typingClearancePx).coerceIn(min(96f, maxY), maxY)`.
   - In `onDragEnd(px, py)`: if `keyboardVisible && keyboardPeekEnabled`, update `typingPosXFraction = (x / viewportWidth).coerceIn(0.05f, 0.95f)` and `typingPosYFraction = (y / viewportHeight).coerceIn(0.08f, 0.90f)` WITHOUT overwriting `restX`/`restY`, and append `GhostBrainEvent.TypingPositionSaved(typingPosXFraction!!, typingPosYFraction!!)`.
3. In `GhostVectorCanvas.kt`, add parameter `paddedCanvas: Boolean = false`. When `paddedCanvas` is `true`, compute `unitScale = min(size.width, size.height) / 150f`, center a `150x150` logical box, and translate by `(43f, 52f)` before drawing the `64x64` Ghost coordinate space (giving 52 units headroom for `UMBRELLA` at `y = -31` and 43 units left/right + 34 units bottom for `1.7x` `BOO`, `POOF`, halos, keyboard, and phone). When `false`, keep the original `64f` mapping so `AboutScreen.kt`'s static `72.dp` logo stays full-size.
4. In `OverlayWindowLayoutHelper.kt`, add:
   - `fun dismissablePopupParams(width: Int, height: Int, focusable: Boolean): WindowManager.LayoutParams` adding `WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH`.
   - `fun makeDismissableComposeView(onOutsideTouch: () -> Unit, content: @Composable () -> Unit): ComposeView` attaching a `View.OnTouchListener` that calls `onOutsideTouch()` and returns `false` when `event.actionMasked == MotionEvent.ACTION_OUTSIDE`.
5. In `GhostOverlayMenuCard.kt`, remove `onAskGhost` and `onRunIcmFactory` parameters and remove their `MenuActionRow` items, leaving `Summarize Screen`, `Circle or Search`, `Trick`, and `Tuck`.
6. In `GhostKeyboardPeekChip.kt`, remove the `R.string.overlay_quick_prompt` fallback branch. Render the command surface only when `!badgeText.isNullOrBlank() || isBusy`; render the `Undo` surface only when `canUndo`.
7. Create `GhostSecondaryWindows.kt` extracting all secondary overlay windows (`menuView`, `peekView`, `stripView`, `tuckView`, `thunderView`, `askView`, `circleView`) and their state fields out of `GhostOverlayWindowManager.kt`:
   - Use `layout.dismissablePopupParams(...)` + `layout.makeDismissableComposeView(...)` for `menuView`, `askView`, and `stripView` so tapping anywhere outside immediately closes them.
   - In `updatePeekChip(...)`: show `peekView` ONLY when `visible && (!badge.isNullOrBlank() || canUndo || isBusy)`; remove `peekView` when all three are empty/false.
   - In `positionPeekChip(ghostX, ghostY, bodyHalfPx)`: position `peekView` horizontally centered around `ghostX` (clamped inside viewport) and directly ABOVE the Ghost body (`y = (ghostY - bodyHalfPx - chipHeightPx - 8dp).roundToInt().coerceAtLeast(8dp)`).
   - Remove `onAskGhost` and `onRunIcmFactory` menu callbacks when instantiating `GhostOverlayMenuCard`.
8. In `GhostOverlayWindowManager.kt`:
   - Define `WINDOW_CANVAS_SCALE = 2.35f` (`150f / 64f`). `bodySizePx()` = `BASE_GHOST_DP * sizeScale * density`; `ghostWindowPx()` = `(bodySizePx() * WINDOW_CANVAS_SCALE).roundToInt()`.
   - Render `GhostVectorCanvas(..., paddedCanvas = true)` inside the expanded transparent window.
   - Pass `typingPosXFraction = settings.typingPosXFraction`, `typingPosYFraction = settings.typingPosYFraction`, `typingClearancePx = 110f * layout.density` to `brain.updateSettings(...)`.
   - In the frame loop, drain `brain.drainEvents()` and forward `GhostBrainEvent.TypingPositionSaved` to `callbacks.onTypingPositionChanged(event.xFraction, event.yFraction)`.
   - Add `onTypingPositionChanged(xFraction: Float, yFraction: Float)` to `GhostOverlayWindowManager.Callbacks`; remove `onAskGhost` menu dependency (keep `onAskGhostSubmit` for now until Slice 8/9 replaces card flows).
9. In `GhostAccessibilityService.kt`, implement `onTypingPositionChanged(xFraction, yFraction)` calling `scope.launch { settingsRepo.updateGhostPet { it.copy(typingPosXFraction = xFraction, typingPosYFraction = yFraction) } }`.
10. Update `GhostCompanionBrainUnitTest.kt`: update `keyboardDocking_ltrAndRtl` expected Y to `min(800f * 0.36f, 500f - 26f - 120f)` (`288f`), and add `keyboardDocking_remembersDraggedPosition` asserting dragging in keyboard mode emits `TypingPositionSaved`, does not mutate normal `restX`/`restY`, and subsequent keyboard open returns to the remembered spot clamped above `keyboardTopY`.

**Do not touch**

- `GhostPlaygroundScreen.kt` (updated in Slice 4), `CircleSearchOverlay.kt` (updated in Slice 9), `MainActivity.kt` (updated in Slice 5).
- `values*/strings.xml` — keep existing unused strings untouched for safety until Slice 10 if needed.

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; `GhostCompanionBrainUnitTest` passes including `keyboardDocking_ltrAndRtl`, `keyboardDocking_remembersDraggedPosition`, and `pureKotlinFiles_haveNoAndroidImports` (add `GhostBrainTypes.kt` check to it).

**Line cap and boundaries**

- `GhostBrainTypes.kt`: ~55 lines. `GhostCompanionBrain.kt`: ~460 lines. `GhostVectorCanvas.kt`: ~410 lines. `OverlayWindowLayoutHelper.kt`: ~125 lines. `GhostOverlayMenuCard.kt`: ~275 lines. `GhostKeyboardPeekChip.kt`: ~175 lines. `GhostSecondaryWindows.kt`: ~290 lines. `GhostOverlayWindowManager.kt`: ~310 lines. `GhostAccessibilityService.kt`: ~475 lines.
- Layer: `GhostBrainTypes.kt` and `GhostCompanionBrain.kt` must have zero `android.*` imports.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/companion/ android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt && rm -f android-app/app/src/main/java/com/ghostassist/app/companion/GhostBrainTypes.kt android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostSecondaryWindows.kt`.

---

## Slice 4 — New moods (`TYPING` mini-keyboard & `ON_CALL` phone) + Thunder SFX on `BOO`

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/res/raw/sfx_thunder.wav` | create | synthesized ~1.6s 16kHz mono 16-bit PCM thunder crack + rolling rumble |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostSoundEffects.kt` | create | `GhostSoundEffects`, `playThunder(enabled: Boolean)`, `release()` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorProps.kt` | create | `drawUmbrella`, `drawPoofPuffs`, `drawSleepZzz`, `drawOrbitRing`, `drawListeningHalo`, `drawMiniKeyboard`, `drawPhoneHandset` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorCanvas.kt` | edit | delegate props to `GhostVectorProps`; animate arms/gaze/mouth for `PEEK_KEYBOARD`, `TYPING`, `ON_CALL` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt` | edit | `TYPING_DECAY_SEC = 1.4f`, `notifyUserTyped()`, `setInCall(active: Boolean)`, `triggerMood` cases for `TYPING`/`ON_CALL` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostCallMonitor.kt` | create | `GhostCallMonitor`, `start(onChanged)`, `stop()`, `isInCallMode(mode)` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt` | edit | initialize/release `GhostSoundEffects`; call `playThunder(petSettings.soundEffectsEnabled)` on `GhostBrainEvent.Thunder` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt` | edit | start/stop `GhostCallMonitor` → `brain.setInCall`; call `brain.notifyUserTyped()` on non-internal non-password `TYPE_VIEW_TEXT_CHANGED` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/ghost/GhostSandboxCard.kt` | create | extracted sandbox card from `GhostPlaygroundScreen.kt` using `GhostVectorCanvas(paddedCanvas = true)` and `GhostSoundEffects` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/ghost/GhostPlaygroundScreen.kt` | edit | add `GhostMood.TYPING` & `GhostMood.ON_CALL` chips, `soundEffectsEnabled` toggle, and Untuck button when `pet.tucked` |
| `android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt` | edit | `typingActivity_transitionsAndDecaysToPeekKeyboard`, `inCall_setsAndClearsOnCallMood` |

**Edit instructions**

1. Generate `android-app/app/src/main/res/raw/sfx_thunder.wav` deterministically with Python stdlib:
   ```bash
   mkdir -p android-app/app/src/main/res/raw && python3 -c "
   import math, random, struct, wave
   sr, dur = 16000, 1.6
   rng = random.Random(42)
   n = int(sr * dur)
   lp = 0.0
   frames = bytearray()
   for i in range(n):
       t = i / sr
       crack = rng.uniform(-1, 1) * math.exp(-t * 14.0) * 0.9
       white = rng.uniform(-1, 1)
       lp = lp * 0.93 + white * 0.07
       rumble_env = min(1.0, t / 0.06) * math.exp(-t * 2.1) * (0.7 + 0.3 * math.sin(t * 21.0))
       sample = (crack + lp * 2.8 * rumble_env) * 0.72
       val = max(-32767, min(32767, int(sample * 32767)))
       frames += struct.pack('<h', val)
   with wave.open('android-app/app/src/main/res/raw/sfx_thunder.wav', 'wb') as w:
       w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr); w.writeframes(frames)
   "
   ```
2. Create `GhostSoundEffects.kt`: wrap `SoundPool` (`maxStreams = 2`, `USAGE_ASSISTANCE_SONIFICATION`, `CONTENT_TYPE_SONIFICATION`) loading `R.raw.sfx_thunder`, track `loaded`, check `AudioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL`, expose `playThunder(enabled: Boolean)` and `release()`, guarding every call with `try-catch (t: Throwable)` + `AppLogger`.
3. Create `GhostVectorProps.kt` moving `drawUmbrella`, `drawPoofPuffs`, `drawSleepZzz`, `drawOrbitRing`, and `drawListeningHalo` out of `GhostVectorCanvas.kt`, and adding:
   - `internal fun DrawScope.drawMiniKeyboard(timeSec: Float, isActivelyTyping: Boolean)`: rounded obsidian body (`Offset(10f, 46f)`, `Size(44f, 14f)`, `CornerRadius(3f, 3f)`), `1f` hairline rim, 3 rows of tiny key rects; when `isActivelyTyping` is `true`, highlight 2 rotating key indices per frame in `SkyTop` (`#38BDF8`) synced to `timeSec * 14f`.
   - `internal fun DrawScope.drawPhoneHandset(timeSec: Float)`: rounded obsidian smartphone (`Offset(48f, 20f)`, `Size(12f, 22f)`, `CornerRadius(2.6f, 2.6f)`) rotated `-14f` against Ghost's right cheek, glowing cyan top earpiece/screen strip, and 2 pulsing `drawArc` sound-wave arcs radiating outward.
4. Update `GhostVectorCanvas.kt` to call `GhostVectorProps` helpers:
   - Draw `drawMiniKeyboard(timeSec, mood == GhostMood.TYPING)` when `mood == GhostMood.PEEK_KEYBOARD || mood == GhostMood.TYPING`.
   - Draw `drawPhoneHandset(timeSec)` when `mood == GhostMood.ON_CALL`.
   - Animate arms: `PEEK_KEYBOARD` holds both arms angled gently over the keyboard (`leftDeg = -18f`, `rightDeg = 18f`); `TYPING` alternates left/right paw vertical bob (`sin(timeSec * 28f)` / `sin(timeSec * 28f + PI)`); `ON_CALL` raises right arm (`rightDeg = -52f`) to hold phone.
   - Gaze shifts downward (`gazeY = 0.65f`) for `PEEK_KEYBOARD` / `TYPING`; mouth gently pulses as a tiny oval when `ON_CALL`.
5. Update `GhostCompanionBrain.kt`:
   - Add `TYPING_DECAY_SEC = 1.4f`, `private var typingActiveUntil = -1f`, `private var inCall = false`.
   - Add `fun notifyUserTyped()`: set `typingActiveUntil = t + TYPING_DECAY_SEC`, `asleep = false`, `lastInput = t`; if `keyboardVisible && keyboardPeekEnabled && !held && activeTrick == null`, set `GhostMood.TYPING`.
   - Add `fun setInCall(active: Boolean)`: update `inCall = active`; if `active && !held && activeTrick == null`, `dropReading(); asleep = false; setMoodInternal(GhostMood.ON_CALL)`; else if `!active && mood == GhostMood.ON_CALL`, `setMoodInternal(resolvedIdleMood())`.
   - In `step(dt)`, when `mood == GhostMood.TYPING && t >= typingActiveUntil && !held && activeTrick == null`, transition back to `resolvedIdleMood()` (`PEEK_KEYBOARD` if keyboard visible).
   - Update `resolvedIdleMood()` priority: `keyboardVisible && keyboardPeekEnabled` (`TYPING` if `t < typingActiveUntil` else `PEEK_KEYBOARD`) > `inCall` (`ON_CALL`) > `assistantMood` > `asleep` > `reading` > `CALM`.
   - Add `GhostMood.TYPING` and `GhostMood.ON_CALL` cases in `triggerMood(...)`.
6. Create `GhostCallMonitor.kt` checking `AudioManager.mode in setOf(MODE_RINGTONE, MODE_IN_CALL, MODE_IN_COMMUNICATION)` using `addOnModeChangedListener` on API 31+ (`removeOnModeChangedListener` in `stop()`) and a `Handler(Looper.getMainLooper())` 1500ms polling `Runnable` on API 26–30, deduplicating emissions and catching all `Throwable` via `AppLogger`.
7. In `GhostAccessibilityService.kt`, create/start `GhostCallMonitor` in `onServiceConnected()` forwarding to `brain.setInCall(inCall)` and stop in `onDestroy()`. In `onAccessibilityEvent`, on non-internal `TYPE_VIEW_TEXT_CHANGED` (guard `!isPassword`), call `brain.notifyUserTyped()`.
8. In `GhostOverlayWindowManager.kt`, create `GhostSoundEffects(service)`, release it in `detach()`/`destroy()`, and call `soundEffects.playThunder(petSettings.soundEffectsEnabled)` when `GhostBrainEvent.Thunder` is drained from `brain` (deduped by `lastThunderPulseId`).
9. Extract `GhostSandboxCard.kt` from `GhostPlaygroundScreen.kt` using `GhostVectorCanvas(paddedCanvas = true)` and playing thunder SFX via `GhostSoundEffects` when `GhostBrainEvent.Thunder` fires. In `GhostPlaygroundScreen.kt`, add `GhostMood.TYPING to R.string.ghost_mood_typing`, `GhostMood.ON_CALL to R.string.ghost_mood_on_call`, a `ToggleRow(stringResource(R.string.ghost_toggle_sfx), pet.soundEffectsEnabled)`, and an Untuck button (`R.string.ghost_untuck_action`) visible when `pet.tucked` is `true`.
10. Add `typingActivity_transitionsAndDecaysToPeekKeyboard` and `inCall_setsAndClearsOnCallMood` to `GhostCompanionBrainUnitTest.kt`.

**Do not touch**

- `MainActivity.kt`, `InAppGhostLayer.kt` (removed in Slice 5), `SettingsScreen.kt` (Slice 6).

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; `GhostCompanionBrainUnitTest` passes including the two new mood tests, and `sfx_thunder.wav` compiles cleanly into `R.raw.sfx_thunder`.

**Line cap and boundaries**

- `GhostSoundEffects.kt`: ~65 lines. `GhostVectorProps.kt`: ~210 lines. `GhostVectorCanvas.kt`: ~290 lines. `GhostCompanionBrain.kt`: ~490 lines max (if close to 495, keep helper lines concise). `GhostCallMonitor.kt`: ~80 lines. `GhostSandboxCard.kt`: ~145 lines. `GhostPlaygroundScreen.kt`: ~380 lines. `GhostOverlayWindowManager.kt`: ~330 lines.
- Layer: `GhostCompanionBrain.kt` stays pure Kotlin (zero `android.*` imports).

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/companion/ android-app/app/src/main/java/com/ghostassist/app/ui/ghost/GhostPlaygroundScreen.kt android-app/app/src/test/java/com/ghostassist/app/GhostCompanionBrainUnitTest.kt && rm -f android-app/app/src/main/res/raw/sfx_thunder.wav android-app/app/src/main/java/com/ghostassist/app/companion/GhostSoundEffects.kt android-app/app/src/main/java/com/ghostassist/app/companion/GhostVectorProps.kt android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostCallMonitor.kt android-app/app/src/main/java/com/ghostassist/app/ui/ghost/GhostSandboxCard.kt`.

---

## Slice 5 — Remove in-app companion, default overlay ON & first-boot onboarding

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/java/com/ghostassist/app/companion/InAppGhostLayer.kt` | delete | entire file |
| `android-app/app/src/main/java/com/ghostassist/app/companion/GhostSpeechBubble.kt` | delete | entire file |
| `android-app/app/src/main/java/com/ghostassist/app/util/PermissionUtils.kt` | edit | `hasCallPhonePermission(context)`, `hasReadContactsPermission(context)` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/onboarding/FirstBootOnboardingScreen.kt` | create | `FirstBootOnboardingScreen` |
| `android-app/app/src/main/java/com/ghostassist/app/MainActivity.kt` | edit | remove `InAppGhostLayer`; track `settingsLoaded`; render `FirstBootOnboardingScreen` when `settingsLoaded && !settings.hasCompletedOnboarding` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/settings/SetupPermissionsScreen.kt` | edit | add optional `CALL_PHONE` and `READ_CONTACTS` permission cards |

**Edit instructions**

1. Delete `InAppGhostLayer.kt` and `GhostSpeechBubble.kt` (confirmed zero remaining references after removing from `MainActivity.kt`).
2. In `PermissionUtils.kt`, add `hasCallPhonePermission(context: Context): Boolean` checking `Manifest.permission.CALL_PHONE` and `hasReadContactsPermission(context: Context): Boolean` checking `Manifest.permission.READ_CONTACTS`, both wrapped in `try-catch (t: Throwable)` with `AppLogger`.
3. Create `FirstBootOnboardingScreen.kt` in `ui/onboarding/`:
   - Full-screen Obsidian surface (`MaterialTheme.colorScheme.background`) with `LazyColumn` (`readingColumn()`).
   - Header featuring centered `GhostVectorCanvas(mood = GhostMood.HAPPY, timeSec = ..., paddedCanvas = true)` (`120.dp`), `R.string.onboarding_title`, `R.string.onboarding_subtitle`.
   - `ObsidianCard` containing `"Enable Ghost Companion"` switch initialized from `initialOverlayEnabled` (defaults `true`).
   - Live permission cards refreshed on `Lifecycle.Event.ON_RESUME` for: Accessibility Service, Display Over Apps, Notifications (`POST_NOTIFICATIONS` launcher on API 33+), Battery Optimization, and optional Microphone (`RECORD_AUDIO` launcher).
   - Bottom pinned actions: `ObsidianPrimaryButton(R.string.onboarding_continue)` and `ObsidianSecondaryButton(R.string.onboarding_skip)`, invoking `onComplete(enableCompanion: Boolean)`.
4. In `MainActivity.kt`:
   - Remove `import com.ghostassist.app.companion.InAppGhostLayer` and the `InAppGhostLayer(...)` composable block (and unused `ghostMoodOverride` / `RunStatus` import if unreferenced).
   - Add `var settingsLoaded by remember { mutableStateOf(false) }` set to `true` in `finally` of `LaunchedEffect(Unit) { settingsRepository.load() ... }`.
   - Inside `GhostAssistTheme`, when `settingsLoaded && !settings.hasCompletedOnboarding`, display `FirstBootOnboardingScreen(initialOverlayEnabled = settings.ghostPet.overlayEnabled, onComplete = { enableCompanion -> scope.launch { settingsRepository.updateGhostPet { it.copy(overlayEnabled = enableCompanion, tucked = false) }; settingsRepository.setOnboardingCompleted(true) } })`.
   - Once `hasCompletedOnboarding` is `true`, render the `ModalNavigationDrawer` + `AppNavHost` as before with no in-app ghost overlay.
5. In `SetupPermissionsScreen.kt`, add `rememberLauncherForActivityResult(RequestPermission())` launchers for `Manifest.permission.CALL_PHONE` and `Manifest.permission.READ_CONTACTS`, and append two optional `PermissionCard` items using `R.string.perm_call_phone_*` and `R.string.perm_contacts_*`.

**Do not touch**

- `GhostPlaygroundScreen.kt` (still uses `GhostDialogueBank` and `GhostVectorCanvas` directly).
- `SettingsScreen.kt` (Phonon card added in Slice 6).

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; zero references to `InAppGhostLayer` or `GhostSpeechBubble` remain anywhere in `android-app/app/src/`.

**Line cap and boundaries**

- `PermissionUtils.kt`: ~175 lines. `FirstBootOnboardingScreen.kt`: ~240 lines. `MainActivity.kt`: ~195 lines. `SetupPermissionsScreen.kt`: ~260 lines.
- Layer: `ui/onboarding/` may import `companion/GhostVectorCanvas`, `util/PermissionUtils`, `theme/`, `ui/common/`.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/MainActivity.kt android-app/app/src/main/java/com/ghostassist/app/util/PermissionUtils.kt android-app/app/src/main/java/com/ghostassist/app/ui/settings/SetupPermissionsScreen.kt android-app/app/src/main/java/com/ghostassist/app/companion/InAppGhostLayer.kt android-app/app/src/main/java/com/ghostassist/app/companion/GhostSpeechBubble.kt && rm -rf android-app/app/src/main/java/com/ghostassist/app/ui/onboarding`.

---

## Slice 6 — Phonon Voices companion TTS integration & Settings UI

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/AndroidManifest.xml` | edit | add optional `CALL_PHONE`, `READ_CONTACTS`; add `<queries>` for `TTS_SERVICE`, `com.novelarrow.phonon`, `com.google.ar.lens`, `com.google.android.googlequicksearchbox`, `com.android.chrome` |
| `android-app/app/src/main/java/com/ghostassist/app/voice/PhononEngineManager.kt` | create | `PACKAGE`, `INFO_URL`, `EngineRelease`, `PhononEngineStatus`, `parseRelease`, `resolve`, `isInstalled`, `refresh`, `download`, `cancel`, `install`, `openPhononApp` |
| `android-app/app/src/main/java/com/ghostassist/app/voice/GhostTtsManager.kt` | create | `GhostTtsTextUtils` (`detectLocaleTag`, `chunkForSpeech`), `GhostTtsManager` (`isPhononConfigured`, `speak`, `stop`, `isSpeaking`, `shutdown`, `getInstance`) |
| `android-app/app/src/main/java/com/ghostassist/app/ui/settings/PhononTtsCard.kt` | create | `PhononTtsCard` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/settings/SettingsScreen.kt` | edit | render `PhononTtsCard` inside the `LazyColumn` services section |
| `android-app/app/src/test/java/com/ghostassist/app/PhononAndTtsUnitTest.kt` | create | `phononParseRelease_andResolveStates`, `ttsDetectLocaleTag_handlesEnFrAr`, `ttsChunkForSpeech_splitsAtSentenceBounds` |

**Edit instructions**

1. In `AndroidManifest.xml`, add `<uses-permission android:name="android.permission.CALL_PHONE" />`, `<uses-permission android:name="android.permission.READ_CONTACTS" />`, `<uses-feature android:name="android.hardware.telephony" android:required="false" />`, and inside `<queries>` add:
   - `<intent><action android:name="android.intent.action.TTS_SERVICE" /></intent>`
   - `<package android:name="com.novelarrow.phonon" />`
   - `<package android:name="com.google.ar.lens" />`
   - `<package android:name="com.google.android.googlequicksearchbox" />`
   - `<package android:name="com.android.chrome" />`
2. Create `PhononEngineManager.kt` matching BookReader's companion contract:
   - `const val PACKAGE = "com.novelarrow.phonon"`
   - `const val INFO_URL = "https://github.com/faycalrafa/free-novel-reader-tts-android/releases/latest/download/phonon-engine.json"`
   - `data class EngineRelease(val versionName: String, val versionCode: Long, val size: Long, val sha256: String, val downloadUrl: String)`
   - `sealed interface PhononEngineStatus` (`NotInstalled`, `Installed`, `UpdateAvailable`, `Downloading`, `ReadyToInstall`, `Failed(@StringRes val messageRes: Int)`)
   - `parseRelease(json: String): EngineRelease?` validating non-blank `versionName`, `versionCode > 0`, `size > 0`, non-blank `sha256`, and safe `apk` filename (no `/`). Uses `org.json.JSONObject` or `kotlinx.serialization.json.Json` (prefer `kotlinx.serialization.json.Json { ignoreUnknownKeys = true }` so `parseRelease` runs cleanly in pure JVM unit tests!).
   - `resolve(installedCode: Long?, installedName: String?, release: EngineRelease?): PhononEngineStatus`
   - `isInstalled(context: Context): Boolean` checking `packageManager.getPackageInfo(PACKAGE, 0)` cleanly inside `try-catch`.
   - `refresh(context, force = false)`, `download(context)` (reusing `UpdateRepository.getInstance().downloadApk(...)`, verifying SHA-256 hex digest, deleting damaged file on mismatch, invoking `UpdateRepository.getInstance().triggerInstall(context, file)` or opening install-unknown-apps settings if `!packageManager.canRequestPackageInstalls()`), `cancel(context)`, `openPhononApp(context)`.
3. Create `GhostTtsManager.kt`:
   - Pure Kotlin `object GhostTtsTextUtils`:
     - `detectLocaleTag(text: String): String`: returns `"ar"` if any Arabic char (`\u0600..\u06FF` or `\u0750..\u077F`), `"fr"` if French diacritics (`[àâçéèêëîïôùûüÿœæ]`) or 2+ common French words (`\b(le|la|les|des|une|est|dans|pour|avec|sur|vous|nous)\b`), else `"en"`.
     - `chunkForSpeech(text: String, maxChunkChars: Int = 3500): List<String>`: splits long strings on sentence punctuation (`. `, `! `, `? `, `؟ `, `\n`) or whitespace without dropping words or returning blank chunks.
   - `class GhostTtsManager private constructor(context: Context)`:
     - `val isSpeaking: StateFlow<Boolean>`
     - `fun isPhononConfigured(context: Context, settings: AppSettings): Boolean = settings.ttsEnginePackage == PhononEngineManager.PACKAGE && PhononEngineManager.isInstalled(context)`
     - `fun speak(text: String, enginePackage: String?, speechRate: Float = 1.0f, onDone: (() -> Unit)? = null)`: stops any current speech, lazily initializes or switches `TextToSpeech(appContext, listener, enginePackage)` when `enginePackage` changes, configures `AudioAttributes(CONTENT_TYPE_SPEECH, USAGE_MEDIA)`, detects locale via `GhostTtsTextUtils.detectLocaleTag`, sets `speechRate.coerceIn(0.5f, 2.0f)`, queues chunks with `UtteranceProgressListener` updating `_isSpeaking` and invoking `onDone` after final chunk.
     - `fun stop()`, `fun shutdown()`, singleton `getInstance(context)`.
4. Create `PhononTtsCard.kt`: Obsidian card refreshed on `Lifecycle.Event.ON_RESUME`, displaying:
   - Header `R.string.phonon_section_title` + status chip (`Installed` / `Active` / `Not installed`).
   - Action states matching `PhononEngineStatus`: Get (`phonon_get_size` / `phonon_get`), Downloading linear progress + Cancel, Install, Update, Installed (`Use Phonon Voices` or `Active` + `Disable`), `Manage Voices` (calls `PhononEngineManager.openPhononApp`), and `Test Voice` (speaks sample sentence via `GhostTtsManager`).
   - Speech Rate slider (`0.5f..2.0f`) persisting via `settingsRepository.setTtsSpeechRate`.
   - Hint text `R.string.phonon_silent_mode_hint` explaining that replies speak aloud with no text popup when Phonon is active.
5. In `SettingsScreen.kt`, add one `item { PhononTtsCard(settings, settingsRepository) }` right after the Services card (keep file `<= 470` lines).
6. Create `PhononAndTtsUnitTest.kt` verifying `PhononEngineManager.parseRelease` (valid + malformed + path-traversal rejection), `PhononEngineManager.resolve`, `GhostTtsTextUtils.detectLocaleTag` (`en`, `fr`, `ar`), and `GhostTtsTextUtils.chunkForSpeech`.

**Do not touch**

- `GhostAccessibilityService.kt` / `GhostOverlayWindowManager.kt` — TTS reply routing wires in Slice 8.

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; `PhononAndTtsUnitTest` passes and debug APK builds cleanly.

**Line cap and boundaries**

- `PhononEngineManager.kt`: ~235 lines. `GhostTtsManager.kt`: ~220 lines. `PhononTtsCard.kt`: ~215 lines. `SettingsScreen.kt`: ~460 lines.
- Layer: `voice/` may import `data/`, `domain/`, `util/`; must not import `companion/` or `ui/`.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/AndroidManifest.xml android-app/app/src/main/java/com/ghostassist/app/ui/settings/SettingsScreen.kt && rm -f android-app/app/src/main/java/com/ghostassist/app/voice/PhononEngineManager.kt android-app/app/src/main/java/com/ghostassist/app/voice/GhostTtsManager.kt android-app/app/src/main/java/com/ghostassist/app/ui/settings/PhononTtsCard.kt android-app/app/src/test/java/com/ghostassist/app/PhononAndTtsUnitTest.kt`.

---

## Slice 7 — Programmable Voice Actions executor & management page

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/java/com/ghostassist/app/voice/VoiceActionExecutor.kt` | create | `VoiceExecutionResult`, `VoiceActionExecutor.execute(context, match)` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/voice/VoiceActionsViewModel.kt` | create | `VoiceActionsUiState`, `VoiceActionsViewModel` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/voice/InstalledAppPickerDialog.kt` | create | `InstalledAppEntry`, `InstalledAppPickerDialog` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/voice/VoiceActionEditorDialog.kt` | create | `VoiceActionEditorDialog` (with Contact picker + App picker) |
| `android-app/app/src/main/java/com/ghostassist/app/ui/voice/VoiceActionsScreen.kt` | create | `VoiceActionsScreen` |
| `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppScreen.kt` | edit | add `VOICE_ACTIONS` (`Icons.Outlined.RecordVoiceOver`, `showInDrawer = true`) |
| `android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppNavHost.kt` | edit | wire `AppScreen.VOICE_ACTIONS` → `VoiceActionsScreen` |

**Edit instructions**

1. Create `VoiceActionExecutor.kt`:
   - `sealed interface VoiceExecutionResult { data class Launched(val message: String) : VoiceExecutionResult; data class DelegateToGhost(val prompt: String) : VoiceExecutionResult; data class Failed(val errorMessage: String) : VoiceExecutionResult }`
   - `execute(context: Context, match: VoiceActionMatch): VoiceExecutionResult` handling each `VoiceActionType`:
     - `CALL_CONTACT`: build `tel:${Uri.encode(rule.targetValue.trim())}`; if `PermissionUtils.hasCallPhonePermission(context)` launch `Intent.ACTION_CALL`, else launch `Intent.ACTION_DIAL` (always with `FLAG_ACTIVITY_NEW_TASK`). Return `Launched(...)`.
     - `SEND_EMAIL`: build `Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))` with `EXTRA_EMAIL = arrayOf(rule.targetValue.trim())`, `EXTRA_SUBJECT = rule.extraSubject`, `EXTRA_TEXT = match.spokenTail.ifBlank { rule.extraBody }`, `FLAG_ACTIVITY_NEW_TASK`.
     - `OPEN_APP`: `context.packageManager.getLaunchIntentForPackage(rule.targetValue.trim())`, add `FLAG_ACTIVITY_NEW_TASK` and start; return `Failed` if null.
     - `SEARCH_CHROME`: query = `match.spokenTail.ifBlank { rule.targetValue }`, URL = `"https://www.google.com/search?q=${Uri.encode(query.ifBlank { "search" })}"`, set `package = "com.android.chrome"` if Chrome is installed, else open in default browser.
     - `OPEN_URL`: normalize URL (prepend `https://` if missing scheme), launch `Intent.ACTION_VIEW`.
     - `ASK_GHOST`: return `VoiceExecutionResult.DelegateToGhost(listOf(rule.targetValue, match.spokenTail).filter { it.isNotBlank() }.joinToString(" ").trim())`.
   - Guard all `startActivity` calls with `try-catch (t: Throwable)` and `AppLogger`.
2. Create `VoiceActionsViewModel.kt` wrapping `VoiceActionRepository` with CRUD (`openAdd`, `openEdit`, `dismissDialog`, `saveRule`, `toggleEnabled`, `requestDelete`, `confirmDelete`, `resetDefaults`, `clearError`). Holds no `Context`/`Activity`/`View`.
3. Create `InstalledAppPickerDialog.kt`: queries launchable apps (`ACTION_MAIN`/`CATEGORY_LAUNCHER`) off the main thread (`Dispatchers.IO`), sorts alphabetically by label, provides live search filter box inside `ObsidianDialog`.
4. Create `VoiceActionEditorDialog.kt`: keyword input, optional label, `FlowRow` chips for all 6 `VoiceActionType` values, and dynamic fields:
   - `CALL_CONTACT`: phone number field + Contact Picker button (`ActivityResultContracts.PickContact` + `ContactsContract.CommonDataKinds.Phone` query, checking `READ_CONTACTS` launcher when needed).
   - `SEND_EMAIL`: recipient email, subject, default body.
   - `OPEN_APP`: selected app label/package + `"Pick App"` button opening `InstalledAppPickerDialog`.
   - `SEARCH_CHROME`: default query (optional).
   - `OPEN_URL`: URL input.
   - `ASK_GHOST`: prompt prefix input.
5. Create `VoiceActionsScreen.kt`: `ObsidianTopBar` with drawer icon, Add button (`Icons.Outlined.Add`), Reset Defaults button, and `LazyColumn` of rule cards showing keyword code chip, label, action type chip, target preview, enable `Switch`, Test button (runs `VoiceActionExecutor.execute`), Edit button, Delete button (confirmation `ObsidianDialog`).
6. Add `VOICE_ACTIONS(titleRes = R.string.nav_voice_actions, icon = Icons.Outlined.RecordVoiceOver, showInDrawer = true, sectionKey = "voice_actions")` to `AppScreen.kt` (right after `GHOST_PLAYGROUND`). In `AppNavHost.kt`, wire `AppScreen.VOICE_ACTIONS` to `VoiceActionsScreen` using `VoiceActionRepository.getInstance(appContext)`. (`GhostAssistDrawer.kt` renders all `showInDrawer` entries automatically.)

**Do not touch**

- `GhostAccessibilityService.kt` (voice action execution from long-press wires in Slice 8).

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; debug APK compiles with all new UI, pickers, and drawer route.

**Line cap and boundaries**

- `VoiceActionExecutor.kt`: ~140 lines. `VoiceActionsViewModel.kt`: ~135 lines. `InstalledAppPickerDialog.kt`: ~120 lines. `VoiceActionEditorDialog.kt`: ~270 lines. `VoiceActionsScreen.kt`: ~250 lines. `AppScreen.kt`: ~100 lines. `AppNavHost.kt`: ~145 lines.
- Layer: `voice/VoiceActionExecutor.kt` must not import `companion/` or `ui/`.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppScreen.kt android-app/app/src/main/java/com/ghostassist/app/ui/navigation/AppNavHost.kt && rm -rf android-app/app/src/main/java/com/ghostassist/app/ui/voice android-app/app/src/main/java/com/ghostassist/app/voice/VoiceActionExecutor.kt`.

---

## Slice 8 — Long-press voice listening & speech-to-text overlay pipeline

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/java/com/ghostassist/app/voice/GhostSpeechRecognizer.kt` | create | `GhostSpeechRecognizer`, `isListening`, `startListening`, `stopListening`, `destroy` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayVoiceController.kt` | create | `PendingCircleContext`, `GhostOverlayVoiceController`, `startVoiceListening`, `attachCircleContextAndListen`, `stopSpeakingOrListening`, `deliverReply`, `isActiveSpeechOrListening`, `destroy` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt` | edit | add `onGhostLongPressVoice`, `onStopSpeakingOrListening`, `isSpeakingOrListening` check on single tap and long press |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt` | edit | instantiate `GhostOverlayVoiceController`; route `onSummarizeScreen`, `onAskGhostSubmit`, `onGhostLongPressVoice`, and `onStopSpeakingOrListening` through it |

**Edit instructions**

1. Create `GhostSpeechRecognizer.kt`:
   - Runs all `SpeechRecognizer` calls on `Handler(Looper.getMainLooper())`.
   - Checks `SpeechRecognizer.isRecognitionAvailable(context)`.
   - `startListening(languageTag: String, onResult: (String) -> Unit, onError: (Int, String) -> Unit)`: creates/reuses `SpeechRecognizer`, launches `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` with `EXTRA_LANGUAGE_MODEL = LANGUAGE_MODEL_FREE_FORM`, optional `EXTRA_LANGUAGE` when `languageTag` is non-blank, `EXTRA_PARTIAL_RESULTS = false`, `EXTRA_MAX_RESULTS = 1`. Maps `ERROR_NO_MATCH` / `ERROR_SPEECH_TIMEOUT` / other errors cleanly to localized messages, resets `isListening = false`, logs via `AppLogger`.
   - `stopListening()` cancels active recognition and sets `isListening = false`. `destroy()` tears down recognizer inside `try-catch`.
2. Create `GhostOverlayVoiceController.kt`:
   - Holds `GhostSpeechRecognizer`, `GhostTtsManager.getInstance(service)`, `VoiceActionRepository.getInstance(service)`, `ScreenSummarizeCoordinator`, and `@Volatile private var pendingCircleContext: PendingCircleContext? = null`.
   - `data class PendingCircleContext(val extractedText: String, val croppedJpegBytes: ByteArray?)`.
   - `val isActiveSpeechOrListening: Boolean get() = recognizer.isListening || ttsManager.isSpeaking.value`.
   - `fun deliverReply(title: String, result: CommandExecutionResult)`:
     - Reads `val settings = settingsRepo.current`.
     - If `ttsManager.isPhononConfigured(service, settings)`:
       - Do **NOT** call `overlayManager.showAskCard(...)` or `updateAskCard(...)` (zero text on screen!).
       - Determine spoken text: `if (result.success) result.outputText else (result.errorMessage ?: service.getString(R.string.voice_error_generic))`.
       - Set `overlayManager.setBusy(true, GhostMood.HAPPY)` and call `ttsManager.speak(spokenText, settings.ttsEnginePackage, settings.ttsSpeechRate) { mainHandler.post { overlayManager.setBusy(false) } }`.
     - Else: display `overlayManager.showAskCard(title, showInput = false, loading = false, result = result.outputText.takeIf { result.success }, error = result.errorMessage.takeIf { !result.success })`.
   - `fun startVoiceListening(contextToAttach: PendingCircleContext? = null)`:
     - Checks `PermissionUtils.hasRecordAudioPermission(service)`; if false, shows Toast `R.string.voice_mic_permission_needed` and returns.
     - Stops any active TTS playback, stores `pendingCircleContext = contextToAttach`, sets `overlayManager.setBusy(true, GhostMood.LISTENING)`, starts `recognizer.startListening(settingsRepo.current.language.tag, onResult = ::handleSpokenText, onError = ::handleVoiceError)`.
   - `private fun handleSpokenText(transcript: String)`:
     - Captures and clears `val circleCtx = pendingCircleContext; pendingCircleContext = null`.
     - If `circleCtx != null`: immediately runs `coordinator.askGhost(transcript, circleCtx.extractedText, circleCtx.croppedJpegBytes)` in `scope` (`overlayManager.setBusy(true, GhostMood.THINKING)`) and calls `deliverReply(service.getString(R.string.circle_action_ask_voice), res)`.
     - Else matches `VoiceActionMatcher.match(transcript, voiceActionRepo.current)`:
       - If matched, calls `VoiceActionExecutor.execute(service, match)`:
         - `Launched`: sets `overlayManager.setBusy(false)` and shows brief Toast or speaks confirmation if Phonon active.
         - `DelegateToGhost(prompt)`: runs `coordinator.askGhost(prompt, screenContext = extractScreenText())` and calls `deliverReply(...)`.
         - `Failed(err)`: clears busy, shows Toast / speaks error.
       - If no rule matches: runs `coordinator.askGhost(transcript, screenContext = extractScreenText())` and calls `deliverReply(service.getString(R.string.app_name), res)`.
   - `fun stopSpeakingOrListening()`: cancels `recognizer`, stops `ttsManager`, clears `pendingCircleContext`, clears busy mood.
3. In `GhostOverlayWindowManager.kt`:
   - Add to `Callbacks`: `fun isSpeakingOrListening(): Boolean`, `fun onStopSpeakingOrListening()`, `fun onGhostLongPressVoice()`.
   - In `detectTapGestures`:
     - `onTap`: if `callbacks.isSpeakingOrListening()` → `callbacks.onStopSpeakingOrListening()`; else if `snapshot.keyboardDocked` → `callbacks.onKeyboardExecute()`; else toggle menu.
     - `onLongPress`: if `snapshot.keyboardDocked` → toggle `GhostQuickCommandStrip` (confirmed A1); else → `callbacks.onGhostLongPressVoice()`.
4. In `GhostAccessibilityService.kt`:
   - Construct `voiceController = GhostOverlayVoiceController(this, settingsRepo, coordinator, overlayManager, scope, ::extractScreenText)` and load `voiceActionRepo` on `onServiceConnected()`.
   - Implement `isSpeakingOrListening()`, `onStopSpeakingOrListening()`, and `onGhostLongPressVoice()`.
   - Update `onSummarizeScreen()` and `onAskGhostSubmit()` so when `GhostTtsManager.isPhononConfigured` is `true`, no `showAskCard` loading/result popup is shown and replies route through `voiceController.deliverReply(...)` (confirmed A2). When Phonon is not configured, keep the existing `showAskCard` behavior.
   - Call `voiceController.destroy()` in `onDestroy()`.

**Do not touch**

- `CircleSearchOverlay.kt` (updated in Slice 9).
- `VoiceActionsScreen.kt` (completed in Slice 7).

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; debug APK compiles cleanly with voice listening + Phonon reply routing wired.

**Line cap and boundaries**

- `GhostSpeechRecognizer.kt`: ~145 lines. `GhostOverlayVoiceController.kt`: ~215 lines. `GhostOverlayWindowManager.kt`: ~345 lines. `GhostAccessibilityService.kt`: ~460 lines.
- Layer: `voice/` stays free of `companion/` and `ui/` imports; `companion/overlay/GhostOverlayVoiceController.kt` orchestrates both.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayWindowManager.kt android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt && rm -f android-app/app/src/main/java/com/ghostassist/app/voice/GhostSpeechRecognizer.kt android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostOverlayVoiceController.kt`.

---

## Slice 9 — Circle-to-Search overhaul (Google Lens share + Voice Q&A + Silent Phonon reply)

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchLensLauncher.kt` | create | `CROP_FILE_NAME`, `buildGoogleWebSearchUrl`, `launch(context, croppedJpegBytes, fallbackText)` |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchOverlay.kt` | edit | replace action buttons with `Search Web (Google Lens)`, `Ask Ghost (Voice)`, `Copy`, `Cancel`; remove `Translate` button and inline answer clutter |
| `android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt` | edit | update `onCircleSearchAction` (`WEB_SEARCH` → `CircleSearchLensLauncher.launch`; `ASK_GHOST` → `voiceController.attachCircleContextAndListen`) |
| `android-app/app/src/test/java/com/ghostassist/app/InputIntentAndCircleSearchUnitTest.kt` | edit | add `circleLensLauncher_buildsEncodedFallbackSearchUrl` |

**Edit instructions**

1. Create `CircleSearchLensLauncher.kt`:
   - `const val CROP_FILE_NAME = "circle_search_crop.jpg"`.
   - `fun buildGoogleWebSearchUrl(text: String): String = "https://www.google.com/search?q=${URLEncoder.encode(text.ifBlank { "search" }, "UTF-8")}"` (pure JVM-testable helper!).
   - `fun launch(context: Context, croppedJpegBytes: ByteArray?, fallbackText: String)`:
     - If `croppedJpegBytes != null && croppedJpegBytes.isNotEmpty()`, write atomically to `File(context.cacheDir, CROP_FILE_NAME)`, obtain `FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cropFile)`, construct `Intent(Intent.ACTION_SEND)` with `type = "image/jpeg"`, `putExtra(Intent.EXTRA_STREAM, uri)`, `addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)`.
     - Probe target packages in priority order: `com.google.ar.lens` then `com.google.android.googlequicksearchbox`; if `resolveActivity` matches, launch directly. Otherwise launch `Intent.createChooser(shareIntent, ...)` with `FLAG_ACTIVITY_NEW_TASK`.
     - If `croppedJpegBytes` is null/empty or sharing throws, fall back to `Intent(Intent.ACTION_VIEW, Uri.parse(buildGoogleWebSearchUrl(fallbackText))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)` and log via `AppLogger`.
2. In `CircleSearchOverlay.kt`, update the post-lasso `FlowRow` to show exactly 4 buttons (confirmed A4):
   - Primary `Button`: `R.string.circle_action_ask_voice` → `onAction(CircleSearchAction.ASK_GHOST, activeSelection)`
   - `SheetOutlineButton`: `R.string.circle_action_lens` → `onAction(CircleSearchAction.WEB_SEARCH, activeSelection)`
   - `SheetOutlineButton`: `R.string.circle_action_copy` → `onAction(CircleSearchAction.COPY, activeSelection)`
   - `SheetOutlineButton`: `R.string.circle_action_cancel` → `onDismiss()`
   Remove the `Translate` button and unused inline `answerText` / `errorText` / `isBusy` text rendering clutter (keep composable parameters backward-compatible or simplify call site in `GhostSecondaryWindows.kt`).
3. In `GhostAccessibilityService.kt`, update `onCircleSearchAction`:
   - `CircleSearchAction.WEB_SEARCH`: dismiss Circle-to-Search overlay, call `CircleSearchLensLauncher.launch(this, selection.croppedJpegBytes, selection.extractedText)`.
   - `CircleSearchAction.ASK_GHOST`: copy `selection.croppedJpegBytes` and `selection.extractedText` into `PendingCircleContext` (before recycling bitmap in `dismissCircleSearch()`!), dismiss Circle-to-Search overlay, call `voiceController.startVoiceListening(PendingCircleContext(selection.extractedText, selection.croppedJpegBytes))`.
   - `CircleSearchAction.COPY` / `CANCEL` remain as-is.
4. In `InputIntentAndCircleSearchUnitTest.kt`, add `circleLensLauncher_buildsEncodedFallbackSearchUrl` verifying URL encoding for spaces, Arabic text, and blank fallback.

**Do not touch**

- `CircleSearchGeometry.kt`, `InputIntentResolver.kt`, `GhostOverlayMenuCard.kt`.

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Pass when: exit code 0; `InputIntentAndCircleSearchUnitTest` passes and debug APK builds cleanly.

**Line cap and boundaries**

- `CircleSearchLensLauncher.kt`: ~85 lines. `CircleSearchOverlay.kt`: ~290 lines. `GhostAccessibilityService.kt`: ~460 lines.
- Layer: `companion/overlay/` only.

**Context Sync and rollback**

- Sync: deferred to Slice 10 (`android-app/CONTEXT.md`).
- Rollback: `git checkout -- android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchOverlay.kt android-app/app/src/main/java/com/ghostassist/app/companion/overlay/GhostAccessibilityService.kt android-app/app/src/test/java/com/ghostassist/app/InputIntentAndCircleSearchUnitTest.kt && rm -f android-app/app/src/main/java/com/ghostassist/app/companion/overlay/CircleSearchLensLauncher.kt`.

---

## Slice 10 — Integration verification, Context Sync & documentation update

**Files and symbols**

| Path | Action | Symbols / sections touched |
|---|---|---|
| `android-app/CONTEXT.md` | edit | update `## Layers (inner → outer)` table removing `InAppGhostLayer`/`GhostSpeechBubble` and listing new files/packages (`GhostBrainTypes`, `GhostVectorProps`, `GhostSoundEffects`, `GhostTuckNotificationHelper`, `GhostUntuckReceiver`, `GhostCallMonitor`, `GhostSecondaryWindows`, `GhostOverlayVoiceController`, `CircleSearchLensLauncher`, `PhononEngineManager`, `GhostTtsManager`, `GhostSpeechRecognizer`, `VoiceActionExecutor`, `ui/onboarding/`, `ui/voice/`) |
| `icm/docs/CONTEXT.md` (and any doc matched by `grep -rn "InAppGhostLayer" icm/docs/`) | edit | align references with removed in-app Ghost and updated overlay menu |

**Edit instructions**

1. Run `grep -rn "InAppGhostLayer\|GhostSpeechBubble\|Ask Ghost\|Run ICM Factory" icm/docs/ android-app/CONTEXT.md` to locate any stale references.
2. Update `android-app/CONTEXT.md` layer table accurately reflecting every new/removed package and file from Slices 1–9.
3. Update any stale sentence found in `icm/docs/` so docs match the shipped behavior.
4. Run all verification checks verbatim from `icm/_rules/11-stack-adapters.md`.

**Do not touch**

- `android-app/app/build.gradle.kts`, `.github/workflows/release.yml`, `CHANGELOG.md`, `ChangelogScreen.kt` (version bump stays in Final Gated Step).
- `android-app/app/keystore/release.keystore`, `android-app/repo/`, `android-app/app/src/main/assets/kws/`.

**Verification**

```bash
cd android-app && ./gradlew :app:testDebugUnitTest
cd android-app && ./gradlew :app:assembleDebug
cd android-app && ./gradlew :app:assembleRelease
python3 -I icm/_tools/links.py
python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets
python3 -I icm/_tools/check_icm.py
```

Pass when: every command exits 0 (`check_caps.py` reports zero files > 500 lines; `links.py` and `check_icm.py` report 0 errors; debug & release APKs built cleanly).

**Line cap and boundaries**

- Doc-only slice; zero source edits.

**Context Sync and rollback**

- Sync: `android-app/CONTEXT.md` and affected `icm/docs/` files.
- Archive (at `04-verify`): move this run to `icm/_archive/runs/YYYY-MM-DD-ghost-companion-voice-phonon-overhaul/`.
- Rollback: `git checkout -- android-app/CONTEXT.md icm/docs/`.

---

## Final gated step (irreversible — fresh explicit approval required)

- [ ] Version bump (`1.0.0` → `1.1.0`, `versionCode = 1` → `2` synchronously in `android-app/app/build.gradle.kts`, `.github/workflows/release.yml`, `CHANGELOG.md`, `ChangelogScreen.kt`), git commit, and `git push origin main`.

## Risks

- **Android 14 overlay/notification permissions**: If a user denies `POST_NOTIFICATIONS`, the tucked notification cannot appear — mitigated by logging the failure and exposing an Untuck button in `GhostPlaygroundScreen`.
- **Android 11+ package visibility**: Missing `<queries>` entries hide Phonon Voices, Google Lens, or Chrome — mitigated in Slice 6 `AndroidManifest.xml`.
- **Phonon release availability / checksum**: External GitHub release URL (`free-novel-reader-tts-android`) must remain reachable for in-app downloads; SHA-256 verification blocks corrupted downloads.
- **Line cap pressure on `GhostCompanionBrain.kt` & `GhostAccessibilityService.kt`**: Mitigated by extracting `GhostBrainTypes.kt`, `GhostVectorProps.kt`, `GhostSecondaryWindows.kt`, `GhostCallMonitor.kt`, `GhostOverlayVoiceController.kt`, and `CircleSearchLensLauncher.kt`.
