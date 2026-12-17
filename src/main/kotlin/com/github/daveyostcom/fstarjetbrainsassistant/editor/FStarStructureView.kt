package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.icons.AllIcons
import com.intellij.ide.projectView.PresentationData
import com.intellij.ide.structureView.StructureViewBuilder
import com.intellij.ide.structureView.StructureViewModel
import com.intellij.ide.structureView.StructureViewModelBase
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.ide.util.treeView.smartTree.SortableTreeElement
import com.intellij.ide.util.treeView.smartTree.Sorter
import com.intellij.ide.util.treeView.smartTree.TreeElement
import com.intellij.lang.PsiStructureViewFactory
import com.intellij.navigation.ItemPresentation
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.psi.PsiFile
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFile
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarLexer
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarTokenTypes
import javax.swing.Icon

enum class FStarDeclarationKind(val label: String) {
    MODULE("module"),
    OPEN("open"),
    VAL("val"),
    LET("let"),
    TYPE("type"),
    ASSUME("assume"),
    EFFECT("effect"),
    CLASS("class"),
    INSTANCE("instance"),
    EXCEPTION("exception"),
}

data class FStarDeclaration(
    val kind: FStarDeclarationKind,
    val name: String,
    val offset: Int,
    val line: Int,
    val detail: String? = null,
)

/**
 * Scans an F* source/interface buffer using [FStarLexer] to extract top-level declarations
 * for Rider's Structure tool window and `Cmd+F12` File Structure popup.
 */
object FStarDeclarationScanner {

    private val MODIFIERS = setOf(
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

    private data class Tok(val type: IElementType, val start: Int, val end: Int, val text: String)

    fun scan(text: CharSequence): List<FStarDeclaration> {
        if (text.isEmpty()) return emptyList()

        val tokens = tokenize(text)
        val lineStarts = computeLineStarts(text)
        val result = mutableListOf<FStarDeclaration>()

        var parenDepth = 0
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.type == FStarTokenTypes.PUNCTUATION) {
                when (tok.text) {
                    "(", "{", "[" -> parenDepth++
                    ")", "}", "]" -> if (parenDepth > 0) parenDepth--
                }
                i++
                continue
            }

            if (parenDepth != 0 || !isAtColumnZero(text, tok.start) || tok.type != FStarTokenTypes.IDENTIFIER) {
                i++
                continue
            }

            // Collect leading modifiers on the same top-level declaration
            val modifiers = mutableListOf<String>()
            var cursor = i
            while (cursor < tokens.size) {
                val t = tokens[cursor]
                if (t.type == TokenType.WHITE_SPACE || t.type == FStarTokenTypes.LINE_COMMENT || t.type == FStarTokenTypes.BLOCK_COMMENT) {
                    cursor++
                    continue
                }
                if (t.type == FStarTokenTypes.IDENTIFIER && t.text in MODIFIERS) {
                    modifiers.add(t.text)
                    cursor++
                    continue
                }
                break
            }

            if (cursor >= tokens.size || tokens[cursor].type != FStarTokenTypes.IDENTIFIER) {
                i++
                continue
            }

            val kw = tokens[cursor].text
            val parsed = when (kw) {
                "module" -> parseQualifiedDecl(tokens, cursor + 1, FStarDeclarationKind.MODULE, modifiers, lineStarts)
                "open" -> parseQualifiedDecl(tokens, cursor + 1, FStarDeclarationKind.OPEN, modifiers, lineStarts)
                "val" -> parseNamedDecl(tokens, cursor + 1, FStarDeclarationKind.VAL, modifiers, lineStarts)
                "let" -> parseLetDecl(tokens, cursor + 1, modifiers, lineStarts)
                "type" -> parseNamedDecl(tokens, cursor + 1, FStarDeclarationKind.TYPE, modifiers, lineStarts)
                "assume" -> parseAssumeDecl(tokens, cursor + 1, modifiers, lineStarts)
                "effect", "layered_effect", "new_effect" -> {
                    val detailMods = if (kw == "effect") modifiers else modifiers + kw
                    parseNamedDecl(tokens, cursor + 1, FStarDeclarationKind.EFFECT, detailMods, lineStarts)
                }
                "class" -> parseNamedDecl(tokens, cursor + 1, FStarDeclarationKind.CLASS, modifiers, lineStarts)
                "instance" -> parseNamedDecl(tokens, cursor + 1, FStarDeclarationKind.INSTANCE, modifiers, lineStarts)
                "exception" -> parseNamedDecl(tokens, cursor + 1, FStarDeclarationKind.EXCEPTION, modifiers, lineStarts)
                else -> null
            }

            if (parsed != null) {
                result.add(parsed.first)
                i = parsed.second
            } else {
                i++
            }
        }

