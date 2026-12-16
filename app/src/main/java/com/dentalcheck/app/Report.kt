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
    val demo=items.any { it.demo }
    val pdf=PdfDocument()
    try {
        fun page(number:Int,title:String,content:Page.()->Unit) {
            val info=PdfDocument.PageInfo.Builder(WIDTH,HEIGHT,number).create()
            val sheet=pdf.startPage(info)
            try {
                Page(sheet.canvas).apply {
                    box(34,27,42,45,blue,3)
                    text("DentalCheck",51,42,16,blue,true)
                    text(if(demo) "Демонстрационная проверка" else "Предварительная проверка",561,42,12,if(demo) blue else muted,true,true)
                    text(title,34,84,25,ink,true)
                    content()
                    box(34,783,561,784,0xffd5deed.toInt())
                    text("Проверка по фото не заменяет осмотр стоматолога.",34,807,10,muted)
                    text("$number / ${items.size+1}",561,807,11,ink,true,true)
                }
            } finally { pdf.finishPage(sheet) }
        }
        page(1,if(items.all { it.layout.angle==Angle.Partial }) "Проверка по фото" else "Карта зубов") { summary(items) }
        items.forEachIndexed { index,item ->
            val title=if(item.layout.angle==Angle.Partial) "Фрагмент · без ракурса" else item.layout.angle.label
            page(index+2,title) { details(item) }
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
    fun summary(items:List<ImageScanResult>) {
        val visible=items.flatMap { it.layout.visible }.toSet()
        val linked=items.flatMap { it.numbers.filterNotNull() }.toSet()
        text("Начало проверки  ·  ${items.minOf { it.timestamp }.fullDate()}",34,108,11,muted)
        val views=items.map { it.layout.angle }
        text(views.summary(),561,108,12,blue,true,true)
        val hasPartial=Angle.Partial in views
        if(views.all { it==Angle.Partial }) {
            photo(items.first(),129,items.first().detections.isNotEmpty(),258)
            text("Ракурс не определён. Кадры проверены без привязки к номерам зубов.",34,409,11,muted)
        } else {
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
        text("Номера постоянных зубов приблизительны. Серый цвет означает, что данных нет.",34,409,11,muted)
        }
        text("Снимки и отметки",34,442,18,ink,true)
        text("Ракурс",47,467,11,muted,true)
        text("Источник",176,467,11,muted,true)
        text("Зоны",360,467,11,muted,true)
        text("Страница",548,467,11,muted,true,true)
        val rows=if(hasPartial) views else standardAngles
        val step=minOf(30,160/rows.size)
        rows.forEachIndexed { i,angle ->
            val idx=if(hasPartial) i else items.indexOfFirst { it.layout.angle==angle }
            val check=items.getOrNull(idx)
            val y=486+i*step
            if(i%2==0) box(34,y-13,561,y+step-15,paper,5)
            text(if(angle==Angle.Partial) "Без ракурса" else angle.label,47,y,12,ink,true)
            text(check?.source ?: "Нет снимка",176,y,12,if(check==null) muted else ink)
            text(check?.let { zones(it.detections.size) } ?: "—",360,y)
            text(if(idx<0) "—" else (idx+2).toString(),548,y,12,blue,true,true)
        }
        text("Как читать отчёт",34,645,17,ink,true)
        text("На зеркальном снимке правая и левая стороны могут поменяться местами.",34,670)
        text("Нумерация рассчитана на постоянные зубы.",34,690)
        text("Одна зона может быть видна на нескольких снимках. Номера зон на каждой",34,717)
        text("странице начинаются с единицы.",34,735)
        text("Отсутствие отметок не исключает кариес.",34,762,12,ink,true)
    }

    private fun photo(item:ImageScanResult,top:Int,marked:Boolean,height:Int=206) {
        val original=item.bitmap
        val ratioLimit=1250f/maxOf(original.width,original.height)
        val b=if(ratioLimit<1f) Bitmap.createScaledBitmap(original,
            (original.width*ratioLimit).toInt().coerceAtLeast(1),
            (original.height*ratioLimit).toInt().coerceAtLeast(1),true) else original
        val ratio=minOf(527f/b.width,height.toFloat()/b.height)
        val w=ratio*b.width
        val h=ratio*b.height
        box(34,top,561,top+height,paper,8)
        canvas.save()
        canvas.translate((WIDTH-w)/2,top+(height-h)/2)
        paint.color=Color.WHITE
        canvas.drawBitmap(b,null,RectF(0f,0f,w,h),paint)
        if(marked) drawMarks(canvas,w,h,item.detections,minOf(.84f,w/290f))
        canvas.restore()
    }
    fun details(item:ImageScanResult) {
        text("${item.source}  ·  ${item.timestamp.fullDate()}",34,106,11,muted)
        text("Исходный кадр",34,133,13,ink,true)
        if(item.pairStarts.any { it!=null })
            text("Для одной зоны возможны два номера",561,133,10,blue,true,true)
        if(item.detections.isEmpty()) {
            photo(item,143,false,400)
            text("На этом снимке нет отметок",34,575,15,ink,true)
            text("Это не исключает кариес. Качество снимка и ракурс влияют на результат.",34,598,12,muted)
            val ids=item.layout.visible.sorted()
            text("Предполагаемые номера зубов",34,637,13,ink,true)
            if(ids.isEmpty()) text("Номера не определены",34,663,12,muted)
            ids.chunked(16).forEachIndexed { row,chunk ->
                chunk.forEachIndexed { col,number ->
                    val x=34+33*col
                    val y=650+row*28
                    box(x,y,x+29,y+24,paper,6)
                    text(number.toString(),x+8,y+16,11,blue,true)
                }
            }
        } else {
            photo(item,143,false)
            val review=item.reviewZones()
            text("Снимок с отметками",34,374,13,ink,true)
            if (review.isNotEmpty()) text(reviewTitle(review),164,374,10,blue,true)
            text(zones(item.detections.size),561,374,12,blue,true,true)
            photo(item,384,true)
        }
        item.detections.forEachIndexed { index,box ->
            val x=34+index%2*270
            val y=610+index/2*18
            val tooth=item.numberLabel(index).lowercase()
            val frequency=box.frequency?.let { " · $it кадров" }.orEmpty()
            text("Зона ${index+1} · $tooth$frequency",x,y,11,ink)
        }
        if(item.detections.any { it.compared>1 })
            text("Повторная отметка на нескольких кадрах не подтверждает диагноз.",34,735,11,muted)
        if(!item.quality.isUsable) text(item.quality.advice,34,760,10,muted)
    }
}
