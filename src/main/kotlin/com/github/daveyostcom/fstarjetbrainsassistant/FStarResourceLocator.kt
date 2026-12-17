package com.github.daveyostcom.fstarjetbrainsassistant

import com.intellij.ide.plugins.PluginManagerCore
import com.intellij.openapi.application.PathManager
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Resolves bundled plugin assets (TextMate grammar bundle, compiled fstar-vscode-assistant server,
 * and stdio console.info preload shim) either directly from the installed plugin directory or by
 * extracting classpath resources into a versioned cache directory for dev/test environments.
 */
object FStarResourceLocator {
    private val textMateFiles = listOf(
        "package.json",
        "language-configuration.json",
        "syntaxes/fstar.tmLanguage.json",
    )

    private val lspFiles = listOf(
        "main.js",
        "stdio-shim.js",
    )

    fun getTextMateBundleDir(): Path {
        val pluginPath = PluginManagerCore.getPlugin(FStarPluginConstants.PLUGIN_ID)?.pluginPath
        if (pluginPath != null) {
            val bundledDir = pluginPath.resolve("textmate").resolve("fstar")
            if (Files.isRegularFile(bundledDir.resolve("package.json"))) {
                return bundledDir
            }
        }
        return extractResources("textmate/fstar", textMateFiles)
    }

    fun getBundledServerJsPath(): Path {
        val pluginPath = PluginManagerCore.getPlugin(FStarPluginConstants.PLUGIN_ID)?.pluginPath
        if (pluginPath != null) {
            val bundledFile = pluginPath.resolve("fstar-lsp").resolve("main.js")
            if (Files.isRegularFile(bundledFile)) {
                return bundledFile
            }
        }
        return extractResources("fstar-lsp", lspFiles).resolve("main.js")
    }

    fun getStdioShimJsPath(): Path {
        val pluginPath = PluginManagerCore.getPlugin(FStarPluginConstants.PLUGIN_ID)?.pluginPath
        if (pluginPath != null) {
            val bundledFile = pluginPath.resolve("fstar-lsp").resolve("stdio-shim.js")
            if (Files.isRegularFile(bundledFile)) {
                return bundledFile
            }
        }
        return extractResources("fstar-lsp", lspFiles).resolve("stdio-shim.js")
    }

    private fun extractResources(resourceRoot: String, relativeFiles: List<String>): Path {
        val version = PluginManagerCore.getPlugin(FStarPluginConstants.PLUGIN_ID)?.version ?: "dev"
        val targetRoot = Path.of(PathManager.getSystemPath(), "FstarJetbrainsAssistant", version, resourceRoot)
        for (rel in relativeFiles) {
            val targetFile = targetRoot.resolve(rel)
            if (Files.isRegularFile(targetFile) && Files.size(targetFile) > 0) {
                continue
            }
            val resourcePath = "$resourceRoot/$rel"
            val stream = FStarResourceLocator::class.java.classLoader.getResourceAsStream(resourcePath)
                ?: throw IOException("Missing bundled resource: $resourcePath")
            Files.createDirectories(targetFile.parent)
            stream.use { input ->
                Files.copy(input, targetFile, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        return targetRoot
    }
}
