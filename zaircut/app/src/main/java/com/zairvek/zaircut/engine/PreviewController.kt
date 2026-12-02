package com.zairvek.zaircut.engine

import android.content.Context
import android.view.SurfaceView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import com.zairvek.zaircut.core.model.Project
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Vista previa con CompositionPlayer: reproduce la misma composición (efectos, capas, audio)
 * que se exporta, a una resolución reducida configurable.
 */
@UnstableApi
class PreviewController(private val context: Context, private val scope: CoroutineScope) {
    private var player: CompositionPlayer? = null
    private var surface: SurfaceView? = null
    private val _position = MutableStateFlow(0L)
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

    private fun ensurePlayer(): CompositionPlayer {
        player?.let { return it }
        // Por defecto CompositionPlayer usa un grafo de una sola entrada y falla con varias capas de video.
        val p = CompositionPlayer.Builder(context).setVideoGraphFactory(androidx.media3.effect.MultipleInputVideoGraph.Factory()).build()
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { _playing.value = isPlaying; if (isPlaying) startTicker() }
            override fun onPlayerError(error: PlaybackException) {
                _error.value = "Error de vista previa: ${error.errorCodeName} ${error.message ?: ""}"
                com.zairvek.zaircut.data.DiagLog.error("VISTA_PREVIA", "Error del reproductor: ${error.errorCodeName}", error)
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    if (loop) { restartAt(0, play = true) } else _playing.value = false
                }
            }
        })
        surface?.let { p.setVideoSurfaceView(it) }
        player = p
        return p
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
                val factory = CompositionFactory(context, resolver)
                val out = withContext(Dispatchers.IO) {
                    val prep = factory.prepare(project, CompositionFactory.Purpose.PREVIEW, w, h, vad)
                    factory.build(project, CompositionFactory.Purpose.PREVIEW, prep, w, h, project.canvas.fps.coerceAtMost(30))
                }
                if (gen != generation || !isActive) return@launch
                val p = ensurePlayer()
                val wasPlaying = p.isPlaying
                val pos = (_position.value / 1000).coerceAtMost(out.durationUs / 1000)
                durationUs = out.durationUs
                composition = out.composition
                p.setComposition(out.composition, pos)
                p.prepare()
                if (wasPlaying) p.play()
                _error.value = null
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _error.value = "No se pudo preparar la vista previa: ${e.message}"
                com.zairvek.zaircut.data.DiagLog.error("VISTA_PREVIA", "No se pudo preparar la composición", e)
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

    fun play() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED) restartAt(0, play = true) else p.play()
    }

    /**
     * Vuelve a preparar la composición en una posición. Tras seekTo, CompositionPlayer (Media3 1.11) no
     * dibuja fotogramas y la reproducción queda detenida (comprobado en emulador también con Media3 sin el
     * motor de ZairCut, con imágenes y con video). Preparar en la posición sí muestra el fotograma y reproduce.
     */
    private fun restartAt(us: Long, play: Boolean) {
        val p = player ?: return
        val comp = composition ?: return
        p.setComposition(comp, us / 1000)
        p.prepare()
        if (play) p.play()
    }
    fun pause() { player?.pause() }
    fun toggle() { if (_playing.value) pause() else play() }

    /** Mueve el indicador de posición sin tocar el reproductor (mientras se arrastra la línea de tiempo). */
    fun showPosition(us: Long) { _position.value = us.coerceIn(0, maxOf(0, durationUs)) }

    fun seekTo(us: Long, scrubbing: Boolean = false) {
        val t = us.coerceIn(0, maxOf(0, durationUs))
        _position.value = t
        val p = player ?: return
        // seekTo de CompositionPlayer 1.11 no dibuja fotogramas ni en pausa ni reproduciendo (comprobado en
        // emulador con Media3 sola): se prepara la composición en la nueva posición y se reanuda si sonaba.
        // Al arrastrar se agrupan los movimientos.
        val resume = p.isPlaying || p.playWhenReady
        seekJob?.cancel()
        seekJob = scope.launch {
            if (scrubbing) delay(120)
            restartAt(t, play = resume && !scrubbing)
        }
    }

    fun release() {
        ticker?.cancel(); buildJob?.cancel(); seekJob?.cancel()
        player?.release(); player = null
    }
}
