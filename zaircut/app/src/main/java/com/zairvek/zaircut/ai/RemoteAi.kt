package com.zairvek.zaircut.ai

import android.content.Context
import android.util.Base64
import com.zairvek.zaircut.data.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Generación remota. ZairCut no incluye claves en la APK. Dos formas de uso:
 *  - Servicio intermedio propio (proxy): guarda las claves compartidas en el servidor.
 *  - Clave personal: el usuario pega su clave, se cifra con el Android Keystore.
 * Antes de enviar archivos o consumir créditos, la interfaz muestra qué se envía, a quién y el costo.
 */
enum class Provider(val id: String, val label: String, val host: String, val secretName: String) {
    PROXY("proxy", "Servicio intermedio ZairCut (propio)", "", "proxy_token"),
    GEMINI("gemini", "Google Gemini API (Veo)", "generativelanguage.googleapis.com", "gemini_key"),
    ELEVENLABS("elevenlabs", "ElevenLabs", "api.elevenlabs.io", "elevenlabs_key"),
    FAL("fal", "fal.ai", "queue.fal.run", "fal_key"),
}

/** Operaciones remotas disponibles y el proveedor que las atiende. */
enum class RemoteOp(val es: String, val providers: List<Provider>, val costEs: String) {
    TEXT_TO_VIDEO("Texto a video", listOf(Provider.PROXY, Provider.GEMINI, Provider.FAL), "Veo/Gemini API y fal.ai cobran por segundo de video generado (consulta la tarifa vigente de tu cuenta)."),
    IMAGE_TO_VIDEO("Imagen a video", listOf(Provider.PROXY, Provider.GEMINI, Provider.FAL), "Cobro por segundo de video generado."),
    VIDEO_TO_VIDEO("Video a video", listOf(Provider.PROXY, Provider.FAL), "Cobro por segundo procesado; depende del modelo elegido en fal.ai."),
    STYLE_SHOW("AI Show (transformar con estilo)", listOf(Provider.PROXY, Provider.FAL), "Cobro por imagen o video generado."),
    MUSIC("AI Music", listOf(Provider.PROXY, Provider.ELEVENLABS), "ElevenLabs cobra créditos por minuto de música generada."),
    SOUND_EFFECT("AI Sound Effects", listOf(Provider.PROXY, Provider.ELEVENLABS), "ElevenLabs cobra créditos por efecto generado."),
    VOICE_CLONE("Clonación de voz", listOf(Provider.PROXY, Provider.ELEVENLABS), "Requiere plan de ElevenLabs con clonación de voz."),
    TTS_CLONED("Voz clonada (texto a voz)", listOf(Provider.PROXY, Provider.ELEVENLABS), "Créditos por carácter."),
    UPSCALE("Aumento de resolución con IA", listOf(Provider.PROXY, Provider.FAL), "Cobro por segundo de video procesado."),
    INPAINT_VIDEO("AI Remover en la nube", listOf(Provider.PROXY, Provider.FAL), "Cobro por segundo de video procesado."),
}

@Serializable
data class RemoteAsset(val id: String, val provider: String, val kind: String, val remoteId: String, val description: String, val createdAtMs: Long, val deletable: Boolean)

class RemoteAiException(message: String) : Exception(message)

class RemoteAi(private val context: Context, private val secrets: SecretStore, private val proxyUrl: () -> String) {
    private val http = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(180, TimeUnit.SECONDS).writeTimeout(180, TimeUnit.SECONDS).build()
    private val json = "application/json".toMediaType()
    private val registry = File(context.filesDir, "remote_assets.json")

    fun configured(p: Provider): Boolean = when (p) {
        Provider.PROXY -> proxyUrl().isNotBlank()
        else -> secrets.has(p.secretName)
    }

    fun available(op: RemoteOp): List<Provider> = op.providers.filter { configured(it) }

    private fun key(p: Provider) = secrets.get(p.secretName) ?: throw RemoteAiException("Falta la clave de ${p.label}. Configúrala en Ajustes → Servicios de IA.")

