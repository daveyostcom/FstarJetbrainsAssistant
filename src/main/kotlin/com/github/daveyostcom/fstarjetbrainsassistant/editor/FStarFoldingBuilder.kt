package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.lang.ASTNode
import com.intellij.lang.folding.FoldingBuilderEx
import com.intellij.lang.folding.FoldingDescriptor
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFile
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarLexer
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarTokenTypes

/**
 * Code folding for F* files (`.fst` / `.fsti`):
 * - Multi-line `(* ... *)` block comments (collapsed to `(* ... *)`).
 * - Multi-line top-level declarations (`let`, `val`, `type`, `assume`, `effect`, `instance`,
 *   `class`, `unfold`, etc.) from the end of their header line to the end of their body.
 */
class FStarFoldingBuilder : FoldingBuilderEx(), DumbAware {

    data class FoldRegion(
        val range: TextRange,
        val placeholder: String,
    )

    override fun buildFoldRegions(
        root: PsiElement,
        document: Document,
        quick: Boolean,
    ): Array<FoldingDescriptor> {
        if (root !is FStarFile) return FoldingDescriptor.EMPTY_ARRAY
        val regions = computeFoldRegions(document.charsSequence)
        val node = root.node
        return regions.map { region ->
            FoldingDescriptor(node, region.range, null, region.placeholder)
        }.toTypedArray()
    }

    override fun getPlaceholderText(node: ASTNode): String = "..."

    override fun isCollapsedByDefault(node: ASTNode): Boolean = false

