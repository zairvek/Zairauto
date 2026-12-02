package com.zairvek.zaircut.ai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import com.zairvek.zaircut.core.audio.Pcm
import com.zairvek.zaircut.engine.gl.GlKit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Codifica una secuencia de Bitmaps (y opcionalmente PCM) en un MP4 H.264/AAC.
 * Se usa para resultados derivados: clips invertidos, objetos borrados, interpolación.
 */
class FrameEncoder(private val out: File, val width: Int, val height: Int, private val fps: Float, bitrate: Int = 0, private val rotation: Int = 0) {
    private val w = width and 1.inv()
    private val h = height and 1.inv()
    private val codec: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var videoTrack = -1
    private var audioTrack = -1
    private var muxerStarted = false
    private var expectAudio = false
    // muestras que llegan antes de arrancar el muxer (hace falta conocer todas las pistas para arrancarlo)
    private val pendingAudio = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>()
    private val pendingVideo = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>()
    private lateinit var eglDisplay: EGLDisplay
    private lateinit var eglContext: EGLContext
    private lateinit var eglSurface: EGLSurface
    private var program = 0
    private var tex = 0
    private var frameIndex = 0L
    private val info = MediaCodec.BufferInfo()

    init {
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h)
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        f.setInteger(MediaFormat.KEY_BIT_RATE, if (bitrate > 0) bitrate else (w * h * fps * 0.12f).toInt().coerceIn(2_000_000, 60_000_000))
        f.setFloat(MediaFormat.KEY_FRAME_RATE, fps)
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = codec.createInputSurface()
        codec.start()
        setupEgl(surface)
        if (rotation != 0) muxer.setOrientationHint(rotation)
    }

    fun withAudio(): FrameEncoder { expectAudio = true; return this }

    private fun setupEgl(surface: android.view.Surface) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2); EGL14.eglInitialize(eglDisplay, v, 0, v, 1)
        val attribs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1); val num = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, num, 0)
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        program = GlKit.program(
            "attribute vec2 aPos; varying vec2 vUv; void main(){ gl_Position = vec4(aPos,0.0,1.0); vUv = vec2(aPos.x*0.5+0.5, 0.5-aPos.y*0.5); }",
            "precision mediump float; varying vec2 vUv; uniform sampler2D uTex; void main(){ gl_FragColor = texture2D(uTex, vUv); }")
        tex = GlKit.newTexture()
    }

    /** Añade un fotograma; los tiempos se calculan con los FPS. */
    fun addFrame(bmp: Bitmap) {
        drain(false)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(program)
        GlKit.upload(tex, bmp)
        GlKit.bindTex(0, tex, GLES20.glGetUniformLocation(program, "uTex"))
        GlKit.drawQuad(0)
        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, (frameIndex * 1_000_000_000L / fps).toLong())
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        frameIndex++
    }

    /**
     * Codifica PCM a AAC y lo añade como pista de audio. Conviene llamarlo antes del primer [addFrame]:
     * así el audio (pequeño) espera en memoria y el video se escribe directamente al archivo.
     */
    fun addAudio(pcm: Pcm) {
        val ch = pcm.channels.coerceIn(1, 2)
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pcm.sampleRate, ch)
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val total = pcm.frames
        var pos = 0
        var inputDone = false
        val ai = MediaCodec.BufferInfo()
        while (true) {
            if (!inputDone) {
                val ii = enc.dequeueInputBuffer(10_000)
                if (ii >= 0) {
                    val buf = enc.getInputBuffer(ii)!!.order(ByteOrder.nativeOrder())
                    val maxFrames = buf.capacity() / (2 * ch)
                    val n = minOf(maxFrames, total - pos)
                    if (n <= 0) { enc.queueInputBuffer(ii, 0, 0, pos * 1_000_000L / pcm.sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                    else {
                        for (f in 0 until n) for (c in 0 until ch) buf.putShort((pcm.samples[(pos + f) * pcm.channels + c.coerceAtMost(pcm.channels - 1)].coerceIn(-1f, 1f) * 32767).toInt().toShort())
                        enc.queueInputBuffer(ii, 0, n * 2 * ch, pos * 1_000_000L / pcm.sampleRate, 0)
                        pos += n
                    }
                }
            }
            val oi = enc.dequeueOutputBuffer(ai, 10_000)
            if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                audioTrack = muxer.addTrack(enc.outputFormat); maybeStartMuxer()
            } else if (oi >= 0) {
                val ob = enc.getOutputBuffer(oi)!!
                if (ai.size > 0 && ai.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val copy = ByteBuffer.allocate(ai.size); ob.position(ai.offset); ob.limit(ai.offset + ai.size); copy.put(ob); copy.flip()
                    val bi = MediaCodec.BufferInfo().apply { set(0, ai.size, ai.presentationTimeUs, ai.flags) }
                    if (muxerStarted) muxer.writeSampleData(audioTrack, copy, bi) else pendingAudio += copy to bi
                }
                enc.releaseOutputBuffer(oi, false)
                if (ai.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        enc.stop(); enc.release()
    }

    private fun maybeStartMuxer() {
        if (muxerStarted) return
        if (videoTrack >= 0 && (!expectAudio || audioTrack >= 0)) {
            muxer.start(); muxerStarted = true
            flushPending()
        }
    }

    /** Escribe en orden lo que esperaba a que arrancara el muxer: los tiempos de cada pista deben crecer. */
    private fun flushPending() {
        for ((b, i) in pendingAudio) muxer.writeSampleData(audioTrack, b, i)
        pendingAudio.clear()
        for ((b, i) in pendingVideo) muxer.writeSampleData(videoTrack, b, i)
        pendingVideo.clear()
    }

    private fun drain(end: Boolean) {
        if (end) codec.signalEndOfInputStream()
        while (true) {
            val oi = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            if (oi == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!end) break else continue }
            if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { videoTrack = muxer.addTrack(codec.outputFormat); maybeStartMuxer(); continue }
            if (oi < 0) continue
            val ob = codec.getOutputBuffer(oi)!!
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                ob.position(info.offset); ob.limit(info.offset + info.size)
                if (muxerStarted) {
                    // primero lo pendiente (tiempos anteriores) y después esta muestra
                    flushPending()
                    muxer.writeSampleData(videoTrack, ob, info)
                } else {
                    val copy = ByteBuffer.allocate(info.size); copy.put(ob); copy.flip()
                    pendingVideo += copy to MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
                }
            }
            codec.releaseOutputBuffer(oi, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    }

    /** Cierra el archivo. Si se espera audio, llamar a [addAudio] antes. */
    fun finish() {
        drain(true)
        if (!muxerStarted) maybeStartMuxer()
        // se esperaba audio y no llegó: guardar al menos el video
        if (!muxerStarted && videoTrack >= 0) { muxer.start(); muxerStarted = true; pendingAudio.clear() }
        if (muxerStarted) flushPending()
        codec.stop(); codec.release()
        runCatching { muxer.stop() }; muxer.release()
        GLES20.glDeleteProgram(program); GlKit.deleteTexture(tex)
        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(eglDisplay, eglSurface); EGL14.eglDestroyContext(eglDisplay, eglContext); EGL14.eglTerminate(eglDisplay)
    }

    fun abort() { runCatching { codec.stop(); codec.release() }; runCatching { muxer.release() }; out.delete() }
}

/** Lectura eficiente de fotogramas de un video por índice (API 28+). */
class FrameReader(context: Context, uri: Uri) : AutoCloseable {
    private val r = MediaMetadataRetriever().apply { setDataSource(context, uri) }
    val frameCount: Int = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: 0
    val durationUs: Long = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) * 1000
    val fps: Float = if (durationUs > 0 && frameCount > 0) frameCount / (durationUs / 1e6f) else 30f
    val width: Int = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
    val height: Int = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
    val rotation: Int = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0

    fun indexAt(us: Long) = (us / 1e6 * fps).toInt().coerceIn(0, (frameCount - 1).coerceAtLeast(0))

    /** Fotogramas [start, start+count) en formato RGB_565 (menos memoria) o ARGB. */
    fun frames(start: Int, count: Int, argb: Boolean = true): List<Bitmap> {
        val n = count.coerceAtMost(frameCount - start).coerceAtLeast(1)
        if (byIndexWorks) {
            val p = MediaMetadataRetriever.BitmapParams().apply { preferredConfig = if (argb) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565 }
            runCatching { return r.getFramesAtIndex(start.coerceAtLeast(0), n, p) }.onFailure { byIndexWorks = false }
        }
        // alternativa: un fotograma por tiempo (más lenta, pero funciona en todos los decodificadores)
        return (start until start + n).mapNotNull { i -> r.getFrameAtTime((i * 1_000_000L / fps).toLong(), MediaMetadataRetriever.OPTION_CLOSEST) }
    }

    private var byIndexWorks = true

    fun frameAt(us: Long, maxSide: Int): Bitmap? {
        val ratio = if (width > height) maxSide.toFloat() / width else maxSide.toFloat() / height
        return if (ratio < 1f) r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, (width * ratio).toInt().coerceAtLeast(16), (height * ratio).toInt().coerceAtLeast(16))
        else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
    }

    override fun close() = r.release()
}
