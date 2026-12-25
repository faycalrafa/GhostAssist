package com.ghostassist.app.icm

import com.ghostassist.app.domain.ArchivedRunEntry
import com.ghostassist.app.domain.SliceSpec
import com.ghostassist.app.domain.SubagentVerdict

data class CheckVerdict(
    val passed: Boolean,
    val reason: String? = null,
    val details: String = ""
)

/**
 * Pure Kotlin parser and formatter for ICM Markdown artifacts:
 * - `master-plan.md` slice checklists and `## Slice N` blocks
 * - `check.md` first-line `pass` / `fail: <reason>` verdicts
 * - 3-5 line `SubagentVerdict` blocks
 * - `_archive/runs/INDEX.md` run index tables
 */
object IcmMarkdownCodec {

    private val CHECKLIST_REGEX = Regex(
        """^\s*-\s*\[([ xX])]\s*Slice\s+(\d+)\s*[—–\-:]+\s*(.+?)\s*$"""
    )
    private val SLICE_HEADING_REGEX = Regex(
        """^##\s+Slice\s+(\d+)(?:\s*[—–\-:]+\s*(.+?))?\s*$"""
    )
    private val VERDICT_SLICE_REGEX = Regex("""^slice\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val VERDICT_FILES_REGEX = Regex("""^files\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val VERDICT_VERIFY_REGEX = Regex("""^verify\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)

    fun parseSliceChecklist(markdown: String): List<SliceSpec> {
        val result = mutableListOf<SliceSpec>()
        for (line in markdown.lineSequence()) {
            val match = CHECKLIST_REGEX.matchEntire(line) ?: continue
            val checked = match.groupValues[1].equals("x", ignoreCase = true)
            val index = match.groupValues[2].toIntOrNull() ?: continue
            val title = match.groupValues[3].trim()
            result.add(SliceSpec(index = index, title = title, completed = checked))
        }
        return result.sortedBy { it.index }
    }

    fun formatSliceChecklist(slices: List<SliceSpec>): String =
        slices.sortedBy { it.index }.joinToString("\n") { slice ->
            val mark = if (slice.completed) "x" else " "
            "- [$mark] Slice ${slice.index} — ${slice.title.trim()}"
        }

    fun toggleSliceCheck(markdown: String, sliceIndex: Int, completed: Boolean): String {
        val mark = if (completed) "x" else " "
        return markdown.lines().joinToString("\n") { line ->
            val match = CHECKLIST_REGEX.matchEntire(line)
            if (match != null && match.groupValues[2].toIntOrNull() == sliceIndex) {
                "- [$mark] Slice $sliceIndex — ${match.groupValues[3].trim()}"
            } else {
                line
            }
        }
    }

    fun tickSlice(markdown: String, sliceIndex: Int): String =
        toggleSliceCheck(markdown, sliceIndex, completed = true)

    fun firstUncheckedSlice(markdown: String): SliceSpec? =
        parseSliceSpecs(markdown).firstOrNull { !it.completed }

    fun parseSliceSpecs(markdown: String): List<SliceSpec> {
        val checklistByIndex = parseSliceChecklist(markdown).associateBy { it.index }
        val sections = parseSliceSections(markdown)
        val allIndices = (checklistByIndex.keys + sections.keys).toSortedSet()

        return allIndices.map { index ->
            val checkItem = checklistByIndex[index]
            val section = sections[index]
            SliceSpec(
                index = index,
                title = section?.title?.takeIf { it.isNotBlank() }
                    ?: checkItem?.title
                    ?: "Slice $index",
                instructions = section?.instructions.orEmpty(),
                files = section?.files.orEmpty(),
                verification = section?.verification.orEmpty(),
                completed = checkItem?.completed ?: false
            )
        }
    }

    fun formatMasterPlan(
        title: String,
        goal: String,
        slices: List<SliceSpec>,
        status: String = "draft"
    ): String = buildString {
        appendLine("# Master plan — ${title.trim()}")
        appendLine()
        appendLine("- Status: $status")
        appendLine()
        appendLine("## Goal")
        appendLine()
        appendLine(goal.trim())
        appendLine()
        appendLine("## Slice checklist")
        appendLine()
        appendLine(formatSliceChecklist(slices))
        slices.sortedBy { it.index }.forEach { slice ->
            appendLine()
            appendLine("## Slice ${slice.index} — ${slice.title.trim()}")
            appendLine()
            if (slice.files.isNotEmpty()) {
                appendLine("**Files**")
                slice.files.forEach { appendLine("- `$it`") }
                appendLine()
            }
            appendLine("**Instructions**")
            appendLine(slice.instructions.trim().ifBlank { "Complete this slice cleanly." })
            if (slice.verification.isNotBlank()) {
                appendLine()
                appendLine("**Verification**")
                appendLine(slice.verification.trim())
            }
        }
    }

    fun parseCheckMarkdown(markdown: String): CheckVerdict {
        val lines = markdown.replace("\r\n", "\n").lines()
        val firstLine = lines.firstOrNull()?.trim().orEmpty()
        val details = lines.drop(1).joinToString("\n").trim()
        return when {
            firstLine == "pass" -> CheckVerdict(passed = true, reason = null, details = details)
            firstLine.startsWith("fail:") -> {
                val reason = firstLine.removePrefix("fail:").trim().ifBlank { "unspecified failure" }
                CheckVerdict(passed = false, reason = reason, details = details)
            }
            firstLine == "fail" -> CheckVerdict(
                passed = false,
                reason = "unspecified failure",
                details = details
            )
            else -> CheckVerdict(
                passed = false,
                reason = "Invalid check header: '${firstLine.take(80)}'",
                details = details
            )
        }
    }

    fun formatCheckMarkdown(
        passed: Boolean,
        reason: String? = null,
        details: List<String> = emptyList()
    ): String = buildString {
        if (passed) {
            appendLine("pass")
        } else {
            appendLine("fail: ${reason?.trim().takeUnless { it.isNullOrBlank() } ?: "check failed"}")
        }
        details.filter { it.isNotBlank() }.forEach { appendLine(it.trim()) }
    }.trimEnd()

    fun formatSubagentVerdict(verdict: SubagentVerdict): String = buildString {
        if (verdict.passed) {
            appendLine("pass")
        } else {
            val reason = verdict.reason?.trim().takeUnless { it.isNullOrBlank() } ?: "failed"
            appendLine("fail: $reason")
        }
        appendLine("slice: ${verdict.sliceLabel.trim().ifBlank { "unnamed" }}")
        val filesLine = verdict.filesChanged.filter { it.isNotBlank() }.joinToString(", ")
            .ifBlank { "none" }
        appendLine("files: $filesLine")
        append("verify: ${verdict.verifySummary.trim().ifBlank { "none" }}")
    }

    fun parseSubagentVerdict(raw: String): SubagentVerdict {
        val cleaned = stripCodeFence(raw)
            .replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (cleaned.isEmpty()) {
            return SubagentVerdict(passed = false, reason = "empty verdict")
        }

        val header = cleaned.first()
        val (passed, reason) = when {
            header.equals("pass", ignoreCase = true) -> true to null
            header.startsWith("fail:", ignoreCase = true) -> {
                false to header.substringAfter(':').trim().ifBlank { "failed" }
            }
            header.equals("fail", ignoreCase = true) -> false to "failed"
            else -> false to "unparseable verdict header: ${header.take(80)}"
        }

        var sliceLabel = ""
        var filesChanged = emptyList<String>()
        var verifySummary = ""

        for (line in cleaned.drop(1)) {
            VERDICT_SLICE_REGEX.matchEntire(line)?.let {
                sliceLabel = it.groupValues[1].trim()
            }
            VERDICT_FILES_REGEX.matchEntire(line)?.let {
                val rawFiles = it.groupValues[1].trim()
                filesChanged = if (rawFiles.isBlank() || rawFiles.equals("none", ignoreCase = true)) {
                    emptyList()
                } else {
                    rawFiles.split(',').map { f -> f.trim().trim('`') }.filter { f -> f.isNotEmpty() }
                }
            }
            VERDICT_VERIFY_REGEX.matchEntire(line)?.let {
                verifySummary = it.groupValues[1].trim()
            }
        }

        return SubagentVerdict(
            passed = passed,
            reason = reason,
            sliceLabel = sliceLabel,
            filesChanged = filesChanged,
            verifySummary = verifySummary
        )
    }

    fun formatArchiveIndexHeader(factoryName: String): String = buildString {
        appendLine("# Archived Runs — ${factoryName.trim()}")
        appendLine()
        appendLine("| Date | Run | Factory | Summary | Path |")
        appendLine("|---|---|---|---|---|")
    }

    fun appendArchiveIndexEntry(
        existingMarkdown: String,
        entry: ArchivedRunEntry,
        factoryName: String = entry.factorySlug
    ): String {
        val base = if (existingMarkdown.isBlank()) {
            formatArchiveIndexHeader(factoryName)
        } else {
            existingMarkdown.trimEnd() + "\n"
        }
        val safeSummary = entry.summary.replace("|", "\\|").replace('\n', ' ').trim()
        val row = "| ${entry.date} | `${entry.runSlug}` | `${entry.factorySlug}` | " +
            "$safeSummary | `${entry.relativeArchiveDir}` |\n"
        return base + row
    }

    fun parseArchiveIndex(markdown: String): List<ArchivedRunEntry> {
        val entries = mutableListOf<ArchivedRunEntry>()
        for (line in markdown.lineSequence()) {
            val trimmed = line.trim()
            if (!trimmed.startsWith("|")) continue
            val cols = trimmed.trim('|').split('|').map { it.trim().trim('`') }
            if (cols.size < 5) continue
            if (cols[0].equals("Date", ignoreCase = true) || cols[0].startsWith("---")) continue
            entries.add(
                ArchivedRunEntry(
                    date = cols[0],
                    runSlug = cols[1],
                    factorySlug = cols[2],
                    summary = cols[3].replace("\\|", "|"),
                    relativeArchiveDir = cols[4]
                )
            )
        }
        return entries
    }

    private data class ParsedSection(
        val title: String,
        val instructions: String,
        val files: List<String>,
        val verification: String
    )

    private fun parseSliceSections(markdown: String): Map<Int, ParsedSection> {
        val lines = markdown.replace("\r\n", "\n").lines()
        val sections = mutableMapOf<Int, ParsedSection>()
        var currentIndex: Int? = null
        var currentTitle = ""
        val currentLines = mutableListOf<String>()

        fun flushCurrent() {
            val idx = currentIndex ?: return
            sections[idx] = extractSectionFields(currentTitle, currentLines)
            currentLines.clear()
        }

        for (line in lines) {
            val heading = SLICE_HEADING_REGEX.matchEntire(line)
            if (heading != null) {
                flushCurrent()
                currentIndex = heading.groupValues[1].toIntOrNull()
                currentTitle = heading.groupValues[2].trim()
            } else if (line.startsWith("## ") && currentIndex != null) {
                flushCurrent()
                currentIndex = null
                currentTitle = ""
            } else if (currentIndex != null) {
                currentLines.add(line)
            }
        }
        flushCurrent()
        return sections
    }

    private fun extractSectionFields(title: String, lines: List<String>): ParsedSection {
        val files = mutableListOf<String>()
        val instructionLines = mutableListOf<String>()
        val verifyLines = mutableListOf<String>()
        var mode = "instructions"

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            when {
                trimmed.startsWith("**Files", ignoreCase = true) -> mode = "files"
                trimmed.startsWith("**Verification", ignoreCase = true) -> mode = "verify"
                trimmed.startsWith("**Instructions", ignoreCase = true) ||
                    trimmed.startsWith("**Edit instructions", ignoreCase = true) -> mode = "instructions"
                trimmed.startsWith("**Do not touch", ignoreCase = true) ||
                    trimmed.startsWith("**Line cap", ignoreCase = true) ||
                    trimmed.startsWith("**Context Sync", ignoreCase = true) -> mode = "ignore"
                mode == "files" && trimmed.startsWith("-") -> {
                    val item = trimmed.removePrefix("-").trim().trim('`')
                    if (item.isNotEmpty()) files.add(item)
                }
                mode == "verify" && trimmed.isNotEmpty() && !trimmed.startsWith("```") -> {
                    verifyLines.add(trimmed)
                }
                mode == "instructions" && trimmed.isNotEmpty() -> {
                    instructionLines.add(trimmed)
                }
            }
        }

        return ParsedSection(
            title = title,
            instructions = instructionLines.joinToString("\n").trim(),
            files = files,
            verification = verifyLines.joinToString("\n").trim()
        )
    }

    private fun stripCodeFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val lines = trimmed.lines()
        val body = lines.drop(1).let { rest ->
            if (rest.lastOrNull()?.trim() == "```") rest.dropLast(1) else rest
        }
        return body.joinToString("\n").trim()
    }
}
