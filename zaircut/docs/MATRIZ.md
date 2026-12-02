# Matriz de cobertura de ZairCut

Referencia: **Filmora para móvil** (Android `com.wondershare.filmorago`, título en Google Play "Filmora: AI Video Editor&Maker"). No se mezclan funciones de Filmora para Windows/Mac, FilmoraHD (`com.wondershare.filmora`) ni Filmora Lite (`com.wondershare.filmorago.ai`).

## Cómo se verificaron las fuentes

Desde este entorno de desarrollo el acceso directo a `filmora.wondershare.com`, `support.wondershare.com` y `play.google.com` estaba bloqueado por la red. Las fuentes se comprobaron mediante resultados de búsqueda que muestran fragmentos de esas páginas oficiales: se confirmó que cada URL existe y el texto visible, pero no se leyó la página completa. Abreviaturas:

- **GM** = `https://filmora.wondershare.com/guide-mobile/<página>.html` (guía oficial de Filmora para móvil, común a Android e iOS salvo que se indique).
- **GP** = ficha de Google Play de `com.wondershare.filmorago`.
- **CR** = `https://support.wondershare.com/how-tos/filmora-for-mobile/consumption-rules-for-filmora-mobile.html` (consumo de créditos en móvil).

**Plataforma documentada**: *A+i* = guía móvil común (Android e iOS); *A* = Android explícito (ficha de Google Play o guía que lo nombra); *i* = solo iOS; *Esc.* = solo escritorio; *NV* = no verificado; *Propia* = mejora solicitada para ZairCut, no atribuida a Filmora.

**Estado en ZairCut**:
- ✅ **Probado en emulador**: implementado y cubierto por una prueba instrumentada que pasa en CI (Android 14, x86_64).
- 🧪 **Probado en el núcleo**: lógica cubierta por pruebas JVM; la integración en la app compila pero no tiene prueba automática en dispositivo.
- 🟡 **Implementado, sin prueba automática**: compila y está conectado a la interfaz; requiere comprobación manual en el teléfono.
- 🔑 **Requiere servicio externo**: cliente implementado, no probado porque no hay clave del proveedor.
- 🟠 **Parcial**: lo que falta se indica.
- ⛔ **No implementado**: con el motivo.

Ninguna función se ha probado todavía en un Galaxy S24 Ultra real: todas las pruebas en dispositivo son de emulador (ver `PRUEBAS.md`).

---

## 2. Interfaz

| Función | Fuente | Plat. | Implementación en ZairCut | Local/Red | Proveedor | Costo | Estado | Prueba de aceptación |
|---|---|---|---|---|---|---|---|---|
| Inicio con nuevo proyecto | GM get-started | A+i | `HomeScreen`: «Nuevo proyecto» abre la galería; el formato se toma del primer video; «Más opciones» para nombre, formato, archivos o proyecto vacío | Local | — | — | ✅ | `UiFlowTest`: elegir 2 videos en el selector de fotos → se abre el editor |
| Proyectos recientes y borradores | GM manage-projects | A+i | Tarjetas con miniatura, fecha, duración, formato; sección Borradores | Local | — | — | 🟡 | Ver tarjeta tras guardar; proyecto vacío aparece en Borradores |
| Plantillas | GM instant-mode | A+i | Pestaña Plantillas con 14 plantillas propias por categoría + propias del usuario | Local | — | — | 🧪 | Aplicar "Producto" con 2 medios → 4 tomas 4:5 |
| Biblioteca de recursos | GM music, effect, stickers | A+i | Pestaña Recursos: música, sonidos, filtros, efectos, transiciones, stickers, textos, fuentes, LUT; búsqueda y favoritos | Local | — | — | 🟡 | Generar 3 pistas, marcar favorita, filtrar |
| Herramientas de IA | GM ai-* | A+i | Pestaña IA con estado local/nube por módulo | Local/Red | Varios | Según proveedor | 🟡 | Ver módulos y su estado de configuración |
| Ajustes | — | NV | Idioma, tema, texto grande, calidad de vista previa, autoguardado, exportación por defecto | Local | — | — | 🟡 | Cambiar a inglés y tema claro sin reiniciar |
| Cuenta y nube | GM backup-to-cloud | A+i | Sin cuenta obligatoria; copia en WebDAV propio y paquetes `.zcpkg` | Red opcional | Servidor del usuario | — | 🟡 | Subir y restaurar un paquete en Nextcloud |
| Editor con vista previa, transporte, línea de tiempo y herramientas contextuales | GM basic-editing | A+i | `EditorScreen`: vista previa CompositionPlayer, transporte, línea de tiempo multipista; barra inferior por categorías en dos niveles (`Toolbar.kt`) y, con un clip seleccionado, sus herramientas agrupadas (Dividir, Velocidad, Cortar, Audio, Color, Imagen, Animar, IA, Borrar) | Local | — | — | ✅ Editar → Velocidad → Dividir → Exportar (`UiFlowTest`); motor de vista previa ✅ (`l_`, `n_`, `o_`); el resto de paneles 🟡 | Seleccionar texto → herramientas de texto |
| Botones con nombre, texto grande | — | Propia | `BarButton` icono+nombre, área de 68 dp, opción "Texto grande" | Local | — | — | 🟡 | Revisión visual en el S24 |
| Paneles sin tapar el video | — | Propia | Los paneles ocupan la parte inferior; la vista previa sigue visible | Local | — | — | 🟡 | Ajustar brillo viendo el video |
| Búsqueda de herramientas con explicaciones | — | Propia | Lupa del editor: busca en ES/EN, muestra descripción y requisito de selección | Local | — | — | 🟡 | Buscar "máscara" |
| Gestión de almacenamiento y descargas | — | Propia | Ajustes → Almacenamiento: espacio, caché, modelos Vosk y de traducción, biblioteca | Local | — | — | 🟡 | Vaciar caché sin perder proyectos |
| Español e inglés | — | Propia | Textos en código ES/EN (`t()`), `locales_config` | Local | — | — | 🟡 | Cambiar idioma |
| Vertical, horizontal y tableta | — | Propia | Diseño de una columna en vertical y dos columnas en horizontal/tableta; rejillas adaptables | Local | — | — | 🟡 | Girar el teléfono en el editor |
| Tema oscuro y claro | — | Propia | `ZairCutTheme` | Local | — | — | 🟡 | Cambiar tema |

