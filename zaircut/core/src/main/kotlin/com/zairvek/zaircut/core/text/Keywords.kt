package com.zairvek.zaircut.core.text

import java.text.Normalizer

/**
 * AI Highlight (local): elige palabras y frases importantes de una transcripción para
 * destacarlas. Es distinto del montaje de mejores escenas (AutoCut).
 *
 * Puntuación por palabra: rareza dentro del texto, longitud, números/cifras, nombres propios,
 * palabras de énfasis y exclusión de palabras vacías (ES/EN).
 */
object Keywords {
    private val stopEs = """a al algo algunas algunos ante antes como con contra cual cuando de del desde donde dos el ella ellas ellos en entre era eran es esa esas ese eso esos esta estaba estado estan estar este esto estos fue fueron ha hace hacer hay la las le les lo los mas me mi mis mucho muy nada ni no nos nosotros o os otra otro para pero poco por porque que quien se ser si sin sobre son su sus tambien te tengo tiene tu tus un una uno unos y ya yo eh pues bueno entonces asi ahi aqui esto vale osea o sea""".split(" ").toSet()
    private val stopEn = """a about above after again all am an and any are as at be because been before being below between both but by can could did do does doing down during each few for from further had has have having he her here hers him his how i if in into is it its just me more most my no nor not now of off on once only or other our out over own same she should so some such than that the their them then there these they this those through to too under until up very was we were what when where which while who why will with would you your yeah um uh like okay well""".split(" ").toSet()
    private val emphasis = setOf("nunca", "siempre", "increible", "importante", "gratis", "nuevo", "mejor", "peor", "secreto", "jamas", "todo", "nadie", "wow", "never", "always", "amazing", "important", "free", "new", "best", "worst", "secret", "everything", "nobody", "now", "ahora", "hoy", "today", "top", "error", "truco", "tip", "hack", "oferta", "offer", "descuento", "sale")

