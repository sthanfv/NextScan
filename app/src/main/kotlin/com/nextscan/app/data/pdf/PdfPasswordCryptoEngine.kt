package com.nextscan.app.data.pdf

import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Arrays

/**
 * Motor estructural de cifrado y descifrado de documentos PDF con contraseña estándar ISO 32000-1/2:
 * - Cifra cualquier PDF con **AES-128-CBC (`/V 4 /R 4 /CFM /AESV2`)** compatible con Adobe Acrobat,
 *   Chrome, macOS Preview y visores estándar.
 * - Descifra en memoria PDFs protegidos con contraseña de usuario o propietario (`R2/R3 RC4`,
 *   `R4 AES-128` y `R5/R6 AES-256 /AESV3`), respetando `/EncryptMetadata false`, `/Identity` y `/ObjStm`,
 *   codificando `CharArray` sin crear `String` inmutable en heap y limpiando todo búfer sensible al terminar.
 */
object PdfPasswordCryptoEngine {

  private val METADATA_TYPE_REGEX = Regex("""/Type\s*/Metadata\b""")
  private val XREF_TYPE_REGEX = Regex("""/Type\s*/XRef\b""")

  /**
   * Cifra un PDF estándar con contraseña de usuario mediante **AES-128-CBC (`/V 4 /R 4 /AESV2`)**.
   * Limpia la matriz de contraseña y el búfer codificado al finalizar la operación.
   */
  fun encryptPdfAes128(pdfBytes: ByteArray, passwordChars: CharArray): Result<ByteArray> =
    runCatching {
      var pwdBytes = ByteArray(0)
      try {
        pwdBytes = encodePdfPasswordStrict(passwordChars)
        require(pwdBytes.isNotEmpty()) { "Escribe una contraseña para proteger el documento." }
        val info = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
        val flatObjects = PdfRawObjectCodec.unpackObjectStreams(info.objects)
        require(flatObjects.isNotEmpty() && info.rootRef != null) {
          "No se pudo leer la estructura del PDF para cifrarlo."
        }

        val fileId = PdfCryptoCodec.randomBytes(16)
        val permissions = -4
        val ownerPwd = PdfCryptoCodec.randomBytes(16)
        val oVal = PdfCryptoCodec.computeOwnerValue(ownerPwd, pwdBytes, revision = 4, keyLengthBytes = 16)
        val fileKey =
          PdfCryptoCodec.computeFileEncryptionKey(
            userPwd = pwdBytes,
            ownerValue = oVal,
            permissions = permissions,
            fileIdFirst = fileId,
            revision = 4,
            keyLengthBytes = 16,
            encryptMetadata = true,
          )
        val uVal = PdfCryptoCodec.computeUserValue(fileKey, fileId, revision = 4)

        val encryptObjNum = flatObjects.maxOf { it.objNum } + 1
        val transformed =
          flatObjects.map { obj ->
            val objKey = PdfCryptoCodec.computeObjectKey(fileKey, obj.objNum, obj.genNum, isAes = true)
            val encStream = obj.streamBytes?.let { PdfCryptoCodec.encryptAes128Cbc(objKey, it) }
            val updatedHeader =
              PdfRawObjectCodec.transformStringsInDictionary(obj.headerPart) { plain ->
                PdfCryptoCodec.encryptAes128Cbc(objKey, plain)
              }.let { hdr ->
                if (encStream != null) PdfRawObjectCodec.replaceStreamLength(hdr, encStream.size) else hdr
              }
            obj.copy(headerPart = updatedHeader, streamBytes = encStream)
          }
        fileKey.fill(0)
        ownerPwd.fill(0)

        val encryptDict =
          "<< /Filter /Standard /V 4 /R 4 /Length 128 " +
            "/CF << /StdCF << /Type /CryptFilter /CFM /AESV2 /AuthEvent /DocOpen /Length 16 >> >> " +
            "/StmF /StdCF /StrF /StdCF " +
            "/O <${PdfCryptoCodec.toHexString(oVal)}> " +
            "/U <${PdfCryptoCodec.toHexString(uVal)}> " +
            "/P $permissions >>"

        val finalObjects =
          transformed + PdfRawObjectCodec.ParsedPdfObject(encryptObjNum, 0, encryptDict, streamBytes = null)
        PdfRawObjectCodec.writePdfDocument(
          objects = finalObjects,
          rootRef = info.rootRef,
          infoRef = info.infoRef,
          encryptRef = "$encryptObjNum 0 R",
          fileIdHex = PdfCryptoCodec.toHexString(fileId),
          pdfVersion = "1.6",
        )
      } finally {
        pwdBytes.fill(0)
        passwordChars.fill('\u0000')
      }
    }

