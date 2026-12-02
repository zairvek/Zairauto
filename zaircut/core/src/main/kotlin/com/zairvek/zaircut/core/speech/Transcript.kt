package com.zairvek.zaircut.core.speech

import com.zairvek.zaircut.core.model.WordTiming
import kotlinx.serialization.Serializable

/** Transcripción de un tramo de audio con tiempos por palabra (tiempos de la línea de tiempo). */
@Serializable
data class Transcript(
    val language: String,
    val engine: String,
    val words: List<TWord>,
    val createdAtMs: Long = 0,
) {
    val text: String get() = words.joinToString(" ") { it.text }
}

@Serializable
data class TWord(
    val text: String,
    val startUs: Long,
    val endUs: Long,
    val confidence: Float = 1f,
    val speaker: String? = null,
) {
    fun toTiming(offsetUs: Long = 0) = WordTiming(text, startUs - offsetUs, endUs - offsetUs, confidence = confidence)
}

/**
 * Edit Speech: compara el texto reconocido con el corregido por el usuario y devuelve los
 * tramos que hay que volver a generar con voz. Corregir solo el subtítulo NO usa esto.
 */
object SpeechDiff {
    data class Change(
        /** Índices [from, to) de palabras originales sustituidas (vacío si es una inserción). */
        val fromWord: Int,
        val toWord: Int,
        val newText: String,
        val startUs: Long,
        val endUs: Long,
    )

    private fun norm(w: String) = w.lowercase().trim { !it.isLetterOrDigit() }

    fun diff(original: List<TWord>, editedText: String): List<Change> {
        val edited = editedText.split(Regex("\\s+")).filter { it.isNotBlank() }
        val a = original.map { norm(it.text) }
        val b = edited.map(::norm)
        // LCS para alinear palabras
        val n = a.size
        val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
        val changes = ArrayList<Change>()
        var i = 0
        var j = 0
        while (i < n || j < m) {
            if (i < n && j < m && a[i] == b[j]) { i++; j++; continue }
            val si = i
            val sj = j
            while ((i < n || j < m) && !(i < n && j < m && a[i] == b[j])) {
                if (j < m && (i >= n || dp[i][j + 1] >= dp[i + 1][j])) j++ else i++
            }
            val newText = edited.subList(sj, j).joinToString(" ")
            val start = when {
                si < n -> original[si].startUs
                si > 0 -> original[si - 1].endUs
                else -> 0L
            }
            val end = when {
                i > si -> original[i - 1].endUs
                si < n -> original[si].startUs
                else -> start
            }
            changes += Change(si, i, newText, start, end)
        }
        return changes
    }
}
