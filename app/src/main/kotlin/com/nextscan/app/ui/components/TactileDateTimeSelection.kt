package com.nextscan.app.ui.components

import androidx.compose.runtime.Immutable
import java.util.Calendar
import java.util.Locale

internal const val MIN_PICKER_YEAR = 1990
internal const val MAX_PICKER_YEAR = 2099
private val COMPACT_DATE_TIME_REGEX = Regex("""(\d{1,2})/(\d{1,2})/(\d{4})(?:\s*[·,\-]\s*(\d{1,2}):(\d{2}))?""")

internal val MONTHS_SHORT_ES = listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")
internal val MONTHS_SHORT_EN = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val MONTHS_FULL_ES =
  listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
private val MONTHS_FULL_EN =
  listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

/**
 * Estado inmutable del selector táctil de fecha y hora con aritmética gregoriana segura
 * (soporta años bisiestos, rotación circular en hora/minuto y formateo compacto o largo).
 */
@Immutable
data class TactileDateTimeSelection(
  val day: Int,
  val month: Int,
  val year: Int,
  val hour: Int,
  val minute: Int,
  val includeTime: Boolean = false,
) {

  /** Ajusta cualquier campo fuera de rango, acotando el día al máximo real del mes y año. */
  fun coerceValid(): TactileDateTimeSelection {
    val safeYear = year.coerceIn(MIN_PICKER_YEAR, MAX_PICKER_YEAR)
    val safeMonth = month.coerceIn(1, 12)
    val safeDay = day.coerceIn(1, daysInMonth(safeYear, safeMonth))
    return copy(
      day = safeDay,
      month = safeMonth,
      year = safeYear,
      hour = hour.coerceIn(0, 23),
      minute = minute.coerceIn(0, 59),
    )
  }

  /** Avanza o retrocede días con rotación circular sobre los días válidos del mes actual. */
  fun stepDay(delta: Int): TactileDateTimeSelection {
    val maxDays = daysInMonth(year, month)
    val next = ((day - 1 + delta) % maxDays + maxDays) % maxDays + 1
    return copy(day = next)
  }

  /** Avanza o retrocede meses con rotación circular y reajuste automático de fin de mes. */
  fun stepMonth(delta: Int): TactileDateTimeSelection {
    val next = ((month - 1 + delta) % 12 + 12) % 12 + 1
    return copy(month = next).coerceValid()
  }

  /** Avanza o retrocede años dentro del rango permitido reajustando 29 de febrero si aplica. */
  fun stepYear(delta: Int): TactileDateTimeSelection =
    copy(year = (year + delta).coerceIn(MIN_PICKER_YEAR, MAX_PICKER_YEAR)).coerceValid()

  /** Avanza o retrocede horas en ciclo de 24 horas (`00..23`). */
  fun stepHour(delta: Int): TactileDateTimeSelection = copy(hour = ((hour + delta) % 24 + 24) % 24)

  /** Avanza o retrocede minutos en ciclo de 60 minutos (`00..59`). */
  fun stepMinute(delta: Int): TactileDateTimeSelection = copy(minute = ((minute + delta) % 60 + 60) % 60)

  /** Formatea como `dd/MM/yyyy` o `dd/MM/yyyy · HH:mm` para sellos, firmas y cuadros en hoja. */
  fun formatCompact(): String {
    val datePart = String.format(Locale.US, "%02d/%02d/%04d", day, month, year)
    return if (includeTime) "$datePart · ${String.format(Locale.US, "%02d:%02d", hour, minute)}" else datePart
  }

  /** Formatea la fecha en estilo editorial largo (`30 de diciembre de 2026`) más hora opcional. */
  fun formatLongDocument(isEnglish: Boolean): String {
    val monthIdx = (month - 1).coerceIn(0, 11)
    val base =
      if (isEnglish) "${MONTHS_FULL_EN[monthIdx]} $day, $year"
      else "$day de ${MONTHS_FULL_ES[monthIdx]} de $year"
    return if (includeTime) "$base, ${String.format(Locale.US, "%02d:%02d", hour, minute)}" else base
  }

  companion object {
    /** Calcula los días reales de un mes gregoriano incluyendo años bisiestos. */
    fun daysInMonth(year: Int, month: Int): Int =
      when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
        else -> 31
      }

    /** Construye la selección inicial con la fecha y hora actuales del dispositivo. */
    fun now(includeTime: Boolean = false, calendar: Calendar = Calendar.getInstance()): TactileDateTimeSelection =
      TactileDateTimeSelection(
        day = calendar.get(Calendar.DAY_OF_MONTH),
        month = calendar.get(Calendar.MONTH) + 1,
        year = calendar.get(Calendar.YEAR),
        hour = calendar.get(Calendar.HOUR_OF_DAY),
        minute = calendar.get(Calendar.MINUTE),
        includeTime = includeTime,
      ).coerceValid()

    /** Intenta recuperar fecha y hora desde una etiqueta existente (`dd/MM/yyyy · HH:mm`). */
    fun parseOrNow(raw: String?, defaultIncludeTime: Boolean = false): TactileDateTimeSelection {
      val fallback = now(includeTime = defaultIncludeTime)
      val match = raw?.let { COMPACT_DATE_TIME_REGEX.find(it) } ?: return fallback
      val day = match.groupValues[1].toIntOrNull() ?: return fallback
      val month = match.groupValues[2].toIntOrNull() ?: return fallback
      val year = match.groupValues[3].toIntOrNull() ?: return fallback
      val hour = match.groupValues.getOrNull(4)?.toIntOrNull()
      val minute = match.groupValues.getOrNull(5)?.toIntOrNull()
      val hasTime = hour != null && minute != null
      return TactileDateTimeSelection(
        day = day,
        month = month,
        year = year,
        hour = hour ?: fallback.hour,
        minute = minute ?: fallback.minute,
        includeTime = hasTime || defaultIncludeTime,
      ).coerceValid()
    }
  }
}
