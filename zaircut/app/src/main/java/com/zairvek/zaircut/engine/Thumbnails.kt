package com.zairvek.zaircut.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import com.zairvek.zaircut.core.audio.Pcm
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** Miniaturas de la línea de tiempo con caché en memoria y en disco (cacheDir/thumbs). */
class Thumbnails(private val context: Context) {
    private val mem = object : LruCache<String, Bitmap>(48 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private val dir = File(context.cacheDir, "thumbs").apply { mkdirs() }
    private val gate = Semaphore(2)

    fun cached(key: String): Bitmap? = mem.get(key)

    fun key(a: MediaAsset, uri: Uri, timeUs: Long, height: Int) = a.id + "_" + (timeUs / 250_000) + "_" + height + "_" + uri.hashCode()

    suspend fun frame(a: MediaAsset, uri: Uri, timeUs: Long, height: Int = 96): Bitmap? {
        val k = key(a, uri, timeUs, height)
        mem.get(k)?.let { return it }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                mem.get(k)?.let { return@withContext it }
                val f = File(dir, "$k.jpg")
                if (f.exists()) BitmapFactory.decodeFile(f.path)?.let { mem.put(k, it); return@withContext it }
                val b = runCatching {
                    when (a.kind) {
                        MediaKind.IMAGE -> MediaResolverLite.decode(context, uri, height * 2)
                        MediaKind.VIDEO -> {
                            val r = MediaMetadataRetriever()
                            try {
                                r.setDataSource(context, uri)
                                val w = if (a.displayHeight > 0) (height * a.displayWidth.toFloat() / a.displayHeight).toInt() else height * 16 / 9
                                r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, max(16, w), height)
                            } finally { r.release() }
                        }
                        MediaKind.AUDIO -> null
                    }
                }.getOrNull()
                if (b != null) {
                    mem.put(k, b)
                    runCatching { f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
                }
                b
            }
        }
    }

    fun clearDisk(): Long { val n = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }; dir.deleteRecursively(); dir.mkdirs(); mem.evictAll(); return n }
}

object MediaResolverLite {
    fun decode(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var s = 1
        while (max(opts.outWidth, opts.outHeight) / (s * 2) >= maxSide) s *= 2
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
    }
}

/** Formas de onda (picos cada 20 ms) con caché en disco. */
class Waveforms(private val context: Context) {
    private val dir = File(context.cacheDir, "waveforms").apply { mkdirs() }
    private val mem = HashMap<String, FloatArray>()
    private val gate = Semaphore(1)
    val stepUs = 20_000L

    fun cached(id: String) = mem[id]

    suspend fun peaks(a: MediaAsset, uri: Uri): FloatArray? {
        mem[a.id]?.let { return it }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                mem[a.id]?.let { return@withContext it }
                val f = File(dir, "${a.id}.wf")
                if (f.exists()) runCatching { DataInputStream(f.inputStream().buffered()).use { i -> FloatArray(i.readInt()) { i.readFloat() } } }.getOrNull()?.let { mem[a.id] = it; return@withContext it }
                val pcm: Pcm = runCatching { AudioDecoder.decode(context, uri, targetRate = 8000, mono = true) }.getOrNull() ?: return@withContext null
                val win = (8000 * stepUs / 1_000_000L).toInt()
                val n = (pcm.samples.size + win - 1) / win
                val peaks = FloatArray(n) { i -> var m = 0f; for (k in i * win until minOf(pcm.samples.size, (i + 1) * win)) m = max(m, abs(pcm.samples[k])); m }
                runCatching { DataOutputStream(f.outputStream().buffered()).use { o -> o.writeInt(n); peaks.forEach { o.writeFloat(it) } } }
                mem[a.id] = peaks
                peaks
            }
        }
    }

    fun clearDisk(): Long { val n = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }; dir.deleteRecursively(); dir.mkdirs(); mem.clear(); return n }
}
