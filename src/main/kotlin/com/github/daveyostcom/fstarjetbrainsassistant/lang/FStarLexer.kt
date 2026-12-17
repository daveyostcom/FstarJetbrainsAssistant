package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.lexer.LexerBase
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType

/**
 * Lightweight stateless tokenizer for F* (`.fst` / `.fsti`) PSI trees.
 *
 * Syntax highlighting continues to be provided by the bundled TextMate grammar
 * (`TextMateEditorHighlighterProvider` + `TextMateSyntaxHighlighterFactory`), while this lexer
 * gives IntelliJ/Rider real per-token `LeafPsiElement` and `PsiWhiteSpace` nodes. Distinct PSI
 * tokens are required by `EditorMouseHoverPopupManager` (`HoverPopupContext.compareTo`) so moving
 * the mouse directly from one symbol to another updates the LSP hover popup instead of keeping the
 * previous symbol's popup open.
 */
class FStarLexer : LexerBase() {
    private var buffer: CharSequence = ""
    private var endOffset: Int = 0
    private var tokenStart: Int = 0
    private var tokenEnd: Int = 0
    private var tokenType: IElementType? = null

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        this.buffer = buffer
        this.endOffset = endOffset
        this.tokenStart = startOffset
        this.tokenEnd = startOffset
        this.tokenType = null
        advance()
    }

    override fun getState(): Int = 0

    override fun getTokenType(): IElementType? = tokenType

    override fun getTokenStart(): Int = tokenStart

    override fun getTokenEnd(): Int = tokenEnd

    override fun getBufferSequence(): CharSequence = buffer

    override fun getBufferEnd(): Int = endOffset

    override fun advance() {
        tokenStart = tokenEnd
        if (tokenStart >= endOffset) {
            tokenType = null
            return
        }

        val ch = buffer[tokenStart]

        // 1. Whitespace -> TokenType.WHITE_SPACE (becomes PsiWhiteSpace)
        if (isWhitespace(ch)) {
            var pos = tokenStart + 1
            while (pos < endOffset && isWhitespace(buffer[pos])) {
                pos++
            }
            tokenEnd = pos
            tokenType = TokenType.WHITE_SPACE
            return
        }

        // 2. Line comment: // ... to end of line
        if (ch == '/' && tokenStart + 1 < endOffset && buffer[tokenStart + 1] == '/') {
            var pos = tokenStart + 2
            while (pos < endOffset && buffer[pos] != '\n' && buffer[pos] != '\r') {
                pos++
            }
            tokenEnd = pos
            tokenType = FStarTokenTypes.LINE_COMMENT
            return
        }

        // 3. Nested block comment: (* ... *)
        if (ch == '(' && tokenStart + 1 < endOffset && buffer[tokenStart + 1] == '*') {
            var pos = tokenStart + 2
            var depth = 1
            while (pos < endOffset && depth > 0) {
                if (buffer[pos] == '(' && pos + 1 < endOffset && buffer[pos + 1] == '*') {
                    depth++
                    pos += 2
                } else if (buffer[pos] == '*' && pos + 1 < endOffset && buffer[pos + 1] == ')') {
                    depth--
                    pos += 2
                } else {
                    pos++
                }
            }
            tokenEnd = pos
            tokenType = FStarTokenTypes.BLOCK_COMMENT
            return
        }

        // 4. String literal: "..."
        if (ch == '"') {
            var pos = tokenStart + 1
            while (pos < endOffset) {
                val c = buffer[pos]
                if (c == '\\' && pos + 1 < endOffset) {
                    pos += 2
                } else if (c == '"') {
                    pos++
                    break
                } else {
                    pos++
                }
            }
            tokenEnd = pos
            tokenType = FStarTokenTypes.STRING
            return
        }

        // 5. Character literal ('a', '\n', '\x41') vs F* type variable ('a, 'elem)
        if (ch == '\'') {
            val charEnd = matchCharLiteralEnd(tokenStart)
            if (charEnd > tokenStart) {
                tokenEnd = charEnd
                tokenType = FStarTokenTypes.CHAR
                return
            }
            if (tokenStart + 1 < endOffset && isIdentStart(buffer[tokenStart + 1])) {
                var pos = tokenStart + 2
                while (pos < endOffset && isIdentPart(buffer[pos])) {
                    pos++
                }
                tokenEnd = pos
                tokenType = FStarTokenTypes.IDENTIFIER
                return
            }
            tokenEnd = tokenStart + 1
            tokenType = FStarTokenTypes.OPERATOR
            return
        }

        // 6. Identifier or keyword (`.` is intentionally excluded so qualified segments are separate tokens)
        if (isIdentStart(ch)) {
            var pos = tokenStart + 1
            while (pos < endOffset && isIdentPart(buffer[pos])) {
                pos++
            }
            tokenEnd = pos
            tokenType = FStarTokenTypes.IDENTIFIER
            return
        }

        // 7. Numeric literal (decimal, 0x hex, 0o octal, 0b binary, optional machine-int suffix)
        if (ch in '0'..'9') {
            var pos = tokenStart + 1
            if (ch == '0' && pos < endOffset && buffer[pos] in "xXoObB") {
                pos++
                while (pos < endOffset && isRadixDigitOrUnderscore(buffer[pos])) {
                    pos++
                }
            } else {
                while (pos < endOffset && (buffer[pos] in '0'..'9' || buffer[pos] == '_')) {
                    pos++
                }
            }
            while (pos < endOffset && buffer[pos] in "uUyYsSlLzZ") {
                pos++
            }
            tokenEnd = pos
            tokenType = FStarTokenTypes.NUMBER
            return
        }

        // 8. Delimiters / punctuation (single character so adjacent delimiters stay distinct)
        if (isPunctuation(ch)) {
            tokenEnd = tokenStart + 1
            tokenType = FStarTokenTypes.PUNCTUATION
            return
        }

        // 9. Multi-character symbolic operators (stopping before // or (* comment starts)
        if (isOperatorChar(ch)) {
            var pos = tokenStart + 1
            while (pos < endOffset && isOperatorChar(buffer[pos])) {
                if (buffer[pos] == '/' && pos + 1 < endOffset && buffer[pos + 1] == '/') {
                    break
                }
                pos++
            }
            tokenEnd = pos
            tokenType = FStarTokenTypes.OPERATOR
            return
        }

        // 10. Fallback for any remaining Unicode symbol (e.g. ∀, ∃, λ, →, ∧, ∨)
        tokenEnd = tokenStart + 1
        tokenType = FStarTokenTypes.OPERATOR
    }

    private fun matchCharLiteralEnd(start: Int): Int {
        val next = start + 1
        if (next >= endOffset) return -1
        val c = buffer[next]
        if (c == '\n' || c == '\r' || c == '\'') return -1
        if (c == '\\') {
            var pos = next + 1
            if (pos >= endOffset) return -1
            // Handle \n, \t, \\, \', \xNN, \uNNNN, \NNN
            val esc = buffer[pos]
            pos++
            if (esc == 'x' || esc == 'u' || esc == 'U' || esc in '0'..'9') {
                while (pos < endOffset && buffer[pos] != '\'' && buffer[pos] != '\n' && buffer[pos] != '\r' && pos - next <= 10) {
                    pos++
                }
            }
            return if (pos < endOffset && buffer[pos] == '\'') pos + 1 else -1
        }
        return if (next + 1 < endOffset && buffer[next + 1] == '\'') next + 2 else -1
    }

    private fun isWhitespace(ch: Char): Boolean = ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\u000C'

    private fun isIdentStart(ch: Char): Boolean =
        (ch in 'a'..'z') || (ch in 'A'..'Z') || ch == '_' || Character.isLetter(ch)

    private fun isIdentPart(ch: Char): Boolean =
        isIdentStart(ch) || (ch in '0'..'9') || ch == '\''

    private fun isRadixDigitOrUnderscore(ch: Char): Boolean =
        (ch in '0'..'9') || (ch in 'a'..'f') || (ch in 'A'..'F') || ch == '_'

    private fun isPunctuation(ch: Char): Boolean =
        ch == '(' || ch == ')' || ch == '{' || ch == '}' || ch == '[' || ch == ']' ||
            ch == ',' || ch == ';' || ch == '.'

    private fun isOperatorChar(ch: Char): Boolean =
        ch in "+-*/%=<>!&|^~?:@#$\\`"
}
