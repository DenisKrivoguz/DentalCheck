package com.dentalcheck.app

import kotlin.math.*

internal data class ToothLink(val number:Int?=null, val pairStart:Int?=null) {
    init { require(number==null || pairStart==null) }
}

// Each mirror vote is transformed back into the original spatial and FDI coordinates.
internal object ToothLinker {
    fun reflect(index:Int):Int = if(index==0) 0 else 1+((index-1) xor 8)

    private fun allowed(index:Int, angle:Angle) = index in 1..32 && index%8!=0 &&
        ((angle==Angle.Upper && index<=16) || (angle==Angle.Lower && index>16))

    private class Vote {
        val mass=DoubleArray(33)
        val center=DoubleArray(33)
        val core=DoubleArray(33) { 1.0 }
        var sum=0.0
        fun pool(raw:FloatArray,b:Detection,mirror:Boolean):Vote {
            val l=b.left*64.0; val t=b.top*64.0; val r=b.right*64.0; val d=b.bottom*64.0
            val cx=(l+r)/2; val cy=(t+d)/2
            val p=DoubleArray(33)
            for (y in floor(t).toInt() until ceil(d).toInt()) {
                for (x in floor(l).toInt() until ceil(r).toInt()) {
                    val base=(y*64+(if(mirror) 63-x else x))*33
                    var peak=Double.NEGATIVE_INFINITY
                    for (i in p.indices) peak=max(peak,raw[base+i].toDouble())
                    var norm=0.0
                    for (i in p.indices) {
                        val j=if (mirror) reflect(i) else i
                        p[i]=exp(raw[base+j]-peak)
                        norm+=p[i]
                    }
                    val dx=(x+.5-cx)/(.30*(r-l)); val dy=(y+.5-cy)/(.30*(d-t))
                    val weight=exp(-.5*(dx*dx+dy*dy))
                    val ox=abs(x-cx.toInt()); val oy=abs(y-cy.toInt())
                    sum+=weight
                    for (i in p.indices) {
                        val a=p[i]/norm
                        mass[i]+=weight*a
                        if (ox==0 && oy==0) center[i]=a
                        if (ox<=1 && oy<=1) core[i]=min(core[i],a)
                    }
                }
            }
            for(i in mass.indices) mass[i]/=sum
            return this
        }
    }

    fun link(layout:LayoutPrediction,b:Detection,raw:FloatArray,mirror:FloatArray):ToothLink {
        val old=layout.tooth(b)
        if(old!=null) return ToothLink(old)
        if(layout.angle!=Angle.Upper && layout.angle!=Angle.Lower) return ToothLink()
        if(!(b.left>=0 && b.top>=0 && b.right<=1 && b.bottom<=1 && b.right>b.left && b.bottom>b.top))
            return ToothLink()
        if(ceil(b.right*64)-floor(b.left*64)<3 || ceil(b.bottom*64)-floor(b.top*64)<3)
            return ToothLink()
        val votes=listOf(Vote().pool(raw,b,false),Vote().pool(mirror,b,true))
        val top=(0..32).sortedByDescending { votes[0].mass[it]+votes[1].mass[it] }
        val a=top[0]; val c=top[1]
        if(!allowed(a,layout.angle)) return ToothLink()
        if(fdi(a) in layout.visible && votes.all { v ->
            v.mass[a]>=.50 && v.center[a]>=.75 && v.core[a]>=.60 &&
                v.mass[a] - v.mass.indices.filter { it!=a }.maxOf { v.mass[it] } >= .20
        }) return ToothLink(fdi(a))
        if (allowed(c,layout.angle) && abs(fdi(a)-fdi(c))==1 && votes.all { v ->
            val winner=v.center.indices.maxBy { v.center[it] }
            v.center[0]<=.15 && v.mass[a]+v.mass[c]>=.68 && min(v.mass[a],v.mass[c])>=.12 &&
                (winner==a || winner==c)
        }) return ToothLink(pairStart=min(fdi(a),fdi(c)))
        return ToothLink()
    }
}
