package com.zairvek.zaircut.engine

import android.content.Context
import android.view.SurfaceView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.data.DiagLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Vista previa con CompositionPlayer: reproduce la misma composición (efectos, capas, audio)
 * que se exporta, a una resolución reducida configurable.
 *
 * Búsquedas: en el emulador de CI, `seekTo` de CompositionPlayer no dibuja ningún fotograma (ni con Media3 sola),
 * así que allí se vuelve a preparar la composición en la posición. En cada dispositivo se comprueba la primera
 * vez: si `seekTo` dibuja un fotograma, se usa siempre (rápido y exacto, también mientras se arrastra).
 *
 * Errores: si el reproductor falla (por ejemplo, ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED), el error completo va
 * al informe de diagnóstico y la vista previa se vuelve a preparar sola; reproducir o mover el cursor también la
 * recupera.
 */
@UnstableApi
class PreviewController(private val context: Context, private val scope: CoroutineScope) {
    private var player: CompositionPlayer? = null
    private var surface: SurfaceView? = null
    // observable desde Compose al leer .value (panel de keyframes, botón de keyframe)
    private val _position = com.zairvek.zaircut.ui.common.ObservedStateFlow(0L)
    val positionUs: StateFlow<Long> = _position
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private var ticker: Job? = null
    private var buildJob: Job? = null
    private var seekJob: Job? = null
    private var composition: androidx.media3.transformer.Composition? = null
    private var generation = 0
    var durationUs: Long = 0; private set
    var loop = false
    private var fps = 30

    /** Fotogramas dibujados (se cuentan en el hilo de reproducción). */
    private val framesRendered = AtomicLong()
    /** ¿Dibuja este dispositivo un fotograma al llamar a seekTo en pausa? null = aún sin comprobar. */
    @Volatile var seekRenders: Boolean? = null; private set
    private var recoveries = 0