        return result
    }

    private fun parseQualifiedDecl(
        tokens: List<Tok>,
        startIdx: Int,
        kind: FStarDeclarationKind,
        modifiers: List<String>,
        lineStarts: IntArray,
    ): Pair<FStarDeclaration, Int>? {
        var idx = skipTrivia(tokens, startIdx)
        if (idx >= tokens.size || tokens[idx].type != FStarTokenTypes.IDENTIFIER) return null

        val nameStartOffset = tokens[idx].start
        val sb = StringBuilder(tokens[idx].text)
        idx++
        while (idx + 1 < tokens.size &&
            tokens[idx].type == FStarTokenTypes.PUNCTUATION &&
            tokens[idx].text == "." &&
            tokens[idx + 1].type == FStarTokenTypes.IDENTIFIER
        ) {
            sb.append('.').append(tokens[idx + 1].text)
            idx += 2
        }

        val detail = modifiers.takeIf { it.isNotEmpty() }?.joinToString(" ")
        val decl = FStarDeclaration(
            kind = kind,
            name = sb.toString(),
            offset = nameStartOffset,
            line = lineNumberForOffset(lineStarts, nameStartOffset),
            detail = detail,
        )
        return decl to idx
    }

    private fun parseLetDecl(
        tokens: List<Tok>,
        startIdx: Int,
        modifiers: List<String>,
        lineStarts: IntArray,
    ): Pair<FStarDeclaration, Int>? {
        var idx = skipTrivia(tokens, startIdx)
        val extra = modifiers.toMutableList()
        if (idx < tokens.size && tokens[idx].type == FStarTokenTypes.IDENTIFIER && tokens[idx].text == "rec") {
            extra.add("rec")
            idx = skipTrivia(tokens, idx + 1)
        }
        return parseNamedDecl(tokens, idx, FStarDeclarationKind.LET, extra, lineStarts)
    }

    private fun parseAssumeDecl(
        tokens: List<Tok>,
        startIdx: Int,
        modifiers: List<String>,
        lineStarts: IntArray,
    ): Pair<FStarDeclaration, Int>? {
        var idx = skipTrivia(tokens, startIdx)
        if (idx < tokens.size && tokens[idx].type == FStarTokenTypes.IDENTIFIER && tokens[idx].text == "val") {
            idx = skipTrivia(tokens, idx + 1)
        }
        return parseNamedDecl(tokens, idx, FStarDeclarationKind.ASSUME, modifiers, lineStarts)
    }

    private fun parseNamedDecl(
        tokens: List<Tok>,
        startIdx: Int,
        kind: FStarDeclarationKind,
        modifiers: List<String>,
        lineStarts: IntArray,
    ): Pair<FStarDeclaration, Int>? {
        val idx = skipTrivia(tokens, startIdx)
        if (idx >= tokens.size) return null

        val tok = tokens[idx]
        if (tok.type == FStarTokenTypes.IDENTIFIER) {
            val detail = modifiers.takeIf { it.isNotEmpty() }?.joinToString(" ")
            val decl = FStarDeclaration(
                kind = kind,
                name = tok.text,
                offset = tok.start,
                line = lineNumberForOffset(lineStarts, tok.start),
                detail = detail,
            )
            return decl to (idx + 1)
        }

        // Support parenthesized operator declarations like `let ( + ) x y = ...`
        if (tok.type == FStarTokenTypes.PUNCTUATION && tok.text == "(") {
            val opIdx = skipTrivia(tokens, idx + 1)
            if (opIdx < tokens.size && tokens[opIdx].type == FStarTokenTypes.OPERATOR) {
                val closeIdx = skipTrivia(tokens, opIdx + 1)
                if (closeIdx < tokens.size && tokens[closeIdx].type == FStarTokenTypes.PUNCTUATION && tokens[closeIdx].text == ")") {
                    val detail = modifiers.takeIf { it.isNotEmpty() }?.joinToString(" ")
                    val decl = FStarDeclaration(
                        kind = kind,
                        name = "(${tokens[opIdx].text})",
                        offset = tok.start,
                        line = lineNumberForOffset(lineStarts, tok.start),
                        detail = detail,
                    )
                    return decl to (closeIdx + 1)
                }
            }
        }

        return null
    }

    private fun skipTrivia(tokens: List<Tok>, start: Int): Int {
        var idx = start
        while (idx < tokens.size) {
            val t = tokens[idx].type
            if (t == TokenType.WHITE_SPACE || t == FStarTokenTypes.LINE_COMMENT || t == FStarTokenTypes.BLOCK_COMMENT) {
                idx++
            } else {
                break
            }
        }
        return idx
    }

    private fun tokenize(text: CharSequence): List<Tok> {
        val lexer = FStarLexer()
        lexer.start(text, 0, text.length, 0)
        val list = mutableListOf<Tok>()
        while (lexer.tokenType != null) {
            val s = lexer.tokenStart
            val e = lexer.tokenEnd
            list.add(Tok(lexer.tokenType!!, s, e, text.subSequence(s, e).toString()))
            lexer.advance()
        }
        return list
    }

    private fun isAtColumnZero(text: CharSequence, offset: Int): Boolean =
        offset == 0 || text[offset - 1] == '\n'

    private fun computeLineStarts(text: CharSequence): IntArray {
        val starts = ArrayList<Int>(64)
        starts.add(0)
        for (i in 0 until text.length) {
            if (text[i] == '\n') {
                starts.add(i + 1)
            }
        }
        return starts.toIntArray()
    }

    private fun lineNumberForOffset(lineStarts: IntArray, offset: Int): Int {
        var lo = 0
        var hi = lineStarts.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lineStarts[mid] <= offset) {
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return (hi + 1).coerceAtLeast(1)
    }
}

