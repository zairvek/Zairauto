package com.zairvek.zaircut.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import com.zairvek.zaircut.core.model.MediaAsset
import java.io.File
import kotlin.math.max

/** Resuelve recursos del proyecto a URIs reproducibles y genera derivados ligeros. */
class MediaResolver(private val context: Context, val files: ProjectFiles) {
    private val cacheDir = File(context.cacheDir, "engine").apply { mkdirs() }

    fun uriFor(a: MediaAsset): Uri {
        a.copiedPath?.let { rel -> val f = files.resolve(rel); if (f.exists()) return Uri.fromFile(f) }
        if (a.uri.startsWith(COLOR_SCHEME)) return colorImage(a.uri.removePrefix(COLOR_SCHEME).toLong(16))
        return Uri.parse(a.uri)
    }

    /** Imagen PNG de un color sólido (fondos, aperturas y cierres de color). */
    fun colorImage(argb: Long): Uri {
        val f = File(cacheDir, "color_%08X.png".format(argb))
        if (!f.exists()) {
            val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            b.eraseColor(argb.toInt())
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
        return Uri.fromFile(f)
    }

    /** Imagen transparente para rellenar huecos de las pistas de superposición. */
    fun transparent(): Uri {
        val f = File(cacheDir, "transparent.png")
        if (!f.exists()) {
            val b = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
        return Uri.fromFile(f)
    }

    /** Fotograma congelado extraído del video (se guarda en la carpeta del proyecto). */
    fun freezeFrame(video: MediaAsset, sourceUs: Long): Uri {
        val f = File(files.derived, "freeze_${video.id}_$sourceUs.png")
        if (!f.exists()) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uriFor(video))
                val bmp = r.getFrameAtTime(sourceUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: throw IllegalStateException("No se pudo extraer el fotograma")
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
            } finally { r.release() }
        }
        return Uri.fromFile(f)
    }

    private val bitmaps = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Carga un bitmap reducido (lado máximo [maxSide]). */
    fun bitmap(uri: Uri, maxSide: Int = 1440): Bitmap? {
        val key = "$uri|$maxSide"
        bitmaps.get(key)?.let { if (!it.isRecycled) return it }
        val b = runCatching {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                val s = info.size
                val k = max(s.width, s.height).toFloat() / maxSide
                if (k > 1f) dec.setTargetSize((s.width / k).toInt().coerceAtLeast(1), (s.height / k).toInt().coerceAtLeast(1))
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                dec.isMutableRequired = false
            }
        }.getOrElse { runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull() }
        if (b != null) bitmaps.put(key, b)
        return b
    }

    fun bitmap(a: MediaAsset, maxSide: Int = 1440): Bitmap? = bitmap(uriFor(a), maxSide)

    /** Comprueba si el archivo original sigue disponible. */
    fun isAvailable(a: MediaAsset): Boolean {
        if (a.uri.startsWith(COLOR_SCHEME)) return true
        val uri = uriFor(a)
        return runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)
    }

    companion object {
        const val COLOR_SCHEME = "zaircut://color/"
        fun colorUri(argb: Long) = COLOR_SCHEME + "%08X".format(argb)
    }
}
