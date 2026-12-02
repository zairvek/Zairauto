package com.zairvek.zaircut.engine.gl

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.util.LruCache
import com.zairvek.zaircut.core.catalog.Effects
import com.zairvek.zaircut.data.DiagLog
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/**
 * Miniaturas de efectos: dibuja un fotograma con un efecto del catálogo usando el mismo shader que la vista
 * previa y la exportación, en un contexto GL propio fuera de pantalla (un único hilo). Así cada botón del panel
 * de efectos enseña cómo queda el efecto sobre el video, no solo su nombre.
 *
 * Si un efecto no compila en la GPU del teléfono, el error queda en el informe de diagnóstico con su nombre:
 * sirve también para encontrar shaders que fallan en un dispositivo concreto.
 */
object EffectThumbnails {
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "miniaturas-efectos") }.asCoroutineDispatcher()
    private var display: EGLDisplay? = null
    private var context: EGLContext? = null
    private var surface: EGLSurface? = null
    private val programs = HashMap<String, Int>()
    private val failed = HashSet<String>()
    private val cache = LruCache<String, Bitmap>(96)

    /** [srcKey] identifica el fotograma de origen (para la caché). Devuelve null si el efecto no se puede dibujar. */
    suspend fun render(src: Bitmap, srcKey: String, effectId: String, intensity: Float = 0.8f, timeS: Float = 0.7f): Bitmap? {
        val key = "$srcKey|$effectId|$intensity"
        cache.get(key)?.let { return it }
        return withContext(dispatcher) {
            cache.get(key) ?: runCatching { draw(src, effectId, intensity, timeS) }
                .onFailure { e -> if (failed.add(effectId)) DiagLog.error("EFECTOS", "No se pudo dibujar la miniatura del efecto $effectId", e) }
                .getOrNull()?.also { cache.put(key, it) }
        }
    }

    private fun ensureGl() {
        if (context != null) return
        val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2); EGL14.eglInitialize(d, v, 0, v, 1)
        val attribs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        check(EGL14.eglChooseConfig(d, attribs, 0, configs, 0, 1, n, 0) && n[0] > 0) { "Sin configuración EGL" }
        val c = EGL14.eglCreateContext(d, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val s = EGL14.eglCreatePbufferSurface(d, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(d, s, s, c)) { "No se pudo activar el contexto GL" }
        display = d; context = c; surface = s
    }

    private fun draw(src: Bitmap, effectId: String, intensity: Float, timeS: Float): Bitmap {
        ensureGl()
        val w = src.width; val h = src.height
        val prog = programs.getOrPut(effectId) {
            GlKit.program(Shaders.VERTEX_FULL, Shaders.clipFragment(setOf("F_FX", ClipFeatures.fxDefine(effectId))))
        }
        val inTex = GlKit.newTexture(); GlKit.upload(inTex, src)
        val outTex = GlKit.newTexture()
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        val fbo = IntArray(1)
        GLES20.glGenFramebuffers(1, fbo, 0)
        try {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0])
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, outTex, 0)
            GLES20.glViewport(0, 0, w, h)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glUseProgram(prog)
            fun u(n: String) = GLES20.glGetUniformLocation(prog, n)
            // el mismo camino que la capa de ajuste (pista de efectos): uMode = 2, sin transformar el fotograma
            for ((unit, name) in listOf(0 to "uTex", 1 to "uBgTex", 2 to "uMaskTex", 3 to "uLut", 4 to "uCutTex")) GlKit.bindTex(unit, inTex, u(name))
            GLES20.glUniform2f(u("uInSize"), w.toFloat(), h.toFloat())
            GLES20.glUniform2f(u("uOutSize"), w.toFloat(), h.toFloat())
            GLES20.glUniform1f(u("uMode"), 2f)
            GLES20.glUniform1f(u("uBgMode"), 0f)
            GLES20.glUniform1f(u("uOpacity"), 1f)
            GLES20.glUniform1f(u("uMaskShape"), -1f)
            GLES20.glUniform1f(u("uChromaOn"), 0f); GLES20.glUniform1f(u("uLutOn"), 0f)
            GLES20.glUniform1f(u("uSharpen"), 0f); GLES20.glUniform1f(u("uVignette"), 0f); GLES20.glUniform1f(u("uGrain"), 0f)
            GLES20.glUniform1fv(u("uFx"), 4, floatArrayOf(Effects.index(effectId).toFloat(), -1f, -1f, -1f), 0)
            GLES20.glUniform1fv(u("uFxI"), 4, floatArrayOf(intensity, 0f, 0f, 0f), 0)
            GLES20.glUniform1fv(u("uFxS"), 4, floatArrayOf(0.5f, 0f, 0f, 0f), 0)
            GLES20.glUniform1f(u("uTime"), timeS)
            GLES20.glUniform1f(u("uTrFade"), 0f); GLES20.glUniform4f(u("uTrFadeColor"), 0f, 0f, 0f, 1f)
            GLES20.glUniform1f(u("uTrBlur"), 0f); GLES20.glUniform1f(u("uTrPix"), 0f); GLES20.glUniform1f(u("uTrRgb"), 0f)
            GLES20.glUniform1f(u("uTrIris"), 1f); GLES20.glUniform1f(u("uTrWipe"), 0f)
            GLES20.glUniform3f(u("uRegP0"), 0f, 0f, 0f); GLES20.glUniform3f(u("uRegP1"), 0f, 0f, 0f)
            GLES20.glUniform1f(u("uCutOn"), 0f); GLES20.glUniform1f(u("uFaceOn"), 0f)
            GLES20.glUniform4f(u("uCrop"), 0f, 0f, 1f, 1f)
            GLES20.glUniform1f(u("uAspect"), w.toFloat() / h)
            val id = GlKit.toColumnMajor(Mat3().m)
            for (n in listOf("uInvXf", "uFillXf", "uBgImgXf")) GLES20.glUniformMatrix3fv(u(n), 1, false, id, 0)
            GlKit.drawQuad(0)
            val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            val err = GLES20.glGetError()
            check(err == GLES20.GL_NO_ERROR) { "Error GL $err al dibujar el efecto $effectId" }
            buf.rewind()
            // la fila 0 de glReadPixels corresponde a la parte de arriba del fotograma (el shader invierte la y)
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(buf) }
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glDeleteFramebuffers(1, fbo, 0)
            GlKit.deleteTexture(inTex); GlKit.deleteTexture(outTex)
        }
    }
}
