package com.github.daveyostcom.fstarjetbrainsassistant.verification

import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarStatusKind
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FragmentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests [RangeInvalidationTracker] invalidation invariants when edits occur before, inside,
 * on the boundary of, or after verified regions, as well as cancellation and status transitions.
 */
class RangeInvalidationTrackerTest {

    private val uri = "file:///workspace/Proof.fst"

    private fun frag(kind: FStarStatusKind, startLine: Int, startChar: Int, endLine: Int, endChar: Int) =
        FragmentStatus(kind.wireValue, Range(Position(startLine, startChar), Position(endLine, endChar)))

    private fun sampleFragments() = listOf(
        frag(FStarStatusKind.OK, 0, 0, 2, 15),
        frag(FStarStatusKind.OK, 4, 0, 8, 20),
        frag(FStarStatusKind.LAX_OK, 10, 0, 14, 10),
        frag(FStarStatusKind.IN_PROGRESS, 16, 0, 20, 5),
    )

    @Test
    fun `edit strictly after all verified fragments preserves every fragment`() {
        val tracker = RangeInvalidationTracker()
        tracker.updateFragments(uri, sampleFragments())

        val (snapshot, changed) = tracker.invalidateFromEdit(uri, Position(25, 0))

        assertFalse(changed)
        assertEquals(4, snapshot.fragments.size)
        assertEquals(FStarSolverStatus.CHECKING, snapshot.solverStatus)
    }

    @Test
    fun `edit before first verified fragment invalidates all fragments and resets status to IDLE`() {
        val tracker = RangeInvalidationTracker()
        tracker.updateFragments(uri, sampleFragments())

        val (snapshot, changed) = tracker.invalidateFromEdit(uri, Position(0, 0))

        assertTrue(changed)
        assertTrue(snapshot.fragments.isEmpty())
        assertEquals(FStarSolverStatus.IDLE, snapshot.solverStatus)
    }

    @Test
    fun `edit inside second fragment invalidates it and all downstream fragments while preserving prefix`() {
        val tracker = RangeInvalidationTracker()
        tracker.updateFragments(uri, sampleFragments())

        val (snapshot, changed) = tracker.invalidateFromEdit(uri, Position(6, 4))

        assertTrue(changed)
        assertEquals(1, snapshot.fragments.size)
        assertEquals(Range(Position(0, 0), Position(2, 15)), snapshot.fragments[0].range)
        assertEquals(FStarStatusKind.OK, snapshot.fragments[0].statusKind)
        assertEquals(FStarSolverStatus.VERIFIED, snapshot.solverStatus)
    }

    @Test
    fun `edit exactly at fragment end preserves that fragment while edit one column earlier invalidates it`() {
        val tracker = RangeInvalidationTracker()
        tracker.updateFragments(uri, sampleFragments())

        // Exact end of fragment #2 is (8, 20): fragment #1 and #2 stay valid, #3 and #4 are invalidated
        val (atEnd, changedAtEnd) = tracker.invalidateFromEdit(uri, Position(8, 20))
        assertTrue(changedAtEnd)
        assertEquals(2, atEnd.fragments.size)
        assertEquals(Range(Position(4, 0), Position(8, 20)), atEnd.fragments[1].range)

        // 1 character before end (8, 19) invalidates fragment #2
        val (beforeEnd, changedBeforeEnd) = tracker.invalidateFromEdit(uri, Position(8, 19))
        assertTrue(changedBeforeEnd)
        assertEquals(1, beforeEnd.fragments.size)
        assertEquals(Range(Position(0, 0), Position(2, 15)), beforeEnd.fragments[0].range)
    }

    @Test
    fun `clearInFlightFragments removes in-progress and started fragments while preserving verified prefix`() {
        val tracker = RangeInvalidationTracker()
        tracker.updateFragments(
            uri,
            listOf(
                frag(FStarStatusKind.OK, 0, 0, 5, 10),
                frag(FStarStatusKind.IN_PROGRESS, 6, 0, 9, 12),
                frag(FStarStatusKind.STARTED, 9, 12, 20, 0),
            ),
        )
        assertEquals(FStarSolverStatus.CHECKING, tracker.getSnapshot(uri).solverStatus)

        val cancelled = tracker.clearInFlightFragments(uri)
        assertEquals(1, cancelled.fragments.size)
        assertEquals(FStarStatusKind.OK, cancelled.fragments[0].statusKind)
        assertEquals(FStarSolverStatus.VERIFIED, cancelled.solverStatus)
    }

    @Test
    fun `solver status transitions reflect diagnostics, mixed ok and lax fragments, and multi-URI isolation`() {
        val tracker = RangeInvalidationTracker()
        val otherUri = "file:///workspace/Other.fst"

        tracker.updateFragments(uri, listOf(frag(FStarStatusKind.OK, 0, 0, 5, 0)))
        tracker.updateFragments(otherUri, listOf(frag(FStarStatusKind.LAX_OK, 0, 0, 3, 0)))

        assertEquals(FStarSolverStatus.VERIFIED, tracker.getSnapshot(uri).solverStatus)
        assertEquals(FStarSolverStatus.LAX_VERIFIED, tracker.getSnapshot(otherUri).solverStatus)

        // Error diagnostic transitions VERIFIED -> ERROR without affecting otherUri
        tracker.updateDiagnostics(uri, errorCount = 1, warningCount = 2)
        assertEquals(FStarSolverStatus.ERROR, tracker.getSnapshot(uri).solverStatus)
        assertEquals(FStarSolverStatus.LAX_VERIFIED, tracker.getSnapshot(otherUri).solverStatus)

        // Clearing errors restores VERIFIED
        tracker.updateDiagnostics(uri, errorCount = 0, warningCount = 1)
        assertEquals(FStarSolverStatus.VERIFIED, tracker.getSnapshot(uri).solverStatus)

        // Mixed OK + LAX_OK reports LAX_VERIFIED
        tracker.updateFragments(
            uri,
            listOf(
                frag(FStarStatusKind.OK, 0, 0, 5, 0),
                frag(FStarStatusKind.LAX_OK, 6, 0, 10, 0),
            ),
        )
        assertEquals(FStarSolverStatus.LAX_VERIFIED, tracker.getSnapshot(uri).solverStatus)

        // Clearing single document isolates otherUri
        tracker.clearDocument(uri)
        assertEquals(FStarSolverStatus.IDLE, tracker.getSnapshot(uri).solverStatus)
        assertEquals(1, tracker.getSnapshot(otherUri).fragments.size)

        // clearAll empties everything
        tracker.clearAll()
        assertTrue(tracker.trackedUris().isEmpty())
    }
}
