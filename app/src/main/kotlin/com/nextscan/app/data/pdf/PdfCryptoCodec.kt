package com.nextscan.app.data.pdf

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Primitivas criptográficas estándar ISO 32000-1 §7.6.3 para el manejador de seguridad PDF:
 * derivación de claves R2/R3/R4 (MD5 + relleno estándar de 32 bytes), RC4 (V1/V2) y AES-128-CBC (`/AESV2`).
 */
internal object PdfCryptoCodec {

  private val PADDING =
    byteArrayOf(
      0x28, 0xBF.toByte(), 0x4E, 0x5E, 0x4E, 0x75, 0x8A.toByte(), 0x41,
      0x64, 0x00, 0x4E, 0x56, 0xFF.toByte(), 0xFA.toByte(), 0x01, 0x08,
      0x2E, 0x2E, 0x00, 0xB6.toByte(), 0xD0.toByte(), 0x68, 0x3E, 0x80.toByte(),
      0x2F, 0x0C, 0xA9.toByte(), 0xFE.toByte(), 0x64, 0x53, 0x69, 0x7A,
    )

  private val AES_SALT = byteArrayOf(0x73, 0x41, 0x6C, 0x54) // "sAlT"
  private val secureRandom = SecureRandom()

  fun randomBytes(count: Int): ByteArray = ByteArray(count).also { secureRandom.nextBytes(it) }

  fun padPassword(passwordBytes: ByteArray): ByteArray {
    val out = ByteArray(32)
    val copyLen = minOf(passwordBytes.size, 32)
    System.arraycopy(passwordBytes, 0, out, 0, copyLen)
    if (copyLen < 32) {
      System.arraycopy(PADDING, 0, out, copyLen, 32 - copyLen)
    }
    return out
  }

  /** Algoritmo 3 (ISO 32000-1): calcula el valor `/O` de 32 bytes para la clave de propietario. */
  fun computeOwnerValue(ownerPwd: ByteArray, userPwd: ByteArray, revision: Int, keyLengthBytes: Int): ByteArray {
    val md = MessageDigest.getInstance("MD5")
    var digest = md.digest(padPassword(if (ownerPwd.isEmpty()) userPwd else ownerPwd))
    if (revision >= 3) {
      repeat(50) {
        md.reset()
        digest = md.digest(digest)
      }
    }
    val rc4Key = digest.copyOf(keyLengthBytes)
    var encrypted = rc4(rc4Key, padPassword(userPwd))
    if (revision >= 3) {
      for (i in 1..19) {
        val iterKey = ByteArray(keyLengthBytes) { idx -> (rc4Key[idx].toInt() xor i).toByte() }
        encrypted = rc4(iterKey, encrypted)
      }
    }
    return encrypted
  }

