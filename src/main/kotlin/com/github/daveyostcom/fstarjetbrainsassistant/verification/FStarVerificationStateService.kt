package com.github.daveyostcom.fstarjetbrainsassistant.verification

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.CaretEvent
import com.intellij.openapi.editor.event.CaretListener
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.editor.event.EditorFactoryEvent
import com.intellij.openapi.editor.event.EditorFactoryListener
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.HighlighterTargetArea
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.JBColor
import com.intellij.util.messages.Topic
import org.eclipse.lsp4j.DiagnosticSeverity
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.PublishDiagnosticsParams
import com.github.daveyostcom.fstarjetbrainsassistant.FStarIcons
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFileType
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarPalDocumentMatcher
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarStatusKind
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarUriUtils
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FragmentStatus
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.StatusNotificationParams
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarEffectiveSettings
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarToolchainInfoService
import java.awt.Color
import java.util.concurrent.ConcurrentHashMap
import javax.swing.Icon

interface FStarVerificationListener {
    fun onStatusUpdated(uri: String, snapshot: DocumentVerificationSnapshot) {}
    fun onActiveEditorOrCaretChanged(file: VirtualFile?, line: Int, column: Int) {}

    companion object {
        val TOPIC: Topic<FStarVerificationListener> = Topic.create(
            "FStarVerificationStatus",
            FStarVerificationListener::class.java,
        )
    }
}

private class FStarGutterIconRenderer(
    private val icon: Icon,
    private val tooltip: String,
) : GutterIconRenderer() {
    override fun getIcon(): Icon = icon
    override fun getTooltipText(): String = tooltip
    override fun getAlignment(): Alignment = Alignment.LEFT

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FStarGutterIconRenderer) return false
        return icon === other.icon && tooltip == other.tooltip
    }

    override fun hashCode(): Int = 31 * System.identityHashCode(icon) + tooltip.hashCode()
}

/**
 * Maintains per-document F* verification status, applies background and gutter `RangeHighlighter`
 * decorations on open editors, invalidates ranges immediately upon document edits above/inside them,
 * and broadcasts state transitions to the Status Bar widget and Proof State tool window.
 */
@Service(Service.Level.PROJECT)
class FStarVerificationStateService(private val project: Project) : Disposable {
    val tracker: RangeInvalidationTracker = RangeInvalidationTracker()

    private val editorHighlighters = ConcurrentHashMap<Editor, MutableList<RangeHighlighter>>()
    private val pendingInvalidationUris = ConcurrentHashMap.newKeySet<String>()

    init {
        val multicaster = EditorFactory.getInstance().eventMulticaster

        multicaster.addDocumentListener(
            object : DocumentListener {
                override fun beforeDocumentChange(event: DocumentEvent) {
                    val file = FileDocumentManager.getInstance().getFile(event.document) ?: return
                    if (!isFStarOrPalFile(file, project)) return
                    val normalizedUri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
                    val offset = event.offset.coerceIn(0, event.document.textLength)
                    val line = event.document.getLineNumber(offset)
                    val col = offset - event.document.getLineStartOffset(line)
                    val (_, changed) = tracker.invalidateFromEdit(normalizedUri, Position(line, col))
                    if (changed) {
                        pendingInvalidationUris.add(normalizedUri)
                    }
                }

                override fun documentChanged(event: DocumentEvent) {
                    val file = FileDocumentManager.getInstance().getFile(event.document) ?: return
                    if (!isFStarOrPalFile(file, project)) return
                    val normalizedUri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
                    if (pendingInvalidationUris.remove(normalizedUri)) {
                        val snapshot = tracker.getSnapshot(normalizedUri)
                        scheduleHighlightUpdate(normalizedUri, snapshot)
                    }
                }
            },
            this,
        )

        multicaster.addCaretListener(
            object : CaretListener {
                override fun caretPositionChanged(event: CaretEvent) {
                    if (event.editor.project != project) return
                    val file = FileDocumentManager.getInstance().getFile(event.editor.document) ?: return
                    if (!isFStarOrPalFile(file, project)) return
                    val pos = event.newPosition
                    project.messageBus.syncPublisher(FStarVerificationListener.TOPIC)
                        .onActiveEditorOrCaretChanged(file, pos.line, pos.column)
                }
            },
            this,
        )

        EditorFactory.getInstance().addEditorFactoryListener(
            object : EditorFactoryListener {
                override fun editorCreated(event: EditorFactoryEvent) {
                    val editor = event.editor
                    if (editor.project != project) return
                    val file = FileDocumentManager.getInstance().getFile(editor.document) ?: return
                    if (!isFStarOrPalFile(file, project)) return
                    val normalizedUri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
                    val snapshot = tracker.getSnapshot(normalizedUri)
                    if (snapshot.fragments.isNotEmpty()) {
                        ApplicationManager.getApplication().invokeLater {
                            if (!project.isDisposed && !editor.isDisposed) {
                                applyHighlightersToEditor(editor, snapshot)
                            }
                        }
                    }
                }

                override fun editorReleased(event: EditorFactoryEvent) {
                    clearEditorHighlighters(event.editor)
                }
            },
            this,
        )

        project.messageBus.connect(this).subscribe(
            FileEditorManagerListener.FILE_EDITOR_MANAGER,
            object : FileEditorManagerListener {
                override fun selectionChanged(event: FileEditorManagerEvent) {
                    val file = event.newFile
                    val editor = FileEditorManager.getInstance(project).selectedTextEditor
                    val caretPos = editor?.caretModel?.logicalPosition
                    project.messageBus.syncPublisher(FStarVerificationListener.TOPIC)
                        .onActiveEditorOrCaretChanged(
                            file?.takeIf { isFStarOrPalFile(it, project) },
                            caretPos?.line ?: 0,
                            caretPos?.column ?: 0,
                        )
                }
            },
        )
    }

