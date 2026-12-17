package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.google.gson.JsonObject
import com.intellij.openapi.project.Project
import com.redhat.devtools.lsp4ij.ServerStatus
import com.redhat.devtools.lsp4ij.client.LanguageClientImpl
import org.eclipse.lsp4j.ConfigurationParams
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.jsonrpc.services.JsonNotification
import com.github.daveyostcom.fstarjetbrainsassistant.FStarPluginConstants
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarEffectiveSettings
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationStateService
import java.util.concurrent.CompletableFuture

/**
 * Custom LSP4IJ language client for `fstar-vscode-assistant`.
 *
 * Handles:
 * 1. `$/fstar/status` notifications updating gutter/line highlighters and status bar.
 * 2. `workspace/configuration` requests for section `"fstarVSCodeAssistant"` — always returning a
 *    non-null settings object because `server.ts` reads `settings.debug` unconditionally without
 *    null-checking or merging defaults.
 * 3. `textDocument/publishDiagnostics` forwarding so the status bar reflects F* error counts.
 */
class FStarLanguageClient(project: Project) : LanguageClientImpl(project) {

    @JsonNotification("$/fstar/status")
    fun status(params: StatusNotificationParams?) {
        if (params == null || isDisposed || project.isDisposed) return
        FStarVerificationStateService.getInstance(project).handleStatusNotification(params)
    }

    override fun publishDiagnostics(diagnostics: PublishDiagnosticsParams?) {
        super.publishDiagnostics(diagnostics)
        if (diagnostics != null && !isDisposed && !project.isDisposed) {
            FStarVerificationStateService.getInstance(project).handleDiagnostics(diagnostics)
        }
    }

    override fun createSettings(): Any {
        val root = JsonObject()
        root.add(FStarPluginConstants.CONFIG_SECTION, buildSectionSettingsJson())
        return root
    }

    override fun findSettings(section: String?): Any? {
        if (section.isNullOrBlank() || section == FStarPluginConstants.CONFIG_SECTION) {
            return buildSectionSettingsJson()
        }
        return super.findSettings(section)
    }

    override fun configuration(configurationParams: ConfigurationParams?): CompletableFuture<List<Any>> {
        val items = configurationParams?.items.orEmpty()
        val result = items.map { item ->
            val section = item.section
            if (section.isNullOrBlank() || section == FStarPluginConstants.CONFIG_SECTION) {
                buildSectionSettingsJson()
            } else {
                super.findSettings(section) ?: JsonObject()
            }
        }
        return CompletableFuture.completedFuture(result)
    }

    override fun handleServerStatusChanged(serverStatus: ServerStatus) {
        super.handleServerStatusChanged(serverStatus)
        if (!project.isDisposed && (serverStatus == ServerStatus.stopped || serverStatus == ServerStatus.stopping)) {
            FStarVerificationStateService.getInstance(project).handleServerStopped()
        }
    }

    private fun buildSectionSettingsJson(): JsonObject {
        val settings = FStarEffectiveSettings.forProject(project).toLspServerSettings()
        return FStarJsonCodec.gson.toJsonTree(settings).asJsonObject
    }
}
