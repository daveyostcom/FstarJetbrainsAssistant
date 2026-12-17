package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.openapi.editor.impl.DocumentImpl
import com.intellij.testFramework.ParsingTestCase
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarParserDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class FStarEditorErgonomicsUnitTest {

    @Test
    fun `auto closes brackets, quotes, and dependent pair delimiters`() {
        assertEquals(")", FStarTypedHandler.computeAutoCloseSuffix("let f (", 7, '('))
        assertEquals("}", FStarTypedHandler.computeAutoCloseSuffix("let r {", 7, '{'))
        assertEquals("]", FStarTypedHandler.computeAutoCloseSuffix("let xs [", 8, '['))
        assertEquals("\"", FStarTypedHandler.computeAutoCloseSuffix("let s = \"", 9, '"'))
        // Typing '|' right after '(' when ')' was already auto-closed produces '(||)'
        assertEquals("|", FStarTypedHandler.computeAutoCloseSuffix("let p = (|)", 10, '|'))
        // Typing '|' right after standalone '(' produces '(| |)' -> '(||)'
        assertEquals("|)", FStarTypedHandler.computeAutoCloseSuffix("let p = (|", 10, '|'))
    }

    @Test
    fun `skips auto close inside comments, strings, escaped quotes, and before identifiers`() {
        assertNull(FStarTypedHandler.computeAutoCloseSuffix("// comment (", 12, '('))
        assertNull(FStarTypedHandler.computeAutoCloseSuffix("(* block ( *)", 10, '('))
        assertNull(FStarTypedHandler.computeAutoCloseSuffix("let s = \"hello (", 16, '('))
        assertNull(FStarTypedHandler.computeAutoCloseSuffix("let s = \"\\\"", 11, '"'))
        assertNull(FStarTypedHandler.computeAutoCloseSuffix("let x = (foo", 9, '('))
        // Closing an existing string literal should not insert a third quote
        assertNull(FStarTypedHandler.computeAutoCloseSuffix("let s = \"hi\"", 12, '"'))
        // '|' not preceded by '(' should not auto-close
        assertNull(FStarTypedHandler.computeAutoCloseSuffix("let x = a |", 11, '|'))
    }

    @Test
    fun `overtypes closing brackets, dependent pair pipe, and string closing quote`() {
        assertTrue(FStarTypedHandler.shouldOvertypeCloser("let x = ()", 9, ')'))
        assertTrue(FStarTypedHandler.shouldOvertypeCloser("let r = {}", 9, '}'))
        assertTrue(FStarTypedHandler.shouldOvertypeCloser("let l = []", 9, ']'))
        assertTrue(FStarTypedHandler.shouldOvertypeCloser("let p = (||)", 10, '|'))
        assertTrue(FStarTypedHandler.shouldOvertypeCloser("let s = \"hi\"", 11, '"'))

        // Negative cases: inside comment, mismatched char, or escaped quote
        assertFalse(FStarTypedHandler.shouldOvertypeCloser("// )", 3, ')'))
        assertFalse(FStarTypedHandler.shouldOvertypeCloser("let x = ()", 9, ']'))
        assertFalse(FStarTypedHandler.shouldOvertypeCloser("let s = \"\\\"\"", 10, '"'))
        assertFalse(FStarTypedHandler.shouldOvertypeCloser("let p = (|)", 9, '|'))
    }

    @Test
    fun `backspace deletes matching closer for empty pairs and leaves non-empty pairs intact`() {
        assertEquals(1, FStarBackspaceHandler.computeMatchingCloserLength("let x = )", 8, '('))
        assertEquals(1, FStarBackspaceHandler.computeMatchingCloserLength("let x = }", 8, '{'))
        assertEquals(1, FStarBackspaceHandler.computeMatchingCloserLength("let x = ]", 8, '['))
        assertEquals(1, FStarBackspaceHandler.computeMatchingCloserLength("let x = \"", 8, '"'))
        assertEquals(1, FStarBackspaceHandler.computeMatchingCloserLength("let p = (|)", 9, '|'))
        assertEquals(2, FStarBackspaceHandler.computeMatchingCloserLength("let p = ( |)", 9, '|'))
        assertEquals(1, FStarBackspaceHandler.computeMatchingCloserLength("let p = (| |)", 10, ' '))

        // Negative cases
        assertEquals(0, FStarBackspaceHandler.computeMatchingCloserLength("let x = a)", 8, '('))
        assertEquals(0, FStarBackspaceHandler.computeMatchingCloserLength("let x = ]", 8, '('))
        assertEquals(0, FStarBackspaceHandler.computeMatchingCloserLength("let x = ", 8, '('))
    }

    @Test
    fun `enter handler indents after FStar block starters and continues block comments`() {
        val indentCases = listOf(
            "let f x =",
            "  match x with",
            "  | Some y ->",
            "  if x > 0 then",
            "  else",
            "  assert (x > 0) by (",
            "  begin",
            "  do",
            "  let y = 1 in",
            "let f x = // trailing comment",
        )
        for (line in indentCases) {
            val base = line.takeWhile { it == ' ' }
            assertEquals(
                "Expected extra indent after '$line'",
                "$base  ",
                FStarEnterHandler.computeNextLinePrefix(line, 0, line.length, "  "),
            )
        }

        // Block comment alignment
        val openBlock = "  (* header"
        assertEquals(
            "   * ",
            FStarEnterHandler.computeNextLinePrefix(openBlock, 0, openBlock.length, "  "),
        )
        val midBlock = "  (* header\n   * body"
        val secondLineStart = midBlock.indexOf('\n') + 1
        assertEquals(
            "   * ",
            FStarEnterHandler.computeNextLinePrefix(midBlock, secondLineStart, midBlock.length, "  "),
        )

        // Negative cases: comparison operators, closed block comment, plain expression
        for (noIndent in listOf(
            "  x == y",
            "  x <= y",
            "  x >= y",
            "  x <> y",
            "  (* closed *)",
            "  x + 1",
        )) {
            assertNull(
                "Expected no extra indent after '$noIndent'",
                FStarEnterHandler.computeNextLinePrefix(noIndent, 0, noIndent.length, "  "),
            )
        }
    }

    @Test
    fun `folding builder computes block comment and top-level declaration ranges on Playground fst`() {
        val playground = Path.of("examples/Playground.fst")
        assertTrue("Expected examples/Playground.fst to exist", Files.isRegularFile(playground))
        val text = Files.readString(playground, StandardCharsets.UTF_8)
        val regions = FStarFoldingBuilder.computeFoldRegions(text)

        val commentFolds = regions.filter { it.placeholder == "(* ... *)" }
        val declFolds = regions.filter { it.placeholder == " ..." }

        assertTrue("Expected at least 5 multi-line block comment folds, got ${commentFolds.size}", commentFolds.size >= 5)
        for (cf in commentFolds) {
            val slice = text.substring(cf.range.startOffset, cf.range.endOffset)
            assertTrue("Comment fold must start with (*", slice.startsWith("(*"))
            assertTrue("Comment fold must end with *)", slice.endsWith("*)"))
            assertTrue("Comment fold must span multiple lines", slice.contains('\n'))
        }

        // Expect multi-line declarations: abs_int, clamp, list_append_length, factorial, sum_to, sum_to_formula, tactic_demo
        assertEquals("Expected 7 top-level multi-line declarations in Playground.fst", 7, declFolds.size)

        // Verify list_append_length fold does NOT swallow the section 2 banner comment
        val listDeclStart = text.indexOf("let list_append_length")
        val listHeaderEnd = text.indexOf('\n', listDeclStart)
        val listFold = declFolds.firstOrNull { it.range.startOffset == listHeaderEnd }
        assertTrue("Expected fold for list_append_length starting at header line end", listFold != null)
        val listFoldText = text.substring(listFold!!.range.startOffset, listFold.range.endOffset)
        assertTrue("Fold must contain '= append_length xs ys'", listFoldText.contains("= append_length xs ys"))
        assertFalse("Fold must not swallow the following section comment", listFoldText.contains("Incremental verification"))
    }

    @Test
    fun `folding builder ignores single-line declarations and single-line comments`() {
        val source = """
            module Single
            (* one line comment *)
            val x : int
            let y = 42
        """.trimIndent()
        val regions = FStarFoldingBuilder.computeFoldRegions(source)
        assertTrue("Expected zero fold regions for single-line constructs, got $regions", regions.isEmpty())
    }
    @Test
    fun `selection surround wraps with brackets, quotes, and dependent pair delimiters`() {
        fun applySurround(text: String, start: Int, end: Int, c: Char): Pair<String, Pair<Int, Int>>? {
            val edit = FStarTypedHandler.computeSelectionSurround(text, start, end, c) ?: return null
            val updated = StringBuilder(text)
                .insert(end, edit.close)
                .insert(start, edit.open)
                .toString()
            return updated to (edit.newStart to edit.newEnd)
        }

        val (afterParen, sel1) = applySurround("let x = foo", 8, 11, '(')!!
        assertEquals(9 to 12, sel1)
        assertEquals("let x = (foo)", afterParen)

        // Typing '|' while 'foo' is selected inside '(foo)' wraps as '(|foo|)'
        val (afterPipe, sel2) = applySurround(afterParen, sel1.first, sel1.second, '|')!!
        assertEquals(10 to 13, sel2)
        assertEquals("let x = (|foo|)", afterPipe)

        // Single-quote and double-quote surrounding
        val (afterQuote, selQ) = applySurround("let s = hello", 8, 13, '"')!!
        assertEquals(9 to 14, selQ)
        assertEquals("let s = \"hello\"", afterQuote)

        val (afterChar, selC) = applySurround("let c = a", 8, 9, '\'')!!
        assertEquals(9 to 10, selC)
        assertEquals("let c = 'a'", afterChar)

        // Non-pair char returns null
        assertNull(applySurround("let c = 'a'", 8, 9, 'z'))
    }
}

class FStarFoldingBuilderPsiTest : ParsingTestCase("", "fst", FStarParserDefinition()) {

    override fun getTestDataPath(): String = "examples"

    fun testBuildFoldRegionsOnParsedFStarFile() {
        val source = """
            module Demo

            (* Multi-line
               comment *)
            let add x y =
              x + y
        """.trimIndent()
        val psiFile = createPsiFile("Demo", source)
        val doc = DocumentImpl(source)
        val descriptors = FStarFoldingBuilder().buildFoldRegions(psiFile, doc, false)
        assertEquals(2, descriptors.size)
        assertEquals("(* ... *)", descriptors[0].placeholderText)
        assertEquals(" ...", descriptors[1].placeholderText)
    }
}
