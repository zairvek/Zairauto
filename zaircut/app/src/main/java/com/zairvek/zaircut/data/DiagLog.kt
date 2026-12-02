package com.zairvek.zaircut.data

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro de diagnóstico local: errores de importación, vista previa, exportación y cierres
 * inesperados. Se guarda solo en el teléfono (máx. ~400 KB) y el usuario decide si lo comparte.
 * No incluye claves ni el contenido de los proyectos.
 */
object DiagLog {
    private const val MAX_BYTES = 400_000L
    @Volatile private var file: File? = null
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)

    fun init(context: Context) {
        file = File(context.filesDir, "diagnostico.log")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { error("CIERRE", "Excepción no controlada en ${t.name}", e) }
            previous?.uncaughtException(t, e)
        }
        info("APP", "Inicio: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.SUPPORTED_ABIS.firstOrNull()}")
    }

    fun info(area: String, msg: String) = write("I", area, msg, null)
    fun error(area: String, msg: String, t: Throwable? = null) = write("E", area, msg, t)

    @Synchronized
    private fun write(level: String, area: String, msg: String, t: Throwable?) {
        android.util.Log.println(if (level == "E") android.util.Log.ERROR else android.util.Log.INFO, "ZairCut-$area", msg + (t?.let { "\n" + android.util.Log.getStackTraceString(it) } ?: ""))
        val f = file ?: return
        runCatching {
            if (f.length() > MAX_BYTES) {
                val keep = f.readText().takeLast((MAX_BYTES / 2).toInt())
                f.writeText("…\n$keep")
            }
            // primero la cadena de causas completa (el motivo real suele estar en la última), después la pila
            val causes = t?.let { generateSequence(it) { c -> c.cause?.takeIf { it !== c } }.take(10).joinToString("") { c -> "\n  causa: ${c.javaClass.name}: ${c.message}" } } ?: ""
            val stack = t?.let { val sw = StringWriter(); it.printStackTrace(PrintWriter(sw)); "\n" + sw.toString().lines().take(40).joinToString("\n") } ?: ""
            f.appendText("${fmt.format(Date())} $level [$area] $msg$causes$stack\n")
        }
    }

    fun read(): String = file?.takeIf { it.exists() }?.readText() ?: ""
    fun clear() { file?.delete() }
}
