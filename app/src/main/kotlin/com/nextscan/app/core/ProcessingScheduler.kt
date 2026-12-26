package com.nextscan.app.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Planificador de concurrencia controlada y dosificación de CPU/E/S para NextScan.
 *
 * Evita que Android sature todos los núcleos del procesador y la RAM al procesar lotes de fotos,
 * generar miniaturas o compilar PDFs multipágina:
 * - Limita la concurrencia real según el perfil de hardware (`Semaphore` + `limitedParallelism`).
 * - Respeta cancelaciones cooperativas (`ensureActive`) para abortar trabajo fuera de pantalla.
 * - Inserta pausas breves (`yield` / respiro térmico) entre elementos pesados en lotes grandes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessingScheduler(
  private val profile: DevicePerformanceProfile,
) {
  private val cpuLimit = profile.maxConcurrentCpuTasks.coerceAtLeast(1)
  private val ioLimit = profile.maxConcurrentIoTasks.coerceAtLeast(1)

  private val cpuDispatcher = Dispatchers.Default.limitedParallelism(cpuLimit)
  private val ioDispatcher = Dispatchers.IO.limitedParallelism(ioLimit)
  private val cpuSemaphore = Semaphore(cpuLimit)
  private val ioSemaphore = Semaphore(ioLimit)

  val maxCpuConcurrency: Int get() = cpuLimit
  val maxIoConcurrency: Int get() = ioLimit

  /** Ejecuta una operación intensiva de CPU (óptica, homografía o compilación PDF) sin saturar núcleos. */
  suspend fun <T> runCpuTask(block: suspend () -> T): T {
    currentCoroutineContext().ensureActive()
    return withContext(cpuDispatcher) {
      cpuSemaphore.withPermit {
        currentCoroutineContext().ensureActive()
        block()
      }
    }
  }

  /** Ejecuta una lectura/escritura o renderizado ligero de disco bajo presupuesto acotado de E/S. */
  suspend fun <T> runIoTask(block: suspend () -> T): T {
    currentCoroutineContext().ensureActive()
    return withContext(ioDispatcher) {
      ioSemaphore.withPermit {
        currentCoroutineContext().ensureActive()
        block()
      }
    }
  }

  /**
   * Procesa una secuencia de elementos de uno en uno bajo control de CPU, reportando progreso real
   * y cediendo tiempo al hilo principal y al recolector de memoria entre elementos.
   */
  suspend fun <T, R> mapSequentiallyThrottled(
    items: List<T>,
    onProgress: (completedIndex1Based: Int, total: Int) -> Unit = { _, _ -> },
    transform: suspend (index: Int, item: T) -> R,
  ): List<R> {
    if (items.isEmpty()) return emptyList()
    val total = items.size
    val results = ArrayList<R>(total)
    for (idx in items.indices) {
      currentCoroutineContext().ensureActive()
      onProgress(idx + 1, total)
      val value = runCpuTask { transform(idx, items[idx]) }
      results.add(value)
      if (idx + 1 < total) {
        breatheBetweenHeavySteps()
      }
    }
    return results
  }

  /** Cede el hilo y aplica un breve respiro en fondo si el equipo es modesto o hay presión de heap. */
  suspend fun breatheBetweenHeavySteps() {
    yield()
    val pauseMs =
      when {
        MemoryGuard.isHeapPressureHigh() -> (profile.batchBreatherMs * 2L).coerceAtLeast(16L)
        profile.batchBreatherMs > 0L -> profile.batchBreatherMs
        else -> 0L
      }
    if (pauseMs > 0L) {
      withContext(cpuDispatcher) { delay(pauseMs) }
    }
  }
}
