import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    id("java")
    kotlin("jvm") version "2.2.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
        marketplace()
    }
}

dependencies {
    intellijPlatform {
        rider(providers.gradleProperty("platformVersion").get())
        bundledPlugin("org.jetbrains.plugins.textmate")
        bundledPlugin("com.intellij.modules.json")
        plugin("com.redhat.devtools.lsp4ij", providers.gradleProperty("lsp4ijVersion").get())
        pluginVerifier()
        testFramework(TestFrameworkType.Platform)
    }

    testImplementation("junit:junit:4.13.2")
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks {
    withType<JavaCompile> {
        options.release.set(21)
    }

    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
            apiVersion.set(KotlinVersion.KOTLIN_2_2)
            languageVersion.set(KotlinVersion.KOTLIN_2_2)
            freeCompilerArgs.add("-Xjvm-default=all")
        }
    }

    prepareSandbox {
        from("src/main/resources/fstar-lsp") {
            into("${pluginName.get()}/fstar-lsp")
        }
        from("src/main/resources/textmate/fstar") {
            into("${pluginName.get()}/textmate/fstar")
        }
        from(listOf("LICENSE", "NOTICE")) {
            into(pluginName.get())
        }
    }

    test {
        useJUnit()
    }
}

extra["marketplacePreview"] = mapOf(
    "tags" to listOf("Languages", "Tools"),
    "compatibleProducts" to listOf("Rider 2025.3+", "CLion 2025.3+"),
    "compatibleProductsPortalNote" to "Select only: Rider, CLion (uncheck other IDEs)",
    "pricingLabel" to "Free",
    "licenseName" to "MIT License",
    "sourceLabel" to "GitHub Repository",
    "issuesLabel" to "GitHub Issues",
    "docsLabel" to "README & Tutorial",
    "gettingStartedHtml" to """
        <ol>
          <li><b>Install prerequisites:</b> Ensure <b>Node.js 18+</b> and <b>F*</b> (<code>fstar.exe</code> / <code>fstar</code> with matching <b>Z3</b>) are installed. The required <b>LSP4IJ</b> plugin installs automatically.</li>
          <li><b>Verify toolchain paths:</b> Open <b>Settings &rarr; Languages &amp; Frameworks &rarr; F*</b> and confirm the auto-detected F* and Node.js paths (or click <b>Auto-detect</b> / browse manually).</li>
          <li><b>Open an F* file:</b> Open any <code>.fst</code> or <code>.fsti</code> file in Rider or CLion.</li>
          <li><b>Verify interactively:</b> Run <b>Tools &rarr; F* &rarr; Verify to Cursor</b> (<code>Ctrl+.</code>) or <b>Verify Whole File</b> (<code>Ctrl+; Ctrl+V</code>), and watch gutter markers, the status bar, and the <b>F* Proof State</b> tool window.</li>
        </ol>
    """.trimIndent(),
)
apply(from = "marketplace-preview/marketplace-preview.gradle.kts")

intellijPlatform {
    pluginConfiguration {
        id = "com.github.daveyostcom.fstarjetbrainsassistant"
        name = providers.gradleProperty("pluginName")
        version = providers.gradleProperty("pluginVersion")
        description = """
            <p>F* language and interactive verification for JetBrains Rider and CLion, powered by the bundled
            <code>fstar-vscode-assistant</code> language server and LSP4IJ.</p>
            <h3>Features</h3>
            <ul>
              <li>Syntax highlighting, brace matching, commenting, folding, structure view, and live templates for <code>.fst</code> and <code>.fsti</code> files</li>
              <li>Interactive verification commands: Verify to Cursor, Lax-Verify to Cursor, Verify Whole File, Cancel Verification, Restart Solver, and Restart/Kill F* Processes</li>
              <li>Gutter verification markers and line status indicators for verified, lax-checked, in-progress, and failed fragments</li>
              <li>Live <b>F* Proof State</b> tool window showing tactic goals and hypotheses</li>
              <li>Status bar solver indicator and JSON schema validation for <code>*.fst.config.json</code> and <code>pal.config.json</code></li>
              <li>Document formatting, hover documentation, go-to-definition, completion, and conditional PAL C/header translation navigation</li>
            </ul>
            <h3>Requirements</h3>
            <ul>
              <li><b>LSP4IJ</b> (installed automatically as a required plugin dependency)</li>
              <li><b>Node.js 18+</b> on <code>PATH</code> or standard installation directories</li>
              <li><b>F*</b> (<code>fstar.exe</code> / <code>fstar</code>) and a matching <b>Z3</b> solver</li>
            </ul>
            <h3>Maintenance Status</h3>
            <p>This plugin is provided as-is and is <b>unsupported</b>. Anyone interested in maintaining
            or taking over this plugin is warmly invited to reach out via
            <a href="https://github.com/daveyostcom/FstarJetbrainsAssistant/issues">GitHub Issues</a>.</p>
            <p>Documentation and tutorials are available on
            <a href="https://github.com/daveyostcom/FstarJetbrainsAssistant">GitHub</a>.</p>
        """.trimIndent()
        changeNotes = """
            <h3>1.0.0</h3>
            <ul>
              <li>Initial release of Fstar Assistant for JetBrains Rider and CLion (2025.3+).</li>
              <li>Bundled <code>fstar-vscode-assistant</code> v0.25.4 language server and TextMate grammar for <code>.fst</code> and <code>.fsti</code> files.</li>
              <li>Added interactive verification actions, gutter/line markers, F* Proof State tool window, solver status bar widget, editor ergonomics, formatting, JSON schemas, and conditional PAL C/H support.</li>
            </ul>
        """.trimIndent()
        vendor {
            name = "Dave Yost"
            url = "https://github.com/daveyostcom/FstarJetbrainsAssistant"
        }
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }
    }

    pluginVerification {
        ides {
            create(IntelliJPlatformType.Rider, providers.gradleProperty("platformVersion").get())
            create(IntelliJPlatformType.CLion, providers.gradleProperty("platformVersion").get())
        }
    }
}
