package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarLspService
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarUriUtils
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class FStarToolchainInfo(
    val fstarExe: String?,
    val versionSummary: String?,
    val configFilePath: String?,
    val fromLspServer: Boolean = false,
)

/**
 * Queries and caches per-file effective `fstar.exe` toolchain details via `$/fstar/getFStarExe`,
 * `<fstar_exe> --version`, and nearest `*.fst.config.json` / `pal.config.json` / `Makefile`.
 */
@Service(Service.Level.PROJECT)
class FStarToolchainInfoService(private val project: Project) : Disposable {
    private val logger = Logger.getInstance(FStarToolchainInfoService::class.java)

    private val cacheByUri = ConcurrentHashMap<String, FStarToolchainInfo>()
    private val inFlightUris = ConcurrentHashMap.newKeySet<String>()

    init {
        project.messageBus.connect(this).subscribe(
            FStarConfigChangeListener.TOPIC,
            object : FStarConfigChangeListener {
                override fun onConfigChanged(configFile: VirtualFile) {
                    invalidateAll()
                }
            },
        )
    }

    fun getCachedInfo(file: VirtualFile): FStarToolchainInfo? {
        val uri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
        return cacheByUri[uri]
    }

    fun invalidate(file: VirtualFile) {
        val uri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
        cacheByUri.remove(uri)
        inFlightUris.remove(uri)
    }

    fun invalidateAll() {
        cacheByUri.clear()
        inFlightUris.clear()
    }

    /**
     * Populates the cache asynchronously if no entry is cached yet for [file].
     */
    fun prefetchIfAbsent(file: VirtualFile, onResolved: ((FStarToolchainInfo) -> Unit)? = null) {
        if (project.isDisposed) return
        val uri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
        val existing = cacheByUri[uri]
        if (existing != null) {
            onResolved?.invoke(existing)
            return
        }
        if (!inFlightUris.add(uri)) return

        inspectToolchain(file).whenComplete { info, _ ->
            inFlightUris.remove(uri)
            if (info != null && !project.isDisposed) {
                onResolved?.invoke(info)
            }
        }
    }

    /**
     * Queries `$/fstar/getFStarExe`, runs `<fstar_exe> --version` with a short timeout on a
     * pooled background thread, locates the nearest F* config file, and updates the cache.
     */
    fun inspectToolchain(file: VirtualFile): CompletableFuture<FStarToolchainInfo> {
        if (project.isDisposed) {
            return CompletableFuture.completedFuture(FStarToolchainInfo(null, null, null))
        }
        val uri = FStarUriUtils.normalizeUri(FStarUriUtils.toLspUri(file))
        val resultFuture = CompletableFuture<FStarToolchainInfo>()

        FStarLspService.getInstance(project)
            .getFStarExe(file)
            .whenComplete { response, err ->
                if (err != null) {
                    logger.debug("$/fstar/getFStarExe failed for $uri", err)
                }
                val serverExe = response?.fstarExe?.trim()?.takeIf { it.isNotEmpty() }
                val effectiveExe = serverExe ?: FStarEffectiveSettings.forProject(project).resolveEffectiveFStarPath()

                ApplicationManager.getApplication().executeOnPooledThread {
                    val version = effectiveExe?.let { runVersionCommand(it) }
                    val filePath = runCatching { Path.of(file.path) }.getOrNull()
                    val rootPath = project.basePath?.let { runCatching { Path.of(it) }.getOrNull() }
                    val configPath = filePath?.let { findNearestConfigFile(it, rootPath)?.toString() }

                    val info = FStarToolchainInfo(
                        fstarExe = effectiveExe,
                        versionSummary = version,
                        configFilePath = configPath,
                        fromLspServer = serverExe != null,
                    )
                    cacheByUri[uri] = info
                    resultFuture.complete(info)
                }
            }

        return resultFuture
    }

    private fun runVersionCommand(fstarExe: String): String? {
        var process: Process? = null
        return try {
            process = ProcessBuilder(fstarExe, "--version")
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(VERSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return null
            }
            val output = process.inputStream.readAllBytes().toString(StandardCharsets.UTF_8)
            parseVersionOutput(output)
        } catch (e: Exception) {
            logger.debug("Failed running `$fstarExe --version`", e)
            null
        } finally {
            process?.destroyForcibly()
        }
    }

    override fun dispose() {
        invalidateAll()
    }

    companion object {
        private const val VERSION_TIMEOUT_SECONDS: Long = 5L

        fun getInstance(project: Project): FStarToolchainInfoService =
            project.getService(FStarToolchainInfoService::class.java)

        /**
         * Walks upward from [filePath]'s parent directory (up to [stopAtRoot] inclusive if provided)
         * looking for `*.fst.config.json`, `.fst.config.json`, `pal.config.json`, or `Makefile`.
         * Within any single directory, JSON config files take precedence over `Makefile`.
         */
        fun findNearestConfigFile(filePath: Path, stopAtRoot: Path? = null): Path? {
            val normalizedStop = stopAtRoot?.toAbsolutePath()?.normalize()
            var dir: Path? = if (Files.isDirectory(filePath)) {
                filePath.toAbsolutePath().normalize()
            } else {
                filePath.toAbsolutePath().normalize().parent
            }

            while (dir != null) {
                if (Files.isDirectory(dir)) {
                    val entries = runCatching {
                        Files.list(dir).use { stream -> stream.toList() }
                    }.getOrDefault(emptyList())

                    val fstConfig = entries
                        .filter { Files.isRegularFile(it) }
                        .filter { FStarConfigJsonSchemaProviderFactory.matchesFstConfigFileName(it.fileName.toString()) }
                        .minByOrNull { it.fileName.toString() }
                    if (fstConfig != null) return fstConfig

                    val palConfig = entries
                        .firstOrNull {
                            Files.isRegularFile(it) &&
                                FStarConfigJsonSchemaProviderFactory.matchesPalConfigFileName(it.fileName.toString())
                        }
                    if (palConfig != null) return palConfig

                    val makefile = entries
                        .firstOrNull {
                            Files.isRegularFile(it) &&
                                it.fileName.toString().equals("Makefile", ignoreCase = true)
                        }
                    if (makefile != null) return makefile
                }

                if (normalizedStop != null && dir == normalizedStop) {
                    break
                }
                dir = dir.parent
            }
            return null
        }

        /**
         * Extracts a concise single-line version summary from `fstar.exe --version` output.
         */
        fun parseVersionOutput(raw: String): String? {
            val lines = raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
            if (lines.isEmpty()) return null

            val firstLine = lines.first()
            val commitLine = lines.drop(1).firstOrNull { it.startsWith("commit=", ignoreCase = true) }
            return if (commitLine != null) {
                "$firstLine ($commitLine)"
            } else {
                firstLine
            }
        }

        fun formatInfoForDisplay(fileName: String, info: FStarToolchainInfo): String = buildString {
            appendLine("File: $fileName")
            val exeLabel = info.fstarExe ?: "Not resolved (check PATH or F* Settings)"
            val sourceSuffix = if (info.fromLspServer) " (via $/fstar/getFStarExe)" else ""
            appendLine("fstar.exe: $exeLabel$sourceSuffix")
            if (!info.versionSummary.isNullOrBlank()) {
                appendLine("Version: ${info.versionSummary}")
            }
            append("Config: ${info.configFilePath ?: "None found (using defaults)"}")
        }
    }
}
