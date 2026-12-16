package com.dentalcheck.app

import kotlin.math.max
import kotlin.math.min

/** Both lists are already suppressed and use coordinates of the same original photo.
 * Preserve all original marks and their indices even when a new score is higher. */
internal fun mergeScales(first:DetectionAnalysis, smaller:DetectionAnalysis):DetectionAnalysis {
    require(first.confidenceThreshold==smaller.confidenceThreshold)
    val marks=first.detections.toMutableList()
    for(box in smaller.detections.sortedByDescending { it.confidence }) {
        if(marks.size>=MAX_MARKS) break
        if(marks.none { overlap(it,box)>.35f }) marks+=box
    }
    return DetectionAnalysis(marks,maxOf(first.maxConfidence,smaller.maxConfidence),first.confidenceThreshold)
}

internal const val MAX_MARKS=12

internal fun overlap(a: Detection, b: Detection): Float {
    val left = max(a.left, b.left)
    val top = max(a.top, b.top)
    val right = min(a.right, b.right)
    val bottom = min(a.bottom, b.bottom)
    val intersection = max(0f, right - left) * max(0f, bottom - top)
    val areaA = (a.right - a.left) * (a.bottom - a.top)
    val areaB = (b.right - b.left) * (b.bottom - b.top)
    val union = areaA + areaB - intersection
    return if (union <= 0f) 0f else intersection / union
}
