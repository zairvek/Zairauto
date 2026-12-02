package com.zairvek.zaircut.engine.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.opengl.GLES20
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.zairvek.zaircut.core.anim.ClipStateEvaluator
import com.zairvek.zaircut.core.anim.TrackSampler
import com.zairvek.zaircut.core.model.BlendMode
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.ProgressBarSettings
import com.zairvek.zaircut.core.model.StickerContent
import com.zairvek.zaircut.core.model.WatermarkPosition
import com.zairvek.zaircut.core.model.WatermarkSettings
import kotlin.math.max

/** Elemento gráfico de la capa superior: texto, sticker, imagen con modo de mezcla. */
data class GraphicItem(val clip: Clip, val order: Int)

/**
 * Escena de gráficos de un proyecto: todo lo que se dibuja sobre el video compuesto.
 * La usan la vista previa y la exportación con el mismo código.
 */
class GraphicsScene(
    val items: List<GraphicItem>,
    val trackers: Map<String, TrackSampler> = emptyMap(),
    val progressBar: ProgressBarSettings? = null,
    val watermark: WatermarkSettings? = null,
    val durationUs: Long = 0,
    /** Carga imágenes (stickers propios, marca de agua) por mediaId. */
    val imageLoader: (String) -> Bitmap? = { null },
) {
    val isEmpty: Boolean get() = items.isEmpty() && (progressBar?.enabled != true) && (watermark?.enabled != true)

    fun visible(t: Long): List<GraphicItem> = items.filter { it.clip.contains(t) }.sortedBy { it.order }
}

@UnstableApi
class GraphicsLayerEffect(private val scene: GraphicsScene, private val width: Int, private val height: Int) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = GraphicsLayerProgram(scene, width, height)
}

@UnstableApi
class GraphicsLayerProgram(private val scene: GraphicsScene, private val outW: Int, private val outH: Int) : BaseGlShaderProgram(false, 1) {
    private var copyProg = 0
    private var itemProg = 0
    private var blendProg = 0
    private val itemQuad = GlKit.floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private var ping = 0; private var pong = 0; private var pingFbo = 0; private var pongFbo = 0

