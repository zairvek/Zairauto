package com.zairvek.zaircut.core

import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.Project

object T {
    fun video(id: String, durS: Double, w: Int = 1920, h: Int = 1080) = MediaAsset(id, "file:///$id.mp4", MediaKind.VIDEO, "$id.mp4", (durS * 1e6).toLong(), w, h, hasAudio = true, hasVideo = true)
    fun image(id: String) = MediaAsset(id, "file:///$id.jpg", MediaKind.IMAGE, "$id.jpg", 0, 1000, 1000)
    fun audio(id: String, durS: Double) = MediaAsset(id, "file:///$id.m4a", MediaKind.AUDIO, "$id.m4a", (durS * 1e6).toLong(), hasAudio = true)
    fun project() = Project(id = "p1", name = "Prueba", createdAtMs = 0, modifiedAtMs = 0)

    /** Comprueba invariantes: pista principal contigua y sin solapes en pistas libres. */
    fun checkInvariants(p: Project) {
        var t = 0L
        for (c in p.mainTrack.clips) {
            check(c.startUs == t) { "Pista principal no contigua en ${c.id}: ${c.startUs} != $t" }
            check(c.durationUs > 0) { "Duración no positiva" }
            t += c.durationUs
        }
        for (tr in p.tracks) {
            val s = tr.clips.sortedBy { it.startUs }
            for (i in 1 until s.size) check(s[i].startUs >= s[i - 1].endUs) { "Solape en pista ${tr.name}: ${s[i - 1].id} y ${s[i].id}" }
            for (c in s) check(c.startUs >= 0) { "Inicio negativo" }
        }
    }
}
