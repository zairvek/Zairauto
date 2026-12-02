# Dependencias, licencias y requisitos

| Componente | Versión | Uso | Licencia | Mantenimiento |
|---|---|---|---|---|
| Kotlin, kotlinx.coroutines, kotlinx.serialization | 2.4.21 / 1.10.2 / 1.13.0 | Lenguaje y bibliotecas base | Apache 2.0 | JetBrains, activo |
| Android Gradle Plugin / Gradle | 9.5.3 / 9.9.3 | Compilación | Apache 2.0 | Google / Gradle, activo |
| AndroidX Media3 (transformer, effect, exoplayer, muxer, common) | 1.11.1 | Motor de composición, vista previa, efectos GL, exportación | Apache 2.0 | Google, activo |
| Jetpack Compose (BOM 2026.06.01), Material 3, Activity, Lifecycle | — | Interfaz | Apache 2.0 | Google, activo |
| CameraX | 1.6.0 | Cámara | Apache 2.0 | Google, activo |
| DataStore, DocumentFile, ExifInterface, WorkManager | — | Ajustes, archivos | Apache 2.0 | Google |
| ML Kit: face-detection 16.1.7, segmentation-selfie 16.0.0-beta6, translate 17.0.3, language-id 17.0.6 | — | IA local | Términos de servicio de ML Kit; los modelos corren en el dispositivo | Google; la segmentación sigue en beta |
| Vosk Android | 0.3.75 | Reconocimiento de voz local | Apache 2.0 (biblioteca y modelos small) | alphacephei, activo |
| JNA | 5.18.1 | Dependencia de Vosk | Apache 2.0 / LGPL 2.1 (doble licencia) | Activo |
| OkHttp | 4.12.0 | Descargas y proveedores remotos | Apache 2.0 | Square |

Recursos creativos (filtros, efectos, transiciones, stickers vectoriales, plantillas, música y sonidos generados) son **originales de este proyecto**: se definen en código (`core/catalog`, `core/synth`, `core/template`) y no llevan licencias de terceros. Los emojis se dibujan con la fuente de emoji del sistema. Las fuentes de texto son las familias del sistema Android o archivos que el usuario importa bajo su responsabilidad. Cada recurso de la biblioteca registra su origen y condiciones de uso (`LibraryItem.license`).

## Requisitos del dispositivo

- Android 10 (API 29) o superior. Objetivo: Galaxy S24 Ultra (Android 14–16, arm64-v8a).
- OpenGL ES 2.0 o superior (todos los dispositivos actuales).
- Espacio: la APK de pruebas ocupa unos 129 MB (solo `arm64-v8a`, sin reducir con R8; el mayor peso son las bibliotecas nativas de ML Kit y Vosk y el código sin minimizar); los modelos de voz, 39–53 MB cada uno si se descargan.
- 4K/60 depende del codificador del dispositivo; la app consulta `MediaCodecList` y avisa si una combinación no está admitida.

## Costos externos

Ninguno para editar, exportar ni usar las funciones locales. Las funciones de nube cobran según el proveedor que configure el usuario (ver `SERVICIOS_IA.md`).
