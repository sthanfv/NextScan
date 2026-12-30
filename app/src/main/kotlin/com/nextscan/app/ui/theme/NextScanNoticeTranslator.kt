package com.nextscan.app.ui.theme

/**
 * Traductor centralizado ES → EN de avisos, mensajes de progreso y errores emitidos desde el
 * `ViewModel`, repositorios, validadores de seguridad y coordinadores cuando la interfaz cambia a inglés.
 */
object NextScanNoticeTranslator {

  private val QUEUE_SUFFIX_REGEX = Regex("""\s*\(\+(\d+)\s+en\s+cola\)$""")

  private val EXACT_MAP: Map<String, String> =
    mapOf(
      "Procesando…" to "Processing…",
      "Evaluando dispositivo…" to "Checking device…",
      "Ocurrió un problema inesperado. Intenta de nuevo." to "An unexpected problem occurred. Please try again.",
      "Cambio deshecho en el editor." to "Editor change undone.",
      "Cambio rehecho en el editor." to "Editor change redone.",
      "Deshaciendo última edición…" to "Undoing last edit…",
      "Rehaciendo edición…" to "Redoing edit…",
      "Edición anterior restaurada." to "Previous edit restored.",
      "Edición rehecha." to "Edit redone.",
      "No se pudo restaurar el historial." to "Could not restore edit history.",
      "Verificando fotos seleccionadas…" to "Checking selected photos…",
      "No se pudieron importar las fotos seleccionadas." to "Could not import selected photos.",
      "No se pudo reprocesar la página." to "Could not reprocess page.",
      "Armando hoja A4 de cédula…" to "Building A4 ID card sheet…",
      "No se pudo crear el archivo PDF." to "Could not create the PDF file.",
      "Modo Cédula requiere exactamente 2 páginas (frente y reverso)." to "ID Card mode requires exactly 2 pages (front and back).",
      "Selecciona al menos una imagen capturada para compilar el PDF." to "Select at least one captured image to build the PDF.",
      "Compilando PDF multipágina…" to "Building multi-page PDF…",
      "No se pudo compilar el PDF multipágina." to "Could not build multi-page PDF.",
      "Verificando documento…" to "Checking document…",
      "Verificando seguridad del PDF…" to "Checking PDF security…",
      "No se pudo abrir el documento elegido." to "Could not open the selected document.",
      "El documento debe conservar al menos una página." to "The document must keep at least one page.",
      "Aplicando cambios estructurales al PDF…" to "Applying page changes to PDF…",
      "No se pudieron guardar los cambios." to "Could not save changes.",
      "Descartando borrador…" to "Discarding draft…",
      "No se pudo descartar el borrador." to "Could not discard draft.",
      "Borrador descartado." to "Draft discarded.",
      "No se pudo crear el nuevo PDF." to "Could not create the new PDF.",
      "Moviendo documento…" to "Moving document…",
      "Moviendo documentos…" to "Moving documents…",
      "No se pudo mover el documento de carpeta." to "Could not move document to folder.",
      "No se pudieron mover los documentos seleccionados." to "Could not move selected documents.",
      "Selecciona al menos un documento para mover." to "Select at least one document to move.",
      "Selecciona al menos un documento para eliminar." to "Select at least one document to delete.",
      "Selecciona al menos un documento para compartir." to "Select at least one document to share.",
      "Selecciona al menos un documento para guardar." to "Select at least one document to save.",
      "Selecciona al menos 2 PDFs para unirlos." to "Select at least 2 PDFs to merge.",
      "No se pudieron unir los PDFs." to "Could not merge the PDFs.",
      "Moviendo a la papelera…" to "Moving to Trash…",
      "No se pudo mover el documento a la papelera." to "Could not move document to Trash.",
      "No se pudieron mover los documentos a la papelera." to "Could not move selected documents to Trash.",
      "Guardando copia en carpeta…" to "Saving copy to folder…",
      "No se pudo guardar el documento." to "Could not save the document.",
      "Documento guardado correctamente." to "Document saved successfully.",
      "No se pudo extraer texto." to "Could not extract text.",
      "No hay páginas escaneadas en el lote actual." to "There are no scanned pages in the current batch.",
      "No se pudieron añadir páginas." to "Could not append pages.",
      "Actualizando fijado…" to "Updating pinned status…",
      "No se pudo actualizar el estado fijado." to "Could not update pinned status.",
      "Creando respaldo local ZIP…" to "Creating local ZIP backup…",
      "No se pudo exportar el respaldo ZIP." to "Could not export ZIP backup.",
      "Verificando respaldo ZIP…" to "Checking ZIP backup…",
      "No se pudo restaurar el respaldo ZIP." to "Could not restore ZIP backup.",
      "Respaldo ZIP procesado." to "ZIP backup processed.",
      "Indexando texto OCR…" to "Indexing OCR text…",
      "No se pudo indexar el documento." to "Could not index document.",
      "Indexando documentos pendientes…" to "Indexing pending documents…",
      "No se pudo completar la indexación OCR." to "Could not complete OCR indexing.",
      "Todos los documentos ya están indexados para búsqueda." to "All documents are already indexed for search.",
      "Restaurando documento…" to "Restoring document…",
      "No se pudo restaurar el documento." to "Could not restore document.",
      "Eliminando definitivamente…" to "Deleting permanently…",
      "No se pudo eliminar definitivamente." to "Could not delete permanently.",
      "Eliminado definitivamente." to "Deleted permanently.",
      "Vaciando papelera…" to "Emptying Trash…",
      "No se pudo vaciar la papelera." to "Could not empty Trash.",
      "Guardando documento PDF…" to "Saving PDF document…",
      "No se pudo guardar el documento redactado." to "Could not save the drafted document.",
      "Enfoca y captura para reemplazar la página." to "Focus and capture to replace the page.",
      "Lote descartado." to "Batch discarded.",
      "Rotando página 90°…" to "Rotating page 90°…",
      "No se pudo rotar la página." to "Could not rotate page.",
      "Página rotada 90°." to "Page rotated 90°.",
      "No se pudo aplicar el filtro al lote." to "Could not apply filter to batch.",
      "Recorte y filtro actualizados." to "Crop and filter updated.",
      "Generando PDF buscable (OCR)…" to "Creating searchable PDF (OCR)…",
      "No se pudo incrustar la capa OCR." to "Could not embed OCR layer.",
      "Descifrando PDF en memoria…" to "Unlocking PDF in memory…",
      "Contraseña incorrecta o cifrado no compatible." to "Incorrect password or unsupported encryption.",
      "Contraseña incorrecta." to "Incorrect password.",
      "Abriendo copia segura sin scripts…" to "Opening safe copy without scripts…",
      "No se pudo sanear el documento PDF." to "Could not sanitize the PDF document.",
      "Cifrando PDF con AES-128…" to "Encrypting PDF with AES-128…",
      "No se pudo exportar el PDF protegido." to "Could not export protected PDF.",
      "PDF protegido con contraseña guardado." to "Password-protected PDF saved.",
      "Guardando PDF buscable…" to "Saving searchable PDF…",
      "Guardando PDF en almacenamiento local…" to "Saving PDF to local storage…",
      "Compilando PDF multipágina…" to "Building multi-page PDF…",
      "El documento aún presenta cifrado no compatible." to "This document still uses unsupported encryption.",
      "El borrador original ya no existe." to "The original draft no longer exists.",
      "No hay documentos PDF para respaldar todavía." to "There are no PDF documents to back up yet.",
      "No hay aplicaciones disponibles en tu teléfono para compartir este PDF." to "No apps available on your device to share this PDF.",
      "No se pudo preparar el documento para compartir." to "Could not prepare document for sharing.",
      "No se pudieron compartir los documentos." to "Could not share selected documents.",
      "Bloqueo biométrico activado." to "Biometric lock enabled.",
      "Bloqueo biométrico desactivado." to "Biometric lock disabled.",
      "Configura huella, rostro o PIN en Ajustes de Android para activar el bloqueo." to
        "Set up fingerprint, face unlock, or PIN in Android Settings to enable app lock.",
      "El archivo compartido no pudo validarse." to "The shared file could not be validated.",
      "No se pudieron guardar las imágenes." to "Could not save images.",
      "No se pudieron guardar las copias en Descargas." to "Could not save copies to Downloads.",
      "No se pudo iniciar la impresión." to "Could not start printing.",
      "No se pudo guardar el PDF." to "Could not save the PDF.",
      "No se pudo crear el respaldo ZIP." to "Could not create ZIP backup.",
      "No se pudo descargar la fuente." to "Could not download the font.",
      "Diccionario OCR eliminado." to "OCR dictionary removed.",
      "Debe permanecer al menos un idioma OCR activo." to "At least one OCR language must remain active.",
      "No se pudo importar el diccionario OCR." to "Could not import OCR dictionary.",
      "No se pudo descargar el diccionario OCR." to "Could not download OCR dictionary.",
      "La huella SHA-256 del diccionario OCR no coincide. Se descartó por seguridad." to
        "The OCR dictionary SHA-256 checksum does not match. Discarded for safety.",
      "No se pudo eliminar el diccionario." to "Could not remove dictionary.",
      "No se pudo convertir el documento." to "Could not convert document.",
      "No se pudo abrir el archivo de fuente seleccionado." to "Could not open the selected font file.",
      "No se pudo leer el archivo de fuente." to "Could not read the font file.",
      "Fuente no válida." to "Invalid font file.",
      "La fuente supera el límite de 2 MB." to "The font exceeds the 2 MB limit.",
      "Sin selector de archivos activo. Abre el PDF desde tu gestor y elige «NextScan»." to
        "No file picker available. Open the PDF from your file manager and choose \"NextScan\".",
      "No se pudo abrir la galería en tu teléfono." to "Could not open the gallery on your device.",
      "Sin selector de archivos activo en tu teléfono." to "No file picker available on your device.",
      "No se pudo abrir el selector para restaurar el respaldo ZIP." to "Could not open picker to restore ZIP backup.",
      "Sin selector de archivos disponible." to "No file picker available.",
      "Sin selector de archivos para guardar la conversión." to "No file picker available to save conversion.",
      "El reconocimiento de texto sin conexión aún no tiene el diccionario de español incluido en esta versión." to
        "Offline text recognition does not yet have the required language pack installed.",
      "Este documento está protegido con contraseña. Quítale la contraseña primero para abrirlo o editarlo." to
        "This document is password-protected. Unlock or remove the password first to open or edit it.",
      "Este PDF supera 40 MB y la memoria disponible es ajustada. Puedes leerlo en el visor HD o dividirlo en partes más pequeñas." to
        "This PDF exceeds 40 MB and available memory is low. Open it in the HD viewer or split it into smaller parts.",
      "El archivo está vacío. Verifica que se haya descargado completo." to "The file is empty. Check that the download finished.",
      "El archivo elegido no es un documento PDF válido." to "The selected file is not a valid PDF document.",
      "El archivo PDF está incompleto o dañado. Vuelve a descargarlo e inténtalo de nuevo." to
        "The PDF file is incomplete or damaged. Download it again and retry.",
      "El archivo PDF está incompleto o dañado." to "The PDF file is incomplete or damaged.",
      "El documento no existe o está vacío." to "The document does not exist or is empty.",
      "No se pudo leer el documento." to "Could not read the document.",
      "Por tu seguridad, este archivo fue bloqueado porque contiene código activo no permitido." to
        "For your safety, this file was blocked because it contains disallowed active code.",
      "Por tu seguridad, este archivo fue bloqueado porque intenta abrir programas externos en tu equipo." to
        "For your safety, this file was blocked because it tries to launch external programs.",
      "Por tu seguridad, este archivo fue bloqueado porque contiene acciones externas o formularios no seguros." to
        "For your safety, this file was blocked because it contains unsafe external actions or forms.",
      "Por tu seguridad, este archivo fue bloqueado porque intenta abrir enlaces externos automáticamente." to
        "For your safety, this file was blocked because it tries to open external links automatically.",
      "Por tu seguridad, este PDF contiene bloques comprimidos que no pudieron verificarse." to
        "For your safety, this PDF contains compressed blocks that could not be verified.",
      "Por tu seguridad, no se permite reimportar un enlace interno de la propia aplicación." to
        "For your safety, re-importing an internal app link is not allowed.",
      "El origen del archivo elegido no es seguro o no es compatible." to "The selected file source is unsafe or unsupported.",
      "La imagen seleccionada está vacía." to "The selected image is empty.",
      "El archivo elegido no es una imagen válida. Solo se admiten fotos JPG, PNG, WEBP o HEIC." to
        "The selected file is not a valid image. Only JPG, PNG, WEBP, or HEIC photos are supported.",
      "La imagen está dañada o no se puede leer." to "The image is damaged or unreadable.",
      "La imagen tiene dimensiones excesivas para procesarla de forma segura." to "The image dimensions are too large to process safely.",
      "No se detectó texto legible en esta página." to "No readable text was detected on this page.",
      "No se seleccionó ningún archivo." to "No file was selected.",
      "Selecciona al menos una página para extraer." to "Select at least one page to extract.",
    )

