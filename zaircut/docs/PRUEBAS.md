# Pruebas y evidencias

**Ninguna prueba se ha hecho en un teléfono real.** Todo lo que aquí figura como probado se ejecutó en un emulador Android dentro de GitHub Actions. El rendimiento, la cámara real, los códecs por hardware, el HDR y la sensación de uso en un Galaxy S24 Ultra están sin comprobar.

## Dónde se ejecutan

| Qué | Dónde | Detalle |
|---|---|---|
| Pruebas del núcleo (JVM) | GitHub Actions y en local (`ZAIRCUT_CORE_ONLY=1 ./gradlew :core:test`) | 50 pruebas JUnit |
| Pruebas instrumentadas del motor y de la interfaz | Emulador en GitHub Actions (`.github/workflows/zaircut.yml`, trabajo `emulator-tests`) | Android 14 (API 34), imagen `google_apis` x86_64 (`sdk_gphone64_x86_64`), 4 GB de RAM, **GPU por software** (SwiftShader), decodificador del anfitrión desactivado |
| Verificación de los archivos exportados con otro programa | Mismo trabajo, con `ffprobe` y `ffmpeg -f null` (decodificación completa) | Independiente de Android |
| Prueba de permisos denegados | Mismo emulador, instalando la app sin conceder permisos (`tools/permission_test.sh`) | |

Los medios de prueba se generan en CI con ffmpeg y espeak-ng: video 1280×720 a 30 FPS con tono de 440 Hz, video 640×360 con rotación de contenedor de 90°, video 640×360 a 60 FPS, video verde con un cuadrado rojo en movimiento (para chroma), foto 1080×1080, pista de clics a 120 BPM, frase en español sintetizada y la misma frase con ruido rosa.

Cada ronda publica en la release `zaircut-pruebas` el archivo **`ZairCut-evidencias-emulador.zip`**, con el informe del dispositivo (`zaircut-report.json`), las exportaciones de prueba (MP4, M4A, GIF, PNG) y el logcat completo.

## Núcleo (JVM): 50 de 50

`TimelineOpsTest` (18), `MediaCoreTest` (19), `VisionTemplateTest` (13). Cubren: operaciones de línea de tiempo (insertar, dividir, recortar con desplazamiento, borrar tramos, duplicar, repetir, reordenar, mover entre pista principal y superposición, congelar, extraer audio, invertir, velocidad y curvas, duración en lote, deshacer/rehacer, recorte de proyecto, 300 operaciones aleatorias que conservan las invariantes); formato JSON versionado y rechazo de versiones futuras; keyframes y animaciones; SRT/VTT; segmentación de subtítulos y diferencias de texto (Edit Speech); detección de pulsos; reducción de ruido (mejora de SNR); normalización; ducking; WAV; GIF (decodificable y con duración exacta); color, HSL, LUT, corrección automática y transferencia de paleta; palabras clave y emojis; generadores de música y efectos; seguimiento Lucas-Kanade, estabilización, reencuadre, reconstrucción; Auto Cut; plantillas; coherencia de catálogos; cálculo de exportación; paquetes `.zcpkg` (ida y vuelta, protección contra rutas maliciosas) y reubicación de archivos movidos.

## Emulador: motor, IA local e interfaz

