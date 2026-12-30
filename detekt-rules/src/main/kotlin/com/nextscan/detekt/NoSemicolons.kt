package com.nextscan.detekt

import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiWhiteSpace
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassBody
import org.jetbrains.kotlin.psi.KtEnumEntry
import org.jetbrains.kotlin.psi.KtFile

/**
 * Prohíbe el uso de punto y coma (`;`) en código Kotlin, salvo el único terminador
 * sintácticamente obligatorio tras las entradas de un `enum class` cuando existen
 * miembros, propiedades o `companion object` declarados a continuación.
 */
class NoSemicolons(config: Config) :
  Rule(
    config = config,
    description = "Prohíbe puntos y coma redundantes o usados para compactar sentencias en una sola línea.",
  ) {

  override fun visitKtFile(file: KtFile) {
    super.visitKtFile(file)
    checkElement(file)
  }

  private fun checkElement(element: PsiElement) {
    val elementType = element.node?.elementType
    val isForbiddenDouble = elementType == KtTokens.DOUBLE_SEMICOLON
    val isForbiddenSingle = elementType == KtTokens.SEMICOLON && !isMandatoryEnumTerminator(element)
    if (isForbiddenDouble || isForbiddenSingle) {
      val message =
        if (isForbiddenDouble) {
          "Evita usar punto y coma doble ';;' en código Kotlin. Elimina el terminador duplicado."
        } else {
          "Evita usar punto y coma ';' en código Kotlin. Separa las sentencias en líneas distintas " +
            "o elimina el terminador redundante."
        }
      report(Finding(entity = Entity.from(element), message = message))
    }
    var child = element.firstChild
    while (child != null) {
      checkElement(child)
      child = child.nextSibling
    }
  }

  private fun isMandatoryEnumTerminator(semicolon: PsiElement): Boolean {
    val parent = semicolon.parent
    return when (parent) {
      is KtEnumEntry -> {
        val body = parent.parent as? KtClassBody ?: return false
        val ownerClass = body.parent as? KtClass ?: return false
        if (!ownerClass.isEnum()) return false
        val next = nextSignificantSibling(parent)
        val isLastTokenInEntry = nextSignificantSibling(semicolon) == null
        isLastTokenInEntry && isEnumMemberDeclaration(next)
      }
      is KtClassBody -> {
        val ownerClass = parent.parent as? KtClass ?: return false
        if (!ownerClass.isEnum()) return false
        val prev = prevSignificantSibling(semicolon)
        val next = nextSignificantSibling(semicolon)
        val closesEntryList = prev == null || prev is KtEnumEntry || prev.node?.elementType == KtTokens.LBRACE
        closesEntryList && isEnumMemberDeclaration(next)
      }
      else -> false
    }
  }

  private fun isEnumMemberDeclaration(element: PsiElement?): Boolean {
    if (element == null || element is KtEnumEntry) return false
    val type = element.node?.elementType
    return type != KtTokens.RBRACE && type != KtTokens.SEMICOLON && type != KtTokens.DOUBLE_SEMICOLON
  }

  private fun nextSignificantSibling(element: PsiElement): PsiElement? {
    var cursor = element.nextSibling
    while (cursor != null && isTrivia(cursor)) {
      cursor = cursor.nextSibling
    }
    return cursor
  }

  private fun prevSignificantSibling(element: PsiElement): PsiElement? {
    var cursor = element.prevSibling
    while (cursor != null && isTrivia(cursor)) {
      cursor = cursor.prevSibling
    }
    return cursor
  }

  private fun isTrivia(element: PsiElement): Boolean {
    if (element is PsiWhiteSpace || element is PsiComment) return true
    val type = element.node?.elementType
    return type == KtTokens.WHITE_SPACE ||
      type == KtTokens.EOL_COMMENT ||
      type == KtTokens.BLOCK_COMMENT ||
      type == KtTokens.DOC_COMMENT ||
      type == KtTokens.SHEBANG_COMMENT
  }
}