    fun handleStatusNotification(params: StatusNotificationParams) {
        val normalizedUri = FStarUriUtils.normalizeUri(params.uri)
        val snapshot = tracker.updateFragments(normalizedUri, params.fragments)
        scheduleHighlightUpdate(normalizedUri, snapshot)
    }

    fun handleDiagnostics(params: PublishDiagnosticsParams) {
        val normalizedUri = FStarUriUtils.normalizeUri(params.uri)
        val diags = params.diagnostics.orEmpty()
        val errorCount = diags.count { it.severity == DiagnosticSeverity.Error }
        val warningCount = diags.count { it.severity == DiagnosticSeverity.Warning }
        val snapshot = tracker.updateDiagnostics(normalizedUri, errorCount, warningCount)
        publishStatusChange(normalizedUri, snapshot)
    }

    fun handleCancelRequested(file: VirtualFile) {
        val normalizedUri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
        val snapshot = tracker.clearInFlightFragments(normalizedUri)
        scheduleHighlightUpdate(normalizedUri, snapshot)
    }

    fun handleDocumentRestarted(file: VirtualFile) {
        val normalizedUri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
        FStarToolchainInfoService.getInstance(project).invalidate(file)
        val snapshot = tracker.clearDocument(normalizedUri)
        scheduleHighlightUpdate(normalizedUri, snapshot)
    }

    fun handleKillAll() {
        val uris = tracker.trackedUris()
        FStarToolchainInfoService.getInstance(project).invalidateAll()
        tracker.clearAll()
        for (uri in uris) {
            scheduleHighlightUpdate(uri, DocumentVerificationSnapshot(uri))
        }
    }

    fun handleServerStopped() {
        val uris = tracker.trackedUris()
        FStarToolchainInfoService.getInstance(project).invalidateAll()
        for (uri in uris) {
            val snapshot = tracker.clearInFlightFragments(uri)
            scheduleHighlightUpdate(uri, snapshot)
        }
    }

    fun refreshAllHighlights() {
        for (uri in tracker.trackedUris()) {
            scheduleHighlightUpdate(uri, tracker.getSnapshot(uri))
        }
    }

    fun getSnapshotForFile(file: VirtualFile): DocumentVerificationSnapshot {
        val normalizedUri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
        return tracker.getSnapshot(normalizedUri)
    }

