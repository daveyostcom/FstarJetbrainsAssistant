package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.openapi.diagnostic.Logger
import com.github.daveyostcom.fstarjetbrainsassistant.FStarResourceLocator
import org.jetbrains.plugins.textmate.api.TextMateBundleProvider

class FStarTextMateBundleProvider : TextMateBundleProvider {
    override fun getBundles(): List<TextMateBundleProvider.PluginBundle> {
        return try {
            val bundleDir = FStarResourceLocator.getTextMateBundleDir()
            listOf(TextMateBundleProvider.PluginBundle("F*", bundleDir))
        } catch (e: Exception) {
            Logger.getInstance(FStarTextMateBundleProvider::class.java)
                .warn("Failed to locate bundled F* TextMate grammar", e)
            emptyList()
        }
    }
}
