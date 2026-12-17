package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.testFramework.ParsingTestCase
import org.jetbrains.plugins.textmate.TextMateFileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class FStarLexerTest {

    private data class Tok(val type: IElementType, val text: String, val start: Int, val end: Int)

    private fun tokenize(input: String, startOffset: Int = 0, endOffset: Int = input.length): List<Tok> {
        val lexer = FStarLexer()
        lexer.start(input, startOffset, endOffset, 0)
        val tokens = mutableListOf<Tok>()
        var expectedStart = startOffset
        while (lexer.tokenType != null) {
            val s = lexer.tokenStart
            val e = lexer.tokenEnd
            assertEquals("Tokens must be contiguous without gaps", expectedStart, s)
            assertTrue("Token must advance lexer (s=$s, e=$e)", e > s)
            assertEquals("Stateless lexer must always report state 0", 0, lexer.state)
            tokens.add(Tok(lexer.tokenType!!, input.substring(s, e), s, e))
            expectedStart = e
            lexer.advance()
        }
        assertEquals("Lexer must consume through endOffset", endOffset, expectedStart)
        return tokens
    }

    @Test
    fun `tokenizes Playground identifiers, operators, punctuation, and whitespace distinctly`() {
        val line = "let list_append_length (#a:Type) (xs ys:list a) : Lemma (length (append xs ys) == length xs + length ys)"
        val tokens = tokenize(line)
        val identifiers = tokens.filter { it.type == FStarTokenTypes.IDENTIFIER }.map { it.text }
        assertEquals(
            listOf(
                "let",
                "list_append_length",
                "a",
                "Type",
                "xs",
                "ys",
                "list",
                "a",
                "Lemma",
                "length",
                "append",
                "xs",
                "ys",
                "length",
                "xs",
                "length",
                "ys",
            ),
            identifiers,
        )
        assertTrue(tokens.any { it.type == TokenType.WHITE_SPACE })
        assertTrue(tokens.any { it.type == FStarTokenTypes.OPERATOR && it.text == "==" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.OPERATOR && it.text == "#" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.PUNCTUATION && it.text == "(" })
    }

    @Test
    fun `splits qualified module names so each segment is its own hover target`() {
        val tokens = tokenize("FStar.List.Tot.append")
        assertEquals(
            listOf(
                FStarTokenTypes.IDENTIFIER to "FStar",
                FStarTokenTypes.PUNCTUATION to ".",
                FStarTokenTypes.IDENTIFIER to "List",
                FStarTokenTypes.PUNCTUATION to ".",
                FStarTokenTypes.IDENTIFIER to "Tot",
                FStarTokenTypes.PUNCTUATION to ".",
                FStarTokenTypes.IDENTIFIER to "append",
            ),
            tokens.map { it.type to it.text },
        )
    }

    @Test
    fun `handles nested block comments, line comments, strings, chars, type variables, and unterminated inputs`() {
        val sample = """
            (* outer (* nested *) outer *)
            // line comment
            let f ('a:Type) (c:char) = 'x', '\n', "hello \"world\"", 0xfful, x' + y
        """.trimIndent()
        val tokens = tokenize(sample)

        assertEquals(FStarTokenTypes.BLOCK_COMMENT, tokens[0].type)
        assertEquals("(* outer (* nested *) outer *)", tokens[0].text)
        assertTrue(tokens.any { it.type == FStarTokenTypes.LINE_COMMENT && it.text == "// line comment" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.IDENTIFIER && it.text == "'a" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.CHAR && it.text == "'x'" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.CHAR && it.text == "'\\n'" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.STRING && it.text == "\"hello \\\"world\\\"\"" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.NUMBER && it.text == "0xfful" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.IDENTIFIER && it.text == "x'" })

        // Edge cases: unterminated block comment, unterminated string, dangling quote, Unicode math symbols, subrange
        val unterminatedComment = tokenize("(* never closed")
        assertEquals(listOf(FStarTokenTypes.BLOCK_COMMENT to "(* never closed"), unterminatedComment.map { it.type to it.text })

        val unterminatedString = tokenize("\"never closed\\")
        assertEquals(listOf(FStarTokenTypes.STRING to "\"never closed\\"), unterminatedString.map { it.type to it.text })

        val unicodeAndQuote = tokenize("∀ α → '")
        assertEquals(
            listOf(
                FStarTokenTypes.OPERATOR to "∀",
                TokenType.WHITE_SPACE to " ",
                FStarTokenTypes.IDENTIFIER to "α",
                TokenType.WHITE_SPACE to " ",
                FStarTokenTypes.OPERATOR to "→",
                TokenType.WHITE_SPACE to " ",
                FStarTokenTypes.OPERATOR to "'",
            ),
            unicodeAndQuote.map { it.type to it.text },
        )

        val subRange = tokenize("let foo = bar", startOffset = 4, endOffset = 7)
        assertEquals(listOf(FStarTokenTypes.IDENTIFIER to "foo"), subRange.map { it.type to it.text })
    }

    @Test
    fun `tokenizes full examples Playground fst cleanly without gaps`() {
        val playground = Path.of("examples/Playground.fst")
        assertTrue("Expected examples/Playground.fst to exist", Files.isRegularFile(playground))
        val text = Files.readString(playground, StandardCharsets.UTF_8)
        val tokens = tokenize(text)
        assertTrue("Expected > 200 tokens in Playground.fst, got ${tokens.size}", tokens.size > 200)
        assertTrue(tokens.any { it.type == FStarTokenTypes.IDENTIFIER && it.text == "append_length" })
        assertTrue(tokens.any { it.type == FStarTokenTypes.IDENTIFIER && it.text == "tactic_demo" })
    }
}

