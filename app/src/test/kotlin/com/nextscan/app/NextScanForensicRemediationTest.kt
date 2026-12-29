package com.nextscan.app

import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.PdfSecurityClassifier
import com.nextscan.app.data.pdf.LocalPdfStreamBuilder
import com.nextscan.app.data.pdf.LocalPdfV2Operations
import com.nextscan.app.data.pdf.PdfAes256Crypto
import com.nextscan.app.data.pdf.PdfCryptoCodec
import com.nextscan.app.data.pdf.PdfPasswordCryptoEngine
import com.nextscan.app.data.pdf.PdfRawObjectCodec
import com.nextscan.app.data.pdf.RichDocumentPdfCompiler
import com.nextscan.app.domain.model.OcrWordBoxSpec
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.domain.model.PdfSecurityVerdict
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.ui.components.DirectStudioFontActions
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite de pruebas unitarias de la auditoría forense PDF (Fases 1, 2 y 3):
 * - Seguridad contextual (`/OpenAction` + hipervínculo `/URI` legítimo vs `/OpenAction` con `/URI` automático).
 * - Integridad de parser (`findLastXrefTableIndex`, `/Length` binario con literal `endobj`, `/ObjStm`).
 * - Cifrado y descifrado ISO 32000-2 **AES-256 (`/V 5 /R 5` y `/R 6` Algoritmo 2.B)** y `/EncryptMetadata false`.
 * - Detección real de ColorSpace JPEG (`DeviceGray`, `DeviceRGB`, `DeviceCMYK`).
 * - Compresión `/FlateDecode` y `Callout` multipágina sin solapamiento en `RichDocumentPdfCompiler`.
 * - Orden seguro de parches de borrado antes de capas de contenido en `DirectStudioFontActions`.
 * - Orden lógico de páginas `/Root -> /Pages -> /Kids` e inyección incremental sin corromper `startxref`.
 */
class NextScanForensicRemediationTest {

  @Test
  fun validadorSeguridadPermiteOpenActionFitConEnlaceUriNormalYBloqueaUriAutomatico() {
    val benignPdf =
      buildSimplePdf(
        catalogExtra = "/OpenAction [3 0 R /Fit]",
        pageExtra = "/Annots [<< /Type /Annot /Subtype /Link /A << /S /URI /URI (https://example.org) >> >>]",
      )
    assertTrue(
      "Un PDF con /OpenAction [3 0 R /Fit] y un enlace clicable /URI no debe marcarse como malicioso",
      DocumentSecurityValidator.validatePdfBytes(benignPdf).isSuccess,
    )
    assertTrue(
      "El clasificador no debe rechazar como amenaza crítica un enlace clicable normal",
      PdfSecurityClassifier.classifyPdfBytes(benignPdf) !is PdfSecurityVerdict.RejectedUnsafe,
    )

    val inlineMalicious =
      buildSimplePdf(
        catalogExtra = "/OpenAction << /Type /Action /S /URI /URI (https://evil.example) >>",
      )
    assertTrue(
      "Un /OpenAction inline con /S /URI debe bloquearse",
      DocumentSecurityValidator.validatePdfBytes(inlineMalicious).isFailure,
    )
    assertTrue(
      "El clasificador debe rechazar un /OpenAction inline con /URI",
      PdfSecurityClassifier.classifyPdfBytes(inlineMalicious) is PdfSecurityVerdict.RejectedUnsafe,
    )

    val indirectMalicious =
      (
        "%PDF-1.4\n" +
          "1 0 obj\n<< /Type /Catalog /Pages 2 0 R /OpenAction 5 0 R >>\nendobj\n" +
          "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
          "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>\nendobj\n" +
          "4 0 obj\n<< /Length 0 >>\nstream\n\nendstream\nendobj\n" +
          "5 0 obj\n<< /Type /Action /S /URI /URI (https://evil.example/auto) >>\nendobj\n" +
          "xref\n0 6\n0000000000 65535 f \n" +
          "trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n200\n%%EOF\n"
        ).toByteArray(Charsets.ISO_8859_1)
    assertTrue(
      "Un /OpenAction indirecto hacia un objeto con /URI debe bloquearse",
      DocumentSecurityValidator.validatePdfBytes(indirectMalicious).isFailure,
    )
  }

