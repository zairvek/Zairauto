package com.zairvek.zaircut.core.catalog

import com.zairvek.zaircut.core.color.ColorMath
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Filtros propios de ZairCut definidos como transformaciones de color (se hornean en LUT). */
object Filters {
    data class Filter(val id: String, val category: String, val nameEs: String, val nameEn: String, val fn: (FloatArray) -> Unit)

    private fun lum(c: FloatArray) = ColorMath.luma(c[0], c[1], c[2])
    private fun sat(c: FloatArray, k: Float) { val l = lum(c); for (i in 0..2) c[i] = l + (c[i] - l) * k }
    private fun contrast(c: FloatArray, k: Float, pivot: Float = 0.5f) { for (i in 0..2) c[i] = (c[i] - pivot) * k + pivot }
    private fun mul(c: FloatArray, r: Float, g: Float, b: Float) { c[0] *= r; c[1] *= g; c[2] *= b }
    private fun add(c: FloatArray, r: Float, g: Float, b: Float) { c[0] += r; c[1] += g; c[2] += b }
    private fun lift(c: FloatArray, v: Float) { for (i in 0..2) c[i] = c[i] * (1 - v) + v }
    private fun gamma(c: FloatArray, g: Float) { for (i in 0..2) c[i] = c[i].coerceIn(0f, 1f).pow(g) }
    private fun clamp(c: FloatArray) { for (i in 0..2) c[i] = c[i].coerceIn(0f, 1f) }
    private fun split(c: FloatArray, sh: FloatArray, hi: FloatArray, amount: Float) {
        val l = lum(c).coerceIn(0f, 1f)
        for (i in 0..2) c[i] += ((1 - l) * sh[i] + l * hi[i]) * amount
    }
    private fun sCurve(c: FloatArray, k: Float) { for (i in 0..2) { val x = c[i].coerceIn(0f, 1f); val s = x * x * (3 - 2 * x); c[i] = x + (s - x) * k } }
    private fun mono(c: FloatArray) { val l = lum(c); c[0] = l; c[1] = l; c[2] = l }

