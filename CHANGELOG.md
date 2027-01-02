# Registro de cambios — NextScan

Todos los cambios importantes de **NextScan** para quienes usan la aplicación.

El formato sigue [Keep a Changelog 1.1.0](https://keepachangelog.com/es-ES/1.1.0/) y las versiones siguen [Versionado Semántico 2.0.0](https://semver.org/lang/es/).

## [2.7.3] - 2027-01-02

### Mejorado
- **Documentos siempre nítidos y ligeros al girar sellos, firmas o fotos:** al rotar una imagen, firma o sello, o al cambiar el tamaño de una palabra suelta, tus PDFs ahora se guardan manteniendo intacto el texto seleccionable, la nitidez original y un peso mínimo sin convertir la hoja en imagen.
- **Fuentes descargadas fieles también en negrita y cursiva:** al resaltar palabras o frases en negrita o cursiva usando tus fuentes instaladas o descargadas, el archivo guardado conserva exactamente la misma tipografía elegida en lugar de cambiarla por una letra estándar.
- **Firma y fecha alineadas al girar:** cuando rotas una firma que incluye fecha, ambas giran juntas como una sola pieza exactamente igual que en pantalla.

## [2.7.2] - 2027-01-02

### Corregido
- **Negrita, cursiva y cambio de mayúsculas funcionando en cada palabra:** corregido el fallo por el que poner una palabra o frase en negrita o cursiva desde el editor no se notaba en pantalla; ahora las letras cambian al instante y además puedes pasar solo la parte elegida a mayúsculas, minúsculas o formato de título con el nuevo botón «Aa».
- **Barra flotante inteligente que nunca tapa las manijas:** los botones flotantes ahora reconocen el espacio que ocupan el sujetador de agarre y la manija de giro, reubicándose automáticamente (arriba, abajo, a un lado o junto a la orilla) para que siempre puedas mover y editar sin estorbos.

### Mejorado
- **Arrastre transparente de párrafos:** al mover un párrafo o cuadro de texto sobre otra zona de la hoja, la caja se vuelve ligeramente translúcida para ver qué hay debajo mientras la acomodas, y si la dejas en otro lugar ya no tapa otros textos con un recuadro blanco opaco.
- **Mejor visibilidad del botón de ayuda en pantallas pequeñas** y **prioridad al abrir archivos PDF** desde descargas, mensajes o el gestor de archivos del teléfono.

## [2.7.1] - 2027-01-02

### Corregido
- **Botones flotantes siempre nítidos y visibles sobre cualquier hoja:** corregido el problema donde la barra flotante encima de un párrafo podía verse muy clara o casi transparente sobre páginas blancas; ahora tiene contraste oscuro firme y un botón directo «Editar».
- **Lectura exacta al tocar párrafos en documentos legales y de oficina:** corregido el fallo que mezclaba letras de algunas palabras (como en escritos judiciales o documentos con varias capas de texto) al seleccionarlos para editar.

### Mejorado
- **Cambio de páginas más rápido en el editor:** abrir y pasar hojas al editar lee cada archivo una sola vez y usa menos memoria en equipos modestos.
- **Avisos útiles antes de tomar la foto:** la cámara ahora te avisa al instante si hay poca luz o un reflejo fuerte sobre el documento para que te salga nítido a la primera.
- **Identidad 100 % propia:** pulida la presentación y los textos del editor de hojas y la exportación de presentaciones con lenguaje propio de NextScan.

## [2.7.0] - 2027-01-02

### Mejorado
- **Editor de páginas a pantalla completa:** ahora el editor de hojas abre como una pantalla real dentro de la aplicación, haciendo que el teclado y las dos gotas azules para seleccionar texto funcionen con total suavidad, sin saltos ni bloqueos, y respondiendo mejor al botón Atrás.
- **Nuevo recuadro ligero para escribir texto:** al editar un párrafo aparece una tarjeta cómoda y semitransparente que te deja ver la hoja detrás mientras escribes, con espacio adaptado al teclado y opción para separar una frase en su propia caja.
- **Diseño más limpio y despejado:** cuando no tienes nada seleccionado la página se ve limpia como papel real, y al tocar un texto, imagen, firma o sello aparecen al instante sus botones claros para editar, mover, duplicar o borrar, junto con guías que facilitan alinear cada elemento.

### Añadido
- **Color rápido para palabras o frases sueltas:** al marcar un tramo dentro del recuadro de texto puedes cambiar solo su color desde una paleta rápida, además de ponerlo en negrita, cursiva o ajustar su tamaño.

## [2.6.7] - 2027-01-01

### Corregido
- **Selección libre con las 2 gotas azules al editar párrafos:** corregido el conflicto táctil que movía la hoja o bloqueaba el menú de Android al mantener presionada o seleccionar varias líneas dentro de un cuadro de texto en edición.

### Mejorado
- **Lectura en voz alta estilo audiolibro sin conexión:** elige automáticamente la mejor voz disponible en tu teléfono, permite ajustar el tono (grave, natural o claro), avanzar o retroceder frase por frase, resalta las palabras mientras las lee y se pausa sola si entra una llamada o desconectas los audífonos.

## [2.6.6] - 2027-01-01

### Corregido
- **Apertura rápida del Visor PDF sin atascos:** corregido el fallo por el que algunas páginas se quedaban pegadas mostrando «Renderizando página 1…» al abrir un documento o al activar el recorte automático de márgenes.
- **Lectura continua más ligera:** liberada automáticamente la memoria de las páginas lejanas al desplazarse en documentos largos.
- **Vista de 2 páginas con gesto táctil:** ahora puedes pasar pliegos deslizando el dedo en modo libro igual que en la vista normal.
- **Botón de disparo del escáner siempre libre:** subido el aviso flotante después de tomar una foto para que nunca tape los controles del escáner.

### Mejorado
- **Lectura en voz alta y vista de lectura limpia:** mensajes más claros cuando el documento aún se está preparando o es una página escaneada que necesita OCR.
- **Mayor fluidez al abrir sellos y herramientas avanzadas** evitando pausas en pantalla.

## [2.6.5] - 2027-01-01

### Añadido
- **Selección libre con las 2 gotas dentro de párrafos y formato por tramos:** ahora puedes marcar cualquier frase o varias líneas dentro de un párrafo y poner **solo ese tramo en negrita, cursiva o en otro color** sin cubrirlo con un resaltador.
- **Reordenar capas arrastrando con el dedo:** en el panel de capas puedes mantener presionada la pestaña de cualquier elemento y subirlo o bajarlo directamente para elegir qué va delante o detrás.
- **Explorador de PDFs del teléfono y Visor mejorado:** abre y busca documentos guardados en el equipo, salta directo a resultados dentro del archivo, usa lectura continua o de 2 páginas, recorte inteligente de márgenes, modo lectura limpia y lectura en voz alta sin conexión.
- **Herramientas avanzadas para tus PDFs:** repara archivos dañados, compara dos versiones página por página, divide documentos por peso o cada cierto número de hojas, aplana firmas y formularios, rellena formularios con tus datos frecuentes y crea o estampa sellos personalizados.

### Mejorado
- **Ventanas y paneles más transparentes:** ajustado el efecto cristal del panel de capas y barras flotantes para ver mejor el documento detrás manteniendo la lectura nítida.
- **Mayor seguridad al abrir enlaces y formularios** con confirmación clara antes de abrir direcciones externas.

## [2.6.4] - 2026-12-31

### Añadido
- **Desplazamiento automático continuo al seleccionar texto:** al arrastrar las gotas de selección hacia el borde superior o inferior de la hoja, el documento avanza suavemente solo para que elijas párrafos largos sin soltar el dedo.
- **Adaptación automática a cualquier pantalla y tamaño de letra:** la aplicación ajusta mejor botones, barras y textos tanto en teléfonos pequeños o con letra grande como en tablets y pantalla dividida.

### Mejorado
- **Botones y controles más cómodos al tacto:** revisados los paneles del editor, el visor y el escáner para evitar textos cortados y dar mayor espacio al tocar cada control.
- **Mayor estabilidad y seguridad** al conectar fuentes externas y al trabajar con ventanas pequeñas.

## [2.6.3] - 2026-12-31

### Añadido
- **Detección de imágenes dentro del PDF:** ahora puedes detectar y seleccionar imágenes que ya vienen dentro de un documento para verlas, moverlas o ajustarlas con facilidad.
- **Panel de capas del editor:** nueva lista visual donde ves todos los elementos de la hoja (textos, firmas, imágenes, sellos y formas) para elegirlos, ocultarlos, bloquearlos o cambiar su orden con un toque.
- **Tirador táctil para girar elementos:** además de girar con dos dedos, ahora tienes un botón dedicado para rotar imágenes, sellos y firmas con total precisión.
- **Insertar hojas en blanco desde el editor:** agrega páginas nuevas justo donde las necesitas sin salir del documento que estás editando.
- **Herramientas ampliadas al seleccionar texto:** al elegir un tramo de texto en la hoja aparecen acciones directas para ampliar al párrafo completo y editarlo cómodamente.

### Mejorado
- **Controles de posición y selección más claros y rápidos** en teléfonos y tablets.
- **Guardado de borradores más fiable** al trabajar con documentos de varias páginas.

## [2.6.2] - 2026-12-31

### Añadido
- **Selección de texto por tramos en la hoja:** al editar un documento puedes arrastrar los tiradores para elegir exactamente desde qué palabra hasta qué palabra quieres copiar, mover o cambiar de estilo, con vibración suave y resaltado claro.
- **Asistente cuando el texto no cabe en la página:** si escribes más de lo que entra en una hoja, la app te ofrece opciones claras para continuar el texto en la siguiente página o ajustar el tamaño sin cortar nada.
- **Acciones rápidas al revisar una página escaneada:** nuevo menú cómodo para compartir la página al instante, guardarla o seguir trabajando con ella sin pasos innecesarios.

### Mejorado
- **Avisos de guardado automático más claros:** ahora se ven mejor sobre el documento y te confirman de forma discreta cuando tus cambios están seguros.
- **Mayor nitidez en las barras y botones translúcidos** del visor, el editor y el escáner.

## [2.6.1] - 2026-12-31

### Añadido
- **Guardado automático mientras editas hojas:** si sales de la app o se apaga la pantalla mientras añades textos, firmas, sellos o imágenes, tus cambios se guardan solos en el teléfono y un aviso discreto te confirma cuándo están a salvo.
- **Transiciones más fluidas entre pantallas:** moverse entre tus documentos, el escáner y el editor se siente más natural y suave.

### Mejorado
- **Efecto cristal más pulido:** los menús y barras flotantes del escáner, la biblioteca y el editor tienen mejor contraste y legibilidad sobre tus documentos.
- **Borradores más seguros:** se protegió mejor el guardado de documentos en curso para evitar pérdidas si ocurre un cierre inesperado.

## [2.6.0] - 2026-12-31

### Añadido
- **Edición de texto directamente sobre la hoja:** ahora puedes tocar un texto en el editor y ajustar su estilo, color, tamaño, tipo de letra y alineación al instante sin salir de la página ni abrir ventanas encima del documento.
- **Barra rápida para acomodar elementos:** al seleccionar un texto, firma, imagen o sello aparecen controles directos para moverlo, alinearlo y ajustar su posición con mayor precisión tanto en teléfonos como en tablets.
- **Nuevo selector de fecha y hora con rueda:** al añadir fechas a firmas o documentos puedes elegir día, mes, año y hora girando una rueda cómoda y táctil.

### Mejorado
- **Firma manuscrita más clara y precisa:** mejor experiencia al dibujar la firma y ubicarla sobre la hoja.
- **Mayor privacidad y seguridad al bloquear la app:** cuando activas el candado y sales de la aplicación, se cierran las vistas previas abiertas y se limpia la memoria temporal para proteger mejor tus documentos.
- **Exportación a texto más limpia:** al convertir un PDF a Markdown se ordenan y limpian mejor los títulos y el contenido.

## [2.5.1] - 2026-12-30

### Añadido
- **Perfil de arranque optimizado (`Baseline Profile`):** añadido el módulo `baselineprofile/` y el perfil `app/src/main/baseline-prof.txt` para acelerar la apertura en frío y mejorar la fluidez en equipos modestos y modernos.
- **Reglas automáticas de calidad propias (`detekt-rules/`):** incorporadas las reglas `MaxFileLines` (máx. 400 líneas) y `NoSemicolons`, ejecutadas automáticamente en `verifyAll` y en el nuevo flujo de integración continua (`.github/workflows/ci.yml`).

### Cambiado
- **Escáner, editor y motor PDF más claros y modulares:** refactorizados `DirectPageStudioDialog`, `ScannerScreen`, `LiveQuadOverlay`, `PdfRawObjectCodec`, `EditorWorkingDraftManager`, `PdfEditorMutationResolver`, `NextScanViewModel` y `SecureOcrLanguageGateway` manteniendo 100 % cobertura de pruebas y cero incidencias de Detekt.
- **Auditoría y políticas endurecidas:** actualizados `PRIVACY.md`, `SECURITY.md`, `NOTICE.md`, `ARCHITECTURE.md` y el flujo de verificación automática de release en CI.

## [2.5.0] - 2026-12-29

### Añadido
- **Interfaz «Cristal Vivo» uniforme (`NextScanGlassSurface`):** capa de vidrio aislada detrás de los controles interactivos en la cabecera flotante de Biblioteca, Compositor Visual, Cápsula Flotante y Redactor Multipágina, respetando la preferencia de Ajustes (*Automático / Dinámico / Translúcido / Sólido*) y manteniendo las hojas PDF, recorte, lupa y firma 100 % planos y nítidos.
- **Biblioteca inteligente con selección múltiple, fijados y filtro de Recientes:** permite fijar documentos arriba con persistencia atómica y respaldo ZIP, filtrar rápidamente por **Recientes** (7 días) y **Fijados**, y compartir, mover de carpeta, guardar copias en `Descargas/NextScan`, unir o mover a papelera varios PDFs en lote.
- **Editor de hojas nivel profesional:** gira y escala con **2 dedos** imágenes, sellos y firmas (con matriz PDF `cm` real), selecciona y manipula varias capas a la vez, deshace y rehace cambios **entre distintas páginas** con historial simétrico (30 pasos), e incluye una **guía rápida opcional de 3 pasos**.
- **Descarga de idiomas OCR en 1 toque (*fail-closed*):** pasarela HTTPS endurecida (`SecureOcrLanguageGateway`) para descargar paquetes oficiales `tessdata_fast` (`eng`, `por`, `fra`, `deu`, `ita`, `cat`) con verificación estricta de host, tamaño (`100 KB .. 25 MB`), firma binaria y barra de progreso.
- **Suite instrumentada de pipeline real (`androidTest`):** validada en hardware físico `SM-G610F` (Android 9, `armeabi-v7a`, ~2.8 GB RAM): JNI Rust + Sobel en vivo, `PdfRenderer` multipágina, `Tesseract4Android` OCR offline y bóveda con fijados y envío múltiple (`7/7` pruebas en verde).

### Cambiado
- **Traducción ES/EN al 100 % en avisos del `ViewModel`:** nuevo `NextScanNoticeTranslator` que traduce al inglés todos los mensajes de estado, progreso, sufijos de cola y errores emitidos desde el núcleo lógico y la bóveda.
- **Detección de bordes más inteligente en mesas claras:** segundo pase suave (`p5..p95`, Sobel percentil `88` y continuidad de vecinos 8-conectados) y umbral adaptativo en `contrastFallback` con paridad Kotlin + Rust.

## [2.4.2] - 2026-12-29

### Añadido
- **Ubicación clara de tus PDFs y copia en 1 toque a `Descargas/NextScan`:** el menú de opciones (`⋮`) de cada documento ahora explica que tus archivos viven protegidos en la **Bóveda privada de NextScan** e incluye un botón directo para guardar una copia visible en **`Almacenamiento interno / Descargas / NextScan /`** mostrando la ruta exacta.

### Cambiado
- **Pantalla «Editar hoja» más limpia y cómoda:** reorganizada en **una sola barra superior** (cerrar, deshacer/rehacer, páginas y botón **Guardar**) y **una sola barra inferior** con todas las herramientas a mano (**Texto, Imagen, Firma, Formas, Resaltar y + Hoja**), dejando mucho más espacio libre para ver tu documento.
- **Ventana para escribir texto con vista previa real y límite estricto:** ahora es más amplia, muestra en vivo cómo queda el texto alineado (izquierda, centro, derecha o justificado), en negrita o cursiva mientras escribes, indica cuántos caracteres caben aproximadamente en la hoja actual y frena de forma estricta al llegar al tope de 60 000 caracteres.
- **Traducción al inglés revisada al 100 %:** completados todos los botones, avisos, menús emergentes y paneles secundarios que aún aparecían en español al elegir el idioma Inglés.

### Corregido
- **Recuadro de imágenes ajustado al contorno real de la foto:** al insertar fotos verticales, cuadradas u horizontales, el marco azul de selección ahora abraza la imagen exacta sin dejar espacio vacío a los lados, permitiendo pegarla sin estorbos hasta la orilla de la hoja.

## [2.4.1] - 2026-12-29

### Añadido
- **Interfaz completa en Español e Inglés:** todas las pantallas, menús y diálogos ahora están traducidos al 100 % y adaptados a pantallas compactas y tamaños de letra grandes sin textos cortados.
- **Indicadores claros de progreso y tareas en espera:** en equipos modestos ahora se muestra cuándo se está preparando una página o cuántas acciones quedan en cola.

### Cambiado
- **Mayor compatibilidad de tus PDFs en otros programas:** mejorada la compresión de imágenes y el soporte de símbolos especiales (tildes, flechas, marcas de verificación y signos matemáticos) para que los documentos se vean idénticos en computadoras, navegadores y móviles.
- **Ahorro automático de espacio:** la aplicación limpia por sí sola archivos temporales antiguos al iniciarse y mantiene acotado el espacio usado por el historial de deshacer, sin procesos en segundo plano ni gasto extra de batería.

### Seguridad
- **Bloqueo biométrico más estricto:** la sesión desbloqueada nunca se guarda en disco, se vuelve a bloquear puntualmente si pasas más de 45 segundos fuera al elegir un archivo, borra de inmediato las contraseñas temporales de la memoria al cerrarse y elimina al instante cualquier copia temporal compartida cuando envías un documento a la papelera.
- **Protección frente a archivos dañados o demasiado pesados:** reforzada la verificación al importar fuentes, idiomas de reconocimiento de texto y documentos externos, así como la comprobación de autoría oficial al buscar actualizaciones.

### Corregido
- **Acciones protegidas contra toques dobles:** evitados los envíos duplicados al renombrar archivos (con contador visible de hasta 72 caracteres), desbloquear PDFs con contraseña, activar la huella, descargar fuentes o exportar documentos.

## [2.4.0] - 2026-12-29

### Añadido
- **Tema oscuro, claro y color dinámico Material 3:** ahora puedes cambiar al instante entre modo **Sistema**, **Claro** u **Oscuro** (y activar el color dinámico en Android 12+) desde la biblioteca, el escáner, la vista previa de página y los ajustes visuales.
- **Compatibilidad con PDFs modernos cifrados con AES-256:** apertura y desbloqueo de documentos protegidos con estándares recientes sin perder compatibilidad con contraseñas existentes.
- **Impresión en segundo plano y recorte de rango real:** el diálogo de impresión ya no congela la pantalla y permite imprimir rangos específicos de páginas sin fallos.

### Cambiado
- **Escaneo Blanco y Negro adaptativo en interiores:** el filtro ahora se ajusta por zonas de la hoja para conservar letras finas y evitar que los bloques oscuros se empasten o se oscurezcan de más.
- **Fidelidad tipográfica y de formas en el editor:** las letras, sellos, opacidad y rellenos se ven exactamente del mismo tamaño y proporción en pantalla y en el PDF exportado, conservando márgenes y rotación real de cada página.

### Corregido
- **Cero falsos bloqueos en PDFs con enlaces web:** los documentos con enlaces clicables normales ya abren sin alertas falsas, manteniendo bloqueadas las acciones automáticas ocultas.
- **Guardado seguro sin duplicados `_2` ni pérdidas de páginas:** sobrescribir un PDF editado valida primero el archivo nuevo antes de reemplazar el anterior, y limpiar el lote del escáner evita que aparezcan capturas rezagadas.
- **Estabilidad de cámara y rotación:** al girar la pantalla ya no se vuelve a pedir el desbloqueo biométrico ni se pierde la posición del recorte al rotar páginas.

## [2.3.3] - 2026-12-29

### Añadido
- **Cápsula flotante contextual inteligente:** al seleccionar un bloque de texto, forma, imagen o sello, aparece automáticamente junto al elemento una cápsula con acceso directo a **Editar**, **Estilo**, **Alcance (`Párrafos / Renglones / Toda la hoja`)**, **Duplicar**, **Eliminar** y **Más (`Bloquear posición`, `Traer al frente`, `Enviar atrás`, `Guías`)**. Se oculta al instante mientras arrastras o redimensionas y reaparece suavemente al detenerte.

### Cambiado
- **Manijas de selección estándar y limpias:** eliminados los iconos repetidos y la `×` roja de la esquina; ahora el cuadro usa 4 nodos circulares limpios en las esquinas y píldoras verticales laterales para ajustar el ancho de un párrafo sin deformar su altura.
- **Barra de formato fija en escritura larga:** los controles de alineación, negrita y cursiva permanecen siempre visibles arriba mientras desplazas textos extensos.

### Corregido
- **Purga real del texto borrado o movido dentro del PDF:** al borrar o reubicar un párrafo en un PDF digital, el texto anterior se elimina físicamente del documento en vez de quedar oculto bajo capas blancas, evitando que reaparezca debajo o se mezcle al volver a editar la hoja.
- **Zonas borradas bloqueadas e intocables:** al eliminar un párrafo, la hoja queda limpia al instante (sin recuadros blancos arrastrables ni guías azules fantasma), conservando siempre la posibilidad de recuperarlo con **Deshacer**.

## [2.3.2] - 2026-12-29

### Cambiado
- **Edición intuitiva por párrafos en PDFs existentes:** al abrir «Editar hoja», el texto del documento ahora se agrupa automáticamente en párrafos claros. Desde el selector superior puedes elegir con explicaciones claras entre **Editar párrafos**, **Editar renglones**, **Seleccionar toda la hoja** u **Ocultar recuadros**, eliminando el botón ambiguo de la barra inferior.

### Corregido
- **Mover o eliminar texto existente ya no duplica el contenido:** al arrastrar un párrafo, renglón o toda la hoja a otra posición, el espacio original se limpia automáticamente con el tono real del papel tanto en la vista previa como en el PDF final.
- **Eliminación real de texto del PDF:** borrar un párrafo o renglón capturado del documento lo elimina de verdad de la página (y puedes recuperarlo al instante con Deshacer).

## [2.3.1] - 2026-12-28

### Añadido
- Botón **«Todo»** en «Editar hoja» para seleccionar todos los renglones detectados de la página en un solo bloque editable y poder moverlos, redimensionarlos o cambiar fuente y tamaño en conjunto.

### Corregido
- Eliminado el parche corrector vacío que aparecía automáticamente al abrir «Editar hoja» o al cambiar de una página a otra; la hoja ahora se mantiene limpia hasta que decides añadir o tocar un texto.
- Ahora también puedes eliminar el último bloque de texto de una hoja sin restricciones.

## [2.3.0] - 2026-12-28

### Añadido
- **Adaptación granular al estilo de cada PDF existente:** al abrir o añadir texto en un documento existente, la app detecta y hereda automáticamente la fuente, el tamaño, el interlineado, la tinta dominante y la jerarquía entre títulos y cuerpo (diferenciándolo de un documento nuevo desde cero).
- **Optimización inteligente según el sensor de cámara:** la cámara lee las capacidades reales de tu lente y sensor para priorizar nitidez en textos y reducir ruido sin difuminar letras en condiciones de poca luz.

## [2.2.3] - 2026-12-28

### Cambiado
- **Estilo de forma y sello en vivo:** ahora es un panel compacto y opaco debajo de la hoja real (ya no tapa la vista previa) con un único deslizador claro de **Opacidad**.
- El botón de esquina para estirar ahora usa el icono estándar de movimiento/ajuste en horizontal y vertical.

### Corregido
- Solucionado el fallo por el que el sujetador azul devolvía los elementos a su posición anterior al arrastrarlos; ahora se mueven con total libertad y fluidez.

## [2.2.2] - 2026-12-28

### Añadido
- **Paginación automática de textos largos en «Editar hoja»:** al escribir o pegar un texto que excede una hoja, la app calcula cuántas páginas nuevas se necesitan según la fuente y el tamaño (incluido tamaño grande hasta `200 pt`), muestra el aviso antes de crearlas, hereda el estilo en todas las hojas e incluye la opción de **vincular el estilo**.
- Límites de seguridad claros (**`60 000` caracteres** y **`40` páginas nuevas** por operación) con mensaje profesional cuando se exceden para cuidar la memoria del teléfono.

## [2.2.1] - 2026-12-28

### Añadido
- Control de **opacidad de forma** e **intensidad de relleno** al editar formas geométricas y casillas.
- Selector de **tipografía** para sellos rápidos usando las fuentes ya disponibles en la app.
- Opción **«Subir sello de galería»** con validación de seguridad y límite de tamaño.
- Botón rápido **`×`** en la esquina superior de cada elemento seleccionado para quitarlo en un toque.

### Corregido
- Al abrir «Estilo» sin un cuadro de texto seleccionado, la app selecciona automáticamente el texto activo para que todos los botones respondan siempre.
- Las capas y sus controles (mover, estirar y quitar) permanecen siempre por encima de la hoja PDF y nunca quedan atrapados detrás de otra capa.
- El asa azul para mover elementos ahora busca espacio disponible abajo, arriba o a los lados para no tapar el texto en pantallas pequeñas.

## [2.2.0] - 2026-12-28

### Cambiado
- El panel de estilo en «Editar hoja» ahora es compacto, sólido y se organiza en 4 pestañas (*Fuente*, *Tamaño*, *Párrafo* y *Corrector*) dejando visible la hoja real para ver cada cambio en vivo.
- Todos los paneles inferiores de controles usan fondo opaco para evitar que el texto de atrás se mezcle y mejorar la lectura.

### Seguridad
- Verificación de actualizaciones reforzada en ida y vuelta: exige cifrado moderno, tipo de respuesta estricto, autor oficial, enlaces exactos del repositorio sin parámetros extra, limpieza de texto contra caracteres ocultos y muestra la huella SHA-256 publicada de la versión.

## [2.1.1] - 2026-12-28

### Cambiado
- Etiqueta **«Novedades de esta versión»** sobre el resumen de cambios dentro del aviso de actualización para facilitar la lectura antes de descargar.

## [2.1.0] - 2026-12-28

### Añadido
- Opción manual **«Buscar actualizaciones»** en *Ajustes → Acerca de* para comparar tu versión instalada con la última publicada y abrir la descarga oficial en tu navegador (sin comprobaciones en segundo plano).

## [2.0.2] - 2026-12-28

### Añadido
- Contador de caracteres en «Editar hoja» con aviso y botón para continuar en el Redactor multipágina cuando el texto es muy largo.

### Cambiado
- El selector de idioma inglés ahora indica que está en progreso.
- Aclaración en el diálogo de fuentes: la app nunca sube tus documentos y puedes añadir fuentes locales sin internet.

## [2.0.1] - 2026-12-28

### Corregido
- El botón «Abrir en modo seguro» ahora abre correctamente la copia segura de documentos con contenido activo.
- Mejorada la continuidad al guardar o exportar archivos si giras la pantalla del teléfono.

### Seguridad
- Al aplicar censura irreversible se borra también el historial previo y el texto guardado en el buscador para que no pueda recuperarse.
- Reforzada la revisión de documentos grandes, comprimidos o con contenido oculto peligroso antes de abrirlos.
- Mejorada la protección del bloqueo con huella o PIN al cambiar de aplicación y con el botón atrás.
- El texto copiado desde el lector de texto (OCR) se marca como contenido sensible en Android 13 o superior.
- Las copias de seguridad en la nube permanecen desactivadas por privacidad.

## [2.0.0] - 2026-12-28

### Añadido
- Detección automática de bordes más precisa en el escáner, incluso sobre mesas oscuras o con documentos inclinados.
- Opción para crear documentos PDF buscables (con texto seleccionable) al terminar un escaneo o desde la biblioteca y el editor.
- Soporte para abrir y guardar documentos protegidos con contraseña (cifrado local).
- Modo de lectura segura para abrir formularios con elementos activos en una copia limpia sin riesgos.
- Herramienta de censura irreversible para ocultar datos personales de forma permanente.
- Selector de idioma de la interfaz (Español / Inglés) y gestor local de diccionarios para reconocimiento de texto en varios idiomas.
- Conversión mejorada a Word (con tablas e imágenes de respaldo) y a presentaciones (con notas editables).

### Cambiado
- Mayor precisión al alinear y dar formato al texto dentro del editor de páginas.

## [1.17.2] - 2026-12-28

### Corregido
- Los cuadros de texto largo en «Editar hoja» se ajustan automáticamente para evitar recortes.
- Mensaje más claro cuando el sistema o el ahorro de red bloquean la descarga opcional de fuentes.

## [1.17.1] - 2026-12-28

### Añadido
- Paleta de colores corporativos, botón rápido de fecha, estimación de páginas y opción de limpiar con confirmación en el Redactor multipágina.
- Encabezado y pie de página tocables directamente en la vista previa del Redactor.

### Corregido
- Alineación más fiel al guardar textos centrados, a la derecha o justificados.
- Mejor manejo de tablas largas, direcciones web extensas y firmas restauradas en borradores.

### Cambiado
- Menú de herramientas del editor reorganizado en secciones más claras.

## [1.17.0] - 2026-12-28

### Añadido
- Nuevo Redactor multipágina (tipo documento de texto a PDF) 100 % sin conexión, con plantillas, títulos, listas, tablas, recuadros destacados, saltos de página, firma y numeración.
- Alineación izquierda, centro, derecha y justificada, además de negrita y cursiva al editar texto en una hoja.
- Aviso para guardar o descartar cambios antes de cambiar de página en «Editar hoja».

### Corregido
- Solucionado un problema que impedía descargar fuentes con Wi-Fi activo en Modo Avión.
- Añadidos equivalentes abiertos para fuentes clásicas de oficina al descargar desde Google Fonts.

### Cambiado
- La herramienta «Componer» pasa a llamarse «Editar hoja» para mayor claridad.

## [1.16.0] - 2026-12-27

### Añadido
- Guías magnéticas de margen al mover elementos dentro de una hoja.
- 10 sugerencias de fuentes populares para descargar en un toque desde Google Fonts.
- Indicadores de consumo de batería y rendimiento en los ajustes de apariencia.
- Historial de versiones integrado en «Ajustes y acerca de».

### Corregido
- Transición más fluida al pasar del lector al editor de PDF.

### Cambiado
- Etiquetas y mensajes más claros en el editor de hojas.

## [1.15.0] - 2026-12-27

### Añadido
- Formas geométricas, flechas, casillas de verificación y sellos rápidos inclinados con fecha.
- Reordenamiento táctil de páginas manteniendo pulsado y arrastrando.
- Selección múltiple en el editor para rotar, duplicar, borrar o extraer varias páginas a la vez.

### Cambiado
- Mejoras de fluidez y estabilidad al trabajar con varias capas en la misma hoja.

## [1.14.0] - 2026-12-27

### Añadido
- Modo Lote en el escáner para fotografiar varias páginas seguidas sin esperas.
- Opciones para rotar, aplicar filtro a todo el lote y repetir una sola foto en su misma posición.
- Prevención de capturas duplicadas en la autocaptura.

## [1.13.0] - 2026-12-27

### Añadido
- Botón unificado «Crear» en la biblioteca para redactar, empezar un PDF en blanco, escanear o importar archivos y fotos.
- Creación de documentos PDF en blanco en distintos tamaños, orientaciones y número de páginas.
- Edición de varias capas a la vez (texto, imágenes, firmas y resaltados) sobre una hoja.

## [1.12.0] - 2026-12-27

### Añadido
- Convertidor universal sin conexión hacia Word, presentaciones panorámicas, imágenes de alta calidad y texto plano.
- Guardado de borradores en el editor para recuperar tu trabajo si la aplicación se cierra de forma inesperada.
- Deshacer y rehacer cambios realizados sobre el contenido de la página.

## [1.11.0] - 2026-12-26

### Añadido
- Estudio directo para tocar una línea de texto en la página y reemplazarla con fuente y fondo similares.
- Descarga opcional de fuentes verificadas de Google Fonts o importación de fuentes locales.

## [1.10.0] - 2026-12-26

### Añadido
- Búsqueda instantánea por contenido dentro de los documentos escaneados (sin tildes y con salto directo a la página).
- Papelera de 30 días para recuperar documentos borrados por error.
- Respaldo completo en archivo ZIP para exportar y restaurar tu biblioteca con sus carpetas.

## [1.9.0] - 2026-12-26

### Añadido
- Base del índice local de texto para búsquedas rápidas sin internet. (Integrada en la versión 1.10.0.)

## [1.8.0] - 2026-12-26

### Añadido
- Extracción de firma limpia a partir de una fotografía en papel.
- Inserción de imágenes conservando su resolución original.
- Resaltador de varios trazos en un solo paso.

### Cambiado
- Barra inferior del visor optimizada para pantallas compactas.

## [1.7.0] - 2026-12-26

### Añadido
- Apariencia visual adaptable con efecto translúcido suave en teléfonos recientes y modo ligero en equipos modestos.
- Ajuste manual en *Ajustes → Apariencia* para elegir el nivel de efectos visuales.

## [1.6.4] - 2026-12-26

### Corregido
- Corrección de alineación al colocar texto, firma y resaltados en hojas verticales y horizontales.

## [1.6.3] - 2026-12-26

### Corregido
- Mayor estabilidad al importar lotes grandes de fotos y documentos PDF.

## [1.6.2] - 2026-12-26

### Corregido
- Mensajes de error más claros y fáciles de entender cuando un archivo está dañado o no es compatible.

## [1.6.1] - 2026-12-26

### Añadido
- Validación estricta de archivos importados y guardados para evitar documentos dañados o inseguros.
- Selección múltiple de fotos y PDFs al importar desde el teléfono.

### Cambiado
- Mejoras generales de estabilidad al compartir y abrir documentos desde otras aplicaciones.

## [1.6.0] - 2026-12-26

### Añadido
- Reconocimiento de texto (OCR) 100 % sin conexión.
- Carpetas personalizadas, renombrado de archivos y respaldo en ZIP.
- Deshacer y rehacer cambios en el editor de páginas.
- Bloqueo opcional con huella, rostro o PIN.
- Modo Libro (dos páginas por foto) y compresión de documentos pesados. (Integrada en la versión 1.6.1.)

## [1.5.0] - 2026-12-26

### Añadido
- Mejor aprovechamiento de memoria al escanear documentos largos en teléfonos modestos. (Integrada en la versión 1.6.1.)

## [1.4.0] - 2026-12-26

### Añadido
- Texto libre con corrector blanco, resaltador, marca de agua y numeración de páginas.
- Cámara a pantalla completa con acceso rápido a filtros, galería y revisión del lote.
- Impresión directa y exportación de páginas a imagen JPG.
- Apertura y recepción directa de PDFs e imágenes compartidos desde otras apps.

## [1.3.0] - 2026-12-26

### Cambiado
- Diseño más limpio centrado en el documento, abriendo directo en la biblioteca con botón flotante para escanear.
- Barra contextual única en el editor para seleccionar y organizar páginas con menos distracciones.

## [1.2.0] - 2026-12-26

### Añadido
- Deslizamiento lateral fluido entre páginas en el visor y toque simple para ocultar o mostrar los controles.
- Cuadrícula de dos columnas en el editor de PDF.

### Corregido
- Solucionado un problema por el que algunas miniaturas de PDF aparecían en blanco.

## [1.1.0] - 2026-12-26

### Añadido
- Recorte manual de cuatro esquinas con lupa y cambio de filtro por página.
- Firma manuscrita guardada en el dispositivo para estamparla en cualquier documento.
- Extracción de rangos de páginas y unión con otros archivos PDF.
- Perfiles de compresión (Alta, Equilibrada y Ligera).
- Diseño adaptado a teléfonos y tablets.

## [1.0.0] - 2026-12-26

### Añadido
- Primera versión pública de NextScan: escáner de documentos con filtros de mejora, Modo Cédula, visor con zoom y lectura nocturna/sepia, editor básico de páginas (ordenar, rotar, duplicar, eliminar y unir) y almacenamiento 100 % local.

[2.4.2]: https://github.com/sthanfv/NextScan/compare/v2.4.1...v2.4.2
[2.4.1]: https://github.com/sthanfv/NextScan/compare/v2.4.0...v2.4.1
[2.4.0]: https://github.com/sthanfv/NextScan/compare/v2.3.3...v2.4.0
[2.3.3]: https://github.com/sthanfv/NextScan/compare/v2.3.2...v2.3.3
[2.3.2]: https://github.com/sthanfv/NextScan/compare/v2.3.1...v2.3.2
[2.3.1]: https://github.com/sthanfv/NextScan/compare/v2.3.0...v2.3.1
[2.3.0]: https://github.com/sthanfv/NextScan/compare/v2.2.3...v2.3.0
[2.2.3]: https://github.com/sthanfv/NextScan/compare/v2.2.2...v2.2.3
[2.2.2]: https://github.com/sthanfv/NextScan/compare/v2.2.1...v2.2.2
[2.2.1]: https://github.com/sthanfv/NextScan/compare/v2.2.0...v2.2.1
[2.2.0]: https://github.com/sthanfv/NextScan/compare/v2.1.1...v2.2.0
[2.1.1]: https://github.com/sthanfv/NextScan/compare/v2.1.0...v2.1.1
[2.1.0]: https://github.com/sthanfv/NextScan/compare/v2.0.2...v2.1.0
[2.0.2]: https://github.com/sthanfv/NextScan/compare/v2.0.1...v2.0.2
[2.0.1]: https://github.com/sthanfv/NextScan/compare/v2.0.0...v2.0.1
[2.0.0]: https://github.com/sthanfv/NextScan/compare/v1.17.2...v2.0.0
[1.17.2]: https://github.com/sthanfv/NextScan/compare/v1.17.1...v1.17.2
[1.17.1]: https://github.com/sthanfv/NextScan/compare/v1.17.0...v1.17.1
[1.17.0]: https://github.com/sthanfv/NextScan/compare/v1.16.0...v1.17.0
[1.16.0]: https://github.com/sthanfv/NextScan/compare/v1.15.0...v1.16.0
[1.15.0]: https://github.com/sthanfv/NextScan/compare/v1.14.0...v1.15.0
[1.14.0]: https://github.com/sthanfv/NextScan/compare/v1.13.0...v1.14.0
[1.13.0]: https://github.com/sthanfv/NextScan/compare/v1.12.0...v1.13.0
[1.12.0]: https://github.com/sthanfv/NextScan/compare/v1.11.0...v1.12.0
[1.11.0]: https://github.com/sthanfv/NextScan/compare/v1.10.0...v1.11.0
[1.10.0]: https://github.com/sthanfv/NextScan/compare/v1.8.0...v1.10.0
[1.9.0]: https://github.com/sthanfv/NextScan/commit/c9640c3
[1.8.0]: https://github.com/sthanfv/NextScan/compare/v1.7.0...v1.8.0
[1.7.0]: https://github.com/sthanfv/NextScan/compare/v1.6.4...v1.7.0
[1.6.4]: https://github.com/sthanfv/NextScan/compare/v1.6.3...v1.6.4
[2.7.3]: https://github.com/sthanfv/NextScan/compare/v2.7.2...v2.7.3
[2.7.2]: https://github.com/sthanfv/NextScan/compare/v2.7.1...v2.7.2
[2.7.1]: https://github.com/sthanfv/NextScan/compare/v2.7.0...v2.7.1
[2.7.0]: https://github.com/sthanfv/NextScan/compare/v2.6.7...v2.7.0
[2.6.7]: https://github.com/sthanfv/NextScan/compare/v2.6.6...v2.6.7
[2.6.6]: https://github.com/sthanfv/NextScan/compare/v2.6.5...v2.6.6
[2.6.5]: https://github.com/sthanfv/NextScan/compare/v2.6.4...v2.6.5
[2.6.4]: https://github.com/sthanfv/NextScan/compare/v2.6.3...v2.6.4
[2.6.3]: https://github.com/sthanfv/NextScan/compare/v2.6.2...v2.6.3
[2.6.2]: https://github.com/sthanfv/NextScan/compare/v2.6.1...v2.6.2
[2.6.1]: https://github.com/sthanfv/NextScan/compare/v2.6.0...v2.6.1
[2.6.0]: https://github.com/sthanfv/NextScan/compare/v2.5.1...v2.6.0
[2.5.1]: https://github.com/sthanfv/NextScan/compare/v2.5.0...v2.5.1
[2.5.0]: https://github.com/sthanfv/NextScan/compare/v2.4.2...v2.5.0
[1.6.3]: https://github.com/sthanfv/NextScan/compare/v1.6.2...v1.6.3
[1.6.2]: https://github.com/sthanfv/NextScan/compare/v1.6.1...v1.6.2
[1.6.1]: https://github.com/sthanfv/NextScan/compare/v1.4.0...v1.6.1
[1.6.0]: https://github.com/sthanfv/NextScan/commit/1ea242e
[1.5.0]: https://github.com/sthanfv/NextScan/commit/1ea242e
[1.4.0]: https://github.com/sthanfv/NextScan/compare/v1.3.0...v1.4.0
[1.3.0]: https://github.com/sthanfv/NextScan/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/sthanfv/NextScan/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/sthanfv/NextScan/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/sthanfv/NextScan/releases/tag/v1.0.0