  /**
   * Desbloquea en memoria un PDF protegido con contraseña (`R2/R3 RC4`, `R4 AES-128` o `R5/R6 AES-256`)
   * devolviendo un PDF estándar descifrado listo para visualizar o editar sin escribir claves en disco ni en `String`.
   */
  fun decryptPdfWithPassword(pdfBytes: ByteArray, passwordChars: CharArray): Result<ByteArray> =
    runCatching {
      var pwdBytes = ByteArray(0)
      var fileKey = ByteArray(0)
      try {
        val info = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
        require(info.objects.isNotEmpty() && info.rootRef != null) {
          "El archivo PDF está dañado o usa un formato no compatible."
        }
        val encryptObjNum = info.encryptRef?.substringBefore(" ")?.toIntOrNull()
        val encryptDict =
          if (encryptObjNum != null) {
            info.objects.firstOrNull { it.objNum == encryptObjNum }?.headerPart
          } else {
            PdfRawObjectCodec.extractInlineEncryptDict(pdfBytes)
          } ?: throw IllegalArgumentException("Este documento no tiene un diccionario de cifrado estándar.")

        val revision = PdfRawObjectCodec.extractIntField(encryptDict, "R") ?: 2
        val version = PdfRawObjectCodec.extractIntField(encryptDict, "V") ?: 1
        val encryptMetadata = !Regex("""/EncryptMetadata\s+false\b""").containsMatchIn(encryptDict)
        val stmFilter = PdfRawObjectCodec.extractNameField(encryptDict, "StmF")
        val strFilter = PdfRawObjectCodec.extractNameField(encryptDict, "StrF")
        val decryptStreams = stmFilter != "Identity"
        val decryptStrings = strFilter != "Identity"
        val isAes256 = version == 5 || revision >= 5

        val oBytes = PdfRawObjectCodec.extractBinaryField(encryptDict, "O")
          ?: throw IllegalArgumentException("Diccionario /Encrypt incompleto (falta /O).")
        val uBytes = PdfRawObjectCodec.extractBinaryField(encryptDict, "U")
          ?: throw IllegalArgumentException("Diccionario /Encrypt incompleto (falta /U).")

        val isAes128: Boolean
        if (isAes256) {
          require(version == 5 && revision in 5..6) {
            "Este PDF usa un esquema de cifrado no soportado (V$version / R$revision)."
          }
          pwdBytes = PdfAes256Crypto.encodeUtf8Password(passwordChars)
          val ueBytes = PdfRawObjectCodec.extractBinaryField(encryptDict, "UE")
          val oeBytes = PdfRawObjectCodec.extractBinaryField(encryptDict, "OE")
          fileKey =
            PdfAes256Crypto.resolveFileKeyV5(pwdBytes, uBytes, oBytes, ueBytes, oeBytes, revision)
              ?: throw SecurityException("Contraseña incorrecta. Verifica e inténtalo de nuevo.")
          isAes128 = false
        } else {
          require(revision in 2..4 && version in 1..4) {
            "Este PDF usa un esquema de cifrado no soportado (V$version / R$revision)."
          }
          pwdBytes = encodePdfPasswordStrict(passwordChars)
          val keyLenBits = PdfRawObjectCodec.extractIntField(encryptDict, "Length") ?: if (revision == 2) 40 else 128
          val keyLenBytes = (keyLenBits / 8).coerceIn(5, 16)
          val permissions = PdfRawObjectCodec.extractIntField(encryptDict, "P") ?: -4
          isAes128 = revision >= 4 && encryptDict.contains("/AESV2")
          fileKey =
            resolveAndVerifyFileKey(
              pwdBytes = pwdBytes,
              oBytes = oBytes,
              uBytes = uBytes,
              permissions = permissions,
              fileId = info.fileId,
              revision = revision,
              keyLenBytes = keyLenBytes,
              encryptMetadata = encryptMetadata,
            ) ?: throw SecurityException("Contraseña incorrecta. Verifica e inténtalo de nuevo.")
        }

        val decryptedObjects =
          info.objects
            .filter { it.objNum != encryptObjNum && !XREF_TYPE_REGEX.containsMatchIn(it.headerPart) }
            .map { obj ->
              val skipMeta = !encryptMetadata && METADATA_TYPE_REGEX.containsMatchIn(obj.headerPart)
              if (skipMeta) {
                obj
              } else {
                decryptSingleObject(obj, fileKey, isAes256, isAes128, decryptStreams, decryptStrings)
              }
            }
        val unpacked = PdfRawObjectCodec.unpackObjectStreams(decryptedObjects)

        PdfRawObjectCodec.writePdfDocument(
          objects = unpacked,
          rootRef = info.rootRef,
          infoRef = info.infoRef,
          encryptRef = null,
          fileIdHex = null,
          pdfVersion = if (isAes256) "1.7" else "1.4",
        )
      } finally {
        pwdBytes.fill(0)
        fileKey.fill(0)
        passwordChars.fill('\u0000')
      }
    }

