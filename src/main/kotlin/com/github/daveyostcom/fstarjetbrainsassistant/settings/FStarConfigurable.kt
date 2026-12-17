package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.selected
import com.intellij.ui.layout.not
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarLspService
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationStateService

/**
 * Settings UI at **Settings -> Languages & Frameworks -> F***.
 */
class FStarConfigurable : BoundConfigurable("F*") {
    private val settings: FStarSettingsState
        get() = FStarSettingsState.getInstance()

    private lateinit var fstarField: Cell<TextFieldWithBrowseButton>
    private lateinit var nodeField: Cell<TextFieldWithBrowseButton>
    private lateinit var useBundledCheckbox: Cell<JBCheckBox>

    private var previousFStarPath: String = ""
    private var previousNodePath: String = ""
    private var previousUseBundled: Boolean = true
    private var previousCustomServerPath: String = ""

    override fun createPanel(): DialogPanel {
        snapshotProcessSettings()
        val detectedFStar = FStarExecutableDetector.detectFStarExecutable()
        val detectedNode = FStarExecutableDetector.detectNodeExecutable()

        return panel {
            group("Toolchain Executables") {
                row("F* executable:") {
                    fstarField = textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle("Select F* Executable (fstar.exe / fstar)"),
                    )
                        .bindText(settings::fstarExePath)
                        .align(AlignX.FILL)
                        .resizableColumn()
                        .comment(
                            if (detectedFStar != null) {
                                "Leave blank to auto-detect on PATH. Currently detected: $detectedFStar"
                            } else {
                                "Leave blank to resolve `fstar.exe` from PATH or `.fst.config.json`. Not found on PATH."
                            },
                        )

                    button("Auto-detect") {
                        FStarExecutableDetector.detectFStarExecutable()?.let { found ->
                            fstarField.component.text = found
                        }
                    }
                }

                row("Node.js executable:") {
                    nodeField = textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle("Select Node.js Executable"),
                    )
                        .bindText(settings::nodeExePath)
                        .align(AlignX.FILL)
                        .resizableColumn()
                        .comment(
                            if (detectedNode != null) {
                                "Node.js >= 18 required. Currently detected: $detectedNode"
                            } else {
                                "Node.js >= 18 required to run fstar-vscode-assistant language server."
                            },
                        )

                    button("Auto-detect") {
                        FStarExecutableDetector.detectNodeExecutable()?.let { found ->
                            nodeField.component.text = found
                        }
                    }
                }
            }

            group("F* Language Server (fstar-vscode-assistant)") {
                row {
                    useBundledCheckbox = checkBox("Use bundled fstar-vscode-assistant language server (v0.25.4)")
                        .bindSelected(settings::useBundledServer)
                }

                row("Custom server.js / main.js:") {
                    textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle("Select Compiled fstar-vscode-assistant Server Bundle (main.js / server.js)"),
                    )
                        .bindText(settings::customServerJsPath)
                        .align(AlignX.FILL)
                        .enabledIf(useBundledCheckbox.selected.not())
                        .comment("Path to compiled `fstar-vscode-assistant/lspserver/out/main.js` when overriding the bundled server.")
                }
            }

            group("Verification & Editor Behavior") {
                row {
                    checkBox("Enable Flycheck (lax-check in background as you edit)")
                        .bindSelected(settings::flyCheck)
                }
                row {
                    checkBox("Verify entire file when opened (verifyOnOpen)")
                        .bindSelected(settings::verifyOnOpen)
                }
                row {
                    checkBox("Verify entire file when saved (verifyOnSave)")
                        .bindSelected(settings::verifyOnSave)
                }
                row {
                    checkBox("Show light-blue gutter markers for lax-verified regions (showLightCheckIcon)")
                        .bindSelected(settings::showLightCheckIcon)
                }
                row {
                    checkBox("Automatically update F* Proof State tool window on cursor move")
                        .bindSelected(settings::autoUpdateProofState)
                }
                row {
                    checkBox("Enable verbose language server debug logging (debug)")
                        .bindSelected(settings::debug)
                }
            }
        }
    }

    override fun apply() {
        super.apply()

        val processConfigChanged =
            previousFStarPath != settings.fstarExePath ||
                previousNodePath != settings.nodeExePath ||
                previousUseBundled != settings.useBundledServer ||
                previousCustomServerPath != settings.customServerJsPath

        snapshotProcessSettings()

        for (project in ProjectManager.getInstance().openProjects) {
            if (project.isDisposed) continue
            FStarVerificationStateService.getInstance(project).refreshAllHighlights()
            val lspService = FStarLspService.getInstance(project)
            if (processConfigChanged) {
                lspService.restartLanguageServer()
            } else {
                lspService.notifyConfigurationChanged()
            }
        }
    }

    override fun reset() {
        super.reset()
        snapshotProcessSettings()
    }

    private fun snapshotProcessSettings() {
        previousFStarPath = settings.fstarExePath
        previousNodePath = settings.nodeExePath
        previousUseBundled = settings.useBundledServer
        previousCustomServerPath = settings.customServerJsPath
    }
}
