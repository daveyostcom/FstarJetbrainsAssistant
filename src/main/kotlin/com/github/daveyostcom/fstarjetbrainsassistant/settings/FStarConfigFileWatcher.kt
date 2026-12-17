package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.google.gson.JsonParser
import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent
import com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent
import com.intellij.util.messages.Topic
import com.github.daveyostcom.fstarjetbrainsassistant.FStarPluginConstants
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarLspService
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationStateService
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

interface FStarConfigChangeListener {
    fun onConfigChanged(configFile: VirtualFile) {}

    companion object {
        val TOPIC: Topic<FStarConfigChangeListener> = Topic.create(
            "FStarConfigChanged",
            FStarConfigChangeListener::class.java,
        )
    }
}

/**
 * Watches `*.fst.config.json` and `pal.config.json` changes via [BulkFileListener].
 *
 * When a valid JSON configuration change is saved in an open project that has active F* / PAL
 * buffers, displays a non-intrusive Rider notification with a one-click **Restart F* Processes**
 * action instead of silently restarting and wiping warm Z3 proof caches on focus-loss autosave.
 */
class FStarConfigFileWatcher : BulkFileListener {

    private val lastNotificationTimeByProject = ConcurrentHashMap<String, Long>()

    override fun after(events: List<VFileEvent>) {
        val changedConfigFiles = events.mapNotNull { event ->
            val relevantEvent = event is VFileContentChangeEvent ||
                event is VFileCreateEvent ||
                event is VFileDeleteEvent ||
                event is VFileMoveEvent ||
                event is VFilePropertyChangeEvent
            if (!relevantEvent) return@mapNotNull null

            val file = event.file ?: return@mapNotNull null
            if (file.isDirectory || !FStarConfigJsonSchemaProviderFactory.isFStarConfigFileName(file.name)) {
                return@mapNotNull null
            }

            // For content/create saves, ignore mid-edit syntactically invalid JSON
            if (event is VFileContentChangeEvent || event is VFileCreateEvent) {
                val text = runCatching {
                    String(file.contentsToByteArray(), StandardCharsets.UTF_8)
                }.getOrNull() ?: return@mapNotNull null
                if (!isValidJsonObject(text)) return@mapNotNull null
            }
            file
        }.distinct()

        if (changedConfigFiles.isEmpty()) return

        val openProjects = ProjectManager.getInstance().openProjects
        for (project in openProjects) {
            if (project.isDisposed) continue
            val matchedConfigs = changedConfigFiles.filter { isFileUnderProject(project, it) }
            if (matchedConfigs.isEmpty()) continue

            for (cfg in matchedConfigs) {
                project.messageBus.syncPublisher(FStarConfigChangeListener.TOPIC).onConfigChanged(cfg)
            }

            ApplicationManager.getApplication().invokeLater {
                if (project.isDisposed) return@invokeLater
                val openFStarFiles = FileEditorManager.getInstance(project).openFiles.filter {
                    FStarVerificationStateService.isFStarOrPalFile(it, project)
                }
                if (openFStarFiles.isEmpty()) return@invokeLater

                val now = System.currentTimeMillis()
                val key = project.locationHash
                val prev = lastNotificationTimeByProject[key] ?: 0L
                if (now - prev < NOTIFICATION_COOLDOWN_MS) return@invokeLater
                lastNotificationTimeByProject[key] = now

                val fileNames = matchedConfigs.joinToString(", ") { it.name }
                showRestartNotification(project, fileNames, openFStarFiles)
            }
        }
    }

    private fun showRestartNotification(
        project: Project,
        configNames: String,
        openFiles: List<VirtualFile>,
    ) {
        val notification = Notification(
            FStarPluginConstants.NOTIFICATION_GROUP_ID,
            "F* configuration updated",
            "Detected changes in $configNames. Restart F* processes to apply the new options.",
            NotificationType.INFORMATION,
        )
        notification.addAction(
            object : NotificationAction("Restart F* Processes") {
                override fun actionPerformed(e: AnActionEvent, notification: Notification) {
                    notification.expire()
                    if (project.isDisposed) return
                    val verificationService = FStarVerificationStateService.getInstance(project)
                    val lspService = FStarLspService.getInstance(project)
                    for (file in openFiles) {
                        if (file.isValid) {
                            verificationService.handleDocumentRestarted(file)
                            lspService.restartDocument(file)
                        }
                    }
                }
            },
        )
        Notifications.Bus.notify(notification, project)
    }

    private fun isFileUnderProject(project: Project, file: VirtualFile): Boolean {
        val basePath = project.basePath ?: return false
        val filePath = file.path
        return filePath.startsWith(basePath) ||
            runCatching {
                val baseDir = file.fileSystem.findFileByPath(basePath)
                baseDir != null && VfsUtilCore.isAncestor(baseDir, file, false)
            }.getOrDefault(false)
    }

    companion object {
        private const val NOTIFICATION_COOLDOWN_MS: Long = 2_000L

        internal fun isValidJsonObject(text: String): Boolean {
            if (text.isBlank()) return false
            return runCatching {
                JsonParser.parseString(text).isJsonObject
            }.getOrDefault(false)
        }
    }
}
