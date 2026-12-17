package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.formatting.service.AsyncDocumentFormattingService
import com.intellij.formatting.service.AsyncFormattingRequest
import com.intellij.formatting.service.FormattingService
import com.intellij.openapi.editor.Document
import com.intellij.psi.PsiFile
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.TextEdit
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFile
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarLspService
import java.util.concurrent.TimeUnit

/**
 * Pure helper for safely applying LSP [TextEdit] lists to either a [Document] or a [String].
 *
 * Sorts edits in reverse document order (bottom-up by start line/character, then end
 * line/character) so applying each edit never shifts the offsets of earlier edits.
 */
object FStarTextEditApplier {

    fun fullDocumentEndPosition(text: CharSequence): Position {
        if (text.isEmpty()) return Position(0, 0)
        var line = 0
        var lastLineStart = 0
        for (i in 0 until text.length) {
            if (text[i] == '\n') {
                line++
                lastLineStart = i + 1
            }
        }
        return Position(line, text.length - lastLineStart)
    }

    fun sortBottomUp(edits: List<TextEdit>): List<TextEdit> =
        edits.sortedWith(
            compareByDescending<TextEdit> { it.range.start.line }
                .thenByDescending { it.range.start.character }
                .thenByDescending { it.range.end.line }
                .thenByDescending { it.range.end.character },
        )

    fun applyEditsToDocument(document: Document, edits: List<TextEdit>) {
        if (edits.isEmpty()) return
        for (edit in sortBottomUp(edits)) {
            val startOffset = positionToOffset(document, edit.range.start)
            val endOffset = positionToOffset(document, edit.range.end).coerceAtLeast(startOffset)
            val normalizedNewText = edit.newText.replace("\r\n", "\n")
            document.replaceString(startOffset, endOffset, normalizedNewText)
        }
    }

    fun applyEditsToText(text: String, edits: List<TextEdit>): String {
        if (edits.isEmpty()) return text
        val lineStarts = computeLineStarts(text)
        val sb = StringBuilder(text)
        for (edit in sortBottomUp(edits)) {
            val startOffset = positionToOffset(text, lineStarts, edit.range.start)
            val endOffset = positionToOffset(text, lineStarts, edit.range.end).coerceAtLeast(startOffset)
            val normalizedNewText = edit.newText.replace("\r\n", "\n")
            sb.replace(startOffset, endOffset, normalizedNewText)
        }
        return sb.toString()
    }

    private fun positionToOffset(document: Document, pos: Position): Int {
        if (document.lineCount == 0) return 0
        val line = pos.line.coerceIn(0, document.lineCount - 1)
        val lineStart = document.getLineStartOffset(line)
        val lineEnd = document.getLineEndOffset(line)
        return (lineStart + pos.character).coerceIn(lineStart, lineEnd)
    }

    private fun computeLineStarts(text: String): IntArray {
        val starts = ArrayList<Int>(64)
        starts.add(0)
        for (i in text.indices) {
            if (text[i] == '\n') {
                starts.add(i + 1)
            }
        }
        return starts.toIntArray()
    }

    private fun positionToOffset(text: String, lineStarts: IntArray, pos: Position): Int {
        if (text.isEmpty() || lineStarts.isEmpty()) return 0
        val line = pos.line.coerceIn(0, lineStarts.size - 1)
        val lineStart = lineStarts[line]
        val lineEnd = if (line + 1 < lineStarts.size) {
            (lineStarts[line + 1] - 1).coerceAtLeast(lineStart)
        } else {
            text.length
        }
        return (lineStart + pos.character).coerceIn(lineStart, lineEnd)
    }
}

/**
 * Enables Rider's whole-file **Reformat Code** on `.fst` / `.fsti` buffers by delegating to
 * `fstar-vscode-assistant`'s `textDocument/rangeFormatting` over `(0, 0)..(lastLine, lastCol)`.
 * Registered with `order="last"` so LSP4IJ's native selection range formatter remains active.
 */
class FStarFormattingService : AsyncDocumentFormattingService() {

    override fun getFeatures(): MutableSet<FormattingService.Feature> = mutableSetOf()

    override fun canFormat(file: PsiFile): Boolean = file is FStarFile

    override fun getNotificationGroupId(): String = "F* Language Server"

    override fun getName(): String = "F* Formatter"

    override fun createFormattingTask(request: AsyncFormattingRequest): FormattingTask? {
        val context = request.context
        val project = context.project
        val file = context.virtualFile ?: return null
        val documentText = request.documentText
        val endPos = FStarTextEditApplier.fullDocumentEndPosition(documentText)
        val indentOptions = context.codeStyleSettings.getIndentOptions(file.fileType)
        val tabSize = indentOptions.INDENT_SIZE.coerceAtLeast(1)
        val insertSpaces = !indentOptions.USE_TAB_CHARACTER

        return object : FormattingTask {
            @Volatile
            private var cancelled = false

            override fun run() {
                try {
                    val future = FStarLspService.getInstance(project)
                        .formatRange(file, Position(0, 0), endPos, tabSize, insertSpaces)
                    val edits = future.get(15, TimeUnit.SECONDS)
                    if (cancelled) return
                    if (edits.isNullOrEmpty()) {
                        request.onTextReady(null)
                    } else {
                        val formatted = FStarTextEditApplier.applyEditsToText(documentText, edits)
                        request.onTextReady(formatted)
                    }
                } catch (e: Exception) {
                    if (!cancelled) {
                        request.onError("F* Formatting Failed", e.message ?: "Unable to format F* buffer.")
                    }
                }
            }

            override fun cancel(): Boolean {
                cancelled = true
                return true
            }

            override fun isRunUnderProgress(): Boolean = true
        }
    }
}
