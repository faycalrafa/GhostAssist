# Stack adapters — GhostAssist

Canonical source for every project-specific fact. When any other doc conflicts with this file, this file wins.

## Scope

- **Lives only here:** exact language/runtime/framework versions, stack CLI commands (test, build, release), signing keystore details, version sources, and repo paths.
- **May appear elsewhere:** names of stack layers, libraries, frameworks, folders, and architectural patterns.
- **Workspace tools:** `python3 -I icm/_tools/links.py`, `python3 -I icm/_tools/check_caps.py`, and `python3 -I icm/_tools/check_icm.py`.

## Identity

| Item | Value |
|---|---|
| Project | GhostAssist |
| Purpose | System-wide living Ghost Companion and on-device ICM Factory engine for Android |
| Artifact that leaves the workspace | Signed Android APK (`GhostAssist-vX.Y.Z.apk` / `update-latest.apk`) |
| Owner | Faycal Rafa |
| Repository | `https://github.com/faycalrafa/GhostAssist` (renamed from `TextMorph` at v1.0.0 release) |

## Source roots and layers

| Item | Value |
|---|---|
| Source roots | `android-app/` (module `:app`, package `com.ghostassist.app`) |
| Languages / runtimes | AGP `9.0.1`, Kotlin `2.3.20`, JDK `17`, `compileSdk 36`, `targetSdk 36`, `minSdk 26`, ABI `arm64-v8a` |
| Key dependencies | Compose BOM `2026.03.01`, Coroutines `1.10.2`, Kotlinx Serialization `1.8.0`, DataStore `1.1.2`, WorkManager `2.10.0`, Markwon `4.6.2`, Coil `2.7.0`, OkHttp `4.12.0`, Jsoup `1.18.3`, Ktor `3.1.1`, LiteRT-LM `0.18.1`, llama.cpp Kotlin `0.4.0`, Sherpa-ONNX `1.10.40` (local Maven `android-app/repo/`), JUnit `4.13.2` |
| Package manager and lockfile | Gradle Wrapper (`android-app/gradlew`) + version catalog (`android-app/gradle/libs.versions.toml`) |
| Layers (inner → outer) | `domain` (pure Kotlin, zero Android imports) → `data` / `llm` / `icm` → `companion` / `voice` / `server` → `ui.*` (ViewModel + Compose); `theme` and `util` serve all layers |
| Forbidden dependencies | `domain` must not import `android.*`; `icm/runtime` must never pass prior conversation history across slices; `llm` models never load from external Downloads/SAF directly (copy to `filesDir/models/`); overlay windows must use `FLAG_NOT_FOCUSABLE` |

## Commands

| Check | Exact command |
|---|---|
| Test | `cd android-app && ./gradlew :app:testDebugUnitTest` |
| Build (debug) | `cd android-app && ./gradlew :app:assembleDebug` |
| Build (release) | `cd android-app && ./gradlew :app:assembleRelease` |
| Link / doc check | `python3 -I icm/_tools/links.py` |
| Size caps | `python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets` |
| ICM integrity check | `python3 -I icm/_tools/check_icm.py` (add `--require-clean-specs` when no run is active) |

## Limits

| Item | Value |
|---|---|
| File extensions covered by size cap | `.kt, .java, .xml, .yml, .yaml, .json, .sh, .py` |
| Max source lines | `500` |
| Extra folders `check_caps.py` skips | `android-app/repo`, `android-app/app/src/main/assets` (local Maven + Sherpa-ONNX models) |
| Generated files (never hand-edit) | `android-app/app/build/`, `android-app/.gradle/`, `build-artifacts/` |

## Security and signing

| Item | Value |
|---|---|
| Permanent release keystore | `android-app/app/keystore/release.keystore` (alias `novelarrow`) |
| Build signing invariant | BOTH `debug` and `release` buildTypes MUST use `signingConfigs.getByName("release")` |
| Local inference & server | Cleartext HTTP allowed for LAN/localhost (`network_security_config.xml`); Ktor binds `127.0.0.1:8080` |
| Irreversible actions | Version bump, repo rename, `git push origin main`, destructive migration, release publish |

## Experience

| Item | Value |
|---|---|
| Supported locales | English (`en`), French (`fr`), Arabic (`ar` RTL, Noto Kufi Arabic) |
| Interface texts | `res/values/`, `res/values-fr/`, `res/values-ar/`; 100% key parity enforced by `StringsParityUnitTest` |
| Themes | `DARK` (default — Linear/Obsidian `#111113`), `LIGHT` (`#FAFAFA`), zero shadows, `1dp` hairlines |
| Companion overlay | System-wide `TYPE_ACCESSIBILITY_OVERLAY`, `FLAG_NOT_FOCUSABLE`, free roaming + keyboard center-right peek |

## Delivery

| Item | Value |
|---|---|
| Default branch | `main` (direct-to-main push policy after green checks when requested) |
| CI/CD release workflow | `.github/workflows/release.yml` |
| Version sources (update synchronously) | 1. `android-app/app/build.gradle.kts` (`versionCode = 1`, fallback `"1.0.0"`) · 2. `.github/workflows/release.yml` (`VERSION="1.0.0"`) · 3. `CHANGELOG.md` (`## [1.0.0] - 2026-12-25`) · 4. `android-app/app/src/main/java/com/ghostassist/app/ui/settings/ChangelogScreen.kt` |
