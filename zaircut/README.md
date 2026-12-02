# ZairCut

Editor de video para Android, con identidad propia, pensado para editar desde el teléfono (objetivo: Galaxy S24 Ultra) sin computadora. Usa Filmora para móvil como referencia de cobertura funcional, sin copiar su marca, interfaz ni recursos.

> Estado: **versión de pruebas**. No es un equivalente completo de Filmora. Qué funciona, qué está probado y qué falta está en [docs/MATRIZ.md](docs/MATRIZ.md).

- **Descargar la APK de pruebas**: [Releases → zaircut-pruebas](../../releases/tag/zaircut-pruebas) (`ZairCut.apk` y el proyecto completo en ZIP).
- **Instalación y uso**: [docs/INSTALACION.md](docs/INSTALACION.md)
- **Arquitectura**: [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md)
- **IA local y en la nube, costos y configuración**: [docs/SERVICIOS_IA.md](docs/SERVICIOS_IA.md)
- **Dependencias, licencias y requisitos**: [docs/LICENCIAS.md](docs/LICENCIAS.md)
- **Pruebas y evidencias**: [docs/PRUEBAS.md](docs/PRUEBAS.md)

## Qué incluye

- Proyectos no destructivos con autoguardado, recuperación tras cierres, detección de archivos movidos y paquetes `.zcpkg` con medios (copia en WebDAV propio).
- Línea de tiempo multipista (principal magnética, superposiciones, audio, texto, stickers, efectos) con dividir, recortar, quitar tramos, duplicar, reemplazar, congelar, invertir, repetir, deshacer/rehacer.
- Motor sobre Media3 con shaders propios: transformaciones y keyframes, máscaras (formas y pincel), chroma key, color por LUT 3D, 28 filtros, 30 efectos, 19 transiciones, mosaico, retoque facial, modos de mezcla, recorte por segmentación, estabilización. Vista previa y exportación usan la misma composición.
- Audio: varias pistas, fundidos, keyframes de volumen, velocidad con tono conservado, cambio de voz, EQ, normalización, limitador, reducción de ruido, reducción automática de música bajo la voz, voz en off, texto a voz, detección de pulsos, música y efectos generados en el dispositivo.
- Texto y subtítulos: estilos completos, plantillas, animaciones, subtítulos automáticos locales (Vosk) palabra por palabra, hablantes, bilingües (ML Kit), SRT/VTT, AI Highlight, AI Emoji, Edit Speech.
- IA local: Auto Cut con storyboard, AI Camera, Smart Cutout, AI Remover e interpolación. IA en la nube opcional (Veo, ElevenLabs, fal.ai o servicio propio) sin claves en la APK y con confirmación antes de enviar o cobrar.
- Exportación hasta 4K/60 según el dispositivo, H.264/H.265, bitrate propio, solo audio, GIF y fotogramas, con verificación del archivo final.

## Estructura

```
zaircut/
├── core/   Lógica pura en Kotlin (modelo, edición, audio, color, visión, plantillas) + pruebas JUnit
├── app/    App Android (Compose + Media3 + ML Kit + Vosk) + pruebas instrumentadas
├── proxy/  Plantilla de servicio intermedio para claves compartidas (Cloudflare Workers)
├── tools/  Sondeos de API usados en CI
└── docs/   Matriz, arquitectura, instalación, servicios de IA, licencias y pruebas
```
