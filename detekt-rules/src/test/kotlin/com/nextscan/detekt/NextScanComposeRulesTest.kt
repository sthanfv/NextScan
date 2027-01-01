package com.nextscan.detekt

import dev.detekt.api.Config
import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias de las reglas personalizadas de auditoría Compose (`ComposeTextOverflowGuard`,
 * `ComposeFixedHeightClipGuard` y `ComposeSelectorTouchAndOverlapGuard`) en `:detekt-rules`.
 */
class NextScanComposeRulesTest {

  @Test
  fun textOverflowGuard_reportaMaxLinesYSoftWrapSinOverflow() {
    val badCode =
      """
      @Composable
      fun CabeceraRota() {
        Text(text = "Título muy largo", maxLines = 1)
        BasicText(text = "Sin salto", softWrap = false)
      }
      """.trimIndent()
    val findings = ComposeTextOverflowGuard(Config.empty).lint(badCode)
    assertEquals(2, findings.size)
  }

  @Test
  fun textOverflowGuard_permiteTextConOverflowYAdaptiveSingleLineText() {
    val goodCode =
      """
      @Composable
      fun CabeceraSegura() {
        Text(text = "Título largo", maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text = "Párrafo libre que puede fluir en varias líneas")
        AdaptiveSingleLineText(text = "Autoescalable")
      }
      """.trimIndent()
    val findings = ComposeTextOverflowGuard(Config.empty).lint(goodCode)
    assertTrue("No debe reportar textos con overflow explícito ni AdaptiveSingleLineText.", findings.isEmpty())
  }

  @Test
  fun fixedHeightClipGuard_reportaAlturaRigidaEnBotonesYFilasConTexto() {
    val badCode =
      """
      @Composable
      fun BarraRigida() {
        Button(onClick = {}, modifier = Modifier.height(44.dp)) {
          Text("Guardar")
        }
        Row(modifier = Modifier.fillMaxWidth().height(36.dp)) {
          AdaptiveSingleLineText("Etiqueta")
        }
      }
      """.trimIndent()
    val findings = ComposeFixedHeightClipGuard(Config.empty).lint(badCode)
    assertEquals(2, findings.size)
  }

  @Test
  fun fixedHeightClipGuard_permiteHeightInYContenedoresSinTexto() {
    val goodCode =
      """
      @Composable
      fun BarraAdaptativa() {
        Button(onClick = {}, modifier = Modifier.heightIn(min = 48.dp)) {
          AdaptiveSingleLineText("Guardar")
        }
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
          Text("Etiqueta", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(modifier = Modifier.height(4.dp)) {
          Box(modifier = Modifier.fillMaxWidth())
        }
      }
      """.trimIndent()
    val findings = ComposeFixedHeightClipGuard(Config.empty).lint(goodCode)
    assertTrue("Debe permitir heightIn(min = ...) y divisores decorativos sin texto.", findings.isEmpty())
  }

  @Test
  fun selectorTouchGuard_reportaIconButtonMenorA48dpYChipSinMaxLines() {
    val badCode =
      """
      @Composable
      fun SelectoresApretados() {
        IconButton(onClick = {}, modifier = Modifier.size(36.dp)) {
          Icon(imageVector = Icons.Rounded.Close, contentDescription = "Cerrar")
        }
        FilterChip(
          selected = true,
          onClick = {},
          label = { Text("Filtro muy largo sin límite") },
        )
        Slider(
          value = 0.5f,
          onValueChange = {},
          modifier = Modifier.height(28.dp),
        )
      }
      """.trimIndent()
    val findings = ComposeSelectorTouchAndOverlapGuard(Config.empty).lint(badCode)
    assertEquals(3, findings.size)
  }

  @Test
  fun selectorTouchGuard_permiteTouchTarget48dpYChipConAdaptiveText() {
    val goodCode =
      """
      @Composable
      fun SelectoresSeguros() {
        IconButton(onClick = {}, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
          Icon(imageVector = Icons.Rounded.Close, contentDescription = "Cerrar", modifier = Modifier.size(18.dp))
        }
        FilterChip(
          selected = true,
          onClick = {},
          modifier = Modifier.heightIn(min = 48.dp),
          label = { AdaptiveSingleLineText("Filtro seguro") },
        )
        AssistChip(
          onClick = {},
          label = { Text("Chip seguro", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
      }
      """.trimIndent()
    val findings = ComposeSelectorTouchAndOverlapGuard(Config.empty).lint(goodCode)
    assertTrue("Debe aprobar selectores con área táctil >= 48 dp y etiqueta de una línea.", findings.isEmpty())
  }

  @Test
  fun selectorTouchGuard_respetaConfiguracionPersonalizadaDeMinTouchTarget() {
    val rule = ComposeSelectorTouchAndOverlapGuard(TestConfig("minTouchTargetDp" to 56))
    val code =
      """
      @Composable
      fun BotonDe50() {
        IconButton(onClick = {}, modifier = Modifier.size(50.dp)) {
          Icon(imageVector = Icons.Rounded.Check, contentDescription = "Ok")
        }
      }
      """.trimIndent()
    val findings = rule.lint(code)
    assertEquals(1, findings.size)
    assertTrue(findings.first().message.contains("56"))
  }
}
