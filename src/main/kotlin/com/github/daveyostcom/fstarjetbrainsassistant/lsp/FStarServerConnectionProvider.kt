package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SystemInfo
import com.redhat.devtools.lsp4ij.server.OSProcessStreamConnectionProvider
import com.github.daveyostcom.fstarjetbrainsassistant.FStarResourceLocator
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarEffectiveSettings
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarSettingsState
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Launches `node -r <stdio-shim.js> <fstar-vscode-assistant/lspserver/out/main.js> --stdio`
 * using the configured Node.js, F*, and server paths.
 */
class FStarServerConnectionProvider(private val project: Project) : OSProcessStreamConnectionProvider() {
    private val logger = Logger.getInstance(FStarServerConnectionProvider::class.java)

    init {
        configureCommandLine()
    }

    private fun configureCommandLine() {
        val settings = FStarSettingsState.getInstance()
        val nodePath = settings.resolveEffectiveNodePath()
        val serverJsPath = resolveServerJsPath(settings)
        val stdioShimPath = FStarResourceLocator.getStdioShimJsPath().toAbsolutePath().toString()

        val cmd = GeneralCommandLine()
            .withExePath(nodePath)
            .withParameters("-r", stdioShimPath, serverJsPath, "--stdio")
            .withCharset(StandardCharsets.UTF_8)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)

        val basePath = project.basePath
        if (!basePath.isNullOrBlank()) {
            val workDir = File(basePath)
            if (workDir.isDirectory) {
                cmd.withWorkDirectory(workDir)
            }
        }

        val pathPrependDirs = mutableListOf<String>()
        val fstarPath = FStarEffectiveSettings.forProject(project).resolveEffectiveFStarPath()
        if (!fstarPath.isNullOrBlank()) {
            val fstarFile = Path.of(fstarPath).toAbsolutePath().normalize()
            if (Files.isRegularFile(fstarFile)) {
                val fileName = fstarFile.fileName?.toString()
                if (!SystemInfo.isWindows && fileName != null && fileName != "fstar.exe") {
                    ensureFStarExeSymlinkDir(fstarFile)?.let { pathPrependDirs.add(it.toString()) }
                }
                fstarFile.parent?.let { pathPrependDirs.add(it.toString()) }
            }
        }

        val nodeFile = runCatching { Path.of(nodePath) }.getOrNull()
        if (nodeFile != null && nodeFile.isAbsolute && Files.isRegularFile(nodeFile)) {
            nodeFile.parent?.let { pathPrependDirs.add(it.toString()) }
        }

        if (pathPrependDirs.isNotEmpty()) {
            val existingPath = cmd.effectiveEnvironment["PATH"] ?: System.getenv("PATH").orEmpty()
            val merged = (pathPrependDirs.distinct() + existingPath.split(File.pathSeparatorChar).filter { it.isNotBlank() })
                .distinct()
                .joinToString(File.pathSeparator)
            cmd.withEnvironment("PATH", merged)
        }

        logger.info("Configured F* LSP command: ${cmd.commandLineString}")
        commandLine = cmd
    }

    private fun resolveServerJsPath(settings: FStarSettingsState): String {
        val custom = settings.customServerJsPath.trim()
        if (!settings.useBundledServer && custom.isNotEmpty()) {
            return custom
        }
        return FStarResourceLocator.getBundledServerJsPath().toAbsolutePath().toString()
    }

    /**
     * `fstar-vscode-assistant` resolves `"fstar.exe"` on `PATH` by default when no `*.fst.config.json`
     * overrides `fstar_exe`. If a Unix user points Settings to a binary named `fstar`, we expose a
     * symlink `fstar.exe -> <configured binary>` in a private cache directory prepended to `PATH`.
     */
    private fun ensureFStarExeSymlinkDir(targetBinary: Path): Path? {
        return runCatching {
            val shimDir = Path.of(PathManager.getSystemPath(), "FstarJetbrainsAssistant", "fstar-bin-shim")
            Files.createDirectories(shimDir)
            val linkPath = shimDir.resolve("fstar.exe")
            if (Files.exists(linkPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                Files.delete(linkPath)
            }
            Files.createSymbolicLink(linkPath, targetBinary)
            shimDir
        }.onFailure { e ->
            logger.warn("Failed to create fstar.exe compatibility symlink for $targetBinary", e)
        }.getOrNull()
    }
}
