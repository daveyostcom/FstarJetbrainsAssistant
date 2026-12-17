package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.google.gson.JsonObject
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.redhat.devtools.lsp4ij.LanguageServerManager
import org.eclipse.lsp4j.DidChangeConfigurationParams
import org.eclipse.lsp4j.DocumentRangeFormattingParams
import org.eclipse.lsp4j.FormattingOptions
import org.eclipse.lsp4j.Hover
import org.eclipse.lsp4j.HoverParams
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.eclipse.lsp4j.TextEdit
import com.github.daveyostcom.fstarjetbrainsassistant.FStarPluginConstants
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarEffectiveSettings
import java.util.concurrent.CompletableFuture

/**
 * Project-level facade for sending custom `$/fstar/` requests/notifications,
 * hovering for tactic proof states, and propagating configuration updates to
 * the active `fstar-vscode-assistant` server managed by LSP4IJ.
 */
@Service(Service.Level.PROJECT)
class FStarLspService(private val project: Project) {
    private val logger = Logger.getInstance(FStarLspService::class.java)

    fun verifyToPosition(file: VirtualFile, line: Int, column: Int, lax: Boolean) {
        val uri = FStarUriUtils.toLspUri(file)
        withFStarServer { server ->
            server.verifyToPosition(VerifyToPositionParams(uri, Position(line, column), lax))
        }
    }

    fun verifyAll(file: VirtualFile) {
        val uri = FStarUriUtils.toLspUri(file)
        withFStarServer { server ->
            server.verifyAll(VerifyAllParams(uri))
        }
    }

    fun restartDocument(file: VirtualFile) {
        val uri = FStarUriUtils.toLspUri(file)
        withFStarServer { server ->
            server.restart(RestartParams(uri))
        }
    }

    fun killAndRestartSolver(file: VirtualFile) {
        val uri = FStarUriUtils.toLspUri(file)
        withFStarServer { server ->
            server.killAndRestartSolver(KillAndRestartSolverParams(uri))
        }
    }

    fun killAll() {
        withAnyStartedFStarServer { server ->
            server.killAll(KillAllParams())
        }
    }

    fun getTranslatedFst(file: VirtualFile, line: Int, column: Int): CompletableFuture<GetTranslatedFstResponse?> {
        val uri = FStarUriUtils.toLspUri(file)
        return requestFStarServer { server ->
            server.getTranslatedFst(GetTranslatedFstParams(uri, Position(line, column)))
        }
    }

    fun getFStarExe(file: VirtualFile): CompletableFuture<GetFStarExeResponse?> {
        val uri = FStarUriUtils.toLspUri(file)
        return requestFStarServer { server ->
            server.getFStarExe(GetFStarExeParams(uri))
        }
    }

    /**
     * Requests `textDocument/rangeFormatting` from the F* language server.
     * `fstar-vscode-assistant` advertises `documentRangeFormattingProvider: true` only, so
     * whole-file formatting sends the full document range `(0, 0)..(lastLine, lastCol)`.
     */
    fun formatRange(
        file: VirtualFile,
        startPos: Position,
        endPos: Position,
        tabSize: Int = 2,
        insertSpaces: Boolean = true,
    ): CompletableFuture<List<TextEdit>?> {
        if (project.isDisposed) return CompletableFuture.completedFuture(null)
        val manager = LanguageServerManager.getInstance(project)
        val uri = FStarUriUtils.toLspUri(file)
        val params = DocumentRangeFormattingParams(
            TextDocumentIdentifier(uri),
            FormattingOptions(tabSize, insertSpaces),
            Range(startPos, endPos),
        )
        return manager.getLanguageServer(FStarPluginConstants.LANGUAGE_SERVER_ID)
            .thenCompose { item ->
                if (item == null) {
                    CompletableFuture.completedFuture<List<TextEdit>?>(null)
                } else {
                    item.initializedServer.thenCompose { ls ->
                        ls.textDocumentService.rangeFormatting(params)
                    }
                }
            }
            .exceptionally { e ->
                logger.warn("F* rangeFormatting request failed for $uri", e)
                null
            }
    }

