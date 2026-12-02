package com.zairvek.zaircut.engine.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import com.zairvek.zaircut.core.catalog.Fonts
import com.zairvek.zaircut.core.model.CaptionMode
import com.zairvek.zaircut.core.model.ProgressBarSettings
import com.zairvek.zaircut.core.model.ProgressBarStyle
import com.zairvek.zaircut.core.model.StickerContent
import com.zairvek.zaircut.core.model.TextAlign
import com.zairvek.zaircut.core.model.TextContent
import com.zairvek.zaircut.core.model.TextStyle
import java.io.File
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

fun Long.argb(): Int = this.toInt()

/** Resolución de tipografías: familias del sistema y fuentes importadas por el usuario. */
object FontResolver {
    private val cache = HashMap<String, Typeface>()
    /** id → ruta de archivo .ttf/.otf importado (lo rellena la app). */
    @Volatile var userFonts: Map<String, String> = emptyMap()

    fun typeface(fontId: String, bold: Boolean = false, italic: Boolean = false): Typeface {
        val key = "$fontId|$bold|$italic"
        return cache.getOrPut(key) {
            val user = userFonts[fontId]
            val base: Typeface = if (user != null && File(user).exists()) {
                runCatching { Typeface.createFromFile(user) }.getOrDefault(Typeface.DEFAULT)
            } else {
                val def = Fonts.byId(fontId) ?: Fonts.byId("sans")!!
                val style = when {
                    (def.bold || bold) && (def.italic || italic) -> Typeface.BOLD_ITALIC
                    def.bold || bold -> Typeface.BOLD
                    def.italic || italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
                Typeface.create(def.family, style)
            }
            if (user != null && (bold || italic)) Typeface.create(base, (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)) else base
        }
    }
}

/** Dibuja textos y subtítulos en un Bitmap con su estilo. */
object TextRenderer {
    data class Result(val bitmap: Bitmap, val naturalW: Float, val naturalH: Float)

    /** Índice de la palabra activa en [localUs], o -1. */
    fun activeWord(tc: TextContent, localUs: Long): Int {
        if (tc.words.isEmpty()) return -1
        var idx = -1
        for ((i, w) in tc.words.withIndex()) if (w.startUs <= localUs) idx = i
        return idx
    }

    /** Clave de contenido: cambia solo cuando cambia el aspecto del texto. */
    fun contentKey(tc: TextContent, localUs: Long, reveal: Float): String {
        val dynamic = tc.captionMode != CaptionMode.STATIC && tc.words.isNotEmpty()
        val w = if (dynamic) activeWord(tc, localUs) else -2
        val chars = if (reveal < 1f) (displayText(tc).length * reveal).toInt() else -1
        return "${tc.hashCode()}|$w|$chars"
    }

    fun displayText(tc: TextContent): String {
        val t = if (tc.words.isNotEmpty()) tc.words.joinToString(" ") { it.text } else tc.text
        return if (tc.style.allCaps) t.uppercase() else t
    }

