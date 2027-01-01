package com.nextscan.detekt

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtNamedFunction

/**
 * Audita llamadas a `Text(...)` y `BasicText(...)` dentro de funciones `@Composable` para impedir
 * recortes silenciosos o desbordes cuando se fija `maxLines` o `softWrap = false` sin definir
 * `overflow = TextOverflow.Ellipsis` (o migrar a `AdaptiveSingleLineText`).
 */
class ComposeTextOverflowGuard(config: Config) :
  Rule(
    config = config,
    description = "Exige política explícita de overflow cuando un texto Compose fija maxLines o softWrap = false.",
  ) {

  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val calleeName = expression.calleeExpression?.text ?: return
    if (calleeName !in TEXT_COMPOSABLES) return
    if (!isInsideComposableFunction(expression)) return

    val namedArgs =
      expression.valueArguments
        .mapNotNull { arg -> arg.getArgumentName()?.asName?.asString()?.let { it to arg.getArgumentExpression()?.text } }
        .toMap()

    val hasOverflow = "overflow" in namedArgs
    val hasMaxLines = "maxLines" in namedArgs
    val hasSoftWrapFalse = namedArgs["softWrap"]?.trim() == "false"

    if (hasMaxLines && !hasOverflow) {
      report(
        Finding(
          entity = Entity.from(expression),
          message =
            "La llamada '$calleeName' define 'maxLines' sin especificar 'overflow'. " +
              "Añade 'overflow = TextOverflow.Ellipsis' o usa 'AdaptiveSingleLineText' para evitar recortes en pantallas extremas.",
        ),
      )
    } else if (hasSoftWrapFalse && !hasOverflow) {
      report(
        Finding(
          entity = Entity.from(expression),
          message =
            "La llamada '$calleeName' usa 'softWrap = false' sin 'overflow'. " +
              "Especifica 'overflow = TextOverflow.Ellipsis' o usa 'AdaptiveSingleLineText' para prevenir desbordamiento.",
        ),
      )
    }
  }

  private fun isInsideComposableFunction(expression: PsiElement): Boolean {
    var current: PsiElement? = expression.parent
    while (current != null) {
      if (current is KtNamedFunction && current.annotationEntries.any { it.shortName?.asString() == "Composable" }) {
        return true
      }
      current = current.parent
    }
    return false
  }

  private companion object {
    val TEXT_COMPOSABLES = setOf("Text", "BasicText")
  }
}