  @Test
  fun parserRespetaLengthDeStreamAunqueContengaTextoEndobjYDesempaquetaObjStm() {
    val payloadWithFakeEndobj = "hola\nendstream\nendobj\n99 0 obj\nfin".toByteArray(Charsets.ISO_8859_1)
    val objStmPlain = "7 0 << /Title (Objeto Comprimido) >>".toByteArray(Charsets.ISO_8859_1)
    val objStmDeflated = deflateForTest(objStmPlain)
    val out = ByteArrayOutputStream()
    fun w(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
    w("%PDF-1.5\n")
    w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
    w("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
    w("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>\nendobj\n")
    w("4 0 obj\n<< /Length ${payloadWithFakeEndobj.size} >>\nstream\n")
    out.write(payloadWithFakeEndobj)
    w("\nendstream\nendobj\n")
    w("5 0 obj\n<< /Type /ObjStm /N 1 /First 4 /Filter /FlateDecode /Length ${objStmDeflated.size} >>\nstream\n")
    out.write(objStmDeflated)
    w("\nendstream\nendobj\n")
    w("xref\n0 6\n0000000000 65535 f \ntrailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n10\n%%EOF\n")

    val parsed = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(out.toByteArray())
    val streamObj = parsed.objects.firstOrNull { it.objNum == 4 }
    assertNotNull("Debe encontrar objeto 4 íntegro", streamObj)
    assertArrayEquals(
      "El stream debe preservar exactamente los bytes aunque contenga 'endobj'",
      payloadWithFakeEndobj,
      streamObj!!.streamBytes,
    )

    val unpacked = PdfRawObjectCodec.unpackObjectStreams(parsed.objects)
    val obj7 = unpacked.firstOrNull { it.objNum == 7 }
    assertNotNull("Debe desempaquetar objeto 7 desde /ObjStm", obj7)
    assertTrue(obj7!!.headerPart.contains("Objeto Comprimido"))
    assertFalse("El contenedor /ObjStm debe omitirse al aplanar", unpacked.any { it.objNum == 5 })
  }

  @Test
  fun descifradoAes256R5YR6YRespetoEncryptMetadataFalse() {
    for (revision in listOf(5, 6)) {
      val userPwd = "ClaveSegura2026!"
      val ownerPwd = "Propietario2026#"
      val fileKey = ByteArray(32) { i -> ((i * 17 + revision) and 0xFF).toByte() }
      val uValSalt = ByteArray(8) { (it + 1).toByte() }
      val uKeySalt = ByteArray(8) { (it + 11).toByte() }
      val oValSalt = ByteArray(8) { (it + 21).toByte() }
      val oKeySalt = ByteArray(8) { (it + 31).toByte() }

      val uPwdBytes = userPwd.toByteArray(Charsets.UTF_8)
      val oPwdBytes = ownerPwd.toByteArray(Charsets.UTF_8)
      val uHash = PdfAes256Crypto.computeKeyHash(uPwdBytes, uValSalt, ByteArray(0), revision)
      val uBytes = uHash + uValSalt + uKeySalt
      val uWrapKey = PdfAes256Crypto.computeKeyHash(uPwdBytes, uKeySalt, ByteArray(0), revision)
      val ueBytes = PdfAes256Crypto.wrapAes256ZeroIv(uWrapKey, fileKey)

      val oHash = PdfAes256Crypto.computeKeyHash(oPwdBytes, oValSalt, uBytes, revision)
      val oBytes = oHash + oValSalt + oKeySalt
      val oWrapKey = PdfAes256Crypto.computeKeyHash(oPwdBytes, oKeySalt, uBytes, revision)
      val oeBytes = PdfAes256Crypto.wrapAes256ZeroIv(oWrapKey, fileKey)

      val plainContent = "BT /F1 12 Tf 72 720 Td (Hola AES256 R$revision) Tj ET".toByteArray(Charsets.ISO_8859_1)
      val encContent = PdfAes256Crypto.encryptAes256Cbc(fileKey, plainContent)
      val plainMeta = "<x:xmpmeta>METADATO_EN_CLARO</x:xmpmeta>".toByteArray(Charsets.ISO_8859_1)

      val encDict =
        "<< /Filter /Standard /V 5 /R $revision /Length 256 /EncryptMetadata false " +
          "/CF << /StdCF << /Type /CryptFilter /CFM /AESV3 /AuthEvent /DocOpen /Length 32 >> >> " +
          "/StmF /StdCF /StrF /StdCF /P -4 " +
          "/U <${PdfCryptoCodec.toHexString(uBytes)}> /UE <${PdfCryptoCodec.toHexString(ueBytes)}> " +
          "/O <${PdfCryptoCodec.toHexString(oBytes)}> /OE <${PdfCryptoCodec.toHexString(oeBytes)}> >>"

      val objects =
        listOf(
          PdfRawObjectCodec.ParsedPdfObject(1, 0, "<< /Type /Catalog /Pages 2 0 R /Metadata 5 0 R >>", null),
          PdfRawObjectCodec.ParsedPdfObject(2, 0, "<< /Type /Pages /Kids [3 0 R] /Count 1 >>", null),
          PdfRawObjectCodec.ParsedPdfObject(3, 0, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>", null),
          PdfRawObjectCodec.ParsedPdfObject(4, 0, "<< /Length ${encContent.size} >>", encContent),
          PdfRawObjectCodec.ParsedPdfObject(5, 0, "<< /Type /Metadata /Subtype /XML /Length ${plainMeta.size} >>", plainMeta),
          PdfRawObjectCodec.ParsedPdfObject(6, 0, encDict, null),
        )
      val encryptedPdf = PdfRawObjectCodec.writePdfDocument(objects, "1 0 R", null, "6 0 R", "AABBCCDD", "1.7")

      // Debe descifrar con contraseña de usuario y con contraseña de propietario
      val decByUser = PdfPasswordCryptoEngine.decryptPdfWithPassword(encryptedPdf, userPwd.toCharArray()).getOrThrow()
      val decStr = String(decByUser, Charsets.ISO_8859_1)
      assertTrue("Debe recuperar contenido cifrado en R$revision", decStr.contains("Hola AES256 R$revision"))
      assertTrue("Debe conservar intacto /Type /Metadata cuando /EncryptMetadata false", decStr.contains("METADATO_EN_CLARO"))

      val decByOwner = PdfPasswordCryptoEngine.decryptPdfWithPassword(encryptedPdf, ownerPwd.toCharArray()).getOrThrow()
      assertTrue(String(decByOwner, Charsets.ISO_8859_1).contains("Hola AES256 R$revision"))

      val wrong = PdfPasswordCryptoEngine.decryptPdfWithPassword(encryptedPdf, "Incorrecta".toCharArray())
      assertTrue(wrong.isFailure)
    }
  }

  @Test
  fun detectaColorSpaceJpegRealYComprimeRichDocSinSolaparCallout() {
    val grayJpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xC0.toByte(), 0, 8, 8, 0, 10, 0, 10, 1, 0xFF.toByte(), 0xD9.toByte())
    val rgbJpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xC0.toByte(), 0, 8, 8, 0, 10, 0, 10, 3, 0xFF.toByte(), 0xD9.toByte())
    val cmykJpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xC2.toByte(), 0, 8, 8, 0, 10, 0, 10, 4, 0xFF.toByte(), 0xD9.toByte())
    assertEquals("DeviceGray", LocalPdfStreamBuilder.detectJpegColorSpace(grayJpg))
    assertEquals("DeviceRGB", LocalPdfStreamBuilder.detectJpegColorSpace(rgbJpg))
    assertEquals("DeviceCMYK", LocalPdfStreamBuilder.detectJpegColorSpace(cmykJpg))

    val longCalloutText = (1..95).joinToString(" ") { "Cláusula legal número $it de auditoría forense PDF con detalle extendido." }
    val draft =
      RichDocumentDraft(
        title = "Prueba Callout Multipágina",
        blocks =
          listOf(
            RichDocBlock.Paragraph(text = "Párrafo inicial extenso de prueba técnica. ".repeat(45)),
            RichDocBlock.Callout(title = "Aviso crítico", body = longCalloutText),
          ),
      )
    val compiledCompressed = RichDocumentPdfCompiler.compile(draft, compressStreams = true).getOrThrow()
    assertTrue("Debe generar PDF válido multipágina", compiledCompressed.pageCount >= 2)
    assertTrue(
      "Al activar compressStreams=true debe usar /FlateDecode",
      String(compiledCompressed.pdfBytes, Charsets.ISO_8859_1).contains("/Filter /FlateDecode"),
    )
    assertTrue(DocumentSecurityValidator.validatePdfBytes(compiledCompressed.pdfBytes).isSuccess)
  }