    fun render(tc: TextContent, canvasW: Int, canvasH: Int, renderScale: Float, localUs: Long, reveal: Float): Result? {
        val st = tc.style
        val textSize = max(4f, st.size * canvasH * renderScale)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            typeface = FontResolver.typeface(st.fontId, st.bold, st.italic)
            color = st.color.argb()
            letterSpacing = st.letterSpacing
            isUnderlineText = st.underline
        }
        val active = activeWord(tc, localUs)
        val full = SpannableStringBuilder()
        val strokeText = SpannableStringBuilder()
        val words = tc.words
        if (words.isNotEmpty()) {
            val show = when (tc.captionMode) {
                CaptionMode.WORD_BY_WORD -> if (active >= 0) listOf(active) else emptyList()
                else -> words.indices.toList()
            }
            for ((n, i) in show.withIndex()) {
                if (n > 0) { full.append(' '); strokeText.append(' ') }
                var word = words[i].text
                if (st.allCaps) word = word.uppercase()
                val s = full.length
                full.append(word); strokeText.append(word)
                val e = full.length
                val highlightNow = when (tc.captionMode) {
                    CaptionMode.WORD_HIGHLIGHT, CaptionMode.POP -> i == active
                    CaptionMode.KARAOKE -> i <= active
                    else -> false
                } || words[i].highlight
                if (highlightNow) full.setSpan(ForegroundColorSpan(tc.highlightColor.argb()), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (words[i].highlight) full.setSpan(StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (tc.captionMode == CaptionMode.POP && i == active) {
                    full.setSpan(RelativeSizeSpan(1.25f), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    strokeText.setSpan(RelativeSizeSpan(1.25f), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        } else {
            val t = displayText(tc)
            full.append(t); strokeText.append(t)
        }
        if (reveal < 1f) {
            val n = (full.length * reveal.coerceIn(0f, 1f)).toInt()
            full.delete(n, full.length); strokeText.delete(min(n, strokeText.length), strokeText.length)
        }
        tc.secondaryText?.takeIf { it.isNotBlank() && reveal >= 1f }?.let { sec ->
            val ss = tc.secondaryStyle
            val s = full.length + 1
            full.append('\n').append(sec); strokeText.append('\n').append(sec)
            val ratio = ((ss?.size ?: (st.size * 0.75f)) / st.size)
            full.setSpan(RelativeSizeSpan(ratio), s, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            strokeText.setSpan(RelativeSizeSpan(ratio), s, strokeText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ss?.let { full.setSpan(ForegroundColorSpan(it.color.argb()), s, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
        if (full.isEmpty()) return null
        val maxW = max(40, (st.maxWidth * canvasW * renderScale).toInt())
        val desired = ceil(StaticLayout.getDesiredWidth(full, paint)).toInt() + 2
        val width = min(maxW, desired).coerceAtLeast(1)
        val align = when (st.align) { TextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL; TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER; TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE }
        fun build(text: CharSequence, p: TextPaint) = StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(align).setLineSpacing(0f, st.lineSpacing).setIncludePad(true).build()
        val layout = build(full, paint)
        val strokeW = st.strokeWidth * textSize
        val bgPad = if ((st.backgroundColor ushr 24) != 0L) st.backgroundPadding * textSize else 0f
        val shadow = st.shadowRadius * textSize
        val pad = ceil(strokeW + bgPad + shadow + max(kotlin.math.abs(st.shadowDx), kotlin.math.abs(st.shadowDy)) * textSize + 2).toInt()
        val bw = (width + 2 * pad).coerceAtMost(8192)
        val bh = (layout.height + 2 * pad).coerceAtMost(8192)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(pad.toFloat(), pad.toFloat())
        if (bgPad > 0f) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = st.backgroundColor.argb() }
            val r = st.backgroundRadius * textSize
            for (line in 0 until layout.lineCount) {
                val l = layout.getLineLeft(line); val rr = layout.getLineRight(line)
                if (rr - l < 1f) continue
                c.drawRoundRect(RectF(l - bgPad, layout.getLineTop(line) - bgPad * 0.5f, rr + bgPad, layout.getLineBottom(line) + bgPad * 0.5f), r, r, bgPaint)
            }
        }
        if (strokeW > 0f) {
            val sp = TextPaint(paint).apply { style = Paint.Style.STROKE; this.strokeWidth = strokeW * 2; strokeJoin = Paint.Join.ROUND; color = st.strokeColor.argb() }
            build(strokeText, sp).draw(c)
        }
        // sombra también sin desenfoque (sombra dura) si tiene desplazamiento; setShadowLayer necesita radio > 0
        val hasOffset = st.shadowDx != 0f || st.shadowDy != 0f
        if (shadow > 0f || hasOffset) paint.setShadowLayer(max(shadow, 0.5f), st.shadowDx * textSize, st.shadowDy * textSize, st.shadowColor.argb())
        layout.draw(c)
        return Result(bmp, bw / renderScale, bh / renderScale)
    }
}

/** Stickers propios: formas vectoriales (algunas animadas) y emojis. */
object StickerRenderer {
    private val palette = intArrayOf(0xFFFF3D6E.toInt(), 0xFFFFD400.toInt(), 0xFF00E5FF.toInt(), 0xFF00E676.toInt(), 0xFFFFFFFF.toInt())

    fun isAnimated(assetId: String) = assetId in setOf("shape:arrow_bounce", "shape:circle_draw", "shape:heart_beat", "shape:sparkle", "shape:subscribe", "shape:like", "shape:burst", "shape:loading")

    fun frameKey(st: StickerContent, localUs: Long): String = if (isAnimated(st.assetId)) "${st.hashCode()}|${localUs / 33_333}" else "${st.hashCode()}"

    fun render(st: StickerContent, canvasW: Int, localUs: Long, renderScale: Float, imageLoader: (String) -> Bitmap?): TextRenderer.Result? {
        val size = max(16, (st.size * canvasW * renderScale).toInt())
        if (st.mediaId != null || st.assetId.startsWith("media:")) {
            val src = imageLoader(st.mediaId ?: st.assetId.removePrefix("media:")) ?: return null
            val ratio = src.width.toFloat() / src.height
            val w = if (ratio >= 1f) size else (size * ratio).toInt()
            val h = if (ratio >= 1f) (size / ratio).toInt() else size
            val b = Bitmap.createScaledBitmap(src, max(1, w), max(1, h), true)
            return TextRenderer.Result(b, w / renderScale, h / renderScale)
        }
        if (st.assetId.startsWith("emoji:")) {
            val e = st.assetId.removePrefix("emoji:")
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * 0.85f }
            val w = ceil(p.measureText(e)).toInt().coerceAtLeast(1) + 4
            val fm = p.fontMetricsInt
            val h = (fm.descent - fm.ascent).coerceAtLeast(1) + 4
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(b).drawText(e, 2f, (-fm.ascent + 2).toFloat(), p)
            return TextRenderer.Result(b, w / renderScale, h / renderScale)
        }
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val col = st.tint?.argb() ?: palette[0]
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = Paint.Style.STROKE; strokeWidth = size * 0.07f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val s = size.toFloat()
        val t = (localUs / 1e6).toFloat()
        fun tinted(default: Int) = st.tint?.argb() ?: default
        when (st.assetId) {
            "shape:arrow", "shape:arrow_bounce" -> {
                val dy = if (st.assetId == "shape:arrow_bounce") sin(t * 6f) * s * 0.08f else 0f
                c.translate(0f, dy)
                val p = Path().apply { moveTo(s * 0.5f, s * 0.9f); lineTo(s * 0.15f, s * 0.5f); lineTo(s * 0.38f, s * 0.5f); lineTo(s * 0.38f, s * 0.1f); lineTo(s * 0.62f, s * 0.1f); lineTo(s * 0.62f, s * 0.5f); lineTo(s * 0.85f, s * 0.5f); close() }
                c.drawPath(p, fill)
            }
            "shape:circle" -> c.drawOval(RectF(s * 0.08f, s * 0.08f, s * 0.92f, s * 0.92f), stroke)
            "shape:circle_draw" -> c.drawArc(RectF(s * 0.08f, s * 0.08f, s * 0.92f, s * 0.92f), -90f, 360f * ((t % 1.5f) / 1.2f).coerceAtMost(1f), false, stroke)
            "shape:underline" -> { val p = Path().apply { moveTo(s * 0.05f, s * 0.6f); quadTo(s * 0.5f, s * 0.45f, s * 0.95f, s * 0.58f) }; c.drawPath(p, stroke) }
            "shape:star" -> c.drawPath(star(s, 5), fill)
            "shape:heart", "shape:heart_beat" -> {
                val k = if (st.assetId == "shape:heart_beat") 1f + 0.12f * max(0f, sin(t * 7f)) else 1f
                c.save(); c.scale(k, k, s / 2, s / 2); c.drawPath(heart(s), fill); c.restore()
            }
            "shape:sparkle" -> {
                for (i in 0 until 3) {
                    val tw = 0.5f + 0.5f * sin(t * 5f + i * 2f)
                    val cx = s * (0.3f + 0.25f * i); val cy = s * (0.35f + 0.2f * (i % 2)); val r = s * 0.18f * tw
                    val p = Path().apply { moveTo(cx, cy - r); lineTo(cx + r * 0.25f, cy - r * 0.25f); lineTo(cx + r, cy); lineTo(cx + r * 0.25f, cy + r * 0.25f); lineTo(cx, cy + r); lineTo(cx - r * 0.25f, cy + r * 0.25f); lineTo(cx - r, cy); lineTo(cx - r * 0.25f, cy - r * 0.25f); close() }
                    c.drawPath(p, Paint(fill).apply { color = tinted(palette[1]) })
                }
            }
            "shape:check" -> { val p = Path().apply { moveTo(s * 0.15f, s * 0.55f); lineTo(s * 0.4f, s * 0.78f); lineTo(s * 0.85f, s * 0.25f) }; c.drawPath(p, Paint(stroke).apply { color = tinted(palette[3]); strokeWidth = s * 0.12f }) }
            "shape:cross" -> { val p = Path().apply { moveTo(s * 0.2f, s * 0.2f); lineTo(s * 0.8f, s * 0.8f); moveTo(s * 0.8f, s * 0.2f); lineTo(s * 0.2f, s * 0.8f) }; c.drawPath(p, Paint(stroke).apply { color = tinted(0xFFFF1744.toInt()); strokeWidth = s * 0.12f }) }
            "shape:bubble" -> {
                val w = Paint(fill).apply { color = tinted(Color.WHITE) }
                c.drawRoundRect(RectF(s * 0.05f, s * 0.1f, s * 0.95f, s * 0.7f), s * 0.15f, s * 0.15f, w)
                c.drawPath(Path().apply { moveTo(s * 0.25f, s * 0.65f); lineTo(s * 0.2f, s * 0.9f); lineTo(s * 0.45f, s * 0.68f); close() }, w)
            }
            "shape:frame" -> c.drawRect(RectF(s * 0.05f, s * 0.05f, s * 0.95f, s * 0.95f), Paint(stroke).apply { color = tinted(Color.WHITE) })
            "shape:badge_new", "shape:badge_sale", "shape:subscribe", "shape:like" -> {
                val label = when (st.assetId) { "shape:badge_new" -> "NUEVO"; "shape:badge_sale" -> "OFERTA"; "shape:subscribe" -> "SEGUIR"; else -> "♥ ME GUSTA" }
                val bg = st.tint?.argb() ?: when (st.assetId) { "shape:badge_new" -> palette[2]; "shape:badge_sale" -> palette[1]; "shape:subscribe" -> 0xFFFF1744.toInt(); else -> palette[0] }
                val pop = if (st.assetId == "shape:subscribe" || st.assetId == "shape:like") 1f + 0.08f * max(0f, sin(t * 4f)) else 1f
                c.save(); c.scale(pop, pop, s / 2, s / 2)
                c.drawRoundRect(RectF(s * 0.02f, s * 0.32f, s * 0.98f, s * 0.68f), s * 0.18f, s * 0.18f, Paint(fill).apply { color = bg })
                val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = if (androidx.core.graphics.ColorUtils.calculateLuminance(bg) > 0.55) Color.BLACK else Color.WHITE; textSize = s * 0.16f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
                c.drawText(label, s / 2, s * 0.56f, tp)
                c.restore()
            }
            "shape:location" -> {
                val p = Path().apply { moveTo(s * 0.5f, s * 0.95f); cubicTo(s * 0.1f, s * 0.5f, s * 0.15f, s * 0.08f, s * 0.5f, s * 0.08f); cubicTo(s * 0.85f, s * 0.08f, s * 0.9f, s * 0.5f, s * 0.5f, s * 0.95f); close() }
                c.drawPath(p, fill); c.drawCircle(s * 0.5f, s * 0.38f, s * 0.12f, Paint(fill).apply { color = Color.WHITE })
            }
            "shape:burst" -> {
                val k = 0.6f + 0.4f * ((t * 2f) % 1f)
                for (i in 0 until 12) {
                    val a = i * PI.toFloat() / 6
                    c.drawLine(s / 2 + cos(a) * s * 0.15f * k, s / 2 + sin(a) * s * 0.15f * k, s / 2 + cos(a) * s * 0.45f * k, s / 2 + sin(a) * s * 0.45f * k, Paint(stroke).apply { color = tinted(palette[i % palette.size]) })
                }
            }
            "shape:loading" -> c.drawArc(RectF(s * 0.15f, s * 0.15f, s * 0.85f, s * 0.85f), (t * 360f) % 360f, 270f, false, stroke)
            else -> c.drawCircle(s / 2, s / 2, s * 0.4f, fill)
        }
        return TextRenderer.Result(b, size / renderScale, size / renderScale)
    }

    private fun star(s: Float, n: Int): Path {
        val p = Path()
        for (i in 0 until n * 2) {
            val r = if (i % 2 == 0) s * 0.46f else s * 0.2f
            val a = -PI / 2 + i * PI / n
            val x = (s / 2 + r * cos(a)).toFloat(); val y = (s / 2 + r * sin(a)).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close(); return p
    }

    private fun heart(s: Float) = Path().apply {
        moveTo(s * 0.5f, s * 0.88f)
        cubicTo(s * 0.05f, s * 0.55f, s * 0.05f, s * 0.15f, s * 0.3f, s * 0.15f)
        cubicTo(s * 0.42f, s * 0.15f, s * 0.5f, s * 0.25f, s * 0.5f, s * 0.3f)
        cubicTo(s * 0.5f, s * 0.25f, s * 0.58f, s * 0.15f, s * 0.7f, s * 0.15f)
        cubicTo(s * 0.95f, s * 0.15f, s * 0.95f, s * 0.55f, s * 0.5f, s * 0.88f)
        close()
    }
}

/** Barra de progreso personalizable (puntos con nombre, colores, tamaño y estilo). */
object ProgressRenderer {
    fun render(pb: ProgressBarSettings, canvasW: Int, canvasH: Int, timeUs: Long, durationUs: Long): TextRenderer.Result {
        val margin = pb.marginX * canvasW
        val barW = (canvasW - 2 * margin).coerceAtLeast(10f)
        val th = max(2f, pb.thickness * canvasH)
        val labelSize = pb.labelSize * canvasH
        // el estilo «línea con etiquetas» muestra siempre los nombres de los capítulos
        val labels = (pb.showLabels || pb.style == ProgressBarStyle.LINE_WITH_LABELS) && pb.points.any { it.label.isNotBlank() }
        val h = (th + (if (labels) labelSize * 1.6f else 0f) + 4).toInt()
        val bmp = Bitmap.createBitmap(barW.toInt() + 2, h.coerceAtLeast(4), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val frac = if (durationUs > 0) (timeUs.toFloat() / durationUs).coerceIn(0f, 1f) else 0f
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pb.trackColor.argb() }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pb.fillColor.argb() }
        val r = if (pb.rounded) th / 2 else 0f
        val top = if (labels) labelSize * 1.6f else 2f
        val points = pb.points.sortedBy { it.timeUs }
        when (pb.style) {
            ProgressBarStyle.BAR -> {
                c.drawRoundRect(RectF(1f, top, barW, top + th), r, r, track)
                c.drawRoundRect(RectF(1f, top, max(1f + th, barW * frac), top + th), r, r, fill)
            }
            ProgressBarStyle.LINE_WITH_LABELS -> {
                // línea fina con una marca vertical en cada capítulo
                val lt = max(1.5f, th * 0.35f); val mid = top + th / 2
                c.drawRect(RectF(1f, mid - lt / 2, barW, mid + lt / 2), track)
                c.drawRect(RectF(1f, mid - lt / 2, max(1f + lt, barW * frac), mid + lt / 2), fill)
                for (p in points) { val x = p.timeUs.toFloat() / durationUs * barW; c.drawRect(RectF(x - lt / 2, top, x + lt / 2, top + th), if (p.timeUs <= timeUs) fill else track) }
            }
            ProgressBarStyle.SEGMENTED -> {
                val bounds = (listOf(0L) + points.map { it.timeUs } + listOf(durationUs)).distinct().sorted()
                for (i in 0 until bounds.size - 1) {
                    val a = bounds[i].toFloat() / durationUs * barW; val b = bounds[i + 1].toFloat() / durationUs * barW
                    val gap = th * 0.6f
                    c.drawRoundRect(RectF(a + gap / 2, top, b - gap / 2, top + th), r, r, track)
                    val fe = min(b - gap / 2, barW * frac)
                    if (fe > a + gap / 2) c.drawRoundRect(RectF(a + gap / 2, top, fe, top + th), r, r, fill)
                }
            }
            ProgressBarStyle.DOTS -> {
                c.drawRoundRect(RectF(1f, top + th * 0.35f, barW, top + th * 0.65f), r, r, track)
                for (p in points) { val x = p.timeUs.toFloat() / durationUs * barW; c.drawCircle(x, top + th / 2, th * 0.9f, if (p.timeUs <= timeUs) fill else track) }
                c.drawCircle(barW * frac, top + th / 2, th * 1.1f, fill)
            }
        }
        if (labels) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = labelSize; color = pb.labelColor.argb(); typeface = Typeface.DEFAULT_BOLD }
            val bounds = (listOf(0L) + points.map { it.timeUs }).distinct().sorted()
            for ((i, p) in points.withIndex()) {
                val start = p.timeUs.toFloat() / durationUs * barW
                val end = (points.getOrNull(i + 1)?.timeUs ?: durationUs).toFloat() / durationUs * barW
                val cx = (start + end) / 2
                tp.textAlign = Paint.Align.CENTER
                tp.alpha = if (timeUs >= p.timeUs) 255 else 150
                c.drawText(p.label, cx.coerceIn(tp.measureText(p.label) / 2, barW - tp.measureText(p.label) / 2), labelSize * 1.1f, tp)
            }
            bounds.size
        }
        return TextRenderer.Result(bmp, bmp.width.toFloat(), bmp.height.toFloat())
    }
}
