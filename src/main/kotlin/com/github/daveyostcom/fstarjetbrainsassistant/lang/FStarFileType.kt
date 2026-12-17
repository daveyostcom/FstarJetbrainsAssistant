package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.openapi.fileTypes.LanguageFileType
import com.github.daveyostcom.fstarjetbrainsassistant.FStarIcons
import javax.swing.Icon

/**
 * Registers `.fst` and `.fsti` as native F* files backed by [FStarLanguage] and [FStarParserDefinition].
 *
 * Intentionally does NOT implement `TextMateBackedFileType`: JetBrains's TextMate plugin replaces
 * any `TextMateBackedFileType` with `TextMateFileType` (`EmptyLexer` -> single file-wide PSI leaf),
 * which causes `EditorMouseHoverPopupManager` (`HoverPopupContext.compareTo`) to treat every symbol
 * in the file as the same PSI element and fail to update hover tooltips when moving between symbols.
 * TextMate syntax highlighting and brace matching still run via `TextMateEditorHighlighterProvider`,
 * `TextMateSyntaxHighlighterFactory`, and `TextMateBraceMatcher` registered for `F*` / `FStar`.
 */
object FStarFileType : LanguageFileType(FStarLanguage) {
    const val NAME: String = "F*"

    override fun getName(): String = NAME

    override fun getDescription(): String = "F* source or interface file"

    override fun getDefaultExtension(): String = "fst"

    override fun getIcon(): Icon = FStarIcons.FILE
}
