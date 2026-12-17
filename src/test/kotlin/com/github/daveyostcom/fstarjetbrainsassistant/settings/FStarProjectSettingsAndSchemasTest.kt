package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class FStarProjectSettingsAndSchemasTest {

    @Test
    fun `resolves project overrides over application defaults and falls back when project fstarExePath is blank`() {
        val app = FStarSettingsState().apply {
            fstarExePath = "/opt/fstar/bin/fstar.exe"
            flyCheck = true
            verifyOnOpen = false
            verifyOnSave = true
            showLightCheckIcon = true
            autoUpdateProofState = true
            debug = false
        }
        val project = FStarProjectSettingsState().apply {
            useProjectOverrides = false
            fstarExePath = "/custom/project/fstar.exe"
            flyCheck = false
            verifyOnOpen = true
            verifyOnSave = false
            showLightCheckIcon = false
            autoUpdateProofState = false
            debug = true
        }

        // Disabled overrides -> pure app defaults
        val fromApp = FStarEffectiveSettings.resolve(app, project)
        assertEquals("/opt/fstar/bin/fstar.exe", fromApp.fstarExePath)
        assertTrue(fromApp.flyCheck)
        assertFalse(fromApp.verifyOnOpen)
        assertTrue(fromApp.verifyOnSave)
        assertTrue(fromApp.showLightCheckIcon)
        assertTrue(fromApp.autoUpdateProofState)
        assertFalse(fromApp.debug)

        // Enabled overrides -> project settings take precedence
        project.useProjectOverrides = true
        val fromProject = FStarEffectiveSettings.resolve(app, project)
        assertEquals("/custom/project/fstar.exe", fromProject.fstarExePath)
        assertFalse(fromProject.flyCheck)
        assertTrue(fromProject.verifyOnOpen)
        assertFalse(fromProject.verifyOnSave)
        assertFalse(fromProject.showLightCheckIcon)
        assertFalse(fromProject.autoUpdateProofState)
        assertTrue(fromProject.debug)

        val lsp = fromProject.toLspServerSettings()
        assertFalse(lsp.flyCheck)
        assertTrue(lsp.verifyOnOpen)
        assertFalse(lsp.verifyOnSave)
        assertFalse(lsp.showLightCheckIcon)
        assertTrue(lsp.debug)

        // Blank project fstarExePath inherits app fstarExePath even when overrides are enabled
        project.fstarExePath = "   "
        val fallbackExe = FStarEffectiveSettings.resolve(app, project)
        assertEquals("/opt/fstar/bin/fstar.exe", fallbackExe.fstarExePath)
    }

    @Test
    fun `matches fst config and pal config file names and rejects unrelated json files`() {
        assertTrue(FStarConfigJsonSchemaProviderFactory.matchesFstConfigFileName("project.fst.config.json"))
        assertTrue(FStarConfigJsonSchemaProviderFactory.matchesFstConfigFileName(".fst.config.json"))
        assertTrue(FStarConfigJsonSchemaProviderFactory.matchesFstConfigFileName("MyApp.FST.CONFIG.JSON"))
        assertFalse(FStarConfigJsonSchemaProviderFactory.matchesFstConfigFileName("pal.config.json"))
        assertFalse(FStarConfigJsonSchemaProviderFactory.matchesFstConfigFileName("package.json"))
        assertFalse(FStarConfigJsonSchemaProviderFactory.matchesFstConfigFileName("fst.config.json"))

        assertTrue(FStarConfigJsonSchemaProviderFactory.matchesPalConfigFileName("pal.config.json"))
        assertTrue(FStarConfigJsonSchemaProviderFactory.matchesPalConfigFileName("PAL.CONFIG.JSON"))
        assertFalse(FStarConfigJsonSchemaProviderFactory.matchesPalConfigFileName("my.pal.config.json"))
        assertFalse(FStarConfigJsonSchemaProviderFactory.matchesPalConfigFileName("package.json"))

        assertTrue(FStarConfigJsonSchemaProviderFactory.isFStarConfigFileName("project.fst.config.json"))
        assertTrue(FStarConfigJsonSchemaProviderFactory.isFStarConfigFileName("pal.config.json"))
        assertFalse(FStarConfigJsonSchemaProviderFactory.isFStarConfigFileName("tsconfig.json"))
    }

    @Test
    fun `bundled json schemas parse cleanly and declare expected configuration properties`() {
        val fstStream = javaClass.getResourceAsStream(FStarConfigJsonSchemaProviderFactory.FST_CONFIG_SCHEMA_PATH)
        assertNotNull("Expected fst-config.schema.json on classpath", fstStream)
        val fstJson = fstStream!!.use {
            JsonParser.parseString(String(it.readAllBytes(), StandardCharsets.UTF_8)).asJsonObject
        }
        assertEquals("object", fstJson["type"].asString)
        val fstProps = fstJson["properties"].asJsonObject
        for (prop in listOf("fstar_exe", "options", "include_dirs", "cwd")) {
            assertTrue("Expected property '$prop' in fst-config.schema.json", fstProps.has(prop))
        }

        val palStream = javaClass.getResourceAsStream(FStarConfigJsonSchemaProviderFactory.PAL_CONFIG_SCHEMA_PATH)
        assertNotNull("Expected pal-config.schema.json on classpath", palStream)
        val palJson = palStream!!.use {
            JsonParser.parseString(String(it.readAllBytes(), StandardCharsets.UTF_8)).asJsonObject
        }
        assertEquals("object", palJson["type"].asString)
        val palProps = palJson["properties"].asJsonObject
        for (prop in listOf("fstar_exe", "options", "include_dirs", "cwd")) {
            assertTrue("Expected property '$prop' in pal-config.schema.json", palProps.has(prop))
        }
    }

    @Test
    fun `config watcher json validation accepts valid objects and rejects partial edits`() {
        assertTrue(FStarConfigFileWatcher.isValidJsonObject("""{"fstar_exe":"fstar.exe","options":["--admit_smt_queries","true"]}"""))
        assertFalse(FStarConfigFileWatcher.isValidJsonObject(""))
        assertFalse(FStarConfigFileWatcher.isValidJsonObject("{ \"fstar_exe\": "))
        assertFalse(FStarConfigFileWatcher.isValidJsonObject("[1, 2, 3]"))
        assertFalse(FStarConfigFileWatcher.isValidJsonObject("\"string\""))
    }
}