## 3. Importación, cámara y proyectos

| Función | Fuente | Plat. | Implementación | Local/Red | Proveedor | Costo | Estado | Prueba de aceptación |
|---|---|---|---|---|---|---|---|---|
| Importar desde galería (selección múltiple) | GM import-media-files | A+i | Selector de fotos de Android, hasta 50, desde el inicio y desde el botón + de la línea de tiempo | Local | — | — | ✅ (2 videos desde el inicio) | `UiFlowTest` |
| Carpetas y selector de archivos | GM import-media-files | A+i | `OpenMultipleDocuments` con permiso persistente | Local | — | — | ✅ (importación de archivos) | `m_fullWorkflow…` importa 7 archivos |
| Nube configurada | GM backup-to-cloud | A+i | Proveedores de documentos de Android (Drive, OneDrive…) y WebDAV propio | Red | Del usuario | — | 🟡 | Importar un video desde Drive |
| Biblioteca con licencias | GM music | A+i | Música y sonidos generados en el dispositivo (licencia propia registrada); importaciones registradas como "archivo del usuario" | Local | — | — | 🧪 | Generar música, ver licencia en la ficha |
| Vista previa y organización de medios | — | NV | Miniaturas en la línea de tiempo; biblioteca con búsqueda | Local | — | — | 🟡 | — |
| Cámara foto/video, frontal/trasera, relación de aspecto | GM use-camera | A+i | CameraX: foto o video FHD, cambio de cámara, 16:9/4:3 | Local | — | — | 🟡 | Grabar 5 s y usar en un proyecto |
| Filtros, stickers y retoque en cámara | GM use-camera (contenido no leído) | NV | Filtro en vivo (RenderEffect) guardado como filtro del clip; sticker emoji; retoque de piel aplicado en el editor | Local | — | — | 🟠 El retoque no se ve en vivo, se aplica después | Grabar con filtro Sepia → el clip tiene el filtro |
| Voz en off | GM record-voice-over | A+i | Grabación AAC 48 kHz en el cursor con medidor de nivel; papel "voz" | Local | — | — | 🟡 | Grabar 3 s y oírla en el sitio |
| Crear, abrir, renombrar, duplicar, ordenar, eliminar proyectos | GM manage-projects | A+i | `ProjectStore` + menú de tarjeta; orden por fecha, nombre, creación, duración | Local | — | — | ✅ crear/guardar/abrir | `m_fullWorkflow…` |
| Miniatura, fecha y duración | GM manage-projects | A+i | Portada elegida o primer fotograma | Local | — | — | 🟡 | — |
| Guardado automático y manual | — | NV | Autoguardado cada 10–60 s, guardado atómico con copia `.bak`, guardado al salir | Local | — | — | ✅ | `m_fullWorkflow…` |
| Recuperación tras cierre inesperado | — | NV | Marca `.open` + `autosave.json`; diálogo "Recuperar cambios" | Local | — | — | ✅ | `m_fullWorkflow…` recupera el autoguardado |
| Detectar originales movidos o borrados | — | NV | Comprobación al abrir; búsqueda automática por nombre/tamaño/duración o elegir a mano | Local | — | — | ✅ detección | `b_missingMediaDetected` |
| Respaldo y restauración en nube configurable | GM backup-to-cloud | A+i (Filmora usa su nube) | Paquete `.zcpkg` con medios; WebDAV propio; o guardar en Drive con el selector | Red opcional | Del usuario | — | 🧪 paquete | Pruebas `packageRoundTrip…` y `packageRejectsZipSlip` |
| Conversión de proyectos (escritorio/nube, CapCut) | GM import-media-files: "Project Conversion" (borradores de CapCut elegidos en el escritorio y llevados por la nube de Wondershare); support "open-destktop-project-in-filmora-mobile" (`.wfpbundle`) | A+i, requiere escritorio y nube de Wondershare | No se importan formatos propietarios: no son públicos y la conversión no se ha implementado ni probado. Se admiten SRT/VTT, LUT `.cube` y `.zcpkg` | — | — | — | ⛔ Bloqueado: formatos propietarios no documentados | La app lo explica en Ajustes → Cuenta y nube |

