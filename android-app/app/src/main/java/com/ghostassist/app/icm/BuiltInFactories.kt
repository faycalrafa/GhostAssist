package com.ghostassist.app.icm

import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.IcmTemplate
import com.ghostassist.app.domain.StageExecutionMode

/**
 * Ships 5 rich starter ICM factories covering software engineering, research,
 * writing/editing, screen automation, and study workflows.
 */
object BuiltInFactories {

    val all: List<IcmFactory> by lazy {
        listOf(
            softwareFeature(),
            deepResearch(),
            writingEditing(),
            screenAutomation(),
            studySummary()
        )
    }

    fun softwareFeature(): IcmFactory = IcmFactory(
        slug = "software-feature",
        name = "Software Feature Factory",
        description = "Spec -> Plan -> Slice-by-slice Implement -> Verify pipeline for scoped code changes.",
        triggerCommand = ":icm:feature",
        builtIn = true,
        stages = listOf(
            IcmStage(
                id = "spec",
                order = 1,
                title = "Specify Requirements",
                instructions = "Produce a crisp specification with Problem, Goals, Non-Goals, Constraints, Acceptance Criteria, and Edge Cases. Never modify source files.",
                declaredInputs = listOf("request.md", "_rules/00-software-feature.md", "_templates/spec.md"),
                outputFileName = "spec.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "##\\s+(Goal|Goals|Acceptance)",
                maxContextTokens = 6000,
                forceNoThinking = true
            ),
            IcmStage(
                id = "plan",
                order = 2,
                title = "Build Slice Plan",
                instructions = "Break the approved spec into independent ordered slices using `- [ ] Slice N — <title>` checklist items and `## Slice N` blocks naming exact files and verification commands.",
                declaredInputs = listOf("specs/01-spec/output/spec.md", "_rules/00-software-feature.md", "_templates/master-plan.md"),
                outputFileName = "master-plan.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "- \\[ \\] Slice \\d+",
                maxContextTokens = 8000,
                forceNoThinking = true
            ),
            IcmStage(
                id = "implement",
                order = 3,
                title = "Implement Slice",
                instructions = "Execute ONLY the single assigned slice in a fresh zero-history session. Touch only declared files, run verification, and emit a 3-5 line pass/fail verdict.",
                declaredInputs = listOf("specs/02-plan/output/master-plan.md", "_rules/00-software-feature.md"),
                outputFileName = "changes.md",
                executionMode = StageExecutionMode.SLICE_FANOUT,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "^(pass|fail:)",
                maxContextTokens = 8000,
                forceNoThinking = true
            ),
            IcmStage(
                id = "verify",
                order = 4,
                title = "Verify & Audit",
                instructions = "Confirm all slices are ticked, acceptance criteria are met, no regressions were introduced, and record the final `pass` or `fail: <reason>` verdict.",
                declaredInputs = listOf("specs/01-spec/output/spec.md", "specs/02-plan/output/master-plan.md", "specs/03-implement/output/changes.md"),
                outputFileName = "verify.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.MODEL_JUDGE,
                maxContextTokens = 8000,
                forceNoThinking = true
            )
        ),
        rules = listOf(
            IcmRule(
                id = "invariants",
                title = "Software Engineering Invariants",
                order = 0,
                content = "- No source edit before approved spec and slice plan.\n- Keep files small, cohesive, and well-tested.\n- Zero silent catches; surface errors with actionable logs."
            ),
            IcmRule(
                id = "isolation",
                title = "Fresh Slice Isolation",
                order = 1,
                content = "- Each slice receives only its own spec block and declared inputs.\n- Never leak transcripts from sibling slices."
            )
        ),
        templates = listOf(
            IcmTemplate(
                id = "spec-template",
                name = "Spec Template",
                relativePath = "spec.md",
                content = "# Spec\n\n## Goals\n- \n\n## Non-Goals\n- \n\n## Acceptance Criteria\n- \n"
            ),
            IcmTemplate(
                id = "plan-template",
                name = "Master Plan Template",
                relativePath = "master-plan.md",
                content = "# Master plan\n\n## Slice checklist\n- [ ] Slice 1 — \n\n## Slice 1 — \n**Files**\n- \n**Instructions**\n- \n**Verification**\n- \n"
            )
        )
    )

