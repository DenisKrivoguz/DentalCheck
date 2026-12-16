package com.dentalcheck.app

import android.graphics.*
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

private const val WIDTH=595
private const val HEIGHT=842
private val ink=0xff102345.toInt()
private val muted=0xff48607e.toInt()
private val blue=0xff174bdd.toInt()
private val paper=0xfff0f5fc.toInt()
private val mint=Mint.toArgb()
private val gold=Gold.toArgb()

internal fun writePdf(items:List<ImageScanResult>,out:OutputStream) {
    require(items.isNotEmpty())
    val summaries=reportPages(items.map { it.numbers },items.map { it.pairStarts })
    val total=summaries.size+items.size
    val date=if (items.any { it.demo }) "Пример" else items.minOf { it.timestamp }.fullDate()
    val angles=items.map { it.layout.angle }
    val names=angles.indices.map { frameName(angles,it) }
    val pdf=PdfDocument()
    try {
        fun page(number:Int,title:String,w:Int,h:Int,content:Page.()->Unit) {
            val sheet=pdf.startPage(PdfDocument.PageInfo.Builder(w,h,number).create())
            try {
                Page(sheet.canvas).apply {
                    text("DentalCheck",34,41,17,blue,true)
                    text(date,w-34,41,12,muted,false,true)
                    text(title,34,81,24,ink,true)
                    text("$number / $total",w-34,80,12,muted,false,true)
                    content()
                }
            } finally { pdf.finishPage(sheet) }
        }
        summaries.forEachIndexed { index,summary ->
            page(index+1,if(index==0) "Карта зубов" else if(summary.rows.isEmpty()) "Снимки" else "Отметки",WIDTH,HEIGHT) {
                if(index==0) {
                    chart(items)
                    formula(items.flatMap { it.layout.visible }.toSet())
                }
                table(summary.rows,names,items,summaries.size,index==0,summary.photoStart)
            }
        }
        items.forEachIndexed { i,item ->
            val pair=item.detections.isNotEmpty()
            val photoWidth=if(pair) 380 else 774
            val h=(photoWidth.toFloat()*item.bitmap.height/item.bitmap.width).toInt().coerceIn(220,if(pair) 650 else 495)
            page(summaries.size+i+1,names[i],842,h+135) { details(item,h) }
        }
        pdf.writeTo(out)
    } finally { pdf.close() }
}