## 4. Línea de tiempo

| Función | Fuente | Plat. | Implementación | Local | Estado | Prueba de aceptación |
|---|---|---|---|---|---|---|
| Pistas independientes de video, imagen, audio, texto, stickers y efectos | GM track-switching | A+i | Tipos de pista MAIN, OVERLAY, AUDIO, TEXT, STICKER, EFFECT | Local | ✅ | `m_fullWorkflow…` (≥2 superposiciones, ≥2 audio, texto, sticker, efecto) |
| Zoom temporal y desplazamiento | — | NV | Pellizco (4–2400 px/s), arrastre con cursor central e inercia al soltar; mientras se arrastra se muestra el fotograma de la miniatura | Local | ✅ arrastre (`UiFlowTest`); pellizco 🟡 | — |
| Arrastre y colocación precisa | — | NV | Mantener pulsado y arrastrar; imán a bordes, cursor y marcadores | Local | 🧪 | `moveBetweenMainAndOverlay` |
| Recortar extremos | GM basic-editing | A+i | Asas en el clip seleccionado; límites del original | Local | 🧪 | `trimMainRipplesOtherTracks`, `trimCannotExceedSourceLength` |
| Dividir | GM basic-editing | A+i | Dividir en el cursor (respeta velocidad, inversión, keyframes, palabras) | Local | 🧪 | `splitKeepsTotalDuration…`, `splitWithSpeed…`, `keyframesAreSplit…` |
| Eliminar fragmentos intermedios | — | NV | "Quitar tramo" | Local | 🧪 | `deleteRangeRemovesMiddle` |
| Unir y reordenar | GM adjust-clip-sequence | A+i | Pista principal magnética; reordenar arrastrando | Local | 🧪 | `duplicateRepeatReorder` |
| Duplicar y reemplazar | GM duplicate-video, replace-video | A+i | Duplicar; reemplazar conservando efectos | Local | 🧪 | `duplicateRepeatReorder`; reemplazo cubierto por invariantes |
| Duraciones individuales y por lotes | — | NV | Panel Duración + "aplicar a todos" | Local | 🧪 | `batchDuration` |
| Mover entre principal y superposición | GM track-switching | A+i | "Cambiar de pista" y arrastre vertical | Local | 🧪 | `moveBetweenMainAndOverlay` |
| Picture-in-Picture y varias capas | GP / GM (sin página dedicada) | A | Superposiciones ilimitadas, orden por pista | Local | ✅ | `j_compositorOrder`, `m_fullWorkflow…` |
| Volumen y opacidad por clip | GM adjust-clip-volume | A+i | Panel Volumen (con fundidos) y Opacidad | Local | ✅ (opacidad en flujo completo) | `m_fullWorkflow…` |
| Congelar fotograma | GM add-freeze | A+i | 3 s por defecto, extrae el fotograma exacto | Local | 🧪 | `freezeFrameInsertsImage…` |
| Reproducción inversa | GM reverse-video | A+i | Copia invertida de video y audio | Local | ✅ | `c_reverseDenoiseBeats` |
| Repetir fragmentos | — | NV | Repetir N veces | Local | 🧪 | `duplicateRepeatReorder` |
| Aperturas y cierres | — | NV | Tarjeta de color + título animado al inicio o final | Local | 🟡 | — |
| Portada y miniatura | GM filmora-dolby-livephoto-guide (portada de Live Photo, iOS) | i (portada); NV en Android | Portada por fotograma o imagen; opción de insertarla al inicio | Local | 🟡 | — |
| Deshacer y rehacer | — | NV | Historial de 200 pasos | Local | 🧪 | `historyUndoRedo` |
| Pistas sincronizadas al cambiar duraciones | — | NV | Desplazamiento de las demás pistas tras ediciones en la principal | Local | 🧪 | `trimMainRipplesOtherTracks`, 300 ediciones aleatorias en `manyRandomOpsKeepInvariants` |
| Cambios conservados al reabrir | — | NV | JSON versionado | Local | ✅ | `m_fullWorkflow…` compara el proyecto reabierto |

