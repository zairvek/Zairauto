package com.zairvek.zaircut.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.zairvek.zaircut.core.audio.Pcm
import java.nio.ByteOrder
import kotlin.math.min

/** Decodifica la pista de audio de cualquier archivo (audio o video) a PCM float. */
object AudioDecoder {
    class NoAudioException : IllegalStateException("El archivo no tiene pista de audio")

    fun decode(
        context: Context,
        uri: Uri,
        startUs: Long = 0,
        endUs: Long = Long.MAX_VALUE,
        targetRate: Int = 0,
        mono: Boolean = false,
        progress: ((Float) -> Unit)? = null,
        cancelled: () -> Boolean = { false },
    ): Pcm {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw NoAudioException()
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            val stop = min(endUs, if (durUs > 0) durUs else Long.MAX_VALUE)
            if (startUs > 0) ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0)
            codec.start()
            var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var floatOut = false
            val out = FloatArrayBuilder()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (cancelled()) { codec.stop(); codec.release(); throw InterruptedException() }
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0 || ex.sampleTime > stop) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0); ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        floatOut = of.containsKey(MediaFormat.KEY_PCM_ENCODING) && of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    oi >= 0 -> {
                        if (info.size > 0 && info.presentationTimeUs >= startUs - 100_000) {
                            val b = codec.getOutputBuffer(oi)!!.order(ByteOrder.nativeOrder())
                            b.position(info.offset); b.limit(info.offset + info.size)
                            // recortar el inicio con precisión de muestra
                            val skipFrames = if (info.presentationTimeUs < startUs) ((startUs - info.presentationTimeUs) * rate / 1_000_000L).toInt() else 0
                            var frameIdx = 0
                            if (floatOut) {
                                val fb = b.asFloatBuffer()
                                while (fb.remaining() >= channels) { if (frameIdx++ >= skipFrames) for (c in 0 until channels) out.add(fb.get()) else for (c in 0 until channels) fb.get() }
                            } else {
                                val sb = b.asShortBuffer()
                                while (sb.remaining() >= channels) { if (frameIdx++ >= skipFrames) for (c in 0 until channels) out.add(sb.get() / 32768f) else for (c in 0 until channels) sb.get() }
                            }
                            if (durUs > 0) progress?.invoke(((info.presentationTimeUs - startUs).toFloat() / (min(stop, durUs) - startUs).coerceAtLeast(1)).coerceIn(0f, 1f))
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || info.presentationTimeUs > stop) outputDone = true
                    }
                }
            }
            codec.stop(); codec.release()
            var samples = out.toArray()
            // recortar el final
            if (stop != Long.MAX_VALUE) {
                val maxFrames = ((stop - startUs) * rate / 1_000_000L).toInt()
                if (samples.size / channels > maxFrames) samples = samples.copyOf(maxFrames * channels)
            }
            var pcm = Pcm(samples, channels, rate)
            if (mono && channels > 1) pcm = Pcm(pcm.mono(), 1, rate)
            if (targetRate > 0 && targetRate != rate) pcm = resample(pcm, targetRate)
            return pcm
        } finally {
            ex.release()
        }
    }

    fun resample(p: Pcm, rate: Int): Pcm {
        val ratio = p.sampleRate.toDouble() / rate
        val frames = (p.frames / ratio).toInt()
        val out = FloatArray(frames * p.channels)
        for (f in 0 until frames) {
            val src = f * ratio
            val i = src.toInt(); val fr = (src - i).toFloat()
            for (c in 0 until p.channels) {
                val a = p.samples.getOrElse(i * p.channels + c) { 0f }
                val b = p.samples.getOrElse((i + 1) * p.channels + c) { a }
                out[f * p.channels + c] = a + (b - a) * fr
            }
        }
        return Pcm(out, p.channels, rate)
    }

    class FloatArrayBuilder {
        private var a = FloatArray(1 shl 16)
        private var n = 0
        fun add(v: Float) { if (n == a.size) a = a.copyOf(a.size * 2); a[n++] = v }
        fun toArray(): FloatArray = a.copyOf(n)
    }
}
