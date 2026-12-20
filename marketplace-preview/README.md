# JetBrains Marketplace Listing Preview

A self-contained Gradle script and HTML template that generates a local, single-file preview of how an IntelliJ Platform plugin will look on [JetBrains Marketplace](https://plugins.jetbrains.com/) — built directly from your patched `plugin.xml`, SVG icons, and screenshots.

## What It Generates

Running `./gradlew generateMarketplacePreview` (or `./gradlew buildPlugin`, which runs it automatically) writes a standalone `build/marketplace/listing-preview.html` containing two clearly separated panes:

1. **Upper Pane — Public Listing Preview** (what Marketplace visitors see):
   - **Light / Dark mode toggle** in the top bar (also swaps `META-INF/pluginIcon.svg` ↔ `META-INF/pluginIcon_dark.svg`).
   - **Overview**, **Versions**, and **Reviews** tabs.
   - Embedded screenshot carousel auto-loaded from `docs/screenshots/` (PNG, GIF, JPG, WebP).
   - Verbatim `<description>`, `<change-notes>`, `<vendor>`, `<idea-version>`, and `<depends>` extracted from `build/tmp/patchPluginXml/plugin.xml`.
   - Getting Started section and right-hand **Additional Information** + **Dependencies** sidebar.

2. **Lower Pane — Local Publisher Tools** (not visible to Marketplace users):
   - **IDE & Search Card Preview:** Shows your 40×40 Light and Dark icons alongside the highlighted **first 40 characters** of your description (which JetBrains Marketplace uses on search cards).
   - **Upload Portal Form Fields:** One-click copy fields for the metadata JetBrains Marketplace does not extract from `plugin.xml` (compatible products, tags, license URL, contact/resource URLs, and Getting Started HTML).

## Dropping It Into Another JetBrains Plugin Project

This folder has **zero project-specific hardcoding** and works with any project using the [IntelliJ Platform Gradle Plugin](https://github.com/JetBrains/intellij-platform-gradle-plugin) (`patchPluginXml` / `buildPlugin`).

### 1. Copy the folder

Copy the entire `marketplace-preview/` directory into the root of your plugin repository:

```text
your-plugin/
├── build.gradle.kts
├── docs/screenshots/               # optional: PNG/GIF screenshots (>= 1200x760)
└── marketplace-preview/
    ├── README.md
    ├── marketplace-preview.gradle.kts
    └── template.html
```

### 2. Apply it in `build.gradle.kts`

Add the configuration map and `apply(from = ...)` to your `build.gradle.kts`:

```kotlin
extra["marketplacePreview"] = mapOf(
    "tags" to listOf("Languages", "Tools"),
    "compatibleProducts" to listOf("IntelliJ IDEA 2025.3+"),
    "compatibleProductsPortalNote" to "Select only: IntelliJ IDEA",
    "pricingLabel" to "Free",
    "licenseName" to "MIT License",
    "gettingStartedHtml" to """
        <ol>
          <li>Install the plugin from JetBrains Marketplace.</li>
          <li>Configure settings under <b>Settings &rarr; Tools</b>.</li>
        </ol>
    """.trimIndent(),
)
apply(from = "marketplace-preview/marketplace-preview.gradle.kts")
```

### 3. Generate and view

```sh
./gradlew generateMarketplacePreview
open build/marketplace/listing-preview.html
```

It also runs automatically as a finalizer whenever you run `./gradlew buildPlugin`.

## Configuration Options (`extra["marketplacePreview"]`)

All keys are optional; metadata not specified here is read automatically from `build/tmp/patchPluginXml/plugin.xml` and `src/main/resources/META-INF/pluginIcon*.svg`.

| Key | Type | Default | Description |
|---|---|---|---|
| `tags` | `List<String>` | `listOf("Tools")` | Marketplace tags shown above the plugin title and in the upload helper. |
| `compatibleProducts` | `List<String>` | `listOf("IntelliJ Platform")` | IDE badges shown below the **Get** button (auto-colored for Rider, CLion, IDEA, PyCharm, WebStorm, GoLand, RustRover). |
| `compatibleProductsPortalNote` | `String` | `"Compatible products: ..."` | Reminder text shown under *Compatible Products* in the Upload Portal pane. |
| `pricingLabel` | `String` | `"Free"` | Badge next to the plugin title (`Free`, `Freemium`, `Paid`). |
| `licenseName` | `String` | `"MIT License"` | License label in the hero bar, sidebar, and upload helper. |
| `licenseUrl` | `String` | `<sourceUrl>/blob/main/LICENSE` | Link to your license file. |
| `sourceUrl` | `String` | `<vendor url="...">` | Repository / source code URL. |
| `sourceLabel` | `String` | `"Source Repository"` | Sidebar link text for Source Code. |
| `issuesUrl` | `String` | `<sourceUrl>/issues` | Issue tracker URL. |
| `issuesLabel` | `String` | `"Issue Tracker"` | Sidebar link text for Issue Tracker. |
| `docsUrl` | `String` | `<sourceUrl>#readme` | Documentation URL. |
| `docsLabel` | `String` | `"Documentation"` | Sidebar link text for Documentation. |
| `gettingStartedHtml` | `String` | Placeholder note | HTML for the Marketplace *Getting Started* section (rendered in Overview and copyable in Publisher Tools). |
| `screenshotsDir` | `String` | `"docs/screenshots"` | Project-relative directory scanned alphabetically for `.png`, `.gif`, `.jpg`, `.jpeg`, `.webp` screenshots. |
| `outputFile` | `String` | `"marketplace/listing-preview.html"` | Output path relative to `build/`. |
| `moduleDir` | `String` | `"marketplace-preview"` | Project-relative path to this folder if you place it elsewhere (e.g., `tools/marketplace-preview`). |
