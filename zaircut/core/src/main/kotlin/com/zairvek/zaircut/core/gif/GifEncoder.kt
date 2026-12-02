package com.zairvek.zaircut.core.gif

import java.io.OutputStream

/**
 * Codificador GIF89a animado (paleta de 256 colores por cuantización mediana + LZW).
 * Opera sobre píxeles ARGB para poder usarse en Android y en pruebas JVM.
 */
class GifEncoder(private val out: OutputStream, private val width: Int, private val height: Int, private val loop: Boolean = true) {
    private var started = false
    private var timeMs = 0.0
    private var writtenCs = 0L

    fun addFrame(argb: IntArray, delayMs: Int) = addFrame(argb, delayMs.toDouble())

    /**
     * Añade un fotograma. GIF guarda el retardo en centésimas de segundo: se redondea sobre el
     * tiempo acumulado para que la duración total sea exacta (p. ej. 15 FPS alterna 7 y 6 cs).
     */
    fun addFrame(argb: IntArray, delayMs: Double) {
        require(argb.size == width * height) { "Tamaño de fotograma incorrecto" }
        val (palette, indices) = quantize(argb)
        if (!started) { writeHeader(); started = true }
        // control gráfico: retardo en centésimas, sin borrar el fotograma anterior
        timeMs += delayMs
        val d = (Math.round(timeMs / 10.0) - writtenCs).toInt().coerceIn(2, 65535)
        writtenCs += d
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0x04, (d and 0xFF).toByte(), (d shr 8).toByte(), 0, 0))
        // descriptor de imagen con paleta local de 256 colores
        out.write(0x2C)
        le16(0); le16(0); le16(width); le16(height)
        out.write(0x87) // paleta local, 2^(7+1)=256
        for (i in 0 until 256) {
            val c = palette.getOrElse(i) { 0 }
            out.write((c shr 16) and 0xFF); out.write((c shr 8) and 0xFF); out.write(c and 0xFF)
        }
        lzw(indices, 8)
    }

    fun finish() {
        if (!started) writeHeader()
        out.write(0x3B)
        out.flush()
    }

    private fun writeHeader() {
        out.write("GIF89a".toByteArray())
        le16(width); le16(height)
        out.write(0x70) // sin paleta global, 8 bits de color
        out.write(0); out.write(0)
        if (loop) {
            out.write(byteArrayOf(0x21, 0xFF.toByte(), 11))
            out.write("NETSCAPE2.0".toByteArray())
            out.write(byteArrayOf(3, 1, 0, 0, 0))
        }
    }

    private fun le16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }

    // ------------------------------------------------------------- cuantización por corte medio
    private fun quantize(argb: IntArray): Pair<IntArray, ByteArray> {
        // histograma reducido a 5 bits por canal
        val hist = HashMap<Int, Int>()
        for (c in argb) { val k = ((c shr 19) and 0x1F shl 10) or ((c shr 11) and 0x1F shl 5) or ((c shr 3) and 0x1F); hist[k] = (hist[k] ?: 0) + 1 }
        data class Box(val colors: MutableList<Int>)
        val boxes = mutableListOf(Box(hist.keys.toMutableList()))
        while (boxes.size < 256) {
            val box = boxes.filter { it.colors.size > 1 }.maxByOrNull { b -> range(b.colors) } ?: break
            val ch = widestChannel(box.colors)
            box.colors.sortBy { (it shr (10 - 5 * ch)) and 0x1F }
            val half = box.colors.size / 2
            val a = box.colors.subList(0, half).toMutableList()
            val b = box.colors.subList(half, box.colors.size).toMutableList()
            boxes.remove(box); boxes += Box(a); boxes += Box(b)
        }
        val palette = IntArray(boxes.size)
        val map = HashMap<Int, Int>()
        boxes.forEachIndexed { i, b ->
            var r = 0L; var g = 0L; var bl = 0L; var w = 0L
            for (k in b.colors) { val n = hist[k]!!.toLong(); r += ((k shr 10) and 0x1F) * n; g += ((k shr 5) and 0x1F) * n; bl += (k and 0x1F) * n; w += n; map[k] = i }
            palette[i] = (((r / w) * 255 / 31).toInt() shl 16) or (((g / w) * 255 / 31).toInt() shl 8) or ((bl / w) * 255 / 31).toInt()
        }
        val idx = ByteArray(argb.size) { i ->
            val c = argb[i]
            val k = ((c shr 19) and 0x1F shl 10) or ((c shr 11) and 0x1F shl 5) or ((c shr 3) and 0x1F)
            map[k]!!.toByte()
        }
        return palette to idx
    }

    private fun range(cs: List<Int>): Int = (0..2).maxOf { ch -> val v = cs.map { (it shr (10 - 5 * ch)) and 0x1F }; v.max() - v.min() }
    private fun widestChannel(cs: List<Int>): Int = (0..2).maxBy { ch -> val v = cs.map { (it shr (10 - 5 * ch)) and 0x1F }; v.max() - v.min() }

    // ------------------------------------------------------------- LZW
    private fun lzw(pixels: ByteArray, minCodeSize: Int) {
        out.write(minCodeSize)
        val clear = 1 shl minCodeSize
        val eoi = clear + 1
        val block = java.io.ByteArrayOutputStream()
        var bitBuf = 0
        var bitCount = 0
        var codeSize = minCodeSize + 1
        fun emit(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) { block.write(bitBuf and 0xFF); bitBuf = bitBuf ushr 8; bitCount -= 8 }
        }
        val dict = HashMap<Int, Int>()
        var next = eoi + 1
        emit(clear)
        var prefix = pixels[0].toInt() and 0xFF
        for (i in 1 until pixels.size) {
            val k = pixels[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val found = dict[key]
            if (found != null) { prefix = found; continue }
            emit(prefix)
            if (next < 4096) {
                dict[key] = next++
                if (next > (1 shl codeSize) && codeSize < 12) codeSize++
            } else {
                emit(clear); dict.clear(); next = eoi + 1; codeSize = minCodeSize + 1
            }
            prefix = k
        }
        emit(prefix)
        emit(eoi)
        if (bitCount > 0) block.write(bitBuf and 0xFF)
        val bytes = block.toByteArray()
        var p = 0
        while (p < bytes.size) { val n = minOf(255, bytes.size - p); out.write(n); out.write(bytes, p, n); p += n }
        out.write(0)
    }
}