/**
 * Verifies inside IntelliJ's [ParsingTestCase] that:
 * 1. `TextMateFileType` will NOT replace [FStarFileType] at runtime (preventing `EmptyLexer`
 *    from collapsing the entire file into a single PSI leaf).
 * 2. [FStarParserDefinition] parses `.fst` into a real [FStarFile] whose `findElementAt(offset)`
 *    returns distinct leaf elements per symbol and `PsiWhiteSpace` nodes between them (which
 *    `EditorMouseHoverPopupManager` / `HoverPopupContext.compareTo` uses to refresh hover popups
 *    when moving directly from one symbol to another).
 */
class FStarPsiHoverContextTest : ParsingTestCase("", "fst", FStarParserDefinition()) {

    override fun getTestDataPath(): String = "examples"

    fun testTextMateDoesNotHijackAndParserProducesDistinctPsiLeavesPerSymbol() {
        val method = TextMateFileType::class.java.getDeclaredMethod(
            "isTypeShouldBeReplacedByTextMateType",
            com.intellij.openapi.fileTypes.FileType::class.java,
        )
        method.isAccessible = true
        val replaced = method.invoke(null, FStarFileType) as Boolean
        assertFalse(
            "TextMateFileType must NOT replace FStarFileType (would collapse PSI into EmptyLexer single leaf)",
            replaced,
        )

        val source = """
            module Playground
            open FStar.List.Tot
            let list_append_length (#a:Type) (xs ys:list a)
              : Lemma (length (append xs ys) == length xs + length ys)
              = append_length xs ys
        """.trimIndent()

        val psiFile = createPsiFile("Playground", source)
        assertTrue("Expected FStarFile PSI root, got ${psiFile.javaClass.name}", psiFile is FStarFile)
        assertEquals(FStarFileType, psiFile.fileType)
        assertEquals(FStarLanguage, psiFile.language)

        val lengthOffset = source.indexOf("length (append")
        val appendOffset = source.indexOf("append xs")
        val spaceBetweenOffset = source.indexOf(" (append")
        val appendLengthOffset = source.indexOf("append_length xs")
        val listModOffset = source.indexOf("List.Tot")
        val totModOffset = source.indexOf("Tot\n")

        val lengthElem = psiFile.findElementAt(lengthOffset)
        val lengthMidElem = psiFile.findElementAt(lengthOffset + 3)
        val appendElem = psiFile.findElementAt(appendOffset)
        val spaceElem = psiFile.findElementAt(spaceBetweenOffset)
        val appendLengthElem = psiFile.findElementAt(appendLengthOffset)
        val listModElem = psiFile.findElementAt(listModOffset)
        val totModElem = psiFile.findElementAt(totModOffset)

        assertNotNull(lengthElem)
        assertNotNull(appendElem)
        assertNotNull(spaceElem)
        assertNotNull(appendLengthElem)
        assertNotNull(listModElem)
        assertNotNull(totModElem)

        assertEquals("length", lengthElem!!.text)
        assertEquals(TextRange(lengthOffset, lengthOffset + "length".length), lengthElem.textRange)
        assertSame("Offsets inside the same identifier must map to the same leaf", lengthElem, lengthMidElem)

        assertEquals("append", appendElem!!.text)
        assertEquals(TextRange(appendOffset, appendOffset + "append".length), appendElem.textRange)

        assertEquals("append_length", appendLengthElem!!.text)
        assertEquals("List", listModElem!!.text)
        assertEquals("Tot", totModElem!!.text)
        assertTrue("Whitespace between symbols must be PsiWhiteSpace", spaceElem is PsiWhiteSpace)

        assertNotSame(lengthElem, appendElem)
        assertNotEquals(lengthElem, appendElem)
        assertNotEquals(appendElem, appendLengthElem)
        assertNotEquals(listModElem, totModElem)
    }
}
