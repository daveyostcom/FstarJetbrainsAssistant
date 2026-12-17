package com.github.daveyostcom.fstarjetbrainsassistant.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class FStarToolchainInfoServiceTest {

    @Test
    fun `finds nearest fst config, pal config, or Makefile walking upward and respects root boundary`() {
        val tempRoot = Files.createTempDirectory("fstar-toolchain-test-")
        try {
            val outerConfig = Files.writeString(tempRoot.resolve("outer.fst.config.json"), "{}")
            val projectRoot = Files.createDirectories(tempRoot.resolve("project"))
            val subDir = Files.createDirectories(projectRoot.resolve("src/nested"))
            val sampleFile = Files.writeString(subDir.resolve("Demo.fst"), "module Demo\n")

            // Stopping at projectRoot must NOT escape to outerConfig
            assertNull(FStarToolchainInfoService.findNearestConfigFile(sampleFile, stopAtRoot = projectRoot))

            // Without stopAtRoot, walks up to outerConfig
            assertEquals(outerConfig, FStarToolchainInfoService.findNearestConfigFile(sampleFile))

            // Makefile in projectRoot is discovered
            val makefile = Files.writeString(projectRoot.resolve("Makefile"), "all:\n")
            assertEquals(makefile, FStarToolchainInfoService.findNearestConfigFile(sampleFile, stopAtRoot = projectRoot))

            // *.fst.config.json in same directory takes precedence over Makefile
            val projectConfig = Files.writeString(projectRoot.resolve("demo.fst.config.json"), "{}")
            assertEquals(projectConfig, FStarToolchainInfoService.findNearestConfigFile(sampleFile, stopAtRoot = projectRoot))

            // Closer pal.config.json in src/ wins over projectRoot's demo.fst.config.json
            val palConfig = Files.writeString(projectRoot.resolve("src/pal.config.json"), "{}")
            assertEquals(palConfig, FStarToolchainInfoService.findNearestConfigFile(sampleFile, stopAtRoot = projectRoot))
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun `parses fstar version output cleanly and handles empty or malformed strings`() {
        val multiLine = """
            F* 2025.03.25~dev
            platform=Darwin_arm64
            compiler=OCaml 4.14.2
            date=2025-03-25
            commit=abc1234
        """.trimIndent()
        assertEquals("F* 2025.03.25~dev (commit=abc1234)", FStarToolchainInfoService.parseVersionOutput(multiLine))

        assertEquals("F* 2025.01.01", FStarToolchainInfoService.parseVersionOutput("  F* 2025.01.01  \n"))
        assertNull(FStarToolchainInfoService.parseVersionOutput(""))
        assertNull(FStarToolchainInfoService.parseVersionOutput("   \n\t  "))
    }

    @Test
    fun `formats toolchain info for display with resolved and unresolved states`() {
        val resolved = FStarToolchainInfo(
            fstarExe = "/usr/local/bin/fstar.exe",
            versionSummary = "F* 2025.03.25~dev",
            configFilePath = "/repo/project.fst.config.json",
            fromLspServer = true,
        )
        val display = FStarToolchainInfoService.formatInfoForDisplay("Playground.fst", resolved)
        assertTrue(display.contains("File: Playground.fst"))
        assertTrue(display.contains("/usr/local/bin/fstar.exe (via \$/fstar/getFStarExe)"))
        assertTrue(display.contains("Version: F* 2025.03.25~dev"))
        assertTrue(display.contains("Config: /repo/project.fst.config.json"))

        val unresolved = FStarToolchainInfo(null, null, null, fromLspServer = false)
        val unresolvedDisplay = FStarToolchainInfoService.formatInfoForDisplay("Scratch.fst", unresolved)
        assertTrue(unresolvedDisplay.contains("Not resolved"))
        assertTrue(unresolvedDisplay.contains("None found"))
    }
}
