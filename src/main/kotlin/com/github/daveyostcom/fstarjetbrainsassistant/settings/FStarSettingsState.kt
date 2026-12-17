package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.xmlb.XmlSerializerUtil
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarServerSettings

@Service(Service.Level.APP)
@State(
    name = "FStarPluginSettings",
    storages = [Storage("fstar-rider-plugin.xml")],
)
class FStarSettingsState : PersistentStateComponent<FStarSettingsState> {

    /** Optional path to fstar.exe / fstar binary. Blank triggers auto-detection / PATH lookup. */
    var fstarExePath: String = ""

    /** Optional path to Node.js executable. Blank triggers auto-detection / PATH lookup. */
    var nodeExePath: String = ""

    /** When true, uses the compiled fstar-vscode-assistant server bundled inside this plugin. */
    var useBundledServer: Boolean = true

    /** Custom path to fstar-vscode-assistant/lspserver/out/main.js (used when useBundledServer == false). */
    var customServerJsPath: String = ""

    /** `fstarVSCodeAssistant.flyCheck`: spawn background lax-checking process on edits. */
    var flyCheck: Boolean = true

    /** `fstarVSCodeAssistant.verifyOnOpen`: run full verification when opening a file. */
    var verifyOnOpen: Boolean = false

    /** `fstarVSCodeAssistant.verifyOnSave`: run full verification when saving a file. */
    var verifyOnSave: Boolean = true

    /** `fstarVSCodeAssistant.showLightCheckIcon`: render light-blue gutter markers for lax-verified regions. */
    var showLightCheckIcon: Boolean = true

    /** `fstarVSCodeAssistant.debug`: enable verbose logging in fstar-vscode-assistant server. */
    var debug: Boolean = false

    /** Automatically query proof state via hover when moving cursor in F* files. */
    var autoUpdateProofState: Boolean = true

    override fun getState(): FStarSettingsState = this

    override fun loadState(state: FStarSettingsState) {
        XmlSerializerUtil.copyBean(state, this)
    }

    fun toLspServerSettings(): FStarServerSettings = FStarServerSettings(
        verifyOnOpen = verifyOnOpen,
        verifyOnSave = verifyOnSave,
        flyCheck = flyCheck,
        debug = debug,
        showLightCheckIcon = showLightCheckIcon,
    )

    fun resolveEffectiveNodePath(): String {
        val configured = nodeExePath.trim()
        if (configured.isNotEmpty()) return configured
        return FStarExecutableDetector.detectNodeExecutable() ?: "node"
    }

    fun resolveEffectiveFStarPath(): String? {
        val configured = fstarExePath.trim()
        if (configured.isNotEmpty()) return configured
        return FStarExecutableDetector.detectFStarExecutable()
    }

    companion object {
        fun getInstance(): FStarSettingsState =
            ApplicationManager.getApplication().getService(FStarSettingsState::class.java)
    }
}
