package com.nextscan.app.data.pdf

import java.math.BigInteger
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Primitivas criptográficas ISO 32000-2 §7.6.4 para documentos PDF protegidos con **AES-256 (`/V 5 /R 5` y `/R 6`)**:
 * - Algoritmo 2.A / 2.B (SHA-256/384/512 + rondas AES-128-CBC para R6 y SHA-256 directo para R5).
 * - Desenvoltura de clave maestra de 32 bytes desde `/UE` (usuario) y `/OE` (propietario) con AES-256-CBC IV cero.
 * - Codificación UTF-8 directa sobre `CharArray` sin instanciar `String` inmutable en el heap JVM.
 */
internal object PdfAes256Crypto {

  private const val MAX_UTF8_PASSWORD_BYTES = 127
  private val ZERO_IV_16 = ByteArray(16)

  /** Codifica `CharArray` a UTF-8 acotado a 127 bytes (ISO 32000-2 §7.6.4.3.3) limpiando búferes intermedios. */
  fun encodeUtf8Password(passwordChars: CharArray): ByteArray {
    val encoder =
      Charsets.UTF_8.newEncoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    val buf = encoder.encode(CharBuffer.wrap(passwordChars))
    val len = minOf(buf.remaining(), MAX_UTF8_PASSWORD_BYTES)
    val out = ByteArray(len)
    buf.get(out, 0, len)
    if (buf.hasArray()) Arrays.fill(buf.array(), 0.toByte())
    return out
  }

  /** Resuelve y verifica la clave maestra de archivo de 32 bytes para `/V 5` (`R5` o `R6`). */
  fun resolveFileKeyV5(
    passwordUtf8: ByteArray,
    uBytes: ByteArray,
    oBytes: ByteArray,
    ueBytes: ByteArray?,
    oeBytes: ByteArray?,
    revision: Int,
  ): ByteArray? {
    val pwd = if (passwordUtf8.size > MAX_UTF8_PASSWORD_BYTES) passwordUtf8.copyOf(MAX_UTF8_PASSWORD_BYTES) else passwordUtf8
    // 1) Verifica contraseña de usuario mediante /U (32 hash + 8 validationSalt + 8 keySalt) y /UE
    if (uBytes.size >= 48 && ueBytes != null && ueBytes.size >= 32) {
      val expectedUHash = uBytes.copyOfRange(0, 32)
      val uValidationSalt = uBytes.copyOfRange(32, 40)
      val uKeySalt = uBytes.copyOfRange(40, 48)
      val computedU = computeKeyHash(pwd, uValidationSalt, ByteArray(0), revision)
      if (constantTimeEquals(computedU, expectedUHash)) {
        val wrapKey = computeKeyHash(pwd, uKeySalt, ByteArray(0), revision)
        val fileKey = unwrapAes256ZeroIv(wrapKey, ueBytes.copyOf(32))
        wrapKey.fill(0)
        return fileKey
      }
    }
    // 2) Verifica contraseña de propietario mediante /O (32 hash + 8 validationSalt + 8 keySalt), /U[0..47] y /OE
    if (oBytes.size >= 48 && uBytes.size >= 48 && oeBytes != null && oeBytes.size >= 32) {
      val u48 = uBytes.copyOfRange(0, 48)
      val expectedOHash = oBytes.copyOfRange(0, 32)
      val oValidationSalt = oBytes.copyOfRange(32, 40)
      val oKeySalt = oBytes.copyOfRange(40, 48)
      val computedO = computeKeyHash(pwd, oValidationSalt, u48, revision)
      if (constantTimeEquals(computedO, expectedOHash)) {
        val wrapKey = computeKeyHash(pwd, oKeySalt, u48, revision)
        val fileKey = unwrapAes256ZeroIv(wrapKey, oeBytes.copyOf(32))
        wrapKey.fill(0)
        return fileKey
      }
    }
    return null
  }

  /** Hash estándar R5 (SHA-256 directo) o R6 (ISO 32000-2 Algoritmo 2.B). */
  fun computeKeyHash(passwordUtf8: ByteArray, salt8: ByteArray, uData: ByteArray, revision: Int): ByteArray =
    if (revision >= 6) computeHashR6(passwordUtf8, salt8, uData) else computeHashR5(passwordUtf8, salt8, uData)

