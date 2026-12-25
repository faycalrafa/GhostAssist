# Run archive index

One row per finished pipeline run, appended by `icm/specs/04-verify` (`icm/_rules/03-docs-and-context-sync.md` §3).
Read this file only for bug-fix or regression triage (`icm/_rules/00-invariants.md`, Archive access); then open only the matching run's `03-implement/changes.md` and `04-verify/verify.md`.

| Date | Run Slug | Summary | Modules / Key Files Touched | Path |
|---|---|---|---|---|
| 2026-12-25 | ghostassist-redesign | Clean-slate GhostAssist v1.0.0 redesign (Slices 1–12): Obsidian UI, EN/FR/AR parity, atomic data, fresh-session LLM hub, ICM factory engine & single-task runtime, living Ghost Companion, keyboard `:cmd` & Circle or Search, wake word & Ktor SSE server, release workflow & docs | `android-app/`, `.github/workflows/release.yml`, `README.md`, `CHANGELOG.md`, `icm/docs/` | `icm/_archive/runs/2026-12-25-ghostassist-redesign/` |
| 2026-12-25 | ghost-companion-voice-phonon-overhaul | Ghost Companion UX overhaul, Phonon Voices TTS, Voice Actions & Circle-to-Search (Slices 1–10): lifecycle re-attach fix, tuck notification, expanded overlay box, typing position memory, above-Ghost cmd badge, outside-tap popups, `TYPING`/`ON_CALL` moods + thunder SFX, onboarding, Phonon silent replies, long-press voice listening, Lens search | `android-app/`, `android-app/CONTEXT.md`, `icm/docs/features.md`, `icm/docs/history.md` | `icm/_archive/runs/2026-12-25-ghost-companion-voice-phonon-overhaul/` |