    private class Tex(val id: Int, val naturalW: Float, val naturalH: Float, var lastUse: Long)
    private val cache = LinkedHashMap<String, Tex>()
    private var frameCounter = 0L

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        if (copyProg == 0) {
            copyProg = GlKit.program(Shaders.VERTEX_FULL, Shaders.COPY_FRAGMENT)
            itemProg = GlKit.program(Shaders.VERTEX_ITEM, Shaders.ITEM_FRAGMENT)
            blendProg = GlKit.program(Shaders.VERTEX_ITEM, Shaders.BLEND_FRAGMENT)
        }
        return Size(inputWidth, inputHeight)
    }

    private fun ensurePingPong(w: Int, h: Int) {
        if (ping != 0) return
        ping = GlKit.newTexture(); GlKit.allocRgba(ping, w, h); pingFbo = GlKit.fboFor(ping)
        pong = GlKit.newTexture(); GlKit.allocRgba(pong, w, h); pongFbo = GlKit.fboFor(pong)
    }

    private fun copy(tex: Int) {
        GLES20.glUseProgram(copyProg)
        GlKit.bindTex(0, tex, GLES20.glGetUniformLocation(copyProg, "uTex"))
        GlKit.drawQuad(0)
    }

    private fun texture(key: String, make: () -> TextRenderer.Result?): Tex? {
        frameCounter++
        cache[key]?.let { it.lastUse = frameCounter; return it }
        val r = make() ?: return null
        val id = GlKit.newTexture()
        GlKit.upload(id, r.bitmap)
        r.bitmap.recycle()
        val t = Tex(id, r.naturalW, r.naturalH, frameCounter)
        cache[key] = t
        if (cache.size > 48) {
            val old = cache.entries.minByOrNull { it.value.lastUse }!!
            GlKit.deleteTexture(old.value.id); cache.remove(old.key)
        }
        return t
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val outFbo = GlKit.currentFbo()
        val vp = GlKit.currentViewport()
        val w = vp[2].takeIf { it > 0 } ?: outW
        val h = vp[3].takeIf { it > 0 } ?: outH
        val t = presentationTimeUs
        val visible = scene.visible(t)
        val draws = ArrayList<Draw>()
        for (it in visible) prepare(it.clip, t, w, h)?.let(draws::add)
        scene.watermark?.takeIf { it.enabled }?.let { wm -> watermark(wm, w, h)?.let(draws::add) }
        scene.progressBar?.takeIf { it.enabled && scene.durationUs > 0 }?.let { pb ->
            val key = "progress|${pb.hashCode()}|${t * 600 / max(1L, scene.durationUs)}"
            texture(key) { ProgressRenderer.render(pb, w, h, t, scene.durationUs) }?.let { tex ->
                val cy = pb.y * h
                draws += Draw(tex, w / 2f, cy.coerceIn(tex.naturalH / 2, h - tex.naturalH / 2), 1f, 0f, 1f, BlendMode.NORMAL)
            }
        }

        GLES20.glDisable(GLES20.GL_BLEND)
        if (draws.none { it.blend != BlendMode.NORMAL }) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outFbo)
            GLES20.glViewport(0, 0, w, h)
            copy(inputTexId)
            if (draws.isNotEmpty()) {
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                for (d in draws) drawItem(itemProg, d, w, h, 0)
                GLES20.glDisable(GLES20.GL_BLEND)
            }
            return
        }
        ensurePingPong(w, h)
        var curTex = ping; var curFbo = pingFbo; var othTex = pong; var othFbo = pongFbo
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, curFbo)
        GLES20.glViewport(0, 0, w, h)
        copy(inputTexId)
        for (d in draws) {
            if (d.blend == BlendMode.NORMAL) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, curFbo)
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                drawItem(itemProg, d, w, h, 0)
                GLES20.glDisable(GLES20.GL_BLEND)
            } else {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, othFbo)
                copy(curTex)
                drawItem(blendProg, d, w, h, curTex)
                val tt = curTex; curTex = othTex; othTex = tt
                val tf = curFbo; curFbo = othFbo; othFbo = tf
            }
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outFbo)
        GLES20.glViewport(vp[0], vp[1], vp[2], vp[3])
        copy(curTex)
    }

    private class Draw(val tex: Tex, val cx: Float, val cy: Float, val scale: Float, val rotation: Float, val opacity: Float, val blend: BlendMode, val flipX: Boolean = false, val flipY: Boolean = false)

    private fun prepare(clip: Clip, t: Long, w: Int, h: Int): Draw? {
        val local = t - clip.startUs
        val st = ClipStateEvaluator.evaluate(clip, local, clip.tracking?.let { scene.trackers[it.targetClipId] })
        if (st.opacity <= 0.001f) return null
        val renderScale = (clip.visual.keyframes.scale.maxOfOrNull { it.value } ?: clip.visual.transform.scale).coerceIn(1f, 2f)
        val tex = when (clip.kind) {
            ClipKind.TEXT -> {
                val tc = clip.text ?: return null
                texture("txt|${clip.id}|${w}x$h|${TextRenderer.contentKey(tc, local, st.reveal)}") { TextRenderer.render(tc, w, h, renderScale, local, st.reveal) }
            }
            ClipKind.STICKER -> {
                val sc = clip.sticker ?: return null
                texture("stk|${clip.id}|${w}x$h|${StickerRenderer.frameKey(sc, local)}") { StickerRenderer.render(sc, w, local, renderScale, scene.imageLoader) }
            }
            ClipKind.IMAGE -> {
                val id = clip.source?.mediaId ?: return null
                texture("img|${clip.id}|${w}x$h") {
                    // imagen superpuesta con modo de mezcla: tamaño "encajado" en el lienzo
                    val src = scene.imageLoader(id) ?: return@texture null
                    val ia = src.width.toFloat() / src.height
                    val ca = w.toFloat() / h
                    val (fw, fh) = if (ia > ca) w.toFloat() to w / ia else h * ia to h.toFloat()
                    val b = Bitmap.createScaledBitmap(src, fw.toInt().coerceAtLeast(1), fh.toInt().coerceAtLeast(1), true)
                    TextRenderer.Result(b, fw, fh)
                }
            }
            else -> null
        } ?: return null
        val scale = if (clip.kind == ClipKind.TEXT || clip.kind == ClipKind.STICKER || clip.kind == ClipKind.IMAGE) st.scale else 1f
        return Draw(tex, st.x * w, st.y * h, scale, st.rotation, st.opacity, clip.visual.blend, clip.visual.transform.flipH, clip.visual.transform.flipV)
    }

    private fun watermark(wm: WatermarkSettings, w: Int, h: Int): Draw? {
        val tex = (if (wm.imageMediaId != null) texture("wm|img|${wm.imageMediaId}|$w|${wm.size}") {
            StickerRenderer.render(StickerContent("media:${wm.imageMediaId}", wm.imageMediaId, size = wm.size), w, 0, 1f, scene.imageLoader)
        } else texture("wm|txt|${wm.text}|$w|$h|${wm.size}") {
            val text = wm.text ?: "ZairCut"
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = h * 0.028f * (wm.size / 0.12f); color = 0xFFFFFFFF.toInt(); setShadowLayer(4f, 1f, 1f, 0x99000000.toInt()) }
            val tw = p.measureText(text).toInt() + 12; val th = (p.textSize * 1.5f).toInt()
            val b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            Canvas(b).drawText(text, 6f, p.textSize * 1.1f, p)
            TextRenderer.Result(b, tw.toFloat(), th.toFloat())
        }) ?: return null
        val m = 0.04f
        val cx = when (wm.position) { WatermarkPosition.TOP_LEFT, WatermarkPosition.BOTTOM_LEFT -> m * w + tex.naturalW / 2; else -> w - m * w - tex.naturalW / 2 }
        val cy = when (wm.position) { WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT -> m * h + tex.naturalH / 2; else -> h - m * h - tex.naturalH / 2 }
        return Draw(tex, cx, cy, 1f, 0f, wm.opacity, BlendMode.NORMAL)
    }

    private fun drawItem(prog: Int, d: Draw, w: Int, h: Int, bgTex: Int) {
        GLES20.glUseProgram(prog)
        // volteo horizontal o vertical: escala negativa sobre el centro del elemento
        val sx = if (d.flipX) -1f else 1f; val sy = if (d.flipY) -1f else 1f
        val q = Mat3.translate(d.cx, d.cy) * Mat3.rotate(d.rotation) * Mat3.scale(d.tex.naturalW * d.scale * sx, d.tex.naturalH * d.scale * sy) * Mat3.translate(-0.5f, -0.5f)
        GLES20.glUniformMatrix3fv(GLES20.glGetUniformLocation(prog, "uQuad"), 1, false, GlKit.toColumnMajor(q.m), 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(prog, "uOutSize"), w.toFloat(), h.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uOpacity"), d.opacity)
        GlKit.bindTex(0, d.tex.id, GLES20.glGetUniformLocation(prog, "uTex"))
        if (prog == blendProg) {
            GlKit.bindTex(1, bgTex, GLES20.glGetUniformLocation(prog, "uBg"))
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uBlend"), d.blend.ordinal.toFloat())
        }
        GlKit.drawQuad(0, itemQuad)
    }

    override fun release() {
        super.release()
        cache.values.forEach { GlKit.deleteTexture(it.id) }
        cache.clear()
        GlKit.deleteTexture(ping); GlKit.deleteTexture(pong); GlKit.deleteFbo(pingFbo); GlKit.deleteFbo(pongFbo)
        if (copyProg != 0) { GLES20.glDeleteProgram(copyProg); GLES20.glDeleteProgram(itemProg); GLES20.glDeleteProgram(blendProg) }
        copyProg = 0
    }
}
