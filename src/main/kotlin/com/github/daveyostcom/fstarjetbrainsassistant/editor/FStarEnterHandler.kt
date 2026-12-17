package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.codeInsight.editorActions.enter.EnterHandlerDelegate
import com.intellij.codeInsight.editorActions.enter.EnterHandlerDelegateAdapter
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiFile
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFileType
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarLexer
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarTokenTypes

/**
 * F*-aware indentation on Enter:
 * - Increases indentation by one level after trailing `=`, `->`, `then`, `else`, `with`, `by (`,
 *   `begin`, `do`, or `in`.
 * - Continues and aligns multi-line `(* ... *)` block comments with `* `.
 */
class FStarEnterHandler : EnterHandlerDelegateAdapter() {

    override fun postProcessEnter(
        file: PsiFile,
        editor: Editor,
        dataContext: DataContext,
    ): EnterHandlerDelegate.Result {
        if (file.fileType != FStarFileType) return EnterHandlerDelegate.Result.Continue

        val document = editor.document
        val caretOffset = editor.caretModel.offset
        val currentLine = document.getLineNumber(caretOffset)
        if (currentLine <= 0) return EnterHandlerDelegate.Result.Continue

        val prevLineStart = document.getLineStartOffset(currentLine - 1)
        val prevLineEnd = document.getLineEndOffset(currentLine - 1)
        val curLineStart = document.getLineStartOffset(currentLine)
        val chars = document.charsSequence

        val indentSize = editor.settings.getTabSize(file.project).coerceAtLeast(1)
        val indentUnit = if (editor.settings.isUseTabCharacter(file.project)) "\t" else " ".repeat(indentSize)

        val desiredPrefix = computeNextLinePrefix(
            documentText = chars,
            prevLineStart = prevLineStart,
            prevLineEnd = prevLineEnd,
            indentUnit = indentUnit,
        ) ?: return EnterHandlerDelegate.Result.Continue

        // Replace only whitespace between current line start and caret so trailing code stays intact.
        val existingPrefix = chars.subSequence(curLineStart, caretOffset)
        if (existingPrefix.any { it != ' ' && it != '\t' }) {
            return EnterHandlerDelegate.Result.Continue
        }

        document.replaceString(curLineStart, caretOffset, desiredPrefix)
        editor.caretModel.moveToOffset(curLineStart + desiredPrefix.length)
        return EnterHandlerDelegate.Result.Stop
    }

    companion object {
        private val INDENT_KEYWORDS = setOf("then", "else", "with", "begin", "do", "in")

        /**
         * Computes the prefix (leading indentation plus optional `* ` for block comments) for a
         * newly inserted line following `[prevLineStart, prevLineEnd)`. Returns `null` when
         * default indentation should be kept.
         */
        internal fun computeNextLinePrefix(
            documentText: CharSequence,
            prevLineStart: Int,
            prevLineEnd: Int,
            indentUnit: String = "  ",
        ): String? {
            if (prevLineStart < 0 || prevLineEnd < prevLineStart || prevLineEnd > documentText.length) {
                return null
            }

            val prevLine = documentText.subSequence(prevLineStart, prevLineEnd).toString()
            val baseIndent = prevLine.takeWhile { it == ' ' || it == '\t' }
            val trimmed = prevLine.trim()

            // 1. Block comment continuation: check if end of previous line is inside an open (* ... *)
            if (isInsideOpenBlockComment(documentText, prevLineEnd)) {
                return when {
                    trimmed.startsWith("(*") -> "$baseIndent * "
                    trimmed.startsWith("*") -> "$baseIndent* "
                    else -> null
                }
            }

            // 2. Strip trailing // line comment and check trailing F* indent triggers
            val codeOnly = stripTrailingLineComment(prevLine).trimEnd()
            if (codeOnly.isEmpty()) return null

            if (shouldIndentAfterCodeLine(codeOnly)) {
                return baseIndent + indentUnit
            }

            return null
        }

        internal fun shouldIndentAfterCodeLine(trimmedEndCode: String): Boolean {
            if (trimmedEndCode.isEmpty()) return false

            // Trailing 'by (' or any open '(' at end of line (excluding '(*' already handled)
            if (trimmedEndCode.endsWith("by (") || trimmedEndCode.endsWith("by(")) {
                return true
            }

            // Trailing '->'
            if (trimmedEndCode.endsWith("->")) {
                return true
            }

            // Trailing '=' (not '==', '<=', '>=', '!=', '<>', ':=', '/=')
            if (trimmedEndCode.endsWith("=")) {
                val prev = if (trimmedEndCode.length >= 2) trimmedEndCode[trimmedEndCode.length - 2] else ' '
                if (prev !in setOf('=', '<', '>', '!', ':', '/')) {
                    return true
                }
            }

            // Trailing keyword: then, else, with, begin, do, in
            val lastWord = extractTrailingWord(trimmedEndCode)
            if (lastWord != null && lastWord in INDENT_KEYWORDS) {
                return true
            }

            return false
        }

        private fun extractTrailingWord(s: String): String? {
            var end = s.length
            while (end > 0 && s[end - 1].isWhitespace()) end--
            var start = end
            while (start > 0 && (s[start - 1].isLetterOrDigit() || s[start - 1] == '_' || s[start - 1] == '\'')) {
                start--
            }
            if (start == end) return null
            return s.substring(start, end)
        }

        private fun stripTrailingLineComment(line: String): String {
            val lexer = FStarLexer()
            lexer.start(line, 0, line.length, 0)
            while (lexer.tokenType != null) {
                if (lexer.tokenType == FStarTokenTypes.LINE_COMMENT) {
                    return line.substring(0, lexer.tokenStart)
                }
                lexer.advance()
            }
            return line
        }

        private fun isInsideOpenBlockComment(text: CharSequence, offset: Int): Boolean {
            if (offset <= 0 || offset > text.length) return false
            val lexer = FStarLexer()
            lexer.start(text, 0, offset, 0)
            while (lexer.tokenType != null) {
                val type = lexer.tokenType
                val start = lexer.tokenStart
                val end = lexer.tokenEnd
                if (type == FStarTokenTypes.BLOCK_COMMENT && end == offset) {
                    val content = text.subSequence(start, end)
                    // Count nested (* and *) inside this token to see if it is still open at `offset`
                    var depth = 0
                    var i = 0
                    while (i < content.length) {
                        if (content[i] == '(' && i + 1 < content.length && content[i + 1] == '*') {
                            depth++
                            i += 2
                        } else if (content[i] == '*' && i + 1 < content.length && content[i + 1] == ')') {
                            depth--
                            i += 2
                        } else {
                            i++
                        }
                    }
                    return depth > 0
                }
                lexer.advance()
            }
            return false
        }
    }
}
