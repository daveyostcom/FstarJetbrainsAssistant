import org.w3c.dom.Element
import java.io.File
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Self-contained JetBrains Marketplace listing preview generator.
 *
 * Usage in build.gradle.kts:
 *   extra["marketplacePreview"] = mapOf(
 *       "tags" to listOf("Languages", "Tools"),
 *       "compatibleProducts" to listOf("Rider 2025.3+", "CLion 2025.3+"),
 *       "gettingStartedHtml" to "<ol>...</ol>",
 *   )
 *   apply(from = "marketplace-preview/marketplace-preview.gradle.kts")
 *
 * See marketplace-preview/README.md for all configuration options.
 */

@Suppress("UNCHECKED_CAST")
val previewConfig: Map<String, Any?> =
    (project.extensions.extraProperties.takeIf { it.has("marketplacePreview") }
        ?.get("marketplacePreview") as? Map<String, Any?>)
        .orEmpty()

fun configString(key: String, default: String = ""): String =
    (previewConfig[key] as? String)?.takeIf { it.isNotBlank() } ?: default

@Suppress("UNCHECKED_CAST")
fun configStringList(key: String, default: List<String> = emptyList()): List<String> =
    (previewConfig[key] as? List<*>)?.mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }
        ?.takeIf { it.isNotEmpty() }
        ?: default

val moduleDirRel = configString("moduleDir", "marketplace-preview")
val screenshotsDirRel = configString("screenshotsDir", "docs/screenshots")
val outputRel = configString("outputFile", "marketplace/listing-preview.html")

