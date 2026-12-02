package com.zairvek.zaircut.core.edit

import com.zairvek.zaircut.core.model.Project

/**
 * Deshacer/rehacer por instantáneas inmutables. Cada entrada guarda el proyecto completo
 * anterior; como el modelo es inmutable y comparte estructura, el costo en memoria es bajo.
 */
class History(private val limit: Int = 200) {
    data class Entry(val label: String, val project: Project)

    private val undo = ArrayDeque<Entry>()
    private val redo = ArrayDeque<Entry>()

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()
    val undoLabel: String? get() = undo.lastOrNull()?.label
    val redoLabel: String? get() = redo.lastOrNull()?.label

    /** Registra [before] como estado anterior a una edición llamada [label]. */
    fun push(label: String, before: Project) {
        undo.addLast(Entry(label, before))
        while (undo.size > limit) undo.removeFirst()
        redo.clear()
    }

    fun undo(current: Project): Project? {
        val e = undo.removeLastOrNull() ?: return null
        redo.addLast(Entry(e.label, current))
        return e.project
    }

    fun redo(current: Project): Project? {
        val e = redo.removeLastOrNull() ?: return null
        undo.addLast(Entry(e.label, current))
        return e.project
    }

    fun clear() { undo.clear(); redo.clear() }
}
