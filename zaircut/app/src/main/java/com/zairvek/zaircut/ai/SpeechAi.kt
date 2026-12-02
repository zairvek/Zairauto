package com.zairvek.zaircut.ai

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.speech.TWord
import com.zairvek.zaircut.core.speech.Transcript
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.engine.AudioDecoder
import com.zairvek.zaircut.engine.MediaResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.math.sqrt

/**
 * Modelos descargables para reconocimiento de voz sin conexión (Vosk, Apache 2.0).
 * Se descargan solo cuando el usuario lo pide, desde alphacephei.com.
 */
object SpeechModels {
    data class ModelInfo(val id: String, val lang: String, val nameEs: String, val url: String, val sizeMb: Int, val speaker: Boolean = false)

    val all = listOf(
        ModelInfo("vosk-model-small-es-0.42", "es", "Español (pequeño)", "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip", 39),
        ModelInfo("vosk-model-small-en-us-0.15", "en", "Inglés EE. UU. (pequeño)", "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip", 40),
        ModelInfo("vosk-model-spk-0.4", "spk", "Identificación de hablantes", "https://alphacephei.com/vosk/models/vosk-model-spk-0.4.zip", 13, speaker = true),
    )

    fun dir(context: Context) = File(context.filesDir, "models").apply { mkdirs() }
    fun installed(context: Context, m: ModelInfo) = File(dir(context), m.id).let { it.isDirectory && (it.listFiles()?.isNotEmpty() == true) }
    fun forLang(lang: String) = all.firstOrNull { it.lang == lang }
    fun sizeBytes(context: Context) = dir(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }
    fun delete(context: Context, m: ModelInfo) = File(dir(context), m.id).deleteRecursively()

    suspend fun download(context: Context, m: ModelInfo, progress: Progress) = withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()
        val tmp = File(dir(context), "${m.id}.zip.part")
        client.newCall(Request.Builder().url(m.url).build()).execute().use { r ->
            if (!r.isSuccessful) error("Descarga fallida (${r.code})")
            val body = r.body ?: error("Respuesta vacía")
            val total = body.contentLength().takeIf { it > 0 } ?: (m.sizeMb * 1_000_000L)
            body.byteStream().use { input -> tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var n: Int; var done = 0L
                while (input.read(buf).also { n = it } > 0) { checkCancel(); out.write(buf, 0, n); done += n; progress((done.toFloat() / total).coerceAtMost(0.95f), "Descargando ${done / 1_000_000} MB") }
            } }
        }
        progress(0.96f, "Descomprimiendo")
        val target = dir(context).canonicalFile
        ZipInputStream(tmp.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val f = File(target, e.name).canonicalFile
                require(f.path.startsWith(target.path + File.separator)) { "Entrada no válida" }
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
            }
        }
        tmp.delete()
        progress(1f, "")
    }
}

/** Transcripción local con Vosk: palabras con tiempos y, si hay modelo de hablantes, separación por voz. */
class Transcriber(private val context: Context, private val resolver: MediaResolver) {
    suspend fun transcribe(p: com.zairvek.zaircut.core.model.Project, clip: Clip, lang: String, detectSpeakers: Boolean, progress: Progress): Transcript = withContext(Dispatchers.Default) {
        val info = SpeechModels.forLang(lang) ?: error("Idioma no disponible: $lang")
        if (!SpeechModels.installed(context, info)) error("Falta el modelo de voz \"${info.nameEs}\" (${info.sizeMb} MB). Descárgalo en Ajustes → Modelos o desde esta herramienta.")
        val src = clip.source ?: error("El clip no tiene audio")
        val asset = p.asset(src.mediaId) ?: error("Recurso no encontrado")
        val pcm = AudioDecoder.decode(context, resolver.uriFor(asset), src.inUs, src.outUs, targetRate = 16000, mono = true, progress = { progress(it * 0.25f, "Decodificando audio") })
        val model = Model(File(SpeechModels.dir(context), info.id).absolutePath)
        val spkInfo = SpeechModels.all.first { it.speaker }
        val spk = if (detectSpeakers && SpeechModels.installed(context, spkInfo)) SpeakerModel(File(SpeechModels.dir(context), spkInfo.id).absolutePath) else null
        val words = ArrayList<TWord>()
        val utterSpk = ArrayList<Pair<IntRange, FloatArray>>()
        try {
            val rec = if (spk != null) Recognizer(model, 16000f, spk) else Recognizer(model, 16000f)
            rec.setWords(true)
            rec.use { r ->
                val chunk = 4000
                val shorts = ShortArray(chunk)
                var pos = 0
                fun collect(json: String) {
                    val o = JSONObject(json)
                    val arr = o.optJSONArray("result") ?: return
                    val start = words.size
                    for (i in 0 until arr.length()) {
                        val w = arr.getJSONObject(i)
                        words += TWord(w.getString("word"), (w.getDouble("start") * 1e6).toLong(), (w.getDouble("end") * 1e6).toLong(), w.optDouble("conf", 1.0).toFloat())
                    }
                    o.optJSONArray("spk")?.let { v -> utterSpk += (start until words.size) to FloatArray(v.length()) { k -> v.getDouble(k).toFloat() } }
                }
                while (pos < pcm.samples.size) {
                    checkCancel()
                    val n = minOf(chunk, pcm.samples.size - pos)
                    for (i in 0 until n) shorts[i] = (pcm.samples[pos + i].coerceIn(-1f, 1f) * 32767).toInt().toShort()
                    if (r.acceptWaveForm(shorts, n)) collect(r.result)
                    pos += n
                    progress(0.25f + 0.7f * pos / pcm.samples.size, "Reconociendo")
                }
                collect(r.finalResult)
            }
        } finally { model.close(); spk?.close() }
        // hablantes: agrupar vectores por similitud del coseno
        val labeled = if (utterSpk.isNotEmpty()) {
            val centers = ArrayList<FloatArray>()
            val spkOf = IntArray(words.size) { -1 }
            for ((range, v) in utterSpk) {
                var best = -1; var bestSim = 0.55f
                centers.forEachIndexed { i, c -> val s = cosine(c, v); if (s > bestSim) { bestSim = s; best = i } }
                if (best < 0) { centers += v; best = centers.size - 1 }
                for (i in range) spkOf[i] = best
            }
            words.mapIndexed { i, w -> w.copy(speaker = if (spkOf[i] >= 0) "H${spkOf[i] + 1}" else null) }
        } else words
        // tiempos del tramo -> tiempos de la línea de tiempo (velocidad incluida)
        val mapped = labeled.map { w ->
            val s = clip.startUs + SpeedMath.sourceToOutputUs(w.startUs, src.lengthUs, clip.speed)
            val e = clip.startUs + SpeedMath.sourceToOutputUs(w.endUs, src.lengthUs, clip.speed)
            w.copy(startUs = s, endUs = maxOf(e, s + 50_000))
        }
        progress(1f, "")
        Transcript(lang, "vosk:${info.id}", mapped, System.currentTimeMillis())
    }

