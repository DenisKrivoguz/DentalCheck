package com.dentalcheck.app

import kotlin.math.abs

internal const val MAX_FRAGMENTS=3
internal val standardAngles=Angle.entries.filter { it!=Angle.Partial }
internal fun Collection<Angle>.summary():String {
    val extra=count { it==Angle.Partial }
    val known=filter { it!=Angle.Partial }.distinct().size
    return when {
        extra==0 -> "Ракурсов $known из 5"
        known==0 -> "Без ракурса · $extra"
        else -> "Ракурсов $known из 5 · без ракурса $extra"
    }
}

internal fun unplaced()=LayoutPrediction(Angle.Partial,0f,IntArray(4096),emptySet())

internal fun nearDuplicate(a:IntArray,b:IntArray):Boolean =
    a.isNotEmpty() && a.size==b.size && a.indices.sumOf { abs(a[it]-b[it]) } <= 8*a.size

/** Keep separate regions, preferring the sharper observation within an almost static series. */
internal class Fragments<T> {
    private data class Entry<T>(val signature:IntArray,val score:Float,val item:T)
    private val entries=mutableListOf<Entry<T>>()
    fun add(signature:IntArray,score:Float,item:T) {
        val same=entries.indexOfFirst { nearDuplicate(it.signature,signature) }
        val value=Entry(signature,score,item)
        when {
            same>=0 -> if(score>entries[same].score) entries[same]=value
            entries.size<MAX_FRAGMENTS -> entries.add(value)
            else -> {
                val weakest=entries.indices.minBy { entries[it].score }
                if(score>entries[weakest].score) entries[weakest]=value
            }
        }
    }
    fun ordered()=entries.map { it.item }
}