    // ---------------------------------------------------------------- registro de contenido remoto
    fun remoteAssets(): List<RemoteAsset> = runCatching { com.zairvek.zaircut.core.model.ProjectJson.json.decodeFromString(ListSerializer(RemoteAsset.serializer()), registry.readText()) }.getOrDefault(emptyList())
    private fun record(a: RemoteAsset) = registry.writeText(com.zairvek.zaircut.core.model.ProjectJson.json.encodeToString(ListSerializer(RemoteAsset.serializer()), remoteAssets() + a))
    private fun forget(id: String) = registry.writeText(com.zairvek.zaircut.core.model.ProjectJson.json.encodeToString(ListSerializer(RemoteAsset.serializer()), remoteAssets().filter { it.id != id }))

    /** Borra el contenido remoto cuando el proveedor lo permite (p. ej. voces clonadas). */
    suspend fun deleteRemote(a: RemoteAsset) = withContext(Dispatchers.IO) {
        when (a.provider) {
            Provider.ELEVENLABS.id -> if (a.kind == "voice") {
                val r = http.newCall(Request.Builder().url("https://api.elevenlabs.io/v1/voices/${a.remoteId}").delete().header("xi-api-key", key(Provider.ELEVENLABS)).build()).execute()
                r.use { if (!it.isSuccessful && it.code != 404) throw RemoteAiException("No se pudo borrar (${it.code})") }
            }
            Provider.PROXY.id -> {
                val r = http.newCall(Request.Builder().url(proxyUrl().trimEnd('/') + "/v1/assets/${a.remoteId}").delete().apply { secrets.get(Provider.PROXY.secretName)?.let { header("Authorization", "Bearer $it") } }.build()).execute()
                r.use { if (!it.isSuccessful && it.code != 404) throw RemoteAiException("No se pudo borrar (${it.code})") }
            }
        }
        forget(a.id)
    }

