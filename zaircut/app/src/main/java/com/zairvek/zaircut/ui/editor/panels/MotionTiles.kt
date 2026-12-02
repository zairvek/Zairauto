package com.zairvek.zaircut.ui.editor.panels

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zairvek.zaircut.core.anim.AnimCategory
import com.zairvek.zaircut.core.anim.AnimDelta
import com.zairvek.zaircut.core.anim.AnimationPreset
import com.zairvek.zaircut.core.catalog.TransitionDef
import com.zairvek.zaircut.core.catalog.TransitionState
import com.zairvek.zaircut.core.catalog.Transitions

/**
 * Botones con vista previa animada para transiciones y animaciones: cada uno reproduce en bucle el mismo
 * movimiento que dibuja el motor (Transitions.state y AnimationPreset.fn), sobre el fotograma del proyecto.
 */

private val Accent = Color(0xFF7C3AED)

@Composable
private fun TileFrame(name: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black)
            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))) { content() }
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = TextAlign.Center)
    }
}

private fun DrawScope.panel(img: ImageBitmap?, tint: Color?, fallback: Color) {
    if (img != null) drawImage(img, dstSize = IntSize(size.width.toInt(), size.height.toInt()), colorFilter = tint?.let { ColorFilter.tint(it, BlendMode.Modulate) })
    else drawRect(fallback)
}

/** Transición: el clip anterior ([a]) sale y entra el siguiente ([b]); [def] null = corte directo. */
@Composable
fun TransitionTile(name: String, def: TransitionDef?, a: ImageBitmap?, b: ImageBitmap?, selected: Boolean, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "transicion")
    val p by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "p")
    TileFrame(name, selected, onClick) {
        Canvas(Modifier.fillMaxSize()) {
            // pausa con A, transición, pausa con B
            val t = ((p - 0.12f) / 0.76f).coerceIn(0f, 1f)
            val incoming = t >= 0.5f
            val st = if (def == null) TransitionState() else Transitions.state(def.id, incoming, if (incoming) (t - 0.5f) * 2f else t * 2f)
            val w = size.width; val h = size.height
            fun body() {
                withTransform({
                    translate(st.dx * w, st.dy * h)
                    rotate(st.rotation, center)
                    scale(st.scale, st.scale, center)
                }) {
                    if (incoming) panel(b, if (b === a) Accent else null, Accent) else panel(a, null, Color(0xFFFF3D6E))
                    // aproximación del desenfoque, el pixelado y la separación de color: velo claro
                    val veil = maxOf(st.blur, st.pixelate, st.rgbSplit) * 0.35f
                    if (veil > 0f) drawRect(Color.White, alpha = veil)
                }
            }
            when {
                st.wipe > 0f -> clipRect(left = st.wipe * w) { body() }
                st.wipe < 0f -> clipRect(right = (1f + st.wipe) * w) { body() }
                st.iris < 0.999f -> clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, st.iris * 0.9f * h)) }) { body() }
                else -> body()
            }
            if (st.fade > 0f) drawRect(Color(st.fadeColor.toInt()), alpha = st.fade.coerceIn(0f, 1f))
        }
    }
}

/** Animación de entrada, salida o continua aplicada a un recuadro con el fotograma (o a un bloque de color). */
@Composable
fun AnimationTile(name: String, preset: AnimationPreset?, img: ImageBitmap?, selected: Boolean, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "animacion")
    val p by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "p")
    TileFrame(name, selected, onClick) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color(0xFF22222C))
            val pr = when (preset?.category) {
                AnimCategory.IN -> (p / 0.6f).coerceIn(0f, 1f)
                AnimCategory.OUT -> ((p - 0.4f) / 0.6f).coerceIn(0f, 1f)
                AnimCategory.LOOP -> p
                null -> 0f
            }
            val d = preset?.fn?.invoke(pr) ?: AnimDelta()
            val w = size.width; val h = size.height
            val bw = w * 0.62f; val bh = h * 0.62f
            withTransform({
                translate(d.dx * w, d.dy * h)
                rotate(d.rotationAdd, center)
                scale(d.scaleMul, d.scaleMul, center)
            }) {
                val alpha = d.opacityMul.coerceIn(0f, 1f)
                val off = Offset(center.x - bw / 2, center.y - bh / 2)
                if (img != null) drawImage(img, dstOffset = IntOffset(off.x.toInt(), off.y.toInt()), dstSize = IntSize(bw.toInt(), bh.toInt()), alpha = alpha)
                else drawRoundRect(Color(0xFFFF3D6E), off, androidx.compose.ui.geometry.Size(bw * d.reveal.coerceIn(0.05f, 1f), bh), androidx.compose.ui.geometry.CornerRadius(6f, 6f), alpha = alpha)
            }
        }
    }
}
