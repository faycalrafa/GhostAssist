# Internationalization and accessibility

Canonical source for localized copy, direction, and inclusive interaction.

## 1. Localized copy

- Every user-facing string comes from Android string resources (`res/values/strings.xml`,
  `res/values-fr/strings.xml`, `res/values-ar/strings.xml`): labels, buttons, placeholders,
  errors, toasts, statuses, empty states, Ghost speech lines, and `contentDescription` text.
- Never hardcode display copy in a Composable, ViewModel, Service, or overlay.
- Keep 100% key parity across English (`en`), French (`fr`), and Arabic (`ar`); a missing key is
  a bug caught by `StringsParityUnitTest`.
- Format numbers, dates, and plurals through locale-aware Android formatters.

## 2. Direction and layout

- Support automatic LTR/RTL mirroring via `android:supportsRtl="true"` and `LocalLayoutDirection`.
- Use logical Compose alignment and padding (`Start`/`End`) instead of physical `Left`/`Right`.
- Flip direction-sensitive icons, chevrons, drawers, and the Ghost's Keyboard Mode peek edge
  (center-right in LTR, center-left in RTL).
- Arabic uses Noto Kufi Arabic (`noto_kufi_arabic_regular.ttf`, `noto_kufi_arabic_bold.ttf`) with
  line-height multiplier `1.55` and zero letter-spacing.
- Commands (`:fix`, `:fr`), stage paths, versions, and logs render LTR monospace (`TextDirection.Ltr`).
- Ghost reading gaze sweeps left-to-right in LTR and right-to-left in RTL.

## 3. Accessibility

- Every icon-only control has a localized `contentDescription`.
- Touch targets are at least `44dp–48dp`; action rows wrap via `FlowRow(Arrangement.spacedBy(8.dp))`
  so buttons never squish on narrow `~360dp` viewports.
- Never convey status by color alone; pair dots/chips with text or icon.
- Honor reduced-motion settings in the Ghost Companion animation loop.
- Maintain legible contrast in both Dark (Obsidian) and Light themes.

## 4. Verification

Run `StringsParityUnitTest` via `./gradlew :app:testDebugUnitTest` and verify both Dark/Light and
LTR/RTL layouts.