## 5. Lienzo y composición

| Función | Fuente | Plat. | Implementación | Local | Estado | Prueba |
|---|---|---|---|---|---|---|
| Escala, posición, rotación, recorte, encuadre | GM crop-video, rotate-video | A+i | Gestos en vista previa, panel Transformar, panel Recortar con proporciones | Local | ✅ escala/rotación | `m_fullWorkflow…` |
| 9:16, 16:9, 1:1, 4:5 y personalizadas | GM crop-video ("Format") | A+i | 7 formatos + personalizado | Local | ✅ | Pruebas con 9:16, 16:9 y 1:1 |
| Fondo de color, imagen o desenfocado | NV en móvil | NV | Shader de clip: color, imagen o desenfoque del propio clip | Local | 🟡 | — |
| Opacidad | GM (PiP) | A+i | — | Local | ✅ | `m_fullWorkflow…` |
| Modos de mezcla | NV | NV | 12 modos para textos, stickers e imágenes superpuestas; video superpuesto solo normal | Local | 🟠 limitación de Media3 (compositor con mezcla alfa fija) | — |
| Máscaras prediseñadas, tamaño, posición, orientación, inversión, suavizado | GM add-mask | A+i | Rectángulo, círculo, lineal, espejo, corazón, estrella; todos los parámetros con keyframes | Local | ✅ (elipse con suavizado) | `m_fullWorkflow…` |
| Máscaras dibujadas a mano | — | Propia | Pincel con borrado | Local | 🟡 | — |
| Mosaico y desenfoque localizado | NV | NV | Hasta 2 zonas por clip, rectangulares u ovaladas, con seguimiento | Local | 🟡 | — |
| Chroma key con selección de color e intensidad | GM green-screen | A+i | CbCr, intensidad, suavizado, eliminación de reflejo, cuentagotas | Local | ✅ | `m_fullWorkflow…` |
| Recorte inteligente de personas | GM smart-cutout, ai-portrait | A+i | ML Kit Selfie Segmentation, máscara por fotograma | Local | ✅ ejecución en dispositivo | `d_segmentationAndFacesRunOnDevice` |
| Recorte de objetos (no personas) | GM smart-cutout ("Customized Cutout") | A+i | Pincel de máscara | Local | 🟠 sin segmentación automática de objetos | — |
| Eliminación y sustitución del fondo | GM smart-cutout, ai-portrait | A+i | Recorte + fondo en la pista principal; chroma | Local | 🟡 | — |
| Seguimiento de movimiento para textos, stickers y efectos | GM motion-tracking, text-tracking | A+i | Lucas-Kanade piramidal; vínculo con desplazamiento; escala/rotación opcionales | Local | 🧪 | `lkTrackerFollowsMovingPatch` |
| Revisar y corregir el seguimiento | — | NV | "Corregir aquí" con interpolación local | Local | 🧪 | `trackCorrection` |
| Barra de progreso personalizable | GM add-track-progress | A+i | 4 estilos, puntos con nombre, colores, tamaño, posición | Local | ✅ | `m_fullWorkflow…` (puntos P1–P4) |

## 6. Velocidad y animaciones

| Función | Fuente | Plat. | Implementación | Estado | Prueba |
|---|---|---|---|---|---|
| Velocidad uniforme, cámara lenta y rápida | GM speed-up-video | A+i | 0,1×–100× con conservación de tono opcional (`EditedMediaItem.setSpeed`) | ✅ | `m_fullWorkflow…` (2×) |
| Curvas de velocidad y preajustes | GM speed-up-video ("Curve" con 5 preajustes) | A+i | 7 preajustes propios + editor de puntos | ✅ | `m_fullWorkflow…` (curva 0,5×→2×), `speedCurveDurationMatchesSteps` |
| Puntos de curva editables | GM speed-up-video | A+i | Tocar añade, arrastrar mueve, mantener borra | 🟡 | — |
| Keyframes de posición, escala, rotación, opacidad | GM add-keyframe | A+i | Más color, máscara, intensidad de efectos y volumen | ✅ | `k_keyframeTimestamps` |
| Interpolación configurable | — | NV | Lineal, suave, entrada/salida, mantener, rebote, elástica, retroceso | 🧪 | `keyframeInterpolation` |
| Animaciones de entrada, salida y continuidad | GM (text, stickers) | A+i | 12 de entrada, 9 de salida, 7 continuas | 🧪 | `animationsAffectOpacity` |
| Animación igual en vista previa y exportación | — | Propia | Misma composición y shaders; búsquedas preparando la composición en la posición (`seekTo` de Media3 no dibuja en las pruebas) | ✅ | `k_keyframeTimestamps` (exportación), `l_previewMatchesExport` (vista previa: fotogramas con su tiempo exacto), `o_previewSeekDiagnostics` (búsquedas) |

