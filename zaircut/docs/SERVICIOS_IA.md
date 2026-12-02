# Servicios y modelos de IA

Regla general: **la edición y la exportación funcionan sin internet**. Lo marcado como *local* corre en el teléfono y no envía nada. Lo marcado como *nube* solo se ejecuta después de que el usuario vea qué se envía, a qué proveedor y el aviso de costo, y marque la casilla de autorización.

ZairCut **no incluye claves** en la APK. Hay dos formas de conectar proveedores (Ajustes → Servicios de IA):

1. **Servicio intermedio propio** (recomendado para claves compartidas): la plantilla `zaircut/proxy/worker.js` (Cloudflare Workers + R2) guarda las claves como secretos del servidor. La app solo conoce su URL y un token de acceso.
2. **Clave personal**: se guarda cifrada con una clave AES-GCM del Android Keystore (`SecretStore`). No se escribe en registros ni se exporta en paquetes.

El contenido enviado queda registrado en Ajustes → Servicios de IA → *Contenido enviado*, desde donde se borra (voces clonadas de ElevenLabs y trabajos del servicio propio) o se olvida (fal.ai no ofrece borrado por API).

## Local (en el dispositivo)

| Función | Implementación | Modelo / tamaño | Requisitos | Costo |
|---|---|---|---|---|
| Subtítulos automáticos, Transcribir | Vosk Android 0.3.75 (`Transcriber`) con tiempos por palabra | `vosk-model-small-es-0.42` (39 MB), `vosk-model-small-en-us-0.15` (40 MB), descarga única desde alphacephei.com | ~200 MB de RAM durante el reconocimiento | Gratis (Apache 2.0) |
| Detección de hablantes | Vectores de hablante de Vosk + agrupación por coseno | `vosk-model-spk-0.4` (13 MB) | Igual | Gratis |
| Subtítulos bilingües, traducción | ML Kit Translation | ~30 MB por idioma, lo descarga Google Play Services | Play Services | Gratis |
| AI Highlight | Puntuación de palabras (rareza, cifras, nombres, énfasis, sin palabras vacías ES/EN) | — | — | Gratis |
| AI Emoji | Diccionario ES/EN de palabras clave → emoji | — | — | Gratis |
| AI Beats | Flujo espectral + tempo por autocorrelación + seguimiento por programación dinámica | — | — | Gratis |
| AI Auto Cut / Reel Maker | Análisis de nitidez (laplaciano), movimiento, rostros (ML Kit), energía de audio y cambios de plano; planificación al ritmo | ML Kit Face Detection (incluido en la APK) | — | Gratis |
| Smart Cutout / AI Portrait | ML Kit Selfie Segmentation; máscara por fotograma comprimida (`.zcms`) | Modelo incluido en la APK | — | Gratis |
| Retoque facial, AI Camera | ML Kit Face Detection (puntos de ojos y boca) + deformaciones y filtros en el shader | Incluido | — | Gratis |
| Seguimiento de movimiento, estabilización | Lucas-Kanade piramidal + similitud por RANSAC + suavizado gaussiano | — | — | Gratis |
| AI Remover (local) | Mediana temporal + difusión armónica multiescala; nuevo video derivado | — | Lento; mejor con objetos pequeños y cámara quieta | Gratis |
| AI Enhancer (local) | Mejora automática de color y nitidez; interpolación por flujo óptico de bloques (doble FPS) | — | Lento en clips largos | Gratis |
| Reducción de ruido | Puerta espectral con perfil de ruido estimado | — | — | Gratis |
| Cambio de voz y efectos | Sonic (tono) + efectos propios (robot, eco, sala, teléfono, radio, coro, bajo el agua) en tiempo real | — | — | Gratis |
| Texto a voz | `TextToSpeech` del sistema | Voces instaladas en el teléfono (algunas marcan 🌐 si el motor usa red) | — | Gratis |
| Música y efectos de sonido locales | Generadores procedurales propios (no son IA) | — | — | Gratis; resultado propio y libre de derechos |

## Nube (opcional, de pago)

| Función | Proveedor y endpoint usado | Qué se envía | Costo (consultar tarifa vigente) | Estado |
|---|---|---|---|---|
| Texto a video, Imagen a video (inspiración, mezcla, transformación, retrato), Historia a video (escenas) | Google Gemini API, Veo: `models/{modelo}:predictLongRunning` y sondeo de la operación. Modelo editable (por defecto `veo-3.0-generate-001`) | Prompt e imagen opcional | Por segundo de video | Cliente implementado; **no probado: no hay clave en este entorno** |
| Texto a video, Imagen a video, Video a video (VideoGen), AI Show, aumento de resolución, AI Remover en la nube | fal.ai, cola `queue.fal.run/{modelo}`; modelo editable | Prompt y archivo elegido (data URI) | Según el modelo | Cliente implementado; **no probado** |
| AI Music | ElevenLabs `POST /v1/music` (`prompt`, `music_length_ms`) | Prompt | Créditos por minuto | Cliente implementado; **no probado**; endpoint según documentación pública de 2025 |
| AI Sound Effects | ElevenLabs `POST /v1/sound-generation` | Prompt | Créditos por efecto | Cliente implementado; **no probado** |
| Clonación de voz | ElevenLabs `POST /v1/voices/add` (multipart), borrado `DELETE /v1/voices/{id}` | Muestras grabadas tras confirmar autorización | Requiere plan con clonación | Cliente implementado; **no probado** |
| Voz clonada (TTS) | ElevenLabs `POST /v1/text-to-speech/{voice_id}` | Texto | Créditos por carácter | Cliente implementado; **no probado** |

No se presupone acceso a servicios internos de Filmora ni a integraciones privadas: todo proveedor remoto lo configura el usuario con su cuenta.

## Servicio intermedio: protocolo

```
POST   {url}/v1/jobs        {op, params, inputs:[{name, mime, base64}]}   → {jobId}
GET    {url}/v1/jobs/{id}                                                → {status, progress, error?, outputs:[{url, mime}]}
DELETE {url}/v1/assets/{id}                                              → borra el trabajo y sus archivos
Cabecera: Authorization: Bearer <token>
```

`op` es el nombre de `RemoteOp` (`TEXT_TO_VIDEO`, `IMAGE_TO_VIDEO`, `VIDEO_TO_VIDEO`, `STYLE_SHOW`, `MUSIC`, `SOUND_EFFECT`, `VOICE_CLONE`, `TTS_CLONED`, `UPSCALE`, `INPAINT_VIDEO`).

Despliegue de la plantilla: `npm i -g wrangler`, `wrangler r2 bucket create zaircut-jobs`, `wrangler secret put ACCESS_TOKEN` (y `GEMINI_KEY`, `ELEVENLABS_KEY`, `FAL_KEY` según los proveedores), `wrangler deploy`. Pega la URL y el token en la app.
