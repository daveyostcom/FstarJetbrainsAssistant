package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.codeInsight.editorActions.TypedHandlerDelegate
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IElementType
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFileType
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarLexer
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarTokenTypes

/**
 * Restores `language-configuration.json` auto-closing and surrounding pair ergonomics for F* files
 * (`.fst` / `.fsti`), which `TextMateTypedHandler` skips for native [FStarFileType]s.
 *
 * Supported pairs: `()`, `{}`, `[]`, `(| |)` / `(||)`, `""`, and surrounding `''`.
 */
class FStarTypedHandler : TypedHandlerDelegate() {

    override fun beforeSelectionRemoved(
        c: Char,
        project: Project,
        editor: Editor,
        file: PsiFile,
    ): Result {
        if (file.fileType != FStarFileType) return Result.CONTINUE
        val selectionModel = editor.selectionModel
        if (!selectionModel.hasSelection()) return Result.CONTINUE

        val start = selectionModel.selectionStart
        val end = selectionModel.selectionEnd
        val newSelection = applySelectionSurround(editor.document, start, end, c) ?: return Result.CONTINUE
        selectionModel.setSelection(newSelection.first, newSelection.second)
        editor.caretModel.moveToOffset(newSelection.second)
        return Result.STOP
    }

    override fun beforeCharTyped(
        c: Char,
        project: Project,
        editor: Editor,
        file: PsiFile,
        fileType: FileType,
    ): Result {
        if (file.fileType != FStarFileType) return Result.CONTINUE
        if (editor.selectionModel.hasSelection()) return Result.CONTINUE

        val document = editor.document
        val offset = editor.caretModel.offset
        val chars = document.charsSequence

        if (shouldOvertypeCloser(chars, offset, c)) {
            editor.caretModel.moveToOffset(offset + 1)
            return Result.STOP
        }
        return Result.CONTINUE
    }

    override fun charTyped(
        c: Char,
        project: Project,
        editor: Editor,
        file: PsiFile,
    ): Result {
        if (file.fileType != FStarFileType) return Result.CONTINUE

        val document = editor.document
        val offset = editor.caretModel.offset
        val chars = document.charsSequence

        val suffix = computeAutoCloseSuffix(chars, offset, c) ?: return Result.CONTINUE
        document.insertString(offset, suffix)
        return Result.STOP
    }

