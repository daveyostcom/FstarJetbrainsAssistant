package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.intellij.openapi.vfs.VirtualFile
import com.redhat.devtools.lsp4ij.LSPIJUtils
import java.net.URI
import java.nio.file.Path

/**
 * Normalizes file URIs between IntelliJ VFS, LSP4IJ, and fstar-vscode-assistant
 * (which uses `vscode-uri`) so lookups in client-side verification maps always match.
 */
object FStarUriUtils {
    fun toLspUri(file: VirtualFile): String = LSPIJUtils.toUriAsString(file)

    fun normalizeUri(uri: String): String {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return trimmed
        return runCatching {
            val parsed = URI.create(trimmed)
            if (parsed.scheme.equals("file", ignoreCase = true)) {
                Path.of(parsed).toAbsolutePath().normalize().toUri().toString()
            } else {
                parsed.normalize().toString()
            }
        }.getOrElse { trimmed }
    }

    fun toVirtualFile(uri: String): VirtualFile? {
        return runCatching {
            val parsed = URI.create(uri)
            if (parsed.scheme.equals("file", ignoreCase = true)) {
                LSPIJUtils.findResourceFor(Path.of(parsed).toFile())
            } else {
                LSPIJUtils.findResourceFor(uri)
            }
        }.getOrNull()
    }
}
