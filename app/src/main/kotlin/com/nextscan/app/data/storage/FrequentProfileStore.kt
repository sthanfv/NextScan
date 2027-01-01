package com.nextscan.app.data.storage

import android.content.Context
import com.nextscan.app.domain.model.FrequentUserProfile
import java.io.File
import org.json.JSONObject

/**
 * Almacén local atómico de **«Mis datos frecuentes»** para autorrelleno de formularios `AcroForm`.
 * Sanitiza caracteres de control/BiDi y aplica límites estrictos de longitud. Nunca sale del teléfono.
 */
class FrequentProfileStore(context: Context) {

  private val storeFile = File(context.filesDir, "frequent_profile.json")
  private val bidiOrControl = Regex("""[\u0000-\u001F\u007F\u202A-\u202E\u2066-\u2069]""")

  /** Lee el perfil frecuente guardado; devuelve valores vacíos si no existe o el JSON está corrupto. */
  fun load(): FrequentUserProfile =
    runCatching {
      if (!storeFile.isFile) return@runCatching FrequentUserProfile()
      val obj = JSONObject(storeFile.readText(Charsets.UTF_8))
      FrequentUserProfile(
        fullName = clean(obj.optString("fullName"), 120),
        idDocument = clean(obj.optString("idDocument"), 48),
        email = clean(obj.optString("email"), 120),
        phone = clean(obj.optString("phone"), 36),
        address = clean(obj.optString("address"), 180),
        company = clean(obj.optString("company"), 100),
        requireBiometricForAutofill = obj.optBoolean("requireBiometricForAutofill", true),
      )
    }.getOrDefault(FrequentUserProfile())

  /** Guarda el perfil frecuente de forma atómica (`.tmp` → `rename`). */
  fun save(profile: FrequentUserProfile): Result<FrequentUserProfile> =
    runCatching {
      val sanitized =
        FrequentUserProfile(
          fullName = clean(profile.fullName, 120),
          idDocument = clean(profile.idDocument, 48),
          email = clean(profile.email, 120),
          phone = clean(profile.phone, 36),
          address = clean(profile.address, 180),
          company = clean(profile.company, 100),
          requireBiometricForAutofill = profile.requireBiometricForAutofill,
        )
      val obj =
        JSONObject()
          .put("fullName", sanitized.fullName)
          .put("idDocument", sanitized.idDocument)
          .put("email", sanitized.email)
          .put("phone", sanitized.phone)
          .put("address", sanitized.address)
          .put("company", sanitized.company)
          .put("requireBiometricForAutofill", sanitized.requireBiometricForAutofill)
      storeFile.parentFile?.mkdirs()
      val tmp = File(storeFile.parentFile, "${storeFile.name}.tmp")
      tmp.writeText(obj.toString(), Charsets.UTF_8)
      check(tmp.renameTo(storeFile) || (storeFile.delete() && tmp.renameTo(storeFile))) {
        "No se pudo guardar el perfil frecuente."
      }
      sanitized
    }

  /** Elimina definitivamente los datos frecuentes almacenados. */
  fun clear() {
    runCatching { storeFile.delete() }
  }

  private fun clean(raw: String, maxLen: Int): String =
    bidiOrControl.replace(raw, "").trim().take(maxLen)
}