Última ronda completa: [GitHub Actions, ejecución 46927394898](https://github.com/zairvek/zairauto/actions/runs/46927394898), versión publicada 0336000: las 16 pruebas del motor, el recorrido de pantallas, la de humo y la de permisos en verde. `AllToolsTest` y `UiFlowTest` fallaron en esa ronda porque el lanzador del emulador dejó de responder 207 veces y su aviso tapaba la app (ningún aviso fue de ZairCut); desde entonces CI oculta los avisos de error del sistema (`hide_error_dialogs`) y las dos pasaron en la ronda [46932001423](https://github.com/zairvek/zairauto/actions/runs/46932001423) (139 herramientas, flujo completo con exportación). Se ejecutan en este orden; las de más riesgo, al final.

| Prueba | Qué comprueba | Resultado y medidas |
|---|---|---|
| `a_lowStorageIsDetected` | Exportación de 2 horas con bitrate enorme: debe rechazarse antes de codificar, sin tocar el proyecto | OK |
| `b_missingMediaDetected` | Un original borrado se detecta | OK |
| `c_reverseDenoiseBeats` | Invertir un video (duración igual ±0,3 s), reducir ruido de un WAV, detectar el tempo de la pista de clics | OK. Tempo detectado: 117,5 BPM para 120 BPM. En el emulador la inversión tarda ~100 s para 4 s de video (decodificación por software fotograma a fotograma) |
| `d_segmentationAndFacesRunOnDevice` | ML Kit: máscara de persona por fotograma y detección de rostros | OK. 21 máscaras generadas. **Rostros: 0**, porque los videos de prueba no tienen caras: la detección se ejecuta pero no queda validada |
| `e_transcriptionSpanish` | Descarga el modelo Vosk español (39 MB) y transcribe la frase sintetizada | OK. Texto: «su prueba subtítulos automática en el editor» (frase original: «hola mundo esto es una prueba de subtitulos automaticos en el editor»). Con voz sintética el reconocimiento es parcial |
| `f_engineFlags` | Registra el dispositivo y la configuración del motor | Google sdk_gphone64_x86_64, API 34 |
| `g_diagnostics` | Exporta con Media3 sola (1 y 2 capas, video + imagen) y con el motor de ZairCut (1 imagen, 1 video) | OK, las cinco |
| `h_sixtyFpsAndOrientation` | Exportar a 60 FPS un video de 60 FPS; exportar en 9:16 un video con rotación de contenedor | OK. 180 fotogramas en 3,008 s (59,8 FPS). Salida 360×640 vertical y con imagen |
| `i_audioOnlyGifFrame` | Exportar solo audio (M4A), un GIF y un fotograma PNG | OK. M4A AAC de 9,97 s; GIF 480×480 de 2,07 s para un tramo de 2 s; PNG 720×720 que muestra el reloj del video en 00:00:01.000 |
| `j_compositorOrder` | Una superposición roja debe quedar encima de la capa principal azul | OK. Centro #FF0000, borde #0000FF |
| `k_keyframeTimestamps` | Superposición que empieza en 1 s con keyframes de posición: oculta antes, a la izquierda al empezar, a la derecha 1 s después | OK. Confirma que los efectos reciben tiempos de la secuencia (`EngineConfig.sequenceTimestamps = true`) |
| `l_previewMatchesExport` | La vista previa (CompositionPlayer) reproduce la misma animación: fotogramas capturados con su tiempo exacto (`VideoFrameMetadataListener`) y comparados con la posición que debe tener la superposición en ese instante | OK en rondas anteriores (fotogramas a 0,53 s, 1,33 s, 1,67 s y 2,30 s). Confirma `EngineConfig.previewSequenceTimestamps = true`: con la otra base de tiempos la comprobación falla |
| `m_fullWorkflowSaveReopenExport` | Flujo completo (ver abajo) | OK |
| `n_previewDiagnostics` | La vista previa avanza con Media3 sola y con ZairCut (imagen, video, dos capas) | OK |
| `o_previewSeekDiagnostics` | Mover la vista previa con el video en pausa y durante la reproducción, con Media3 sola y con ZairCut | OK para la solución que usa el editor (preparar en la posición). Ver «Mover la vista previa» |
| `UiSmokeTest` | Abrir la app, crear un proyecto vacío, enviar la app a segundo plano y volver | OK |
| `UiFlowTest` | Flujo real con el dedo (ver «Flujo de la interfaz») | OK (72 s) |
| `ScreenTour` | Recorre las pantallas principales y guarda capturas | OK (59 s) |
| `p_userLikeProject` | Proyecto como el del usuario que falló en su teléfono (ver «Proyecto del usuario») | OK (rondas 46918952048 y 46922725987) |
| `AllToolsTest` | Abre cada herramienta del editor con cada tipo de elemento seleccionado (ver «Todas las herramientas») | OK: 139 herramientas en 273 s (ronda 46922725987) |
| `PermissionTest` (aparte, sin permisos concedidos) | Abrir la cámara, denegar cámara y micrófono, ver el aviso y seguir editando | Ver «Permisos» |

### Flujo completo (`m_fullWorkflowSaveReopenExport`)

Proyecto 9:16 a 720p con:

- **Pista principal**: video 16:9 a 2× con conservación de tono, foto con transición de fundido a negro, video con rotación de contenedor con filtro y ajustes de color, video de 60 FPS con curva de velocidad de 0,5× a 2×.
- **Capa 2**: video verde con chroma key, máscara elíptica con suavizado y keyframes de escala y rotación.
- **Capa 3**: foto al 70 % de opacidad.
- **Textos**: título con plantilla y animación, dos subtítulos importados de SRT, sticker 🔥.
- **Audio**: dos pistas, música con fundidos y voz, con reducción automática de la música bajo la voz.
- **Otros**: barra de progreso con 4 puntos y una pista de efectos con viñeta.

La prueba guarda el proyecto, autoguarda una edición posterior (el título pasa a «ZairCut!»), simula un cierre, recupera el autoguardado, comprueba que es idéntico, guarda, cierra, reabre y exporta.

Resultado: **MP4 de 10,03 s (esperado 10,02 s), 720×1280, H.264 a 30 FPS (301 fotogramas) y AAC estéreo a 44,1 kHz**. ffmpeg lo decodifica entero sin errores. Fotogramas revisados a 0,7 s, 1,5 s, 2,5 s, 3,2 s, 4,5 s, 6 s y 8,5 s:

- Título «ZairCut!», recuperado del autoguardado.
- Los dos subtítulos en sus tiempos.
- Superposición con chroma, rotación y máscara.
- Foto semitransparente y sticker.
- Clip rotado con filtro y clip de 60 FPS con curva.
- Barra de progreso de P1 a P4.

En el emulador la exportación tarda unos 70 s.

### Flujo de la interfaz (`UiFlowTest`)

Hace lo mismo que una persona en el teléfono, tocando la pantalla del emulador:

1. Copia dos videos de prueba a la galería.
2. En el inicio toca **Nuevo proyecto**; se abre el selector de fotos de Android, elige los dos videos y toca *Añadir*.
3. Espera a que se cree el proyecto (formato tomado del primer video) y se abra el editor.
4. Toca **Editar** (selecciona el clip bajo el cursor), abre **Velocidad**, cierra con **Listo**.
5. Arrastra la línea de tiempo con el dedo para mover el cursor y toca **Dividir**.
6. Toca **Exportar**, luego el botón **Exportar** del diálogo, acepta el permiso de notificaciones y espera «Exportación completada».
7. Abre el proyecto guardado y comprueba que tiene 3 clips en la pista principal.

Resultado: OK en la ronda de prueba [46894094921](https://github.com/zairvek/zairauto/actions/runs/46894094921) (2 videos importados, formato 16:9, exportación de 7,05 s a 1080p en 33 s, 3 clips guardados) y en las rondas completas 46900183537 y 46911221197 (en esta, 3 clips en un proyecto 16:9 y exportación verificada). Las capturas de cada paso están en `ZairCut-capturas.zip` y en las evidencias de la ronda.

Esta prueba encontró tres fallos que una persona también habría sufrido. Al cerrar un panel, la vista previa mostraba el fotograma anterior encogido en una esquina (ver la tabla de problemas). Además, el botón **Exportar** del diálogo quedaba fuera de la pantalla, debajo de las opciones (ahora está fijo abajo), y al empezar a exportar se reconstruía la vista previa, lo que a veces retrasaba el inicio de la exportación.

### Problemas encontrados por estas pruebas y corregidos

| Problema | Causa | Corrección |
|---|---|---|
| Ninguna exportación con varias capas terminaba (bloqueo a los 25 s) | Cada clip compilaba el shader completo; en GPU por software, ~20 s por clip | Variantes del shader con solo las funciones y efectos que usa cada clip, compartidas por contexto GL; vigilancia de exportación de 60 s |
| La vista previa fallaba con varias capas | CompositionPlayer usa por defecto un grafo de una sola entrada | `MultipleInputVideoGraph` en la vista previa |
| La vista previa fallaba con cualquier video | CompositionPlayer exige la duración del archivo original de cada clip | `setDurationUs` en clips de video y audio |
| La exportación se detenía al 90 % en un clip con curva de velocidad | El efecto experimental de Media3 consultaba la curva con tiempos de la secuencia, no del clip | API oficial `EditedMediaItem.setSpeed` (Media3 1.11), que además funciona en todas las capas de la vista previa |
| Importar imágenes fallaba | Lectura de dimensiones incorrecta | Corregida |
| El emulador se caía en exportaciones con video | Decodificador del anfitrión del emulador | Desactivado en el emulador (no afecta a teléfonos) |
| GIF más corto de lo debido (1,86 s en vez de 2 s) | Retardos truncados a centésimas | Redondeo sobre el tiempo acumulado |
| Al abrir o cerrar un panel, la vista previa mostraba el fotograma anterior encogido en la esquina inferior izquierda | La zona de la vista previa cambia de tamaño; con el video en pausa el reproductor no dibuja otro fotograma y Android muestra el búfer viejo (`rejecting buffer … buffer{size=511x909}` en una superficie de 739×1313) | La superficie tiene un búfer de tamaño fijo, el del video (`SurfaceHolder.setFixedSize`), y Android lo escala a la vista. En la ronda 46911221197 no aparece ningún `rejecting buffer` |
| Los paneles no se actualizaban tras un cambio (interruptores que no cambiaban, controles que no aparecían, cambios que deshacían otros) | Los paneles leían `vm.project.value` sin que Compose lo observara; con el omitido fuerte de Kotlin 2 el panel no se volvía a dibujar | `ObservedStateFlow`: el proyecto, la selección, la posición y el modo keyframe son también estado de Compose. Encontrado revisando el código, no por una prueba |
| «Guardando…» no pasaba nunca a «Guardado» | El autoguardado escribía solo la copia de recuperación y no marcaba el proyecto como guardado | El proyecto se guarda de verdad 2 s después de cada cambio |
| El asa blanca del recuadro de selección no hacía nada | Solo se dibujaba | Arrastrarla escala y gira el elemento alrededor de su centro |
| Opciones sin efecto (revisión de todas las herramientas) | Modos de mezcla en videos, volteo de textos y stickers, color de emojis y de 10 formas, tamaño de la marca de texto, «Corregir aquí» del seguimiento (multiplicaba por 0), botón «Libre» del recorte, medidas de máscara que la forma no usa, canales de keyframe de otro tipo, «máquina de escribir» fuera de textos, estilo de progreso «Línea con etiquetas», sombra sin desenfoque, belleza de la cámara sin rostro detectado, música y efectos de IA que pedían un servicio en la nube | Cada una se implementó o se dejó de ofrecer donde no tiene efecto |
| Invertir un video con audio fallaba a veces (`writeSampleData returned an error`) | Mientras esperaba la pista de audio, el video se guardaba en memoria; al arrancar el muxer se escribía primero la muestra actual (3,02 s) y después las anteriores, con tiempos hacia atrás (`Condition timestampUs >= 0LL failed for Video track`). Que fallara o no dependía del ritmo del hilo de escritura | Se escribe siempre lo pendiente antes de la muestra actual, y el audio se codifica antes que el video: espera en memoria el audio (pequeño) en lugar de todo el video, lo que además evita quedarse sin memoria con videos largos |

### Proyecto del usuario (`p_userLikeProject`)

Reproduce el proyecto con el que la vista previa falló en el teléfono del usuario (`ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED` a los 3,4 s): video vertical de 720×1280 dividido a los 3,4 s con transición de disolver, fuga de luz y resplandor en la pista de efectos de 2,3 a 5,3 s, texto y sticker emoji. Reproduce la vista previa capturando fotogramas con su tiempo exacto y la compara con dos exportaciones, con y sin efectos.

Resultado en el emulador (ronda 46918952048): sin errores, la vista previa pasa del cambio de clip, y el fotograma a 2,93 s se parece a la exportación con efectos (diferencia media 3,6 sobre 255) mucho más que a la exportación sin ellos (22,4). Los efectos de la pista de efectos reciben los tiempos correctos (se activan a 2,3 s y se apagan a 5,3 s). **El fallo del teléfono no se reproduce en el emulador**: depende de su GPU o de sus decodificadores, y hace falta el informe de errores del teléfono para ver la causa.

### Todas las herramientas (`AllToolsTest`)

Crea un proyecto con un elemento de cada tipo (video e imagen en la pista principal, imagen superpuesta, texto, sticker emoji, sticker de forma, música y efecto) y, para cada uno y sin selección, ejecuta cada herramienta igual que la barra inferior (`onTool`). Comprueba que la app no se cierra ni sale de primer plano y que ningún panel queda en «Herramienta no disponible»; guarda una captura de cada panel. Deja fuera solo las que borran o mueven el clip (borrar, dividir, pasar a superposición), que ya cubren otras pruebas.

Resultado (ronda [46922725987](https://github.com/zairvek/zairauto/actions/runs/46922725987)): 139 herramientas abiertas (20 sin selección, 31 con video, 18 con imagen, 17 con imagen superpuesta, 13 con texto, 9 con cada sticker, 14 con audio y 4 con efecto), ninguna cierra la app ni queda vacía. Las capturas confirmaron las miniaturas reales en el panel de efectos (dibujadas con el shader del motor) y en los filtros, y llevaron a dos ajustes: el asa de escalar quedaba medio fuera de la vista previa cuando el elemento ocupa todo el ancho (ahora se mantiene dentro) y las miniaturas de filtros tardaban en aparecer (ahora son más pequeñas y se guardan en caché).

## Mover la vista previa (búsquedas)

`o_previewSeekDiagnostics` mide tres formas de llevar la vista previa a otro instante, con Media3 sola (sin código de ZairCut) y con el motor de ZairCut, con imágenes y con video. Fotogramas que llegan a la superficie:

| Composición | `seekTo` en pausa | Preparar en la posición | Reproducir después | `seekTo` reproduciendo |
|---|---|---|---|---|
| Media3 sola, 2 capas de imagen | 0 | 1 | 44, llega al final | 0, se detiene |
| Media3 sola, 1 video | 0 | 1 | 52, llega al final | 0, se detiene |
| ZairCut, 2 capas de imagen | 0 | 1 | 44, llega al final | 0, se detiene |
| ZairCut, video + capa | 0 | 1 | 46, llega al final | 1, se detiene |

En este emulador, `CompositionPlayer.seekTo` de Media3 1.11.1 no muestra fotogramas tras la búsqueda y deja la reproducción detenida, con o sin ZairCut. Preparar la composición en la posición nueva sí muestra el fotograma y permite reproducir hasta el final.

Por eso el editor lo comprueba en cada dispositivo la primera vez que se mueve el cursor (`PreviewController.seekTo`): llama a `seekTo` en pausa y espera hasta 0,9 s a que se dibuje un fotograma. Si se dibuja, usa siempre `seekTo`, también mientras se arrastra la línea de tiempo (fotogramas reales, como mucho una búsqueda cada 50 ms) y con los botones de fotograma anterior y siguiente. Si no, prepara la composición en la posición (`restartAt`) y, mientras se arrastra, muestra el fotograma de la miniatura. El resultado de la comprobación queda en el informe de errores («seekTo dibuja fotogramas en este dispositivo: …»).

Si el reproductor falla (por ejemplo `ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED`, como en el teléfono del usuario), el error completo con su cadena de causas va al informe de errores y la vista previa se vuelve a preparar sola hasta dos veces; reproducir o mover el cursor también la recupera.

Pendiente de comprobar en el teléfono: si `seekTo` dibuja allí y cuánto tarda cada preparación en proyectos grandes.

## Permisos

`PermissionTest` se ejecuta aparte (`tools/permission_test.sh`), con la app instalada sin conceder permisos:

1. Abre la app y pulsa **Cámara**. La app pide cámara y micrófono en ese momento, no al iniciar.
2. Aparece el diálogo del sistema («Allow ZairCut to take pictures and record video?») y la prueba deniega los dos permisos.
3. La pantalla muestra «ZairCut needs camera permission to record. You can keep editing without it.» y el permiso sigue denegado.
4. Vuelve al inicio, crea un proyecto vacío y llega al editor.

Resultado: **OK**. En el emulador apareció antes un aviso del sistema («Pixel Launcher isn't responding»), que la prueba cierra antes de seguir.

Los demás permisos (lectura de medios al buscar originales movidos, micrófono de la voz en off, notificaciones al exportar) se piden igual, en el momento de usarlos, pero no tienen prueba automática.

## Qué no está probado

- **Teléfono real**: nada. Hay que instalar la APK en el S24 Ultra y recorrer los casos de la matriz.
- **Cámara**: el emulador de CI no tiene cámara trasera; no se ha grabado video ni foto.
- **Interfaz**: hay pruebas del flujo principal (galería → editar → dividir → exportar), de apertura de todas las herramientas, de humo y de permisos. Que cada control de cada panel cambie el resultado se revisó en el código (ver la tabla de problemas) pero no tiene prueba automática; tampoco el pellizco para hacer zoom, recortar arrastrando los bordes, mover clips manteniendo pulsado ni los gestos sobre la vista previa (asa de escalar y girar).
- **IA en la nube** (Veo, ElevenLabs, fal.ai, servicio propio): sin claves en este entorno; clientes sin probar.
- **Detección de rostros y retoque**: se ejecutan, pero los videos de prueba no tienen caras.
- **HDR, H.265, 4K**: no probados; el emulador no tiene esos codificadores.
- **Interrupciones de red** durante descargas de modelos o trabajos remotos: no simuladas.
- **Copia en WebDAV**: sin servidor de prueba.
