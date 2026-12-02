package com.zairvek.zaircut.engine.gl

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.zairvek.zaircut.core.anim.ClipStateEvaluator
import com.zairvek.zaircut.core.anim.TrackSampler
import com.zairvek.zaircut.core.catalog.Effects
import com.zairvek.zaircut.core.catalog.TransitionState
import com.zairvek.zaircut.core.catalog.Transitions
import com.zairvek.zaircut.core.model.Background
import com.zairvek.zaircut.core.model.BackgroundType
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.FitMode
import com.zairvek.zaircut.core.model.MaskShape
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.core.vision.Stabilizer
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/** Datos de rostro por instante (coordenadas uv del fotograma original, y hacia abajo). */
data class FaceSample(val face: FloatArray, val eyes: FloatArray, val mouth: FloatArray)

fun interface FaceProvider { fun at(sourceUs: Long): FaceSample? }

/** Máscaras de segmentación por fotograma (luminancia 8 bits). */
interface MaskProvider {
    val width: Int
    val height: Int
    /** Índice estable del fotograma de máscara para el tiempo del original (para no re-subir). */
    fun indexFor(sourceUs: Long): Int
    fun frame(index: Int): ByteBuffer?
}

enum class RenderMode { CLIP, TRANSPARENT_FILLER, ADJUSTMENT }

/** Rango de efecto para la capa de ajuste (pista de efectos). */
data class TimedEffect(val startUs: Long, val endUs: Long, val effectId: String, val intensity: Float, val speed: Float)

/**
 * Todo lo que el shader de clip necesita. Es inmutable: un cambio de edición crea una
 * composición nueva con especificaciones nuevas.
 */
data class ClipRenderSpec(
    val outWidth: Int,
    val outHeight: Int,
    val mode: RenderMode = RenderMode.CLIP,
    val clip: Clip? = null,
    /** El clip ocupa la pista principal: rellena el fondo del lienzo. */
    val isMain: Boolean = false,
    val background: Background = Background(),
    val backgroundBitmap: Bitmap? = null,
    /** LUT horneada (filtro + ajustes + paleta), tamaño n: RGB float, r más rápido. */
    val lutSize: Int = 0,
    val lut: FloatArray? = null,
    val brushMask: Bitmap? = null,
    /** Transición de salida (la de entrada del clip siguiente). */
    val transitionOutId: String? = null,
    val transitionOutUs: Long = 0,
    val tracker: TrackSampler? = null,
    val regionTrackers: List<TrackSampler?> = emptyList(),
    val stabilization: Stabilizer.Data? = null,
    val stabilizationZoom: Float = 1f,
    val faces: FaceProvider? = null,
    val cutout: MaskProvider? = null,
    val timedEffects: List<TimedEffect> = emptyList(),
    /** Las marcas de tiempo que recibe el efecto son de la secuencia (true) o del clip (false). */
    val sequenceTimestamps: Boolean = true,
)

@UnstableApi
class ClipRenderEffect(val spec: ClipRenderSpec) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = ClipRenderProgram(spec)
}