    fun queryHover(file: VirtualFile, line: Int, column: Int): CompletableFuture<Hover?> {
        if (project.isDisposed) return CompletableFuture.completedFuture(null)
        val manager = LanguageServerManager.getInstance(project)
        val started = manager.getStartedLanguageServers(FStarPluginConstants.LANGUAGE_SERVER_ID)
        if (started.isEmpty()) return CompletableFuture.completedFuture(null)

        val uri = FStarUriUtils.toLspUri(file)
        val hoverParams = HoverParams(TextDocumentIdentifier(uri), Position(line, column))
        return manager.getLanguageServer(FStarPluginConstants.LANGUAGE_SERVER_ID)
            .thenCompose { item ->
                if (item == null) {
                    CompletableFuture.completedFuture(null)
                } else {
                    item.initializedServer.thenCompose { ls ->
                        ls.textDocumentService.hover(hoverParams)
                    }
                }
            }
            .exceptionally { e ->
                logger.debug("Hover query failed for $uri:$line:$column", e)
                null
            }
    }

    /**
     * Forwards settings via `workspace/didChangeConfiguration`. In `fstar-vscode-assistant`,
     * receiving this notification causes the server to pull fresh settings via `workspace/configuration`
     * from [FStarLanguageClient].
     */
    fun notifyConfigurationChanged() {
        if (project.isDisposed) return
        val manager = LanguageServerManager.getInstance(project)
        val started = manager.getStartedLanguageServers(FStarPluginConstants.LANGUAGE_SERVER_ID)
        if (started.isEmpty()) return

        val settingsJson = JsonObject().apply {
            add(
                FStarPluginConstants.CONFIG_SECTION,
                FStarJsonCodec.gson.toJsonTree(FStarEffectiveSettings.forProject(project).toLspServerSettings()),
            )
        }
        val params = DidChangeConfigurationParams(settingsJson)

        for (item in started) {
            item.initializedServer
                .thenAccept { ls -> ls.workspaceService.didChangeConfiguration(params) }
                .exceptionally { e ->
                    logger.warn("Failed to send workspace/didChangeConfiguration to F* language server", e)
                    null
                }
        }
    }

    fun restartLanguageServer() {
        if (project.isDisposed) return
        val manager = LanguageServerManager.getInstance(project)
        val options = LanguageServerManager.StartOptions()
            .setForceStart(true)
            .setForceRestart(true)
        manager.start(FStarPluginConstants.LANGUAGE_SERVER_ID, options)
    }

    private fun withFStarServer(action: (FStarLanguageServer) -> Unit) {
        if (project.isDisposed) return
        val manager = LanguageServerManager.getInstance(project)
        manager.getLanguageServer(FStarPluginConstants.LANGUAGE_SERVER_ID)
            .thenCompose { item ->
                if (item == null) {
                    CompletableFuture.completedFuture(null)
                } else {
                    item.initializedServer
                }
            }
            .thenAccept { ls ->
                val fstarServer = ls as? FStarLanguageServer
                if (fstarServer != null) {
                    action(fstarServer)
                } else if (ls != null) {
                    logger.warn("Unexpected LanguageServer implementation: ${ls.javaClass.name}")
                }
            }
            .exceptionally { e ->
                logger.warn("Failed dispatching F* LSP notification", e)
                null
            }
    }

    private fun withAnyStartedFStarServer(action: (FStarLanguageServer) -> Unit) {
        if (project.isDisposed) return
        val manager = LanguageServerManager.getInstance(project)
        val started = manager.getStartedLanguageServers(FStarPluginConstants.LANGUAGE_SERVER_ID)
        for (item in started) {
            item.initializedServer
                .thenAccept { ls ->
                    (ls as? FStarLanguageServer)?.let(action)
                }
                .exceptionally { e ->
                    logger.warn("Failed dispatching F* LSP notification to started server", e)
                    null
                }
        }
    }

    private fun <T> requestFStarServer(
        request: (FStarLanguageServer) -> CompletableFuture<T>,
    ): CompletableFuture<T?> {
        if (project.isDisposed) return CompletableFuture.completedFuture(null)
        val manager = LanguageServerManager.getInstance(project)
        return manager.getLanguageServer(FStarPluginConstants.LANGUAGE_SERVER_ID)
            .thenCompose { item ->
                if (item == null) {
                    CompletableFuture.completedFuture<T?>(null)
                } else {
                    item.initializedServer.thenCompose { ls ->
                        val fstarServer = ls as? FStarLanguageServer
                        if (fstarServer != null) {
                            request(fstarServer)
                        } else {
                            CompletableFuture.completedFuture(null)
                        }
                    }
                }
            }
            .exceptionally { e ->
                logger.warn("F* LSP request failed", e)
                null
            }
    }

    companion object {
        fun getInstance(project: Project): FStarLspService =
            project.getService(FStarLspService::class.java)
    }
}