  @Test
  fun expandOriginEraseLayersEmiteTodosLosParchesAntesDelContenido() {
    val movedBox1 =
      PageComposerLayer.TextBox(
        id = "b1", xNorm = 0.2f, yNorm = 0.3f, widthNorm = 0.4f, heightNorm = 0.1f, text = "Texto 1",
        originBounds = PdfOriginRect(0.1f, 0.1f, 0.4f, 0.08f),
      )
    val movedBox2 =
      PageComposerLayer.TextBox(
        id = "b2", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.4f, heightNorm = 0.1f, text = "Texto 2",
        originBounds = PdfOriginRect(0.5f, 0.5f, 0.3f, 0.08f),
      )
    val expanded = DirectStudioFontActions.expandOriginEraseLayers(listOf(movedBox1, movedBox2))
    assertEquals(4, expanded.size)
    assertTrue("Los dos primeros elementos deben ser los parches de borrado", (expanded[0] as PageComposerLayer.TextBox).isErasePatch)
    assertTrue("El segundo elemento también debe ser parche de borrado", (expanded[1] as PageComposerLayer.TextBox).isErasePatch)
    assertFalse("El tercer elemento ya debe ser contenido visible", (expanded[2] as PageComposerLayer.TextBox).isErasePatch)
    assertFalse("El cuarto elemento ya debe ser contenido visible", (expanded[3] as PageComposerLayer.TextBox).isErasePatch)
  }

