package com.dentalcheck.app

import kotlin.math.abs
import kotlin.math.sqrt

internal const val LOCAL_GRID = 128

// Only used when whole-frame alignment fails. Search the neighbourhood of
// each original mark, requiring support in both directions. No new marks.
internal object LocalMotion {
    private const val HALF = 10
    private const val SEARCH = 8
    private const val LAST = LOCAL_GRID - HALF - 1
    private const val AREA = (2 * HALF + 1) * (2 * HALF + 1)
    private val anchors = intArrayOf(27, 64, 100)

    private fun best(a: IntArray, b: IntArray, x: Int, y: Int, minimum: Double): Shift? {
        if (x !in HALF..LAST || y !in HALF..LAST) return null
        var sum = 0
        var square = 0
        val start = (y-HALF)*LOCAL_GRID + x-HALF
        for (row in 0..2*HALF) {
            val left = start + row*LOCAL_GRID
            for (i in left..left+2*HALF) {
                val v = a[i]
                sum += v
                square += v*v
            }
        }
        val variance = square - sum.toDouble()*sum/AREA
        if (variance < 25*AREA) return null
        var peak = minimum
        var result: Shift? = null
        for (dy in maxOf(-SEARCH,HALF-y)..minOf(SEARCH,LAST-y)) {
            for (dx in maxOf(-SEARCH,HALF-x)..minOf(SEARCH,LAST-x)) {
                val offset = dy*LOCAL_GRID + dx
                var other = 0
                var otherSq = 0
                var cross = 0
                for (row in 0..2*HALF) {
                    val left = start + row*LOCAL_GRID
                    for (i in left..left+2*HALF) {
                        val v = b[i+offset]
                        other += v
                        otherSq += v*v
                        cross += a[i]*v
                    }
                }
                val spread = otherSq - other.toDouble()*other/AREA
                if (spread < 25*AREA) continue
                val value = (cross - sum.toDouble()*other/AREA) / sqrt(variance*spread)
                if (value > peak || (value == peak && result == null)) {
                    peak = value
                    result = Shift(dx,dy)
                }
            }
        }
        return result?.takeIf { abs(it.dx)<SEARCH && abs(it.dy)<SEARCH }
    }

    fun offsets(a: IntArray, b: IntArray, marks: List<Detection>): List<Shift?>? {
        require(a.size == LOCAL_GRID*LOCAL_GRID && b.size == a.size)
        if (marks.isEmpty() || a.contentEquals(b)) return null
        var anchorsFound = 0
        for (x in anchors) for (y in anchors) {
            if (best(a,b,x,y,.90) != null) anchorsFound++
        }
        if (anchorsFound < 6) return null
        return marks.map { mark ->
            val x = ((mark.left+mark.right)*LOCAL_GRID/2).toInt()
            val y = ((mark.top+mark.bottom)*LOCAL_GRID/2).toInt()
            val delta = best(a,b,x,y,.85) ?: return@map null
            val back = best(b,a,x+delta.dx,y+delta.dy,.85) ?: return@map null
            delta.takeIf { abs(it.dx+back.dx)<=1 && abs(it.dy+back.dy)<=1 }
        }.takeIf { list -> list.any { it != null } }
    }
}