private class Page(val canvas:Canvas) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    fun text(s:String,x:Int,y:Int,size:Int=12,color:Int=ink,bold:Boolean=false,right:Boolean=false) {
        paint.color=color
        paint.typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textSize=size.toFloat()
        paint.textAlign=if(right) Paint.Align.RIGHT else Paint.Align.LEFT
        canvas.drawText(s,x.toFloat(),y.toFloat(),paint)
    }
    fun box(l:Int,t:Int,r:Int,b:Int,color:Int,radius:Int=0) {
        paint.color=color
        canvas.drawRoundRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),radius.toFloat(),radius.toFloat(),paint)
    }
    fun chart(items:List<ImageScanResult>) {
        val visible=items.flatMap { it.layout.visible }.toSet()
        val linked=items.flatMap { it.numbers.filterNotNull() }.toSet()
        canvas.save()
        canvas.translate(0f,-28f)
        box(34,129,561,388,Night.toArgb(),16)
        text("Ваша правая",53,152,12,Color.WHITE)
        text("Ваша левая",542,152,12,Color.WHITE,false,true)
        val scope=CanvasDrawScope()
        val target=androidx.compose.ui.graphics.Canvas(canvas)
        val cell=Size(30f,75f)
        for(upper in listOf(true,false)) for(col in 0..15) {
            val id=chartNumber(col,upper)
            val x=58+30*col
            canvas.save()
            try {
                canvas.translate(x.toFloat(),if(upper) 181f else 262f)
                scope.draw(Density(1f),LayoutDirection.Ltr,target,cell) {
                    drawChartTooth(id%10,upper,chartColor(id,visible,linked))
                }
            } finally { canvas.restore() }
            text(id.toString(),x+8,if(upper) 175 else 351,13,
                if(id in visible) Color.WHITE else 0xffa8bbd9.toInt(),true)
        }
        listOf(Triple(53,mint,"Распознан"),Triple(226,gold,"Отметка"),Triple(398,NoData.toArgb(),"Нет данных")).forEach { (x,c,label) ->
            box(x,366,x+10,376,c,5)
            text(label,x+16,375,11,Color.WHITE)
        }
        canvas.restore()
    }

    fun formula(visible:Set<Int>) {
        text("Зубная формула",34,395,17,ink,true)
        box(34,410,561,438,paper,6)
        text("Челюсть",46,429,12,muted,true)
        text("Справа",159,429,12,muted,true)
        text("Слева",359,429,12,muted,true)
        for(upper in listOf(true,false)) {
            val y=if(upper) 458 else 487
            text(if(upper) "Верхняя" else "Нижняя",46,y,13,ink,true)
            text(formulaSide(visible,if(upper) 1 else 4),159,y,13)
            text(formulaSide(visible,if(upper) 2 else 3),359,y,13)
            box(34,y+8,561,y+9,paper)
        }
    }

    fun table(rows:List<ReportRow>,names:List<String>,items:List<ImageScanResult>,summaryCount:Int,first:Boolean,photoStart:Int) {
        val top=if(first) FIRST_TABLE else NEXT_TABLE
        if(first) {
            text(if(rows.isEmpty()) "Снимки" else "Отметки",34,top-16,17,ink,true)
            val count=items.sumOf { it.detections.size }
            text(if(count==0) "Нет отметок" else "Всего  $count",561,top-16,12,muted,true,true)
        }
        box(34,top,561,top+TABLE_HEADER,paper,6)
        text("Стр.",545,top+21,12,muted,true,true)
        if(rows.isEmpty()) {
            text("Ракурс",46,top+21,12,muted,true)
            text("Распознано зубов",230,top+21,12,muted,true)
            items.drop(photoStart).take(if(first) FIRST_ROWS else MORE_ROWS).forEachIndexed { k,item ->
                val i=k+photoStart
                val y=top+TABLE_HEADER+k*ROW_HEIGHT
                text(names[i],46,y+20,13)
                text(item.layout.visible.size.toString(),230,y+20,13)
                text((summaryCount+i+1).toString(),545,y+20,13,blue,true,true)
                box(34,y+29,561,y+30,paper)
            }
            return
        }
        text("Возможный зуб",46,top+21,12,muted,true)
        text("Расположение",174,top+21,12,muted,true)
        text("Ракурс",310,top+21,12,muted,true)
        text("Метка",425,top+21,12,muted,true)
        rows.forEachIndexed { i,row ->
            val y=top+TABLE_HEADER+i*ROW_HEIGHT
            text(row.tooth,46,y+20,14,if(row.tooth=="—") muted else ink,true)
            text(row.position,174,y+20,13)
            text(names[row.image],310,y+20,13)
            box(433,y+5,453,y+25,gold,10)
            text(row.zone.toString(),if(row.zone<10) 440 else 436,y+19,12,ink,true)
            text((summaryCount+row.image+1).toString(),545,y+20,13,blue,true,true)
            box(34,y+29,561,y+30,paper)
        }
    }

    fun details(item:ImageScanResult,height:Int) {
        val src=item.bitmap
        val side=maxOf(src.width,src.height)
        val b=if(side>1250) Bitmap.createScaledBitmap(src,
            (1250L*src.width/side).toInt().coerceAtLeast(1),
            (1250L*src.height/side).toInt().coerceAtLeast(1),true) else src
        val paired=item.detections.isNotEmpty()
        val slot=if(paired) 380 else 774
        val scale=minOf(slot.toFloat()/b.width,height.toFloat()/b.height)
        val w=scale*b.width
        val h=scale*b.height
        fun draw(x:Int,marked:Boolean) {
            canvas.save()
            try {
                canvas.translate(x+(slot-w)/2,101+(height-h)/2)
                paint.color=Color.WHITE
                canvas.drawBitmap(b,null,RectF(0f,0f,w,h),paint)
                if(marked) drawMarks(canvas,w,h,item.detections,minOf(1f,w/290f))
            } finally { canvas.restore() }
        }
        draw(34,false)
        if(paired) draw(428,true)
    }
}
