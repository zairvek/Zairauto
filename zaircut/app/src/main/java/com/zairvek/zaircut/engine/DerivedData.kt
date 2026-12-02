package com.zairvek.zaircut.engine

import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.core.vision.Stabilizer
import com.zairvek.zaircut.core.vision.TrackData
import com.zairvek.zaircut.engine.gl.FaceProvider
import com.zairvek.zaircut.engine.gl.FaceSample
import com.zairvek.zaircut.engine.gl.MaskProvider
import kotlinx.serialization.Serializable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.roundToInt

/**
 * Secuencia de máscaras (segmentación de persona/objeto) guardada por fotograma, comprimida.
 * Formato: "ZCMS" v1, ancho, alto, fps, n, tabla de desplazamientos, bloques deflate.
 */
object MaskSequenceFile {
    class Writer(private val file: File, private val width: Int, private val height: Int, private val fps: Float) {
        private val frames = ArrayList<ByteArray>()
        fun add(luma: ByteArray) {
            require(luma.size == width * height)
            val d = Deflater(5); d.setInput(luma); d.finish()
            val buf = ByteArray(luma.size + 64); val out = java.io.ByteArrayOutputStream()
            while (!d.finished()) { val n = d.deflate(buf); out.write(buf, 0, n) }
            d.end(); frames += out.toByteArray()
        }
        fun close() {
            DataOutputStream(file.outputStream().buffered()).use { o ->
                o.writeBytes("ZCMS"); o.writeInt(1); o.writeInt(width); o.writeInt(height); o.writeFloat(fps); o.writeInt(frames.size)
                var off = 4 + 4 * 5 + 8L * frames.size + 4L * frames.size
                for (f in frames) { o.writeLong(off); off += f.size }
                for (f in frames) o.writeInt(f.size)
                for (f in frames) o.write(f)
            }
        }
    }

    class Reader(private val file: File) : MaskProvider {
        override val width: Int
        override val height: Int
        val fps: Float
        val count: Int
        private val offsets: LongArray
        private val sizes: IntArray
        private val cache = object : LinkedHashMap<Int, ByteBuffer>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteBuffer>?) = size > 6
        }

        init {
            DataInputStream(file.inputStream().buffered()).use { i ->
                val magic = ByteArray(4); i.readFully(magic)
                require(String(magic) == "ZCMS") { "Archivo de máscara no válido" }
                i.readInt(); width = i.readInt(); height = i.readInt(); fps = i.readFloat(); count = i.readInt()
                offsets = LongArray(count) { i.readLong() }
                sizes = IntArray(count) { i.readInt() }
            }
        }

        override fun indexFor(sourceUs: Long): Int = (sourceUs / 1e6 * fps).roundToInt().coerceIn(0, count - 1)

        @Synchronized
        override fun frame(index: Int): ByteBuffer? {
            if (index !in 0 until count) return null
            cache[index]?.let { it.position(0); return it }
            val comp = ByteArray(sizes[index])
            RandomAccessFile(file, "r").use { it.seek(offsets[index]); it.readFully(comp) }
            val inf = Inflater(); inf.setInput(comp)
            val raw = ByteArray(width * height)
            var n = 0
            while (!inf.finished() && n < raw.size) n += inf.inflate(raw, n, raw.size - n)
            inf.end()
            val bb = ByteBuffer.allocateDirect(raw.size); bb.put(raw); bb.position(0)
            cache[index] = bb
            return bb
        }
    }
}

@Serializable
data class FaceFrame(val timeUs: Long, val face: List<Float>, val eyes: List<Float>, val mouth: List<Float>)

@Serializable
data class FaceTrack(val frames: List<FaceFrame>)

object DerivedJson {
    fun readTrack(f: File): TrackData? = runCatching { ProjectJson.json.decodeFromString(TrackData.serializer(), f.readText()) }.getOrNull()
    fun writeTrack(f: File, d: TrackData) = f.writeText(ProjectJson.json.encodeToString(TrackData.serializer(), d))
    fun readStab(f: File): Stabilizer.Data? = runCatching { ProjectJson.json.decodeFromString(Stabilizer.Data.serializer(), f.readText()) }.getOrNull()
    fun writeStab(f: File, d: Stabilizer.Data) = f.writeText(ProjectJson.json.encodeToString(Stabilizer.Data.serializer(), d))
    fun readFaces(f: File): FaceTrack? = runCatching { ProjectJson.json.decodeFromString(FaceTrack.serializer(), f.readText()) }.getOrNull()
    fun writeFaces(f: File, d: FaceTrack) = f.writeText(ProjectJson.json.encodeToString(FaceTrack.serializer(), d))

    fun faceProvider(t: FaceTrack): FaceProvider? {
        if (t.frames.isEmpty()) return null
        val fr = t.frames.sortedBy { it.timeUs }
        return FaceProvider { us ->
            val i = fr.binarySearchBy(us) { it.timeUs }.let { if (it >= 0) it else (-it - 2).coerceAtLeast(0) }
            val a = fr[i.coerceAtMost(fr.size - 1)]
            val b = fr.getOrNull(i + 1)
            if (b == null || b.timeUs - a.timeUs > 1_000_000) {
                if (kotlin.math.abs(a.timeUs - us) > 700_000) null else FaceSample(a.face.toFloatArray(), a.eyes.toFloatArray(), a.mouth.toFloatArray())
            } else {
                val k = ((us - a.timeUs).toFloat() / (b.timeUs - a.timeUs)).coerceIn(0f, 1f)
                fun lerp(x: List<Float>, y: List<Float>) = FloatArray(x.size) { x[it] + (y[it] - x[it]) * k }
                FaceSample(lerp(a.face, b.face), lerp(a.eyes, b.eyes), lerp(a.mouth, b.mouth))
            }
        }
    }
}
