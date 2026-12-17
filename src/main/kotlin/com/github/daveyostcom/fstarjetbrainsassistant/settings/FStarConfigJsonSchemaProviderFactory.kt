package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.jetbrains.jsonSchema.extension.JsonSchemaFileProvider
import com.jetbrains.jsonSchema.extension.JsonSchemaProviderFactory
import com.jetbrains.jsonSchema.extension.SchemaType

/**
 * Registers bundled JSON Schemas for `*.fst.config.json` (including `.fst.config.json`)
 * and `pal.config.json` when the optional `com.intellij.modules.json` module is present.
 */
class FStarConfigJsonSchemaProviderFactory : JsonSchemaProviderFactory {

    override fun getProviders(project: Project): List<JsonSchemaFileProvider> = listOf(
        FstConfigJsonSchemaProvider(),
        PalConfigJsonSchemaProvider(),
    )

    private class FstConfigJsonSchemaProvider : JsonSchemaFileProvider {
        override fun isAvailable(file: VirtualFile): Boolean =
            !file.isDirectory && matchesFstConfigFileName(file.name)

        override fun getName(): String = "F* Configuration (*.fst.config.json)"

        override fun getSchemaFile(): VirtualFile? =
            JsonSchemaProviderFactory.getResourceFile(
                FStarConfigJsonSchemaProviderFactory::class.java,
                FST_CONFIG_SCHEMA_PATH,
            )

        override fun getSchemaType(): SchemaType = SchemaType.embeddedSchema
    }

    private class PalConfigJsonSchemaProvider : JsonSchemaFileProvider {
        override fun isAvailable(file: VirtualFile): Boolean =
            !file.isDirectory && matchesPalConfigFileName(file.name)

        override fun getName(): String = "F* PAL Configuration (pal.config.json)"

        override fun getSchemaFile(): VirtualFile? =
            JsonSchemaProviderFactory.getResourceFile(
                FStarConfigJsonSchemaProviderFactory::class.java,
                PAL_CONFIG_SCHEMA_PATH,
            )

        override fun getSchemaType(): SchemaType = SchemaType.embeddedSchema
    }

    companion object {
        const val FST_CONFIG_SCHEMA_PATH: String = "/schemas/fst-config.schema.json"
        const val PAL_CONFIG_SCHEMA_PATH: String = "/schemas/pal-config.schema.json"

        fun matchesFstConfigFileName(fileName: String): Boolean {
            val lower = fileName.lowercase()
            return lower == ".fst.config.json" || lower.endsWith(".fst.config.json")
        }

        fun matchesPalConfigFileName(fileName: String): Boolean {
            return fileName.equals("pal.config.json", ignoreCase = true)
        }

        fun isFStarConfigFileName(fileName: String): Boolean =
            matchesFstConfigFileName(fileName) || matchesPalConfigFileName(fileName)
    }
}
