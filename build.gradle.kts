import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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
    }

    test {
        useJUnit()
    }
}

val buildDatetime: String = ZonedDateTime.now()
    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))

intellijPlatform {
    pluginConfiguration {
        id = "com.github.daveyostcom.fstarjetbrainsassistant"
        name = providers.gradleProperty("pluginName")
        version = providers.gradleProperty("pluginVersion")
        description = """
            <p>Full F* language and interactive verification support for JetBrains Rider powered by
            fstar-vscode-assistant and LSP4IJ. Includes TextMate syntax highlighting for .fst and .fsti files,
            incremental verification actions, gutter/line verification markers, live tactic proof-state tool window,
            and solver status bar integration.</p>
            <p><b>Owner:</b> Dave Yost<br/>
            <b>Built by:</b> Antigravity (Google DeepMind)<br/>
            <b>Build time:</b> $buildDatetime</p>
        """.trimIndent()
        vendor {
            name = "Dave Yost"
        }
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }
    }

    pluginVerification {
        ides {
            create(IntelliJPlatformType.Rider, providers.gradleProperty("platformVersion").get())
        }
    }
}
