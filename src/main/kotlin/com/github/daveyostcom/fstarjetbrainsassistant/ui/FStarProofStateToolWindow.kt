package com.github.daveyostcom.fstarjetbrainsassistant.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.content.ContentFactory
import com.intellij.util.Alarm
import com.intellij.util.ui.JBUI
import org.eclipse.lsp4j.Hover
import org.eclipse.lsp4j.MarkupContent
import com.github.daveyostcom.fstarjetbrainsassistant.FStarPluginConstants
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarLspService
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarStatusKind
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarUriUtils
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarEffectiveSettings
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarToolchainInfoService
import com.github.daveyostcom.fstarjetbrainsassistant.verification.DocumentVerificationSnapshot
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationListener
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationStateService
import java.awt.BorderLayout
import java.awt.Font
import java.util.concurrent.atomic.AtomicLong
import javax.swing.JPanel
import javax.swing.JTextArea

class FStarProofStateToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = FStarProofStatePanel(project)
        val content = ContentFactory.getInstance().createContent(panel, "", false)
        Disposer.register(content, panel)
        toolWindow.contentManager.addContent(content)
    }

    override fun shouldBeAvailable(project: Project): Boolean = true
}

/**
 * Displays live F* tactic proof states (goals, hypotheses, witness, target type, and SMT goals)
 * retrieved from `fstar-vscode-assistant` via `textDocument/hover` at the current cursor position,
 * along with file verification summary and quick toolbar actions.
 */
class FStarProofStatePanel(private val project: Project) : JPanel(BorderLayout()), Disposable {
    private val headerLabel = JBLabel("No active F* editor")
    private val bodyArea = JTextArea().apply {
        isEditable = false
        lineWrap = true
        wrapStyleWord = true
        border = JBUI.Borders.empty(8)
        font = resolveEditorMonospaceFont()
        text = DEFAULT_PLACEHOLDER
    }

    private val refreshAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
    private val querySequence = AtomicLong(0L)

    @Volatile
    private var lastFile: VirtualFile? = null

    @Volatile
    private var lastLine: Int = 0

    @Volatile
    private var lastColumn: Int = 0

    init {
        val topBar = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.compound(
                JBUI.Borders.customLineBottom(JBColor.border()),
                JBUI.Borders.empty(4, 8),
            )
        }

        val actionGroup = DefaultActionGroup().apply {
            add(object : AnAction("Refresh Proof State", "Query proof state at cursor", AllIcons.Actions.Refresh), DumbAware {
                override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
                override fun actionPerformed(e: AnActionEvent) {
                    refreshNow()
                }
            })
            val am = ActionManager.getInstance()
            am.getAction("FStar.VerifyToCursor")?.let { add(it) }
            am.getAction("FStar.LaxVerifyToCursor")?.let { add(it) }
            am.getAction("FStar.VerifyWholeFile")?.let { add(it) }
            am.getAction("FStar.CancelVerification")?.let { add(it) }
            am.getAction("FStar.RestartSolver")?.let { add(it) }
        }

        val toolbar = ActionManager.getInstance().createActionToolbar(
            FStarPluginConstants.PROOF_STATE_TOOL_WINDOW_ID,
            actionGroup,
            true,
        )
        toolbar.targetComponent = this

        headerLabel.border = JBUI.Borders.emptyLeft(4)
        topBar.add(toolbar.component, BorderLayout.NORTH)
        topBar.add(headerLabel, BorderLayout.SOUTH)

        add(topBar, BorderLayout.NORTH)
        add(JBScrollPane(bodyArea), BorderLayout.CENTER)