    val all: List<Filter> = listOf(
        // Natural
        Filter("nat_clear", "natural", "Nítido", "Clear") { sCurve(it, 0.35f); sat(it, 1.08f); clamp(it) },
        Filter("nat_soft", "natural", "Suave", "Soft") { lift(it, 0.04f); contrast(it, 0.92f); sat(it, 0.95f); clamp(it) },
        Filter("nat_daylight", "natural", "Luz de día", "Daylight") { mul(it, 1.04f, 1.01f, 0.95f); sCurve(it, 0.2f); clamp(it) },
        Filter("nat_fresh", "natural", "Fresco", "Fresh") { mul(it, 0.97f, 1.02f, 1.05f); sat(it, 1.1f); clamp(it) },
        // Retrato
        Filter("por_glow", "portrait", "Piel cálida", "Warm skin") { mul(it, 1.06f, 1.0f, 0.94f); lift(it, 0.03f); sat(it, 0.95f); clamp(it) },
        Filter("por_porcelain", "portrait", "Porcelana", "Porcelain") { lift(it, 0.06f); sat(it, 0.85f); mul(it, 1.02f, 1.0f, 1.03f); clamp(it) },
        Filter("por_rose", "portrait", "Rosado", "Rose") { split(it, floatArrayOf(0.02f, -0.01f, 0.03f), floatArrayOf(0.05f, 0.0f, 0.02f), 1f); clamp(it) },
        // Cine
        Filter("cin_teal_orange", "cinema", "Turquesa y naranja", "Teal & orange") { split(it, floatArrayOf(-0.06f, 0.02f, 0.07f), floatArrayOf(0.08f, 0.02f, -0.06f), 1f); sCurve(it, 0.35f); clamp(it) },
        Filter("cin_noir", "cinema", "Negro intenso", "Noir") { mono(it); sCurve(it, 0.8f); contrast(it, 1.15f); clamp(it) },
        Filter("cin_bleach", "cinema", "Blanqueado", "Bleach") { val l = lum(it); for (i in 0..2) it[i] = it[i] * 0.55f + l * 0.45f; contrast(it, 1.25f); clamp(it) },
        Filter("cin_matrix", "cinema", "Código verde", "Green code") { mul(it, 0.85f, 1.08f, 0.88f); sCurve(it, 0.4f); clamp(it) },
        Filter("cin_night", "cinema", "Noche azul", "Blue night") { mul(it, 0.8f, 0.9f, 1.15f); gamma(it, 1.15f); clamp(it) },
        Filter("cin_golden", "cinema", "Hora dorada", "Golden hour") { mul(it, 1.1f, 1.02f, 0.82f); lift(it, 0.02f); sCurve(it, 0.25f); clamp(it) },
        // Retro
        Filter("ret_70s", "retro", "Años 70", "70s") { mul(it, 1.08f, 1.0f, 0.82f); lift(it, 0.08f); sat(it, 0.8f); clamp(it) },
        Filter("ret_polaroid", "retro", "Instantánea", "Instant") { lift(it, 0.07f); split(it, floatArrayOf(0.0f, 0.03f, 0.05f), floatArrayOf(0.05f, 0.03f, -0.02f), 1f); contrast(it, 0.92f); clamp(it) },
        Filter("ret_sepia", "retro", "Sepia", "Sepia") { val l = lum(it); it[0] = l * 1.07f + 0.05f; it[1] = l * 0.9f + 0.03f; it[2] = l * 0.7f; clamp(it) },
        Filter("ret_faded", "retro", "Desgastado", "Faded") { lift(it, 0.12f); sat(it, 0.7f); contrast(it, 0.9f); clamp(it) },
        Filter("ret_vhs", "retro", "Cinta", "Tape") { mul(it, 1.05f, 0.98f, 1.06f); sat(it, 1.25f); lift(it, 0.05f); clamp(it) },
        // Vívido
        Filter("viv_pop", "vivid", "Pop", "Pop") { sat(it, 1.45f); sCurve(it, 0.3f); clamp(it) },
        Filter("viv_tropical", "vivid", "Tropical", "Tropical") { mul(it, 1.02f, 1.06f, 0.98f); sat(it, 1.35f); clamp(it) },
        Filter("viv_neon", "vivid", "Neón", "Neon") { split(it, floatArrayOf(0.06f, -0.04f, 0.1f), floatArrayOf(-0.02f, 0.06f, 0.08f), 1f); sat(it, 1.3f); sCurve(it, 0.4f); clamp(it) },
        // Comida y paisaje
        Filter("food_tasty", "food", "Apetitoso", "Tasty") { mul(it, 1.06f, 1.02f, 0.93f); sat(it, 1.2f); sCurve(it, 0.2f); clamp(it) },
        Filter("land_vivid_sky", "landscape", "Cielo intenso", "Deep sky") { val bl = max(0f, it[2] - max(it[0], it[1])); it[2] += bl * 0.3f; it[0] -= bl * 0.1f; sat(it, 1.15f); clamp(it) },
        Filter("land_forest", "landscape", "Bosque", "Forest") { mul(it, 0.95f, 1.07f, 0.95f); sat(it, 1.12f); gamma(it, 1.05f); clamp(it) },
        // Blanco y negro
        Filter("bw_classic", "bw", "Clásico", "Classic") { mono(it); clamp(it) },
        Filter("bw_contrast", "bw", "Alto contraste", "High contrast") { mono(it); sCurve(it, 1f); contrast(it, 1.2f); clamp(it) },
        Filter("bw_silver", "bw", "Plata", "Silver") { mono(it); lift(it, 0.06f); mul(it, 0.98f, 1.0f, 1.04f); clamp(it) },
        Filter("bw_selenium", "bw", "Selenio", "Selenium") { mono(it); split(it, floatArrayOf(0.04f, 0.0f, 0.06f), floatArrayOf(0.03f, 0.02f, 0.0f), 1f); clamp(it) },
    )

    val categories = listOf(
        "natural" to ("Natural" to "Natural"), "portrait" to ("Retrato" to "Portrait"), "cinema" to ("Cine" to "Cinema"),
        "retro" to ("Retro" to "Retro"), "vivid" to ("Vívido" to "Vivid"), "food" to ("Comida" to "Food"),
        "landscape" to ("Paisaje" to "Landscape"), "bw" to ("Blanco y negro" to "Black & white"),
    )

    fun byId(id: String?): Filter? = if (id == null) null else all.firstOrNull { it.id == id }
}

/** Utilidad para combinar funciones de color en el horneado. */
fun minOf3(a: Float, b: Float, c: Float) = min(a, min(b, c))