    private fun scheduleHighlightUpdate(normalizedUri: String, snapshot: DocumentVerificationSnapshot) {
        publishStatusChange(normalizedUri, snapshot)
        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed) return@invokeLater
            val editors = findOpenEditorsForUri(normalizedUri)
            for (editor in editors) {
                if (!editor.isDisposed) {
                    applyHighlightersToEditor(editor, snapshot)
                }
            }
        }
    }

    private fun publishStatusChange(normalizedUri: String, snapshot: DocumentVerificationSnapshot) {
        if (project.isDisposed) return
        ApplicationManager.getApplication().invokeLater {
            if (!project.isDisposed) {
                project.messageBus.syncPublisher(FStarVerificationListener.TOPIC)
                    .onStatusUpdated(normalizedUri, snapshot)
            }
        }
    }

    private fun findOpenEditorsForUri(normalizedUri: String): List<Editor> {
        val docManager = FileDocumentManager.getInstance()
        return EditorFactory.getInstance().allEditors.filter { editor ->
            if (editor.isDisposed || editor.project != project) return@filter false
            val file = docManager.getFile(editor.document) ?: return@filter false
            FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file)) == normalizedUri
        }
    }

    private fun applyHighlightersToEditor(editor: Editor, snapshot: DocumentVerificationSnapshot) {
        clearEditorHighlighters(editor)
        val document = editor.document
        if (document.textLength == 0 || snapshot.fragments.isEmpty()) return

        val showLightCheck = FStarEffectiveSettings.forProject(project).showLightCheckIcon
        val markupModel = editor.markupModel
        val created = mutableListOf<RangeHighlighter>()
        var gutterLinesRendered = 0

        for (fragment in snapshot.fragments) {
            val kind = fragment.statusKind ?: continue
            if (!shouldRenderFragment(kind, showLightCheck)) {
                continue
            }

            val offsets = computeOffsets(document, fragment) ?: continue
            val (startOffset, endOffset, startLine, endLine) = offsets
            val visual = visualFor(kind)

            val bgAttrs = TextAttributes().apply {
                backgroundColor = visual.backgroundColor
            }
            if (startOffset < endOffset) {
                val rangeHighlighter = markupModel.addRangeHighlighter(
                    startOffset,
                    endOffset,
                    HIGHLIGHTER_LAYER,
                    bgAttrs,
                    HighlighterTargetArea.EXACT_RANGE,
                )
                rangeHighlighter.setErrorStripeMarkColor(visual.errorStripeColor)
                created.add(rangeHighlighter)
            }

            val gutterRenderer = FStarGutterIconRenderer(visual.icon, visual.tooltip)
            if (gutterLinesRendered < MAX_GUTTER_LINES_PER_EDITOR) {
                val continuousBar = kind == FStarStatusKind.OK ||
                    kind == FStarStatusKind.LAX_OK ||
                    kind == FStarStatusKind.LIGHT_OK ||
                    kind == FStarStatusKind.FAILED ||
                    kind == FStarStatusKind.LIGHT_FAILED

                if (continuousBar) {
                    val lastLine = endLine.coerceAtMost(document.lineCount - 1)
                    for (line in startLine..lastLine) {
                        if (gutterLinesRendered >= MAX_GUTTER_LINES_PER_EDITOR) break
                        val lineHighlighter = markupModel.addLineHighlighter(
                            line,
                            HIGHLIGHTER_LAYER,
                            null,
                        )
                        lineHighlighter.gutterIconRenderer = gutterRenderer
                        created.add(lineHighlighter)
                        gutterLinesRendered++
                    }
                } else {
                    val lineHighlighter = markupModel.addLineHighlighter(
                        startLine,
                        HIGHLIGHTER_LAYER,
                        null,
                    )
                    lineHighlighter.gutterIconRenderer = gutterRenderer
                    created.add(lineHighlighter)
                    gutterLinesRendered++
                }
            }
        }

        if (created.isNotEmpty()) {
            editorHighlighters[editor] = created
        }
    }

    private fun clearEditorHighlighters(editor: Editor) {
        val existing = editorHighlighters.remove(editor) ?: return
        if (editor.isDisposed) return
        val markupModel = editor.markupModel
        for (highlighter in existing) {
            if (highlighter.isValid) {
                markupModel.removeHighlighter(highlighter)
            }
        }
    }

    private data class FragmentOffsets(
        val startOffset: Int,
        val endOffset: Int,
        val startLine: Int,
        val endLine: Int,
    )

    private fun computeOffsets(document: Document, fragment: FragmentStatus): FragmentOffsets? {
        if (document.lineCount == 0) return null
        val maxLine = document.lineCount - 1
        val startLine = fragment.range.start.line.coerceIn(0, maxLine)
        val endLine = fragment.range.end.line.coerceIn(startLine, maxLine)

        val startLineStart = document.getLineStartOffset(startLine)
        val startLineEnd = document.getLineEndOffset(startLine)
        val startOffset = (startLineStart + fragment.range.start.character).coerceIn(startLineStart, startLineEnd)

        val endLineStart = document.getLineStartOffset(endLine)
        val endLineEnd = document.getLineEndOffset(endLine)
        val endOffset = (endLineStart + fragment.range.end.character).coerceIn(startOffset, endLineEnd)

        // When a fragment ends at column 0 of the next line, don't paint a gutter bar on that trailing line
        val effectiveEndLine = if (endLine > startLine && fragment.range.end.character == 0) endLine - 1 else endLine
        return FragmentOffsets(startOffset, endOffset, startLine, effectiveEndLine)
    }

    override fun dispose() {
        val editors = editorHighlighters.keys.toList()
        for (editor in editors) {
            clearEditorHighlighters(editor)
        }
        tracker.clearAll()
    }

    data class StatusVisual(
        val backgroundColor: Color,
        val errorStripeColor: Color,
        val icon: Icon,
        val tooltip: String,
    )

    companion object {
        private const val HIGHLIGHTER_LAYER: Int = HighlighterLayer.SELECTION - 100
        private const val MAX_GUTTER_LINES_PER_EDITOR: Int = 2000

        private val OK_BG = JBColor(Color(0, 176, 80, 18), Color(0, 176, 80, 26))
        private val LAX_BG = JBColor(Color(0, 176, 240, 16), Color(0, 176, 240, 24))
        private val LIGHT_OK_BG = JBColor(Color(79, 195, 247, 14), Color(79, 195, 247, 20))
        private val IN_PROGRESS_BG = JBColor(Color(212, 167, 44, 28), Color(212, 167, 44, 38))
        private val STARTED_BG = JBColor(Color(158, 158, 158, 16), Color(158, 158, 158, 24))
        private val FAILED_BG = JBColor(Color(229, 57, 53, 20), Color(229, 57, 53, 32))
        private val LIGHT_FAILED_BG = JBColor(Color(239, 83, 80, 16), Color(239, 83, 80, 26))

        private val OK_STRIPE = JBColor(Color(0, 176, 80), Color(46, 204, 113))
        private val LAX_STRIPE = JBColor(Color(0, 176, 240), Color(56, 189, 248))
        private val LIGHT_OK_STRIPE = JBColor(Color(79, 195, 247), Color(125, 211, 252))
        private val IN_PROGRESS_STRIPE = JBColor(Color(212, 167, 44), Color(234, 179, 8))
        private val STARTED_STRIPE = JBColor(Color(158, 158, 158), Color(148, 163, 184))
        private val FAILED_STRIPE = JBColor(Color(229, 57, 53), Color(248, 113, 113))
        private val LIGHT_FAILED_STRIPE = JBColor(Color(239, 83, 80), Color(252, 165, 165))

        /**
         * Gates only background `light-ok` fragments behind [showLightCheckIcon], keeping
         * explicit `lax-ok` (`Lax-Verify to Cursor`) markers always visible.
         */
        fun shouldRenderFragment(kind: FStarStatusKind, showLightCheckIcon: Boolean): Boolean {
            if (kind == FStarStatusKind.LIGHT_OK && !showLightCheckIcon) {
                return false
            }
            return true
        }

        fun visualFor(kind: FStarStatusKind): StatusVisual = when (kind) {
            FStarStatusKind.OK -> StatusVisual(
                backgroundColor = OK_BG,
                errorStripeColor = OK_STRIPE,
                icon = FStarIcons.CHECKED,
                tooltip = "F*: Verified",
            )
            FStarStatusKind.LAX_OK -> StatusVisual(
                backgroundColor = LAX_BG,
                errorStripeColor = LAX_STRIPE,
                icon = FStarIcons.LAX_CHECKED,
                tooltip = "F*: Lax-verified (admit SMT queries)",
            )
            FStarStatusKind.LIGHT_OK -> StatusVisual(
                backgroundColor = LIGHT_OK_BG,
                errorStripeColor = LIGHT_OK_STRIPE,
                icon = FStarIcons.LIGHT_CHECKED,
                tooltip = "F*: Light-checked (flycheck)",
            )
            FStarStatusKind.IN_PROGRESS -> StatusVisual(
                backgroundColor = IN_PROGRESS_BG,
                errorStripeColor = IN_PROGRESS_STRIPE,
                icon = FStarIcons.IN_PROGRESS,
                tooltip = "F*: Verifying...",
            )
            FStarStatusKind.STARTED -> StatusVisual(
                backgroundColor = STARTED_BG,
                errorStripeColor = STARTED_STRIPE,
                icon = FStarIcons.STARTED,
                tooltip = "F*: Queued for verification",
            )
            FStarStatusKind.FAILED -> StatusVisual(
                backgroundColor = FAILED_BG,
                errorStripeColor = FAILED_STRIPE,
                icon = FStarIcons.FAILED,
                tooltip = "F*: Verification failed",
            )
            FStarStatusKind.LIGHT_FAILED -> StatusVisual(
                backgroundColor = LIGHT_FAILED_BG,
                errorStripeColor = LIGHT_FAILED_STRIPE,
                icon = FStarIcons.LIGHT_FAILED,
                tooltip = "F*: Light-check failed",
            )
        }

        fun isFStarFile(file: VirtualFile?): Boolean {
            if (file == null || file.isDirectory) return false
            if (file.fileType == FStarFileType) return true
            val ext = file.extension?.lowercase()
            return ext == "fst" || ext == "fsti"
        }

        fun isFStarOrPalFile(file: VirtualFile?, project: Project?): Boolean {
            if (isFStarFile(file)) return true
            return FStarPalDocumentMatcher.isPalFile(file, project)
        }

        fun getInstance(project: Project): FStarVerificationStateService =
            project.getService(FStarVerificationStateService::class.java)
    }
}
