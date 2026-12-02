package com.zairvek.zaircut.ui.editor

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.MarkerKind
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.Track
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.engine.MediaResolver
import com.zairvek.zaircut.engine.Thumbnails
import com.zairvek.zaircut.engine.Waveforms
import com.zairvek.zaircut.ui.theme.TimelineColors
import kotlin.math.abs


import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class TimelineCallbacks(
    val seek: (Long, Boolean) -> Unit,
    val select: (String?) -> Unit,
    val move: (clipId: String, toTrackId: String, toStartUs: Long) -> Unit,
    val trimStart: (clipId: String, newStartUs: Long) -> Unit,
    val trimEnd: (clipId: String, newEndUs: Long) -> Unit,
    val transitionTap: (clipId: String) -> Unit,
    val toggleTrack: (trackId: String, what: String) -> Unit,
    /** Botón «+» al final de la pista principal. */
    val addMedia: () -> Unit = {},
)

/** Orden visual de las pistas: textos/stickers/efectos arriba, superposiciones, principal y audio abajo. */
fun timelineRows(p: Project): List<Track> {
    val top = p.tracks.filter { it.type == TrackType.TEXT || it.type == TrackType.STICKER || it.type == TrackType.EFFECT }.reversed()
    val overlays = p.tracks.filter { it.type == TrackType.OVERLAY }.reversed()
    val main = p.tracks.filter { it.type == TrackType.MAIN }
    val audio = p.tracks.filter { it.type == TrackType.AUDIO }
    return top + overlays + main + audio
}