## 7. Color y retoque

| Función | Fuente | Plat. | Implementación | Estado | Prueba |
|---|---|---|---|---|---|
| Brillo, exposición, contraste, saturación, intensidad, temperatura, luces y sombras, HSL | GM filter / adjust | A+i | LUT 3D horneada con la fórmula probada en el núcleo | ✅ | `colorIdentityAndLut`, `m_fullWorkflow…` |
| Corrección automática con intensidad | NV | NV | Estadísticas del fotograma → ajustes graduables | 🧪 | `autoCorrectBrightensDarkImage` |
| Preajustes reutilizables | NV | NV | Guardar/aplicar preajuste | 🟡 | — |
| Aplicar ajustes a varios clips | NV | NV | "Ajustar" y "Filtros" generales | 🟡 | — |
| Transferir paleta desde imagen | NV | NV | Reinhard en Lab → LUT `.cube` del proyecto | 🧪 | `paletteTransferMovesMean` |
| Filtros por categorías | GM filter | A+i | 28 filtros propios en 8 categorías + LUT `.cube` | ✅ | `m_fullWorkflow…`, `catalogsAreConsistent` |
| Comparación antes/después | NV | NV | Interruptor "Ajustes activos" y "Escuchar original/limpio" | 🟡 | — |
| Suavizado de piel, blanqueamiento dental, ojos, rostro, nariz, boca, cejas | NV (AI Portrait trata recorte) | NV | Rostro con ML Kit; filtros y deformaciones en el shader | 🟠 Nariz y cejas por posición estimada (sin malla facial) | `d_…` comprueba la detección en dispositivo |
| Ajustes graduables y desactivables, sin saltos entre fotogramas | — | Propia | Rostro interpolado entre muestras; LUT continua | 🟡 | — |

## 8. Efectos, stickers y plantillas

| Función | Fuente | Plat. | Implementación | Estado | Prueba |
|---|---|---|---|---|---|
| Transiciones con duración | GM add-transitions | A+i | 19 propias, aplicar a todos los cortes | ✅ | `m_fullWorkflow…` (fundido a negro) |
| Efectos visuales | GM effect | A+i | 30 propios en 7 categorías, hasta 4 por clip, pista de efectos | ✅ | `m_fullWorkflow…` (viñeta en pista de efectos) |
| Stickers estáticos y animados | GM stickers | A+i | 20 formas (8 animadas) + 60 emojis + imagen propia | ✅ | `m_fullWorkflow…` (🔥) |
| Títulos, fondos, introducciones y cierres | GM text | A+i | 15 plantillas de texto; aperturas/cierres | ✅ título | `m_fullWorkflow…` comprueba píxeles del título |
| Duración, posición, tamaño, intensidad | — | — | — | 🟡 | — |
| Categorías, búsqueda, vista previa, favoritos, descargas | GM stickers ("searchable") | A+i | Recursos con búsqueda y favoritos; muestra de color en filtros | 🟡 | — |
| Recursos propios o licenciados con condiciones registradas | — | Propia | Todo propio; licencia guardada por recurso | 🧪 | — |
| Edición rápida con plantillas / Instant Mode | GM instant-mode | A+i | Elegir plantilla → medios → proyecto editable con música propia | 🧪 | `templateApplyAndSaveAsTemplate` |
| Categorías reels, shorts, historias, gaming, viajes, presentaciones, anuncios | — | Propia | 14 plantillas en esas 7 categorías | 🧪 | Igual |
| AI Show | support how-to-use-ai-show-in-mobile | A+i, créditos | Transformación con estilo vía fal.ai o servicio propio; resultado insertable | 🔑 | — |
| Guardar plantillas propias | — | Propia | Desde el editor | 🧪 | `templateApplyAndSaveAsTemplate` |

## 9. Audio y voz

