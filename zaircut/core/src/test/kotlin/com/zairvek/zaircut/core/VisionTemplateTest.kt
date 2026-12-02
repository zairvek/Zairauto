package com.zairvek.zaircut.core

import com.zairvek.zaircut.core.autocut.AutoCut
import com.zairvek.zaircut.core.catalog.Filters
import com.zairvek.zaircut.core.catalog.Transitions
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.export.ExportMath
import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.core.model.VideoCodec
import com.zairvek.zaircut.core.pack.ProjectPackage
import com.zairvek.zaircut.core.pack.Relink
import com.zairvek.zaircut.core.template.ProjectTemplates
import com.zairvek.zaircut.core.vision.Gray
import com.zairvek.zaircut.core.vision.Inpaint
import com.zairvek.zaircut.core.vision.LkTracker
import com.zairvek.zaircut.core.vision.Reframe
import com.zairvek.zaircut.core.vision.Similarity
import com.zairvek.zaircut.core.vision.Stabilizer
import com.zairvek.zaircut.core.vision.TrackData
import com.zairvek.zaircut.core.vision.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.random.Random

class VisionTemplateTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun texturedFrame(w: Int, h: Int, ox: Int, oy: Int): Gray {
        val rnd = Random(5)
        val bg = FloatArray(w * h) { rnd.nextFloat() * 0.2f }
        val g = Gray(w, h, bg.copyOf())
        val pat = Random(9)
        val tex = FloatArray(30 * 30) { pat.nextFloat() }
        for (y in 0 until 30) for (x in 0 until 30) {
            val xx = ox + x; val yy = oy + y
            if (xx in 0 until w && yy in 0 until h) g.px[yy * w + xx] = 0.4f + 0.6f * tex[y * 30 + x]
        }
        return g
    }

    @Test fun lkTrackerFollowsMovingPatch() {
        val t = LkTracker()
        t.start(texturedFrame(160, 120, 40, 40), 40f, 40f, 30f, 30f)
        var ok = true
        for (i in 1..10) ok = ok && t.update(texturedFrame(160, 120, 40 + i * 3, 40 + i * 2))
        assertTrue(ok)
        assertEquals(40 + 30 + 15f, t.cx, 2.5f)
        assertEquals(40 + 20 + 15f, t.cy, 2.5f)
    }

    @Test fun similarityFit() {
        val a = listOf(floatArrayOf(0f, 0f), floatArrayOf(10f, 0f), floatArrayOf(0f, 10f), floatArrayOf(10f, 10f))
        val b = a.map { floatArrayOf(it[0] + 5f, it[1] - 3f) }
        val s = Similarity.fit(a, b)!!
        assertEquals(5f, s.tx, 1e-3f); assertEquals(-3f, s.ty, 1e-3f); assertEquals(1f, s.scale, 1e-3f)
    }

    @Test fun stabilizerReducesJitter() {
        val rnd = Random(2)
        val motions = List(90) { Similarity(1f, 0f, 1f + (rnd.nextFloat() - 0.5f) * 8f, (rnd.nextFloat() - 0.5f) * 8f) }
        val times = List(91) { it * 33_333L }
        val corr = Stabilizer.smooth(times, motions, 0.8f)
        var raw = 0f; var stab = 0f; var acc = 0f; var prev = 0f
        for (i in 0 until 90) {
            acc += motions[i].tx
            val stabPos = acc + corr[i + 1].dx
            raw += abs(motions[i].tx - 1f); stab += abs(stabPos - prev - 1f); prev = stabPos
        }
        assertTrue("jitter $raw -> $stab", stab < raw * 0.5f)
        assertTrue(Stabilizer.requiredZoom(corr, 1920, 1080) in 1f..1.35f)
    }

    @Test fun trackCorrection() {
        val d = TrackData("c", (0..10).map { TrackPoint(it * 100_000L, 0.5f, 0.5f) }, 0.1f, 0.1f)
        val c = d.correct(500_000, 0.6f, 0.5f)
        assertEquals(0.6f, c.sample(500_000)!!.x, 1e-4f)
        assertTrue(c.sample(300_000)!!.x in 0.5f..0.6f)
        assertEquals(0.5f, c.sample(0)!!.x, 1e-4f)
    }

    @Test fun reframeKeepsSubjectCenteredWithinBounds() {
        val dets = (0..20).map { Reframe.Detection(it * 250_000L, 0.75f, 0.4f, 0.2f) }
        val k = Reframe.plan(dets, 5_000_000, Reframe.Options(16f / 9f, 9f / 16f))
        val s = k.scale.first().value
        assertTrue(s > 3f)
        val x = k.x.last().value
        // el sujeto a la derecha exige mover el clip a la izquierda
        assertTrue(x < 0.5f)
        val (fx, _) = Reframe.positionFor(0.5f, 0.5f, s, 16f / 9f, 9f / 16f)
        assertEquals(0.5f, fx, 1e-4f)
    }

    @Test fun inpaintFillsHole() {
        val w = 64; val h = 64
        val img = IntArray(w * h) { i -> val x = i % w; (0xFF shl 24) or ((x * 4) shl 16) or (0x80 shl 8) or 0x20 }
        val mask = BooleanArray(w * h) { i -> val x = i % w; val y = i / w; x in 28..36 && y in 28..36 }
        for (i in img.indices) if (mask[i]) img[i] = 0xFFFFFFFF.toInt()
        Inpaint.fill(img, w, h, mask)
        val c = img[32 * w + 32]
        assertEquals(128, ((c shr 16) and 0xFF).toFloat().toInt(), 20)
        assertEquals(0x80, (c shr 8) and 0xFF, 6)
    }

    private fun assertEquals(expected: Int, actual: Int, tol: Int) = assertTrue("esperado $expected±$tol, obtenido $actual", abs(expected - actual) <= tol)

    @Test fun autoCutPlansToTarget() {
        val a = T.video("a", 20.0); val b = T.video("b", 15.0); val c = T.image("c")
        val segs = { asset: com.zairvek.zaircut.core.model.MediaAsset -> (0 until (asset.durationUs / 1_000_000).toInt()).map { i -> AutoCut.SegmentScore(i * 1_000_000L, (i + 1) * 1_000_000L, sharpness = if (i % 5 == 2) 0.9f else 0.4f, motion = 0.5f, shotChange = i % 5 == 0) } }
        val sb = AutoCut.plan(listOf(AutoCut.MediaAnalysis(a, segs(a)), AutoCut.MediaAnalysis(b, segs(b)), AutoCut.MediaAnalysis(c, emptyList())),
            AutoCut.Options(targetDurationUs = 12_000_000, beatsUs = (0..40).map { it * 500_000L }))
        assertTrue(sb.shots.isNotEmpty())
        assertTrue("dur ${sb.durationUs}", sb.durationUs in 8_000_000..16_000_000)
        assertTrue(sb.shots.map { it.asset.id }.toSet().size == 3)
        val p = AutoCut.toProject(sb, "Auto", T.audio("m", 60.0))
        T.checkInvariants(p)
        assertTrue(p.tracks.any { it.clips.any { c -> c.kind == com.zairvek.zaircut.core.model.ClipKind.AUDIO } })
        val snapped = AutoCut.snapCutsToBeats(p, (0..40).map { it * 500_000L })
        T.checkInvariants(snapped)
        assertTrue(snapped.mainTrack.clips.dropLast(1).all { (it.endUs % 500_000L) == 0L || abs(it.endUs % 500_000L) < 1000 })
    }

    @Test fun templateApplyAndSaveAsTemplate() {
        val t = ProjectTemplates.byId("ad_product")!!
        val p = ProjectTemplates.apply(t, listOf(T.image("1"), T.video("2", 10.0)), "Anuncio")
        T.checkInvariants(p)
        assertEquals(4, p.mainTrack.clips.size)
        assertEquals(4, p.canvas.aspectW); assertEquals(5, p.canvas.aspectH)
        assertTrue(p.tracks.any { tr -> tr.clips.any { it.text?.text == "Compra ahora" } })
        val mine = ProjectTemplates.fromProject(p, "Mi plantilla")
        assertEquals(4, mine.slots.size)
        val p2 = ProjectTemplates.apply(mine, listOf(T.image("x")), "Otra")
        assertEquals(p.durationUs, p2.durationUs)
        for (tp in ProjectTemplates.builtIn) T.checkInvariants(ProjectTemplates.apply(tp, listOf(T.image("1"), T.video("2", 3.0)), tp.nameEs))
    }

    @Test fun catalogsAreConsistent() {
        assertTrue(Filters.all.map { it.id }.toSet().size == Filters.all.size)
        for (f in Filters.all) { val c = floatArrayOf(0.5f, 0.4f, 0.3f); f.fn(c); assertTrue(f.id, c.all { it in 0f..1f }) }
        for (t in Transitions.all) {
            val mid = Transitions.state(t.id, false, 1f); val start = Transitions.state(t.id, false, 0f)
            assertEquals(t.id, 0f, start.fade, 1e-4f); assertTrue(t.id, start.blur == 0f || start.blur < 1e-3f)
            assertTrue(t.id, mid.fade >= 0f)
        }
    }

    private fun assertEquals(msg: String, a: Float, b: Float, d: Float) = org.junit.Assert.assertEquals(msg, a, b, d)

    @Test fun exportMath() {
        val br = ExportMath.recommendedBitrate(1080, 1920, 30, VideoCodec.H264)
        assertTrue(br in 5_000_000..8_000_000)
        val br4k = ExportMath.recommendedBitrate(2160, 3840, 60, VideoCodec.H265)
        assertTrue(br4k > br)
        val est = ExportMath.estimateBytes(60_000_000, br, 192_000)
        assertTrue(est in 40_000_000L..60_000_000L)
        assertTrue(!ExportMath.hasEnoughSpace(50_000_000, est))
        assertEquals(null, ExportMath.etaMs(500, 0.5f))
        assertEquals(10_000L, ExportMath.etaMs(10_000, 0.5f))
    }

    @Test fun packageRoundTripRewritesUris() {
        var (p, _) = TimelineOps.insertIntoMain(T.project(), listOf(T.video("a", 3.0), T.image("b")))
        val bos = ByteArrayOutputStream()
        val man = ProjectPackage.write(bos, p, "1.0", true, { m -> if (m.id == "b") null else ByteArrayInputStream(ByteArray(1234) { 7 }) })
        assertEquals(listOf("b"), man.missing)
        val dir = tmp.newFolder("imp")
        val imp = ProjectPackage.read(ByteArrayInputStream(bos.toByteArray()), dir, "nuevo")
        assertEquals("nuevo", imp.project.id)
        val a = imp.project.asset("a")!!
        assertTrue(a.uri.startsWith("file:"))
        assertEquals(1234L, java.io.File(java.net.URI(a.uri)).length())
        assertEquals(ProjectJson.encode(p.copy(id = "nuevo")).length > 0, true)
    }

    @Test fun packageRejectsZipSlip() {
        val bos = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bos).use { z -> z.putNextEntry(java.util.zip.ZipEntry("../evil.txt")); z.write(1); z.closeEntry() }
        val r = runCatching { ProjectPackage.read(ByteArrayInputStream(bos.toByteArray()), tmp.newFolder("x")) }
        assertTrue(r.isFailure)
    }

    @Test fun relinkFindsMovedFile() {
        val a = T.video("a", 3.0).copy(sizeBytes = 999)
        val m = Relink.bestMatch(a, listOf(Relink.Candidate("x", "otro.mp4", 5, 0, 0), Relink.Candidate("y", "a.mp4", 999, 3_000_000, 0)))
        assertEquals("y", m!!.uri)
    }
}
