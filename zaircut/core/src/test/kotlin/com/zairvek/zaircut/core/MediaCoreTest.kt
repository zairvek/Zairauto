package com.zairvek.zaircut.core

import com.zairvek.zaircut.core.anim.ClipStateEvaluator
import com.zairvek.zaircut.core.anim.KeyframeMath
import com.zairvek.zaircut.core.audio.Ducking
import com.zairvek.zaircut.core.audio.Loudness
import com.zairvek.zaircut.core.audio.NoiseReducer
import com.zairvek.zaircut.core.audio.Pcm
import com.zairvek.zaircut.core.audio.Wav
import com.zairvek.zaircut.core.beat.BeatDetector
import com.zairvek.zaircut.core.color.ColorMath
import com.zairvek.zaircut.core.color.Lut3D
import com.zairvek.zaircut.core.gif.GifEncoder
import com.zairvek.zaircut.core.model.AnimationRef
import com.zairvek.zaircut.core.model.AnimationSet
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.ColorAdjustments
import com.zairvek.zaircut.core.model.Easing
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.WordTiming
import com.zairvek.zaircut.core.speech.SpeechDiff
import com.zairvek.zaircut.core.speech.TWord
import com.zairvek.zaircut.core.subtitle.CaptionSegmenter
import com.zairvek.zaircut.core.subtitle.Cue
import com.zairvek.zaircut.core.subtitle.Srt
import com.zairvek.zaircut.core.subtitle.Vtt
import com.zairvek.zaircut.core.synth.MusicGenerator
import com.zairvek.zaircut.core.synth.SfxGenerator
import com.zairvek.zaircut.core.text.EmojiSuggester
import com.zairvek.zaircut.core.text.Keywords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class MediaCoreTest {
    @Test fun keyframeInterpolation() {
        val k = listOf(Keyframe(0, 0f, Easing.LINEAR), Keyframe(1_000_000, 10f, Easing.HOLD), Keyframe(2_000_000, 20f))
        assertEquals(5f, KeyframeMath.evaluate(k, 500_000, 0f), 1e-4f)
        assertEquals(10f, KeyframeMath.evaluate(k, 1_500_000, 0f), 1e-4f) // HOLD
        assertEquals(20f, KeyframeMath.evaluate(k, 9_000_000, 0f), 1e-4f)
        assertEquals(0f, KeyframeMath.evaluate(k, -5, 0f), 1e-4f)
    }

    @Test fun animationsAffectOpacity() {
        val c = Clip("c", ClipKind.TEXT, 0, 2_000_000, animation = AnimationSet(AnimationRef("in_fade", 500_000), AnimationRef("out_fade", 500_000)))
        assertEquals(0f, ClipStateEvaluator.evaluate(c, 0).opacity, 1e-3f)
        assertEquals(1f, ClipStateEvaluator.evaluate(c, 1_000_000).opacity, 1e-3f)
        assertTrue(ClipStateEvaluator.evaluate(c, 1_999_000).opacity < 0.05f)
    }

    @Test fun srtAndVttRoundTrip() {
        val cues = listOf(Cue(1_000_000, 2_500_000, "Hola mundo"), Cue(3_000_000, 4_000_000, "Segunda línea", secondary = "Second line"))
        val srt = Srt.write(cues)
        val back = Srt.parse(srt)
        assertEquals(2, back.size)
        assertEquals(2_500_000L, back[0].endUs)
        assertEquals("Segunda línea\nSecond line", back[1].text)
        val vtt = Vtt.write(cues.map { it.copy(speaker = "Ana") })
        val vb = Vtt.parse(vtt)
        assertEquals("Ana", vb[0].speaker)
        assertEquals("Hola mundo", vb[0].text)
        assertEquals(1_000_000L, vb[0].startUs)
    }

    @Test fun srtParsesWindowsAndBom() {
        val txt = "﻿1\r\n00:00:01,500 --> 00:00:02,000\r\n<i>Texto</i>\r\n\r\n"
        val c = Srt.parse(txt)
        assertEquals(1_500_000L, c[0].startUs); assertEquals("Texto", c[0].text)
    }

    @Test fun captionSegmentation() {
        val words = "Hola a todos. Hoy vamos a ver cómo editar un video completo desde el teléfono sin computadora".split(" ")
            .mapIndexed { i, w -> WordTiming(w, i * 300_000L, i * 300_000L + 250_000) }
        val cues = CaptionSegmenter.segment(words, CaptionSegmenter.Options(maxChars = 24))
        assertTrue(cues.size >= 3)
        assertEquals("Hola a todos.", cues[0].text)
        assertTrue(cues.all { it.text.length <= 30 })
        for (i in 1 until cues.size) assertTrue(cues[i].startUs >= cues[i - 1].endUs)
    }

    @Test fun speechDiffFindsReplacedWords() {
        val orig = "el video tiene tres partes".split(" ").mapIndexed { i, w -> TWord(w, i * 500_000L, i * 500_000L + 400_000) }
        val ch = SpeechDiff.diff(orig, "el video tiene cuatro partes")
        assertEquals(1, ch.size)
        assertEquals(3, ch[0].fromWord); assertEquals(4, ch[0].toWord); assertEquals("cuatro", ch[0].newText)
        assertEquals(1_500_000L, ch[0].startUs); assertEquals(1_900_000L, ch[0].endUs)
        assertTrue(SpeechDiff.diff(orig, "el video tiene tres partes").isEmpty())
    }

    private fun clickTrack(bpm: Int, seconds: Int, sr: Int = 22050): FloatArray {
        val x = FloatArray(sr * seconds)
        val period = 60.0 / bpm
        var t = 0.3
        while (t < seconds) {
            val s = (t * sr).toInt()
            for (i in 0 until 800) if (s + i < x.size) x[s + i] += (sin(2 * PI * 120 * i / sr) * Math.exp(-i / 150.0)).toFloat()
            t += period
        }
        val rnd = Random(1)
        for (i in x.indices) x[i] += (rnd.nextFloat() - 0.5f) * 0.01f
        return x
    }

    @Test fun beatDetectorFindsTempo() {
        val sr = 22050
        val r = BeatDetector.analyze(clickTrack(120, 12, sr), sr)
        assertTrue("bpm=${r.bpm}", abs(r.bpm - 120f) < 6f || abs(r.bpm - 60f) < 3f || abs(r.bpm - 240f) < 10f)
        assertTrue(r.beatsUs.size >= 10)
        // los pulsos caen cerca de los clics reales (0.3 s + k*0.5 s)
        val err = r.beatsUs.map { b -> val t = b / 1e6 - 0.3; abs(t - Math.round(t / 0.5) * 0.5) }.average()
        assertTrue("error medio $err", err < 0.06)
    }

    @Test fun noiseReductionImprovesSnr() {
        val sr = 16000
        val rnd = Random(3)
        val clean = FloatArray(sr * 4) { i -> if ((i / (sr / 2)) % 2 == 0) (0.5 * sin(2 * PI * 440 * i / sr)).toFloat() else 0f }
        val noisy = FloatArray(clean.size) { clean[it] + (rnd.nextFloat() - 0.5f) * 0.12f }
        val out = NoiseReducer.processMono(noisy, NoiseReducer.Options(strength = 0.9f, fftSize = 1024))
        fun noiseIn(x: FloatArray): Double { var s = 0.0; var n = 0; for (i in x.indices) if ((i / (sr / 2)) % 2 == 1) { s += x[i] * x[i]; n++ }; return s / n }
        assertTrue("ruido antes ${noiseIn(noisy)} después ${noiseIn(out)}", noiseIn(out) < noiseIn(noisy) * 0.4)
        var sig = 0.0; for (i in 0 until sr / 2) sig += out[i] * out[i]
        assertTrue("la señal se conserva", sig / (sr / 2) > 0.05)
    }

    @Test fun loudnessNormalization() {
        val sr = 44100
        val x = FloatArray(sr * 3 * 2) { (0.05 * sin(2 * PI * 1000 * (it / 2) / sr)).toFloat() }
        val g = Loudness.normalizationGain(x, 2, sr, -14.0)
        val y = FloatArray(x.size) { x[it] * g }
        assertTrue(abs(Loudness.integratedLufs(y, 2, sr) + 14.0) < 1.0 || Loudness.peak(y) > 0.85f)
    }

    @Test fun duckingEnvelopeDropsDuringVoice() {
        val voice = FloatArray(40) { if (it in 10..20) -20f else -60f }
        val env = Ducking.envelope(voice, 50_000, amountDb = -12f)
        assertTrue(env[5] > 0.99f)
        assertTrue(env[18] < 0.3f)
        assertTrue(env[39] > 0.95f)
    }

    @Test fun wavRoundTrip() {
        val pcm = Pcm(FloatArray(2000) { sin(it / 10.0).toFloat() * 0.5f }, 2, 44100)
        val bos = ByteArrayOutputStream(); Wav.write(bos, pcm)
        val back = Wav.read(ByteArrayInputStream(bos.toByteArray()))
        assertEquals(2, back.channels); assertEquals(44100, back.sampleRate)
        assertEquals(pcm.samples[100], back.samples[100], 1e-3f)
    }

    @Test fun gifIsDecodable() {
        val w = 40; val h = 30
        val bos = ByteArrayOutputStream()
        val enc = GifEncoder(bos, w, h)
        repeat(3) { f -> enc.addFrame(IntArray(w * h) { i -> val x = i % w; (0xFF shl 24) or ((x * 6 + f * 40) shl 16 and 0xFF0000) or ((i / w * 8) shl 8 and 0xFF00) or 0x40 }, 100) }
        enc.finish()
        val readers = ImageIO.getImageReadersByFormatName("gif").next()
        readers.input = ImageIO.createImageInputStream(ByteArrayInputStream(bos.toByteArray()))
        assertEquals(3, readers.getNumImages(true))
        val img = readers.read(0)
        assertEquals(w, img.width)
        val px = img.getRGB(10, 10)
        assertTrue(abs(((px shr 16) and 0xFF) - 60) < 20)
    }

    @Test fun gifDurationIsExactAtFifteenFps() {
        val bos = ByteArrayOutputStream()
        val enc = GifEncoder(bos, 4, 4)
        repeat(30) { enc.addFrame(IntArray(16) { 0xFF336699.toInt() }, 1000.0 / 15) }
        enc.finish()
        val b = bos.toByteArray()
        var totalCs = 0
        for (i in 0 until b.size - 5) if (b[i] == 0x21.toByte() && b[i + 1] == 0xF9.toByte() && b[i + 2] == 4.toByte()) totalCs += (b[i + 4].toInt() and 0xFF) or ((b[i + 5].toInt() and 0xFF) shl 8)
        assertEquals(200, totalCs)
    }

    @Test fun colorIdentityAndLut() {
        val c = floatArrayOf(0.3f, 0.5f, 0.7f)
        ColorMath.apply(c, ColorAdjustments())
        assertEquals(0.3f, c[0], 1e-5f); assertEquals(0.7f, c[2], 1e-5f)
        val lut = Lut3D(17, ColorMath.bakeLut(17, ColorAdjustments(saturation = -1f)))
        val g = lut.sample(0.8f, 0.2f, 0.2f)
        assertTrue(abs(g[0] - g[1]) < 0.02f && abs(g[1] - g[2]) < 0.02f)
        val cube = Lut3D.identity(5).toCube()
        val parsed = Lut3D.parseCube(cube)
        val s = parsed.sample(0.25f, 0.5f, 0.75f)
        assertEquals(0.25f, s[0], 1e-3f); assertEquals(0.75f, s[2], 1e-3f)
    }

    @Test fun hslRoundTrip() {
        val hsl = ColorMath.rgbToHsl(0.2f, 0.6f, 0.4f)
        val rgb = ColorMath.hslToRgb(hsl[0], hsl[1], hsl[2])
        assertEquals(0.2f, rgb[0], 1e-3f); assertEquals(0.6f, rgb[1], 1e-3f); assertEquals(0.4f, rgb[2], 1e-3f)
    }

    @Test fun autoCorrectBrightensDarkImage() {
        val dark = IntArray(1000) { val v = 20 + it % 30; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val d = ColorMath.autoCorrect(dark)
        assertTrue(d.exposure > 0.2f)
    }

    @Test fun paletteTransferMovesMean() {
        val src = IntArray(500) { 0xFF404080.toInt() }
        val ref = IntArray(500) { 0xFFC08040.toInt() }
        val lut = ColorMath.paletteTransferLut(ColorMath.labStats(src), ColorMath.labStats(ref), 17)
        val o = lut.sample(0x40 / 255f, 0x40 / 255f, 0x80 / 255f)
        assertTrue(o[0] > o[2])
    }

    @Test fun keywordsAndEmoji() {
        val words = "Hoy les cuento el secreto más importante para ganar 1000 seguidores en Instagram".split(" ")
        val k = Keywords.pick(words, 0.25f)
        val chosen = k.map { words[it] }
        assertTrue(chosen.toString(), chosen.any { it == "1000" || it == "secreto" || it == "importante" })
        assertTrue(k.none { Keywords.isStopword(words[it]) })
        assertEquals("💰", EmojiSuggester.forText("Cómo ganar dinero"))
    }

    @Test fun musicAndSfxGenerators() {
        val r = MusicGenerator.generate(MusicGenerator.Request(MusicGenerator.Mood.HAPPY, 8f, seed = 2, sampleRate = 22050))
        assertEquals(8f, r.pcm.durationUs / 1e6f, 0.1f)
        assertTrue(r.beatTimesUs.size >= 10)
        assertTrue(Loudness.peak(r.pcm.samples) in 0.1f..1.0f)
        val r2 = MusicGenerator.generate(MusicGenerator.Request(MusicGenerator.Mood.HAPPY, 8f, seed = 3, sampleRate = 22050))
        assertTrue(r.pcm.samples.contentEquals(r2.pcm.samples).not())
        assertEquals(SfxGenerator.Kind.IMPACT, SfxGenerator.match("un golpe fuerte tipo explosión"))
        assertEquals(SfxGenerator.Kind.SHUTTER, SfxGenerator.match("camera shutter click photo"))
        val s = SfxGenerator.generate(SfxGenerator.Kind.WHOOSH)
        assertTrue(Loudness.peak(s.samples) > 0.5f)
    }
}