  private val REGEX_RULES: List<Pair<Regex, (MatchResult) -> String>> =
    listOf(
      Regex("""^Fijado arriba: «(.+)»\.$""") to { m -> "Pinned to top: \"${m.groupValues[1]}\"." },
      Regex("""^Quitado de fijados: «(.+)»\.$""") to { m -> "Unpinned: \"${m.groupValues[1]}\"." },
      Regex("""^1 documento movido a: (.+)\.$""") to { m -> "1 document moved to: ${translateFolderLabel(m.groupValues[1])}." },
      Regex("""^(\d+) documentos movidos a: (.+)\.$""") to { m ->
        "${m.groupValues[1]} documents moved to: ${translateFolderLabel(m.groupValues[2])}."
      },
      Regex("""^Movido a: (.+)\.$""") to { m -> "Moved to: ${translateFolderLabel(m.groupValues[1])}." },
      Regex("""^1 documento movido a la papelera\.$""") to { "1 document moved to Trash." },
      Regex("""^(\d+) documentos movidos a la papelera\.$""") to { m -> "${m.groupValues[1]} documents moved to Trash." },
      Regex("""^Movido a la papelera \(30 días\): (.+)\.$""") to { m -> "Moved to Trash (30 days): ${m.groupValues[1]}." },
      Regex("""^Cola de tareas llena \((\d+)\)\. Espera a que termine la operación actual\.$""") to { m ->
        "Task queue is full (${m.groupValues[1]}). Wait for the current operation to finish."
      },
      Regex("""^En cola \((\d+)\): se procesará al terminar la tarea actual\.$""") to { m ->
        "Queued (${m.groupValues[1]}): will run after the current task finishes."
      },
      Regex("""^Aguarda un segundo mientras terminan (\d+) fotos en cola\.$""") to { m ->
        "Wait a moment while ${m.groupValues[1]} queued photos finish."
      },
      Regex("""^Compilando PDF \((.+)\)\…$""") to { m -> "Building PDF (${m.groupValues[1]})…" },
      Regex("""^Verificando y uniendo (\d+) documentos…$""") to { m -> "Checking and merging ${m.groupValues[1]} documents…" },
      Regex("""^Verificando documento (\d+) de (\d+)…$""") to { m -> "Checking document ${m.groupValues[1]} of ${m.groupValues[2]}…" },
      Regex("""^Leyendo documento (\d+) de (\d+)…$""") to { m -> "Reading document ${m.groupValues[1]} of ${m.groupValues[2]}…" },
      Regex("""^Uniendo (\d+) documentos(?: PDF)?…$""") to { m -> "Merging ${m.groupValues[1]} PDF documents…" },
      Regex("""^Uniendo (\d+) PDFs sin perder calidad…$""") to { m -> "Merging ${m.groupValues[1]} PDFs losslessly…" },
      Regex("""^Creando PDF en blanco \((.+)\)…$""") to { m -> "Creating blank PDF (${m.groupValues[1]})…" },
      Regex("""^Nuevo PDF listo: «(.+)» \((.+)\)\. Agrega texto, imágenes o firmas\.$""") to { m ->
        "New PDF ready: \"${m.groupValues[1]}\" (${m.groupValues[2]}). Add text, images, or signatures."
      },
      Regex("""^Extrayendo texto sin conexión \(pág\. (\d+)\)…$""") to { m -> "Extracting offline text (page ${m.groupValues[1]})…" },
      Regex("""^Insertando (\d+) pág\. del escáner…$""") to { m -> "Inserting ${m.groupValues[1]} scanned pages…" },
      Regex("""^Respaldo ZIP guardado \((\d+) PDFs\)\.$""") to { m -> "ZIP backup saved (${m.groupValues[1]} PDFs)." },
      Regex("""^Respaldo ZIP guardado en (.+) \((\d+) PDFs\)\.$""") to { m ->
        "ZIP backup saved to ${translateDownloadsPath(m.groupValues[1])} (${m.groupValues[2]} PDFs)."
      },
      Regex("""^Indexado «(.+)» \((\d+) pág\. buscables\)\.$""") to { m ->
        "Indexed \"${m.groupValues[1]}\" (${m.groupValues[2]} searchable pp.)."
      },
      Regex("""^Revisado «(.+)» \(sin texto legible\)\.$""") to { m ->
        "Checked \"${m.groupValues[1]}\" (no readable text)."
      },
      Regex("""^(\d+) PDFs? revisados? \(sin texto legible\)\.$""") to { m ->
        "${m.groupValues[1]} PDFs checked (no readable text)."
      },
      Regex("""^(\d+) PDFs? indexados? \((\d+) pág\. con texto\)\.$""") to { m ->
        "${m.groupValues[1]} PDFs indexed (${m.groupValues[2]} pp. with text)."
      },
      Regex("""^Restaurado: (.+)\.$""") to { m -> "Restored: ${m.groupValues[1]}." },
      Regex("""^Papelera vaciada \((\d+)\)\.$""") to { m -> "Trash emptied (${m.groupValues[1]})." },
      Regex("""^Documento «(.+)» creado \((\d+) páginas?\)\.$""") to { m ->
        val p = m.groupValues[2]
        "Document \"${m.groupValues[1]}\" created ($p ${if (p == "1") "page" else "pages"})."
      },
      Regex("""^Borrador recuperado: «(.+)»\.$""") to { m -> "Draft recovered: \"${m.groupValues[1]}\"." },
      Regex("""^Abierto en Modo Seguro: «(.+)»\.$""") to { m -> "Opened in Safe Mode: \"${m.groupValues[1]}\"." },
      Regex("""^Guardado: (.+) \((\d+) pág\.\)\.$""") to { m -> "Saved: ${m.groupValues[1]} (${m.groupValues[2]} pp.)." },
      Regex("""^PDF guardado en (.+)\.$""") to { m -> "PDF saved to ${translateDownloadsPath(m.groupValues[1])}." },
      Regex("""^(\d+) copias guardadas en Descargas/NextScan\.$""") to { m ->
        "${m.groupValues[1]} copies saved to Downloads/NextScan."
      },
      Regex("""^1 copia guardada en Descargas/NextScan\.$""") to { "1 copy saved to Downloads/NextScan." },
      Regex("""^Imagen (.+) guardada en Galería \(NextScan\)\.$""") to { m -> "Image ${m.groupValues[1]} saved to Gallery (NextScan)." },
      Regex("""^(\d+) imágenes (.+) guardadas en Galería\.$""") to { m -> "${m.groupValues[1]} ${m.groupValues[2]} images saved to Gallery." },
      Regex("""^Fuente «(.+)» verificada y guardada en tu biblioteca privada de NextScan\.$""") to { m ->
        "Font \"${m.groupValues[1]}\" verified and saved to your private NextScan library."
      },
      Regex("""^Fuente «(.+)» instalada\.$""") to { m -> "Font \"${m.groupValues[1]}\" installed." },
      Regex("""^Diccionario OCR «(.+)» instalado y activado\.$""") to { m -> "OCR dictionary \"${m.groupValues[1]}\" installed and enabled." },
      Regex("""^Convirtiendo a (.+)…$""") to { m -> "Converting to ${m.groupValues[1]}…" },
      Regex("""^Exportado correctamente: (.+)\.$""") to { m -> "Exported successfully: ${m.groupValues[1]}." },
      Regex("""^Aplicando recorte y (.+)…$""") to { m -> "Applying crop and ${m.groupValues[1]}…" },
      Regex("""^Aplicando (.+) a (\d+) hojas…$""") to { m -> "Applying ${m.groupValues[1]} to ${m.groupValues[2]} pages…" },
      Regex("""^Filtro (.+) aplicado a todo el lote\.$""") to { m -> "Filter ${m.groupValues[1]} applied to the whole batch." },
      Regex("""^Filtro: (.+)\.$""") to { m -> "Filter: ${m.groupValues[1]}." },
      Regex("""^Aplicando (.+)…$""") to { m -> "Applying ${m.groupValues[1]}…" },
      Regex("""^Reconociendo texto OCR \(pág\. (\d+) de (\d+)\)…$""") to { m ->
        "Recognizing OCR text (page ${m.groupValues[1]} of ${m.groupValues[2]})…"
      },
      Regex("""^Incrustando texto (?:buscable OCR|OCR buscable) \((\d+) de (\d+)\)…$""") to { m ->
        "Embedding searchable OCR text (${m.groupValues[1]} of ${m.groupValues[2]})…"
      },
      Regex("""^Preparando página (\d+) de (\d+)(?: \((.+)\))?…$""") to { m ->
        val extra = m.groupValues[3].takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        "Preparing page ${m.groupValues[1]} of ${m.groupValues[2]}$extra…"
      },
      Regex("""^Compilando PDF de (\d+) páginas?…$""") to { m ->
        val p = m.groupValues[1]
        "Building $p-${if (p == "1") "page" else "page"} PDF…"
      },
      Regex("""^Compilando página (\d+) de (\d+) en PDF…$""") to { m ->
        "Building page ${m.groupValues[1]} of ${m.groupValues[2]} into PDF…"
      },
      Regex("""^Verificando y mejorando foto (\d+) de (\d+)…$""") to { m ->
        "Checking and enhancing photo ${m.groupValues[1]} of ${m.groupValues[2]}…"
      },
      Regex("""^(\d+) (?:página añadida|páginas añadidas) al lote\.$""") to { m ->
        val n = m.groupValues[1]
        "$n ${if (n == "1") "page" else "pages"} added to batch."
      },
      Regex("""^Respaldo: (.+)\.$""") to { m -> translateZipSummaryBody(m.groupValues[1]) },
      Regex("""^Puedes importar hasta (\d+) (documentos|fotos) a la vez\.$""") to { m ->
        val kind = if (m.groupValues[2] == "fotos") "photos" else "documents"
        "You can import up to ${m.groupValues[1]} $kind at once."
      },
      Regex("""^Puedes procesar hasta (\d+) archivos a la vez\. Elige un grupo más pequeño\.$""") to { m ->
        "You can process up to ${m.groupValues[1]} files at once. Choose a smaller batch."
      },
      Regex("""^El archivo supera el límite seguro de (\d+) MB.*$""") to { m ->
        "The file exceeds the safe limit of ${m.groupValues[1]} MB."
      },
      Regex("""^La imagen supera el límite seguro de (\d+) MB\.$""") to { m ->
        "The image exceeds the safe limit of ${m.groupValues[1]} MB."
      },
    )

