package com.zairvek.zaircut.engine

/**
 * Decisiones del motor que dependen del comportamiento interno de Media3. Están
 * centralizadas para poder comprobarlas con pruebas instrumentadas (ver CompositionTest).
 */
object EngineConfig {
    /** DefaultVideoCompositor dibuja la entrada 0 encima de las demás. */
    @Volatile var compositorTopFirst = true

    /** Los efectos de cada elemento reciben marcas de tiempo de la secuencia (no del clip). */
    @Volatile var sequenceTimestamps = true

    /** Lado corto de la vista previa (más bajo = más fluido en proyectos pesados). */
    @Volatile var previewShortSide = 720

    /** Tamaño de LUT en vista previa y en exportación. */
    const val PREVIEW_LUT = 17
    const val EXPORT_LUT = 33
}
