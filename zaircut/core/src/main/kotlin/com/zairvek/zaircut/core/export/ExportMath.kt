package com.zairvek.zaircut.core.export

import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.ExportSettings
import com.zairvek.zaircut.core.model.VideoCodec
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object ExportMath {
    val RESOLUTIONS = listOf(480, 720, 1080, 1440, 2160)
    val FPS = listOf(24, 25, 30, 50, 60)

    /** Bitrate recomendado (bps) según píxeles por segundo y códec. */
    fun recommendedBitrate(width: Int, height: Int, fps: Int, codec: VideoCodec): Int {
        val bpp = if (codec == VideoCodec.H265) 0.065 else 0.1
        val motionFactor = if (fps > 30) 0.8 else 1.0
        return (width.toLong() * height * fps * bpp * motionFactor).roundToLong().coerceIn(1_000_000, 100_000_000).toInt()
    }

    fun outputSize(canvas: CanvasSettings, s: ExportSettings): Pair<Int, Int> = canvas.sizeFor(s.shortSide)

    fun videoBitrate(canvas: CanvasSettings, s: ExportSettings): Int {
        val (w, h) = outputSize(canvas, s)
        return if (s.videoBitrate > 0) s.videoBitrate else recommendedBitrate(w, h, s.fps, s.codec)
    }

    /** Tamaño estimado del archivo en bytes (contenedor incluido). */
    fun estimateBytes(durationUs: Long, videoBps: Int, audioBps: Int, hasVideo: Boolean = true): Long {
        val bits = (if (hasVideo) videoBps.toLong() else 0L) + audioBps
        return (bits * durationUs / 1_000_000.0 / 8 * 1.02 + 64 * 1024).roundToLong()
    }

    /** Espacio necesario: estimación con margen para picos del codificador y archivos temporales. */
    fun requiredFreeBytes(estimate: Long): Long = (estimate * 1.5).roundToLong() + 100L * 1024 * 1024

    fun hasEnoughSpace(freeBytes: Long, estimate: Long) = freeBytes >= requiredFreeBytes(estimate)

    /** Tiempo restante estimado a partir del avance; null si aún no se puede calcular. */
    fun etaMs(elapsedMs: Long, progress: Float): Long? {
        if (progress < 0.03f || elapsedMs < 1500) return null
        val total = elapsedMs / progress
        return (total - elapsedMs).roundToLong().coerceAtLeast(0)
    }

    fun humanBytes(b: Long): String = when {
        b >= 1L shl 30 -> "%.2f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
        b >= 1L shl 10 -> "%d KB".format((b / 1024.0).roundToInt())
        else -> "$b B"
    }

    fun humanBitrate(bps: Int): String = if (bps >= 1_000_000) "%.1f Mb/s".format(bps / 1e6) else "%d kb/s".format(bps / 1000)
}
