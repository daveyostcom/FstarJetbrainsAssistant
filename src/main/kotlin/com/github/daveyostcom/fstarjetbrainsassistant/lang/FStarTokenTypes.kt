package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet

class FStarTokenType(debugName: String) : IElementType(debugName, FStarLanguage) {
    override fun toString(): String = "FStarTokenType.${super.toString()}"
}

object FStarTokenTypes {
    val FILE: IFileElementType = IFileElementType("FSTAR_FILE", FStarLanguage)

    val IDENTIFIER: IElementType = FStarTokenType("IDENTIFIER")
    val NUMBER: IElementType = FStarTokenType("NUMBER")
    val STRING: IElementType = FStarTokenType("STRING")
    val CHAR: IElementType = FStarTokenType("CHAR")
    val LINE_COMMENT: IElementType = FStarTokenType("LINE_COMMENT")
    val BLOCK_COMMENT: IElementType = FStarTokenType("BLOCK_COMMENT")
    val OPERATOR: IElementType = FStarTokenType("OPERATOR")
    val PUNCTUATION: IElementType = FStarTokenType("PUNCTUATION")

    val COMMENTS: TokenSet = TokenSet.create(LINE_COMMENT, BLOCK_COMMENT)
    val STRINGS: TokenSet = TokenSet.create(STRING, CHAR)
}