    // ---------------------------------------------------------------- proxy genérico
    /**
     * Protocolo del servicio intermedio (ver docs/SERVICIOS_IA.md):
     * POST {proxy}/v1/jobs {op, params, inputs:[{name, mime, base64}]} -> {jobId}
     * GET  {proxy}/v1/jobs/{jobId} -> {status: queued|running|done|error, progress, error?, outputs:[{url, mime}]}
     */
    private suspend fun proxyJob(op: RemoteOp, params: JSONObject, inputs: List<File>, out: File, progress: Progress): File = withContext(Dispatchers.IO) {
        val base = proxyUrl().trimEnd('/')
        val body = JSONObject().put("op", op.name).put("params", params).put("inputs", JSONArray().apply {
            inputs.forEach { f -> put(JSONObject().put("name", f.name).put("mime", mimeOf(f)).put("base64", Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))) }
        })
        val auth = secrets.get(Provider.PROXY.secretName)
        val r = http.newCall(Request.Builder().url("$base/v1/jobs").post(body.toString().toRequestBody(json)).apply { auth?.let { header("Authorization", "Bearer $it") } }.build()).execute()
        val jobId = r.use { if (!it.isSuccessful) throw RemoteAiException("El servicio respondió ${it.code}: ${it.body?.string()?.take(200)}"); JSONObject(it.body!!.string()).getString("jobId") }
        record(RemoteAsset("ra_" + System.currentTimeMillis(), Provider.PROXY.id, op.name, jobId, op.es, System.currentTimeMillis(), true))
        while (true) {
            checkCancel(); delay(3000)
            val s = http.newCall(Request.Builder().url("$base/v1/jobs/$jobId").apply { auth?.let { header("Authorization", "Bearer $it") } }.build()).execute().use { JSONObject(it.body!!.string()) }
            when (s.optString("status")) {
                "done" -> { download(s.getJSONArray("outputs").getJSONObject(0).getString("url"), out, null); return@withContext out }
                "error" -> throw RemoteAiException(s.optString("error", "Error del servicio"))
                else -> progress(s.optDouble("progress", -1.0).toFloat(), s.optString("status"))
            }
        }
        @Suppress("UNREACHABLE_CODE") out
    }

    private fun mimeOf(f: File) = when (f.extension.lowercase()) { "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "mp4" -> "video/mp4"; "wav" -> "audio/wav"; "m4a" -> "audio/mp4"; "mp3" -> "audio/mpeg"; else -> "application/octet-stream" }

    private fun download(url: String, out: File, headerKey: Pair<String, String>?) {
        val r = http.newCall(Request.Builder().url(url).apply { headerKey?.let { header(it.first, it.second) } }.build()).execute()
        r.use { if (!it.isSuccessful) throw RemoteAiException("No se pudo descargar el resultado (${it.code})"); it.body!!.byteStream().use { i -> out.outputStream().use { o -> i.copyTo(o) } } }
    }

    // ---------------------------------------------------------------- Veo (Gemini API)
    /** Video desde texto o imagen con Veo. El modelo se puede cambiar en Ajustes. */
    suspend fun veo(prompt: String, image: File?, aspect: String, durationSec: Int, model: String, out: File, progress: Progress): File = withContext(Dispatchers.IO) {
        val k = key(Provider.GEMINI)
        val instance = JSONObject().put("prompt", prompt)
        image?.let { instance.put("image", JSONObject().put("bytesBase64Encoded", Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)).put("mimeType", mimeOf(it))) }
        val body = JSONObject().put("instances", JSONArray().put(instance)).put("parameters", JSONObject().put("aspectRatio", aspect).put("durationSeconds", durationSec))
        val start = http.newCall(Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$model:predictLongRunning").header("x-goog-api-key", k).post(body.toString().toRequestBody(json)).build()).execute()
        val opName = start.use { if (!it.isSuccessful) throw RemoteAiException("Veo respondió ${it.code}: ${it.body?.string()?.take(300)}"); JSONObject(it.body!!.string()).getString("name") }
        var waited = 0
        while (true) {
            checkCancel(); delay(8000); waited += 8
            val s = http.newCall(Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/$opName").header("x-goog-api-key", k).build()).execute().use { JSONObject(it.body!!.string()) }
            progress((waited / 120f).coerceAtMost(0.95f), "Generando en Google")
            if (s.optBoolean("done")) {
                s.optJSONObject("error")?.let { throw RemoteAiException(it.optString("message", "Error de Veo")) }
                val uri = s.getJSONObject("response").getJSONObject("generateVideoResponse").getJSONArray("generatedSamples").getJSONObject(0).getJSONObject("video").getString("uri")
                download(uri, out, "x-goog-api-key" to k)
                return@withContext out
            }
        }
        @Suppress("UNREACHABLE_CODE") out
    }

    // ---------------------------------------------------------------- ElevenLabs
    suspend fun elevenSfx(prompt: String, seconds: Float?, out: File): File = withContext(Dispatchers.IO) {
        val body = JSONObject().put("text", prompt).apply { seconds?.let { put("duration_seconds", it.toDouble()) } }
        post11("https://api.elevenlabs.io/v1/sound-generation", body, out)
    }

    suspend fun elevenMusic(prompt: String, lengthMs: Int, out: File): File = withContext(Dispatchers.IO) {
        post11("https://api.elevenlabs.io/v1/music", JSONObject().put("prompt", prompt).put("music_length_ms", lengthMs), out)
    }

    suspend fun elevenTts(text: String, voiceId: String, out: File): File = withContext(Dispatchers.IO) {
        post11("https://api.elevenlabs.io/v1/text-to-speech/$voiceId", JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2"), out)
    }

    private fun post11(url: String, body: JSONObject, out: File): File {
        val r = http.newCall(Request.Builder().url(url).header("xi-api-key", key(Provider.ELEVENLABS)).header("Accept", "audio/mpeg").post(body.toString().toRequestBody(json)).build()).execute()
        r.use { if (!it.isSuccessful) throw RemoteAiException("ElevenLabs respondió ${it.code}: ${it.body?.string()?.take(300)}"); it.body!!.byteStream().use { i -> out.outputStream().use { o -> i.copyTo(o) } } }
        return out
    }

    /** Crea una voz clonada a partir de muestras grabadas por el usuario (con su consentimiento). */
    suspend fun elevenCloneVoice(name: String, samples: List<File>, description: String): String = withContext(Dispatchers.IO) {
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("name", name).addFormDataPart("description", description)
        samples.forEach { f -> mb.addFormDataPart("files", f.name, f.asRequestBody(mimeOf(f).toMediaType())) }
        val r = http.newCall(Request.Builder().url("https://api.elevenlabs.io/v1/voices/add").header("xi-api-key", key(Provider.ELEVENLABS)).post(mb.build()).build()).execute()
        val id = r.use { if (!it.isSuccessful) throw RemoteAiException("ElevenLabs respondió ${it.code}: ${it.body?.string()?.take(300)}"); JSONObject(it.body!!.string()).getString("voice_id") }
        record(RemoteAsset("ra_" + System.currentTimeMillis(), Provider.ELEVENLABS.id, "voice", id, "Voz clonada: $name", System.currentTimeMillis(), true))
        id
    }

    // ---------------------------------------------------------------- fal.ai (cola genérica)
    /**
     * Ejecuta un modelo de fal.ai. [model] es el identificador (configurable en Ajustes) y [input]
     * el JSON de entrada del modelo. Los archivos se envían como data URI.
     */
    suspend fun fal(model: String, input: JSONObject, out: File, progress: Progress): File = withContext(Dispatchers.IO) {
        val k = key(Provider.FAL)
        val r = http.newCall(Request.Builder().url("https://queue.fal.run/$model").header("Authorization", "Key $k").post(input.toString().toRequestBody(json)).build()).execute()
        val sub = r.use { if (!it.isSuccessful) throw RemoteAiException("fal.ai respondió ${it.code}: ${it.body?.string()?.take(300)}"); JSONObject(it.body!!.string()) }
        val statusUrl = sub.getString("status_url"); val responseUrl = sub.getString("response_url")
        record(RemoteAsset("ra_" + System.currentTimeMillis(), Provider.FAL.id, model, sub.optString("request_id"), "fal.ai $model", System.currentTimeMillis(), false))
        while (true) {
            checkCancel(); delay(4000)
            val s = http.newCall(Request.Builder().url(statusUrl).header("Authorization", "Key $k").build()).execute().use { JSONObject(it.body!!.string()) }
            when (s.optString("status")) {
                "COMPLETED" -> break
                "IN_QUEUE" -> progress(-1f, "En cola (posición ${s.optInt("queue_position")})")
                else -> progress(-1f, "Procesando")
            }
        }
        val res = http.newCall(Request.Builder().url(responseUrl).header("Authorization", "Key $k").build()).execute().use { JSONObject(it.body!!.string()) }
        val url = findUrl(res) ?: throw RemoteAiException("La respuesta no contiene un archivo")
        download(url, out, null)
        out
    }

    private fun findUrl(o: Any?): String? = when (o) {
        is JSONObject -> o.optString("url").takeIf { it.startsWith("http") } ?: o.keys().asSequence().firstNotNullOfOrNull { findUrl(o.opt(it)) }
        is JSONArray -> (0 until o.length()).firstNotNullOfOrNull { findUrl(o.opt(it)) }
        else -> null
    }

    fun dataUri(f: File) = "data:${mimeOf(f)};base64," + Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)

    /** Punto de entrada común: elige proveedor y ejecuta la operación. */
    suspend fun run(op: RemoteOp, provider: Provider, params: JSONObject, inputs: List<File>, out: File, progress: Progress): File = when (provider) {
        Provider.PROXY -> proxyJob(op, params, inputs, out, progress)
        Provider.GEMINI -> veo(params.optString("prompt"), inputs.firstOrNull(), params.optString("aspect", "16:9"), params.optInt("duration", 8), params.optString("model", "veo-3.0-generate-001"), out, progress)
        Provider.ELEVENLABS -> when (op) {
            RemoteOp.SOUND_EFFECT -> elevenSfx(params.optString("prompt"), params.optDouble("seconds", 0.0).toFloat().takeIf { it > 0f }, out)
            RemoteOp.MUSIC -> elevenMusic(params.optString("prompt"), params.optInt("lengthMs", 30_000), out)
            RemoteOp.TTS_CLONED -> elevenTts(params.optString("text"), params.getString("voiceId"), out)
            else -> throw RemoteAiException("Operación no admitida por ElevenLabs")
        }
        Provider.FAL -> {
            val input = JSONObject(params.optString("input", "{}"))
            inputs.forEachIndexed { i, f -> input.put(params.optJSONArray("fileFields")?.optString(i) ?: (if (f.extension == "mp4") "video_url" else "image_url"), dataUri(f)) }
            if (params.has("prompt")) input.put("prompt", params.getString("prompt"))
            fal(params.getString("model"), input, out, progress)
        }
    }
}