    fun deepResearch(): IcmFactory = IcmFactory(
        slug = "deep-research",
        name = "Deep Research Factory",
        description = "Scope -> Questions -> Parallel/slice Synthesis -> Evidence Audit for structured research reports.",
        triggerCommand = ":icm:research",
        builtIn = true,
        stages = listOf(
            IcmStage(
                id = "scope",
                order = 1,
                title = "Define Research Scope",
                instructions = "Clarify the central research question, target audience, boundaries, source criteria, and key hypotheses.",
                declaredInputs = listOf("request.md", "_rules/00-deep-research.md", "_templates/scope.md"),
                outputFileName = "scope.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "##\\s+(Scope|Questions|Criteria)",
                maxContextTokens = 6000
            ),
            IcmStage(
                id = "questions",
                order = 2,
                title = "Decompose Sub-Questions",
                instructions = "Split the research scope into independent sub-questions formatted as `- [ ] Slice N — <question>` checklist items with `## Slice N` investigation prompts.",
                declaredInputs = listOf("specs/01-scope/output/scope.md", "_rules/00-deep-research.md"),
                outputFileName = "master-plan.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "- \\[ \\] Slice \\d+",
                maxContextTokens = 6000
            ),
            IcmStage(
                id = "synthesize",
                order = 3,
                title = "Synthesize Sub-Question",
                instructions = "Investigate ONLY the assigned sub-question slice. Separate facts, assumptions, counter-evidence, and confidence levels.",
                declaredInputs = listOf("specs/02-questions/output/master-plan.md", "_rules/00-deep-research.md"),
                outputFileName = "synthesis.md",
                executionMode = StageExecutionMode.SLICE_FANOUT,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = ".{40,}",
                maxContextTokens = 8000
            ),
            IcmStage(
                id = "audit",
                order = 4,
                title = "Evidence & Bias Audit",
                instructions = "Cross-check all synthesized findings for contradictions, unsupported leaps, and missing perspectives. Output an executive summary with confidence ratings.",
                declaredInputs = listOf("specs/01-scope/output/scope.md", "specs/03-synthesize/output/synthesis.md"),
                outputFileName = "audit.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.MODEL_JUDGE,
                maxContextTokens = 8000
            )
        ),
        rules = listOf(
            IcmRule(
                id = "epistemic-rigor",
                title = "Epistemic Rigor",
                order = 0,
                content = "- Distinguish verified facts from inference and speculation.\n- Explicitly list open unknowns and counter-arguments.\n- Never fabricate citations, URLs, or benchmark figures."
            ),
            IcmRule(
                id = "structure",
                title = "Concise Synthesis Format",
                order = 1,
                content = "- Lead with key takeaways, then structured evidence bullets.\n- Rate confidence: High / Medium / Low."
            )
        ),
        templates = listOf(
            IcmTemplate(
                id = "scope-template",
                name = "Research Scope Template",
                relativePath = "scope.md",
                content = "# Research Scope\n\n## Core Question\n\n## Boundaries\n- In scope:\n- Out of scope:\n\n## Evaluation Criteria\n- \n"
            ),
            IcmTemplate(
                id = "finding-template",
                name = "Finding Card",
                relativePath = "finding.md",
                content = "## Claim\n\n## Evidence\n- \n\n## Counter-Evidence / Caveats\n- \n\n## Confidence\nMedium\n"
            )
        )
    )

