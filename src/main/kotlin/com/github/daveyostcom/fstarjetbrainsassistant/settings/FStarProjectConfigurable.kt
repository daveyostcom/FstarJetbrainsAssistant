package com.github.daveyostcom.fstarjetbrainsassistant.settings

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.selected
import com.github.daveyostcom.fstarjetbrainsassistant.lsp.FStarLspService
import com.github.daveyostcom.fstarjetbrainsassistant.verification.FStarVerificationStateService

/**
 * Project-scoped settings UI at **Settings -> Languages & Frameworks -> F* -> Project Overrides**.
 */
class FStarProjectConfigurable(private val project: Project) : BoundConfigurable("Project Overrides") {
    private val projectSettings: FStarProjectSettingsState
        get() = FStarProjectSettingsState.getInstance(project)

    private lateinit var overrideCheckbox: Cell<JBCheckBox>
    private lateinit var fstarField: Cell<TextFieldWithBrowseButton>

    private var previousEffectiveFStarPath: String = ""

    override fun createPanel(): DialogPanel {
        snapshotEffectiveExe()

        return panel {
            row {
                overrideCheckbox = checkBox("Override application F* settings for this project")
                    .bindSelected(projectSettings::useProjectOverrides)
            }

            group("Project Toolchain Override") {
                row("F* executable:") {
                    fstarField = textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle("Select Project F* Executable (fstar.exe / fstar)"),
                    )
                        .bindText(projectSettings::fstarExePath)
                        .align(AlignX.FILL)
                        .resizableColumn()
                        .enabledIf(overrideCheckbox.selected)
                        .comment("Leave blank to inherit the application-level F* executable or auto-detect on PATH.")

                    button("Auto-detect") {
                        FStarExecutableDetector.detectFStarExecutable()?.let { found ->
                            fstarField.component.text = found
                        }
                    }.enabledIf(overrideCheckbox.selected)
                }
            }

            group("Project Verification & Editor Overrides") {
                row {
                    checkBox("Enable Flycheck (lax-check in background as you edit)")
                        .bindSelected(projectSettings::flyCheck)
                        .enabledIf(overrideCheckbox.selected)
                }
                row {
                    checkBox("Verify entire file when opened (verifyOnOpen)")
                        .bindSelected(projectSettings::verifyOnOpen)
                        .enabledIf(overrideCheckbox.selected)
                }
                row {
                    checkBox("Verify entire file when saved (verifyOnSave)")
                        .bindSelected(projectSettings::verifyOnSave)
                        .enabledIf(overrideCheckbox.selected)
                }
                row {
                    checkBox("Show light-check gutter markers (showLightCheckIcon)")
                        .bindSelected(projectSettings::showLightCheckIcon)
                        .enabledIf(overrideCheckbox.selected)
                }
                row {
                    checkBox("Automatically update F* Proof State tool window on cursor move")
                        .bindSelected(projectSettings::autoUpdateProofState)
                        .enabledIf(overrideCheckbox.selected)
                }
                row {
                    checkBox("Enable verbose language server debug logging (debug)")
                        .bindSelected(projectSettings::debug)
                        .enabledIf(overrideCheckbox.selected)
                }
            }
        }
    }

    override fun apply() {
        super.apply()
        val newEffectiveFStarPath = FStarEffectiveSettings.forProject(project).fstarExePath
        val exeChanged = newEffectiveFStarPath != previousEffectiveFStarPath
        snapshotEffectiveExe()

        if (!project.isDisposed) {
            FStarVerificationStateService.getInstance(project).refreshAllHighlights()
            val lspService = FStarLspService.getInstance(project)
            if (exeChanged) {
                lspService.restartLanguageServer()
            } else {
                lspService.notifyConfigurationChanged()
            }
        }
    }

    override fun reset() {
        super.reset()
        snapshotEffectiveExe()
    }

    private fun snapshotEffectiveExe() {
        previousEffectiveFStarPath = FStarEffectiveSettings.forProject(project).fstarExePath
    }
}
