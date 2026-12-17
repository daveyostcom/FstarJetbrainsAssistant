package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.redhat.devtools.lsp4ij.AbstractDocumentMatcher
import java.nio.file.Files
import java.nio.file.Path

/**
 * Conditional LSP4IJ [com.redhat.devtools.lsp4ij.DocumentMatcher] for Proof Annotation Language
 * (PAL) `.c` and `.h` files.
 *
 * Matches a `.c` or `.h` file **only** when an enclosing directory (walking up to the project root
 * inclusive) contains `pal.config.json`, matching `fstar-vscode-assistant`'s
 * `getOrCreatePalProjectState` logic so normal C/C++ projects in Rider are completely unaffected.
 */
class FStarPalDocumentMatcher : AbstractDocumentMatcher() {

    override fun match(file: VirtualFile, project: Project): Boolean {
        return isPalFile(file, project)
    }

    companion object {
        const val PAL_CONFIG_FILE_NAME: String = "pal.config.json"
        private val PAL_EXTENSIONS = setOf("c", "h")

        fun isPalFile(file: VirtualFile?, project: Project?): Boolean {
            if (file == null || file.isDirectory) return false
            val ext = file.extension?.lowercase() ?: return false
            if (ext !in PAL_EXTENSIONS) return false

            val stopRoot = project?.basePath?.let { runCatching { Path.of(it) }.getOrNull() }
            val filePath = runCatching { Path.of(file.path) }.getOrNull() ?: return false
            return isPalPath(filePath, stopRoot)
        }

        /**
         * Pure filesystem check: returns true iff [filePath] has a `.c` or `.h` extension and
         * an enclosing directory (stopping at [stopAtRoot] inclusive if provided) contains a
         * regular `pal.config.json` file.
         */
        fun isPalPath(filePath: Path, stopAtRoot: Path? = null): Boolean {
            val fileName = filePath.fileName?.toString() ?: return false
            val dotIdx = fileName.lastIndexOf('.')
            if (dotIdx <= 0 || dotIdx == fileName.length - 1) return false
            val ext = fileName.substring(dotIdx + 1).lowercase()
            if (ext !in PAL_EXTENSIONS) return false

            return findEnclosingPalConfig(filePath, stopAtRoot) != null
        }

        fun findEnclosingPalConfig(filePath: Path, stopAtRoot: Path? = null): Path? {
            val normalizedStop = stopAtRoot?.toAbsolutePath()?.normalize()
            var dir: Path? = if (Files.isDirectory(filePath)) {
                filePath.toAbsolutePath().normalize()
            } else {
                filePath.toAbsolutePath().normalize().parent
            }

            while (dir != null) {
                val candidate = dir.resolve(PAL_CONFIG_FILE_NAME)
                if (Files.isRegularFile(candidate)) {
                    return candidate
                }
                if (normalizedStop != null && dir == normalizedStop) {
                    break
                }
                dir = dir.parent
            }
            return null
        }
    }
}