@Composable
fun Timeline(
    project: Project,
    positionUs: Long,
    selectedId: String?,
    resolver: MediaResolver,
    thumbnails: Thumbnails,
    waveforms: Waveforms,
    cb: TimelineCallbacks,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    var pxPerSec by remember { mutableFloatStateOf(with(density) { 64.dp.toPx() }) }
    var widthPx by remember { mutableStateOf(1) }
    val rows = timelineRows(project)
    val rulerH = with(density) { 26.dp.toPx() }
    fun rowH(t: Track) = with(density) { when (t.type) { TrackType.MAIN -> 64.dp; TrackType.OVERLAY -> 50.dp; TrackType.AUDIO -> 44.dp; else -> 36.dp }.toPx() }
    val gap = with(density) { 4.dp.toPx() }
    val rowTops = remember(rows, density) { var y = rulerH; rows.map { t -> val top = y; y += rowH(t) + gap; top } }
    val totalH = (rowTops.lastOrNull()?.let { it + rowH(rows.last()) } ?: rulerH) + gap * 2
    val totalHDp = with(density) { totalH.toDp() }
    val handleW = with(density) { 14.dp.toPx() }
    val snapPx = with(density) { 10.dp.toPx() }
    val slop = LocalViewConfiguration.current.touchSlop

    // Posición propia de la vista: el dedo la mueve al instante y el reproductor solo se prepara al soltar.
    var pos by remember { mutableLongStateOf(positionUs) }
    var interacting by remember { mutableStateOf(false) }
    LaunchedEffect(positionUs) { if (!interacting) pos = positionUs }
    val scope = rememberCoroutineScope()
    var flingJob by remember { mutableStateOf<Job?>(null) }
    val rowsS by rememberUpdatedState(rows)
    val rowTopsS by rememberUpdatedState(rowTops)
    val proj by rememberUpdatedState(project)
    val sel by rememberUpdatedState(selectedId)
    val cbs by rememberUpdatedState(cb)

    fun xOf(us: Long, center: Float = widthPx / 2f) = center + (us - pos) / 1e6f * pxPerSec
    fun usAt(x: Float) = (pos + ((x - widthPx / 2f) / pxPerSec * 1e6f).toLong())

    // miniaturas y formas de onda visibles
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    val waves = remember { mutableStateMapOf<String, FloatArray>() }
    val visibleStart = usAt(0f) - 2_000_000
    val visibleEnd = usAt(widthPx.toFloat()) + 2_000_000
    val tileKeys = remember(project, pxPerSec, visibleStart / 2_000_000, visibleEnd / 2_000_000) {
        val out = ArrayList<Triple<String, Clip, Long>>()
        for (t in rows) if (t.type == TrackType.MAIN || t.type == TrackType.OVERLAY) for (c in t.clips) {
            if (c.endUs < visibleStart || c.startUs > visibleEnd) continue
            val a = project.asset(c.source?.mediaId) ?: continue
            if (a.kind == MediaKind.AUDIO) continue
            val tileW = rowH(t) * (if (a.displayHeight > 0) a.displayWidth.toFloat() / a.displayHeight else 1f).coerceIn(0.5f, 2f)
            val tileUs = (tileW / pxPerSec * 1e6f).toLong().coerceAtLeast(100_000)
            var tl = c.startUs
            while (tl < c.endUs) {
                if (tl + tileUs >= visibleStart && tl <= visibleEnd) {
                    val local = tl - c.startUs
                    val src = if (a.kind == MediaKind.IMAGE) 0L else (c.freezeAtUs ?: ((c.source?.inUs ?: 0) + SpeedMath.outputToSourceUs(local, c.source?.lengthUs ?: 0, c.speed)))
                    out += Triple(a.id + "@" + (src / 250_000), c, src)
                }
                tl += tileUs
            }
        }
        out
    }
    LaunchedEffect(tileKeys) {
        for ((key, c, src) in tileKeys) {
            if (thumbs.containsKey(key)) continue
            val a = proj.asset(c.source?.mediaId) ?: continue
            thumbnails.frame(a, resolver.uriFor(a), src, 72)?.let { thumbs[key] = it.asImageBitmap() }
        }
    }
    val audioIds = remember(project) { project.tracks.flatMap { it.clips }.filter { it.hasMediaAudio }.mapNotNull { it.source?.mediaId }.distinct() }
    LaunchedEffect(audioIds) {
        for (id in audioIds) {
            if (waves.containsKey(id)) continue
            val a = proj.asset(id) ?: continue
            if (!a.hasAudio && a.kind != MediaKind.AUDIO) continue
            waveforms.peaks(a, resolver.uriFor(a))?.let { waves[id] = it }
        }
    }

    // estado de arrastre
    var dragPreview by remember { mutableStateOf<DragPreview?>(null) }

    val vscroll = rememberScrollState()
    Box(modifier.fillMaxWidth().background(Color(0xFF101217))) {
        Box(Modifier.fillMaxSize().verticalScroll(vscroll)) {
            Canvas(
                Modifier.fillMaxWidth().height(totalHDp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            flingJob?.cancel()
                            interacting = true
                            val vt = VelocityTracker()
                            vt.addPosition(down.uptimeMillis, down.position)
                            widthPx = size.width
                            val start = down.position
                            val startPos = pos
                            val p0 = proj
                            val rowIdx = rowTopsS.indexOfLast { start.y >= it }.takeIf { it >= 0 && start.y <= rowTopsS[it] + rowH(rowsS[it]) }
                            val track = rowIdx?.let { rowsS.getOrNull(it) }
                            val tUs = usAt(start.x)
                            val clip = track?.clips?.firstOrNull { tUs >= it.startUs && tUs < it.endUs }
                            val selClip = sel?.let { id -> p0.findClip(id) }
                            // ¿asa de recorte del clip seleccionado?
                            var trimMode = 0
                            if (selClip != null) {
                                val (st, sc) = selClip
                                val r = rowsS.indexOfFirst { it.id == st.id }
                                if (r >= 0 && start.y >= rowTopsS[r] - 6 && start.y <= rowTopsS[r] + rowH(rowsS[r]) + 6) {
                                    val xs = xOf(sc.startUs); val xe = xOf(sc.endUs)
                                    if (abs(start.x - xs) < handleW * 1.2f) trimMode = -1 else if (abs(start.x - xe) < handleW * 1.2f) trimMode = 1
                                }
                            }
                            var mode = if (trimMode != 0) "trim" else "pending"
                            var moved = false
                            var lastX = start.x
                            var pinchStart = 0f
                            var pinchBase = pxPerSec
                            val longPressMs = 380L
                            val downTime = System.currentTimeMillis()
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                val pressed = ev.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    val d = (pressed[0].position - pressed[1].position).getDistance()
                                    if (mode != "pinch") { mode = "pinch"; pinchStart = d; pinchBase = pxPerSec }
                                    else if (pinchStart > 0) pxPerSec = (pinchBase * d / pinchStart).coerceIn(4f, 2400f)
                                    ev.changes.forEach { it.consume() }
                                    continue
                                }
                                val ch = pressed[0]
                                vt.addPosition(ch.uptimeMillis, ch.position)
                                val dx = ch.position.x - start.x
                                val dy = ch.position.y - start.y
                                val dist = (ch.position - start).getDistance()
                                if (mode == "pending") {
                                    val held = System.currentTimeMillis() - downTime
                                    if (dist > slop) mode = when {
                                        held >= longPressMs && clip != null -> "move"
                                        abs(dy) > abs(dx) * 1.3f -> "vertical" // lo maneja el desplazamiento vertical de las pistas
                                        else -> "scroll"
                                    }
                                    else if (held >= longPressMs && clip != null && dist < slop) { mode = "move"; cbs.select(clip.id) }
                                }
                                if (mode == "vertical") break
                                when (mode) {
                                    "scroll" -> {
                                        pos = (startPos - (dx / pxPerSec * 1e6f).toLong()).coerceIn(0, max(0L, p0.durationUs))
                                        cbs.seek(pos, true)
                                        moved = true
                                    }
                                    "trim" -> {
                                        val (_, sc) = selClip!!
                                        var target = usAt(ch.position.x)
                                        target = snap(target, p0, pos, sc.id, snapPx / pxPerSec * 1e6f)
                                        dragPreview = DragPreview(sc.id, if (trimMode < 0) target else sc.startUs, if (trimMode > 0) target else sc.endUs, null)
                                        moved = true
                                    }
                                    "move" -> if (clip != null) {
                                        val newStart = snap(clip.startUs + (dx / pxPerSec * 1e6f).toLong(), p0, pos, clip.id, snapPx / pxPerSec * 1e6f).coerceAtLeast(0)
                                        val r = rowTopsS.indexOfLast { ch.position.y >= it }.coerceIn(0, rowsS.size - 1)
                                        dragPreview = DragPreview(clip.id, newStart, newStart + clip.durationUs, rowsS[r].id)
                                        moved = true
                                    }
                                }
                                lastX = ch.position.x
                                if (mode != "pending") ch.consume()
                            }
                            android.util.Log.i("zaircut-ui", "gesto en la línea de tiempo: $mode, posición ${pos / 1000} ms, movido=$moved")
                            if (mode != "scroll") interacting = false
                            val dp = dragPreview
                            dragPreview = null
                            when {
                                mode == "trim" && dp != null && selClip != null -> {
                                    val (_, sc) = selClip
                                    if (trimMode < 0) cbs.trimStart(sc.id, dp.startUs) else cbs.trimEnd(sc.id, dp.endUs)
                                }
                                mode == "move" && dp != null && clip != null -> cbs.move(clip.id, dp.trackId ?: track!!.id, dp.startUs)
                                mode == "scroll" -> {
                                    // inercia: sigue deslizando y frena; el reproductor se prepara al parar
                                    val v = vt.calculateVelocity().x
                                    val dur = max(0L, p0.durationUs)
                                    if (abs(v) > 400f) {
                                        flingJob = scope.launch {
                                            val anim = AnimationState(initialValue = pos.toFloat(), initialVelocity = -v / pxPerSec * 1e6f)
                                            anim.animateDecay(exponentialDecay(frictionMultiplier = 1.4f)) {
                                                val np = value.toLong().coerceIn(0, dur)
                                                pos = np; cbs.seek(np, true)
                                                if (np == 0L || np == dur) cancelAnimation()
                                            }
                                            interacting = false
                                            cbs.seek(pos, false)
                                        }
                                    } else { interacting = false; cbs.seek(pos, false) }
                                }
                                !moved && mode == "pending" -> {
                                    // toque: transición, selección o mover el cursor
                                    val main = rowsS.firstOrNull { it.type == TrackType.MAIN }
                                    val mainRow = rowsS.indexOf(main)
                                    val onMain = rowIdx == mainRow && main != null
                                    val boundary = if (onMain) main!!.clips.drop(1).firstOrNull { abs(xOf(it.startUs) - start.x) < handleW } else null
                                    val plusX = xOf(p0.durationUs) + 8.dp.toPx()
                                    val onPlus = onMain && start.x >= plusX - 6.dp.toPx() && start.x <= plusX + 50.dp.toPx()
                                    when {
                                        onPlus -> cbs.addMedia()
                                        boundary != null -> cbs.transitionTap(boundary.id)
                                        clip != null -> cbs.select(if (sel == clip.id) null else clip.id)
                                        start.y < rulerH -> { pos = usAt(start.x).coerceIn(0, p0.durationUs); cbs.seek(pos, false) }
                                        else -> cbs.select(null)
                                    }
                                }
                            }
                        }
                    },
            ) {
                widthPx = size.width.roundToInt()
                drawRuler(measurer, project, pxPerSec, rulerH, ::xOf)
                rows.forEachIndexed { i, t ->
                    val top = rowTops[i]
                    val h = rowH(t)
                    drawRect(Color(0xFF15151C), Offset(0f, top), Size(size.width, h))
                    for (c in t.clips) {
                        val dp = dragPreview?.takeIf { it.clipId == c.id }
                        val s = dp?.startUs ?: c.startUs
                        val e = dp?.endUs ?: c.endUs
                        val x0 = xOf(s); val x1 = xOf(e)
                        if (x1 < -50 || x0 > size.width + 50) continue
                        val rowForDrag = dp?.trackId?.let { id -> rows.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
                        val y = if (rowForDrag != null) rowTops[rowForDrag] else top
                        val hh = if (rowForDrag != null) rowH(rows[rowForDrag]) else h
                        drawClip(measurer, project, t, c, x0, x1, y, hh, c.id == selectedId, thumbs, waves, pxPerSec, handleW, dragging = dp != null)
                    }
                    // transiciones entre clips de la pista principal
                    if (t.type == TrackType.MAIN) for (c in t.clips.drop(1)) {
                        val x = xOf(c.startUs)
                        val sz = 18.dp.toPx()
                        drawRoundRect(if (c.transitionIn != null) TimelineColors.beat else Color(0xFFE0E0E0), Offset(x - sz / 2, top + h / 2 - sz / 2), Size(sz, sz), CornerRadius(4.dp.toPx()))
                        drawLine(Color.Black, Offset(x - sz / 4, top + h / 2), Offset(x + sz / 4, top + h / 2), 2.dp.toPx())
                        if (c.transitionIn == null) drawLine(Color.Black, Offset(x, top + h / 2 - sz / 4), Offset(x, top + h / 2 + sz / 4), 2.dp.toPx())
                    }
                }
                // marcadores de ritmo y de usuario
                for (m in project.markers) {
                    val x = xOf(m.timeUs)
                    if (x < 0 || x > size.width) continue
                    drawLine(if (m.kind == MarkerKind.BEAT) TimelineColors.beat else Color(m.color.toInt()), Offset(x, rulerH - 8.dp.toPx()), Offset(x, rulerH), 2.dp.toPx())
                }
                // botón «+» al final de la pista principal
                rows.indexOfFirst { it.type == TrackType.MAIN }.takeIf { it >= 0 }?.let { mi ->
                    val x = xOf(project.durationUs) + 8.dp.toPx()
                    val top = rowTops[mi] + 6.dp.toPx(); val h = rowH(rows[mi]) - 12.dp.toPx()
                    if (x < size.width) {
                        drawRoundRect(Color.White, Offset(x, top), Size(44.dp.toPx(), h), CornerRadius(10.dp.toPx()))
                        val cx0 = x + 22.dp.toPx(); val cy0 = top + h / 2
                        drawLine(Color(0xFF111116), Offset(cx0 - 9.dp.toPx(), cy0), Offset(cx0 + 9.dp.toPx(), cy0), 3.dp.toPx())
                        drawLine(Color(0xFF111116), Offset(cx0, cy0 - 9.dp.toPx()), Offset(cx0, cy0 + 9.dp.toPx()), 3.dp.toPx())
                    }
                }
                // cursor
                val cx = size.width / 2f
                drawLine(TimelineColors.playhead, Offset(cx, 0f), Offset(cx, size.height), 2.dp.toPx())
                drawCircle(TimelineColors.playhead, 5.dp.toPx(), Offset(cx, 6.dp.toPx()))
            }
            // botones de pista (silenciar / ocultar)
            rows.forEachIndexed { i, t ->
                val top = with(density) { rowTops[i].toDp() }
                Box(Modifier.offset(x = 2.dp, y = top + 2.dp).size(26.dp).background(Color(0xAA000000), MaterialTheme.shapes.small)
                    .pointerInput(t.id) { awaitEachGesture { awaitFirstDown(); val up = waitForUpOrCancellationCompat(); if (up) cbs.toggleTrack(t.id, if (t.type == TrackType.TEXT || t.type == TrackType.STICKER || t.type == TrackType.EFFECT) "hide" else "mute") } }) {
                    val icon = when (t.type) {
                        TrackType.TEXT, TrackType.STICKER, TrackType.EFFECT -> if (t.hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility
                        else -> if (t.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp
                    }
                    Icon(icon, null, Modifier.fillMaxSize().offset(1.dp, 1.dp).size(18.dp), tint = Color.White)
                }
            }
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.waitForUpOrCancellationCompat(): Boolean {
    while (true) {
        val ev = awaitPointerEvent()
        if (ev.changes.all { !it.pressed }) return true
        if (ev.changes.any { it.positionChange().getDistance() > 20f }) return false
    }
}

data class DragPreview(val clipId: String, val startUs: Long, val endUs: Long, val trackId: String?)

/** Imán: bordes de otros clips, cursor y pulsos. */
private fun snap(us: Long, p: Project, playhead: Long, ignoreId: String, tolUs: Float): Long {
    val cands = ArrayList<Long>()
    cands += playhead; cands += 0L
    for (t in p.tracks) for (c in t.clips) if (c.id != ignoreId) { cands += c.startUs; cands += c.endUs }
    for (m in p.markers) cands += m.timeUs
    val best = cands.minByOrNull { abs(it - us) } ?: return us
    return if (abs(best - us) <= tolUs) best else us
}

private fun DrawScope.drawRuler(m: TextMeasurer, p: Project, pxPerSec: Float, h: Float, xOf: (Long, Float) -> Float) {
    drawRect(Color(0xFF0B0C10), Offset.Zero, Size(size.width, h))
    // separación mínima entre marcas para que las horas no se monten
    val stepSec = listOf(0.1f, 0.25f, 0.5f, 1f, 2f, 5f, 10f, 15f, 30f, 60f, 120f, 300f).firstOrNull { it * pxPerSec >= 76.dp.toPx() } ?: 600f
    val stepUs = (stepSec * 1e6f).toLong()
    val first = ((xOf(0, size.width / 2) - 0) / pxPerSec)
    val startUs = max(0L, ((-(xOf(0L, size.width / 2)) / pxPerSec * 1e6f).toLong() / stepUs) * stepUs)
    var t = startUs
    var guard = 0
    while (guard++ < 400) {
        val x = xOf(t, size.width / 2)
        if (x > size.width) break
        if (x >= 0) {
            drawLine(Color(0xFF8A8D99), Offset(x, h - 8f), Offset(x, h), 1.5f)
            val layout = m.measure(TimeFormat.short(t).removeSuffix(".0"), TextStyle(fontSize = 10.sp, color = Color(0xFFB9BCC8)))
            drawText(layout, topLeft = Offset(x + 3f, 2f))
        }
        val sub = xOf(t + stepUs / 2, size.width / 2)
        if (sub in 0f..size.width) drawLine(Color(0xFF4A4E5A), Offset(sub, h - 4f), Offset(sub, h), 1f)
        t += stepUs
    }
    if (first.isNaN()) return
    // fin del proyecto
    val xe = xOf(p.durationUs, size.width / 2)
    if (xe in 0f..size.width) drawLine(Color(0xFFFF3D6E), Offset(xe, 0f), Offset(xe, h), 2f)
}

private fun DrawScope.drawClip(m: TextMeasurer, p: Project, t: Track, c: Clip, x0: Float, x1: Float, y: Float, h: Float, selected: Boolean,
                               thumbs: Map<String, ImageBitmap>, waves: Map<String, FloatArray>, pxPerSec: Float, handleW: Float, dragging: Boolean) {
    val asset = p.asset(c.source?.mediaId)
    val base = when (c.kind) {
        ClipKind.VIDEO -> if (t.type == TrackType.OVERLAY) TimelineColors.overlay else TimelineColors.video
        ClipKind.IMAGE -> if (t.type == TrackType.OVERLAY) TimelineColors.overlay else TimelineColors.image
        ClipKind.AUDIO -> if (c.audio.role.name == "VOICE") TimelineColors.voice else TimelineColors.audio
        ClipKind.TEXT -> TimelineColors.text
        ClipKind.STICKER -> TimelineColors.sticker
        ClipKind.EFFECT -> TimelineColors.effect
    }
    val r = CornerRadius(8.dp.toPx())
    val w = max(2f, x1 - x0)
    drawRoundRect(base.copy(alpha = if (dragging) 0.7f else 1f), Offset(x0, y), Size(w, h), r)
    clipRect(x0, y, x0 + w, y + h) {
        // miniaturas
        if ((c.kind == ClipKind.VIDEO || c.kind == ClipKind.IMAGE) && asset != null && asset.kind != MediaKind.AUDIO) {
            val aspect = (if (asset.displayHeight > 0) asset.displayWidth.toFloat() / asset.displayHeight else 1f).coerceIn(0.5f, 2f)
            val tileW = h * aspect
            val tileUs = (tileW / pxPerSec * 1e6f).toLong().coerceAtLeast(100_000)
            var tl = c.startUs
            var x = x0
            while (x < x0 + w) {
                val local = tl - c.startUs
                val src = if (asset.kind == MediaKind.IMAGE) 0L else (c.freezeAtUs ?: ((c.source?.inUs ?: 0) + SpeedMath.outputToSourceUs(local, c.source?.lengthUs ?: 0, c.speed)))
                thumbs[asset.id + "@" + (src / 250_000)]?.let { img ->
                    drawImage(img, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(tileW.toInt() + 1, h.toInt()))
                }
                x += tileW; tl += tileUs
            }
            drawRect(Color(0x33000000), Offset(x0, y), Size(w, h))
        }
        // forma de onda
        val wf = c.source?.mediaId?.let { waves[it] }
        if (wf != null && c.hasMediaAudio && (c.kind == ClipKind.AUDIO || t.type == TrackType.MAIN)) {
            val mid = if (c.kind == ClipKind.AUDIO) y + h / 2 else y + h * 0.82f
            val amp = if (c.kind == ClipKind.AUDIO) h * 0.42f else h * 0.15f
            val step = 2f
            var x = max(x0, 0f)
            val end = min(x0 + w, size.width)
            val muted = c.audio.muted || t.muted
            while (x < end) {
                val local = ((x - x0) / pxPerSec * 1e6f).toLong()
                val src = (c.source!!.inUs + SpeedMath.outputToSourceUs(local, c.source!!.lengthUs, c.speed))
                val v = wf.getOrElse((src / 20_000).toInt()) { 0f } * c.audio.volume.coerceAtMost(2f)
                drawLine(if (muted) Color(0x55FFFFFF) else Color(0xCCFFFFFF), Offset(x, mid - v * amp), Offset(x, mid + v * amp), 1.5f)
                x += step
            }
        }
        // etiqueta
        val label = when (c.kind) {
            ClipKind.TEXT -> c.text?.text ?: ""
            ClipKind.STICKER -> c.sticker?.assetId?.substringAfter(':') ?: ""
            ClipKind.EFFECT -> c.effect?.effectId ?: ""
            else -> c.label.ifEmpty { asset?.displayName ?: "" }
        }
        val extra = buildString {
            if (!c.speed.isIdentity) append(if (c.speed.mode.name == "CURVE") " ⤳" else " ${c.speed.rate}x")
            if (c.reversed) append(" ⇆")
            if (c.audio.muted) append(" 🔇")
        }
        if (w > 30f) {
            val tl = m.measure((label + extra).take(40), TextStyle(fontSize = 11.sp, color = Color.White))
            drawRect(Color(0x66000000), Offset(x0 + 4f, y + 3f), Size(min(tl.size.width.toFloat() + 6f, w - 8f), tl.size.height.toFloat()))
            drawText(tl, topLeft = Offset(x0 + 7f, y + 3f))
        }
        // keyframes del clip
        if (selected) {
            val k = c.visual.keyframes
            val times = (k.allTimes() + c.audio.volumeKeyframes.map { it.timeUs }).distinct()
            for (kt in times) {
                val kx = x0 + kt / 1e6f * pxPerSec
                val s = 5.dp.toPx()
                val path = Path().apply { moveTo(kx, y + h - 2 * s); lineTo(kx + s, y + h - s); lineTo(kx, y + h); lineTo(kx - s, y + h - s); close() }
                drawPath(path, TimelineColors.keyframe)
            }
        }
        // fundidos de audio
        if (c.audio.fadeInUs > 0) drawLine(Color.White, Offset(x0, y + h), Offset(x0 + c.audio.fadeInUs / 1e6f * pxPerSec, y), 1.5f)
        if (c.audio.fadeOutUs > 0) drawLine(Color.White, Offset(x0 + w - c.audio.fadeOutUs / 1e6f * pxPerSec, y), Offset(x0 + w, y + h), 1.5f)
    }
    if (selected) {
        drawRoundRect(TimelineColors.selected, Offset(x0, y), Size(w, h), r, style = Stroke(2.5.dp.toPx()))
        drawRoundRect(TimelineColors.selected, Offset(x0 - handleW * 0.2f, y), Size(handleW * 0.6f, h), CornerRadius(4.dp.toPx()))
        drawRoundRect(TimelineColors.selected, Offset(x0 + w - handleW * 0.4f, y), Size(handleW * 0.6f, h), CornerRadius(4.dp.toPx()))
        drawLine(Color.Black, Offset(x0 + handleW * 0.1f, y + h * 0.35f), Offset(x0 + handleW * 0.1f, y + h * 0.65f), 2f)
        drawLine(Color.Black, Offset(x0 + w - handleW * 0.1f, y + h * 0.35f), Offset(x0 + w - handleW * 0.1f, y + h * 0.65f), 2f)
    }
}

