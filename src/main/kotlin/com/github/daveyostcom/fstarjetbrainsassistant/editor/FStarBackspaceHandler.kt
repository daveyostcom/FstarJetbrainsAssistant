package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.codeInsight.editorActions.BackspaceHandlerDelegate
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiFile
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFileType

/**
 * Deletes the matching closing delimiter when Backspace removes the opening half of an empty
 * F* pair: `()`, `{}`, `[]`, `""`, `(||)`, or `(| |)`.
 */
class FStarBackspaceHandler : BackspaceHandlerDelegate() {

    override fun beforeCharDeleted(c: Char, file: PsiFile, editor: Editor) {
        // Stateless: all context is inspected cleanly in charDeleted().
    }

    override fun charDeleted(c: Char, file: PsiFile, editor: Editor): Boolean {
        if (file.fileType != FStarFileType) return false

        val document = editor.document
        val offset = editor.caretModel.offset
        val deleteCount = computeMatchingCloserLength(document.charsSequence, offset, c)
        if (deleteCount <= 0) return false

        document.deleteString(offset, offset + deleteCount)
        return true
    }

    companion object {
        private val SIMPLE_PAIRS = mapOf(
            '(' to ')',
            '{' to '}',
            '[' to ']',
            '"' to '"',
        )

        /**
         * Given [chars] immediately AFTER [deletedChar] was removed at [offset], returns the
         * number of characters starting at [offset] that should also be deleted.
         */
        internal fun computeMatchingCloserLength(
            chars: CharSequence,
            offset: Int,
            deletedChar: Char,
        ): Int {
            if (offset < 0 || offset >= chars.length) return 0

            val expectedCloser = SIMPLE_PAIRS[deletedChar]
            if (expectedCloser != null && chars[offset] == expectedCloser) {
                return 1
            }

            // Backspace deleted '|' right after '(' in '(||)' or '(| |)'
            if (deletedChar == '|' && offset > 0 && chars[offset - 1] == '(') {
                if (offset + 1 < chars.length && chars[offset] == '|' && chars[offset + 1] == ')') {
                    return 1
                }
                if (offset + 2 < chars.length &&
                    chars[offset] == ' ' &&
                    chars[offset + 1] == '|' &&
                    chars[offset + 2] == ')'
                ) {
                    return 2
                }
            }

            // Backspace deleted the first space in '(|  |)' -> collapse matching trailing space
            if (deletedChar == ' ' &&
                offset >= 2 &&
                chars[offset - 2] == '(' &&
                chars[offset - 1] == '|' &&
                offset + 2 < chars.length &&
                chars[offset] == ' ' &&
                chars[offset + 1] == '|' &&
                chars[offset + 2] == ')'
            ) {
                return 1
            }

            return 0
        }
    }
}
