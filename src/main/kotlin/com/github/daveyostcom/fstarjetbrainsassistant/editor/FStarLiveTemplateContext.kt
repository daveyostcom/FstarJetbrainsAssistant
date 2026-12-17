package com.github.daveyostcom.fstarjetbrainsassistant.editor

import com.intellij.codeInsight.template.TemplateActionContext
import com.intellij.codeInsight.template.TemplateContextType
import com.github.daveyostcom.fstarjetbrainsassistant.lang.FStarFile

/**
 * Activates bundled F* live templates and Unicode math shortcuts inside `.fst` / `.fsti` files.
 */
class FStarLiveTemplateContext : TemplateContextType("F*") {
    override fun isInContext(templateActionContext: TemplateActionContext): Boolean {
        return templateActionContext.file is FStarFile
    }
}
