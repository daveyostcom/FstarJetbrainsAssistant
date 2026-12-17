package com.github.daveyostcom.fstarjetbrainsassistant

import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.util.IconLoader
import javax.swing.Icon

object FStarPluginConstants {
    const val PLUGIN_ID_STRING: String = "com.github.daveyostcom.fstarjetbrainsassistant"
    val PLUGIN_ID: PluginId = PluginId.getId(PLUGIN_ID_STRING)
    const val LANGUAGE_SERVER_ID: String = "fstarLanguageServer"
    const val LSP_LANGUAGE_ID: String = "fstar"
    const val CONFIG_SECTION: String = "fstarVSCodeAssistant"
    const val PROOF_STATE_TOOL_WINDOW_ID: String = "F* Proof State"
    const val NOTIFICATION_GROUP_ID: String = "F* Language Server"
}

object FStarIcons {
    @JvmField
    val FILE: Icon = IconLoader.getIcon("/icons/fstar.svg", FStarIcons::class.java)

    @JvmField
    val TOOL_WINDOW: Icon = IconLoader.getIcon("/icons/fstarToolWindow.svg", FStarIcons::class.java)

    @JvmField
    val CHECKED: Icon = IconLoader.getIcon("/icons/checked.svg", FStarIcons::class.java)

    @JvmField
    val LAX_CHECKED: Icon = IconLoader.getIcon("/icons/laxcheck.svg", FStarIcons::class.java)

    @JvmField
    val LIGHT_CHECKED: Icon = IconLoader.getIcon("/icons/lightcheck.svg", FStarIcons::class.java)

    @JvmField
    val IN_PROGRESS: Icon = IconLoader.getIcon("/icons/hourglass.svg", FStarIcons::class.java)

    @JvmField
    val STARTED: Icon = IconLoader.getIcon("/icons/started.svg", FStarIcons::class.java)

    @JvmField
    val FAILED: Icon = IconLoader.getIcon("/icons/failed.svg", FStarIcons::class.java)

    @JvmField
    val LIGHT_FAILED: Icon = IconLoader.getIcon("/icons/lightfailed.svg", FStarIcons::class.java)
}
