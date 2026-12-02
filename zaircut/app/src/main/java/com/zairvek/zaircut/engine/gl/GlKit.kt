package com.zairvek.zaircut.engine.gl

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Utilidades GL mínimas y explícitas (GLES 2.0) para los programas propios de ZairCut. */
object GlKit {
    val FULL_QUAD: FloatBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))

    fun floatBuffer(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

    fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            throw IllegalStateException("Error al compilar shader: $log")
        }
        return s
    }

    fun program(vs: String, fs: String): Int {
        val p = GLES20.glCreateProgram()
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glBindAttribLocation(p, 0, "aPos")
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        GLES20.glDeleteShader(v); GLES20.glDeleteShader(f)
        if (ok[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(p)
            GLES20.glDeleteProgram(p)
            throw IllegalStateException("Error al enlazar programa: $log")
        }
        return p
    }

    fun newTexture(linear: Boolean = true): Int {
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
        val f = if (linear) GLES20.GL_LINEAR else GLES20.GL_NEAREST
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, f)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, f)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return t[0]
    }

    /** Sube un Bitmap: la fila 0 del bitmap queda en t = 0 (coordenadas "y hacia abajo"). */
    fun upload(tex: Int, bmp: Bitmap) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
    }

    fun uploadLuminance(tex: Int, w: Int, h: Int, data: ByteBuffer) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE, w, h, 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, data)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4)
    }

    fun allocRgba(tex: Int, w: Int, h: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
    }

    fun fboFor(tex: Int): Int {
        val f = IntArray(1)
        GLES20.glGenFramebuffers(1, f, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        return f[0]
    }

    fun deleteTexture(t: Int) { if (t != 0) GLES20.glDeleteTextures(1, intArrayOf(t), 0) }
    fun deleteFbo(f: Int) { if (f != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(f), 0) }

    fun currentFbo(): Int { val a = IntArray(1); GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, a, 0); return a[0] }
    fun currentViewport(): IntArray { val a = IntArray(4); GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, a, 0); return a }

    fun bindTex(unit: Int, tex: Int, loc: Int) {
        if (loc < 0) return
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glUniform1i(loc, unit)
    }

    fun drawQuad(posLoc: Int = 0, quad: FloatBuffer = FULL_QUAD) {
        // copia con posición propia: la vista previa y la exportación pueden dibujar a la vez
        val q = quad.duplicate().apply { position(0) }
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, q)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        // Con varias capas, Media3 comparte un único contexto GL entre todas las etapas:
        // no dejar un puntero de vértices a memoria propia ni otra unidad de textura activa.
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    /** Matriz 3x3 en orden por filas → orden por columnas para glUniformMatrix3fv. */
    fun toColumnMajor(m: FloatArray): FloatArray = floatArrayOf(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8])
}

/** Matriz afín 3x3 en orden por filas. */
class Mat3(val m: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)) {
    operator fun times(o: Mat3): Mat3 {
        val a = m; val b = o.m
        val r = FloatArray(9)
        for (i in 0..2) for (j in 0..2) r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]
        return Mat3(r)
    }

    fun apply(x: Float, y: Float): Pair<Float, Float> = (m[0] * x + m[1] * y + m[2]) to (m[3] * x + m[4] * y + m[5])

    companion object {
        fun translate(x: Float, y: Float) = Mat3(floatArrayOf(1f, 0f, x, 0f, 1f, y, 0f, 0f, 1f))
        fun scale(x: Float, y: Float) = Mat3(floatArrayOf(x, 0f, 0f, 0f, y, 0f, 0f, 0f, 1f))
        /** Rotación en coordenadas con y hacia abajo: ángulo positivo = sentido horario en pantalla. */
        fun rotate(deg: Float): Mat3 {
            val r = Math.toRadians(deg.toDouble())
            val c = kotlin.math.cos(r).toFloat(); val s = kotlin.math.sin(r).toFloat()
            return Mat3(floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f))
        }
    }
}
