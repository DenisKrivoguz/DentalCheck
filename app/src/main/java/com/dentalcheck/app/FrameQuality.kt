package com.dentalcheck.app

import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlin.math.*

internal fun estimateFrame(bitmap: Bitmap, presence:ToothPresence?=null): FrameQuality {
    // Limit scoring to the central area inside the guide at a fixed scale.
    val thumb = bitmap.scale(192,192,true)
    val pixels = IntArray(192*192)
    thumb.getPixels(pixels, 0, 192, 0,0,192,192)
    for (i in pixels.indices) {
        val c = pixels[i]
        pixels[i] = ((c shr 16 and 255)*77 + (c shr 8 and 255)*150 + (c and 255)*29) shr 8
    }
    val cells=presence?.scores(bitmap)?.let { scores -> scores.indices.filter { scores[it]>=.80f } }
    val found=cells==null || cells.size>=6
    // Include a half-cell of context to see edges. Keep motion samples in fixed coordinates.
    val region=cells?.takeIf { found }
    val left=region?.let { (it.minOf { c->c%8 }*24-12).coerceAtLeast(1) } ?: 26
    val right=region?.let { (it.maxOf { c->c%8 }*24+36).coerceAtMost(191) } ?: 166
    val top=region?.let { (it.minOf { c->c/8 }*24-12).coerceAtLeast(1) } ?: 58
    val bottom=region?.let { (it.maxOf { c->c/8 }*24+36).coerceAtMost(191) } ?: 134
    var n = 0
    var sum = 0.0
    var sq = 0.0
    var edges = 0.0
    var glare = 0.0
    for (y in top until bottom) for (x in left until right) {
        val i = y*192+x
        val v = pixels[i]
        sum += v
        sq += v*v
        if (v >= 246) glare++
        val laplace = 4*v-pixels[i-1]-pixels[i+1]-pixels[i-192]-pixels[i+192]
        edges += laplace*laplace
        n++
    }
    val mean = sum/n
    // One luminance sample per 4 × 4 patch. Compare the same field of view as the quality estimate.
    val samples = IntArray(35 * 19)
    for (i in samples.indices) {
        val start = (58 + (i / 35) * 4) * 192 + 26 + (i % 35) * 4
        var total = 0
        for (dy in 0..3) for (dx in 0..3) total += pixels[start + 192 * dy + dx]
        samples[i] = total / 16
    }
    return FrameQuality(mean, sqrt(max(0.0,sq/n-mean*mean)), sqrt(edges/n), glare/n, samples,found,cells=region.orEmpty())
}

// Extra measurement for streams only. Keep the static-photo path and the
// existing gate when there are too few edges or the source is low-resolution.
internal fun FrameQuality.forStream(photo: Bitmap): FrameQuality {
    if (problem != null) return this
    val size = maxOf(photo.width,photo.height)
    if (size < 640) return this
    val w = photo.width * 640 / size
    val h = photo.height * 640 / size
    if (minOf(w,h) < 32) return this
    val scaled = photo.scale(w,h,true)
    val pixels = IntArray(w*h)
    scaled.getPixels(pixels,0,w,0,0,w,h)
    if (scaled !== photo) scaled.recycle()
    for (i in pixels.indices) {
        val c = pixels[i]
        pixels[i] = ((c shr 16 and 255)*77 + (c shr 8 and 255)*150 + (c and 255)*29) shr 8
    }
    return copy(edge=edgeDetail(pixels,w,h,cells))
}
