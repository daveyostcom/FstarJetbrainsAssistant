package com.github.daveyostcom.fstarjetbrainsassistant.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies parsing of exact `formatIdeProofState` Markdown produced by
 * `fstar-vscode-assistant/lspserver/src/utils.ts`.
 */
class ProofStateParserTest {

    @Test
    fun `parses full proof state with multi-line hypotheses, multiple goals, and SMT goals`() {
        val sampleHover = """
            ### Proof state 
            (dump A)
            **Goals**
            Goal 1 of 2 :
            ```fstar
            x : int
            h : squash (x > 0
              /\ x < 100)
            ------------------ ?u42
            squash (x + 1 > 1)
            ```

            Goal 2 of 2 :
            ```fstar
            y : nat
            ------------------ ?u43
            y >= 0
            ```

            **SMT Goals**
            Goal 1 of 1 :
            ```fstar
            z : int
            ------------------ _
            Prims.l_True
            ```
        """.trimIndent()

        assertTrue(ProofStateParser.isProofStateMarkdown(sampleHover))
        val parsed = ProofStateParser.parse(sampleHover)
        assertNotNull(parsed)
        parsed!!

        assertEquals("dump A", parsed.label)
        assertEquals(2, parsed.goals.size)
        assertEquals(1, parsed.smtGoals.size)

        val g1 = parsed.goals[0]
        assertEquals(1, g1.index)
        assertEquals(2, g1.total)
        assertEquals(2, g1.hypotheses.size)
        assertEquals(ProofHypothesis("x", "int"), g1.hypotheses[0])
        assertEquals("h", g1.hypotheses[1].name)
        assertTrue(g1.hypotheses[1].type.contains("x > 0"))
        assertTrue(g1.hypotheses[1].type.contains("x < 100"))
        assertEquals("?u42", g1.witness)
        assertEquals("squash (x + 1 > 1)", g1.targetType)

        val g2 = parsed.goals[1]
        assertEquals(2, g2.index)
        assertEquals("?u43", g2.witness)
        assertEquals("y >= 0", g2.targetType)

        val smt1 = parsed.smtGoals[0]
        assertEquals(1, smt1.index)
        assertEquals(1, smt1.total)
        assertEquals(listOf(ProofHypothesis("z", "int")), smt1.hypotheses)
        assertEquals("_", smt1.witness)
        assertEquals("Prims.l_True", smt1.targetType)
    }

    @Test
    fun `returns null for regular symbol hover markdown and handles empty proof state cleanly`() {
        val symbolHover = """
            ```fstar
            Prims.nat:
            x:Prims.int{x >= 0}
            ```
        """.trimIndent()
        assertFalse(ProofStateParser.isProofStateMarkdown(symbolHover))
        assertNull(ProofStateParser.parse(symbolHover))

        val emptyGoals = "### Proof state \n(done)\n"
        val parsedEmpty = ProofStateParser.parse(emptyGoals)
        assertNotNull(parsedEmpty)
        assertEquals("done", parsedEmpty!!.label)
        assertTrue(parsedEmpty.goals.isEmpty())
        assertTrue(parsedEmpty.smtGoals.isEmpty())
    }
}
