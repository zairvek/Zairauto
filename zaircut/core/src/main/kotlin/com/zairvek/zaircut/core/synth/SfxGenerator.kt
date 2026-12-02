package com.zairvek.zaircut.core.synth

import com.zairvek.zaircut.core.audio.Biquad
import com.zairvek.zaircut.core.audio.Pcm
import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Efectos de sonido sintetizados en el dispositivo (sin red, sin IA). Interpreta una
 * descripción corta en español o inglés por palabras clave y genera una receta. La
 * generación por IA desde texto libre usa un proveedor externo (ver docs).
 */
object SfxGenerator {
    enum class Kind(val es: String, val en: String, val keys: List<String>) {
        WHOOSH("Zumbido de paso", "Whoosh", listOf("whoosh", "swoosh", "viento", "wind", "paso", "rapido", "fast", "transicion", "transition", "swish")),
        POP("Pop", "Pop", listOf("pop", "burbuja", "bubble", "aparece", "appear")),
        CLICK("Clic", "Click", listOf("click", "clic", "boton", "button", "tap", "toque")),
        DING("Campanita", "Ding", listOf("ding", "campana", "bell", "correcto", "correct", "notificacion", "notification", "exito", "success")),
        RISER("Subida", "Riser", listOf("riser", "subida", "tension", "build", "suspenso", "suspense", "sube")),
        IMPACT("Impacto", "Impact", listOf("impact", "impacto", "golpe", "hit", "boom", "explosion", "trueno", "thunder", "bajo", "drop")),
        GLITCH("Interferencia", "Glitch", listOf("glitch", "interferencia", "error", "digital", "falla", "static", "estatica")),
        BEEP("Pitido", "Beep", listOf("beep", "pitido", "censura", "censor", "bip", "alarma", "alarm")),
        SHUTTER("Obturador", "Shutter", listOf("camara", "camera", "foto", "photo", "shutter", "obturador")),
        TYPE("Tecleo", "Typing", listOf("teclado", "keyboard", "escribir", "typing", "type", "tecla", "maquina")),
        HEART("Latido", "Heartbeat", listOf("latido", "heart", "corazon", "heartbeat", "pulso")),
        COIN("Moneda", "Coin", listOf("moneda", "coin", "dinero", "money", "premio", "reward", "juego", "game", "punto")),
        LASER("Láser", "Laser", listOf("laser", "disparo", "shot", "zap", "sci", "espacial", "space")),
        APPLAUSE("Aplausos", "Applause", listOf("aplauso", "applause", "publico", "crowd", "clap")),
        FAIL("Fallo", "Fail", listOf("fail", "fallo", "perder", "lose", "triste", "sad", "trombone", "error")),
    }