    fun writingEditing(): IcmFactory = IcmFactory(
        slug = "writing-editing",
        name = "Writing & Editing Factory",
        description = "Brief -> Outline -> Section Drafts -> Editorial Polish for articles, docs, and posts.",
        triggerCommand = ":icm:write",
        builtIn = true,
        stages = listOf(
            IcmStage(
                id = "brief",
                order = 1,
                title = "Editorial Brief",
                instructions = "Capture audience, tone, core thesis, length target, style constraints, and call to action.",
                declaredInputs = listOf("request.md", "_rules/00-writing-editing.md", "_templates/brief.md"),
                outputFileName = "brief.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "##\\s+(Audience|Thesis|Tone)",
                maxContextTokens = 5000
            ),
            IcmStage(
                id = "outline",
                order = 2,
                title = "Section Outline",
                instructions = "Plan the document as ordered sections formatted as `- [ ] Slice N — <section>` checklist items and `## Slice N` bullet outlines.",
                declaredInputs = listOf("specs/01-brief/output/brief.md", "_rules/00-writing-editing.md"),
                outputFileName = "master-plan.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "- \\[ \\] Slice \\d+",
                maxContextTokens = 6000
            ),
            IcmStage(
                id = "draft",
                order = 3,
                title = "Draft Section",
                instructions = "Write ONLY the assigned section slice in clear, active prose matching the brief's voice and length target.",
                declaredInputs = listOf("specs/01-brief/output/brief.md", "specs/02-outline/output/master-plan.md"),
                outputFileName = "draft.md",
                executionMode = StageExecutionMode.SLICE_FANOUT,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = ".{30,}",
                maxContextTokens = 7000
            ),
            IcmStage(
                id = "polish",
                order = 4,
                title = "Line Edit & Polish",
                instructions = "Tighten phrasing, remove repetition, align transitions across sections, and verify grammar, rhythm, and factual consistency.",
                declaredInputs = listOf("specs/01-brief/output/brief.md", "specs/03-draft/output/draft.md"),
                outputFileName = "final.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.HUMAN_CHECK,
                maxContextTokens = 8000
            )
        ),
        rules = listOf(
            IcmRule(
                id = "voice",
                title = "Clarity & Voice Rules",
                order = 0,
                content = "- Prefer concrete nouns and active verbs over filler.\n- Keep paragraphs focused on one clear idea.\n- Preserve the author's original meaning and language."
            ),
            IcmRule(
                id = "anti-fluff",
                title = "Zero Filler",
                order = 1,
                content = "- Avoid cliché intros, hedging stacks, and redundant summaries.\n- Cut any sentence that adds no information or rhythm."
            )
        ),
        templates = listOf(
            IcmTemplate(
                id = "brief-template",
                name = "Editorial Brief Template",
                relativePath = "brief.md",
                content = "# Editorial Brief\n\n## Audience\n\n## Thesis\n\n## Tone & Style\n\n## Target Length\n\n"
            ),
            IcmTemplate(
                id = "style-checklist",
                name = "Polish Checklist",
                relativePath = "polish-checklist.md",
                content = "- [ ] Hook earns attention immediately\n- [ ] Transitions flow cleanly\n- [ ] Active voice used throughout\n- [ ] Grammar & punctuation verified\n"
            )
        )
    )

    fun screenAutomation(): IcmFactory = IcmFactory(
        slug = "screen-automation",
        name = "Screen Automation Factory",
        description = "Goal -> Step Plan -> Step Execute -> Final Check for safe, auditable UI workflows.",
        triggerCommand = ":icm:automate",
        builtIn = true,
        stages = listOf(
            IcmStage(
                id = "goal",
                order = 1,
                title = "Capture Automation Goal",
                instructions = "Define the target app, desired end state, preconditions, sensitive actions requiring confirmation, and explicit stop conditions.",
                declaredInputs = listOf("request.md", "_rules/00-screen-automation.md", "_templates/goal.md"),
                outputFileName = "goal.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "##\\s+(Goal|Preconditions|Safety)",
                maxContextTokens = 5000
            ),
            IcmStage(
                id = "steps",
                order = 2,
                title = "Plan UI Steps",
                instructions = "Decompose the goal into atomic observable UI actions formatted as `- [ ] Slice N — <action>` items with expected screen state after each step.",
                declaredInputs = listOf("specs/01-goal/output/goal.md", "_rules/00-screen-automation.md"),
                outputFileName = "master-plan.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "- \\[ \\] Slice \\d+",
                maxContextTokens = 6000
            ),
            IcmStage(
                id = "execute",
                order = 3,
                title = "Execute UI Step",
                instructions = "Execute ONLY the single assigned UI step, verify the expected screen state, and abort immediately if an unexpected dialog or auth gate appears.",
                declaredInputs = listOf("specs/02-steps/output/master-plan.md", "_rules/00-screen-automation.md"),
                outputFileName = "step-log.md",
                executionMode = StageExecutionMode.SLICE_FANOUT,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "^(pass|fail:)",
                maxContextTokens = 6000
            ),
            IcmStage(
                id = "check",
                order = 4,
                title = "Confirm End State",
                instructions = "Verify that the final screen matches the stated goal and summarize completed actions plus any manual follow-up required.",
                declaredInputs = listOf("specs/01-goal/output/goal.md", "specs/03-execute/output/step-log.md"),
                outputFileName = "check-report.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.HUMAN_CHECK,
                maxContextTokens = 6000
            )
        ),
        rules = listOf(
            IcmRule(
                id = "safety",
                title = "Safety & Consent Boundaries",
                order = 0,
                content = "- Stop and request human approval before destructive, payment, or message-send actions.\n- Never bypass authentication, permissions, or anti-bot checks."
            ),
            IcmRule(
                id = "determinism",
                title = "Verify Every Transition",
                order = 1,
                content = "- Assert expected screen label or node state after each step.\n- Fail fast on unexpected screens instead of guessing coordinates."
            )
        ),
        templates = listOf(
            IcmTemplate(
                id = "goal-template",
                name = "Automation Goal Template",
                relativePath = "goal.md",
                content = "# Automation Goal\n\n## Goal\n\n## Preconditions\n- \n\n## Safety Gates\n- \n"
            ),
            IcmTemplate(
                id = "step-template",
                name = "Step Log Template",
                relativePath = "step-log.md",
                content = "## Step Result\n- Action:\n- Expected state:\n- Observed state:\n- Verdict:\n"
            )
        )
    )

