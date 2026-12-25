# GhostAssist

System-wide living Ghost Companion and on-device ICM Factory engine for Android — Jetpack Compose, LiteRT-LM, llama.cpp, Cloud OpenAI API, Ktor local server, and Sherpa-ONNX wake word.

## Start here

- **New request:** route by task below; a stage reads only its own `CONTEXT.md` and declared inputs.
- **`continue`:** find the active run in `icm/specs/` — the first stage whose output is missing, unapproved, or not `pass`, or the first `- [ ]` slice in `icm/specs/02-plan/output/master-plan.md` — then load ONLY that stage's `CONTEXT.md` and declared inputs, and execute it. No active run → say so and stop.
- **`auto-proceed`:** run full `01-spec → 02-plan → 03-implement (fresh subagent/slice) → 04-verify → commit/push` without approval pauses; stop only for meaningful ambiguities, rule conflicts, or failures (`icm/_rules/01-change-pipeline.md` §6).

## Where things live

| Folder | Holds |
|---|---|
| `icm/` | Central ICM context layer (`icm/CONTEXT.md`) |
| `icm/specs/` | The single active run: 01-spec → 02-plan → 03-implement → 04-verify |
| `icm/_rules/` | Canonical invariants, one concern per file; stack facts only in `icm/_rules/11-stack-adapters.md` |
| `icm/_templates/` | Per-artifact starters: spec, plan, verify, check, rule, module/stage context |
| `icm/_tools/` | `links.py`, `check_caps.py`, and `check_icm.py` |
| `.blocks/` | Reusable agent scripts (`caveman-blocks`); deliberate exception to `icm/_tools/` |
| `icm/docs/` | Detailed documentation shelf; start at `icm/docs/CONTEXT.md` |
| `icm/_archive/` | Finished runs (tracked and committed) and superseded material; never loaded by default |
| `android-app/` | Android Jetpack Compose + LiteRT-LM + ICM Engine app (`android-app/CONTEXT.md`) |

## Non-negotiables

- No source edit before an approved spec and master plan for multi-file, 3+ task, schema/API/route, or release work. Small fixes are exempt (`icm/_rules/02-auto-plan.md` §5).
- Execute a master plan one slice per fresh subagent or session, never all in one context (`icm/_rules/01-change-pipeline.md` §4).
- System-enforced single-task subagents: every ICM slice runs in a fresh zero-history session (`LlmSessionFactory`).
- Near logging via `AppLogger` with `try-catch (t: Throwable)` at every failure-prone boundary; zero silent catches.
- Strict 500-line cap on source files; preserve `release.keystore`, `android-app/repo/`, and `assets/kws/`.
- Linear/Obsidian design tokens (Dark default + Light), 100% EN/FR/AR key parity (`StringsParityUnitTest`), RTL via Noto Kufi Arabic.
- Every change ends at passing checks and Context Sync; planned runs archive to `icm/_archive/runs/` (`icm/_rules/03-docs-and-context-sync.md`, `icm/_rules/04-testing-and-verification.md`).
- No secrets, `.env`, `icm/tools/tg_config.json`, build output, or logs in git.

## Route by task

| If | Read first | Then |
|---|---|---|
| Small fix | `icm/_rules/02-auto-plan.md` §5 | edit directly, run checks |
| New feature or larger bugfix | `icm/specs/01-spec/CONTEXT.md` | follow 01 → 02 → 03 → 04 |
| Bug or regression triage | `icm/_rules/00-invariants.md` (Archive access) | `icm/_archive/runs/INDEX.md` |
| Design a change | `icm/specs/02-plan/CONTEXT.md` | master plan; stop for approval |
| Execute one slice | `icm/specs/03-implement/CONTEXT.md` | that slice's files only |
| Verify or finish | `icm/specs/04-verify/CONTEXT.md` | checks, Context Sync, archive |
| Commands, versions, signing | `icm/_rules/11-stack-adapters.md` | — |
| Add or change docs | `icm/docs/CONTEXT.md` | `icm/_rules/03-docs-and-context-sync.md` |
| Deploy / release | `icm/_rules/09-deployment.md` | separate approval |
| Any ambiguity | `icm/_rules/00-invariants.md` | then the owning `CONTEXT.md` |

Checks: `python3 -I icm/_tools/links.py`, `python3 -I icm/_tools/check_caps.py --skip android-app/repo --skip android-app/app/src/main/assets`, `python3 -I icm/_tools/check_icm.py --require-clean-specs`.

<!-- caveman-blocks:start -->
Blocks: read .blocks/INDEX.md before writing a script.
<!-- caveman-blocks:end -->
