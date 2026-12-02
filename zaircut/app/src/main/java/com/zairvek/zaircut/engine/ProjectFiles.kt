package com.zairvek.zaircut.engine

import android.content.Context
import java.io.File

/** Rutas de archivos de un proyecto. Los originales del usuario nunca se tocan. */
class ProjectFiles(context: Context, val projectId: String) {
    val dir: File = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
    val json: File get() = File(dir, "project.json")
    val backup: File get() = File(dir, "project.json.bak")
    val autosave: File get() = File(dir, "autosave.json")
    val lock: File get() = File(dir, ".open")
    val thumb: File get() = File(dir, "thumb.jpg")
    val derived: File get() = File(dir, "derived").apply { mkdirs() }

    /** Resuelve una ruta relativa al proyecto ("derived/x.json"). */
    fun resolve(rel: String): File = File(dir, rel)
    fun rel(f: File): String = f.relativeTo(dir).path

    companion object {
        fun root(context: Context) = File(context.filesDir, "projects").apply { mkdirs() }
    }
}
