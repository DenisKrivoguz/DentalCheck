package com.dentalcheck.app

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

private fun Detection.rect(w: Float, h: Float) = RectF(left*w, top*h, right*w, bottom*h)

// Draw in the same coordinate system as the image, both on screen and in the saved JPEG.
internal fun drawMarks(canvas: android.graphics.Canvas, w: Float, h: Float, items: List<Detection>,
                       scale: Float, numbered: Boolean = true) {
    val ink = 0xff102345.toInt()
    val gold = 0xffffd05a.toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    val boxes = items.map { it.rect(w,h) }
    val radius = minOf(11f * scale, w / 12, h / 8)
    val labels = mutableListOf<RectF>()
    boxes.forEach { rect ->
        paint.style = Paint.Style.STROKE
        for ((color, width) in listOf(ink to 3.8f, gold to 2f)) {
            paint.color = color
            paint.strokeWidth = width * scale
            canvas.drawRoundRect(rect, 5*scale, 5*scale, paint)
        }
    }
    if (!numbered) return
    boxes.forEachIndexed { index, box ->
        val r = radius
        val candidates = listOf(
            PointF(box.left+r, box.top-r), PointF(box.right-r, box.top-r),
            PointF(box.left+r, box.bottom+r), PointF(box.right-r, box.bottom+r),
            PointF(box.right+r, box.centerY()), PointF(box.left-r, box.centerY()),
            PointF(box.centerX(),box.centerY())
        ).map {
            val x = it.x.coerceIn(r+1, maxOf(r+1,w-r-1))
            val y = it.y.coerceIn(r+1, maxOf(r+1,h-r-1))
            RectF(x-r,y-r,x+r,y+r)
        }
        val label = candidates.minBy { area ->
            labels.count { RectF.intersects(area, it) } * 100 + boxes.count { RectF.intersects(area, it) }
        }
        labels.add(label)
        paint.style = Paint.Style.FILL
        paint.color = ink
        canvas.drawCircle(label.centerX(), label.centerY(),r,paint)
        paint.color = gold
        canvas.drawCircle(label.centerX(), label.centerY(),r*0.9f,paint)
        paint.color = ink
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = r * 1.15f
        canvas.drawText((index+1).toString(),label.centerX(),label.centerY()-(paint.descent()+paint.ascent())/2,paint)
    }
}

@Composable
internal fun Marks(items: List<Detection>, numbers: Boolean = true) {
    Canvas(Modifier.fillMaxSize()) {
        drawIntoCanvas { drawMarks(it.nativeCanvas, size.width, size.height, items, density, numbers) }
    }
}

internal fun saveReport(context: Context, result: ImageScanResult, document: Uri? = null): Boolean {
    val resolver = context.contentResolver
    var inserted: Uri? = null
    return try {
        val src = result.bitmap
        val unit = src.width / 360f
        val report = Bitmap.createBitmap(src.width, src.height + (62*unit).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(report)
        canvas.drawColor(0xff102345.toInt())
        canvas.drawBitmap(src, 0f,0f,null)
        drawMarks(canvas,src.width.toFloat(),src.height.toFloat(),result.detections,unit)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = unit*13 }
        val lines = listOf(if (result.demo) "DentalCheck    Пример на иллюстрации" else "DentalCheck    ${result.timestamp.date()}",
            "${result.layout.angle.label}    ${zones(result.detections.size)}",
            "Проверка по фото не заменяет осмотр стоматолога.")
        lines.forEachIndexed { i,line ->
            text.textSize = unit * if (i == 0) 13f else 11.5f
            canvas.drawText(line, 12*unit, src.height + (18+i*17)*unit, text)
        }
        val uri = document ?: run {
            check(Build.VERSION.SDK_INT >= 29)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "DentalCheck_${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DentalCheck")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)).also { inserted = it }
        }
        check(resolver.openOutputStream(uri)?.use { report.compress(Bitmap.CompressFormat.JPEG, 94, it) } == true)
        if (document == null && Build.VERSION.SDK_INT >= 29) {
            check(resolver.update(uri,ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },null,null) > 0)
        }
        true
    } catch (e: Exception) {
        inserted?.let { runCatching { resolver.delete(it,null,null) } }
        false
    }
}

@Composable
internal fun Pins(items:List<Detection>,open:(Int)->Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val w=maxWidth.value
        val h=maxHeight.value
        val points=mutableListOf<androidx.compose.ui.geometry.Offset>()
        val anchors=items.map { androidx.compose.ui.geometry.Offset(w*(it.left+it.right)/2,h*(it.top+it.bottom)/2) }
        anchors.forEach { a ->
            val dx=if(a.x<w/2) -30f else 30f
            val dy=if(a.y<h/2) -48f else 48f
            val candidates=listOf(dx to dy,-dx to dy,dx to -dy,-dx to -dy,0f to dy,0f to -dy,2*dx to 0f,-2*dx to 0f)
            points += candidates.map { (x,y) -> androidx.compose.ui.geometry.Offset(
                (a.x+x).coerceIn(18f,maxOf(18f,w-18)),(a.y+y).coerceIn(18f,maxOf(18f,h-18))) }
                .minBy { p -> points.count { (it-p).getDistance()<43f }*10 + anchors.count { (it-p).getDistance()<29f } }
        }
        Canvas(Modifier.fillMaxSize()) {
            anchors.forEachIndexed { i,a ->
                val from=a*density
                val to=points[i]*density
                drawLine(Ink,from,to,3.8f*density)
                drawLine(Gold,from,to,1.8f*density)
                drawCircle(Ink,5.5f*density,from)
                drawCircle(Gold,3.8f*density,from)
            }
        }
        points.forEachIndexed { i,p ->
            Box(Modifier.offset((p.x-21).dp,(p.y-21).dp).size(42.dp)
                .clickable(onClickLabel="Увеличить зону ${i+1}") { open(i) },Alignment.Center) {
                Box(Modifier.size(29.dp).background(Gold,CircleShape).border(2.dp,Ink,CircleShape),Alignment.Center) {
                    Text("${i+1}",color=Ink,fontWeight=FontWeight.Bold,fontSize=14.sp)
                }
            }
        }
    }
}
