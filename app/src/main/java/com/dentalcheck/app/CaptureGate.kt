package com.dentalcheck.app

// A relative ranking of adjacent frames. Scores never depend on detector output.
internal data class FrameQuality(val light: Double, val contrast: Double, val detail: Double, val glare: Double,
    val samples: IntArray, val teeth: Boolean=true, val verified:LayoutPrediction?=null,
    val cells:List<Int> = emptyList(), val edge:Int? = null) {
    val advice get() = when {
        light < 60 -> "Добавьте света"
        light > 216 || glare > 0.18 -> "Уберите блики"
        contrast < 24 -> "Проверьте освещение"
        detail < 7 -> "Немного отодвиньте камеру"
        else -> "Держите камеру ровно"
    }
    val score get() = (edge?.let { .85 * it + .15 * detail.coerceAtMost(65.0) }
        ?: detail.coerceAtMost(65.0)) * (1.0 - glare) *
        (light/70).coerceIn(0.0,1.0) * ((255-light)/55).coerceIn(0.0,1.0) *
        (contrast/30).coerceIn(0.0,1.0)
}

internal enum class Cue(val text: String) {
    Dark("Добавьте света"), Glare("Уберите блики"), LowContrast("Недостаточно контраста"),
    NoTeeth("Расположите зубы в рамке"), Soft("Не хватает резкости"), StepBack("Чуть отодвиньте камеру"),
    Motion("Держите камеру ровно"), Hold("Замрите на секунду"),
    Done("Серия готова")
}

internal val FrameQuality.problem: Cue? get() = when {
    light < 60 -> Cue.Dark
    light > 216 || glare > 0.18 -> Cue.Glare
    !teeth -> Cue.NoTeeth
    contrast < 24 -> Cue.LowContrast
    detail < 7 || (edge != null && edge < 38) -> Cue.Soft
    else -> null
}

internal data class Decision(val cue: Cue, val progress: Float = 0f, val since: Long? = null)

// Only source time matters. One gate belongs to a single explicit capture request.
internal class CaptureGate {
    private var anchor: FrameQuality? = null
    private var start = 0L
    private var last = -1L
    private var count = 0
    private var closed = false
    private var hasSharp = false

    fun cancel() { closed = true }

    fun sample(time: Long, quality: FrameQuality): Decision? {
        if (closed || time <= last) return null
        if (time - last > 550L) anchor = null
        last = time
        val problem = quality.problem
        // Mild defocus can still establish stability, but is never a candidate.
        // Preserve the original resets for coarse blur, lighting and visibility.
        if (problem != null && !(problem == Cue.Soft && quality.detail >= 7 && quality.edge != null)) {
            anchor = null
            return Decision(problem)
        }
        val first = anchor
        if (first != null) {
            // Compare against the beginning of the window so that slow drift also resets it.
            if (quality.movedFrom(first)) {
                anchor = null
                return Decision(Cue.Motion)
            }
        } else {
            anchor = quality
            start = time
            count = 0
            hasSharp = false
        }
        count++
        if (problem == null) hasSharp = true
        if (!hasSharp) {
            if (time - start >= 800L) anchor = null
            return Decision(Cue.Soft)
        }
        val progress = ((time - start) / 800f).coerceIn(0f, 1f)
        if (progress >= 1f && count >= 3) {
            closed = true
            return Decision(Cue.Done, 1f, start)
        }
        return Decision(Cue.Hold, progress, start)
    }
}
