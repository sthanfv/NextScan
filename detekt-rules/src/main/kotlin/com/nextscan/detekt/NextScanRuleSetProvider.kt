package com.nextscan.detekt

import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

/** Proveedor del conjunto de reglas personalizadas de NextScan para Detekt 2.0. */
class NextScanRuleSetProvider : RuleSetProvider {

  override val ruleSetId: RuleSetId = RuleSetId("nextscan")

  override fun instance(): RuleSet =
    RuleSet(
      id = ruleSetId,
      rules =
        listOf(
          ::MaxFileLines,
          ::NoSemicolons,
          ::ComposeTextOverflowGuard,
          ::ComposeFixedHeightClipGuard,
          ::ComposeSelectorTouchAndOverlapGuard,
        ),
    )
}