    private fun cosine(a: FloatArray, b: FloatArray): Float {
        var d = 0f; var na = 0f; var nb = 0f
        for (i in 0 until minOf(a.size, b.size)) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        return d / (sqrt(na) * sqrt(nb) + 1e-9f)
    }
}

/** Traducción en el dispositivo con ML Kit (el modelo de idioma se descarga una vez, ~30 MB). */
object TranslatorAi {
    fun code(lang: String): String = when (lang) { "es" -> TranslateLanguage.SPANISH; "en" -> TranslateLanguage.ENGLISH; "pt" -> TranslateLanguage.PORTUGUESE; "fr" -> TranslateLanguage.FRENCH; "de" -> TranslateLanguage.GERMAN; "it" -> TranslateLanguage.ITALIAN; else -> TranslateLanguage.fromLanguageTag(lang) ?: TranslateLanguage.ENGLISH }
    val supported = listOf("es" to "Español", "en" to "English", "pt" to "Português", "fr" to "Français", "de" to "Deutsch", "it" to "Italiano")

    suspend fun translate(texts: List<String>, from: String, to: String, wifiOnly: Boolean, progress: Progress): List<String> {
        val t = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(code(from)).setTargetLanguage(code(to)).build())
        try {
            progress(0f, "Preparando modelo de traducción")
            t.downloadModelIfNeeded(DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()).await()
            return texts.mapIndexed { i, s -> checkCancel(); progress((i + 1f) / texts.size, ""); if (s.isBlank()) s else t.translate(s).await() }
        } finally { t.close() }
    }

    suspend fun downloadedModels(): List<String> = RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }
    suspend fun deleteModel(lang: String) { RemoteModelManager.getInstance().deleteDownloadedModel(TranslateRemoteModel.Builder(lang).build()).await() }
}

/** Texto a voz con el motor del sistema (local si el idioma está instalado en el teléfono). */
class TtsEngine(private val context: Context) {
    private var tts: TextToSpeech? = null

    suspend fun init(): TextToSpeech = tts ?: suspendCancellableCoroutine { cont ->
        var created: TextToSpeech? = null
        created = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) { tts = created; cont.resume(created!!) } else cont.resume(created!!)
        }
    }

    suspend fun voices(lang: String): List<Voice> {
        val t = init()
        return (t.voices ?: emptySet()).filter { it.locale.language == lang && !it.isNetworkConnectionRequired }.sortedBy { it.name } +
            (t.voices ?: emptySet()).filter { it.locale.language == lang && it.isNetworkConnectionRequired }.sortedBy { it.name }
    }

    suspend fun speak(text: String, voice: Voice?, rate: Float, pitch: Float) {
        val t = init()
        voice?.let { t.voice = it }
        t.setSpeechRate(rate); t.setPitch(pitch)
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview")
    }

    fun stop() { tts?.stop() }

    suspend fun synthesize(text: String, voice: Voice?, rate: Float, pitch: Float, out: File): File {
        val t = init()
        voice?.let { t.voice = it } ?: t.setLanguage(Locale.getDefault())
        t.setSpeechRate(rate); t.setPitch(pitch)
        return suspendCancellableCoroutine { cont ->
            val id = "tts_" + System.nanoTime()
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(out) }
                @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resumeWith(Result.failure(IllegalStateException("El motor de voz falló"))) }
                override fun onError(utteranceId: String?, errorCode: Int) { if (utteranceId == id && cont.isActive) cont.resumeWith(Result.failure(IllegalStateException("El motor de voz falló ($errorCode)"))) }
            })
            val r = t.synthesizeToFile(text, Bundle(), out, id)
            if (r != TextToSpeech.SUCCESS && cont.isActive) cont.resumeWith(Result.failure(IllegalStateException("No se pudo sintetizar")))
        }
    }

    fun shutdown() { tts?.shutdown(); tts = null }
}
