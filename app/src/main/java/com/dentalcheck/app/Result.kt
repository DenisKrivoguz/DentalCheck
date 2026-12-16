package com.dentalcheck.app

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.*

internal fun Bitmap.aspect() = width.toFloat() / height

private fun crop(bitmap: Bitmap, d: Detection): Bitmap {
    val size = (max((d.right-d.left)*bitmap.width, (d.bottom-d.top)*bitmap.height)*2.1f)
        .roundToInt().coerceIn(1, min(bitmap.width, bitmap.height))
    val x = ((d.left+d.right)*bitmap.width/2 - size/2).roundToInt().coerceIn(0,bitmap.width-size)
    val y = ((d.top+d.bottom)*bitmap.height/2 - size/2).roundToInt().coerceIn(0,bitmap.height-size)
    return Bitmap.createBitmap(bitmap,x,y,size,size)
}

@Composable
internal fun Result(check: ImageScanResult, back: () -> Unit, fromMap: Boolean, focused:Int, saving: Boolean, save: () -> Unit) {
    var display by rememberSaveable { mutableIntStateOf(0) }
    val marked=display!=2
    val numbers=check.numbers
    var enlarged by rememberSaveable { mutableIntStateOf(-2) }
    val photo = check.bitmap
    val items = check.detections
    Column {
        TopBar(check.layout.angle.label, back) {
            RoundAction(R.drawable.ic_expand, "Увеличить фото", { enlarged = -1 })
            RoundAction(R.drawable.ic_save, "Сохранить отчёт с разметкой", save, Blue, Color.White, !saving)
        }
        val picture:@Composable ColumnScope.()->Unit={
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (check.demo) "Пример на иллюстрации" else check.source, Modifier.weight(1f), color = Muted)
                Text(check.timestamp.date(), color = Muted, fontSize = 14.sp)
            }
            Box(Modifier.fillMaxWidth().heightIn(max = 440.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.aspectRatio(photo.aspect()).clip(RoundedCornerShape(16.dp))
                    .clickable(onClickLabel = "Увеличить фото") { enlarged = -1 }) {
                    Image(photo.asImageBitmap(), "Снимок", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    if (marked && focused!=0) {
                        val mask=remember(focused,check) {
                            val pixels=check.layout.mask.map { if(it==focused) 0x8832F5DE.toInt() else 0 }.toIntArray()
                            Bitmap.createBitmap(pixels,64,64,Bitmap.Config.ARGB_8888).asImageBitmap()
                        }
                        Image(mask,null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
                    }
                    if (display==0) Pins(items) { enlarged=it } else if (display==1) Marks(items)

                }
            }
            if(focused!=0) Text("Примерное положение зуба $focused",color=Muted)
            if (items.isNotEmpty() || focused!=0) {
                Row(Modifier.fillMaxWidth().background(Ice, RoundedCornerShape(16.dp)).padding(4.dp)) {
                    listOf("Точки", "Рамки", "Оригинал").forEachIndexed { index, text ->
                        val active = display == index
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                            .background(if (active) Color.White else Color.Transparent)
                            .clickable { display = index }.heightIn(min = 46.dp), Alignment.Center) {
                            Text(text, color = if (active) Blue else Muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
        val information:@Composable ColumnScope.()->Unit={
            if(check.layout.angle==Angle.Partial) Text("Ракурс не определён.",color=Muted)
            if(items.isNotEmpty()) {
                val review = remember(check) { check.reviewZones() }
                if (review.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().background(Ice, RoundedCornerShape(16.dp))
                        .padding(horizontal=14.dp,vertical=12.dp), horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Glyph(R.drawable.ic_focus, Blue, 24.dp)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text(reviewTitle(review), color=Ink, fontWeight=FontWeight.SemiBold, fontSize=16.sp)
                            Text("Слегка измените угол камеры.", color=Muted, fontSize=14.sp)
                        }
                    }
                }
                Text("Отмеченные зоны (${items.size})", style = Heading)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items.forEachIndexed { index, d ->
                        Column(Modifier.width(116.dp).clip(RoundedCornerShape(18.dp)).background(Color.White)
                            .clickable(onClickLabel = "Увеличить зону") { enlarged = index }.padding(9.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            val thumb = remember(check,index) { crop(photo,d) }
                            Box {
                                Image(thumb.asImageBitmap(), null, Modifier.size(98.dp).clip(RoundedCornerShape(12.dp)))
                                Box(Modifier.padding(5.dp).size(24.dp).background(Gold, androidx.compose.foundation.shape.CircleShape),
                                    Alignment.Center) { Text("${index+1}", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                            }
                            Text("Зона ${index+1}", fontWeight = FontWeight.SemiBold)
                            d.frequency?.let {
                                Text("$it кадров", fontSize=14.sp, color=if(d.seen>1) Ink else Muted,
                                    fontWeight=if(d.seen>1) FontWeight.SemiBold else FontWeight.Normal)
                            }
                            Text(check.numberLabel(index), color = Blue, fontSize = 14.sp)
                        }
                    }
                }
                if (check.pairStarts.any { it!=null } || check.numbers.any { it!=null })
                    Text("Номера зубов указаны приблизительно.", color=Muted, style=MaterialTheme.typography.bodyMedium)
            } else {
                Text("Нет отмеченных зон", style = Heading)
                Text("Это не исключает кариес. Проверьте, хорошо ли видны зубы на снимке.", color = Muted)
            }
            SafetyNote()
            if (!check.quality.isUsable) {
                Text(check.quality.advice, Modifier.fillMaxWidth().background(Color(0xFFFFF1D1),Panel).padding(16.dp))
            }
            OutlinedButton(back, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text(if(fromMap) "К проверке" else "Назад") }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            if(maxWidth>=740.dp && maxHeight>=460.dp) Row {
                Box(Modifier.weight(1.25f)) { ContentColumn(picture) }
                Box(Modifier.weight(1f)) { ContentColumn(information) }
            } else ContentColumn { picture(); information() }
        }
    }
    if (enlarged >= -1) {
        val target = enlarged
        val image = remember(check,target) { if (target < 0) photo else crop(photo, items[target]) }
        Dialog({ enlarged = -2 }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Night).safeDrawingPadding().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (target < 0) check.source else "Зона ${target+1}",
                        Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.Bold)
                    RoundAction(R.drawable.ic_close,"Закрыть",{ enlarged = -2 })
                }
                if(target>=0) Text(numbers[target]?.let { "Предположительно зуб $it" } ?: check.pairStarts[target]?.let { "Возможные номера — $it или ${it+1}" } ?: "Номер зуба не определён",color=Mint)
                if (target>=0) items[target].frequency?.let {
                    Text("Кадров с отметкой — $it", color=Color.White, fontSize=15.sp)
                }
                ZoomPhoto(image, Modifier.weight(1f).fillMaxWidth(), if (target < 0 && marked) items else emptyList())
                if (target < 0 && items.isNotEmpty()) Button({ display = if(marked) 2 else 1 }) {
                    Text(if (marked) "Скрыть отметки" else "Показать отметки")
                } else Text("Разведите пальцы, чтобы увеличить", color = Color.White)
            }
        }
    }
}

@Composable
internal fun ZoomPhoto(photo: Bitmap, modifier: Modifier, marks: List<Detection> = emptyList(), onTap: ((Float,Float)->Unit)? = null) {
    var scale by remember(photo) { mutableFloatStateOf(1f) }
    var shift by remember(photo) { mutableStateOf(Offset.Zero) }
    Box(modifier.clipToBounds(), Alignment.Center) {
        Box(Modifier.aspectRatio(photo.aspect()).pointerInput(photo) {
            detectTapGestures(onTap={ point -> onTap?.invoke(point.x/size.width,point.y/size.height) },onDoubleTap={ point ->
                scale=if(scale>1f) 1f else 2f
                shift=if(scale==1f) Offset.Zero else Offset(size.width/2f-point.x,size.height/2f-point.y)
            })
        }.pointerInput(photo) {
            detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale*zoom).coerceIn(1f, 5f)
                val dx = (scale-1)*size.width/2
                val dy = (scale-1)*size.height/2
                shift = Offset((shift.x+pan.x).coerceIn(-dx,dx),(shift.y+pan.y).coerceIn(-dy,dy))
            }
        }.graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = shift.x; translationY = shift.y
        }) {
            Image(photo.asImageBitmap(), "Увеличенный снимок", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            if (marks.isNotEmpty()) Marks(marks)
        }
    }
}
