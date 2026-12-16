package com.dentalcheck.app

import android.graphics.Bitmap
import kotlin.math.*

internal fun detectionSetsMatch(previous: List<Detection>, current: List<Detection>): Boolean {
    if (previous.isEmpty() || current.isEmpty()) return false
    if (abs(previous.size - current.size) > 1) return false
    val matches = current.count { candidate ->
        previous.any { intersectionOverUnion(candidate, it) >= 0.35f }
    }
    return matches >= maxOf(1, minOf(previous.size, current.size) / 2)
}

private fun intersectionOverUnion(a: Detection, b: Detection): Float {
    val left = maxOf(a.left, b.left)
    val top = maxOf(a.top, b.top)
    val right = minOf(a.right, b.right)
    val bottom = minOf(a.bottom, b.bottom)
    val intersection = maxOf(0f, right - left) * maxOf(0f, bottom - top)
    val areaA = (a.right - a.left) * (a.bottom - a.top)
    val areaB = (b.right - b.left) * (b.bottom - b.top)
    val union = areaA + areaB - intersection
    return if (union <= 0f) 0f else intersection / union
}

internal fun assessImageQuality(bitmap: Bitmap): ImageQuality {
    val stepX = maxOf(1, bitmap.width / 80)
    val stepY = maxOf(1, bitmap.height / 80)
    var count = 0
    var sum = 0.0
    var sumSquares = 0.0

    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            val r = android.graphics.Color.red(pixel)
            val g = android.graphics.Color.green(pixel)
            val b = android.graphics.Color.blue(pixel)
            val luminance = 0.299 * r + 0.587 * g + 0.114 * b
            sum += luminance
            sumSquares += luminance.pow(2.0)
            count += 1
            x += stepX
        }
        y += stepY
    }

    val brightness = (sum / count).toFloat()
    val variance = (sumSquares / count) - (sum / count).pow(2.0)
    val contrast = sqrt(maxOf(0.0, variance)).toFloat()

    return when {
        brightness < 55f -> ImageQuality(
            brightness,
            contrast,
            "слишком тёмный",
            "Лучше переснять при хорошем освещении или включить фонарик.",
            false
        )
        brightness > 215f -> ImageQuality(
            brightness,
            contrast,
            "пересвет",
            "На снимке много светлых участков. Попробуйте уменьшить блик и переснять.",
            false
        )
        contrast < 28f -> ImageQuality(
            brightness,
            contrast,
            "низкий контраст",
            "Плохо видны детали. Попробуйте переснять при другом освещении.",
            false
        )
        else -> ImageQuality(
            brightness,
            contrast,
            "в пределах порогов",
            "Проверены только яркость и контраст.",
            true
        )
    }
}
