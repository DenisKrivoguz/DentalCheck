package com.dentalcheck.app

import kotlin.math.abs

internal data class FocusPoint(val x: Float, val y: Float) {
    // The analyser uses a vertically centred strip in the upright preview.
    fun previewY(stripFraction: Float) = .5f + (y - .5f) * stripFraction
}

internal fun focusPoint(cells: List<Int>): FocusPoint {
    if (cells.isEmpty()) return FocusPoint(.5f, .5f)
    val x = cells.sumOf { it % 8 }.toFloat() / cells.size
    val y = cells.sumOf { it / 8 }.toFloat() / cells.size
    // Pick an actual positive cell even if the centroid falls inside a gap.
    val cell = cells.minBy {
        val dx = it % 8 - x
        val dy = it / 8 - y
        dx * dx + dy * dy
    }
    return FocusPoint((cell % 8 + .5f) / 8, (cell / 8 + .5f) / 8)
}

// Compare short and wide gradients across the same edge. Average three parallel
// scanlines and use a percentile so a single reflection cannot win a burst.
internal fun edgeDetail(luma: IntArray, w: Int, h: Int, cells: List<Int>): Int? {
    val bins = IntArray(101)
    var count = 0
    fun measure(i: Int, along: Int, across: Int) {
        fun sum(j: Int) = luma[j - across] + luma[j] + luma[j + across]
        val a = sum(i - 4 * along)
        val b = sum(i + 4 * along)
        val wide = b - a
        if (abs(wide) < 3 * 36 || maxOf(a,b) >= 3 * 246) return
        val fine = sum(i + along) - sum(i - along)
        bins[(100 * fine / wide).coerceIn(0,100)]++
        count++
    }
    val mask = BooleanArray(64)
    for (cell in cells) mask[cell] = true
    for (y in 4 until h - 4 step 2) {
        val row = (8 * y / h) * 8
        for (x in 4 until w - 4 step 2) {
            if (cells.isEmpty()) {
                if (x !in w/7..6*w/7 || y !in 3*h/10..7*h/10) continue
            } else if (!mask[row + 8*x/w]) continue
            val i = y*w+x
            measure(i,1,w)
            measure(i,w,1)
        }
    }
    if (count < 80) return null
    var acc = 0
    for (i in bins.indices) {
        acc += bins[i]
        if (acc*100 >= count*85) return i
    }
    return null
}

internal fun FrameQuality.movedFrom(first: FrameQuality): Boolean =
    samples.indices.sumOf { abs(samples[it] - first.samples[it]) } > 8 * samples.size

// One instance per live capture. Never drive the camera from a replay.
internal class RefocusPolicy {
    private var anchor: FrameQuality? = null
    private var since = 0L
    private var last = -1L
    private var count = 0
    private var attempts = 0
    private var next = 0L
    private var absentSince: Long? = null
    private var unsupported = false
    val stepBack get() = unsupported || attempts >= 2

    fun unavailable() { unsupported = true }

    fun sample(time: Long, quality: FrameQuality, cue: Cue? = quality.problem): FocusPoint? {
        if (time <= last) return null
        if (time - last > 550L) anchor = null
        last = time
        if (!quality.teeth) {
            val start = absentSince ?: time
            absentSince = start
            if (time-start >= 1500L) attempts = 0
        } else absentSince = null
        if (cue != Cue.Soft || time < next || stepBack) {
            anchor = null
            return null
        }
        val first = anchor
        if (first == null || quality.movedFrom(first)) {
            anchor = quality
            since = time
            count = 1
            return null
        }
        count++
        if (count < 3 || time - since < 400L) return null
        next = time + 1500L
        attempts++
        anchor = null
        return focusPoint(quality.cells)
    }
}
