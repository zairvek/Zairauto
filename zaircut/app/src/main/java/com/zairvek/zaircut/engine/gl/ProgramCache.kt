package com.zairvek.zaircut.engine.gl

import android.opengl.EGL14
import android.opengl.GLES20

/**
 * Programas GL compartidos entre las instancias que usan el mismo contexto EGL.
 *
 * Con varias capas, Media3 procesa todas las secuencias en un único contexto y un único hilo.
 * Compilar el mismo shader para cada clip multiplicaba el tiempo de arranque (en GPU por
 * software, unos 20 s por programa). Aquí cada variante se compila una vez por contexto y se
 * libera cuando la suelta la última instancia, siempre en el hilo GL de ese contexto.
 */
internal object ProgramCache {
    private class Entry(val key: String, val id: Int, var refs: Int)
    private val byKey = HashMap<String, Entry>()

    private fun contextKey(): Long = EGL14.eglGetCurrentContext().nativeHandle

    @Synchronized
    fun acquire(vertex: String, fragment: String): Int {
        val key = "${contextKey()}|${vertex.hashCode()}|${fragment.length}|${fragment.hashCode()}"
        byKey[key]?.let { e ->
            if (GLES20.glIsProgram(e.id)) { e.refs++; return e.id }
            byKey.remove(key) // el contexto anterior con el mismo identificador ya no existe
        }
        val id = GlKit.program(vertex, fragment)
        byKey[key] = Entry(key, id, 1)
        return id
    }

    @Synchronized
    fun release(id: Int) {
        if (id == 0) return
        val prefix = "${contextKey()}|"
        val e = byKey.values.firstOrNull { it.id == id && it.key.startsWith(prefix) } ?: run { GLES20.glDeleteProgram(id); return }
        e.refs--
        if (e.refs <= 0) {
            GLES20.glDeleteProgram(e.id)
            byKey.remove(e.key)
        }
    }
}

/** Qué bloques opcionales del shader de clip necesita cada especificación. */
object ClipFeatures {
    fun fxDefine(effectId: String) = "USE_FX_" + effectId.uppercase()

    fun of(spec: ClipRenderSpec): Set<String> {
        val f = HashSet<String>()
        when (spec.mode) {
            RenderMode.TRANSPARENT_FILLER -> return f
            RenderMode.ADJUSTMENT -> {
                f += "F_FX"
                spec.timedEffects.forEach { f += fxDefine(it.effectId) }
                return f
            }
            RenderMode.CLIP -> {}
        }
        val c = spec.clip ?: return f
        val v = c.visual
        val fx = v.effects.filter { it.enabled }
        if (fx.isNotEmpty()) { f += "F_FX"; fx.forEach { f += fxDefine(it.effectId) } }
        val a = c.animation
        if (c.transitionIn != null || spec.transitionOutId != null || a.inAnim != null || a.outAnim != null || a.loopAnim != null) f += "F_TRANS"
        if (v.mask != null) f += "F_MASK"
        if (v.chroma != null) f += "F_CHROMA"
        if (spec.lut != null) f += "F_LUT"
        val col = v.color
        if (col.enabled && (col.sharpen > 0f || col.vignette != 0f || col.grain > 0f)) f += "F_DETAIL"
        if (v.mosaic.isNotEmpty()) f += "F_REGIONS"
        if (spec.cutout != null) f += "F_CUT"
        if (v.retouch?.enabled == true && spec.faces != null) f += "F_FACE"
        if (spec.isMain && (spec.background.type == com.zairvek.zaircut.core.model.BackgroundType.BLUR || spec.background.type == com.zairvek.zaircut.core.model.BackgroundType.IMAGE)) f += "F_BG"
        return f
    }
}
