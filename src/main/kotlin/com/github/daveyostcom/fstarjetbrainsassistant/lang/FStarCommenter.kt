package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.lang.Commenter

class FStarCommenter : Commenter {
    override fun getLineCommentPrefix(): String = "//"

    override fun getBlockCommentPrefix(): String = "(*"

    override fun getBlockCommentSuffix(): String = "*)"

    override fun getCommentedBlockCommentPrefix(): String = "(*"

    override fun getCommentedBlockCommentSuffix(): String = "*)"
}