  /** Algoritmo R5 (Adobe Extension Level 3): `SHA-256(pwd || salt || uData)`. */
  fun computeHashR5(passwordUtf8: ByteArray, salt8: ByteArray, uData: ByteArray): ByteArray {
    val md = MessageDigest.getInstance("SHA-256")
    md.update(passwordUtf8)
    md.update(salt8)
    if (uData.isNotEmpty()) md.update(uData)
    return md.digest()
  }

  /** Algoritmo 2.B (ISO 32000-2 §7.6.4.3.4): derivación iterativa SHA-256/384/512 + AES-128-CBC para R6. */
  fun computeHashR6(passwordUtf8: ByteArray, salt8: ByteArray, uData: ByteArray): ByteArray {
    var k = computeHashR5(passwordUtf8, salt8, uData)
    var round = 0
    val aesCipher = Cipher.getInstance("AES/CBC/NoPadding")
    while (round < MAX_R6_ROUNDS) {
      val blockSize = passwordUtf8.size + k.size + uData.size
      val k1 = ByteArray(blockSize * 64)
      var pos = 0
      repeat(64) {
        System.arraycopy(passwordUtf8, 0, k1, pos, passwordUtf8.size)
        pos += passwordUtf8.size
        System.arraycopy(k, 0, k1, pos, k.size)
        pos += k.size
        if (uData.isNotEmpty()) {
          System.arraycopy(uData, 0, k1, pos, uData.size)
          pos += uData.size
        }
      }
      aesCipher.init(
        Cipher.ENCRYPT_MODE,
        SecretKeySpec(k, 0, 16, "AES"),
        IvParameterSpec(k, 16, 16),
      )
      val e = aesCipher.doFinal(k1)
      k1.fill(0)
      val mod3 = BigInteger(1, e.copyOfRange(0, 16)).mod(BigInteger.valueOf(3)).toInt()
      val algo =
        when (mod3) {
          0 -> "SHA-256"
          1 -> "SHA-384"
          else -> "SHA-512"
        }
      val prevK = k
      k = MessageDigest.getInstance(algo).digest(e)
      prevK.fill(0)
      round++
      val lastByte = e[e.lastIndex].toInt() and 0xFF
      e.fill(0)
      if (round >= 64 && lastByte <= round - 32) {
        break
      }
    }
    val out = k.copyOf(32)
    k.fill(0)
    return out
  }

  /** Envuelve una clave maestra de 32 bytes con AES-256-CBC (IV cero, sin relleno) para `/UE` o `/OE`. */
  fun wrapAes256ZeroIv(wrapKey32: ByteArray, fileKey32: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/CBC/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrapKey32, 0, 32, "AES"), IvParameterSpec(ZERO_IV_16))
    return cipher.doFinal(fileKey32)
  }

  /** Desenvuelve `/UE` o `/OE` (32 bytes) con AES-256-CBC IV cero sin relleno para obtener la clave maestra. */
  fun unwrapAes256ZeroIv(wrapKey32: ByteArray, wrapped32: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/CBC/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(wrapKey32, 0, 32, "AES"), IvParameterSpec(ZERO_IV_16))
    return cipher.doFinal(wrapped32)
  }

  /** Descifra una cadena o flujo de PDF `/V 5` (`AESV3`): 16 bytes de IV + AES-256-CBC/PKCS5Padding directo. */
  fun decryptAes256Cbc(fileKey32: ByteArray, dataWithIv: ByteArray): ByteArray {
    if (dataWithIv.size <= 16) return ByteArray(0)
    val iv = dataWithIv.copyOfRange(0, 16)
    val ct = dataWithIv.copyOfRange(16, dataWithIv.size)
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(fileKey32, 0, 32, "AES"), IvParameterSpec(iv))
    return cipher.doFinal(ct)
  }

  /** Cifra una cadena o flujo de PDF `/V 5` (`AESV3`) anteponiendo un IV aleatorio de 16 bytes. */
  fun encryptAes256Cbc(fileKey32: ByteArray, plaintext: ByteArray): ByteArray {
    val iv = PdfCryptoCodec.randomBytes(16)
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(fileKey32, 0, 32, "AES"), IvParameterSpec(iv))
    return iv + cipher.doFinal(plaintext)
  }

  private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
    if (a.size != b.size) return false
    var diff = 0
    for (i in a.indices) {
      diff = diff or (a[i].toInt() xor b[i].toInt())
    }
    return diff == 0
  }

  private const val MAX_R6_ROUNDS = 512
}
