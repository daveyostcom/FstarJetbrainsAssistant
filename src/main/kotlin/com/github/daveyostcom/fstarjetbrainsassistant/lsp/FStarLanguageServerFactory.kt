package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.intellij.openapi.project.Project
import com.redhat.devtools.lsp4ij.LanguageServerFactory
import com.redhat.devtools.lsp4ij.client.LanguageClientImpl
import com.redhat.devtools.lsp4ij.server.StreamConnectionProvider
import org.eclipse.lsp4j.services.LanguageServer

class FStarLanguageServerFactory : LanguageServerFactory {

    override fun createConnectionProvider(project: Project): StreamConnectionProvider =
        FStarServerConnectionProvider(project)

    override fun createLanguageClient(project: Project): LanguageClientImpl =
        FStarLanguageClient(project)

    override fun getServerInterface(): Class<out LanguageServer> =
        FStarLanguageServer::class.java
}
