package com.github.daveyostcom.fstarjetbrainsassistant.lang

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.ASTNode
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiParser
import com.intellij.lexer.Lexer
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet

class FStarFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, FStarLanguage) {
    override fun getFileType(): FileType = FStarFileType

    override fun toString(): String = "F* File"
}

class FStarParser : PsiParser {
    override fun parse(root: IElementType, builder: PsiBuilder): ASTNode {
        val rootMarker = builder.mark()
        while (!builder.eof()) {
            builder.advanceLexer()
        }
        rootMarker.done(root)
        return builder.treeBuilt
    }
}

class FStarParserDefinition : ParserDefinition {
    override fun createLexer(project: Project?): Lexer = FStarLexer()

    override fun createParser(project: Project?): PsiParser = FStarParser()

    override fun getFileNodeType(): IFileElementType = FStarTokenTypes.FILE

    override fun getCommentTokens(): TokenSet = FStarTokenTypes.COMMENTS

    override fun getStringLiteralElements(): TokenSet = FStarTokenTypes.STRINGS

    override fun createElement(node: ASTNode): PsiElement = ASTWrapperPsiElement(node)

    override fun createFile(viewProvider: FileViewProvider): PsiFile = FStarFile(viewProvider)
}
