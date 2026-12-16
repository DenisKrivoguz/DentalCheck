package com.dentalcheck.app

internal const val MAX_PER_VIEW = 2
internal const val MAX_VISIT = 5 * MAX_PER_VIEW + MAX_FRAGMENTS

internal data class Coverage(val views: Map<Int, Set<Angle>> = emptyMap(),
                             val angles: Set<Angle> = emptySet(), val fragments: Int = 0) {
    val count get() = views.size
    val multiple get() = views.count { it.value.size > 1 }

    fun instruction(): String {
        val missing = standardAngles.firstOrNull { it !in angles }
        if (missing != null) return missing.instruction
        val gaps = (1..4).map { q -> q to (1..7).count { q*10 + it !in views } }
        val (q, n) = gaps.maxBy { it.second }
        if (n == 0) return "Можно завершить съёмку"
        return when(q) {
            1 -> "Верхние зубы справа"
            2 -> "Верхние зубы слева"
            3 -> "Нижние зубы слева"
            else -> "Нижние зубы справа"
        }
    }

    operator fun plus(other: Coverage): Coverage {
        val all = (views.keys + other.views.keys).associateWith { views[it].orEmpty() + other.views[it].orEmpty() }
        return Coverage(all, angles + other.angles, fragments + other.fragments)
    }
}

internal fun Iterable<LayoutPrediction>.asCoverage(): Coverage {
    val byId = mutableMapOf<Int, MutableSet<Angle>>()
    val angles = mutableSetOf<Angle>()
    var fragments = 0
    for (view in this) {
        if (view.angle == Angle.Partial) { fragments++; continue }
        angles += view.angle
        for (number in view.visible) {
            if (number / 10 in 1..4 && number % 10 in 1..7)
                byId.getOrPut(number) { mutableSetOf() } += view.angle
        }
    }
    return Coverage(byId, angles, fragments)
}

// A number must recur at a nearby position in another usable frame of the same view.
internal fun LayoutPrediction.supportedBy(others: List<LayoutPrediction>): LayoutPrediction {
    if (angle == Angle.Partial) return unplaced()
    val stable = visible.filterTo(mutableSetOf()) { id ->
        if (id/10 !in 1..4 || id%10 !in 1..7) return@filterTo false
        if (angle == Angle.Upper && id/10 > 2 || angle == Angle.Lower && id/10 < 3) return@filterTo false
        val (x,y) = centers[id] ?: return@filterTo false
        others.any { other ->
            if (other.angle != angle || id !in other.visible) return@any false
            val (xx,yy) = other.centers[id] ?: return@any false
            (xx-x)*(xx-x) + (yy-y)*(yy-y) <= 64
        }
    }
    return LayoutPrediction(angle, probability, mask, stable)
}

// Keep the union monotone. A second frame in one view must add previously unseen teeth.
internal data class ViewSample<T>(val ids: Set<Int>, val rank: Float, val value: T)
internal fun <T> retainView(old: List<ViewSample<T>>, next: ViewSample<T>): List<ViewSample<T>> {
    val seen = old.flatMap { it.ids }.toSet()
    val target = seen + next.ids
    if (next.ids == target) {
        if (old.size == 1 && seen == target && old.first().rank >= next.rank) return old
        return listOf(next)
    }
    val partner = old.filter { it.ids != target && it.ids + next.ids == target }.maxByOrNull { it.rank } ?: return old
    if (target == seen && old.sumOf { it.rank.toDouble() } >= partner.rank.toDouble() + next.rank) return old
    return listOf(partner, next)
}

internal fun frameName(angles: List<Angle>, index: Int): String {
    val a = angles[index]
    val suffix = if (a == Angle.Partial || angles.count { it == a } > 1)
        " " + angles.take(index+1).count { it == a } else ""
    return a.label + suffix
}

// A weaker view classification needs stronger repeated geometric evidence.
// All three frames must support the same group of at least four tooth numbers.
internal fun coherentSweep(views:List<LayoutPrediction>):Boolean {
    if(views.size!=3) return false
    val middle=views[1]
    if(middle.angle==Angle.Partial || views.any { it.angle!=middle.angle || it.probability<.80f }) return false
    val common=middle.supportedBy(listOf(views.first())).visible intersect
        middle.supportedBy(listOf(views.last())).visible
    return common.size>=4 && common.size*3>=views.maxOf { it.visible.size }*2
}
