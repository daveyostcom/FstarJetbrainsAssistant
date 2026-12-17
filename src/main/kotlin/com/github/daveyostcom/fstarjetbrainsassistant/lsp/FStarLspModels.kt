package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range

/**
 * Exact status kind literals emitted by fstar-vscode-assistant (`fstarLspExtensions.ts`).
 */
enum class FStarStatusKind(val wireValue: String) {
    OK("ok"),
    LAX_OK("lax-ok"),
    LIGHT_OK("light-ok"),
    IN_PROGRESS("in-progress"),
    FAILED("failed"),
    LIGHT_FAILED("light-failed"),
    STARTED("started");

    companion object {
        fun fromWireValue(value: String?): FStarStatusKind? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * Single verified/checking/failed fragment in `$/fstar/status`.
 */
data class FragmentStatus(
    @SerializedName("kind")
    var kind: String = "",
    @SerializedName("range")
    var range: Range = Range(Position(0, 0), Position(0, 0)),
) {
    val statusKind: FStarStatusKind?
        get() = FStarStatusKind.fromWireValue(kind)
}

/**
 * Server -> Client notification payload for `$/fstar/status`.
 */
data class StatusNotificationParams(
    @SerializedName("uri")
    var uri: String = "",
    @SerializedName("fragments")
    var fragments: List<FragmentStatus> = emptyList(),
)

/**
 * Client -> Server notification payload for `$/fstar/verifyToPosition`.
 */
data class VerifyToPositionParams(
    @SerializedName("uri")
    var uri: String = "",
    @SerializedName("position")
    var position: Position = Position(0, 0),
    @SerializedName("lax")
    var lax: Boolean = false,
)

/**
 * Client -> Server notification payload for `$/fstar/verifyAll`.
 */
data class VerifyAllParams(
    @SerializedName("uri")
    var uri: String = "",
)

/**
 * Client -> Server notification payload for `$/fstar/restart`.
 */
data class RestartParams(
    @SerializedName("uri")
    var uri: String = "",
)

/**
 * Client -> Server notification payload for `$/fstar/killAndRestartSolver`.
 */
data class KillAndRestartSolverParams(
    @SerializedName("uri")
    var uri: String = "",
)

/**
 * Client -> Server notification payload for `$/fstar/killAll`.
 * Serializes as `{}`.
 */
class KillAllParams {
    override fun equals(other: Any?): Boolean = other is KillAllParams
    override fun hashCode(): Int = javaClass.hashCode()
    override fun toString(): String = "KillAllParams()"
}

/**
 * Client -> Server request payload for `$/fstar/getTranslatedFst`.
 */
data class GetTranslatedFstParams(
    @SerializedName("uri")
    var uri: String = "",
    @SerializedName("position")
    var position: Position = Position(0, 0),
)

/**
 * Server -> Client response payload for `$/fstar/getTranslatedFst`.
 */
data class GetTranslatedFstResponse(
    @SerializedName("uri")
    var uri: String = "",
    @SerializedName("position")
    var position: Position = Position(0, 0),
)

/**
 * Client -> Server request payload for `$/fstar/getFStarExe`.
 */
data class GetFStarExeParams(
    @SerializedName("uri")
    var uri: String = "",
)

/**
 * Server -> Client response payload for `$/fstar/getFStarExe`.
 */
data class GetFStarExeResponse(
    @SerializedName("fstar_exe")
    var fstarExe: String = "",
)

/**
 * Settings object returned to the server in response to `workspace/configuration`
 * for section `"fstarVSCodeAssistant"` and sent in `workspace/didChangeConfiguration`.
 */
data class FStarServerSettings(
    @SerializedName("verifyOnOpen")
    var verifyOnOpen: Boolean = false,
    @SerializedName("verifyOnSave")
    var verifyOnSave: Boolean = true,
    @SerializedName("flyCheck")
    var flyCheck: Boolean = true,
    @SerializedName("debug")
    var debug: Boolean = false,
    @SerializedName("showLightCheckIcon")
    var showLightCheckIcon: Boolean = true,
)

/**
 * Shared Gson codec matching LSP4J serialization conventions.
 */
object FStarJsonCodec {
    val gson: Gson = GsonBuilder().create()
}
