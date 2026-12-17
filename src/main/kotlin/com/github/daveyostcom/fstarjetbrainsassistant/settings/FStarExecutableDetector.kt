package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.util.SystemInfo
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * Auto-detects `fstar.exe` / `fstar` and `node` binaries across PATH and common
 * macOS/Linux/Windows installation locations (including opam switches, Homebrew, and nvm).
 */
object FStarExecutableDetector {

    fun detectFStarExecutable(
        envPath: String? = System.getenv("PATH"),
        userHome: String? = System.getProperty("user.home"),
    ): String? {
        val candidateNames = if (SystemInfo.isWindows) {
            listOf("fstar.exe", "fstar.bat", "fstar")
        } else {
            listOf("fstar.exe", "fstar")
        }

        findOnPath(candidateNames, envPath)?.let { return it }

        val extraDirs = buildList {
            if (!userHome.isNullOrBlank()) {
                val opamDir = Path.of(userHome, ".opam")
                add(opamDir.resolve("default/bin"))
                if (Files.isDirectory(opamDir)) {
                    runCatching {
                        Files.list(opamDir).use { stream ->
                            stream.filter { Files.isDirectory(it) }
                                .map { it.resolve("bin") }
                                .filter { Files.isDirectory(it) }
                                .forEach { add(it) }
                        }
                    }
                }
                add(Path.of(userHome, ".local/bin"))
            }
            if (!SystemInfo.isWindows) {
                add(Path.of("/opt/homebrew/bin"))
                add(Path.of("/usr/local/bin"))
                add(Path.of("/usr/bin"))
            }
        }

        return findInDirs(candidateNames, extraDirs)
    }

    fun detectNodeExecutable(
        envPath: String? = System.getenv("PATH"),
        userHome: String? = System.getProperty("user.home"),
    ): String? {
        val candidateNames = if (SystemInfo.isWindows) listOf("node.exe", "node.cmd", "node") else listOf("node")

        findOnPath(candidateNames, envPath)?.let { return it }

        val extraDirs = buildList {
            if (!SystemInfo.isWindows) {
                add(Path.of("/opt/homebrew/bin"))
                add(Path.of("/usr/local/bin"))
                add(Path.of("/usr/bin"))
            }
            if (!userHome.isNullOrBlank()) {
                val nvmVersions = Path.of(userHome, ".nvm/versions/node")
                if (Files.isDirectory(nvmVersions)) {
                    runCatching {
                        Files.list(nvmVersions).use { stream ->
                            stream.filter { Files.isDirectory(it) }
                                .sorted(Comparator.reverseOrder())
                                .map { it.resolve("bin") }
                                .filter { Files.isDirectory(it) }
                                .forEach { add(it) }
                        }
                    }
                }
                add(Path.of(userHome, ".volta/bin"))
                add(Path.of(userHome, ".asdf/shims"))
                add(Path.of(userHome, ".fnm/current/bin"))
            }
        }

        return findInDirs(candidateNames, extraDirs)
    }

    fun isExecutableFile(pathStr: String?): Boolean {
        if (pathStr.isNullOrBlank()) return false
        val path = runCatching { Path.of(pathStr.trim()) }.getOrNull() ?: return false
        return Files.isRegularFile(path) && (SystemInfo.isWindows || Files.isExecutable(path))
    }

    private fun findOnPath(names: List<String>, envPath: String?): String? {
        if (envPath.isNullOrBlank()) return null
        val dirs = envPath.split(File.pathSeparatorChar)
            .filter { it.isNotBlank() }
            .mapNotNull { runCatching { Path.of(it) }.getOrNull() }
        return findInDirs(names, dirs)
    }

    private fun findInDirs(names: List<String>, dirs: List<Path>): String? {
        for (dir in dirs) {
            for (name in names) {
                val candidate = dir.resolve(name)
                if (Files.isRegularFile(candidate) && (SystemInfo.isWindows || Files.isExecutable(candidate))) {
                    return candidate.toAbsolutePath().toString()
                }
            }
        }
        return null
    }
}
