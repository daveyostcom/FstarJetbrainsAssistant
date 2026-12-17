package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.github.daveyostcom.fstarjetbrainsassistant.FStarPluginConstants
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFileType
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarLanguage
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarParserDefinition
import org.jetbrains.jps.model.fileTypes.FileNameMatcherFactory
import org.jetbrains.plugins.textmate.TextMateBackedFileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Regression tests for `META-INF/plugin.xml` file type, parser definition, and LSP4IJ mappings.
 *
 * Ensures:
 * 1. [FStarFileType] does NOT implement [TextMateBackedFileType] (which would let TextMate's
 *    `EmptyLexer` collapse `.fst`/`.fsti` files into a single PSI leaf and break hover updates).
 * 2. `<lang.parserDefinition>` registers [FStarParserDefinition] for [FStarLanguage].
 * 3. `<fileNamePatternMapping>`, `<fileTypeMapping>`, and `<languageMapping>` bind `*.fst`/`*.fsti`
 *    to `fstarLanguageServer` with `languageId="fstar"`.
 */
class FStarPluginDescriptorMappingTest {

    @Test
    fun `plugin xml registers fileNamePatternMapping for fst and fsti and avoids TextMateBackedFileType`() {
        assertFalse(
            "FStarFileType must not implement TextMateBackedFileType so TextMate cannot replace it with EmptyLexer",
            TextMateBackedFileType::class.java.isAssignableFrom(FStarFileType::class.java),
        )

        val doc = loadPluginXml()
        val lspExtensions = findExtensions(doc, "com.redhat.devtools.lsp4ij")
        assertNotNull("Expected com.redhat.devtools.lsp4ij extensions block in plugin.xml", lspExtensions)

        val servers = childElements(lspExtensions!!, "server")
        val fstarServer = servers.firstOrNull { it.getAttribute("id") == FStarPluginConstants.LANGUAGE_SERVER_ID }
        assertNotNull("Expected <server id=\"${FStarPluginConstants.LANGUAGE_SERVER_ID}\">", fstarServer)
        assertEquals(
            FStarLanguageServerFactory::class.java.name,
            fstarServer!!.getAttribute("factoryClass"),
        )

        val patternMappings = childElements(lspExtensions, "fileNamePatternMapping")
            .filter { it.getAttribute("serverId") == FStarPluginConstants.LANGUAGE_SERVER_ID }
        val fstarPatternMappings = patternMappings.filter {
            it.getAttribute("languageId") == FStarPluginConstants.LSP_LANGUAGE_ID
        }
        assertTrue(
            "Expected at least one <fileNamePatternMapping> with languageId=\"${FStarPluginConstants.LSP_LANGUAGE_ID}\"",
            fstarPatternMappings.isNotEmpty(),
        )

        val palPatternMappings = patternMappings.filter { it.getAttribute("languageId") == "c" }
        assertEquals("Expected conditional PAL <fileNamePatternMapping> for *.c;*.h", 1, palPatternMappings.size)
        assertEquals("*.c;*.h", palPatternMappings[0].getAttribute("patterns"))
        assertEquals(FStarPalDocumentMatcher::class.java.name, palPatternMappings[0].getAttribute("documentMatcher"))

        val matcherFactory = FileNameMatcherFactory.getInstance()
        val matchers = fstarPatternMappings.flatMap { mapping ->
            mapping.getAttribute("patterns")
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { matcherFactory.createMatcher(it) }
        }

        // Positive cases: F* source and interface files (including standard library dotted module names)
        for (fstarFile in listOf("Playground.fst", "Playground.fsti", "FStar.List.Tot.Properties.fsti")) {
            assertTrue(
                "Expected fileNamePatternMapping to match F* file $fstarFile",
                matchers.any { it.acceptsCharSequence(fstarFile) },
            )
        }

        // Negative / boundary cases: F# files and unrelated files must NOT match
        for (nonFStarFile in listOf(
            "Program.fs",
            "Library.fsi",
            "Script.fsx",
            "fst",
            "Playground.fst.bak",
            "project.fst.config.json",
            "README.md",
        )) {
            assertFalse(
                "Expected fileNamePatternMapping NOT to match non-F* file $nonFStarFile",
                matchers.any { it.acceptsCharSequence(nonFStarFile) },
            )
        }
    }

    @Test
    fun `plugin xml keeps fileType and language mappings consistent with FStarFileType and FStarLanguage`() {
        val doc = loadPluginXml()
        val intellijExtensions = findExtensions(doc, "com.intellij")
        assertNotNull(intellijExtensions)

        val fileTypeEl = childElements(intellijExtensions!!, "fileType")
            .firstOrNull { it.getAttribute("name") == FStarFileType.NAME }
        assertNotNull("Expected <fileType name=\"${FStarFileType.NAME}\">", fileTypeEl)
        assertEquals(FStarLanguage.id, fileTypeEl!!.getAttribute("language"))
        assertEquals("fst;fsti", fileTypeEl.getAttribute("extensions"))

        val parserDefEl = childElements(intellijExtensions, "lang.parserDefinition")
            .firstOrNull { it.getAttribute("language") == FStarLanguage.id }
        assertNotNull("Expected <lang.parserDefinition language=\"${FStarLanguage.id}\">", parserDefEl)
        assertEquals(FStarParserDefinition::class.java.name, parserDefEl!!.getAttribute("implementationClass"))

        val lspExtensions = findExtensions(doc, "com.redhat.devtools.lsp4ij")!!
        val fileTypeMappings = childElements(lspExtensions, "fileTypeMapping")
            .filter { it.getAttribute("serverId") == FStarPluginConstants.LANGUAGE_SERVER_ID }
        assertEquals(1, fileTypeMappings.size)
        assertEquals(FStarFileType.NAME, fileTypeMappings[0].getAttribute("fileType"))
        assertEquals(FStarPluginConstants.LSP_LANGUAGE_ID, fileTypeMappings[0].getAttribute("languageId"))

        val languageMappings = childElements(lspExtensions, "languageMapping")
            .filter { it.getAttribute("serverId") == FStarPluginConstants.LANGUAGE_SERVER_ID }
        assertEquals(1, languageMappings.size)
        assertEquals(FStarLanguage.id, languageMappings[0].getAttribute("language"))
        assertEquals(FStarPluginConstants.LSP_LANGUAGE_ID, languageMappings[0].getAttribute("languageId"))
    }

    private fun loadPluginXml(): org.w3c.dom.Document {
        val stream = javaClass.classLoader.getResourceAsStream("META-INF/plugin.xml")
            ?: throw AssertionError("META-INF/plugin.xml not found on test classpath")
        return stream.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
    }

    private fun findExtensions(doc: org.w3c.dom.Document, namespace: String): Element? {
        val nodes = doc.getElementsByTagName("extensions")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (el.getAttribute("defaultExtensionNs") == namespace) {
                return el
            }
        }
        return null
    }

    private fun childElements(parent: Element, tagName: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (child.tagName == tagName) {
                result.add(child)
            }
        }
        return result
    }
}