  /** Localiza un mensaje de estado, progreso o error al idioma activo conservando sufijos de cola. */
  fun localize(message: String, isEnglish: Boolean): String {
    if (!isEnglish || message.isBlank()) return message
    val queueMatch = QUEUE_SUFFIX_REGEX.find(message)
    val queueSuffix = queueMatch?.let { " (+${it.groupValues[1]} queued)" }.orEmpty()
    val base = if (queueMatch != null) message.removeRange(queueMatch.range).trim() else message
    val translated = translateBase(base)
    return translated + queueSuffix
  }

  private fun translateBase(base: String): String {
    EXACT_MAP[base]?.let { return it }
    for ((regex, formatter) in REGEX_RULES) {
      val match = regex.matchEntire(base)
      if (match != null) return formatter(match)
    }
    if (base.startsWith("«") && base.contains("»: ")) {
      val idx = base.indexOf("»: ")
      val prefix = base.substring(0, idx + 3)
      val tail = base.substring(idx + 3)
      return prefix + translateBase(tail)
    }
    return base
  }

  private fun translateFolderLabel(label: String): String =
    if (label.equals("Sin carpeta", ignoreCase = true)) "No folder" else label

  private fun translateDownloadsPath(path: String): String =
    path.replace("Descargas/", "Downloads/")

  private fun translateZipSummaryBody(body: String): String =
    "Backup: " +
      body
        .split(" • ")
        .joinToString(" • ") { part ->
          part
            .replace("PDFs restaurados", "PDFs restored")
            .replace("PDF restaurado", "PDF restored")
            .replace("ya existían", "already existed")
            .replace("ya existía", "already existed")
            .replace("con índice OCR", "with OCR index")
        } + "."
}