| Función | Fuente | Plat. | Implementación | Local/Red | Estado | Prueba |
|---|---|---|---|---|---|---|
| Importar música y sonidos | GM music | A+i | Archivos de audio o audio de un video | Local | ✅ | `m_fullWorkflow…` |
| Biblioteca licenciada | GM music | A+i | Generada en el dispositivo (propia) | Local | 🧪 | `musicAndSfxGenerators` |
| Grabar voz en off | GM record-voice-over | A+i | — | Local | 🟡 | — |
| Extraer audio | GM extract-audio | A+i | — | Local | 🧪 | `extractAudioMutesVideo` |
| Dividir, recortar, mover, duplicar, eliminar, silenciar, volumen | GM adjust-clip-volume | A+i | — | Local | 🧪 | Invariantes |
| Entradas y salidas graduales | GM adjust-clip-volume | A+i | — | Local | ✅ | `m_fullWorkflow…` (fundidos de música) |
| Mezcla multipista | — | NV | Mezclador de Media3 | Local | ✅ | `m_fullWorkflow…` (audio presente) |
| Estirar conservando el tono | — | NV | `EditedMediaItem.setSpeed` con `SpeedParameters(…, conservarTono)` de Media3 1.11 | Local | ✅ ejecución (tono no medido) | Velocidad 2× en flujo completo |
| Detectar pulsos, marcadores corregibles | GM ai-beats | A+i | Pulso, compás, batería, melodía, picos; añadir/quitar | Local | ✅ | `c_reverseDenoiseBeats` (120 BPM), `beatDetectorFindsTempo` |
| Reducir ruido | support how-to-use-ai-denoise-in-mobile | A+i | Puerta espectral | Local | ✅ | `c_…`, `noiseReductionImprovesSnr` |
| Cambiar la voz y efectos | GM record-voice-over | A+i | 10 preajustes + tono libre | Local | 🟡 | — |
| Texto a voz (idioma, voz, escucha previa, inserción) | GM text-to-speech | A+i, créditos en Filmora | Motor del sistema | Local | 🟡 (depende de voces instaladas) | — |
| Clonación de voz propia o autorizada (muestra, vista previa, gestión, eliminación) | GM ai-voice-cloning | A+i, 100 créditos | ElevenLabs con confirmación de autorización | Red | 🔑 | — |
| Ecualizador, normalización, limitador | — | Propia | EQ de 10 bandas, −14 LUFS, techo −1 dB | Local | 🧪 | `loudnessNormalization` |
| Reducción automática de música bajo la voz | — | Propia | Actividad de voz por RMS + envolvente | Local | ✅ ejecución | `m_fullWorkflow…`, `duckingEnvelopeDropsDuringVoice` |

## 10. Texto, subtítulos y habla

| Función | Fuente | Plat. | Implementación | Local/Red | Estado | Prueba |
|---|---|---|---|---|---|---|
| Tipografía, tamaño, color, borde, fondo, sombra, espaciado, alineación, posición, opacidad | GM text | A+i | Panel Estilo; fuentes del sistema e importadas | Local | ✅ dibujo | `m_fullWorkflow…` |
| Plantillas y animaciones de texto | GM text | A+i | 15 plantillas | Local | 🟡 | — |
| Seguimiento sobre objetos | GM text-tracking | A+i | — | Local | 🧪 | `lkTracker…` |
| Transcripción y subtítulos automáticos | GM ai-captions, speech-to-text | A+i, 1–2 créditos/min | Vosk local, ES/EN | Local (descarga de modelo) | ✅ | `e_transcriptionSpanish` |
| Edición manual de texto y tiempos | GM ai-captions ("Batch Edit") | A+i | Editar texto; mover y recortar en la línea de tiempo | Local | 🟡 | — |
| Estilos dinámicos palabra por palabra | GP ("word-by-word") | A | Resaltado, palabra a palabra, karaoke, salto | Local | 🟡 | — |
| Subtítulos bilingües | GM ai-captions | A+i | ML Kit Translation | Local (descarga de modelo) | 🧪 (unión por tiempos) | — |
| Importar/exportar SRT y VTT | — | Propia | — | Local | ✅ importación | `srtAndVttRoundTrip`, `m_fullWorkflow…` |
| Detección de hablantes con estilo y posición | GM speaker-detection | A (explícito) | Vosk spk + posición/color por hablante | Local | 🟡 | — |
| AI Highlight (distinto del montaje de escenas) | GM ai-highlight | A+i | Palabras clave locales; marcar a mano | Local | 🧪 | `keywordsAndEmoji` |
| AI Emoji con tamaño, ubicación y duración | GM ai-emoji | A+i | Diccionario ES/EN | Local | 🧪 | `keywordsAndEmoji` |
| AI Camera (reencuadre, zoom, movimientos suaves o instantáneos editables) | GM ai-camera | A+i | Rostros ML Kit → keyframes | Local | 🧪 | `reframeKeepsSubjectCentered…` |
| Edit Speech (corregir texto y regenerar el habla, comprobar sincronía) | GM edit-speech | A (explícito) | Diferencias por palabra → TTS en el hueco, silencia el original, ajusta velocidad | Local / Red (voz clonada) | 🧪 diferencias | `speechDiffFindsReplacedWords` |
| Corregir subtítulo ≠ reemplazar voz | — | Propia | Operaciones separadas | Local | 🟡 | — |

## 11. Inteligencia artificial