    companion object {
        private val AUTO_CLOSE_BRACKETS = mapOf(
            '(' to ')',
            '{' to '}',
            '[' to ']',
        )

        private val SURROUND_PAIRS = mapOf(
            '(' to ')',
            '{' to '}',
            '[' to ']',
            '"' to '"',
            '\'' to '\'',
        )

        private val CLOSING_BRACKETS = setOf(')', '}', ']')

        internal data class SurroundEdit(
            val open: String,
            val close: String,
            val newStart: Int,
            val newEnd: Int,
        )

        /**
         * Computes the opening/closing delimiters to wrap `[start, end)` in [chars] when [c] is
         * typed, including `|...|` when `[start, end)` is already surrounded by `(...)`.
         */
        internal fun computeSelectionSurround(
            chars: CharSequence,
            start: Int,
            end: Int,
            c: Char,
        ): SurroundEdit? {
            if (c == '|' && start > 0 && end < chars.length && chars[start - 1] == '(' && chars[end] == ')') {
                return SurroundEdit("|", "|", start + 1, end + 1)
            }
            val closer = SURROUND_PAIRS[c] ?: return null
            return SurroundEdit(c.toString(), closer.toString(), start + 1, end + 1)
        }

        internal fun applySelectionSurround(
            document: com.intellij.openapi.editor.Document,
            start: Int,
            end: Int,
            c: Char,
        ): Pair<Int, Int>? {
            val edit = computeSelectionSurround(document.charsSequence, start, end, c) ?: return null
            document.insertString(end, edit.close)
            document.insertString(start, edit.open)
            return edit.newStart to edit.newEnd
        }

        /**
         * Returns true when typing [typedChar] at [offset] should advance the caret over an
         * already-present closing delimiter instead of inserting a duplicate character.
         */
        internal fun shouldOvertypeCloser(chars: CharSequence, offset: Int, typedChar: Char): Boolean {
            if (offset < 0 || offset >= chars.length) return false

            if (typedChar in CLOSING_BRACKETS && chars[offset] == typedChar) {
                return !isInsideCommentOrString(chars, offset)
            }

            if (typedChar == '|' &&
                offset + 1 < chars.length &&
                chars[offset] == '|' &&
                chars[offset + 1] == ')' &&
                (offset == 0 || chars[offset - 1] != '(')
            ) {
                return !isInsideCommentOrString(chars, offset)
            }

            if (typedChar == '"' && chars[offset] == '"') {
                // Overtype closing quote only when the quote at `offset` is the closing delimiter
                // of a string literal (not preceded by an unescaped backslash).
                if (isEscaped(chars, offset)) return false
                val tok = tokenCovering(chars, offset) ?: return false
                return tok.type == FStarTokenTypes.STRING && tok.end == offset + 1 && tok.start < offset
            }

            return false
        }

        /**
         * Given [chars] immediately AFTER [typedChar] was inserted at `offset - 1`, returns the
         * closing suffix to insert at [offset], or `null` if no auto-close should occur.
         */
        internal fun computeAutoCloseSuffix(chars: CharSequence, offset: Int, typedChar: Char): String? {
            if (offset <= 0 || offset > chars.length || chars[offset - 1] != typedChar) return null
            val nextChar = if (offset < chars.length) chars[offset] else null

            // Special F* pair: '(|' -> '|)' (or inserting '|' inside '()' -> '(||)')
            if (typedChar == '|') {
                if (offset >= 2 && chars[offset - 2] == '(') {
                    if (isInsideCommentOrString(chars, offset - 2)) return null
                    if (nextChar == ')') return "|"
                    if (shouldAutoCloseBefore(nextChar)) return "|)"
                }
                return null
            }

            val bracketCloser = AUTO_CLOSE_BRACKETS[typedChar]
            if (bracketCloser != null) {
                if (isInsideCommentOrString(chars, offset - 1)) return null
                if (!shouldAutoCloseBefore(nextChar)) return null
                return bracketCloser.toString()
            }

            if (typedChar == '"') {
                if (isEscaped(chars, offset - 1)) return null
                if (!shouldAutoCloseBefore(nextChar)) return null
                val tok = tokenCovering(chars, offset - 1) ?: return null
                // If inside a comment, don't auto-close.
                if (tok.type == FStarTokenTypes.LINE_COMMENT || tok.type == FStarTokenTypes.BLOCK_COMMENT) {
                    return null
                }
                // Auto-close only when this '"' starts a fresh string token at `offset - 1`
                // and is not already closed on the same line.
                if (tok.type == FStarTokenTypes.STRING && tok.start == offset - 1) {
                    val hasClosingQuote = tok.end > offset && chars[tok.end - 1] == '"'
                    if (!hasClosingQuote) {
                        return "\""
                    }
                }
                return null
            }

            return null
        }

        internal fun shouldAutoCloseBefore(nextChar: Char?): Boolean {
            if (nextChar == null) return true
            return nextChar.isWhitespace() ||
                nextChar == ')' || nextChar == '}' || nextChar == ']' ||
                nextChar == ',' || nextChar == ';' || nextChar == '.' ||
                nextChar == '|'
        }

        internal data class LexToken(val type: IElementType, val start: Int, val end: Int)

        internal fun tokenCovering(chars: CharSequence, offset: Int): LexToken? {
            if (offset < 0 || offset >= chars.length) return null
            val lexer = FStarLexer()
            lexer.start(chars, 0, chars.length, 0)
            while (lexer.tokenType != null) {
                val start = lexer.tokenStart
                val end = lexer.tokenEnd
                if (offset in start until end) {
                    return LexToken(lexer.tokenType!!, start, end)
                }
                if (start > offset) break
                lexer.advance()
            }
            return null
        }

        internal fun isInsideCommentOrString(chars: CharSequence, offset: Int): Boolean {
            val tok = tokenCovering(chars, offset) ?: return false
            return tok.type == FStarTokenTypes.LINE_COMMENT ||
                tok.type == FStarTokenTypes.BLOCK_COMMENT ||
                tok.type == FStarTokenTypes.STRING ||
                tok.type == FStarTokenTypes.CHAR
        }

        private fun isEscaped(chars: CharSequence, offset: Int): Boolean {
            var backslashes = 0
            var i = offset - 1
            while (i >= 0 && chars[i] == '\\') {
                backslashes++
                i--
            }
            return backslashes % 2 == 1
        }
    }
}
