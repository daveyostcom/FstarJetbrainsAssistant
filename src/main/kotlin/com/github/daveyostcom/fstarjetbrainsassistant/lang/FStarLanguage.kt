package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.lang.Language

object FStarLanguage : Language("FStar") {
    private fun readResolve(): Any = FStarLanguage

    override fun getDisplayName(): String = "F*"

    override fun isCaseSensitive(): Boolean = true
}