  /** Algoritmo 2 (ISO 32000-1): deriva la clave maestra de cifrado del archivo (`5` o `16` bytes). */
  fun computeFileEncryptionKey(
    userPwd: ByteArray,
    ownerValue: ByteArray,
    permissions: Int,
    fileIdFirst: ByteArray,
    revision: Int,
    keyLengthBytes: Int,
    encryptMetadata: Boolean = true,
  ): ByteArray {
    val md = MessageDigest.getInstance("MD5")
    md.update(padPassword(userPwd))
    md.update(ownerValue)
    md.update(intToLe4(permissions))
    md.update(fileIdFirst)
    if (revision >= 4 && !encryptMetadata) {
      md.update(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
    }
    var digest = md.digest()
    if (revision >= 3) {
      repeat(50) {
        md.reset()
        md.update(digest, 0, keyLengthBytes)
        digest = md.digest()
      }
    }
    return digest.copyOf(keyLengthBytes)
  }

  /** Algoritmos 4 y 5 (ISO 32000-1): calcula el valor `/U` de 32 bytes para verificar la clave de usuario. */
  fun computeUserValue(fileKey: ByteArray, fileIdFirst: ByteArray, revision: Int): ByteArray {
    if (revision == 2) {
      return rc4(fileKey, PADDING)
    }
    val md = MessageDigest.getInstance("MD5")
    md.update(PADDING)
    md.update(fileIdFirst)
    var block = rc4(fileKey, md.digest())
    for (i in 1..19) {
      val iterKey = ByteArray(fileKey.size) { idx -> (fileKey[idx].toInt() xor i).toByte() }
      block = rc4(iterKey, block)
    }
    val out = ByteArray(32)
    System.arraycopy(block, 0, out, 0, 16)
    // 16 bytes de relleno arbitrario según ISO 32000-1 Algoritmo 5
    System.arraycopy(PADDING, 0, out, 16, 16)
    return out
  }

  /** Algoritmo 6: verifica si la clave derivada coincide con el `/U` declarado en el diccionario `/Encrypt`. */
  fun verifyUserKey(fileKey: ByteArray, fileIdFirst: ByteArray, expectedU: ByteArray, revision: Int): Boolean {
    if (expectedU.size < 16) return false
    val computed = computeUserValue(fileKey, fileIdFirst, revision)
    val compareLen = if (revision == 2) minOf(32, expectedU.size) else 16
    var diff = 0
    for (i in 0 until compareLen) {
      diff = diff or (computed[i].toInt() xor expectedU[i].toInt())
    }
    return diff == 0
  }

  /** Algoritmo 7: intenta recuperar la contraseña de usuario a partir de la contraseña de propietario. */
  fun recoverUserPasswordFromOwner(
    ownerPwd: ByteArray,
    ownerValue: ByteArray,
    revision: Int,
    keyLengthBytes: Int,
  ): ByteArray {
    val md = MessageDigest.getInstance("MD5")
    var digest = md.digest(padPassword(ownerPwd))
    if (revision >= 3) {
      repeat(50) {
        md.reset()
        digest = md.digest(digest)
      }
    }
    val rc4Key = digest.copyOf(keyLengthBytes)
    if (revision == 2) return rc4(rc4Key, ownerValue)
    var data = ownerValue
    for (i in 19 downTo 0) {
      val iterKey = ByteArray(keyLengthBytes) { idx -> (rc4Key[idx].toInt() xor i).toByte() }
      data = rc4(iterKey, data)
    }
    return data
  }

  /** Algoritmo 1: deriva la clave por objeto (`objNum`, `genNum`), agregando `sAlT` para AES-128. */
  fun computeObjectKey(fileKey: ByteArray, objNum: Int, genNum: Int, isAes: Boolean): ByteArray {
    val md = MessageDigest.getInstance("MD5")
    md.update(fileKey)
    md.update(
      byteArrayOf(
        (objNum and 0xFF).toByte(),
        ((objNum shr 8) and 0xFF).toByte(),
        ((objNum shr 16) and 0xFF).toByte(),
        (genNum and 0xFF).toByte(),
        ((genNum shr 8) and 0xFF).toByte(),
      ),
    )
    if (isAes) md.update(AES_SALT)
    val digest = md.digest()
    val outLen = minOf(fileKey.size + 5, 16)
    return digest.copyOf(outLen)
  }

  fun encryptAes128Cbc(objKey: ByteArray, plaintext: ByteArray): ByteArray {
    val iv = randomBytes(16)
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(objKey, "AES"), IvParameterSpec(iv))
    val ct = cipher.doFinal(plaintext)
    return iv + ct
  }

  fun decryptAes128Cbc(objKey: ByteArray, dataWithIv: ByteArray): ByteArray {
    if (dataWithIv.size <= 16) return ByteArray(0)
    val iv = dataWithIv.copyOfRange(0, 16)
    val ct = dataWithIv.copyOfRange(16, dataWithIv.size)
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(objKey, "AES"), IvParameterSpec(iv))
    return cipher.doFinal(ct)
  }

  fun rc4(key: ByteArray, input: ByteArray): ByteArray {
    if (key.isEmpty()) return input.copyOf()
    val s = IntArray(256) { it }
    var j = 0
    for (i in 0 until 256) {
      j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
      val tmp = s[i]
      s[i] = s[j]
      s[j] = tmp
    }
    val out = ByteArray(input.size)
    var a = 0
    var b = 0
    for (k in input.indices) {
      a = (a + 1) and 0xFF
      b = (b + s[a]) and 0xFF
      val tmp = s[a]
      s[a] = s[b]
      s[b] = tmp
      val ks = s[(s[a] + s[b]) and 0xFF]
      out[k] = (input[k].toInt() xor ks).toByte()
    }
    return out
  }

  fun toHexString(bytes: ByteArray): String =
    buildString(bytes.size * 2) {
      for (b in bytes) {
        val v = b.toInt() and 0xFF
        append("0123456789ABCDEF"[v ushr 4])
        append("0123456789ABCDEF"[v and 0x0F])
      }
    }

  fun fromHexString(hex: String): ByteArray {
    val clean = hex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    val padded = if (clean.length % 2 == 1) "${clean}0" else clean
    return ByteArray(padded.length / 2) { i ->
      padded.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
  }

  private fun intToLe4(v: Int): ByteArray =
    byteArrayOf(
      (v and 0xFF).toByte(),
      ((v ushr 8) and 0xFF).toByte(),
      ((v ushr 16) and 0xFF).toByte(),
      ((v ushr 24) and 0xFF).toByte(),
    )
}
