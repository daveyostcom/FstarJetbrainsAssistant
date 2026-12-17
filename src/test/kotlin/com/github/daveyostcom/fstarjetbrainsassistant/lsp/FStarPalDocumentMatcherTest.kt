package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class FStarPalDocumentMatcherTest {

    @Test
    fun `matches c and h files only when an enclosing directory contains pal config json`() {
        val tempRoot = Files.createTempDirectory("fstar-pal-matcher-test-")
        try {
            // Directory WITHOUT pal.config.json -> normal C/C++ project must never match
            val normalProject = Files.createDirectories(tempRoot.resolve("normal-c-project"))
            val normalC = Files.writeString(normalProject.resolve("main.c"), "int main() { return 0; }\n")
            val normalH = Files.writeString(normalProject.resolve("util.h"), "#pragma once\n")
            assertFalse(FStarPalDocumentMatcher.isPalPath(normalC, stopAtRoot = normalProject))
            assertFalse(FStarPalDocumentMatcher.isPalPath(normalH, stopAtRoot = normalProject))
            assertNull(FStarPalDocumentMatcher.findEnclosingPalConfig(normalC, stopAtRoot = normalProject))

            // Directory WITH pal.config.json -> .c and .h in same dir or nested subdirs match
            val palProject = Files.createDirectories(tempRoot.resolve("pal-project"))
            val palConfig = Files.writeString(palProject.resolve("pal.config.json"), "{}")
            val rootC = Files.writeString(palProject.resolve("verified.c"), "int f(int x) { return x; }\n")
            val nestedDir = Files.createDirectories(palProject.resolve("include/sub"))
            val nestedH = Files.writeString(nestedDir.resolve("verified.h"), "int f(int x);\n")

            assertTrue(FStarPalDocumentMatcher.isPalPath(rootC, stopAtRoot = palProject))
            assertTrue(FStarPalDocumentMatcher.isPalPath(nestedH, stopAtRoot = palProject))
            assertEquals(palConfig, FStarPalDocumentMatcher.findEnclosingPalConfig(nestedH, stopAtRoot = palProject))

            // Non-C/H files inside a PAL project must NOT match FStarPalDocumentMatcher
            for (nonPalName in listOf("app.cpp", "app.hpp", "notes.txt", "Program.fs", "Demo.fst", "pal.config.json")) {
                val file = Files.writeString(palProject.resolve(nonPalName), "")
                assertFalse(
                    "Expected $nonPalName NOT to match FStarPalDocumentMatcher",
                    FStarPalDocumentMatcher.isPalPath(file, stopAtRoot = palProject),
                )
            }
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun `respects project root boundary so outer pal config json does not affect unrelated inner C project`() {
        val tempRoot = Files.createTempDirectory("fstar-pal-boundary-test-")
        try {
            Files.writeString(tempRoot.resolve("pal.config.json"), "{}")
            val unrelatedInner = Files.createDirectories(tempRoot.resolve("unrelated-c-repo"))
            val innerC = Files.writeString(unrelatedInner.resolve("driver.c"), "void init(void) {}\n")

            assertFalse(FStarPalDocumentMatcher.isPalPath(innerC, stopAtRoot = unrelatedInner))
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }
}