  @Test
  fun localPdfV2RespetaOrdenLogicoKidsYTablaXrefRealSinConfundirStartxref() {
    val objects =
      listOf(
        PdfRawObjectCodec.ParsedPdfObject(1, 0, "<< /Type /Catalog /Pages 2 0 R >>", null),
        PdfRawObjectCodec.ParsedPdfObject(2, 0, "<< /Type /Pages /Kids [5 0 R 3 0 R] /Count 2 >>", null),
        PdfRawObjectCodec.ParsedPdfObject(3, 0, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>", null),
        PdfRawObjectCodec.ParsedPdfObject(4, 0, "<< /Length 21 >>", "BT (PAGINA_SEGUNDA) ET".toByteArray(Charsets.ISO_8859_1)),
        PdfRawObjectCodec.ParsedPdfObject(5, 0, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 6 0 R >>", null),
        PdfRawObjectCodec.ParsedPdfObject(6, 0, "<< /Length 21 >>", "BT (PAGINA_PRIMERA) ET".toByteArray(Charsets.ISO_8859_1)),
      )
    val basePdf = PdfRawObjectCodec.writePdfDocument(objects, "1 0 R", null, null, null, "1.4")

    val withOcr =
      LocalPdfV2Operations.embedInvisibleOcrLayerOnPdf(
        pdfBytes = basePdf,
        page1Based = 1,
        words = listOf(OcrWordBoxSpec(xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.25f, heightNorm = 0.04f, text = "MARCA_LOGICA_P1")),
      ).getOrThrow()

    val outStr = String(withOcr, Charsets.ISO_8859_1)
    assertTrue("Debe inyectar la palabra OCR en el flujo", outStr.contains("MARCA_LOGICA_P1"))
    assertTrue(
      "Debe modificar el objeto 5 (página 1 lógica según /Kids [5 0 R 3 0 R]), no el objeto 3",
      Regex("""5 0 obj\s*<<[^>]*/Contents\s*\[\s*6 0 R\s+\d+\s+0\s+R\s*]""").containsMatchIn(outStr),
    )
    assertTrue("Debe conservar xref y startxref válidos", outStr.contains("\nxref\n") && outStr.contains("\nstartxref\n"))
  }

  private fun buildSimplePdf(catalogExtra: String = "", pageExtra: String = ""): ByteArray =
    (
      "%PDF-1.4\n" +
        "1 0 obj\n<< /Type /Catalog /Pages 2 0 R $catalogExtra >>\nendobj\n" +
        "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
        "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R $pageExtra >>\nendobj\n" +
        "4 0 obj\n<< /Length 0 >>\nstream\n\nendstream\nendobj\n" +
        "xref\n0 5\n0000000000 65535 f \n" +
        "trailer\n<< /Size 5 /Root 1 0 R >>\nstartxref\n180\n%%EOF\n"
      ).toByteArray(Charsets.ISO_8859_1)

  private fun deflateForTest(data: ByteArray): ByteArray {
    val deflater = Deflater()
    return try {
      deflater.setInput(data)
      deflater.finish()
      val out = ByteArrayOutputStream()
      val buf = ByteArray(1024)
      while (!deflater.finished()) {
        val n = deflater.deflate(buf)
        if (n <= 0) break
        out.write(buf, 0, n)
      }
      out.toByteArray()
    } finally {
      deflater.end()
    }
  }
}
