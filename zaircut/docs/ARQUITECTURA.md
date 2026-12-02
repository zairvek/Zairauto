# Arquitectura de ZairCut

ZairCut es una app Android nativa en Kotlin. La edición es no destructiva: el proyecto guarda referencias a los archivos y decisiones de edición, nunca modifica los originales.

## Módulos

| Módulo | Contenido | Dónde se prueba |
|---|---|---|
| `core` (Kotlin JVM puro) | Modelo de proyecto versionado, operaciones de línea de tiempo, deshacer/rehacer, keyframes y animaciones, velocidad y curvas, SRT/VTT y segmentación de subtítulos, DSP de audio (EQ, compresor, limitador, sonoridad, reducción de ruido, efectos de voz, ducking), detección de pulsos, generador de música y efectos de sonido, color (LUT 3D, HSL, corrección automática, transferencia de paleta), visión (Lucas-Kanade, estabilización, reencuadre, reconstrucción, interpolación), plantillas, AI Auto Cut, paquetes `.zcpkg`, GIF | Pruebas JUnit locales y en CI (`:core:test`) |
| `app` (Android) | Motor de render sobre Media3, interfaz Compose, importación, cámara, exportación, IA local (ML Kit, Vosk) y remota | Pruebas instrumentadas en emulador (CI) |

## Motor de render

Una sola composición de Media3 sirve para la vista previa (`CompositionPlayer`) y la exportación (`Transformer`), de modo que lo que se ve es lo que se exporta.

```
Proyecto ──► CompositionFactory.prepare()  (E/S: LUT horneadas, máscaras, rostros, seguimiento, estabilización, sonoridad, voz)
         └─► CompositionFactory.build()    (secuencias Media3)
               ├─ Secuencia por pista visual (principal + superposiciones), rellenada a la duración total
               │    └─ cada clip: [cambio de velocidad] → ClipRenderEffect (shader propio)
               ├─ Secuencia por pista de audio (+ secuencia de audio sustituto para clips con ruido reducido)
               │    └─ cada clip: [velocidad] → [Sonic: tono] → ClipAudioProcessor
               └─ Efectos de composición: capa de ajuste (pista de efectos) → GraphicsLayerEffect (textos, stickers, barra de progreso, marca)
```

- **ClipRenderEffect** (`engine/gl`): un shader GLSL ES 1.00 por clip que coloca el fotograma en el lienzo (posición, escala, rotación, volteo, recorte, encaje), dibuja el fondo (color, desenfoque o imagen), y aplica máscara (formas SDF o pincel), chroma key, LUT 3D (filtro + ajustes + paleta horneados en CPU con la misma fórmula que se prueba en `core`), nitidez, viñeta, grano, hasta 4 efectos, transiciones, regiones de mosaico/desenfoque, recorte por segmentación y retoque facial. Recibe el tiempo de cada fotograma, así que keyframes, animaciones y transiciones son idénticos en vista previa y exportación.
- **GraphicsLayerEffect**: texturas por elemento (texto con `StaticLayout`, stickers vectoriales o emoji, imágenes) dibujadas como cuadros transformados. Los elementos con modo de mezcla especial se componen con *ping-pong* de framebuffers y fórmulas de mezcla en el shader.
- **Orden de capas**: `DefaultVideoCompositor` de Media3 dibuja la entrada 0 encima. Así lo documenta el código fuente de Media3 1.11 (la primera entrada registrada queda arriba y es la principal); `EngineConfig.compositorTopFirst` invierte el orden de las pistas y la prueba `a_compositorOrder` lo comprueba en el emulador.
- **Huecos** en pistas de superposición: se rellenan con una imagen transparente que pasa por el shader en modo `TRANSPARENT_FILLER`, porque la documentación de Media3 no garantiza que los huecos nativos (`addGap`) de una secuencia de video sean transparentes.
- **Shaders por clip**: el shader se compila en variantes que solo incluyen las funciones (máscara, chroma, color, transiciones, retoque…) y los efectos que usa cada clip (`ClipFeatures`), y cada variante se comparte entre clips del mismo contexto GL (`ProgramCache`). Con varias capas, Media3 procesa todo en un único contexto e hilo; compilar el shader completo por clip bloqueaba la exportación en GPU lentas.
- **Velocidad**: `EditedMediaItem.setSpeed` (API oficial de Media3 1.11) con la curva en tiempo del clip y conservación de tono opcional. El efecto experimental anterior consultaba la curva con tiempos de la secuencia y solo funcionaba en la capa principal de la vista previa.
- **Vista previa**: `CompositionPlayer` con `MultipleInputVideoGraph` (el grafo por defecto admite una sola capa de video) y duración original declarada en cada clip. Las búsquedas se hacen preparando la composición en la posición nueva, porque `seekTo` no dibuja fotogramas en las pruebas (ver `PRUEBAS.md`).
- **HDR**: el compositor de Media3 no admite HDR ni mezclar espacios de color, y los shaders propios trabajan en SDR. Si hay material HDR se convierte a SDR con `HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL` y se avisa.

## Datos y archivos

```
filesDir/projects/<id>/project.json       guardado manual (atómico: archivo temporal + renombrado)
                     /project.json.bak    guardado anterior
                     /autosave.json       autoguardado periódico (recuperación tras cierres)
                     /.open               marca de proyecto abierto (detecta cierres inesperados)
                     /thumb.jpg           miniatura
                     /derived/            fotogramas congelados, clips invertidos, audio limpio, máscaras (.zcms),
                                          rostros, trayectorias, estabilización, LUT de paleta, transcripciones, voz
filesDir/library/                         música y sonidos generados, fuentes, LUT, plantillas propias, resultados de IA
filesDir/models/                          modelos Vosk descargados
cacheDir/                                 miniaturas, formas de onda, exportación temporal (se puede vaciar sin perder proyectos)
```

El formato del proyecto lleva `schemaVersion`; `ProjectJson.migrate` aplica migraciones y rechaza versiones futuras con un mensaje claro. Los campos desconocidos se ignoran.

## Rendimiento

- Todo el procesamiento (preparación de la composición, análisis, IA, exportación) corre fuera del hilo principal; Transformer y CompositionPlayer usan sus propios hilos de GL.
- Vista previa a resolución reducida configurable (480/720/1080) y LUT de 17³ en vista previa frente a 33³ al exportar.
- Miniaturas y formas de onda con caché en memoria y disco; las texturas de textos y stickers se reutilizan mientras su contenido no cambia.
- La exportación corre en un servicio en primer plano con *wake lock*, para que siga al cambiar de app.

## Decisiones verificadas con sondeos de CI

Las firmas exactas de Media3 1.11.1 se obtuvieron con `javap` en CI (ver `tools/probe.sh`), no de memoria: varias secuencias en `CompositionPlayer`, efectos de composición, `onFlush(StreamMetadata)` con `positionOffsetUs`, regla de que los efectos de velocidad deben ir primero, re-subida de `BitmapOverlay` por `generationId`, y límite de 15 superposiciones por `OverlayEffect`.
