package com.dentalcheck.app

import android.graphics.Bitmap
import androidx.compose.runtime.*

internal data class Burst(val item: Candidate, val neighbours: List<Frame>)

private data class Sample(val frame: Frame, val pick: Candidate) {
    val evidence = VideoEvidence(frame.number, pick.layout.angle, frame.quality.score.toFloat(),
        pick.layout.probability, pick.layout.visible.size)
}

// CameraX and the file decoder use the same timeline. Only short runs and selected
// views are retained. The accumulator is owned by one thread, never the TFLite worker.
internal class StreamScan(private val live: Boolean, existing: List<ImageScanResult> = emptyList()) {
    private val fixed = existing.groupBy { it.layout.angle }
    private val selected = mutableMapOf<Angle,List<ViewSample<Burst>>>()
    private val parts = Fragments<Burst>()
    private val recent = ArrayDeque<Sample>()
    private var gate = CaptureGate()
    private var last = -1L
    private var seenView = false
    private val base: Coverage = existing.map { it.layout }.asCoverage()
    var coverage: Coverage by mutableStateOf(base)
        private set
    var current by mutableStateOf(emptySet<Int>())
        private set
    val hasFrames get() = selected.isNotEmpty() || parts.ordered().take(MAX_FRAGMENTS-base.fragments).isNotEmpty()
    fun bursts() = standardAngles.flatMap { a -> selected[a].orEmpty().map { it.value } } + parts.ordered().take(MAX_FRAGMENTS-base.fragments)

    fun interrupt() {
        recent.clear()
        current = emptySet()
        gate = CaptureGate()
        last = -1L
        seenView = false
    }

    fun sample(frame: Frame, item: Candidate?): Decision {
        if (last >= 0 && (frame.time - last !in 1..550 || recent.lastOrNull()?.let { frame.number != it.frame.number+1 } == true))
            interrupt()
        last = frame.time
        var d = gate.sample(frame.time, frame.quality) ?: return Decision(Cue.Motion)
        if (d.cue == Cue.Motion) {
            gate = CaptureGate()
            gate.sample(frame.time,frame.quality)
            seenView = false
        }
        if (item == null || frame.quality.problem != null) {
            recent.clear()
            current = emptySet()
            if (d.cue == Cue.Done) interrupt()
            return Decision(frame.quality.problem ?: Cue.NoTeeth)
        }
        val angle = item.layout.angle
        current = item.layout.visible
        if (recent.lastOrNull()?.pick?.layout?.angle != angle) {
            recent.clear()
            seenView = false
        }
        recent.addLast(Sample(frame,item))
        while (recent.size > 3) recent.removeFirst()
        val full = d.cue == Cue.Done
        val short = chooseVideoFrame(recent.map { it.evidence }, false) != null
        if (recent.size == 3 && (short || full || coherentSweep(recent.map { it.pick.layout }))) {
            val candidates = recent.map { s ->
                val others = recent.filter { it !== s }
                val layout = s.pick.layout.supportedBy(others.map { it.pick.layout })
                val rank = s.evidence.copy(visible=layout.visible.size).rank
                val pick = s.pick.copy(layout=layout,rank=rank,
                    neighbourIndices=others.map { it.frame.number-1 })
                Burst(pick,if (live) others.map { it.frame } else emptyList())
            }
            val chosen = candidates.filter { it.item.layout.visible.isNotEmpty() }
                .ifEmpty { candidates }.maxBy { it.item.rank }
            val ids = chosen.item.layout.visible
            // A moving sweep needs matching teeth. A stable view can be kept without numbering.
            if (angle == Angle.Partial) {
                if (full && !seenView && base.fragments < MAX_FRAGMENTS)
                    parts.add(recent.first { it.frame.photo === chosen.item.photo }.frame.quality.samples,
                        chosen.item.rank,chosen)
            } else if (ids.isNotEmpty() || full) {
                val prior = fixed[angle].orEmpty()
                val old = selected[angle].orEmpty()
                val sample = ViewSample(ids,chosen.item.rank,chosen)
                val updated = when {
                    prior.isEmpty() -> retainView(old,sample)
                    prior.size >= MAX_PER_VIEW || prior.first().layout.visible.containsAll(ids) -> old
                    old.isEmpty() || ids.containsAll(old.single().ids) && (ids != old.single().ids || sample.rank > old.single().rank) -> listOf(sample)
                    else -> old
                }
                if (updated.isNotEmpty()) selected[angle] = updated
                seenView = true
                if (ids.isNotEmpty()) d = Decision(Cue.Done,1f)
            }
            if (live) limitNeighbours()
            coverage = base + bursts().map { it.item.layout }.asCoverage()
        }
        if (full) {
            gate = CaptureGate()
            seenView = false
        }
        return d
    }

    private fun limitNeighbours() {
        // Retain every primary image. Drop extra context first on smaller devices.
        var budget = minOf(Runtime.getRuntime().maxMemory()/5, 40L*1024*1024)
        val all = selected.values.flatten()
        val keep = mutableSetOf<Bitmap>()
        for (i in 0..1) for (entry in all) {
            val b = entry.value.neighbours.getOrNull(i)?.photo ?: continue
            if (b.byteCount <= budget) { keep += b; budget -= b.byteCount }
        }
        selected.replaceAll { _, entries -> entries.map { entry ->
            val burst = entry.value
            entry.copy(value=burst.copy(neighbours=burst.neighbours.filter { it.photo in keep }))
        } }
    }
}
