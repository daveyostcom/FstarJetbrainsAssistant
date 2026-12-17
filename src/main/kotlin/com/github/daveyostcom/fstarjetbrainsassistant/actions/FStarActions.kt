package com.github.daveyostcom.fstarjetbrainsassistant.actions

import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.DumbAware
import com.redhat.devtools.lsp4ij.LSPIJUtils
import org.eclipse.lsp4j.Position
import com.github.daveyostcom.fstarjetbrainsassistant.FStarPluginConstants
import com.github.daveyostcom.fstarjetbrainsassistant.editor.FStarTextEditApplier
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarLspService
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarToolchainInfoService
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationStateService

abstract class FStarEditorAction : AnAction(), DumbAware {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        val project = e.project
        val editor = e.getData(CommonDataKeys.EDITOR)
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
            ?: editor?.document?.let { FileDocumentManager.getInstance().getFile(it) }
        e.presentation.isEnabledAndVisible =
            project != null && editor != null && FStarVerificationStateService.isFStarOrPalFile(file, project)
    }

    protected fun resolveFile(e: AnActionEvent) =
        e.getData(CommonDataKeys.VIRTUAL_FILE)
            ?: e.getData(CommonDataKeys.EDITOR)?.document?.let { FileDocumentManager.getInstance().getFile(it) }
}

/** Sends `$/fstar/verifyToPosition` with `lax = false`. */
class VerifyToCursorAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val file = resolveFile(e) ?: return
        val pos = editor.caretModel.logicalPosition
        FStarLspService.getInstance(project).verifyToPosition(file, pos.line, pos.column, lax = false)
    }
}

/** Sends `$/fstar/verifyToPosition` with `lax = true`. */
class LaxVerifyToCursorAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val file = resolveFile(e) ?: return
        val pos = editor.caretModel.logicalPosition
        FStarLspService.getInstance(project).verifyToPosition(file, pos.line, pos.column, lax = true)
    }
}

/** Sends `$/fstar/verifyAll`. */
class VerifyWholeFileAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = resolveFile(e) ?: return
        FStarLspService.getInstance(project).verifyAll(file)
    }
}

/** Sends `$/fstar/killAndRestartSolver` (kills Z3 subprocess and restarts solver, keeping verified prefix). */
class RestartSolverAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = resolveFile(e) ?: return
        FStarVerificationStateService.getInstance(project).handleCancelRequested(file)
        FStarLspService.getInstance(project).killAndRestartSolver(file)
    }
}

/**
 * Cancels the current verification on the active F* buffer by killing the active Z3 solver
 * subprocess (`$/fstar/killAndRestartSolver`) and immediately clearing in-progress highlighters
 * while keeping previously verified fragments intact.
 */
class CancelVerificationAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = resolveFile(e) ?: return
        FStarVerificationStateService.getInstance(project).handleCancelRequested(file)
        FStarLspService.getInstance(project).killAndRestartSolver(file)
    }
}

/** Sends `$/fstar/restart` to fully respawn F* processes for the current document. */
class RestartFStarProcessAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = resolveFile(e) ?: return
        FStarVerificationStateService.getInstance(project).handleDocumentRestarted(file)
        FStarLspService.getInstance(project).restartDocument(file)
    }
}

/** Sends `$/fstar/killAll` to terminate all F* processes across all open documents. */
class KillAllFStarProcessesAction : AnAction(), DumbAware {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        FStarVerificationStateService.getInstance(project).handleKillAll()
        FStarLspService.getInstance(project).killAll()
    }
}

/** Formats the full active F* buffer via `textDocument/rangeFormatting`. */
class FormatFStarFileAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val file = resolveFile(e) ?: return
        val document = editor.document
        val endPos = FStarTextEditApplier.fullDocumentEndPosition(document.charsSequence)
        val tabSize = editor.settings.getTabSize(project).coerceAtLeast(1)
        val insertSpaces = !editor.settings.isUseTabCharacter(project)

        FStarLspService.getInstance(project)
            .formatRange(file, Position(0, 0), endPos, tabSize, insertSpaces)
            .thenAccept { edits ->
                if (!edits.isNullOrEmpty()) {
                    ApplicationManager.getApplication().invokeLater {
                        if (!project.isDisposed && !editor.isDisposed) {
                            WriteCommandAction.runWriteCommandAction(project, "Format F* File", null, {
                                FStarTextEditApplier.applyEditsToDocument(document, edits)
                            })
                        }
                    }
                }
            }
    }
}

/** Queries `$/fstar/getFStarExe`, `fstar.exe --version`, and nearest config and displays toolchain info. */
class ShowFStarInfoAction : FStarEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = resolveFile(e) ?: return
        FStarToolchainInfoService.getInstance(project)
            .inspectToolchain(file)
            .thenAccept { info ->
                ApplicationManager.getApplication().invokeLater {
                    if (project.isDisposed) return@invokeLater
                    val body = FStarToolchainInfoService.formatInfoForDisplay(file.name, info)
                        .replace("\n", "<br/>")
                    Notifications.Bus.notify(
                        Notification(
                            FStarPluginConstants.NOTIFICATION_GROUP_ID,
                            "F* Toolchain Info",
                            body,
                            NotificationType.INFORMATION,
                        ),
                        project,
                    )
                }
            }
    }
}

/** Sends `$/fstar/getTranslatedFst` (PAL C/H -> generated `.fst`) and jumps to the mapped location. */
class SwitchToTranslatedFstAction : AnAction(), DumbAware {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        val project = e.project
        val editor = e.getData(CommonDataKeys.EDITOR)
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
        e.presentation.isEnabledAndVisible =
            project != null && editor != null && FStarVerificationStateService.isFStarOrPalFile(file, project)
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE) ?: return
        val pos = editor.caretModel.logicalPosition
        FStarLspService.getInstance(project)
            .getTranslatedFst(file, pos.line, pos.column)
            .thenAccept { response ->
                if (response != null && response.uri.isNotBlank()) {
                    ApplicationManager.getApplication().invokeLater {
                        if (!project.isDisposed) {
                            LSPIJUtils.openInEditor(response.uri, response.position, true, project)
                        }
                    }
                }
            }
    }
}