    companion object {
        private val DECL_MODIFIERS = setOf(
            "private",
            "abstract",
            "unfold",
            "inline_for_extraction",
            "noeq",
            "unopteq",
            "opaque_to_smt",
            "ghost",
            "irreducible",
            "total",
            "reifiable",
            "reflectable",
            "noextract",
            "logic",
            "inline",
            "mutable",
        )

        private val DECL_KEYWORDS = setOf(
            "let",
            "val",
            "type",
            "assume",
            "effect",
            "layered_effect",
            "new_effect",
            "sub_effect",
            "instance",
            "class",
            "exception",
            "unfold",
        )

        private val TOP_LEVEL_BOUNDARY_KEYWORDS = setOf(
            "module",
            "open",
            "friend",
            "include",
        )

        private data class Token(
            val type: IElementType,
            val start: Int,
            val end: Int,
            val text: String,
        )

        internal fun computeFoldRegions(text: CharSequence): List<FoldRegion> {
            if (text.isEmpty()) return emptyList()

            val tokens = tokenize(text)
            val regions = mutableListOf<FoldRegion>()

            // 1. Multi-line block comments
            for (tok in tokens) {
                if (tok.type == FStarTokenTypes.BLOCK_COMMENT && tok.text.contains('\n')) {
                    regions.add(FoldRegion(TextRange(tok.start, tok.end), "(* ... *)"))
                }
            }

            // 2. Identify top-level boundaries and declarations starting at column 0
            data class TopLevelAnchor(val tokenIndex: Int, val isFoldableDecl: Boolean)

            val anchors = mutableListOf<TopLevelAnchor>()
            var parenDepth = 0
            var i = 0
            while (i < tokens.size) {
                val tok = tokens[i]
                if (tok.type == FStarTokenTypes.PUNCTUATION) {
                    when (tok.text) {
                        "(", "{", "[" -> parenDepth++
                        ")", "}", "]" -> if (parenDepth > 0) parenDepth--
                    }
                }

                if (parenDepth == 0 && isAtColumnZero(text, tok.start)) {
                    if (tok.type == FStarTokenTypes.IDENTIFIER) {
                        if (tok.text in DECL_KEYWORDS || tok.text in DECL_MODIFIERS) {
                            // Avoid duplicating anchor for `private let` — check if previous
                            // non-whitespace token on the same line was already a modifier.
                            if (!isPrecededOnSameLineByCode(tokens, i, text)) {
                                val hasDeclKeyword = hasDeclarationKeywordOnHeader(tokens, i)
                                if (hasDeclKeyword) {
                                    anchors.add(TopLevelAnchor(i, isFoldableDecl = true))
                                }
                            }
                        } else if (tok.text in TOP_LEVEL_BOUNDARY_KEYWORDS) {
                            anchors.add(TopLevelAnchor(i, isFoldableDecl = false))
                        }
                    } else if (tok.type == FStarTokenTypes.OPERATOR && tok.text == "#") {
                        // Directives like #push-options / #pop-options / #set-options
                        anchors.add(TopLevelAnchor(i, isFoldableDecl = false))
                    }
                }
                i++
            }

            // 3. For each foldable declaration anchor, compute [headerLineEnd, bodyEnd]
            for (aIdx in anchors.indices) {
                val anchor = anchors[aIdx]
                if (!anchor.isFoldableDecl) continue

                val startTok = tokens[anchor.tokenIndex]
                val nextAnchorTokIdx = if (aIdx + 1 < anchors.size) anchors[aIdx + 1].tokenIndex else tokens.size

                // Find the last non-whitespace, non-comment code token before the next top-level anchor.
                // This naturally excludes section banner comments belonging to the following declaration.
                var lastCodeIdx = nextAnchorTokIdx - 1
                while (lastCodeIdx >= anchor.tokenIndex) {
                    val t = tokens[lastCodeIdx].type
                    if (t != TokenType.WHITE_SPACE &&
                        t != FStarTokenTypes.LINE_COMMENT &&
                        t != FStarTokenTypes.BLOCK_COMMENT
                    ) {
                        break
                    }
                    lastCodeIdx--
                }
                if (lastCodeIdx <= anchor.tokenIndex) continue

                val bodyEnd = tokens[lastCodeIdx].end
                val headerLineEnd = findLineEnd(text, startTok.start)
                if (bodyEnd > headerLineEnd) {
                    // Fold from end of first line (inclusive of newline) through bodyEnd
                    regions.add(FoldRegion(TextRange(headerLineEnd, bodyEnd), " ..."))
                }
            }

            return regions.sortedBy { it.range.startOffset }
        }

        private fun tokenize(text: CharSequence): List<Token> {
            val lexer = FStarLexer()
            lexer.start(text, 0, text.length, 0)
            val result = mutableListOf<Token>()
            while (lexer.tokenType != null) {
                val s = lexer.tokenStart
                val e = lexer.tokenEnd
                result.add(Token(lexer.tokenType!!, s, e, text.subSequence(s, e).toString()))
                lexer.advance()
            }
            return result
        }

        private fun isAtColumnZero(text: CharSequence, offset: Int): Boolean {
            return offset == 0 || text[offset - 1] == '\n'
        }

        private fun isPrecededOnSameLineByCode(tokens: List<Token>, index: Int, text: CharSequence): Boolean {
            val lineStart = findLineStart(text, tokens[index].start)
            var j = index - 1
            while (j >= 0 && tokens[j].end > lineStart) {
                if (tokens[j].type != TokenType.WHITE_SPACE) return true
                j--
            }
            return false
        }

        private fun hasDeclarationKeywordOnHeader(tokens: List<Token>, startIndex: Int): Boolean {
            var j = startIndex
            var seen = 0
            while (j < tokens.size && seen < 6) {
                val tok = tokens[j]
                if (tok.type == TokenType.WHITE_SPACE) {
                    if (tok.text.contains('\n')) break
                    j++
                    continue
                }
                if (tok.type == FStarTokenTypes.IDENTIFIER) {
                    if (tok.text in DECL_KEYWORDS) return true
                    if (tok.text in DECL_MODIFIERS) {
                        seen++
                        j++
                        continue
                    }
                }
                break
            }
            return false
        }

        private fun findLineStart(text: CharSequence, offset: Int): Int {
            var i = offset
            while (i > 0 && text[i - 1] != '\n') i--
            return i
        }

        private fun findLineEnd(text: CharSequence, offset: Int): Int {
            var i = offset
            while (i < text.length && text[i] != '\n' && text[i] != '\r') i++
            return i
        }
    }
}
