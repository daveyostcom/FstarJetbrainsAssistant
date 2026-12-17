package com.github.daveyostcom.fstarjetbrainsassistant.ui

data class ProofHypothesis(
    val name: String,
    val type: String,
)

data class ContextualGoal(
    val index: Int,
    val total: Int,
    val hypotheses: List<ProofHypothesis>,
    val witness: String,
    val targetType: String,
)

data class ParsedProofState(
    val label: String,
    val goals: List<ContextualGoal>,
    val smtGoals: List<ContextualGoal>,
    val rawMarkdown: String,
)

/**
 * Parses the exact Markdown produced by `formatIdeProofState` in
 * `fstar-vscode-assistant/lspserver/src/utils.ts`:
 *
 * ```
 * ### Proof state
 * (<label>)
 * **Goals**
 * Goal 1 of N :
 * ```fstar
 * hyp1 : type1
 * ------------------ witness
 * target_type
 * ```
 * **SMT Goals**
 * ...
 * ```
 */
object ProofStateParser {
    private val headerPrefix = "### Proof state"
    private val goalHeaderRegex = Regex("""^Goal\s+(\d+)\s+of\s+(\d+)\s*:\s*$""")
    private val separatorRegex = Regex("""^-{5,}\s*(.*)$""")

    fun isProofStateMarkdown(markdown: String?): Boolean =
        markdown != null && markdown.trimStart().startsWith(headerPrefix)

    fun parse(markdown: String): ParsedProofState? {
        val trimmed = markdown.trim()
        if (!trimmed.startsWith(headerPrefix)) return null

        val lines = trimmed.lines()
        var idx = 1
        var label = ""
        if (idx < lines.size) {
            val labelLine = lines[idx].trim()
            if (labelLine.startsWith("(") && labelLine.endsWith(")")) {
                label = labelLine.substring(1, labelLine.length - 1)
                idx++
            }
        }

        val goals = mutableListOf<ContextualGoal>()
        val smtGoals = mutableListOf<ContextualGoal>()
        var inSmtSection = false

        while (idx < lines.size) {
            val line = lines[idx].trim()
            when {
                line == "**Goals**" -> {
                    inSmtSection = false
                    idx++
                }
                line == "**SMT Goals**" -> {
                    inSmtSection = true
                    idx++
                }
                goalHeaderRegex.matches(line) -> {
                    val match = goalHeaderRegex.matchEntire(line)!!
                    val goalIndex = match.groupValues[1].toInt()
                    val goalTotal = match.groupValues[2].toInt()
                    idx++

                    // Expect opening ```fstar fence
                    while (idx < lines.size && lines[idx].trim().isEmpty()) idx++
                    if (idx < lines.size && lines[idx].trim().startsWith("```")) {
                        idx++
                        val blockLines = mutableListOf<String>()
                        while (idx < lines.size && lines[idx].trim() != "```") {
                            blockLines.add(lines[idx])
                            idx++
                        }
                        if (idx < lines.size && lines[idx].trim() == "```") {
                            idx++
                        }
                        val parsedGoal = parseGoalBlock(goalIndex, goalTotal, blockLines)
                        if (inSmtSection) smtGoals.add(parsedGoal) else goals.add(parsedGoal)
                    }
                }
                else -> idx++
            }
        }

        return ParsedProofState(
            label = label,
            goals = goals,
            smtGoals = smtGoals,
            rawMarkdown = markdown,
        )
    }

    private fun parseGoalBlock(index: Int, total: Int, blockLines: List<String>): ContextualGoal {
        val sepIndex = blockLines.indexOfFirst { separatorRegex.matches(it.trim()) }
        if (sepIndex < 0) {
            return ContextualGoal(
                index = index,
                total = total,
                hypotheses = emptyList(),
                witness = "",
                targetType = blockLines.joinToString("\n").trim(),
            )
        }

        val hypLines = blockLines.subList(0, sepIndex)
        val sepMatch = separatorRegex.matchEntire(blockLines[sepIndex].trim())!!
        val witness = sepMatch.groupValues[1].trim()
        val targetType = blockLines.subList(sepIndex + 1, blockLines.size).joinToString("\n").trim()

        val hypotheses = mutableListOf<ProofHypothesis>()
        var currentName: String? = null
        val currentType = StringBuilder()

        fun flushHyp() {
            val name = currentName ?: return
            hypotheses.add(ProofHypothesis(name, currentType.toString().trim()))
            currentName = null
            currentType.clear()
        }

        for (rawLine in hypLines) {
            val colonIdx = rawLine.indexOf(" : ")
            if (colonIdx > 0 && !rawLine.startsWith(" ") && !rawLine.startsWith("\t")) {
                flushHyp()
                currentName = rawLine.substring(0, colonIdx).trim()
                currentType.append(rawLine.substring(colonIdx + 3))
            } else if (currentName != null) {
                if (currentType.isNotEmpty()) currentType.append('\n')
                currentType.append(rawLine)
            }
        }
        flushHyp()

        return ContextualGoal(
            index = index,
            total = total,
            hypotheses = hypotheses,
            witness = witness,
            targetType = targetType,
        )
    }
}