    fun match(description: String): Kind {
        val d = Normalizer.normalize(description.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return Kind.entries.maxByOrNull { k -> k.keys.count { d.contains(it) } }?.takeIf { k -> k.keys.any { d.contains(it) } } ?: Kind.WHOOSH
    }

    fun generate(kind: Kind, seed: Long = 1, durationSec: Float = 0f, sampleRate: Int = 44100): Pcm {
        val rnd = Random(seed * 31 + kind.ordinal)
        val dur = if (durationSec > 0) durationSec.toDouble() else when (kind) {
            Kind.WHOOSH -> 0.7; Kind.POP -> 0.18; Kind.CLICK -> 0.06; Kind.DING -> 1.4; Kind.RISER -> 2.5; Kind.IMPACT -> 1.6
            Kind.GLITCH -> 0.5; Kind.BEEP -> 0.6; Kind.SHUTTER -> 0.25; Kind.TYPE -> 1.2; Kind.HEART -> 1.6; Kind.COIN -> 0.45
            Kind.LASER -> 0.35; Kind.APPLAUSE -> 2.5; Kind.FAIL -> 1.6
        } * (0.85 + 0.3 * rnd.nextDouble())
        val sr = sampleRate
        val n = (dur * sr).toInt()
        val x = FloatArray(n)
        val v = 0.9 + 0.2 * rnd.nextDouble()
        fun noise() = rnd.nextDouble() * 2 - 1
        when (kind) {
            Kind.WHOOSH -> {
                for (i in 0 until n) { val t = i.toDouble() / n; x[i] = (noise() * sin(PI * t).pow(2)).toFloat() }
                val bp = Biquad(1)
                val chunk = 256
                var i = 0
                while (i < n) { val t = i.toDouble() / n; bp.set(Biquad.Type.BANDPASS, sr, 300 + 2500 * sin(PI * t) * v, 1.2); val m = minOf(chunk, n - i); val seg = x.copyOfRange(i, i + m); bp.process(seg, m); System.arraycopy(seg, 0, x, i, m); i += m }
            }
            Kind.POP -> for (i in 0 until n) { val t = i.toDouble() / sr; x[i] = (sin(2 * PI * (600 * v + 900 * exp(-t * 40)) * t) * exp(-t * 30)).toFloat() }
            Kind.CLICK -> for (i in 0 until n) { val t = i.toDouble() / sr; x[i] = ((noise() * 0.5 + sin(2 * PI * 2000 * t)) * exp(-t * 300)).toFloat() }
            Kind.DING -> for (i in 0 until n) { val t = i.toDouble() / sr; val f = 1320 * v; x[i] = ((sin(2 * PI * f * t) + 0.5 * sin(2 * PI * f * 2.76 * t) * exp(-t * 4) + 0.3 * sin(2 * PI * f * 5.4 * t) * exp(-t * 8)) * exp(-t * 3) * 0.5).toFloat() }
            Kind.RISER -> { var ph = 0.0; for (i in 0 until n) { val t = i.toDouble() / n; ph += 2 * PI * (200 + 1800 * t * t) / sr; x[i] = ((sin(ph) * 0.4 + noise() * 0.3 * t) * t).toFloat() } }
            Kind.IMPACT -> { var ph = 0.0; for (i in 0 until n) { val t = i.toDouble() / sr; ph += 2 * PI * (40 + 90 * exp(-t * 12)) / sr; x[i] = ((sin(ph) * 0.9 + noise() * exp(-t * 25) * 0.6) * exp(-t * 2.5)).toFloat() } }
            Kind.GLITCH -> { var hold = 0.0; for (i in 0 until n) { if (i % (200 + rnd.nextInt(800)) == 0) hold = noise(); x[i] = (hold * (if ((i / 1500) % 2 == 0) 1.0 else 0.2) * 0.6).toFloat() } }
            Kind.BEEP -> for (i in 0 until n) { val t = i.toDouble() / sr; x[i] = (sin(2 * PI * 1000 * t) * 0.5 * (if (t < 0.02) t / 0.02 else 1.0) * (if (t > dur - 0.02) (dur - t) / 0.02 else 1.0)).toFloat() }
            Kind.SHUTTER -> for (i in 0 until n) { val t = i.toDouble() / sr; x[i] = (noise() * (exp(-t * 60) + 0.7 * exp(-((t - 0.1).coerceAtLeast(0.0)) * 60) * (if (t > 0.1) 1.0 else 0.0)) * 0.7).toFloat() }
            Kind.TYPE -> { val hits = (dur * 9).toInt(); for (h in 0 until hits) { val s = (h / 9.0 * sr + rnd.nextInt(sr / 30)).toInt(); for (k in 0 until sr / 25) { val i = s + k; if (i >= n) break; val t = k.toDouble() / sr; x[i] += ((noise() * 0.6 + sin(2 * PI * 1800 * t) * 0.3) * exp(-t * 200)).toFloat() } } }
            Kind.HEART -> for (beat in listOf(0.0, 0.25, 0.8, 1.05)) { val s = (beat * sr).toInt(); for (k in 0 until (0.2 * sr).toInt()) { val i = s + k; if (i >= n) break; val t = k.toDouble() / sr; x[i] += (sin(2 * PI * 55 * t) * exp(-t * 18) * 0.9).toFloat() } }
            Kind.COIN -> for (i in 0 until n) { val t = i.toDouble() / sr; val f = if (t < 0.08) 988.0 else 1319.0; x[i] = ((if (sin(2 * PI * f * t) > 0) 0.3 else -0.3) * exp(-t * 5)).toFloat() }
            Kind.LASER -> { var ph = 0.0; for (i in 0 until n) { val t = i.toDouble() / sr; ph += 2 * PI * (2500 * exp(-t * 12) + 200) / sr; x[i] = (sin(ph) * exp(-t * 6) * 0.6).toFloat() } }
            Kind.APPLAUSE -> { for (c in 0 until (dur * 40).toInt()) { val s = rnd.nextInt(n); for (k in 0 until sr / 60) { val i = s + k; if (i >= n) break; val t = k.toDouble() / sr; x[i] += (noise() * exp(-t * 120) * 0.35).toFloat() } }; for (i in 0 until n) { val t = i.toDouble() / n; x[i] *= (sin(PI * t).pow(0.5)).toFloat() } }
            Kind.FAIL -> for (note in 0 until 4) { val f0 = listOf(392.0, 370.0, 349.0, 330.0)[note]; val s = (note * 0.35 * sr).toInt(); val len = if (note == 3) (0.7 * sr).toInt() else (0.32 * sr).toInt(); for (k in 0 until len) { val i = s + k; if (i >= n) break; val t = k.toDouble() / sr; val f = f0 * (1 + if (note == 3) 0.02 * sin(2 * PI * 6 * t) else 0.0); x[i] += ((sin(2 * PI * f * t) + 0.4 * sin(4 * PI * f * t)) * 0.3 * (1 - t / (len.toDouble() / sr))).toFloat() } }
        }
        val peak = x.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0 } ?: 1f
        val g = 0.85f / peak
        val stereo = FloatArray(n * 2) { x[it / 2] * g }
        return Pcm(stereo, 2, sr)
    }
}