| Módulo | Fuente | Plat. | Implementación en ZairCut | Local/Red | Modelo / proveedor | Costo | Estado | Prueba |
|---|---|---|---|---|---|---|---|---|
| A. AI Auto Cut (formato, ambiente, foco, transiciones, música, narración, subtítulos, storyboard revisable) | GM ai-auto-cut | A+i | Análisis local + planificación + storyboard editable | Local | ML Kit rostros | Gratis | 🧪 | `autoCutPlansToTarget` |
| B. AI Reel Maker | Páginas de marketing (sin guía) | NV | Mismo módulo, sincronizado con la música generada | Local | — | Gratis | 🧪 | Igual |
| C. AI Beats | GM ai-beats | A+i | — | Local | — | Gratis | ✅ | `c_…` |
| D. AI Music (ambiente, tema, duración, variantes) | GM ai-music | A+i | Local: generador procedural (no es IA). Nube: ElevenLabs Music | Local / Red | ElevenLabs | Créditos | 🧪 local / 🔑 nube | `musicAndSfxGenerators` |
| E. AI Sound Effects (describir, escuchar, regenerar, insertar) | GM ai-audio | A+i | Local por recetas; nube ElevenLabs | Local / Red | ElevenLabs | Créditos | 🧪 local / 🔑 nube | Igual |
| F. Texto a video | GM ai-text-to-video | A+i, 15 créditos | Veo o fal.ai | Red | Gemini API / fal.ai | Por segundo | 🔑 | — |
| G. Imagen a video (inspiración, mezcla, transformación, retrato) | GM image-to-video (mezcla solo iOS) | A+i | Modos como instrucción al modelo | Red | Gemini API / fal.ai | Por segundo | 🔑 | — |
| H. Historia a video | GP ("Story to Video") | A | Escenas revisables → guion gráfico editable local con voz; generación por escena con F | Local / Red | — | — | 🟡 local | — |
| I. Video publicitario | GP ("Marketing Video") | A | Plantillas de anuncio locales con la imagen; animación opcional con G | Local / Red | — | — | 🧪 plantillas | — |
| J. Video a video (VideoGen: sustituir, añadir, transformar) | GM filmora-videogen | A+i | Modelo configurable en fal.ai | Red | fal.ai | Según modelo | 🔑 | — |
| K. AI Remover (pincel, reconstrucción, coherencia temporal) | GM ai-remover | A+i, 3 créditos | Local: mediana temporal + difusión, seguimiento opcional; nube opcional | Local / Red | — / fal.ai | Gratis / pago | 🧪 reconstrucción | `inpaintFillsHole` |
| L. Smart Cutout / AI Portrait | GM smart-cutout, ai-portrait | A+i | ML Kit Selfie Segmentation | Local | Incluido | Gratis | ✅ | `d_…` |
| M. AI Enhancer (mejora, aumento de resolución, interpolación) | GM ai-enhancer | A+i | Local: mejora e interpolación por flujo óptico; nube: escalado | Local / Red | — / fal.ai | Gratis / pago | 🟠 escalado solo en la nube | — |
| Veo | GM veo-3-filmora-mobile (estado contradictorio en 2026) | A+i, 200 créditos | Se usa Veo con la clave del usuario, no la integración de Filmora | Red | Gemini API | Por segundo | 🔑 | — |
| Parámetros, progreso, errores, cancelación, comparar, regenerar, descargar, insertar | — | Propia | Diálogo de tarea con progreso y cancelación; resultado guardado en Recursos; inserción al volver al editor | — | — | — | 🟡 | — |

## 12. Exportación

| Función | Fuente | Plat. | Implementación | Estado | Prueba |
|---|---|---|---|---|---|
| Resolución y FPS compatibles | GM save-and-share | A+i | 480p–4K, 24–60 FPS; comprobación con `MediaCodecList` | ✅ | `h_sixtyFpsAndOrientation`, `m_…` (720×1280) |
| Galería o carpeta elegida | GM save-and-share | A+i | MediaStore `Movies/ZairCut` o carpeta SAF | ✅ galería | Todas las exportaciones de prueba |
| Vista previa del resultado y compartir | GM save-and-share | A+i | Ver y compartir con Android | 🟡 | — |
| Aceleración por hardware | GM save-and-share ("GPU Decode") | A+i | Codificadores de hardware vía Media3 con alternativa | 🟡 (el emulador usa codificador software) | — |
| Modo estable | GM save-and-share ("Stable Export") | A+i | Desactiva codificación vertical y deja la selección conservadora | 🟡 | — |
| Marca de agua o logotipo propios opcionales | GM save-and-share | A+i (Filmora la impone en la prueba) | Opcional; ninguna obligatoria | 🟡 | — |
| Progreso real, tiempo estimado, cancelación | — | NV | `Transformer.getProgress`, ETA, cancelar | 🟡 | — |
| Espacio insuficiente | — | NV | Estimación ×1,5 + 100 MB antes de empezar | ✅ | `a_lowStorageIsDetected` |
| Proyecto intacto ante errores | — | NV | La exportación nunca escribe el proyecto | ✅ | `a_…` |
| Conserva recortes, capas, máscaras, color, efectos, textos, subtítulos, velocidades y mezcla | — | — | Misma composición que la vista previa | ✅ | `m_fullWorkflow…` + verificación con ffprobe/ffmpeg en CI |
| Orientación, duración y sincronización | — | — | Verificación automática al terminar | ✅ | `m_…`, `h_…` |

