package com.nextscan.app.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Formatea marcas de tiempo de documentos en español conciso incluyendo siempre la hora exacta. */
object DocumentTimeFormatter {

  private val localeEs: Locale = Locale.forLanguageTag("es")

  fun formatActivityTimestamp(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs <= 0L) return ""
    val target = Calendar.getInstance().apply { timeInMillis = epochMs }
    val now = Calendar.getInstance().apply { timeInMillis = nowMs }
    val timeStr = SimpleDateFormat("HH:mm", localeEs).format(Date(epochMs))

    val sameYear = target.get(Calendar.YEAR) == now.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)
    return when {
      sameYear && dayDiff == 0 -> "Hoy $timeStr"
      sameYear && dayDiff == 1 -> "Ayer $timeStr"
      sameYear -> "${SimpleDateFormat("d MMM", localeEs).format(Date(epochMs))} $timeStr"
      else -> "${SimpleDateFormat("d MMM yyyy", localeEs).format(Date(epochMs))} $timeStr"
    }
  }
}
