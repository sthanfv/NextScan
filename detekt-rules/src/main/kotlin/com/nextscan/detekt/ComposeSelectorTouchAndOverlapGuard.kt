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
 * Audita selectores y controles interactivos Compose para prevenir solapamiento táctil/vertical y
 * saltos imprevistos a dos líneas:
 * 1. Prohíbe dimensiones rígidas `< 48 dp` (`.size/.width/.height`) en el `Modifier` de selectores
 *    y botones sin `minimumInteractiveComponentSize()`.
 * 2. Exige que las etiquetas de chips/selectores (`FilterChip`, `AssistChip`, `InputChip`,
 *    `SuggestionChip`) usen `AdaptiveSingleLineText` o `Text(..., maxLines = 1, overflow = ...)`.
 */
class ComposeSelectorTouchAndOverlapGuard(config: Config) :
  Rule(
    config = config,
    description = "Protege selectores Compose contra áreas táctiles menores a 48 dp y etiquetas multilínea desbordadas.",
  ) {

  @Configuration("Dimensión táctil mínima permitida en dp para selectores y botones interactivos.")
  private val minTouchTargetDp: Int by config(defaultValue = DEFAULT_MIN_TOUCH_DP)

  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val calleeName = expression.calleeExpression?.text ?: return
    if (calleeName !in SELECTOR_CONTROLS) return
    if (!isInsideComposableFunction(expression)) return

    auditTouchTargetModifier(expression, calleeName)
    if (calleeName in CHIP_CONTROLS) {
      auditChipLabelSingleLine(expression, calleeName)
    }
  }

  private fun auditTouchTargetModifier(call: KtCallExpression, calleeName: String) {
    val modifierText =
      call.valueArguments
        .firstOrNull { it.getArgumentName()?.asName?.asString() == "modifier" }
        ?.getArgumentExpression()
        ?.text ?: return
    if (modifierText.contains("minimumInteractiveComponentSize(")) return

    RIGID_DIM_REGEX.findAll(modifierText).forEach { match ->
      val dimName = match.groupValues[1]
      val value = match.groupValues[2].toDoubleOrNull() ?: return@forEach
      if (value < minTouchTargetDp.toDouble()) {
        val formatted = formatDp(value)
        report(
          Finding(
            entity = Entity.from(call),
            message =
              "El selector '$calleeName' aplica '.$dimName($formatted.dp)' (< $minTouchTargetDp dp), " +
                "lo que provoca compresión táctil o solapamiento. Ajusta solo el icono interno o usa 'sizeIn(minWidth = 48.dp, minHeight = 48.dp)'.",
          ),
        )
      }
    }
  }

  private fun auditChipLabelSingleLine(chipCall: KtCallExpression, calleeName: String) {
    val labelArg =
      chipCall.valueArguments
        .firstOrNull { it.getArgumentName()?.asName?.asString() == "label" }
        ?.getArgumentExpression() ?: return

    val labelCalls = mutableListOf<KtCallExpression>()
    collectCalls(labelArg, labelCalls)
    if (labelCalls.any { it.calleeExpression?.text == "AdaptiveSingleLineText" }) return

    labelCalls.filter { it.calleeExpression?.text == "Text" }.forEach { textCall ->
      val hasMaxLines =
        textCall.valueArguments.any { it.getArgumentName()?.asName?.asString() == "maxLines" }
      if (!hasMaxLines) {
        report(
          Finding(
            entity = Entity.from(textCall),
            message =
              "La etiqueta del selector '$calleeName' usa 'Text(...)' sin 'maxLines = 1'. " +
                "Usa 'AdaptiveSingleLineText' o 'maxLines = 1' con 'overflow = TextOverflow.Ellipsis' para evitar saltos a 2 líneas y solapamiento vertical.",
          ),
        )
      }
    }
  }

  private fun collectCalls(element: PsiElement, out: MutableList<KtCallExpression>) {
    if (element is KtCallExpression) out += element
    var child = element.firstChild
    while (child != null) {
      collectCalls(child, out)
      child = child.nextSibling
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

  private fun formatDp(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

  private companion object {
    const val DEFAULT_MIN_TOUCH_DP = 48
    val RIGID_DIM_REGEX = Regex("""\.(size|width|height)\(\s*(\d+(?:\.\d+)?)\s*\.dp\s*\)""")
    val CHIP_CONTROLS = setOf("FilterChip", "AssistChip", "InputChip", "SuggestionChip")
    val SELECTOR_CONTROLS =
      setOf(
        "IconButton",
        "FilledIconButton",
        "FilledTonalIconButton",
        "OutlinedIconButton",
        "IconToggleButton",
        "FilledIconToggleButton",
        "FilledTonalIconToggleButton",
        "OutlinedIconToggleButton",
        "Button",
        "FilledTonalButton",
        "OutlinedButton",
        "TextButton",
        "ElevatedButton",
        "Checkbox",
        "RadioButton",
        "Switch",
        "Slider",
        "RangeSlider",
        "Tab",
        "LeadingIconTab",
      ) + CHIP_CONTROLS
  }
}
