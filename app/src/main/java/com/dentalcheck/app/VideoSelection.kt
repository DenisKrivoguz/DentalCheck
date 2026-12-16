package com.dentalcheck.app

/** Compare only usable frames. A few extra numbers cannot offset severe blur. */
internal data class VideoEvidence(
    val index:Int, val angle:Angle, val sharpness:Float, val probability:Float, val visible:Int
) {
    val rank:Float get()=if(angle==Angle.Partial) sharpness
        else sharpness*probability*(1f+.035f*visible.coerceIn(0,10))
}

internal fun chooseVideoFrame(window:List<VideoEvidence>,complete:Boolean):VideoEvidence? {
    if(window.isEmpty()) return null
    if(!complete) {
        val three=window.takeLast(3)
        if(three.size!=3 || three.first().angle==Angle.Partial ||
            three.any { it.angle!=three.first().angle || it.probability<.9f } ||
            three.zipWithNext().any { (a,b)->b.index!=a.index+1 }) return null
        return three.maxBy { it.rank }
    }
    val majority=window.filter { it.angle!=Angle.Partial }.groupBy { it.angle }.values
        .filter { it.size>=2 }.maxByOrNull { it.size }
    return majority?.maxBy { it.rank } ?: window.maxBy { it.sharpness }
}
