package com.zairvek.zaircut.core.time

import com.zairvek.zaircut.core.model.US_PER_SECOND
import kotlin.math.abs
import kotlin.math.roundToLong

object TimeFormat {
    /** 1:05.3 o 1:02:05 según la duración. */
    fun short(us: Long): String {
        val totalMs = abs(us) / 1000
        val h = totalMs / 3_600_000
        val m = (totalMs / 60_000) % 60
        val s = (totalMs / 1000) % 60
        val tenths = (totalMs / 100) % 10
        val sign = if (us < 0) "-" else ""
        return if (h > 0) "%s%d:%02d:%02d".format(sign, h, m, s) else "%s%d:%02d.%d".format(sign, m, s, tenths)
    }

    /** 00:01:05,300 (SRT). */
    fun srt(us: Long): String = clock(us, ',')

    /** 00:01:05.300 (WebVTT). */
    fun vtt(us: Long): String = clock(us, '.')

    private fun clock(us: Long, sep: Char): String {
        val ms = (us.coerceAtLeast(0) + 500) / 1000
        val h = ms / 3_600_000
        val m = (ms / 60_000) % 60
        val s = (ms / 1000) % 60
        val f = ms % 1000
        return "%02d:%02d:%02d%c%03d".format(h, m, s, sep, f)
    }

    fun secondsToUs(s: Double): Long = (s * US_PER_SECOND).roundToLong()
    fun usToSeconds(us: Long): Double = us.toDouble() / US_PER_SECOND

    /** Ajusta un tiempo al fotograma más cercano. */
    fun snapToFrame(us: Long, fps: Int): Long {
        if (fps <= 0) return us
        val frameUs = US_PER_SECOND.toDouble() / fps
        return ((us / frameUs).roundToLong() * frameUs).roundToLong()
    }

    fun frameDurationUs(fps: Int): Long = if (fps <= 0) 33_333 else (US_PER_SECOND + fps / 2) / fps
}
