package com.nextscan.detekt

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtNamedFunction

/**
 * Audita componentes interactivos y contenedores Compose con texto para prohibir alturas rígidas
 * `.height(X.dp)` que recortan o provocan solapamiento vertical cuando el usuario amplía
 * `fontScale` (`1.3×–2.0×`) o utiliza resoluciones extremas. Exige usar `Modifier.heightIn(min = ...)`.
 */
class ComposeFixedHeightClipGuard(config: Config) :
  Rule(
    config = config,
    description = "Prohíbe alturas fijas .height(X.dp) en controles y contenedores Compose que renderizan texto.",
  ) {

  @Configuration("Altura máxima en dp considerada crítica para recorte vertical por fontScale.")
  private val maxRigidHeightDp: Int by config(defaultValue = DEFAULT_MAX_RIGID_HEIGHT_DP)

  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val calleeName = expression.calleeExpression?.text ?: return
    val isInteractiveTextControl = calleeName in INTERACTIVE_TEXT_CONTROLS
    val isLayoutContainer = calleeName in LAYOUT_CONTAINERS
    if (!isInteractiveTextControl && !isLayoutContainer) return
    if (!isInsideComposableFunction(expression)) return

    val modifierExpr = findModifierExpression(expression) ?: return
    val fixedHeights = extractRigidHeightDpValues(modifierExpr)
    if (fixedHeights.isEmpty()) return

    if (isLayoutContainer && !containsTextContent(expression)) return

    fixedHeights.forEach { heightDp ->
      if (heightDp <= maxRigidHeightDp.toDouble()) {
        val formatted = formatDp(heightDp)
        report(
          Finding(
            entity = Entity.from(expression),
            message =
              "Evita altura rígida '.height($formatted.dp)' en '$calleeName': al aumentar 'fontScale' " +
                "o en pantallas estrechas recorta o solapa verticalmente el contenido. Usa 'Modifier.heightIn(min = $formatted.dp)'.",
          ),
        )
      }
    }
  }

  private fun findModifierExpression(call: KtCallExpression): String? =
    call.valueArguments
      .firstOrNull { it.getArgumentName()?.asName?.asString() == "modifier" }
      ?.getArgumentExpression()
      ?.text

  private fun extractRigidHeightDpValues(modifierText: String): List<Double> =
    RIGID_HEIGHT_REGEX.findAll(modifierText).mapNotNull { m -> m.groupValues[1].toDoubleOrNull() }.toList()

  private fun containsTextContent(containerCall: KtCallExpression): Boolean {
    val lambdaBody = containerCall.lambdaArguments.lastOrNull()?.getLambdaExpression()?.bodyExpression ?: return false
    return hasDescendantCallIn(lambdaBody, TEXT_CHILDREN)
  }

  private fun hasDescendantCallIn(element: PsiElement, names: Set<String>): Boolean {
    if (element is KtCallExpression && element.calleeExpression?.text in names) return true
    var child = element.firstChild
    while (child != null) {
      if (hasDescendantCallIn(child, names)) return true
      child = child.nextSibling
    }
    return false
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

  private fun formatDp(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

  private companion object {
    const val DEFAULT_MAX_RIGID_HEIGHT_DP = 72
    val RIGID_HEIGHT_REGEX = Regex("""\.height\(\s*(\d+(?:\.\d+)?)\s*\.dp\s*\)""")
    val INTERACTIVE_TEXT_CONTROLS =
      setOf(
        "Button",
        "FilledTonalButton",
        "OutlinedButton",
        "TextButton",
        "ElevatedButton",
        "FilterChip",
        "AssistChip",
        "InputChip",
        "SuggestionChip",
      )
    val LAYOUT_CONTAINERS = setOf("Row", "Column")
    val TEXT_CHILDREN = setOf("Text", "BasicText", "AdaptiveSingleLineText", "OutlinedTextField", "TextField")
  }
}