    fun normalize(w: String): String =
        Normalizer.normalize(w.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim { !it.isLetterOrDigit() }

    fun isStopword(w: String) = normalize(w).let { it in stopEs || it in stopEn || it.length <= 1 }

    /** Índices de palabras a destacar; [ratio] = proporción aproximada de palabras destacadas. */
    fun pick(words: List<String>, ratio: Float = 0.12f, minGap: Int = 2): Set<Int> {
        if (words.isEmpty()) return emptySet()
        val norm = words.map(::normalize)
        val freq = norm.groupingBy { it }.eachCount()
        val scores = words.indices.map { i ->
            val w = words[i]; val n = norm[i]
            if (n.isEmpty() || isStopword(w)) return@map i to 0.0
            var s = 1.0
            s += (n.length.coerceAtMost(12) - 3) * 0.15
            if (n.any { it.isDigit() }) s += 1.5
            if (w.first().isUpperCase() && i > 0 && !words[i - 1].trimEnd().endsWith(".")) s += 0.8
            if (n in emphasis) s += 2.0
            if (w.endsWith("!")) s += 0.7
            val f = freq[n] ?: 1
            s += if (f in 2..3) 0.6 else if (f > 3) -0.3 else 0.0
            i to s
        }
        val target = (words.size * ratio).toInt().coerceAtLeast(1)
        val chosen = sortedSetOf<Int>()
        for ((i, s) in scores.sortedByDescending { it.second }) {
            if (s <= 1.2) break
            if (chosen.any { kotlin.math.abs(it - i) < minGap }) continue
            chosen += i
            if (chosen.size >= target) break
        }
        return chosen
    }
}

/** AI Emoji (local): propone emojis por palabras clave del texto, en español e inglés. */
object EmojiSuggester {
    private val table: List<Pair<List<String>, String>> = listOf(
        listOf("amor", "quiero", "love", "corazon", "heart", "enamor") to "❤️",
        listOf("feliz", "alegr", "happy", "genial", "great", "contento") to "😄",
        listOf("risa", "jaja", "gracioso", "funny", "lol", "haha") to "😂",
        listOf("triste", "sad", "llor", "cry", "pena") to "😢",
        listOf("fuego", "fire", "caliente", "hot", "brutal", "lit") to "🔥",
        listOf("dinero", "money", "plata", "pagar", "precio", "price", "dolar", "euro", "gana") to "💰",
        listOf("idea", "pensar", "think", "tip", "truco", "consejo") to "💡",
        listOf("comida", "comer", "food", "eat", "cocina", "receta", "recipe") to "🍔",
        listOf("cafe", "coffee", "manana", "morning") to "☕",
        listOf("viaje", "travel", "avion", "plane", "vuelo", "flight", "vacaciones") to "✈️",
        listOf("playa", "beach", "mar", "sea", "sol", "sun", "verano", "summer") to "🏖️",
        listOf("musica", "music", "cancion", "song", "cantar", "sing") to "🎵",
        listOf("juego", "game", "gaming", "jugar", "play", "gamer") to "🎮",
        listOf("deporte", "sport", "futbol", "soccer", "gol", "goal") to "⚽",
        listOf("gym", "gimnasio", "ejercicio", "workout", "fuerza", "fit") to "💪",
        listOf("exito", "success", "ganar", "win", "logro", "victoria", "campeon") to "🏆",
        listOf("tiempo", "time", "reloj", "hora", "rapido", "quick") to "⏰",
        listOf("nuevo", "new", "lanz", "launch", "novedad") to "🆕",
        listOf("atencion", "cuidado", "warning", "alerta", "ojo", "importante") to "⚠️",
        listOf("pregunta", "question", "duda", "doubt") to "❓",
        listOf("correcto", "correct", "listo", "done", "aprobado") to "✅",
        listOf("error", "wrong", "incorrect", "prohibido") to "❌",
        listOf("mira", "look", "ver", "see", "ojo", "watch") to "👀",
        listOf("gracias", "thanks", "thank") to "🙏",
        listOf("fiesta", "party", "celebr", "cumple", "birthday") to "🎉",
        listOf("casa", "home", "hogar") to "🏠",
        listOf("trabajo", "work", "oficina", "office", "negocio", "business") to "💼",
        listOf("telefono", "phone", "movil", "celular", "app") to "📱",
        listOf("camara", "camera", "foto", "photo", "video") to "📸",
        listOf("perro", "dog") to "🐶",
        listOf("gato", "cat") to "🐱",
        listOf("estrella", "star", "famoso", "famous") to "⭐",
        listOf("cohete", "rocket", "crecer", "grow", "subir", "boost") to "🚀",
        listOf("libro", "book", "leer", "read", "estudi", "study", "aprender", "learn") to "📚",
        listOf("sorpresa", "surprise", "wow", "increible", "amazing", "incredible") to "🤯",
        listOf("frio", "cold", "nieve", "snow", "invierno", "winter") to "❄️",
        listOf("lluvia", "rain") to "🌧️",
        listOf("coche", "carro", "auto", "car", "manejar", "drive") to "🚗",
    )

    data class Suggestion(val wordIndex: Int, val emoji: String, val score: Float)

    fun suggest(words: List<String>, maxPerSentence: Int = 1, minGapWords: Int = 6): List<Suggestion> {
        val out = ArrayList<Suggestion>()
        var lastIdx = -100
        var inSentence = 0
        for ((i, w) in words.withIndex()) {
            val n = Keywords.normalize(w)
            if (n.isEmpty()) continue
            if (i - lastIdx < minGapWords || inSentence >= maxPerSentence) {
                if (w.trimEnd().endsWith(".") || w.trimEnd().endsWith("!") || w.trimEnd().endsWith("?")) inSentence = 0
                continue
            }
            val hit = table.firstOrNull { (keys, _) -> keys.any { k -> if (k.endsWith(" ")) n == k.trim() else n.startsWith(k) || n == k } }
            if (hit != null) {
                out += Suggestion(i, hit.second, 1f)
                lastIdx = i
                inSentence++
            }
            if (w.trimEnd().endsWith(".") || w.trimEnd().endsWith("!") || w.trimEnd().endsWith("?")) inSentence = 0
        }
        return out
    }

    fun forText(text: String): String? = suggest(text.split(Regex("\\s+")), 1, 0).firstOrNull()?.emoji
}
