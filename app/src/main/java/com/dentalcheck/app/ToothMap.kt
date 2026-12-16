package com.dentalcheck.app

import kotlin.math.*

internal enum class Angle(val label:String, val instruction:String) {
    Front("Спереди","Покажите передние зубы"),
    Right("Справа","Покажите зубы с вашей правой стороны"),
    Left("Слева","Покажите зубы с вашей левой стороны"),
    Upper("Сверху","Покажите верхний зубной ряд"),
    Lower("Снизу","Покажите нижний зубной ряд"),
    Partial("Фрагмент","Покажите участок зубов")
}

internal fun nextAngle(done:Set<Angle>) = Angle.entries.take(3).firstOrNull { it !in done }
internal fun fdi(index:Int) = 10*(1+(index-1)/8)+1+(index-1)%8

internal class LayoutPrediction(val angle:Angle, val probability:Float, val mask:IntArray, val visible:Set<Int>) {
    // Compute once per frame, outside the UI comparison loop.
    val centers by lazy {
        val x=IntArray(49)
        val y=IntArray(49)
        val n=IntArray(49)
        mask.forEachIndexed { i,id ->
            if(id in 11..48) { n[id]++; x[id]+=i%64; y[id]+=i/64 }
        }
        Array(49) { id -> if(n[id]<10) null else x[id]/n[id] to y[id]/n[id] }
    }

    // Require center support and a majority over the whole rectangle. No nearest-neighbour filling.
    fun tooth(box:Detection):Int? {
        if(angle==Angle.Partial) return null
        val x0 = floor(box.left*64).toInt().coerceIn(0,63)
        val y0 = floor(box.top*64).toInt().coerceIn(0,63)
        val x1 = ceil(box.right*64).toInt().coerceIn(x0+1,64)
        val y1 = ceil(box.bottom*64).toInt().coerceIn(y0+1,64)
        val id=mask[((y0+y1)/2)*64+(x0+x1)/2]
        if (id !in visible || id%10==8) return null
        var hits=0
        for (y in y0 until y1) for (x in x0 until x1) if(mask[y*64+x]==id) hits++
        return id.takeIf { hits>=4 && hits>=.6*(x1-x0)*(y1-y0) }
    }
}

private fun FloatArray.confident(offset:Int, count:Int, cutoff:Float):Int {
    var top=offset
    for(i in offset+1 until offset+count) if(this[i]>this[top]) top=i
    var sum=0.0
    for(i in offset until offset+count) sum+=exp((this[i]-this[top]).toDouble())
    return if(1.0/sum>=cutoff) top-offset else -1
}

internal fun decodeLayout(views:FloatArray, logits:FloatArray):LayoutPrediction? {
    val index=views.confident(0,6,.80f)
    val angle=standardAngles.getOrNull(index) ?: return null
    val p=(1.0/views.sumOf { exp((it-views[index]).toDouble()) }).toFloat()
    // Evidence of several teeth can establish a view even when the exact numbers are uncertain.
    val counts=IntArray(49)
    val possible=IntArray(49)
    val mask=IntArray(4096) { pixel ->
        val id=logits.confident(pixel*33,33,.25f)
        if(id<=0) 0 else {
            val label=fdi(id)
            possible[label]++
            if(label%10!=8 && logits.confident(pixel*33,33,.65f)==id)
                label.also { counts[it]++ } else 0
        }
    }
    val visible=counts.indices.filter { counts[it]>=10 }.toSet()
    if(possible.count { it>=10 }<4 || possible.sum()<4096*.12) return null
    return LayoutPrediction(angle,p,mask,visible)
}

internal class BestPerAngle<T> {
    private val values=mutableMapOf<Angle,Pair<Float,T>>()
    fun add(angle:Angle,score:Float,item:T) {
        if(score>(values[angle]?.first ?: Float.NEGATIVE_INFINITY)) values[angle]=score to item
    }
    fun ordered()=standardAngles.mapNotNull { values[it]?.second }
}
