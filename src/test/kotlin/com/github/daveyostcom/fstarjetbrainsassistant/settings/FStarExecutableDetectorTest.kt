package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.util.SystemInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class FStarExecutableDetectorTest {

    @Test
    fun `detects fstar_exe ahead of fstar on PATH and rejects non-executable files on Unix`() {
        val tempRoot = Files.createTempDirectory("fstar-detector-test")
        try {
            val nonExecDir = Files.createDirectories(tempRoot.resolve("nonexec"))
            val binDir = Files.createDirectories(tempRoot.resolve("bin"))

            val nonExecFstar = nonExecDir.resolve("fstar.exe")
            Files.writeString(nonExecFstar, "#!/bin/sh\n")
            if (!SystemInfo.isWindows) {
                Files.setPosixFilePermissions(nonExecFstar, PosixFilePermissions.fromString("rw-r--r--"))
            }

            val fstarPlain = binDir.resolve("fstar")
            val fstarExe = binDir.resolve("fstar.exe")
            Files.writeString(fstarPlain, "#!/bin/sh\n")
            Files.writeString(fstarExe, "#!/bin/sh\n")
            if (!SystemInfo.isWindows) {
                Files.setPosixFilePermissions(fstarPlain, PosixFilePermissions.fromString("rwxr-xr-x"))
                Files.setPosixFilePermissions(fstarExe, PosixFilePermissions.fromString("rwxr-xr-x"))
            }

            val syntheticPath = listOf(nonExecDir, binDir).joinToString(File.pathSeparator) { it.toString() }
            val detected = FStarExecutableDetector.detectFStarExecutable(
                envPath = syntheticPath,
                userHome = tempRoot.toString(),
            )
            assertEquals(fstarExe.toAbsolutePath().toString(), detected)
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun `falls back to opam default bin when PATH does not contain fstar`() {
        val tempHome = Files.createTempDirectory("fstar-opam-home")
        try {
            val opamBin = Files.createDirectories(tempHome.resolve(".opam/default/bin"))
            val opamFstar = opamBin.resolve("fstar.exe")
            Files.writeString(opamFstar, "#!/bin/sh\n")
            if (!SystemInfo.isWindows) {
                Files.setPosixFilePermissions(opamFstar, PosixFilePermissions.fromString("rwxr-xr-x"))
            }

            val detected = FStarExecutableDetector.detectFStarExecutable(
                envPath = tempHome.resolve("empty-path").toString(),
                userHome = tempHome.toString(),
            )
            assertEquals(opamFstar.toAbsolutePath().toString(), detected)
        } finally {
            tempHome.toFile().deleteRecursively()
        }
    }

    @Test
    fun `isExecutableFile rejects blank paths and missing binaries`() {
        assertEquals(false, FStarExecutableDetector.isExecutableFile(null))
        assertEquals(false, FStarExecutableDetector.isExecutableFile("   "))
        assertEquals(false, FStarExecutableDetector.isExecutableFile("/nonexistent/path/to/fstar.exe"))
        assertNull(
            FStarExecutableDetector.detectNodeExecutable(
                envPath = "",
                userHome = "/nonexistent-home-dir-for-test",
            )?.takeIf { !FStarExecutableDetector.isExecutableFile(it) },
        )
    }
}
