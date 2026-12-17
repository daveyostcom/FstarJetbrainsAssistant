package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import org.eclipse.lsp4j.jsonrpc.services.JsonNotification
import org.eclipse.lsp4j.jsonrpc.services.JsonRequest
import org.eclipse.lsp4j.services.LanguageServer
import java.util.concurrent.CompletableFuture

/**
 * Custom LSP4J server interface exposing every client -> server JSON-RPC extension
 * defined in `fstar-vscode-assistant/lspserver/src/fstarLspExtensions.ts`.
 */
interface FStarLanguageServer : LanguageServer {

    @JsonNotification("$/fstar/verifyToPosition")
    fun verifyToPosition(params: VerifyToPositionParams)

    @JsonNotification("$/fstar/verifyAll")
    fun verifyAll(params: VerifyAllParams)

    @JsonNotification("$/fstar/restart")
    fun restart(params: RestartParams)

    @JsonNotification("$/fstar/killAndRestartSolver")
    fun killAndRestartSolver(params: KillAndRestartSolverParams)

    @JsonNotification("$/fstar/killAll")
    fun killAll(params: KillAllParams)

    @JsonRequest("$/fstar/getTranslatedFst")
    fun getTranslatedFst(params: GetTranslatedFstParams): CompletableFuture<GetTranslatedFstResponse?>

    @JsonRequest("$/fstar/getFStarExe")
    fun getFStarExe(params: GetFStarExeParams): CompletableFuture<GetFStarExeResponse>
}