val generateMarketplacePreview = tasks.register("generateMarketplacePreview") {
    group = "documentation"
    description = "Generates a self-contained JetBrains Marketplace listing preview HTML page from patched plugin.xml."
    dependsOn("patchPluginXml")

    val templateFile = layout.projectDirectory.file("$moduleDirRel/template.html")
    val patchedPluginXml = layout.buildDirectory.file("tmp/patchPluginXml/plugin.xml")
    val lightIconFile = layout.projectDirectory.file("src/main/resources/META-INF/pluginIcon.svg")
    val darkIconFile = layout.projectDirectory.file("src/main/resources/META-INF/pluginIcon_dark.svg")
    val screenshotsDir = layout.projectDirectory.dir(screenshotsDirRel)
    val outputFile = layout.buildDirectory.file(outputRel)
    val archiveBase = rootProject.name
    val fallbackVersion = project.version.toString()

    inputs.file(templateFile)
    inputs.file(patchedPluginXml)
    inputs.file(lightIconFile).optional()
    inputs.file(darkIconFile).optional()
    inputs.dir(screenshotsDir).optional()
    outputs.file(outputFile)

    doLast {
        fun escapeHtml(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        fun escapeJson(s: String): String = s
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "")

        fun bytesDataUri(bytes: ByteArray, mime: String): String =
            "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)

        fun fileDataUri(file: File, mime: String): String =
            bytesDataUri(file.readBytes(), mime)

        val fallbackIconSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" width="40" height="40" viewBox="0 0 40 40">
              <rect x="2" y="2" width="36" height="36" rx="8" fill="#E5E7EB"/>
              <text x="20" y="25" text-anchor="middle" font-family="sans-serif" font-size="14" font-weight="700" fill="#6B7280">IDE</text>
            </svg>
        """.trimIndent().toByteArray()

        val xmlDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(patchedPluginXml.get().asFile)
        xmlDoc.documentElement.normalize()

        fun tagText(name: String): String =
            xmlDoc.getElementsByTagName(name).item(0)?.textContent?.trim().orEmpty()

        val vendorNode = xmlDoc.getElementsByTagName("vendor").item(0)
        val vendorName = vendorNode?.textContent?.trim().orEmpty().ifBlank { "Plugin Author" }
        val vendorUrl = vendorNode?.attributes?.getNamedItem("url")?.nodeValue?.trim().orEmpty()

        val ideaVerNode = xmlDoc.getElementsByTagName("idea-version").item(0)
        val sinceBuild = ideaVerNode?.attributes?.getNamedItem("since-build")?.nodeValue?.trim().orEmpty()
        val untilBuild = ideaVerNode?.attributes?.getNamedItem("until-build")?.nodeValue?.trim().orEmpty()
        val buildRangeLabel = when {
            sinceBuild.isNotBlank() && untilBuild.isNotBlank() -> "build $sinceBuild – $untilBuild"
            sinceBuild.isNotBlank() -> "build $sinceBuild+"
            else -> "IntelliJ Platform"
        }

        val pluginId = tagText("id")
        val pluginDisplayName = tagText("name").ifBlank { archiveBase }
        val version = tagText("version").ifBlank { fallbackVersion }
        val descriptionHtml = tagText("description").ifBlank { "<p>No description found in <code>plugin.xml</code>.</p>" }
        val changeNotesHtml = tagText("change-notes").ifBlank { "<p>No change notes found in <code>plugin.xml</code>.</p>" }

        val plainDesc = descriptionHtml
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val first40 = plainDesc.take(40)
        val nextChars = plainDesc.drop(40).take(95)

        val repoBase = configString("sourceUrl", vendorUrl).trimEnd('/')
        val sourceUrl = repoBase.ifBlank { "#" }
        val issuesUrl = configString("issuesUrl", if (repoBase.isNotBlank()) "$repoBase/issues" else "#")
        val docsUrl = configString("docsUrl", if (repoBase.isNotBlank()) "$repoBase#readme" else "#")
        val licenseName = configString("licenseName", "MIT License")
        val licenseUrl = configString("licenseUrl", if (repoBase.isNotBlank()) "$repoBase/blob/main/LICENSE" else "#")
        val pricingLabel = configString("pricingLabel", "Free")

        val tags = configStringList("tags", listOf("Tools"))
        val tagsHtml = tags.joinToString("\n") { """<span class="tag">${escapeHtml(it)}</span>""" }
        val tagsText = tags.joinToString(", ")

        val compatProducts = configStringList("compatibleProducts", listOf("IntelliJ Platform"))
        fun ideDotClass(product: String): String {
            val lower = product.lowercase()
            return when {
                "rider" in lower -> "ide-dot ide-dot-rider"
                "clion" in lower -> "ide-dot ide-dot-clion"
                "idea" in lower -> "ide-dot ide-dot-idea"
                "pycharm" in lower -> "ide-dot ide-dot-pycharm"
                "webstorm" in lower -> "ide-dot ide-dot-webstorm"
                "goland" in lower -> "ide-dot ide-dot-goland"
                "rustrover" in lower -> "ide-dot ide-dot-rustrover"
                else -> "ide-dot"
            }
        }
        val compatBadgesHtml = compatProducts.joinToString("\n") { product ->
            """<span class="ide-pill"><span class="${ideDotClass(product)}"></span>${escapeHtml(product)}</span>"""
        }
        val compatPortalText = configString(
            "compatibleProductsPortalNote",
            "Compatible products: ${compatProducts.joinToString(", ")}"
        )

        val dependsNodes = xmlDoc.getElementsByTagName("depends")
        val requiredDeps = mutableListOf<String>()
        val optionalDeps = mutableListOf<String>()
        for (i in 0 until dependsNodes.length) {
            val el = dependsNodes.item(i) as? Element ?: continue
            val depId = el.textContent.trim()
            if (depId.isBlank()) continue
            if (el.getAttribute("optional").equals("true", ignoreCase = true)) {
                optionalDeps.add(depId)
            } else {
                requiredDeps.add(depId)
            }
        }
        val dependenciesHtml = buildString {
            if (requiredDeps.isNotEmpty()) {
                append("""<li><span class="meta-label">Required Dependencies</span><span class="meta-val mono">""")
                append(requiredDeps.joinToString("<br/>") { escapeHtml(it) })
                append("</span></li>")
            }
            if (optionalDeps.isNotEmpty()) {
                append("""<li><span class="meta-label">Optional Dependencies</span><span class="meta-val mono">""")
                append(optionalDeps.joinToString("<br/>") { escapeHtml(it) })
                append("</span></li>")
            }
            if (isEmpty()) {
                append("""<li><span class="meta-label">Dependencies</span><span class="meta-val">None declared</span></li>""")
            }
        }

        val gettingStartedHtml = configString(
            "gettingStartedHtml",
            "<p>Configure <code>gettingStartedHtml</code> in <code>extra[\"marketplacePreview\"]</code> to preview your Getting Started steps.</p>"
        )

        val lightIconUri = if (lightIconFile.asFile.exists()) {
            fileDataUri(lightIconFile.asFile, "image/svg+xml")
        } else {
            bytesDataUri(fallbackIconSvg, "image/svg+xml")
        }
        val darkIconUri = if (darkIconFile.asFile.exists()) {
            fileDataUri(darkIconFile.asFile, "image/svg+xml")
        } else {
            lightIconUri
        }

        val shotFiles = screenshotsDir.asFile.takeIf { it.isDirectory }
            ?.listFiles { f ->
                f.isFile && f.extension.lowercase() in setOf("png", "gif", "jpg", "jpeg", "webp")
            }
            ?.sortedBy { it.name }
            .orEmpty()

        val screenshotsJson = shotFiles.joinToString(prefix = "[", postfix = "]") { f ->
            val mime = when (f.extension.lowercase()) {
                "gif" -> "image/gif"
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                else -> "image/png"
            }
            val label = f.nameWithoutExtension
                .replace(Regex("^\\d+[-_\\s]*"), "")
                .replace('-', ' ')
                .replace('_', ' ')
                .replaceFirstChar { it.uppercase() }
            """{"label":"${escapeJson(label)}","dataUri":"${fileDataUri(f, mime)}"}"""
        }

        val replacements = mapOf(
            "{{PLUGIN_NAME}}" to escapeHtml(pluginDisplayName),
            "{{PLUGIN_ID}}" to escapeHtml(pluginId),
            "{{PLUGIN_VERSION}}" to escapeHtml(version),
            "{{VENDOR_NAME}}" to escapeHtml(vendorName),
            "{{VENDOR_URL}}" to escapeHtml(vendorUrl.ifBlank { "#" }),
            "{{PRICING_LABEL}}" to escapeHtml(pricingLabel),
            "{{LICENSE_NAME}}" to escapeHtml(licenseName),
            "{{LICENSE_URL}}" to escapeHtml(licenseUrl),
            "{{SOURCE_URL}}" to escapeHtml(sourceUrl),
            "{{SOURCE_LABEL}}" to escapeHtml(configString("sourceLabel", "Source Repository")),
            "{{ISSUES_URL}}" to escapeHtml(issuesUrl),
            "{{ISSUES_LABEL}}" to escapeHtml(configString("issuesLabel", "Issue Tracker")),
            "{{DOCS_URL}}" to escapeHtml(docsUrl),
            "{{DOCS_LABEL}}" to escapeHtml(configString("docsLabel", "Documentation")),
            "{{BUILD_RANGE_LABEL}}" to escapeHtml(buildRangeLabel),
            "{{ZIP_NAME}}" to escapeHtml("$archiveBase-$version.zip"),
            "{{TAGS_HTML}}" to tagsHtml,
            "{{TAGS_TEXT}}" to escapeHtml(tagsText),
            "{{COMPAT_BADGES_HTML}}" to compatBadgesHtml,
            "{{COMPAT_PORTAL_TEXT}}" to escapeHtml(compatPortalText),
            "{{DEPENDENCIES_HTML}}" to dependenciesHtml,
            "{{ICON_LIGHT_DATA_URI}}" to lightIconUri,
            "{{ICON_DARK_DATA_URI}}" to darkIconUri,
            "{{DESCRIPTION_HTML}}" to descriptionHtml,
            "{{CHANGE_NOTES_HTML}}" to changeNotesHtml,
            "{{GETTING_STARTED_HTML}}" to gettingStartedHtml,
            "{{GETTING_STARTED_ESCAPED}}" to escapeHtml(gettingStartedHtml),
            "{{FIRST_40_CHARS}}" to escapeHtml(first40),
            "{{NEXT_CHARS}}" to escapeHtml(nextChars),
            "{{SCREENSHOTS_JSON}}" to screenshotsJson,
            "{{SCREENSHOTS_DIR}}" to escapeHtml(screenshotsDirRel),
        )

        var html = templateFile.asFile.readText()
        for ((token, value) in replacements) {
            html = html.replace(token, value)
        }

        val out = outputFile.get().asFile
        out.parentFile.mkdirs()
        out.writeText(html)
        logger.lifecycle("Generated Marketplace listing preview: ${out.absolutePath}")
    }
}

tasks.matching { it.name == "buildPlugin" }.configureEach {
    finalizedBy(generateMarketplacePreview)
}