    fun studySummary(): IcmFactory = IcmFactory(
        slug = "study-summary",
        name = "Study & Summary Factory",
        description = "Extract -> Study Plan -> Topic Notes -> Recall Quiz for active learning from any material.",
        triggerCommand = ":icm:study",
        builtIn = true,
        stages = listOf(
            IcmStage(
                id = "extract",
                order = 1,
                title = "Extract Key Concepts",
                instructions = "Distill the core concepts, definitions, formulas, and relationships from the source material without inventing details.",
                declaredInputs = listOf("request.md", "_rules/00-study-summary.md", "_templates/concepts.md"),
                outputFileName = "concepts.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "##\\s+(Concepts|Definitions|Key Ideas)",
                maxContextTokens = 7000
            ),
            IcmStage(
                id = "plan",
                order = 2,
                title = "Build Study Plan",
                instructions = "Order concepts from foundational to advanced as `- [ ] Slice N — <topic>` checklist items with `## Slice N` learning objectives.",
                declaredInputs = listOf("specs/01-extract/output/concepts.md", "_rules/00-study-summary.md"),
                outputFileName = "master-plan.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "- \\[ \\] Slice \\d+",
                maxContextTokens = 6000
            ),
            IcmStage(
                id = "notes",
                order = 3,
                title = "Write Topic Notes",
                instructions = "Create crisp study notes for ONLY the assigned topic slice: intuition, concise definition, worked example, and common pitfall.",
                declaredInputs = listOf("specs/01-extract/output/concepts.md", "specs/02-plan/output/master-plan.md"),
                outputFileName = "notes.md",
                executionMode = StageExecutionMode.SLICE_FANOUT,
                gatePolicy = GatePolicy.AUTO_PROCEED,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = ".{30,}",
                maxContextTokens = 7000
            ),
            IcmStage(
                id = "quiz",
                order = 4,
                title = "Generate Active-Recall Quiz",
                instructions = "Produce varied recall questions (short answer, apply, contrast) with concise answer keys grounded strictly in the topic notes.",
                declaredInputs = listOf("specs/03-notes/output/notes.md", "_templates/quiz.md"),
                outputFileName = "quiz.md",
                executionMode = StageExecutionMode.SINGLE_PASS,
                gatePolicy = GatePolicy.HUMAN_APPROVAL,
                checkMode = CheckMode.SCHEMA_REGEX,
                checkPattern = "##\\s+(Questions|Answers|Quiz)",
                maxContextTokens = 7000
            )
        ),
        rules = listOf(
            IcmRule(
                id = "accuracy",
                title = "Source Fidelity",
                order = 0,
                content = "- Ground definitions and quiz answers directly in the provided material.\n- Flag ambiguities rather than guessing."
            ),
            IcmRule(
                id = "active-recall",
                title = "Active Recall Design",
                order = 1,
                content = "- Favor why/how application questions over rote yes/no prompts.\n- Keep notes scannable with short bullets and concrete examples."
            )
        ),
        templates = listOf(
            IcmTemplate(
                id = "concepts-template",
                name = "Concept Map Template",
                relativePath = "concepts.md",
                content = "# Concepts\n\n## Key Ideas\n- \n\n## Definitions\n- \n\n## Relationships\n- \n"
            ),
            IcmTemplate(
                id = "quiz-template",
                name = "Quiz Template",
                relativePath = "quiz.md",
                content = "# Active-Recall Quiz\n\n## Questions\n1. \n\n## Answers\n1. \n"
            )
        )
    )
}
