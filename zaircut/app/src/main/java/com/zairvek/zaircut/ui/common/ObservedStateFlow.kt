package com.zairvek.zaircut.ui.common

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * MutableStateFlow cuyo `value` también es estado de Compose: un composable que lea `value` se vuelve a dibujar
 * cuando cambia, igual que con `collectAsState()`.
 *
 * Motivo: los paneles del editor leen `vm.project.value` directamente. Con el omitido fuerte de Compose
 * (activado por defecto en Kotlin 2), un panel llamado con los mismos argumentos no se volvía a dibujar tras
 * una edición: interruptores que no cambiaban, controles dependientes que no aparecían y lambdas con valores
 * viejos que deshacían cambios anteriores.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
class ObservedStateFlow<T>(initial: T) : MutableStateFlow<T> {
    private val flow = MutableStateFlow(initial)
    // igualdad por referencia: comparar proyectos enteros en cada cambio sería caro e innecesario
    private val snapshot = mutableStateOf(initial, referentialEqualityPolicy())

    override var value: T
        get() { snapshot.value; return flow.value }
        set(v) { flow.value = v; snapshot.value = v }

    override fun compareAndSet(expect: T, update: T): Boolean =
        flow.compareAndSet(expect, update).also { if (it) snapshot.value = update }

    override val replayCache: List<T> get() = flow.replayCache
    override val subscriptionCount: StateFlow<Int> get() = flow.subscriptionCount
    override suspend fun collect(collector: FlowCollector<T>): Nothing = flow.collect(collector)
    override suspend fun emit(value: T) { this.value = value }
    override fun tryEmit(value: T): Boolean { this.value = value; return true }

    @ExperimentalCoroutinesApi
    override fun resetReplayCache() = flow.resetReplayCache()
}
