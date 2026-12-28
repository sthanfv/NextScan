package com.nextscan.app.core

import kotlinx.coroutines.CancellationException

/**
 * Ejecuta un bloque suspendible capturando excepciones de negocio/E/S sin suprimir
 * [CancellationException], preservando la cancelación cooperativa de corrutinas.
 */
suspend inline fun <T> runSuspendCatching(crossinline block: suspend () -> T): Result<T> =
  try {
    Result.success(block())
  } catch (c: CancellationException) {
    throw c
  } catch (t: Throwable) {
    Result.failure(t)
  }

/**
 * Versión no suspendible para bloques llamados dentro de corrutinas que pueden lanzar
 * [CancellationException] al verificar `ensureActive()`.
 */
inline fun <T> runCancelSafeCatching(block: () -> T): Result<T> =
  try {
    Result.success(block())
  } catch (c: CancellationException) {
    throw c
  } catch (t: Throwable) {
    Result.failure(t)
  }
