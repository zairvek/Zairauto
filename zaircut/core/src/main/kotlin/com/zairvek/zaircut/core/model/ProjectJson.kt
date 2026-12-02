package com.zairvek.zaircut.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object ProjectSchema {
    /** Historial: 1 = formato inicial de ZairCut. */
    const val CURRENT = 1
    const val FORMAT_ID = "zaircut.project"
}

class UnsupportedProjectVersionException(val version: Int) :
    IllegalStateException("El proyecto usa el formato $version, más nuevo que el admitido (${ProjectSchema.CURRENT}). Actualiza ZairCut.")

/**
 * Serialización del proyecto. Los campos desconocidos se ignoran (compatibilidad hacia
 * adelante dentro de la misma versión) y las versiones antiguas pasan por [migrate].
 */
object ProjectJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
        prettyPrint = false
        coerceInputValues = true
    }

    private val pretty: Json = Json(json) { prettyPrint = true }

    fun encode(project: Project, prettyPrint: Boolean = false): String {
        val p = project.copy(schemaVersion = ProjectSchema.CURRENT)
        return (if (prettyPrint) pretty else json).encodeToString(Project.serializer(), p)
    }

    fun decode(text: String): Project {
        val element = json.parseToJsonElement(text)
        val version = element.jsonObject["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
        if (version > ProjectSchema.CURRENT) throw UnsupportedProjectVersionException(version)
        val migrated = migrate(element, version)
        return json.decodeFromJsonElement(Project.serializer(), migrated)
    }

    /** Lleva un JSON de una versión antigua a la actual, paso a paso. */
    internal fun migrate(element: JsonElement, from: Int): JsonElement {
        var current = element.jsonObject
        var v = from
        while (v < ProjectSchema.CURRENT) {
            current = when (v) {
                // Ejemplo para futuras versiones: 1 -> 2 renombraría campos aquí.
                else -> current
            }
            v++
        }
        return JsonObject(current + ("schemaVersion" to JsonPrimitive(ProjectSchema.CURRENT)))
    }

    fun versionOf(text: String): Int =
        json.parseToJsonElement(text).jsonObject["schemaVersion"]?.jsonPrimitive?.int ?: 1
}
