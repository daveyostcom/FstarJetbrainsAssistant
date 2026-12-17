package com.github.daveyostcom.fstarjetbrainsassistant.ui

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.ListPopup
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.impl.status.EditorBasedWidget
import com.github.daveyostcom.fstarjetbrainsassistant.FStarIcons
import com.github.daveyostcom.fstarjetbrainsassistant.FStarPluginConstants
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarStatusKind
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarUriUtils
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarConfigurable
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarToolchainInfoService
import com.github.daveyostcom.fstarjetbrainsassistant.verification.DocumentVerificationSnapshot
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarSolverStatus
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationListener
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationStateService
import javax.swing.Icon

class FStarStatusBarWidgetFactory : StatusBarWidgetFactory {
    override fun getId(): String = FStarStatusBarWidget.WIDGET_ID

    override fun getDisplayName(): String = "F* Solver Status"

    override fun createWidget(project: Project): StatusBarWidget = FStarStatusBarWidget(project)
}

class FStarStatusBarWidget(project: Project) :
    EditorBasedWidget(project),
    StatusBarWidget.MultipleTextValuesPresentation {

    private var currentStatus: FStarSolverStatus = FStarSolverStatus.IDLE
    private var currentSnapshot: DocumentVerificationSnapshot? = null
    private var activeFStarFile: VirtualFile? = null

    init {
        project.messageBus.connect(this).subscribe(
            FStarVerificationListener.TOPIC,
            object : FStarVerificationListener {
                override fun onStatusUpdated(uri: String, snapshot: DocumentVerificationSnapshot) {
                    val active = currentActiveFStarFile()
                    if (active != null && FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(active)) == uri) {
                        activeFStarFile = active
                        currentSnapshot = snapshot
                        currentStatus = snapshot.solverStatus
                        myStatusBar?.updateWidget(ID())
                    }
                }

                override fun onActiveEditorOrCaretChanged(file: VirtualFile?, line: Int, column: Int) {
                    refreshFromActiveFile(file)
                }
            },
        )
    }

    override fun install(statusBar: StatusBar) {
        super.install(statusBar)
        // Ensure FStarVerificationStateService is instantiated so its document/caret/editor
        // listeners are active even when Rider starts without an open .fst/.fsti tab.
        FStarVerificationStateService.getInstance(project)
        refreshFromActiveFile(currentActiveFStarFile())
    }

    override fun ID(): String = WIDGET_ID

    override fun getPresentation(): StatusBarWidget.WidgetPresentation = this

    override fun getSelectedValue(): String? {
        if (activeFStarFile == null) return null
        return "F*: ${currentStatus.displayText}"
    }

    override fun getIcon(): Icon? {
        if (activeFStarFile == null) return null
        return when (currentStatus) {
            FStarSolverStatus.IDLE -> FStarIcons.FILE
            FStarSolverStatus.CHECKING -> FStarIcons.IN_PROGRESS
            FStarSolverStatus.VERIFIED -> FStarIcons.CHECKED
            FStarSolverStatus.LAX_VERIFIED -> FStarIcons.LAX_CHECKED
            FStarSolverStatus.ERROR -> FStarIcons.FAILED
        }
    }

    override fun getTooltipText(): String {
        val file = activeFStarFile ?: return "F* Language Support"
        val snap = currentSnapshot ?: return "F* (${file.name}): Idle"
        val okCount = snap.countByKind(FStarStatusKind.OK)
        val laxCount = snap.countByKind(FStarStatusKind.LAX_OK, FStarStatusKind.LIGHT_OK)
        val checkingCount = snap.countByKind(FStarStatusKind.IN_PROGRESS, FStarStatusKind.STARTED)
        val cachedInfo = FStarToolchainInfoService.getInstance(project).getCachedInfo(file)
        return buildString {
            append("F* — ${file.name}: ${snap.solverStatus.displayText}")
            append(" (Verified: $okCount, Lax: $laxCount, Checking: $checkingCount, Errors: ${snap.errorDiagnosticCount})")
            if (!cachedInfo?.fstarExe.isNullOrBlank()) {
                append(" | fstar.exe: ${cachedInfo!!.fstarExe}")
                if (!cachedInfo.versionSummary.isNullOrBlank()) {
                    append(" (${cachedInfo.versionSummary})")
                }
            }
            append(" — Click for F* actions")
        }
    }

    override fun getPopup(): ListPopup? {
        val actionManager = ActionManager.getInstance()
        val group = DefaultActionGroup().apply {
            actionManager.getAction("FStar.VerifyToCursor")?.let { add(it) }
            actionManager.getAction("FStar.LaxVerifyToCursor")?.let { add(it) }
            actionManager.getAction("FStar.VerifyWholeFile")?.let { add(it) }
            addSeparator()
            actionManager.getAction("FStar.CancelVerification")?.let { add(it) }
            actionManager.getAction("FStar.RestartSolver")?.let { add(it) }
            actionManager.getAction("FStar.RestartProcess")?.let { add(it) }
            actionManager.getAction("FStar.KillAll")?.let { add(it) }
            addSeparator()
            actionManager.getAction("FStar.ShowToolchainInfo")?.let { add(it) }
            add(object : com.intellij.openapi.actionSystem.AnAction("Open F* Proof State Tool Window") {
                override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                    ToolWindowManager.getInstance(project)
                        .getToolWindow(FStarPluginConstants.PROOF_STATE_TOOL_WINDOW_ID)
                        ?.show()
                }
            })
            add(object : com.intellij.openapi.actionSystem.AnAction("F* Settings...") {
                override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                    ShowSettingsUtil.getInstance().showSettingsDialog(project, FStarConfigurable::class.java)
                }
            })
        }

        val editor = FileEditorManager.getInstance(project).selectedTextEditor
        val file = currentActiveFStarFile()
        val dataContext = SimpleDataContext.builder()
            .add(com.intellij.openapi.actionSystem.CommonDataKeys.PROJECT, project)
            .apply {
                if (editor != null) add(com.intellij.openapi.actionSystem.CommonDataKeys.EDITOR, editor)
                if (file != null) add(com.intellij.openapi.actionSystem.CommonDataKeys.VIRTUAL_FILE, file)
            }
            .build()

        return JBPopupFactory.getInstance().createActionGroupPopup(
            "F* Verification",
            group,
            dataContext,
            JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
            true,
        )
    }

    private fun currentActiveFStarFile(): VirtualFile? {
        val selected = FileEditorManager.getInstance(project).selectedFiles.firstOrNull()
        return selected?.takeIf { FStarVerificationStateService.isFStarOrPalFile(it, project) }
    }

    private fun refreshFromActiveFile(file: VirtualFile?) {
        activeFStarFile = file?.takeIf { FStarVerificationStateService.isFStarOrPalFile(it, project) }
        val active = activeFStarFile
        if (active == null) {
            currentSnapshot = null
            currentStatus = FStarSolverStatus.IDLE
        } else {
            val snap = FStarVerificationStateService.getInstance(project).getSnapshotForFile(active)
            currentSnapshot = snap
            currentStatus = snap.solverStatus
            FStarToolchainInfoService.getInstance(project).prefetchIfAbsent(active) {
                myStatusBar?.updateWidget(ID())
            }
        }
        myStatusBar?.updateWidget(ID())
    }

    companion object {
        const val WIDGET_ID: String = "FStarSolverStatusWidget"
    }
}
