package com.dentalcheck.app

import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private fun Bitmap.luminanceGrid(size:Int = GRID): IntArray {
    val small = scale(size,size,true)
    val pixels = IntArray(size*size)
    small.getPixels(pixels,0,size,0,0,size,size)
    if (small !== this) small.recycle()
    for (i in pixels.indices) {
        val c = pixels[i]
        pixels[i] = ((c shr 16 and 255)*77 + (c shr 8 and 255)*150 + (c and 255)*29) shr 8
    }
    return pixels
}

internal suspend fun CariesDetector.checkNeighbours(
    item: Candidate, main: DetectionAnalysis, neighbours: List<Frame>
): DetectionAnalysis {
    if (main.detections.isEmpty() || neighbours.isEmpty()) return main
    val reference = item.photo.luminanceGrid()
    val localReference by lazy { item.photo.luminanceGrid(LOCAL_GRID) }
    val seen = mutableListOf(item.photo)
    val results = mutableListOf<Observation>()
    for (frame in neighbours) {
        currentCoroutineContext().ensureActive()
        if (results.size >= 2) break
        val b = frame.photo
        if (frame.quality.problem != null || b.width != item.photo.width || b.height != item.photo.height) continue
        if (seen.any { it === b || it.sameAs(b) }) continue
        val shift = align(reference,b.luminanceGrid())
        val local = if (shift == null) {
            LocalMotion.offsets(localReference,b.luminanceGrid(LOCAL_GRID),main.detections) ?: continue
        } else null
        currentCoroutineContext().ensureActive()
        val extra = try {
            analyzeShot(b,main.confidenceThreshold,item.layout.angle)
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            // Missing evidence must never count as absence of a detection.
            continue
        }
        seen += b
        results += Observation(shift,extra.detections,local)
    }
    return main.copy(detections=repeatCounts(main.detections,results))
}