@UnstableApi
class ClipRenderProgram(private val spec: ClipRenderSpec) : BaseGlShaderProgram(false, 1) {
    private var program = 0
    private val loc = HashMap<String, Int>()
    private var inW = 1
    private var inH = 1
    private var lutTex = 0
    private var bgTex = 0
    private var maskTex = 0
    private var cutTex = 0
    private var cutIndex = -1
    private var dummyTex = 0

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        inW = inputWidth; inH = inputHeight
        if (program == 0 && spec.mode != RenderMode.TRANSPARENT_FILLER) setup()
        return Size(spec.outWidth, spec.outHeight)
    }

    private fun setup() {
        // variante con solo las funciones que usa este clip, compartida entre clips del mismo contexto
        program = ProgramCache.acquire(Shaders.VERTEX_FULL, Shaders.clipFragment(ClipFeatures.of(spec)))
        dummyTex = GlKit.newTexture()
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(4))
        spec.lut?.let { data ->
            val n = spec.lutSize
            val bmp = Bitmap.createBitmap(n * n, n, Bitmap.Config.ARGB_8888)
            val px = IntArray(n * n * n)
            for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
                val i = ((b * n + g) * n + r) * 3
                val rr = (data[i] * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gg = (data[i + 1] * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bb = (data[i + 2] * 255f + 0.5f).toInt().coerceIn(0, 255)
                px[g * n * n + b * n + r] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
            bmp.setPixels(px, 0, n * n, 0, 0, n * n, n)
            lutTex = GlKit.newTexture(true)
            GlKit.upload(lutTex, bmp)
            bmp.recycle()
        }
        spec.backgroundBitmap?.let { bgTex = GlKit.newTexture(); GlKit.upload(bgTex, it) }
        spec.brushMask?.let { maskTex = GlKit.newTexture(); GlKit.upload(maskTex, it) }
        if (spec.cutout != null) cutTex = GlKit.newTexture()
    }

    private fun u(name: String): Int = loc.getOrPut(name) { GLES20.glGetUniformLocation(program, name) }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        if (spec.mode == RenderMode.TRANSPARENT_FILLER) {
            // hueco de una superposición: fotograma transparente, sin programa
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(program)
        val W = spec.outWidth.toFloat(); val H = spec.outHeight.toFloat()
        GLES20.glUniform2f(u("uInSize"), inW.toFloat(), inH.toFloat())
        GLES20.glUniform2f(u("uOutSize"), W, H)
        GlKit.bindTex(0, inputTexId, u("uTex"))
        GlKit.bindTex(1, if (bgTex != 0) bgTex else dummyTex, u("uBgTex"))
        GlKit.bindTex(2, if (maskTex != 0) maskTex else dummyTex, u("uMaskTex"))
        GlKit.bindTex(3, if (lutTex != 0) lutTex else dummyTex, u("uLut"))
        GlKit.bindTex(4, if (cutTex != 0) cutTex else dummyTex, u("uCutTex"))
        GLES20.glUniform1f(u("uMode"), when (spec.mode) { RenderMode.CLIP -> 0f; RenderMode.TRANSPARENT_FILLER -> 1f; RenderMode.ADJUSTMENT -> 2f })
        defaults()
        when (spec.mode) {
            RenderMode.TRANSPARENT_FILLER -> {}
            RenderMode.ADJUSTMENT -> drawAdjustment(presentationTimeUs)
            RenderMode.CLIP -> drawClip(presentationTimeUs)
        }
        GlKit.drawQuad(0)
    }

    private fun defaults() {
        GLES20.glUniform1f(u("uBgMode"), 0f)
        GLES20.glUniform1f(u("uOpacity"), 1f)
        GLES20.glUniform1f(u("uMaskShape"), -1f)
        GLES20.glUniform1f(u("uChromaOn"), 0f)
        GLES20.glUniform1f(u("uLutOn"), 0f)
        GLES20.glUniform1f(u("uSharpen"), 0f); GLES20.glUniform1f(u("uVignette"), 0f); GLES20.glUniform1f(u("uGrain"), 0f)
        GLES20.glUniform1fv(u("uFx"), 4, floatArrayOf(-1f, -1f, -1f, -1f), 0)
        GLES20.glUniform1fv(u("uFxI"), 4, FloatArray(4), 0)
        GLES20.glUniform1fv(u("uFxS"), 4, FloatArray(4), 0)
        GLES20.glUniform1f(u("uTrFade"), 0f); GLES20.glUniform4f(u("uTrFadeColor"), 0f, 0f, 0f, 1f)
        GLES20.glUniform1f(u("uTrBlur"), 0f); GLES20.glUniform1f(u("uTrPix"), 0f); GLES20.glUniform1f(u("uTrRgb"), 0f)
        GLES20.glUniform1f(u("uTrIris"), 1f); GLES20.glUniform1f(u("uTrWipe"), 0f)
        GLES20.glUniform3f(u("uRegP0"), 0f, 0f, 0f); GLES20.glUniform3f(u("uRegP1"), 0f, 0f, 0f)
        GLES20.glUniform1f(u("uCutOn"), 0f)
        GLES20.glUniform1f(u("uFaceOn"), 0f)
        GLES20.glUniform4f(u("uCrop"), 0f, 0f, 1f, 1f)
        GLES20.glUniform1f(u("uAspect"), inW.toFloat() / max(1, inH))
        val id = GlKit.toColumnMajor(Mat3().m)
        GLES20.glUniformMatrix3fv(u("uInvXf"), 1, false, id, 0)
        GLES20.glUniformMatrix3fv(u("uFillXf"), 1, false, id, 0)
        GLES20.glUniformMatrix3fv(u("uBgImgXf"), 1, false, id, 0)
    }

    private var lastActive: List<String>? = null

    private fun drawAdjustment(ptsUs: Long) {
        val active = spec.timedEffects.filter { ptsUs >= it.startUs && ptsUs < it.endUs }.take(4)
        // registro solo cuando cambia el conjunto activo: deja ver qué tiempos recibe la capa de ajuste
        val names = active.map { it.effectId }
        if (names != lastActive) {
            lastActive = names
            android.util.Log.i("zaircut-fx", "capa de ajuste: pts=$ptsUs µs, activos=$names, tramos=${spec.timedEffects.map { "${it.effectId}@${it.startUs}-${it.endUs}" }}")
        }
        val ids = FloatArray(4) { -1f }; val ins = FloatArray(4); val sps = FloatArray(4)
        active.forEachIndexed { i, e -> ids[i] = Effects.index(e.effectId).toFloat(); ins[i] = e.intensity; sps[i] = e.speed }
        GLES20.glUniform1fv(u("uFx"), 4, ids, 0)
        GLES20.glUniform1fv(u("uFxI"), 4, ins, 0)
        GLES20.glUniform1fv(u("uFxS"), 4, sps, 0)
        GLES20.glUniform1f(u("uTime"), ((ptsUs - (active.firstOrNull()?.startUs ?: 0)) / 1e6).toFloat())
    }

    private fun drawClip(ptsUs: Long) {
        val clip = spec.clip ?: return
        val W = spec.outWidth.toFloat(); val H = spec.outHeight.toFloat()
        val local = (if (spec.sequenceTimestamps) ptsUs - clip.startUs else ptsUs).coerceIn(0, max(0L, clip.durationUs - 1))
        val v = clip.visual
        val state = ClipStateEvaluator.evaluate(clip, local, spec.tracker)
        val tr = transitionState(clip, local)

        // tiempo en el original (para máscaras y rostros)
        val src = clip.source
        val sourceUs = if (src != null && clip.speed.let { !it.isIdentity } ) {
            val off = SpeedMath.outputToSourceUs(local, src.lengthUs, clip.speed)
            if (clip.reversed) src.outUs - off else src.inUs + off
        } else if (src != null) { if (clip.reversed) src.outUs - local else src.inUs + local } else local

        val crop = v.crop
        val cropW = (crop.right - crop.left).coerceAtLeast(0.01f)
        val cropH = (crop.bottom - crop.top).coerceAtLeast(0.01f)
        val frameAspect = (cropW * inW) / (cropH * inH)
        val canvasAspect = W / H
        val fitW: Float; val fitH: Float
        val fill = v.fit == FitMode.FILL
        if ((frameAspect > canvasAspect) xor fill) { fitW = W; fitH = W / frameAspect } else { fitH = H; fitW = H * frameAspect }
        val s = state.scale * tr.scale * spec.stabilizationZoom
        val w = fitW * s; val h = fitH * s
        val cx = (state.x + tr.dx) * W
        val cy = (state.y + tr.dy) * H
        val rot = state.rotation + tr.rotation
        val fx = if (v.transform.flipH) -1f else 1f
        val fy = if (v.transform.flipV) -1f else 1f
        // inversa: lienzo -> uv del fotograma recortado; luego estabilización
        var inv = Mat3.translate(0.5f, 0.5f) * Mat3.scale(fx / w, fy / h) * Mat3.rotate(-rot) * Mat3.translate(-cx, -cy)
        spec.stabilization?.at(sourceUs)?.let { c ->
            val k = clip.visual.stabilization?.strength ?: 1f
            // corrección en píxeles del original -> fracciones del recorte
            val dx = c.dx * k / (inW * cropW); val dy = c.dy * k / (inH * cropH)
            val stab = Mat3.translate(0.5f, 0.5f) * Mat3.scale(1f / frameAspect, 1f) * Mat3.rotate(Math.toDegrees(-c.angle.toDouble() * k).toFloat()) * Mat3.scale(frameAspect, 1f) * Mat3.translate(-0.5f - dx, -0.5f - dy)
            inv = stab * inv
        }
        GLES20.glUniformMatrix3fv(u("uInvXf"), 1, false, GlKit.toColumnMajor(inv.m), 0)
        GLES20.glUniform4f(u("uCrop"), crop.left, crop.top, crop.right, crop.bottom)
        GLES20.glUniform1f(u("uAspect"), frameAspect)

        // fondo (solo pista principal)
        if (spec.isMain) {
            val bg = spec.background
            when (bg.type) {
                BackgroundType.COLOR -> { GLES20.glUniform1f(u("uBgMode"), 1f); setColor("uBgColor", bg.color) }
                BackgroundType.BLUR -> {
                    GLES20.glUniform1f(u("uBgMode"), 2f); GLES20.glUniform1f(u("uBgBlur"), bg.blur)
                    // relleno: el fotograma cubre el lienzo
                    val fw: Float; val fh: Float
                    if (frameAspect > canvasAspect) { fh = H; fw = H * frameAspect } else { fw = W; fh = W / frameAspect }
                    val fillInv = Mat3.translate(0.5f, 0.5f) * Mat3.scale(1f / fw, 1f / fh) * Mat3.translate(-W / 2, -H / 2)
                    // pasar a uv del original (con recorte)
                    val cropM = Mat3.translate(crop.left, crop.top) * Mat3.scale(cropW, cropH)
                    GLES20.glUniformMatrix3fv(u("uFillXf"), 1, false, GlKit.toColumnMajor((cropM * fillInv).m), 0)
                }
                BackgroundType.IMAGE -> {
                    val b = spec.backgroundBitmap
                    if (b != null) {
                        GLES20.glUniform1f(u("uBgMode"), 3f)
                        val ia = b.width.toFloat() / b.height
                        val fw: Float; val fh: Float
                        if (ia > canvasAspect) { fh = H; fw = H * ia } else { fw = W; fh = W / ia }
                        val m = Mat3.translate(0.5f, 0.5f) * Mat3.scale(1f / fw, 1f / fh) * Mat3.translate(-W / 2, -H / 2)
                        GLES20.glUniformMatrix3fv(u("uBgImgXf"), 1, false, GlKit.toColumnMajor(m.m), 0)
                    } else { GLES20.glUniform1f(u("uBgMode"), 1f); setColor("uBgColor", bg.color) }
                }
            }
        }

        GLES20.glUniform1f(u("uOpacity"), state.opacity)

        // máscara
        v.mask?.let { m ->
            val shape = when (m.shape) { MaskShape.RECTANGLE -> 0f; MaskShape.ELLIPSE -> 1f; MaskShape.LINEAR -> 2f; MaskShape.MIRROR -> 3f; MaskShape.HEART -> 4f; MaskShape.STAR -> 5f; MaskShape.BRUSH -> if (maskTex != 0) 6f else -1f }
            GLES20.glUniform1f(u("uMaskShape"), shape)
            val ex = state.extras
            GLES20.glUniform4f(u("uMaskRect"), ex["mask.x"] ?: m.centerX, ex["mask.y"] ?: m.centerY, ex["mask.width"] ?: m.width, ex["mask.height"] ?: m.height)
            GLES20.glUniform1f(u("uMaskRot"), Math.toRadians((ex["mask.rotation"] ?: m.rotation).toDouble()).toFloat())
            GLES20.glUniform1f(u("uMaskFeather"), ex["mask.feather"] ?: m.feather)
            GLES20.glUniform1f(u("uMaskInvert"), if (m.invert) 1f else 0f)
            GLES20.glUniform1f(u("uMaskRound"), m.roundness)
        }
        // chroma
        v.chroma?.let { c ->
            GLES20.glUniform1f(u("uChromaOn"), 1f)
            GLES20.glUniform3f(u("uKey"), ((c.keyColor shr 16) and 0xFF) / 255f, ((c.keyColor shr 8) and 0xFF) / 255f, (c.keyColor and 0xFF) / 255f)
            GLES20.glUniform1f(u("uChromaStrength"), c.strength)
            GLES20.glUniform1f(u("uChromaSoft"), c.softness)
            GLES20.glUniform1f(u("uChromaSpill"), c.spill)
        }
        // color
        val col = v.color
        if (lutTex != 0) {
            GLES20.glUniform1f(u("uLutOn"), 1f)
            GLES20.glUniform1f(u("uLutSize"), spec.lutSize.toFloat())
            GLES20.glUniform1f(u("uLutMix"), (state.extras["color.amount"] ?: 1f).coerceIn(0f, 1f))
        }
        if (col.enabled) {
            GLES20.glUniform1f(u("uSharpen"), col.sharpen.coerceAtLeast(0f))
            GLES20.glUniform1f(u("uVignette"), col.vignette)
            GLES20.glUniform1f(u("uGrain"), col.grain.coerceAtLeast(0f))
        }
        // efectos del clip
        val clipFx = v.effects.filter { it.enabled }.take(4)
        val ids = FloatArray(4) { -1f }; val ins = FloatArray(4); val sps = FloatArray(4)
        clipFx.forEachIndexed { i, e ->
            ids[i] = Effects.index(e.effectId).toFloat()
            ins[i] = state.extras["effect.${e.id}.intensity"] ?: e.intensity
            sps[i] = e.params["speed"] ?: 0.5f
        }
        GLES20.glUniform1fv(u("uFx"), 4, ids, 0)
        GLES20.glUniform1fv(u("uFxI"), 4, ins, 0)
        GLES20.glUniform1fv(u("uFxS"), 4, sps, 0)
        GLES20.glUniform1f(u("uTime"), (local / 1e6).toFloat())
        // transición + desenfoque de animación
        GLES20.glUniform1f(u("uTrFade"), tr.fade)
        setColor("uTrFadeColor", tr.fadeColor)
        GLES20.glUniform1f(u("uTrBlur"), max(tr.blur, state.blur))
        GLES20.glUniform1f(u("uTrPix"), tr.pixelate)
        GLES20.glUniform1f(u("uTrRgb"), tr.rgbSplit)
        GLES20.glUniform1f(u("uTrIris"), tr.iris)
        GLES20.glUniform1f(u("uTrWipe"), tr.wipe)
        // regiones (mosaico / desenfoque localizado)
        v.mosaic.take(2).forEachIndexed { i, r ->
            var rx = r.centerX; var ry = r.centerY
            spec.regionTrackers.getOrNull(i)?.sample(clip.startUs + local)?.let { s -> rx = s[0]; ry = s[1] }
            GLES20.glUniform4f(u("uReg$i"), rx, ry, r.width, r.height)
            GLES20.glUniform3f(u("uRegP$i"), if (r.type.name == "MOSAIC") 1f else 2f, r.strength, if (r.ellipse) 1f else 0f)
        }
        // segmentación
        spec.cutout?.let { mp ->
            val idx = mp.indexFor(sourceUs)
            if (idx != cutIndex) { mp.frame(idx)?.let { GlKit.uploadLuminance(cutTex, mp.width, mp.height, it); cutIndex = idx } }
            if (cutIndex >= 0) {
                GLES20.glUniform1f(u("uCutOn"), 1f)
                GLES20.glUniform1f(u("uCutInvert"), 0f)
            }
        }
        // retoque
        val rt = v.retouch
        if (rt != null && rt.enabled) {
            val f = spec.faces?.at(sourceUs)
            if (f != null) {
                GLES20.glUniform1f(u("uFaceOn"), 1f)
                GLES20.glUniform4f(u("uFace"), f.face[0], f.face[1], f.face[2], f.face[3])
                GLES20.glUniform4f(u("uEyes"), f.eyes[0], f.eyes[1], f.eyes[2], f.eyes[3])
                GLES20.glUniform4f(u("uMouth"), f.mouth[0], f.mouth[1], f.mouth[2], f.mouth[3])
                GLES20.glUniform1f(u("uSmooth"), rt.smoothSkin)
                GLES20.glUniform1f(u("uWhiten"), rt.whitenTeeth)
                GLES20.glUniform1f(u("uBrightEyes"), rt.brightenEyes)
                GLES20.glUniform1f(u("uEnlarge"), rt.enlargeEyes)
                GLES20.glUniform1f(u("uSlim"), rt.slimFace)
                GLES20.glUniform1f(u("uNoseSlim"), rt.slimNose)
                GLES20.glUniform1f(u("uMouthScale"), rt.mouthSize)
                GLES20.glUniform1f(u("uBrowLift"), rt.eyebrowLift)
            }
        }
    }

    private fun setColor(name: String, argb: Long) {
        GLES20.glUniform4f(u(name), ((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f, ((argb shr 24) and 0xFF) / 255f)
    }

    private fun transitionState(clip: Clip, local: Long): TransitionState {
        var st = TransitionState()
        clip.transitionIn?.let { t ->
            val half = max(1L, t.durationUs / 2)
            if (local < half) st = Transitions.state(t.id, true, local.toFloat() / half)
        }
        val outId = spec.transitionOutId
        if (outId != null) {
            val half = max(1L, spec.transitionOutUs / 2)
            val start = clip.durationUs - half
            if (local >= start) {
                val o = Transitions.state(outId, false, (local - start).toFloat() / half)
                st = TransitionState(
                    dx = st.dx + o.dx, dy = st.dy + o.dy, scale = st.scale * o.scale, rotation = st.rotation + o.rotation,
                    fade = max(st.fade, o.fade), fadeColor = if (o.fade >= st.fade) o.fadeColor else st.fadeColor,
                    blur = max(st.blur, o.blur), pixelate = max(st.pixelate, o.pixelate), rgbSplit = max(st.rgbSplit, o.rgbSplit),
                    iris = min(st.iris, o.iris), wipe = if (o.wipe != 0f) o.wipe else st.wipe,
                )
            }
        }
        return st
    }

    override fun release() {
        super.release()
        if (program != 0) ProgramCache.release(program)
        GlKit.deleteTexture(lutTex); GlKit.deleteTexture(bgTex); GlKit.deleteTexture(maskTex); GlKit.deleteTexture(cutTex); GlKit.deleteTexture(dummyTex)
        program = 0
    }
}
