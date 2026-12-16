package com.dentalcheck.app

import kotlin.math.abs

internal const val GRID = 192
internal data class Shift(val dx: Int, val dy: Int)

// Estimate the neighbour's displacement relative to the chosen frame. Do not
// compare if the field is featureless, unrelated, or at the search boundary.
internal fun align(base: IntArray, other: IntArray): Shift? {
    require(base.size == GRID * GRID && other.size == base.size)
    var best = Double.POSITIVE_INFINITY
    var offset = Shift(0,0)
    var texture = 0
    var n = 0
    for (y in 32 until 160 step 2) for (x in 24 until 168 step 2) {
        val i = y * GRID + x
        texture += abs(base[i] - base[i+2]) + abs(base[i] - base[i+2*GRID])
        n++
    }
    if (texture < 4*n) return null
    for (dy in -4..4) for (dx in -4..4) {
        val delta = dy*GRID + dx
        var error = 0
        for (y in 32 until 160 step 2) for (x in 24 until 168 step 2) {
            val i = y*GRID+x
            error += abs(base[i] - other[i+delta])
        }
        val cost = error.toDouble()/n + .05*(abs(dx)+abs(dy))
        if (cost < best) {
            best = cost
            offset = Shift(dx,dy)
        }
    }
    return offset.takeIf { best <= 10 && abs(it.dx) < 4 && abs(it.dy) < 4 }
}

internal data class Observation(
    val shift: Shift?,
    val boxes: List<Detection>,
    val local: List<Shift?>? = null
) {
    init { require((shift == null) != (local == null)) }
}

// Each neighbour can vote once for a zone. A single box cannot support two
// neighbouring zones. Never move or renumber the marks of the chosen image.
internal fun repeatCounts(base: List<Detection>, others: List<Observation>): List<Detection> {
    require(others.size <= 2)
    if (others.isEmpty()) return base
    val hits = IntArray(base.size) { 1 }
    val compared = IntArray(base.size) { 1 }
    data class Pairing(val main: Int, val neighbour: Int, val iou: Float)
    for ((shift, boxes, local) in others) {
        require(local == null || local.size == base.size)
        val grid = if (local == null) GRID else LOCAL_GRID
        val pairs = mutableListOf<Pairing>()
        for ((i,a) in base.withIndex()) {
            val move = shift ?: local?.get(i) ?: continue
            compared[i]++
            val dx = move.dx.toFloat()/grid
            val dy = move.dy.toFloat()/grid
            boxes.forEachIndexed { j, b ->
                val moved = b.copy(left=b.left-dx, right=b.right-dx, top=b.top-dy, bottom=b.bottom-dy)
                val score = overlap(a,moved)
                if (score >= .40f) pairs.add(Pairing(i,j,score))
            }
        }
        val matched = BooleanArray(base.size)
        val used = BooleanArray(boxes.size)
        for ((i,j) in pairs.sortedWith(compareByDescending<Pairing> { it.iou }.thenBy { it.neighbour })) {
            if (matched[i] || used[j]) continue
            hits[i]++
            matched[i] = true
            used[j] = true
        }
    }
    return base.mapIndexed { i, b -> b.copy(seen=hits[i], compared=compared[i]) }
}
