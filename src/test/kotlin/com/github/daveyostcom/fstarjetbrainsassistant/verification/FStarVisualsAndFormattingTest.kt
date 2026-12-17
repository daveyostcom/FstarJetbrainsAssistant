package com.github.daveyostcom.fstarjetbrainsassistant.verification

import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.TextEdit
import com.github.daveyostcom.fstarjetbrainsassistant.FStarIcons
import com.github.daveyostcom.fstarjetbrainsassistant.editor.FStarTextEditApplier
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarStatusKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FStarVisualsAndFormattingTest {

    @Test
    fun `maps every status kind to distinct scrollbar stripe, icon, and tooltip`() {
        for (kind in FStarStatusKind.entries) {
            val visual = FStarVerificationStateService.visualFor(kind)
            assertNotNull("Expected background color for $kind", visual.backgroundColor)
            assertNotNull("Expected scrollbar stripe color for $kind", visual.errorStripeColor)
            assertNotNull("Expected icon for $kind", visual.icon)
            assertTrue("Expected non-empty tooltip for $kind", visual.tooltip.isNotBlank())
        }

        val lax = FStarVerificationStateService.visualFor(FStarStatusKind.LAX_OK)
        val lightOk = FStarVerificationStateService.visualFor(FStarStatusKind.LIGHT_OK)
        assertSame(FStarIcons.LAX_CHECKED, lax.icon)
        assertSame(FStarIcons.LIGHT_CHECKED, lightOk.icon)
        assertNotEquals("light-ok tooltip must be distinct from lax-ok", lax.tooltip, lightOk.tooltip)
        assertNotEquals("light-ok stripe color must be distinct from lax-ok", lax.errorStripeColor, lightOk.errorStripeColor)

        val failed = FStarVerificationStateService.visualFor(FStarStatusKind.FAILED)
        val lightFailed = FStarVerificationStateService.visualFor(FStarStatusKind.LIGHT_FAILED)
        assertSame(FStarIcons.FAILED, failed.icon)
        assertSame(FStarIcons.LIGHT_FAILED, lightFailed.icon)
        assertNotEquals("light-failed tooltip must be distinct from failed", failed.tooltip, lightFailed.tooltip)
    }

    @Test
    fun `gates only light-ok behind showLightCheckIcon while keeping explicit lax-ok visible`() {
        assertFalse(FStarVerificationStateService.shouldRenderFragment(FStarStatusKind.LIGHT_OK, showLightCheckIcon = false))
        assertTrue(FStarVerificationStateService.shouldRenderFragment(FStarStatusKind.LIGHT_OK, showLightCheckIcon = true))

        // Explicit lax-ok and all other states must remain visible even when showLightCheckIcon is false
        for (kind in listOf(
            FStarStatusKind.OK,
            FStarStatusKind.LAX_OK,
            FStarStatusKind.IN_PROGRESS,
            FStarStatusKind.STARTED,
            FStarStatusKind.FAILED,
            FStarStatusKind.LIGHT_FAILED,
        )) {
            assertTrue(
                "Expected $kind to remain visible when showLightCheckIcon=false",
                FStarVerificationStateService.shouldRenderFragment(kind, showLightCheckIcon = false),
            )
        }
    }

    @Test
    fun `computes full document end position for empty, single-line, and multi-line buffers`() {
        assertEquals(Position(0, 0), FStarTextEditApplier.fullDocumentEndPosition(""))
        assertEquals(Position(0, 10), FStarTextEditApplier.fullDocumentEndPosition("let x = 42"))
        assertEquals(Position(1, 0), FStarTextEditApplier.fullDocumentEndPosition("let x = 42\n"))
        assertEquals(Position(2, 5), FStarTextEditApplier.fullDocumentEndPosition("a\nbb\nccccc"))
    }

    @Test
    fun `applies multiple out-of-order TextEdits bottom-up without shifting earlier offsets`() {
        val original = "let a=1\nlet b=2\nlet c=3"
        // Deliberately unsorted (top-down + mixed) edits that change line lengths
        val edits = listOf(
            TextEdit(Range(Position(0, 4), Position(0, 7)), "a = 100"),
            TextEdit(Range(Position(2, 4), Position(2, 7)), "c = 300"),
            TextEdit(Range(Position(1, 4), Position(1, 7)), "b = 200\r\n  (* ok *)"),
        )

        val result = FStarTextEditApplier.applyEditsToText(original, edits)
        assertEquals("let a = 100\nlet b = 200\n  (* ok *)\nlet c = 300", result)

        // Empty edit list is a no-op
        assertEquals(original, FStarTextEditApplier.applyEditsToText(original, emptyList()))

        // Out-of-bounds line/character positions clamp safely without throwing
        val clamped = FStarTextEditApplier.applyEditsToText(
            "abc",
            listOf(TextEdit(Range(Position(0, 99), Position(10, 99)), "!")),
        )
        assertEquals("abc!", clamped)
    }
}