        project.messageBus.connect(this).subscribe(
            FStarVerificationListener.TOPIC,
            object : FStarVerificationListener {
                override fun onStatusUpdated(uri: String, snapshot: DocumentVerificationSnapshot) {
                    val activeFile = resolveActiveFStarFile() ?: return
                    if (FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(activeFile)) == uri) {
                        updateHeader(activeFile, snapshot, lastLine, lastColumn)
                        if (FStarEffectiveSettings.forProject(project).autoUpdateProofState) {
                            scheduleQuery(activeFile, lastLine, lastColumn, delayMs = 200)
                        }
                    }
                }

                override fun onActiveEditorOrCaretChanged(file: VirtualFile?, line: Int, column: Int) {
                    lastFile = file
                    lastLine = line
                    lastColumn = column
                    if (file == null) {
                        headerLabel.text = "No active F* editor"
                        bodyArea.text = DEFAULT_PLACEHOLDER
                        return
                    }
                    val snapshot = FStarVerificationStateService.getInstance(project).getSnapshotForFile(file)
                    updateHeader(file, snapshot, line, column)
                    if (FStarEffectiveSettings.forProject(project).autoUpdateProofState) {
                        scheduleQuery(file, line, column, delayMs = 250)
                    }
                }
            },
        )

        refreshNow()
    }

    fun refreshNow() {
        val editor = FileEditorManager.getInstance(project).selectedTextEditor
        val file = resolveActiveFStarFile()
        if (file == null) {
            headerLabel.text = "No active F* editor"
            bodyArea.text = DEFAULT_PLACEHOLDER
            return
        }
        val pos = editor?.caretModel?.logicalPosition
        val line = pos?.line ?: 0
        val col = pos?.column ?: 0
        lastFile = file
        lastLine = line
        lastColumn = col
        val snapshot = FStarVerificationStateService.getInstance(project).getSnapshotForFile(file)
        updateHeader(file, snapshot, line, col)
        scheduleQuery(file, line, col, delayMs = 0)
    }

    private fun scheduleQuery(file: VirtualFile, line: Int, column: Int, delayMs: Int) {
        refreshAlarm.cancelAllRequests()
        refreshAlarm.addRequest(
            {
                if (project.isDisposed) return@addRequest
                val seq = querySequence.incrementAndGet()
                FStarLspService.getInstance(project)
                    .queryHover(file, line, column)
                    .thenAccept { hover ->
                        ApplicationManager.getApplication().invokeLater {
                            if (project.isDisposed || querySequence.get() != seq) return@invokeLater
                            renderHoverResult(file, line, column, hover)
                        }
                    }
            },
            delayMs,
        )
    }

    private fun renderHoverResult(file: VirtualFile, line: Int, column: Int, hover: Hover?) {
        val markdown = extractHoverMarkdown(hover)
        val parsed = markdown?.let { ProofStateParser.parse(it) }
        if (parsed != null) {
            bodyArea.text = formatParsedProofState(parsed)
            bodyArea.caretPosition = 0
            return
        }

        val snapshot = FStarVerificationStateService.getInstance(project).getSnapshotForFile(file)
        val sb = StringBuilder()
        if (!markdown.isNullOrBlank()) {
            sb.appendLine("Symbol / Type Info at ${file.name}:${line + 1}:${column + 1}")
            sb.appendLine("=".repeat(48))
            sb.appendLine(stripCodeFences(markdown).trim())
            sb.appendLine()
        } else {
            sb.appendLine("No tactic proof state at ${file.name}:${line + 1}:${column + 1}.")
            sb.appendLine()
            sb.appendLine("Tip: Invoke Verify to Cursor (Ctrl+.) on a tactic containing `dump \"label\"`")
            sb.appendLine("and place the cursor on that tactic line to inspect live goals.")
            sb.appendLine()
        }
        sb.appendLine("Document Verification Summary:")
        sb.appendLine("  Status:        ${snapshot.solverStatus.displayText}")
        sb.appendLine("  Verified:      ${snapshot.countByKind(FStarStatusKind.OK)} fragment(s)")
        sb.appendLine("  Lax-verified:  ${snapshot.countByKind(FStarStatusKind.LAX_OK, FStarStatusKind.LIGHT_OK)} fragment(s)")
        sb.appendLine("  In progress:   ${snapshot.countByKind(FStarStatusKind.IN_PROGRESS, FStarStatusKind.STARTED)} fragment(s)")
        sb.appendLine("  Diagnostics:   ${snapshot.errorDiagnosticCount} error(s), ${snapshot.warningDiagnosticCount} warning(s)")
        val toolchain = FStarToolchainInfoService.getInstance(project).getCachedInfo(file)
        if (toolchain != null) {
            sb.appendLine("  Toolchain:     ${toolchain.fstarExe ?: "unresolved"}")
            if (!toolchain.versionSummary.isNullOrBlank()) {
                sb.appendLine("  Version:       ${toolchain.versionSummary}")
            }
            if (!toolchain.configFilePath.isNullOrBlank()) {
                sb.appendLine("  Config:        ${toolchain.configFilePath}")
            }
        } else {
            FStarToolchainInfoService.getInstance(project).prefetchIfAbsent(file)
        }
        bodyArea.text = sb.toString()
        bodyArea.caretPosition = 0
    }

    private fun updateHeader(file: VirtualFile, snapshot: DocumentVerificationSnapshot, line: Int, column: Int) {
        headerLabel.text = "${file.name}  [${line + 1}:${column + 1}]  —  ${snapshot.solverStatus.displayText}"
    }

    private fun resolveActiveFStarFile(): VirtualFile? {
        val selected = FileEditorManager.getInstance(project).selectedFiles.firstOrNull()
        return selected?.takeIf { FStarVerificationStateService.isFStarOrPalFile(it, project) }
    }

    override fun dispose() {
        refreshAlarm.cancelAllRequests()
    }

    companion object {
        private const val DEFAULT_PLACEHOLDER =
            "Open an F* (.fst / .fsti) file and run Verify to Cursor (Ctrl+.) to inspect proof states and goals."

        fun extractHoverMarkdown(hover: Hover?): String? {
            val contents = hover?.contents ?: return null
            return if (contents.isRight) {
                val markup: MarkupContent = contents.right
                markup.value
            } else {
                contents.left.mapNotNull { either -> if (either.isLeft) either.left else null }
                    .joinToString("\n\n")
                    .ifBlank { null }
            }
        }

        fun formatParsedProofState(state: ParsedProofState): String = buildString {
            appendLine("PROOF STATE${if (state.label.isNotBlank()) " — (${state.label})" else ""}")
            appendLine("=".repeat(52))
            if (state.goals.isNotEmpty()) {
                appendLine()
                appendLine("Goals (${state.goals.size}):")
                for (goal in state.goals) {
                    appendGoal(goal)
                }
            }
            if (state.smtGoals.isNotEmpty()) {
                appendLine()
                appendLine("SMT Goals (${state.smtGoals.size}):")
                for (goal in state.smtGoals) {
                    appendGoal(goal)
                }
            }
            if (state.goals.isEmpty() && state.smtGoals.isEmpty()) {
                appendLine()
                appendLine("No remaining goals.")
            }
        }

        private fun StringBuilder.appendGoal(goal: ContextualGoal) {
            appendLine()
            appendLine("--- Goal ${goal.index} of ${goal.total} ---")
            for (hyp in goal.hypotheses) {
                appendLine("  ${hyp.name} : ${hyp.type}")
            }
            appendLine("  ------------------ ${goal.witness}")
            for (line in goal.targetType.lines()) {
                appendLine("  $line")
            }
        }

        private fun stripCodeFences(markdown: String): String =
            markdown.lines()
                .filterNot { it.trim().startsWith("```") }
                .joinToString("\n")

        private fun resolveEditorMonospaceFont(): Font {
            val scheme = EditorColorsManager.getInstance().globalScheme
            return Font(scheme.editorFontName, Font.PLAIN, scheme.editorFontSize)
        }
    }
}