class FStarStructureViewFactory : PsiStructureViewFactory {
    override fun getStructureViewBuilder(psiFile: PsiFile): StructureViewBuilder? {
        if (psiFile !is FStarFile) return null
        return object : TreeBasedStructureViewBuilder() {
            override fun createStructureViewModel(editor: Editor?): StructureViewModel {
                return FStarStructureViewModel(psiFile, editor)
            }
        }
    }
}

class FStarStructureViewModel(
    psiFile: PsiFile,
    editor: Editor?,
) : StructureViewModelBase(psiFile, editor, FStarFileStructureViewElement(psiFile)),
    StructureViewModel.ElementInfoProvider {

    override fun getSorters(): Array<Sorter> = arrayOf(Sorter.ALPHA_SORTER)

    override fun isAlwaysShowsPlus(element: StructureViewTreeElement): Boolean = false

    override fun isAlwaysLeaf(element: StructureViewTreeElement): Boolean =
        element is FStarDeclarationStructureViewElement
}

class FStarFileStructureViewElement(
    private val file: PsiFile,
) : StructureViewTreeElement {

    override fun getValue(): Any = file

    override fun getPresentation(): ItemPresentation =
        PresentationData(file.name, null, file.getIcon(0), null)

    override fun getChildren(): Array<TreeElement> {
        val declarations = FStarDeclarationScanner.scan(file.text)
        return declarations.map { FStarDeclarationStructureViewElement(file, it) }.toTypedArray()
    }

    override fun navigate(requestFocus: Boolean) {
        val vf = file.virtualFile ?: return
        OpenFileDescriptor(file.project, vf, 0).navigate(requestFocus)
    }

    override fun canNavigate(): Boolean = file.virtualFile != null

    override fun canNavigateToSource(): Boolean = canNavigate()
}

class FStarDeclarationStructureViewElement(
    private val file: PsiFile,
    val declaration: FStarDeclaration,
) : StructureViewTreeElement, SortableTreeElement {

    override fun getValue(): Any = declaration

    override fun getAlphaSortKey(): String = declaration.name

    override fun getPresentation(): ItemPresentation {
        val location = buildString {
            append(declaration.kind.label)
            if (!declaration.detail.isNullOrEmpty()) {
                append(" (").append(declaration.detail).append(")")
            }
        }
        return PresentationData(declaration.name, location, iconFor(declaration.kind), null)
    }

    override fun getChildren(): Array<TreeElement> = TreeElement.EMPTY_ARRAY

    override fun navigate(requestFocus: Boolean) {
        val vf = file.virtualFile ?: return
        OpenFileDescriptor(file.project, vf, declaration.offset).navigate(requestFocus)
    }

    override fun canNavigate(): Boolean = file.virtualFile != null

    override fun canNavigateToSource(): Boolean = canNavigate()

    companion object {
        private fun iconFor(kind: FStarDeclarationKind): Icon = when (kind) {
            FStarDeclarationKind.MODULE -> AllIcons.Nodes.Module
            FStarDeclarationKind.OPEN -> AllIcons.Nodes.Package
            FStarDeclarationKind.VAL -> AllIcons.Nodes.AbstractMethod
            FStarDeclarationKind.LET -> AllIcons.Nodes.Function
            FStarDeclarationKind.TYPE -> AllIcons.Nodes.Type
            FStarDeclarationKind.ASSUME -> AllIcons.Nodes.AbstractClass
            FStarDeclarationKind.EFFECT -> AllIcons.Nodes.Interface
            FStarDeclarationKind.CLASS -> AllIcons.Nodes.Class
            FStarDeclarationKind.INSTANCE -> AllIcons.Nodes.AnonymousClass
            FStarDeclarationKind.EXCEPTION -> AllIcons.Nodes.ExceptionClass
        }
    }
}
