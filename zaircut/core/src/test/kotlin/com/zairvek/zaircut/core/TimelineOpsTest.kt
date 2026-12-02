package com.zairvek.zaircut.core

import com.zairvek.zaircut.core.edit.History
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.CurvePoint
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.KeyframeSet
import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.core.model.SpeedMode
import com.zairvek.zaircut.core.model.SpeedSettings
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.model.UnsupportedProjectVersionException
import com.zairvek.zaircut.core.speed.SpeedMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TimelineOpsTest {
    private fun base(): Pair<com.zairvek.zaircut.core.model.Project, List<String>> {
        val (p, ids) = TimelineOps.insertIntoMain(T.project(), listOf(T.video("a", 10.0), T.image("b"), T.video("c", 6.0)))
        return p to ids
    }

    @Test fun insertBuildsContiguousMainTrack() {
        val (p, ids) = base()
        assertEquals(3, ids.size)
        assertEquals(10_000_000 + 3_000_000 + 6_000_000L, p.durationUs)
        T.checkInvariants(p)
    }

    @Test fun splitKeepsTotalDurationAndSourceRanges() {
        val (p, ids) = base()
        val (p2, l, r) = TimelineOps.split(p, ids[0], 4_000_000)
        T.checkInvariants(p2)
        assertEquals(p.durationUs, p2.durationUs)
        val left = p2.findClip(l)!!.second; val right = p2.findClip(r)!!.second
        assertEquals(4_000_000L, left.source!!.outUs)
        assertEquals(4_000_000L, right.source!!.inUs)
        assertEquals(10_000_000L, right.source!!.outUs)
    }

    @Test fun splitWithSpeedMapsSourceCorrectly() {
        var (p, ids) = base()
        p = TimelineOps.setSpeed(p, ids[0], SpeedSettings(rate = 2f))
        assertEquals(5_000_000L, p.findClip(ids[0])!!.second.durationUs)
        val (p2, l, r) = TimelineOps.split(p, ids[0], 2_500_000)
        assertEquals(5_000_000L, p2.findClip(l)!!.second.source!!.outUs)
        assertEquals(2_500_000L, p2.findClip(r)!!.second.durationUs)
        T.checkInvariants(p2)
    }

    @Test fun keyframesAreSplitAndRebased() {
        var (p, ids) = base()
        p = TimelineOps.updateClip(p, ids[0]) { it.copy(visual = it.visual.copy(keyframes = KeyframeSet(x = listOf(Keyframe(0, 0f), Keyframe(10_000_000, 1f))))) }
        val (p2, l, r) = TimelineOps.split(p, ids[0], 5_000_000)
        val rk = p2.findClip(r)!!.second.visual.keyframes.x
        assertEquals(0L, rk.first().timeUs)
        assertTrue(abs(rk.first().value - 0.5f) < 0.06f)
        assertEquals(5_000_000L, rk.last().timeUs)
        val lk = p2.findClip(l)!!.second.visual.keyframes.x
        assertEquals(5_000_000L, lk.last().timeUs)
    }

    @Test fun trimMainRipplesOtherTracks() {
        var (p, ids) = base()
        val (p1, txt) = TimelineOps.addText(p, "Hola", 12_000_000)
        p = p1
        p = TimelineOps.trimEnd(p, ids[0], 8_000_000)
        T.checkInvariants(p)
        assertEquals(8_000_000L, p.findClip(ids[0])!!.second.durationUs)
        assertEquals(10_000_000L, p.findClip(txt)!!.second.startUs)
        p = TimelineOps.trimStart(p, ids[0], 1_000_000)
        assertEquals(1_000_000L, p.findClip(ids[0])!!.second.source!!.inUs)
        assertEquals(7_000_000L, p.findClip(ids[0])!!.second.durationUs)
        assertEquals(9_000_000L, p.findClip(txt)!!.second.startUs)
        T.checkInvariants(p)
    }

    @Test fun trimCannotExceedSourceLength() {
        val (p, ids) = base()
        val p2 = TimelineOps.trimEnd(p, ids[2], p.findClip(ids[2])!!.second.startUs + 60_000_000)
        assertEquals(6_000_000L, p2.findClip(ids[2])!!.second.durationUs)
    }

    @Test fun deleteRangeRemovesMiddle() {
        val (p, ids) = base()
        val p2 = TimelineOps.deleteRange(p, ids[0], 3_000_000, 5_000_000)
        T.checkInvariants(p2)
        assertEquals(p.durationUs - 2_000_000, p2.durationUs)
        assertEquals(4, p2.mainTrack.clips.size)
    }

    @Test fun duplicateRepeatReorder() {
        var (p, ids) = base()
        p = TimelineOps.repeat(p, ids[1], 2)
        assertEquals(5, p.mainTrack.clips.size)
        p = TimelineOps.reorderMain(p, 1, 0)
        T.checkInvariants(p)
        assertEquals(ClipKind.IMAGE, p.mainTrack.clips[0].kind)
    }

    @Test fun moveBetweenMainAndOverlay() {
        var (p, ids) = base()
        val (p1, ov) = TimelineOps.addOverlay(p, T.image("o"), 1_000_000)
        p = p1
        val overlayTrack = p.findClip(ov)!!.first
        assertEquals(TrackType.OVERLAY, overlayTrack.type)
        p = TimelineOps.move(p, ids[2], overlayTrack.id, 5_000_000)
        T.checkInvariants(p)
        assertEquals(2, p.mainTrack.clips.size)
        assertEquals(TrackType.OVERLAY, p.findClip(ids[2])!!.first.type)
        p = TimelineOps.move(p, ov, p.mainTrack.id, 0)
        T.checkInvariants(p)
        assertEquals(ov, p.mainTrack.clips[0].id)
    }

    @Test fun freezeFrameInsertsImageAndRipples() {
        val (p, ids) = base()
        val (p2, fid) = TimelineOps.freezeFrame(p, ids[0], 4_000_000)
        T.checkInvariants(p2)
        val f = p2.findClip(fid)!!.second
        assertEquals(ClipKind.IMAGE, f.kind)
        assertEquals(4_000_000L, f.freezeAtUs)
        assertEquals(p.durationUs + 3_000_000, p2.durationUs)
    }

    @Test fun extractAudioMutesVideo() {
        val (p, ids) = base()
        val (p2, aid) = TimelineOps.extractAudio(p, ids[0])
        assertTrue(p2.findClip(ids[0])!!.second.audio.muted)
        val (tr, a) = p2.findClip(aid)!!
        assertEquals(TrackType.AUDIO, tr.type)
        assertEquals(10_000_000L, a.durationUs)
    }

    @Test fun reversedSplitUsesMirroredSource() {
        var (p, ids) = base()
        p = TimelineOps.setReversed(p, ids[0], true, T.video("a_rev", 10.0))
        p = TimelineOps.trimStart(p, ids[0], 2_000_000) // quita los 2 s finales del original
        val c = p.findClip(ids[0])!!.second
        assertEquals(0L, c.source!!.inUs); assertEquals(8_000_000L, c.source!!.outUs)
    }

    @Test fun speedCurveDurationMatchesSteps() {
        val s = SpeedSettings(mode = SpeedMode.CURVE, curve = listOf(CurvePoint(0f, 1f), CurvePoint(0.5f, 4f), CurvePoint(1f, 1f)))
        val src = 10_000_000L
        val out = SpeedMath.outputDurationUs(src, s)
        assertTrue("curva más rápida que 1x", out in 4_000_000..9_000_000)
        // ida y vuelta de la conversión de tiempos
        for (t in listOf(0L, 1_000_000, 3_333_333, out - 1)) {
            val srcT = SpeedMath.outputToSourceUs(t, src, s)
            val back = SpeedMath.sourceToOutputUs(srcT, src, s)
            assertTrue("t=$t back=$back", abs(back - t) < 40_000)
        }
    }

    @Test fun batchDuration() {
        var (p, _) = TimelineOps.insertIntoMain(T.project(), listOf(T.image("1"), T.image("2"), T.image("3")))
        p = TimelineOps.setDurationBatch(p, p.mainTrack.clips.map { it.id }, 1_500_000)
        assertEquals(4_500_000L, p.durationUs)
        T.checkInvariants(p)
    }

    @Test fun historyUndoRedo() {
        val h = History()
        val (p0, ids) = base()
        h.push("dividir", p0)
        val p1 = TimelineOps.split(p0, ids[0], 2_000_000).first
        val undone = h.undo(p1)
        assertEquals(p0, undone)
        val redone = h.redo(p0)
        assertEquals(p1, redone)
    }

    @Test fun jsonRoundTripAndFutureVersionRejected() {
        var (p, ids) = base()
        p = TimelineOps.addText(p, "Título", 0).first
        p = TimelineOps.setSpeed(p, ids[2], SpeedSettings(rate = 0.5f))
        val text = ProjectJson.encode(p)
        val back = ProjectJson.decode(text)
        assertEquals(p, back)
        val future = text.replaceFirst("{", "{\"schemaVersion\":99,")
        try { ProjectJson.decode(future); error("debía fallar") } catch (e: UnsupportedProjectVersionException) { assertEquals(99, e.version) }
        // campos desconocidos se ignoran
        assertNotNull(ProjectJson.decode(text.replaceFirst("{", "{\"campoNuevo\":1,")))
    }

    @Test fun sliceKeepsOnlyRange() {
        var (p, ids) = base()
        p = TimelineOps.addText(p, "Hola", 9_000_000, 3_000_000).first
        val s = TimelineOps.slice(p, 8_000_000, 12_000_000)
        T.checkInvariants(s)
        assertEquals(4_000_000L, s.mainTrack.clips.sumOf { it.durationUs })
        val first = s.mainTrack.clips.first()
        assertEquals(8_000_000L, first.source!!.inUs)
        val txt = s.tracks.first { it.type == TrackType.TEXT }.clips.single()
        assertEquals(1_000_000L, txt.startUs)
        assertEquals(3_000_000L, txt.durationUs)
    }

    @Test fun manyRandomOpsKeepInvariants() {
        val rnd = kotlin.random.Random(42)
        var (p, _) = base()
        p = TimelineOps.addText(p, "a", 2_000_000).first
        p = TimelineOps.addAudio(p, T.audio("m", 30.0), 0).first
        repeat(300) {
            val clips = p.tracks.flatMap { t -> t.clips.map { t to it } }
            val (tr, c) = clips[rnd.nextInt(clips.size)]
            p = runCatching {
                when (rnd.nextInt(7)) {
                    0 -> TimelineOps.split(p, c.id, c.startUs + c.durationUs / 2).first
                    1 -> TimelineOps.trimEnd(p, c.id, c.endUs - rnd.nextLong(0, c.durationUs / 2 + 1))
                    2 -> TimelineOps.trimStart(p, c.id, c.startUs + rnd.nextLong(0, c.durationUs / 3 + 1))
                    3 -> if (p.mainTrack.clips.size > 1 || tr.type != TrackType.MAIN) TimelineOps.delete(p, c.id) else p
                    4 -> TimelineOps.duplicate(p, c.id).first
                    5 -> if (c.kind == ClipKind.VIDEO) TimelineOps.setSpeed(p, c.id, SpeedSettings(rate = listOf(0.5f, 1f, 2f)[rnd.nextInt(3)])) else p
                    else -> if (tr.type == TrackType.MAIN && p.mainTrack.clips.size > 1) TimelineOps.reorderMain(p, rnd.nextInt(p.mainTrack.clips.size), rnd.nextInt(p.mainTrack.clips.size)) else p
                }
            }.getOrDefault(p)
            T.checkInvariants(p)
        }
    }
}
