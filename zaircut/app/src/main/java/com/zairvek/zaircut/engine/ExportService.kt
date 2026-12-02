package com.zairvek.zaircut.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.R
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Coordina exportaciones. La exportación corre dentro de un servicio en primer plano para
 * que continúe si el usuario cambia de aplicación o apaga la pantalla.
 */
@UnstableApi
object ExportManager {
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state
    @Volatile internal var pending: Pair<Project, ExportRequest>? = null
    @Volatile internal var exporter: Exporter? = null

    fun start(context: Context, project: Project, req: ExportRequest) {
        if (_state.value is ExportState.Running || _state.value is ExportState.Preparing) return
        pending = project to req
        _state.value = ExportState.Preparing("Iniciando…")
        val i = Intent(context, ExportService::class.java)
        context.startForegroundService(i)
    }

    fun cancel() { exporter?.cancel() }
    fun reset() { if (_state.value !is ExportState.Running && _state.value !is ExportState.Preparing) _state.value = ExportState.Idle }
    internal fun set(s: ExportState) { _state.value = s }
}

@UnstableApi
class ExportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val n = notification("Preparando exportación…", -1)
        // mediaProcessing existe desde Android 15; antes se usa dataSync
        val type = if (android.os.Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        ServiceCompat.startForeground(this, NOTIF_ID, n, type)
        val work = ExportManager.pending
        if (work == null || job?.isActive == true) { if (work == null) stopSelf(); return START_NOT_STICKY }
        ExportManager.pending = null
        wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZairCut:export").apply { acquire(3 * 60 * 60 * 1000L) }
        val exporter = Exporter(applicationContext)
        ExportManager.exporter = exporter
        job = scope.launch {
            var last = 0L
            val final = try {
                exporter.export(work.first, work.second) { s ->
                    ExportManager.set(s)
                    val now = System.currentTimeMillis()
                    if (s is ExportState.Running && now - last > 700) {
                        last = now
                        val eta = s.etaMs?.let { " · quedan ${it / 1000} s" } ?: ""
                        notify(notification("Exportando ${(s.progress * 100).toInt()} %$eta", (s.progress * 100).toInt()))
                    }
                }
            } catch (e: Throwable) {
                com.zairvek.zaircut.data.DiagLog.error("EXPORTAR", "Error inesperado en el servicio de exportación", e)
                ExportState.Failed("Error inesperado en la exportación. El proyecto no se ha modificado.", e.toString())
            }
            ExportManager.set(final)
            val msg = when (final) {
                is ExportState.Done -> "Exportación completada: ${final.displayPath}"
                is ExportState.Failed -> final.message
                is ExportState.Cancelled -> "Exportación cancelada"
                else -> "Exportación terminada"
            }
            ServiceCompat.stopForeground(this@ExportService, ServiceCompat.STOP_FOREGROUND_DETACH)
            notify(notification(msg, null, done = true))
            wake?.let { if (it.isHeld) it.release() }
            ExportManager.exporter = null
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        wake?.let { if (it.isHeld) it.release() }
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Exportación", NotificationManager.IMPORTANCE_LOW))
    }

    private fun notify(n: Notification) = runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n) }

    private fun notification(text: String, progress: Int?, done: Boolean = false): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("ZairCut")
            .setContentText(text)
            .setContentIntent(pi)
            .setOnlyAlertOnce(true)
            .setOngoing(!done)
            .apply { if (progress != null) setProgress(100, progress.coerceAtLeast(0), progress < 0) }
            .build()
    }

    companion object {
        const val CHANNEL = "export"
        const val NOTIF_ID = 42
    }
}
