package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.project.Project
import com.intellij.util.xmlb.XmlSerializerUtil
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarServerSettings

/**
 * Project-level F* settings overrides persisted in `.idea/fstar-project-settings.xml`.
 *
 * When [useProjectOverrides] is `false`, all effective settings fall back to the
 * application-level [FStarSettingsState].
 */
@Service(Service.Level.PROJECT)
@State(
    name = "FStarProjectSettings",
    storages = [Storage("fstar-project-settings.xml")],
)
class FStarProjectSettingsState : PersistentStateComponent<FStarProjectSettingsState> {

    /** When true, project settings override application-level F* settings. */
    var useProjectOverrides: Boolean = false

    /** Optional project-specific path to fstar.exe / fstar. Blank falls back to app setting / auto-detect. */
    var fstarExePath: String = ""

    /** Project override for `fstarVSCodeAssistant.flyCheck`. */
    var flyCheck: Boolean = true

    /** Project override for `fstarVSCodeAssistant.verifyOnOpen`. */
    var verifyOnOpen: Boolean = false

    /** Project override for `fstarVSCodeAssistant.verifyOnSave`. */
    var verifyOnSave: Boolean = true

    /** Project override for `fstarVSCodeAssistant.showLightCheckIcon`. */
    var showLightCheckIcon: Boolean = true

    /** Project override for automatically querying proof state on cursor move. */
    var autoUpdateProofState: Boolean = true

    /** Project override for `fstarVSCodeAssistant.debug`. */
    var debug: Boolean = false

    override fun getState(): FStarProjectSettingsState = this

    override fun loadState(state: FStarProjectSettingsState) {
        XmlSerializerUtil.copyBean(state, this)
    }

    companion object {
        fun getInstance(project: Project): FStarProjectSettingsState =
            project.getService(FStarProjectSettingsState::class.java)
    }
}

/**
 * Resolved view of F* settings combining application defaults with optional project overrides.
 */
data class FStarEffectiveSettings(
    val fstarExePath: String,
    val flyCheck: Boolean,
    val verifyOnOpen: Boolean,
    val verifyOnSave: Boolean,
    val showLightCheckIcon: Boolean,
    val autoUpdateProofState: Boolean,
    val debug: Boolean,
) {
    fun toLspServerSettings(): FStarServerSettings = FStarServerSettings(
        verifyOnOpen = verifyOnOpen,
        verifyOnSave = verifyOnSave,
        flyCheck = flyCheck,
        debug = debug,
        showLightCheckIcon = showLightCheckIcon,
    )

    fun resolveEffectiveFStarPath(): String? {
        val configured = fstarExePath.trim()
        if (configured.isNotEmpty()) return configured
        return FStarExecutableDetector.detectFStarExecutable()
    }

    companion object {
        fun resolve(
            app: FStarSettingsState,
            project: FStarProjectSettingsState?,
        ): FStarEffectiveSettings {
            if (project != null && project.useProjectOverrides) {
                val effectiveExe = project.fstarExePath.trim().ifEmpty { app.fstarExePath.trim() }
                return FStarEffectiveSettings(
                    fstarExePath = effectiveExe,
                    flyCheck = project.flyCheck,
                    verifyOnOpen = project.verifyOnOpen,
                    verifyOnSave = project.verifyOnSave,
                    showLightCheckIcon = project.showLightCheckIcon,
                    autoUpdateProofState = project.autoUpdateProofState,
                    debug = project.debug,
                )
            }
            return FStarEffectiveSettings(
                fstarExePath = app.fstarExePath.trim(),
                flyCheck = app.flyCheck,
                verifyOnOpen = app.verifyOnOpen,
                verifyOnSave = app.verifyOnSave,
                showLightCheckIcon = app.showLightCheckIcon,
                autoUpdateProofState = app.autoUpdateProofState,
                debug = app.debug,
            )
        }

        fun forProject(project: Project): FStarEffectiveSettings =
            resolve(
                app = FStarSettingsState.getInstance(),
                project = if (project.isDisposed) null else FStarProjectSettingsState.getInstance(project),
            )
    }
}
