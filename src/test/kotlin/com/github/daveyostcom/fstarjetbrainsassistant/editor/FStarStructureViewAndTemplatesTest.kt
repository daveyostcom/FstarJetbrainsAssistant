package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.testFramework.ParsingTestCase
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarParserDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory

class FStarStructureViewAndTemplatesTest {

    @Test
    fun `extracts exact declarations from examples Playground fsti`() {
        val text = Files.readString(Path.of("examples/Playground.fsti"), StandardCharsets.UTF_8)
        val decls = FStarDeclarationScanner.scan(text)

        assertEquals(
            listOf(
                Triple(FStarDeclarationKind.MODULE, "Playground", 1),
                Triple(FStarDeclarationKind.VAL, "abs_int", 4),
                Triple(FStarDeclarationKind.VAL, "clamp", 7),
                Triple(FStarDeclarationKind.VAL, "factorial", 10),
                Triple(FStarDeclarationKind.VAL, "sum_to", 13),
                Triple(FStarDeclarationKind.VAL, "sum_to_formula", 16),
                Triple(FStarDeclarationKind.VAL, "tactic_demo", 19),
            ),
            decls.map { Triple(it.kind, it.name, it.line) },
        )

        for (decl in decls) {
            assertEquals(
                "Offset must point directly at declaration name '${decl.name}'",
                decl.name,
                text.substring(decl.offset, decl.offset + decl.name.length),
            )
        }
    }

    @Test
    fun `extracts exact declarations from examples Playground fst and skips commented code`() {
        val text = Files.readString(Path.of("examples/Playground.fst"), StandardCharsets.UTF_8)
        val decls = FStarDeclarationScanner.scan(text)

        assertEquals(
            listOf(
                Triple(FStarDeclarationKind.MODULE, "Playground", 1),
                Triple(FStarDeclarationKind.OPEN, "FStar.List.Tot", 3),
                Triple(FStarDeclarationKind.OPEN, "FStar.Tactics.V2", 4),
                Triple(FStarDeclarationKind.LET, "abs_int", 10),
                Triple(FStarDeclarationKind.LET, "clamp", 13),
                Triple(FStarDeclarationKind.LET, "list_append_length", 20),
                Triple(FStarDeclarationKind.LET, "factorial", 30),
                Triple(FStarDeclarationKind.LET, "sum_to", 34),
                Triple(FStarDeclarationKind.LET, "sum_to_formula", 38),
                Triple(FStarDeclarationKind.LET, "tactic_demo", 63),
            ),
            decls.map { Triple(it.kind, it.name, it.line) },
        )

        val factorial = decls.first { it.name == "factorial" }
        assertEquals("rec", factorial.detail)

        // Commented-out declarations must not appear
        assertTrue(decls.none { it.name == "broken_claim" })
        assertTrue(decls.none { it.name == "slow_solver_test" })
    }

    @Test
    fun `extracts all FStar declaration kinds, modifiers, and parenthesized operators`() {
        val source = """
            module Demo.Core
            open FStar.All
            unfold let helper x = x
            inline_for_extraction let fast_add x y =
              let inner = x + y in
              inner
            noeq type state = { count : int }
            unopteq type tag = | A | B
            assume val oracle : int -> prop
            layered_effect { MY_EFF : Type -> Effect }
            new_effect STATE = STATE_h int
            effect MyTot (a:Type) = PURE a (fun p -> forall x. p x)
            class eq (a:Type) = { eqb : a -> a -> bool }
            instance eq_int : eq int = { eqb = ( = ) }
            exception Boom of string
            let ( ++ ) x y = x + y
        """.trimIndent()

        val decls = FStarDeclarationScanner.scan(source)
        assertEquals(
            listOf(
                FStarDeclarationKind.MODULE to "Demo.Core",
                FStarDeclarationKind.OPEN to "FStar.All",
                FStarDeclarationKind.LET to "helper",
                FStarDeclarationKind.LET to "fast_add",
                FStarDeclarationKind.TYPE to "state",
                FStarDeclarationKind.TYPE to "tag",
                FStarDeclarationKind.ASSUME to "oracle",
                FStarDeclarationKind.EFFECT to "STATE",
                FStarDeclarationKind.EFFECT to "MyTot",
                FStarDeclarationKind.CLASS to "eq",
                FStarDeclarationKind.INSTANCE to "eq_int",
                FStarDeclarationKind.EXCEPTION to "Boom",
                FStarDeclarationKind.LET to "(++)",
            ),
            decls.map { it.kind to it.name },
        )

        // Nested indented `let inner` must not be emitted as a top-level declaration
        assertTrue(decls.none { it.name == "inner" })
        assertEquals("unfold", decls.first { it.name == "helper" }.detail)
        assertEquals("inline_for_extraction", decls.first { it.name == "fast_add" }.detail)
        assertEquals("noeq", decls.first { it.name == "state" }.detail)
    }

