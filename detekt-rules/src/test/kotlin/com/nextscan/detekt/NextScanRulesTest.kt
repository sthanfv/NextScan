package com.nextscan.detekt

import dev.detekt.api.Config
import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas unitarias de las reglas personalizadas de Detekt 2.0 de NextScan. */
class NextScanRulesTest {

  @Test
  fun maxFileLines_permiteExactamente400Lineas() {
    val code = (1..400).joinToString(separator = "\n") { "val v$it = $it" } + "\n"
    val findings = MaxFileLines(Config.empty).lint(code)
    assertTrue("No debe reportar archivos con 400 líneas exactas.", findings.isEmpty())
  }

  @Test
  fun maxFileLines_reportaCuandoSupera400Lineas() {
    val code = (1..401).joinToString(separator = "\n") { "val v$it = $it" } + "\n"
    val findings = MaxFileLines(Config.empty).lint(code)
    assertEquals(1, findings.size)
    assertTrue(findings.first().message.contains("401"))
  }

  @Test
  fun maxFileLines_respetaConfiguracionPersonalizada() {
    val rule = MaxFileLines(TestConfig("maxLines" to 5))
    val code = (1..6).joinToString(separator = "\n") { "val item$it = $it" }
    val findings = rule.lint(code)
    assertEquals(1, findings.size)
    assertTrue(findings.first().message.contains("5"))
  }

  @Test
  fun noSemicolons_permiteCodigoLimpioYCadenasOComentarios() {
    val code =
      """
      // Comentario con ; permitido
      /* Bloque con ; permitido */
      fun ejemplo(): String {
        val texto = "hola; mundo"
        val caracter = ';'
        return texto + caracter
      }
      """.trimIndent()
    val findings = NoSemicolons(Config.empty).lint(code)
    assertTrue("No debe marcar ';' dentro de cadenas, caracteres o comentarios.", findings.isEmpty())
  }

  @Test
  fun noSemicolons_reportaSentenciasCompactadasYFinales() {
    val code =
      """
      fun compacto() {
        val a = 1; val b = 2
        println(a + b);
      }
      """.trimIndent()
    val findings = NoSemicolons(Config.empty).lint(code)
    assertEquals(2, findings.size)
  }

  @Test
  fun noSemicolons_permiteTerminadorObligatorioDeEnumConMiembros() {
    val code =
      """
      enum class Tema(val id: String) {
        CLARO("light"),
        OSCURO("dark");

        companion object {
          fun porDefecto() = CLARO
        }
      }
      """.trimIndent()
    val findings = NoSemicolons(Config.empty).lint(code)
    assertTrue("El ';' obligatorio tras las entradas de un enum con miembros debe permitirse.", findings.isEmpty())
  }

  @Test
  fun noSemicolons_reportaTerminadorRedundanteEnEnumSinMiembros() {
    val code =
      """
      enum class Simple {
        UNO,
        DOS;
      }
      """.trimIndent()
    val findings = NoSemicolons(Config.empty).lint(code)
    assertEquals(1, findings.size)
  }

  @Test
  fun noSemicolons_reportaTerminadorDuplicadoEnEnumConMiembros() {
    val code =
      """
      enum class Doble {
        UNO,
        DOS;;

        fun etiqueta() = name
      }
      """.trimIndent()
    val findings = NoSemicolons(Config.empty).lint(code)
    assertEquals(1, findings.size)
  }

  @Test
  fun noSemicolons_reportaTerminadorSeparadoDuplicadoEnEnumConMiembros() {
    val code =
      """
      enum class DobleSeparado {
        UNO,
        DOS; ;

        fun etiqueta() = name
      }
      """.trimIndent()
    val findings = NoSemicolons(Config.empty).lint(code)
    assertEquals(1, findings.size)
  }
}