  private fun decryptSingleObject(
    obj: PdfRawObjectCodec.ParsedPdfObject,
    fileKey: ByteArray,
    isAes256: Boolean,
    isAes128: Boolean,
    decryptStreams: Boolean,
    decryptStrings: Boolean,
  ): PdfRawObjectCodec.ParsedPdfObject {
    val objKey = if (isAes256) fileKey else PdfCryptoCodec.computeObjectKey(fileKey, obj.objNum, obj.genNum, isAes = isAes128)
    val decStream =
      obj.streamBytes?.let { raw ->
        if (!decryptStreams) raw
        else if (isAes256) PdfAes256Crypto.decryptAes256Cbc(objKey, raw)
        else if (isAes128) PdfCryptoCodec.decryptAes128Cbc(objKey, raw)
        else PdfCryptoCodec.rc4(objKey, raw)
      }
    val decHeader =
      if (decryptStrings) {
        PdfRawObjectCodec.transformStringsInDictionary(obj.headerPart) { raw ->
          if (isAes256) PdfAes256Crypto.decryptAes256Cbc(objKey, raw)
          else if (isAes128) PdfCryptoCodec.decryptAes128Cbc(objKey, raw)
          else PdfCryptoCodec.rc4(objKey, raw)
        }
      } else {
        obj.headerPart
      }.let { hdr ->
        if (decStream != null) PdfRawObjectCodec.replaceStreamLength(hdr, decStream.size) else hdr
      }
    return obj.copy(headerPart = decHeader, streamBytes = decStream)
  }

  /**
   * Codifica `CharArray` directamente a ISO-8859-1 sin instanciar `java.lang.String` en el heap JVM
   * y rechaza caracteres fuera de Latin-1 para evitar colisiones silenciosas hacia `'?'` (`0x3F`).
   */
  private fun encodePdfPasswordStrict(passwordChars: CharArray): ByteArray {
    val encoder =
      Charsets.ISO_8859_1.newEncoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val charBuf = CharBuffer.wrap(passwordChars)
    val byteBuf =
      try {
        encoder.encode(charBuf)
      } catch (_: CharacterCodingException) {
        throw IllegalArgumentException(
          "La contraseña contiene símbolos no compatibles con PDF AES-128 (usa letras latinas, números o signos estándar).",
        )
      }
    val out = ByteArray(byteBuf.remaining())
    byteBuf.get(out)
    if (byteBuf.hasArray()) Arrays.fill(byteBuf.array(), 0.toByte())
    return out
  }

  private fun resolveAndVerifyFileKey(
    pwdBytes: ByteArray,
    oBytes: ByteArray,
    uBytes: ByteArray,
    permissions: Int,
    fileId: ByteArray,
    revision: Int,
    keyLenBytes: Int,
    encryptMetadata: Boolean,
  ): ByteArray? {
    val userKey =
      PdfCryptoCodec.computeFileEncryptionKey(
        userPwd = pwdBytes,
        ownerValue = oBytes,
        permissions = permissions,
        fileIdFirst = fileId,
        revision = revision,
        keyLengthBytes = keyLenBytes,
        encryptMetadata = encryptMetadata,
      )
    if (PdfCryptoCodec.verifyUserKey(userKey, fileId, uBytes, revision)) return userKey
    userKey.fill(0)

    val recoveredUserPwd = PdfCryptoCodec.recoverUserPasswordFromOwner(pwdBytes, oBytes, revision, keyLenBytes)
    return try {
      val ownerDerivedKey =
        PdfCryptoCodec.computeFileEncryptionKey(
          userPwd = recoveredUserPwd,
          ownerValue = oBytes,
          permissions = permissions,
          fileIdFirst = fileId,
          revision = revision,
          keyLengthBytes = keyLenBytes,
          encryptMetadata = encryptMetadata,
        )
      if (PdfCryptoCodec.verifyUserKey(ownerDerivedKey, fileId, uBytes, revision)) {
        ownerDerivedKey
      } else {
        ownerDerivedKey.fill(0)
        null
      }
    } finally {
      recoveredUserPwd.fill(0)
    }
  }
}