    private fun ensurePlayer(): CompositionPlayer {
        player?.let { return it }
        // Por defecto CompositionPlayer usa un grafo de una sola entrada y falla con varias capas de video.
        val p = CompositionPlayer.Builder(context).setVideoGraphFactory(androidx.media3.effect.MultipleInputVideoGraph.Factory()).build()
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { _playing.value = isPlaying; if (isPlaying) startTicker() }
            override fun onPlayerError(error: PlaybackException) = onError(error)
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    if (loop) restartAt(0, play = true) else { _playing.value = false; _position.value = durationUs }
                }
                if (state == Player.STATE_READY) _error.value = null
            }
        })
        p.setVideoFrameMetadataListener { _, _, _, _ -> framesRendered.incrementAndGet() }
        surface?.let { p.setVideoSurfaceView(it) }
        player = p
        return p
    }

    private fun onError(error: PlaybackException) {
        val at = _position.value
        DiagLog.error("VISTA_PREVIA", "Error del reproductor en ${at / 1000} ms: ${error.errorCodeName}", error)
        _playing.value = false
        // Se intenta recuperar dos veces seguidas; si vuelve a fallar en el mismo sitio se muestra el aviso.
        if (recoveries < 2) {
            recoveries++
            seekJob?.cancel()
            seekJob = scope.launch { delay(250); restartAt(at, play = false) }
        } else {
            _error.value = "La vista previa falló en ${TimeText.of(at)} (${error.errorCodeName}). " +
                "La exportación usa otro camino y puede funcionar. Envía el informe desde Ajustes → Informe de errores."
        }
    }

    /** Tamaño fijo del búfer de la vista previa (el del video que se dibuja). */
    private var fixedSize: Pair<Int, Int>? = null

    fun attach(view: SurfaceView) {
        surface = view
        fixedSize?.let { (w, h) -> view.holder.setFixedSize(w, h) }
        player?.setVideoSurfaceView(view)
    }

    /**
     * El búfer de la superficie tiene siempre el tamaño del video y Android lo escala a la vista. Sin esto,
     * al abrir o cerrar un panel la vista cambia de tamaño, el reproductor en pausa no dibuja otro fotograma
     * y Android muestra el anterior, con el tamaño viejo, en una esquina (visto en el emulador: búfer
     * 511×909 en una superficie de 739×1313).
     */
    private fun applyFixedSize(w: Int, h: Int) {
        if (fixedSize == w to h) return
        fixedSize = w to h
        surface?.holder?.setFixedSize(w, h)
    }

    fun detach(view: SurfaceView) { if (surface == view) { player?.clearVideoSurfaceView(view); surface = null } }

    /** Reconstruye la composición del proyecto conservando la posición. */
    fun update(project: Project, resolver: MediaResolver, vad: VoiceActivity?, debounceMs: Long = 120) {
        val gen = ++generation
        buildJob?.cancel()
        buildJob = scope.launch {
            delay(debounceMs)
            if (project.tracks.all { it.clips.isEmpty() }) { durationUs = 0; return@launch }
            _busy.value = true
            try {
                val short = EngineConfig.previewShortSide
                val (w, h) = project.canvas.sizeFor(short)
                applyFixedSize(w, h)
                fps = project.canvas.fps.coerceIn(1, 30)
                val factory = CompositionFactory(context, resolver)
                val out = withContext(Dispatchers.IO) {
                    val prep = factory.prepare(project, CompositionFactory.Purpose.PREVIEW, w, h, vad)
                    factory.build(project, CompositionFactory.Purpose.PREVIEW, prep, w, h, fps)
                }
                if (gen != generation || !isActive) return@launch
                val p = ensurePlayer()
                val wasPlaying = p.isPlaying
                val pos = (_position.value / 1000).coerceAtMost(out.durationUs / 1000)
                durationUs = out.durationUs
                composition = out.composition
                recoveries = 0
                p.setComposition(out.composition, pos)
                p.prepare()
                if (wasPlaying) p.play()
                _error.value = null
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _error.value = "No se pudo preparar la vista previa: ${e.message}"
                DiagLog.error("VISTA_PREVIA", "No se pudo preparar la composición", e)
            } finally {
                if (gen == generation) _busy.value = false
            }
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                val p = player ?: break
                _position.value = p.currentPosition * 1000
                if (!p.isPlaying) break
                delay(33)
            }
        }
    }

    /** El reproductor no puede seguir sin volver a prepararse (falló o se quedó sin preparar). */
    private fun broken(p: Player) = p.playerError != null || p.playbackState == Player.STATE_IDLE

    fun play() {
        val p = player ?: return
        recoveries = 0
        when {
            broken(p) -> restartAt(_position.value, play = true)
            p.playbackState == Player.STATE_ENDED || _position.value >= durationUs - 40_000 -> restartAt(0, play = true)
            else -> p.play()
        }
    }

    /**
     * Vuelve a preparar la composición en una posición: muestra el fotograma también donde seekTo no dibuja
     * (emulador) y saca al reproductor de un error.
     */
    private fun restartAt(us: Long, play: Boolean) {
        val p = player ?: return
        val comp = composition ?: return
        _position.value = us
        p.setComposition(comp, us / 1000)
        p.prepare()
        if (play) p.play()
    }
    fun pause() { player?.pause() }
    fun toggle() { if (_playing.value) pause() else play() }

    /** Mueve el indicador de posición sin tocar el reproductor (mientras se arrastra la línea de tiempo). */
    fun showPosition(us: Long) { _position.value = us.coerceIn(0, maxOf(0, durationUs)) }

    /** ¿Se pueden mostrar fotogramas reales mientras se arrastra? Solo si seekTo dibuja en este dispositivo. */
    val canScrubLive: Boolean get() = seekRenders == true && player?.let { !broken(it) } == true

    /** Mientras se arrastra: búsquedas reales agrupadas (como mucho una cada 50 ms, a la última posición). */
    fun scrubTo(us: Long) {
        _position.value = us.coerceIn(0, maxOf(0, durationUs))
        val p = player ?: return
        if (seekJob?.isActive == true) return
        seekJob = scope.launch {
            delay(50)
            p.seekTo(_position.value / 1000)
        }
    }

    /** Avanza o retrocede un fotograma (dir = 1 o -1). */
    fun stepFrame(dir: Int) {
        pause()
        val frameUs = 1_000_000L / fps
        // se ajusta a la rejilla de fotogramas para que pasos repetidos no acumulen error
        val cur = (_position.value + frameUs / 2) / frameUs * frameUs
        seekTo(cur + dir * frameUs)
    }

    fun seekTo(us: Long, scrubbing: Boolean = false) {
        val t = us.coerceIn(0, maxOf(0, durationUs))
        _position.value = t
        val p = player ?: return
        recoveries = 0
        val resume = !scrubbing && (p.isPlaying || p.playWhenReady) && !broken(p)
        seekJob?.cancel()
        if (broken(p)) { seekJob = scope.launch { restartAt(t, play = false) }; return }
        when (seekRenders) {
            true -> p.seekTo(t / 1000)
            false -> seekJob = scope.launch {
                if (scrubbing) delay(120)
                restartAt(t, play = resume)
            }
            null -> seekJob = scope.launch {
                // primera búsqueda: ¿dibuja seekTo un fotograma en este dispositivo?
                if (p.isPlaying || p.playbackState != Player.STATE_READY) { restartAt(t, play = resume); return@launch }
                val before = framesRendered.get()
                p.seekTo(t / 1000)
                var waited = 0
                while (waited < 900 && framesRendered.get() == before) { delay(50); waited += 50 }
                val renders = framesRendered.get() > before
                seekRenders = renders
                DiagLog.info("VISTA_PREVIA", "seekTo dibuja fotogramas en este dispositivo: $renders ($waited ms)")
                if (!renders) restartAt(t, play = resume)
            }
        }
    }

    fun release() {
        ticker?.cancel(); buildJob?.cancel(); seekJob?.cancel()
        player?.release(); player = null
    }
}

/** Tiempo legible para mensajes (m:ss.d). */
internal object TimeText {
    fun of(us: Long): String { val ds = us / 100_000; return "%d:%02d.%d".format(ds / 600, (ds / 10) % 60, ds % 10) }
}
