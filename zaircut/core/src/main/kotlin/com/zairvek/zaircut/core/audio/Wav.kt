package com.zairvek.zaircut.core.audio

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** PCM en memoria: muestras float intercaladas en -1..1. */
class Pcm(val samples: FloatArray, val channels: Int, val sampleRate: Int) {
    val frames: Int get() = samples.size / channels
    val durationUs: Long get() = frames * 1_000_000L / sampleRate

    fun mono(): FloatArray = if (channels == 1) samples else FloatArray(frames) { f ->
        var s = 0f
        for (c in 0 until channels) s += samples[f * channels + c]
        s / channels
    }
}

object Wav {
    fun write(file: File, pcm: Pcm) = file.outputStream().buffered().use { write(it, pcm) }

    fun write(out: OutputStream, pcm: Pcm) {
        val dataLen = pcm.samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36 + dataLen).put("WAVE".toByteArray())
        header.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(pcm.channels.toShort())
        header.putInt(pcm.sampleRate).putInt(pcm.sampleRate * pcm.channels * 2).putShort((pcm.channels * 2).toShort()).putShort(16)
        header.put("data".toByteArray()).putInt(dataLen)
        out.write(header.array())
        val bb = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm.samples) {
            if (bb.remaining() < 2) { out.write(bb.array(), 0, bb.position()); bb.clear() }
            bb.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        }
        out.write(bb.array(), 0, bb.position())
        out.flush()
    }

    fun read(file: File): Pcm = file.inputStream().buffered().use { read(it) }

    /** Lee WAV PCM de 16 bits, 24 bits o float de 32 bits. */
    fun read(input: InputStream): Pcm {
        val din = DataInputStream(input)
        fun le32(): Int { val b = ByteArray(4); din.readFully(b); return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int }
        fun le16(): Int { val b = ByteArray(2); din.readFully(b); return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF }
        val riff = ByteArray(4); din.readFully(riff)
        require(String(riff) == "RIFF") { "No es un WAV" }
        le32()
        val wave = ByteArray(4); din.readFully(wave)
        require(String(wave) == "WAVE") { "No es un WAV" }
        var channels = 0; var rate = 0; var bits = 0; var format = 1
        while (true) {
            val id = ByteArray(4)
            try { din.readFully(id) } catch (e: EOFException) { throw IllegalArgumentException("WAV sin datos") }
            val len = le32()
            when (String(id)) {
                "fmt " -> {
                    format = le16(); channels = le16(); rate = le32(); le32(); le16(); bits = le16()
                    if (len > 16) din.skipBytes(len - 16)
                }
                "data" -> {
                    val bytes = ByteArray(len)
                    din.readFully(bytes)
                    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    val samples = when {
                        format == 3 && bits == 32 -> FloatArray(len / 4) { bb.float }
                        bits == 16 -> FloatArray(len / 2) { bb.short / 32768f }
                        bits == 24 -> FloatArray(len / 3) {
                            val b0 = bb.get().toInt() and 0xFF; val b1 = bb.get().toInt() and 0xFF; val b2 = bb.get().toInt()
                            ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
                        }
                        else -> throw IllegalArgumentException("Formato WAV no admitido: $bits bits")
                    }
                    return Pcm(samples, channels, rate)
                }
                else -> din.skipBytes(len + (len and 1))
            }
        }
    }
}