    @Test
    fun `returns empty declaration list for empty or comment-only files`() {
        assertTrue(FStarDeclarationScanner.scan("").isEmpty())
        assertTrue(FStarDeclarationScanner.scan("// only a comment\n(* block *)\n").isEmpty())
    }

    @Test
    fun `validates bundled liveTemplates FStar xml structure and math expansions`() {
        val stream = javaClass.classLoader.getResourceAsStream("liveTemplates/FStar.xml")
        assertNotNull("Expected liveTemplates/FStar.xml on classpath", stream)

        val doc = stream!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val root = doc.documentElement
        assertEquals("templateSet", root.tagName)
        assertEquals("F*", root.getAttribute("group"))

        val templates = mutableMapOf<String, String>()
        val nodes = root.getElementsByTagName("template")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            val name = el.getAttribute("name")
            val value = el.getAttribute("value")
            assertTrue("Template '$name' must have non-empty value", value.isNotEmpty())
            assertTrue("Template '$name' must have description", el.getAttribute("description").isNotEmpty())

            // Verify every template is bound to FSTAR context
            val options = el.getElementsByTagName("option")
            var hasFStarContext = false
            for (j in 0 until options.length) {
                val opt = options.item(j) as Element
                if (opt.getAttribute("name") == "FSTAR" && opt.getAttribute("value") == "true") {
                    hasFStarContext = true
                }
            }
            assertTrue("Template '$name' must enable FSTAR context", hasFStarContext)
            templates[name] = value
        }

        // Verify structural templates
        for (snippet in listOf("lemma", "lemreq", "letrec", "assertby", "pushopt", "match", "val")) {
            assertTrue("Missing structural template '$snippet'", templates.containsKey(snippet))
        }

        // Verify Unicode math shortcuts
        val expectedUnicode = mapOf(
            "\\forall" to "∀\$END\$",
            "\\exists" to "∃\$END\$",
            "\\lambda" to "λ\$END\$",
            "\\to" to "→\$END\$",
            "\\land" to "∧\$END\$",
            "\\lor" to "∨\$END\$",
            "\\neg" to "¬\$END\$",
            "\\neq" to "≠\$END\$",
            "\\le" to "≤\$END\$",
            "\\ge" to "≥\$END\$",
            "\\alpha" to "α\$END\$",
            "\\beta" to "β\$END\$",
        )
        for ((key, expected) in expectedUnicode) {
            assertEquals("Mismatch for Unicode template '$key'", expected, templates[key])
        }
    }
}

class FStarStructureViewPsiTest : ParsingTestCase("", "fst", FStarParserDefinition()) {

    override fun getTestDataPath(): String = "examples"

    fun testStructureViewFactoryBuildsTreeForFStarFile() {
        val source = """
            module TreeDemo
            val f : int -> int
            let f x = x + 1
        """.trimIndent()
        val psiFile = createPsiFile("TreeDemo", source)
        val builder = FStarStructureViewFactory().getStructureViewBuilder(psiFile)
        assertNotNull("Expected StructureViewBuilder for FStarFile", builder)

        val rootElement = FStarFileStructureViewElement(psiFile)
        val children = rootElement.children
        assertEquals(3, children.size)
        val names = children.map { (it as FStarDeclarationStructureViewElement).declaration.name }
        assertEquals(listOf("TreeDemo", "f", "f"), names)
    }
}
