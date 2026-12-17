package com.github.daveyostcom.fstarjetbrainsassistant.verification

import org.eclipse.lsp4j.Position
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarStatusKind
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FragmentStatus
import java.util.concurrent.ConcurrentHashMap

enum class FStarSolverStatus(val displayText: String) {
    IDLE("Idle"),
    CHECKING("Checking..."),
    VERIFIED("Verified"),
    LAX_VERIFIED("Lax Verified"),
    ERROR("Error"),
}

data class DocumentVerificationSnapshot(
    val uri: String,
    val fragments: List<FragmentStatus> = emptyList(),
    val errorDiagnosticCount: Int = 0,
    val warningDiagnosticCount: Int = 0,
) {
    val solverStatus: FStarSolverStatus
        get() {
            val kinds = fragments.mapNotNull { it.statusKind }
            if (kinds.any { it == FStarStatusKind.IN_PROGRESS || it == FStarStatusKind.STARTED }) {
                return FStarSolverStatus.CHECKING
            }
            if (errorDiagnosticCount > 0 || kinds.any { it == FStarStatusKind.FAILED || it == FStarStatusKind.LIGHT_FAILED }) {
                return FStarSolverStatus.ERROR
            }
            if (kinds.any { it == FStarStatusKind.OK }) {
                return if (kinds.any { it == FStarStatusKind.LAX_OK || it == FStarStatusKind.LIGHT_OK }) {
                    FStarSolverStatus.LAX_VERIFIED
                } else {
                    FStarSolverStatus.VERIFIED
                }
            }
            if (kinds.any { it == FStarStatusKind.LAX_OK || it == FStarStatusKind.LIGHT_OK }) {
                return FStarSolverStatus.LAX_VERIFIED
            }
            return FStarSolverStatus.IDLE
        }

    fun countByKind(vararg targetKinds: FStarStatusKind): Int {
        val set = targetKinds.toSet()
        return fragments.count { it.statusKind in set }
    }
}

/**
 * Pure, thread-safe tracker for per-document F* verification fragments and diagnostics.
 *
 * Implements immediate client-side invalidation matching `fstar-vscode-assistant`'s
 * `invalidateResults` semantics (`documentState.ts:249-260`): whenever an edit occurs
 * at `(editLine, editChar)`, any fragment whose `range.end` is strictly greater than
 * `(editLine, editChar)` is invalidated immediately while prefix fragments ending at or
 * before the edit position remain verified.
 */
class RangeInvalidationTracker {
    private val states = ConcurrentHashMap<String, DocumentVerificationSnapshot>()

    fun getSnapshot(uri: String): DocumentVerificationSnapshot =
        states[uri] ?: DocumentVerificationSnapshot(uri)

    fun updateFragments(uri: String, fragments: List<FragmentStatus>): DocumentVerificationSnapshot {
        val normalized = fragments.map { frag ->
            FragmentStatus(
                kind = frag.kind,
                range = org.eclipse.lsp4j.Range(
                    Position(frag.range.start.line, frag.range.start.character),
                    Position(frag.range.end.line, frag.range.end.character),
                ),
            )
        }
        return states.compute(uri) { _, existing ->
            (existing ?: DocumentVerificationSnapshot(uri)).copy(fragments = normalized)
        }!!
    }

    fun updateDiagnostics(uri: String, errorCount: Int, warningCount: Int): DocumentVerificationSnapshot {
        return states.compute(uri) { _, existing ->
            (existing ?: DocumentVerificationSnapshot(uri)).copy(
                errorDiagnosticCount = errorCount.coerceAtLeast(0),
                warningDiagnosticCount = warningCount.coerceAtLeast(0),
            )
        }!!
    }

    /**
     * Invalidates every fragment that ends strictly after `editPos` (`!(frag.end <= editPos)`).
     * Returns the updated snapshot and `true` if any fragment was removed.
     */
    fun invalidateFromEdit(uri: String, editPos: Position): Pair<DocumentVerificationSnapshot, Boolean> {
        var changed = false
        val updated = states.compute(uri) { _, existing ->
            val current = existing ?: DocumentVerificationSnapshot(uri)
            val remaining = current.fragments.filter { frag ->
                posLessOrEqual(frag.range.end, editPos)
            }
            changed = remaining.size != current.fragments.size
            if (changed) current.copy(fragments = remaining) else current
        }!!
        return updated to changed
    }

    /**
     * Removes in-progress and queued (`started`) fragments immediately (e.g. after cancellation),
     * preserving already verified prefix fragments.
     */
    fun clearInFlightFragments(uri: String): DocumentVerificationSnapshot {
        return states.compute(uri) { _, existing ->
            val current = existing ?: DocumentVerificationSnapshot(uri)
            val remaining = current.fragments.filter { frag ->
                val kind = frag.statusKind
                kind != FStarStatusKind.IN_PROGRESS && kind != FStarStatusKind.STARTED
            }
            current.copy(fragments = remaining)
        }!!
    }

    fun clearDocument(uri: String): DocumentVerificationSnapshot {
        states.remove(uri)
        return DocumentVerificationSnapshot(uri)
    }

    fun clearAll() {
        states.clear()
    }

    fun trackedUris(): Set<String> = states.keys.toSet()

    companion object {
        fun posLessOrEqual(a: Position, b: Position): Boolean =
            a.line < b.line || (a.line == b.line && a.character <= b.character)
    }
}