## 13. Mejoras adicionales solicitadas (propias de ZairCut)

| Requisito | Implementación | Estado |
|---|---|---|
| Uso local sin cuenta | No hay inicio de sesión | ✅ |
| Sin anuncios ni marca de agua obligatoria | No hay SDK de anuncios; marca solo si el usuario la configura | ✅ |
| Interfaz vertical, horizontal y tableta | Diseños adaptables | 🟡 |
| Tema oscuro y claro | — | 🟡 |
| Hasta 4K y 60 FPS según dispositivo | Opciones + comprobación del codificador | 🟠 60 FPS probado en emulador; 4K solo en el S24 (pendiente de prueba real) |
| Control de bitrate y estimación de tamaño | — | 🧪 `exportMath` |
| H.264 y H.265 según compatibilidad | Detección de codificador HEVC | 🟡 |
| Exportar solo audio | M4A | ✅ `i_audioOnlyGifFrame` |
| SRT y VTT | — | ✅ |
| Fuentes propias y LUT | `.ttf/.otf`, `.cube` | 🧪 parseo de LUT |
| Ecualizador, normalización, limitador | — | 🧪 |
| Reducción de música bajo la voz | — | ✅ |
| Máscaras a mano | — | 🟡 |
| Estabilización | — | 🧪 `stabilizerReducesJitter` |
| Exportar fotogramas y GIF | PNG y GIF propio | ✅ `i_…`, `gifIsDecodable` |
| Guardar plantillas propias | — | 🧪 |
| Empaquetar proyectos con medios | `.zcpkg` | 🧪 |
| HDR: conservar o convertir a SDR comprobado | Conversión a SDR por OpenGL siempre que haya HDR | 🟠 Conservar HDR no está implementado (los shaders propios trabajan en SDR); la conversión no se ha probado con material HDR real porque el emulador no lo genera |
| Dolby Vision y Live Photo | Documentados por Filmora solo para iOS | ⛔ No se atribuyen a Android ni se implementan |

## 14. Robustez (pruebas pedidas en el apartado 15)

| Caso | Implementación | Estado | Prueba |
|---|---|---|---|
| Permisos de archivos, cámara y micrófono pedidos al usarlos | Cámara y micrófono al abrir la cámara o la voz en off; lectura de medios al buscar originales movidos; notificaciones al exportar | ✅ cámara y micrófono; 🟡 el resto | `PermissionTest` (aparte, app instalada sin permisos) |
| Permiso denegado | Aviso en la pantalla de cámara; el resto de la app sigue funcionando | ✅ | `PermissionTest`: deniega cámara y micrófono, comprueba el aviso, vuelve y crea un proyecto |
| Poco almacenamiento | Estimación antes de exportar | ✅ | `a_lowStorageIsDetected` |
| Cambio de aplicación | Estado del editor en ViewModel; autoguardado | ✅ (enviar a segundo plano y volver) | `UiSmokeTest` |
| Exportación en segundo plano | Servicio en primer plano con notificación | 🟡 | `UiFlowTest` exporta desde el diálogo y acepta el permiso de notificaciones, pero no envía la app a segundo plano durante la exportación |
| Cierre inesperado y recuperación | Autoguardado + marca de proyecto abierto | ✅ | `m_fullWorkflow…` |
| Interrupción de red (descarga de modelos, IA remota) | Las operaciones de red capturan el error y lo muestran | 🟡 | Sin simular en CI: comportamiento no verificado |
| Fallo del servicio de IA | El resultado remoto se guarda como archivo nuevo; el original no se toca | 🔑 | Sin claves de proveedor en este entorno |
| Informe de errores | `DiagLog`: registro local de fallos de importación, vista previa, exportación, cámara y cierres inesperados; Ajustes → Informe de errores → Compartir o Borrar | 🟡 | Sin prueba automática del botón de compartir |
| Emulador frente a teléfono real | — | ⚠️ | Todo lo probado es en emulador (ver `PRUEBAS.md`) |

## Funciones de escritorio que no se atribuyen a Filmora móvil

- **HDR** general (guía de escritorio `guide/hdr.html`).
- **Smart Scene Cut**: la página la marca como Windows/Mac, aunque la tabla de créditos móvil la menciona; dato contradictorio, no se atribuye.
- Generación de imágenes con IA: la guía móvil remite al escritorio.

## Otras funciones móviles documentadas encontradas

Rotar y voltear (GM rotate-video) ✅ panel Transformar; pista de seguimiento de texto (GM text-tracking) 🧪; "Art Text" (plantillas de texto) 🟡; Quick Access para AI Remover — en ZairCut las herramientas se buscan con la lupa.
