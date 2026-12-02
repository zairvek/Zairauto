package com.zairvek.zaircut.engine.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.core.anim.KeyframeMath
import com.zairvek.zaircut.core.audio.Equalizer
import com.zairvek.zaircut.core.audio.GainEnvelope
import com.zairvek.zaircut.core.audio.Limiter
import com.zairvek.zaircut.core.audio.VoiceFx
import com.zairvek.zaircut.core.model.AudioProps
import com.zairvek.zaircut.core.model.VoiceEffect
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Curva de ganancia en función del tiempo de la línea de tiempo (reducción bajo la voz). */
fun interface GainCurve { fun gainAt(timelineUs: Long): Float }

data class ClipAudioParams(
    val props: AudioProps,
    /** Inicio del clip en la línea de tiempo y su duración. */
    val clipStartUs: Long,
    val clipDurationUs: Long,
    /** Volumen de pista × silencio de pista. */
    val trackGain: Float,
    /** Ganancia de normalización precalculada (1 = sin cambio). */
    val normalizeGain: Float = 1f,
    val ducking: GainCurve? = null,
    /** Silenciar por completo (clip o pista silenciados, o audio reemplazado). */
    val silent: Boolean = false,
)

/**
 * Procesa el audio de un clip: volumen con keyframes, fundidos, ecualizador, efectos de voz,
 * normalización, reducción bajo la voz y limitador. Admite PCM de 16 bits y float.
 */
@UnstableApi
class ClipAudioProcessor(private val p: ClipAudioParams) : BaseAudioProcessor() {
    private var channels = 2
    private var rate = 44100
    private var floatPcm = false
    private var framesSinceFlush = 0L
    private var basePositionUs = 0L
    private var eq: Equalizer? = null
    private var limiter: Limiter? = null
    private var voice: VoiceFx? = null
    private var work = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        channels = inputAudioFormat.channelCount
        rate = inputAudioFormat.sampleRate
        floatPcm = enc == C.ENCODING_PCM_FLOAT
        setupDsp()
        return inputAudioFormat
    }

    private fun setupDsp() {
        val props = p.props
        eq = if (props.eq.enabled) Equalizer(channels, rate).also { it.setGains(props.eq.gainsDb) } else null
        limiter = if (props.limiter || props.normalize) Limiter(channels, rate, -1f) else null
        val kind = when (props.voiceEffect) {
            VoiceEffect.ROBOT -> VoiceFx.Kind.ROBOT
            VoiceEffect.ECHO -> VoiceFx.Kind.ECHO
            VoiceEffect.REVERB_HALL -> VoiceFx.Kind.REVERB
            VoiceEffect.TELEPHONE -> VoiceFx.Kind.TELEPHONE
            VoiceEffect.RADIO -> VoiceFx.Kind.RADIO
            VoiceEffect.UNDERWATER -> VoiceFx.Kind.UNDERWATER
            VoiceEffect.CHORUS -> VoiceFx.Kind.CHORUS
            else -> VoiceFx.Kind.NONE
        }
        voice = if (kind != VoiceFx.Kind.NONE) VoiceFx(channels, rate, kind) else null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val bytesPerSample = if (floatPcm) 4 else 2
        val samples = bytes / bytesPerSample
        val frames = samples / channels
        if (work.size < samples) work = FloatArray(samples)
        val inBuf = inputBuffer.order(ByteOrder.nativeOrder())
        if (floatPcm) for (i in 0 until samples) work[i] = inBuf.getFloat() else for (i in 0 until samples) work[i] = inBuf.getShort() / 32768f

        val props = p.props
        if (p.silent) {
            java.util.Arrays.fill(work, 0, samples, 0f)
        } else {
            val startUs = basePositionUs + framesSinceFlush * 1_000_000L / rate
            // ganancia por bloques de 64 muestras (suave y barata)
            var f = 0
            while (f < frames) {
                val n = minOf(64, frames - f)
                val localUs = startUs + (f + n / 2) * 1_000_000L / rate
                val kfVol = if (props.volumeKeyframes.isNotEmpty()) KeyframeMath.evaluate(props.volumeKeyframes, localUs, props.volume) else null
                var g = GainEnvelope.gainAt(localUs, p.clipDurationUs, props.volume, props.fadeInUs, props.fadeOutUs, kfVol) * p.trackGain * p.normalizeGain
                p.ducking?.let { g *= it.gainAt(p.clipStartUs + localUs) }
                for (k in f * channels until (f + n) * channels) work[k] *= g
                f += n
            }
            voice?.process(work, frames)
            eq?.process(work, frames)
            limiter?.process(work, frames)
        }
        framesSinceFlush += frames

        val out = replaceOutputBuffer(bytes).order(ByteOrder.nativeOrder())
        if (floatPcm) for (i in 0 until samples) out.putFloat(work[i]) else for (i in 0 until samples) out.putShort((work[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        out.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        // Tras un salto en la vista previa, la posición del flujo indica dónde continúa el clip.
        val off = streamMetadata.positionOffsetUs
        basePositionUs = if (off in 0..(p.clipDurationUs + 500_000)) off else 0
        framesSinceFlush = 0
        eq?.reset(); limiter?.reset()
        if (voice != null) setupDsp()
    }

    override fun onReset() {
        framesSinceFlush = 0
        basePositionUs = 0
    }
}
