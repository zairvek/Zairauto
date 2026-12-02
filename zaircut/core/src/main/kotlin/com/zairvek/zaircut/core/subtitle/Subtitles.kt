package com.zairvek.zaircut.core.subtitle

import com.zairvek.zaircut.core.model.WordTiming
import com.zairvek.zaircut.core.time.TimeFormat

/** Entrada de subtítulo en tiempos absolutos de la línea de tiempo. */
data class Cue(
    val startUs: Long,
    val endUs: Long,
    val text: String,
    val words: List<WordTiming> = emptyList(),
    val speaker: String? = null,
    val secondary: String? = null,
)

class SubtitleParseException(message: String) : IllegalArgumentException(message)

object Srt {
    private val timeLine = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")

    fun parse(content: String): List<Cue> {
        val text = content.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
        val blocks = text.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
        val cues = ArrayList<Cue>()
        for (b in blocks) {
            val lines = b.lines()
            val idx = lines.indexOfFirst { timeLine.containsMatchIn(it) }
            if (idx < 0) continue
            val m = timeLine.find(lines[idx])!!
            val g = m.groupValues
            val start = toUs(g[1], g[2], g[3], g[4])
            val end = toUs(g[5], g[6], g[7], g[8])
            val body = lines.drop(idx + 1).joinToString("\n").let(::stripTags).trim()
            if (end > start) cues += Cue(start, end, body)
        }
        if (cues.isEmpty() && text.isNotBlank()) throw SubtitleParseException("No se encontraron subtítulos SRT válidos")
        return cues.sortedBy { it.startUs }
    }

    fun write(cues: List<Cue>, includeSecondary: Boolean = true): String = buildString {
        cues.sortedBy { it.startUs }.forEachIndexed { i, c ->
            append(i + 1).append('\n')
            append(TimeFormat.srt(c.startUs)).append(" --> ").append(TimeFormat.srt(c.endUs)).append('\n')
            append(c.text.trim()).append('\n')
            if (includeSecondary && !c.secondary.isNullOrBlank()) append(c.secondary.trim()).append('\n')
            append('\n')
        }
    }

    internal fun toUs(h: String, m: String, s: String, ms: String): Long {
        val millis = ms.padEnd(3, '0').take(3).toLong()
        return ((h.toLong() * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + millis) * 1000
    }

    internal fun stripTags(s: String) = s.replace(Regex("<[^>]+>"), "").replace(Regex("\\{\\\\[^}]*\\}"), "")
}

object Vtt {
    private val timeLine = Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{1,3})""")
    private val voice = Regex("""<v(?:\.[^ >]*)?\s+([^>]+)>""")

    fun parse(content: String): List<Cue> {
        val text = content.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
        if (!text.trimStart().startsWith("WEBVTT")) throw SubtitleParseException("Falta la cabecera WEBVTT")
        val blocks = text.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
        val cues = ArrayList<Cue>()
        for (b in blocks) {
            if (b.startsWith("WEBVTT") || b.startsWith("NOTE") || b.startsWith("STYLE") || b.startsWith("REGION")) continue
            val lines = b.lines()
            val idx = lines.indexOfFirst { timeLine.containsMatchIn(it) }
            if (idx < 0) continue
            val g = timeLine.find(lines[idx])!!.groupValues
            val start = Srt.toUs(g[1].ifEmpty { "0" }, g[2], g[3], g[4])
            val end = Srt.toUs(g[5].ifEmpty { "0" }, g[6], g[7], g[8])
            val rawBody = lines.drop(idx + 1).joinToString("\n")
            val speaker = voice.find(rawBody)?.groupValues?.get(1)?.trim()
            val body = Srt.stripTags(rawBody).replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").trim()
            if (end > start) cues += Cue(start, end, body, speaker = speaker)
        }
        return cues.sortedBy { it.startUs }
    }

    fun write(cues: List<Cue>, includeSecondary: Boolean = true): String = buildString {
        append("WEBVTT\n\n")
        cues.sortedBy { it.startUs }.forEach { c ->
            append(TimeFormat.vtt(c.startUs)).append(" --> ").append(TimeFormat.vtt(c.endUs)).append('\n')
            val body = c.text.trim().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            if (c.speaker != null) append("<v ").append(c.speaker).append('>')
            append(body).append('\n')
            if (includeSecondary && !c.secondary.isNullOrBlank()) append(c.secondary.trim()).append('\n')
            append('\n')
        }
    }
}

/** Agrupa palabras con tiempos en líneas de subtítulo legibles. */
object CaptionSegmenter {
    data class Options(
        val maxChars: Int = 32,
        val maxDurationUs: Long = 3_500_000,
        val maxGapUs: Long = 700_000,
        val minDurationUs: Long = 600_000,
    )

    private val sentenceEnd = Regex("[.!?…。！？]$")

    fun segment(words: List<WordTiming>, opt: Options = Options(), speakers: List<String?>? = null): List<Cue> {
        if (words.isEmpty()) return emptyList()
        val cues = ArrayList<Cue>()
        var cur = ArrayList<WordTiming>()
        var curSpeaker: String? = speakers?.getOrNull(0)

        fun flush() {
            if (cur.isEmpty()) return
            val start = cur.first().startUs
            var end = cur.last().endUs
            if (end - start < opt.minDurationUs) end = start + opt.minDurationUs
            cues += Cue(start, end, cur.joinToString(" ") { it.text }, words = cur.map { it.copy(startUs = it.startUs - start, endUs = it.endUs - start) }, speaker = curSpeaker)
            cur = ArrayList()
        }

        words.forEachIndexed { i, w ->
            val spk = speakers?.getOrNull(i)
            if (cur.isNotEmpty()) {
                val chars = cur.sumOf { it.text.length + 1 } + w.text.length
                val gap = w.startUs - cur.last().endUs
                val dur = w.endUs - cur.first().startUs
                val prevEnds = sentenceEnd.containsMatchIn(cur.last().text)
                if (chars > opt.maxChars || gap > opt.maxGapUs || dur > opt.maxDurationUs || prevEnds || spk != curSpeaker) flush()
            }
            if (cur.isEmpty()) curSpeaker = spk
            cur += w
        }
        flush()
        // evitar solapamientos por la duración mínima
        for (i in 0 until cues.size - 1) {
            if (cues[i].endUs > cues[i + 1].startUs) cues[i] = cues[i].copy(endUs = cues[i + 1].startUs)
        }
        return cues
    }

    /** Une dos listas de subtítulos (original y traducción) por solapamiento temporal. */
    fun bilingual(primary: List<Cue>, translated: List<Cue>): List<Cue> = primary.map { c ->
        val best = translated.maxByOrNull { t -> (minOf(c.endUs, t.endUs) - maxOf(c.startUs, t.startUs)) }
        val overlap = best?.let { minOf(c.endUs, it.endUs) - maxOf(c.startUs, it.startUs) } ?: 0
        if (best != null && overlap > 0) c.copy(secondary = best.text) else c
    }
}
