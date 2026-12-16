package com.dentalcheck.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

// Self-contained illustration. Neither a patient image nor model output.
internal fun exampleResult(): ImageScanResult {
    val width = 1100
    val height = 660
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val mask = IntArray(64*64)
    val ids = mutableSetOf<Int>()
    val clamp = Shader.TileMode.CLAMP
    paint.shader = RadialGradient(550f,312f,640f,Color.rgb(133,51,61),Color.rgb(64,22,49),clamp)
    canvas.drawPaint(paint)
    fun row(upper: Boolean) {
        canvas.save()
        canvas.translate(550f, if (upper) 0f else height.toFloat())
        if (!upper) canvas.scale(1f,-1f)
        paint.color=Color.WHITE
        paint.shader = LinearGradient(0f,0f,0f,220f,intArrayOf(0xffc25867.toInt(),0xffffa69b.toInt(),0xffa04256.toInt()),null,clamp)
        canvas.drawRoundRect(RectF(-710f,-230f,710f,218f),340f,180f,paint)
        val edges = if (upper) listOf(0,164,293,411,512,589) else listOf(0,117,239,372,486,594)
        for (dir in listOf(-1,1)) for (i in 4 downTo 0) {
            val id=(if(upper) (if(dir<0) 10 else 20) else (if(dir<0) 40 else 30))+i+1
            if (i<4) ids+=id
            val l=edges[i].toFloat()
            val r=edges[i+1].toFloat()
            val tip=if (upper) 345f-i*11 else 303f+i*8
            val top=if (upper) 52f+i*15 else 52f+i*6
            val w=r-l-4
            val h=tip-top
            canvas.save()
            canvas.scale(dir.toFloat(),1f)
            canvas.translate(l+2,top)
            val crown=Path().apply {
                moveTo(w*.50f,0f)
                cubicTo(w*.92f,0f,w*1.03f,h*.14f,w*.99f,h*.51f)
                lineTo(w*.96f,h*.88f)
                if(i==2) {
                    cubicTo(w*.92f,h*.92f,w*.69f,h*.97f,w*.52f,h*1.035f)
                    cubicTo(w*.42f,h*1.06f,w*.1f,h*.92f,w*.04f,h*.89f)
                } else {
                    cubicTo(w*.94f,h*.99f,w*.88f,h,w*.66f,h)
                    lineTo(w*.25f,h)
                    cubicTo(w*.09f,h,w*.05f,h*.98f,w*.04f,h*.89f)
                }
                lineTo(w*.01f,h*.43f)
                cubicTo(-w*.03f,h*.12f,w*.11f,0f,w*.50f,0f)
                close()
            }
            paint.shader=null
            paint.color=0x66321a29
            canvas.translate(0f,9f)
            canvas.drawPath(crown,paint)
            canvas.translate(0f,-9f)
            paint.color=Color.WHITE
            paint.shader=LinearGradient(0f,0f,w,0f,
                intArrayOf(0xffb79990.toInt(),0xfffff2da.toInt(),0xfffffbf4.toInt(),0xffffefd5.toInt(),0xffb6978e.toInt()),
                floatArrayOf(0f,.13f,.37f,.8f,1f),clamp)
            canvas.drawPath(crown,paint)
            paint.shader=LinearGradient(0f,0f,0f,h,
                intArrayOf(0x779f6342.toInt(),0x00ffffff,0x55ffffff,0x6683a7bd.toInt()),floatArrayOf(0f,.3f,.78f,1f),clamp)
            canvas.drawPath(crown,paint)
            paint.shader=null
            paint.color=0xafffffff.toInt()
            canvas.drawOval(w*.19f,h*.22f,w*.29f,h*.66f,paint)
            if(id==12 || id==33) {
                val x=if(id==12) .79f*w else .32f*w
                val y=if(id==12) .33f*h else .68f*h
                paint.shader=RadialGradient(x,y,24f,0xff542f1d.toInt(),0x00784628,clamp)
                canvas.drawCircle(x,y,24f,paint)
                paint.shader=null
            }
            canvas.restore()
            for(y in 0..63) for(x in 0..63) {
                val dx=dir*((x+.5f)*width/64-550f)
                val dy=if(upper) (y+.5f)*height/64 else (63.5f-y)*height/64
                if(dx in l..r && dy in top..tip) mask[64*y+x]=id
            }
        }
        canvas.restore()
    }
    row(false)
    row(true)
    fun zone(x:Float,y:Float) = Detection((x-40)/width,(y-40)/height,(x+40)/width,(y+40)/height,0f)
    val marks=listOf(zone(285f,155f),zone(832f,411f))
    return ImageScanResult(bitmap,marks,"Имитация",0f,Mode.Normal,ImageQuality(0f,0f,"","",true),
        LayoutPrediction(Angle.Front,1f,mask,ids),numbers=listOf(12,33))
}
