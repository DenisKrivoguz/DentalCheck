package com.dentalcheck.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*



@Composable
internal fun Overview(session:ScanSession,back:()->Unit,camera:()->Unit,gallery:()->Unit,video:()->Unit) {
    val items=session.displayed
    val library=session.library
    val archived=library.opened!=null
    val demo=items.any { it.demo }
    val observed=items.flatMap { it.layout.visible }.toSet()
    val linked=items.flatMap { it.numbers.filterNotNull() }.toSet()
    val partial=items.filter { it.layout.angle==Angle.Partial }
    val onlyFragments=partial.isNotEmpty() && partial.size==items.size
    var selected by session.mapFocus
    val filtered=items.filter { selected in it.layout.visible }
    val focus=selected.takeIf { filtered.isNotEmpty() } ?: 0
    val summary: @Composable ColumnScope.()->Unit={
        if(onlyFragments) {
            val first=partial.first()
            Box(Modifier.fillMaxWidth().clip(Panel).background(Night)
                .clickable(onClickLabel="Открыть снимок") { session.show(first,viaMap=true) },
                contentAlignment=Alignment.Center) {
                Box(Modifier.heightIn(max=300.dp).aspectRatio(first.bitmap.aspect())) {
                    Image(first.bitmap.asImageBitmap(),"Проверенный участок",Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
                    Pins(first.detections) { session.show(first,viaMap=true) }
                }
            }
            Text("Фрагмент",style=Heading)
            Text("Определить ракурс не удалось. Отметки доступны на фото.",color=Muted)
        } else Column(Modifier.fillMaxWidth().background(Night,Panel).padding(14.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("Ваша правая",color=Color.White,fontSize=13.sp)
                Text("Ваша левая",color=Color.White,fontSize=13.sp)
            }
            DentalChart(observed,linked,focus) { selected=if(it==focus) 0 else it }
            Row(horizontalArrangement=Arrangement.spacedBy(13.dp)) {
                listOf(Mint to "Распознан",Gold to "Отметка",NoData to "Нет данных").forEach { (color,label) ->
                    Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).background(color,androidx.compose.foundation.shape.CircleShape))
                        Spacer(Modifier.width(5.dp))
                        Text(label,fontSize=12.sp,lineHeight=15.sp,color=Color.White)
                    }
                }
            }
        }
        VisitActions(session,items)
        if(focus!=0) Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Зуб $focus",fontWeight=FontWeight.Bold)
                Text(filtered.map { it.layout.angle.label }.distinct().joinToString(" · "),fontSize=13.sp,color=Muted)
            }
            TextButton({ selected=0 }) { Text("Показать все") }
        }
        if(!onlyFragments) Text(if(observed.isEmpty()) "Номера зубов не определены." else
            "Нажмите на зуб, чтобы увидеть его снимки.",
            color=Muted,fontSize=14.sp,lineHeight=19.sp)
    }
    val details: @Composable ColumnScope.()->Unit={
        Text(when { focus!=0 -> "Снимки зуба $focus"; partial.isNotEmpty() -> "Снимки проверки"; else -> "Снимки по ракурсам" },style=Heading)
        Column(Modifier.fillMaxWidth().background(Color.White,Panel).padding(horizontal=14.dp)) {
            for(check in if(focus==0) items else filtered) {
                Row(Modifier.fillMaxWidth().clickable { session.show(check,viaMap=true) }.padding(vertical=11.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Image(check.bitmap.asImageBitmap(),null,Modifier.size(74.dp,56.dp).clip(RoundedCornerShape(12.dp)),
                        contentScale=ContentScale.Crop)
                    Column(Modifier.weight(1f)) {
                        Text(frameName(items.map { it.layout.angle },items.indexOf(check)),fontWeight=FontWeight.Bold)
                        Text(zones(check.detections.size),color=Muted,fontSize=14.sp)
                        if(check.layout.angle==Angle.Partial) Text("Без ракурса",color=Muted,fontSize=12.sp,lineHeight=16.sp)
                        else if(check.detections.isNotEmpty() && check.numbers.all { it==null } && check.pairStarts.all { it==null })
                            Text("Номер не определён",color=Muted,fontSize=12.sp,lineHeight=16.sp)
                    }
                    Glyph(R.drawable.ic_right,size=18.dp)
                }
                if(check.pairStarts.any { it!=null } || check.numbers.any { it!=null }) {
                    HorizontalDivider(color=Ice)
                    Column(Modifier.fillMaxWidth().clickable { session.show(check,viaMap=true) }
                        .padding(vertical=10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                        Text("Возможные номера зубов",color=Muted,fontSize=14.sp)
                        check.detections.indices.forEach { i ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                Box(Modifier.size(24.dp).background(Gold, androidx.compose.foundation.shape.CircleShape),
                                    contentAlignment=Alignment.Center) {
                                    Text("${i+1}",fontWeight=FontWeight.Bold,color=Ink,fontSize=13.sp)
                                }
                                Text("Зона ${i+1}",Modifier.weight(1f).padding(start=8.dp),fontSize=15.sp)
                                Text(check.numberLabel(i),color=if(check.numbers[i]!=null || check.pairStarts[i]!=null) Blue else Muted,
                                    fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        if(!demo && !archived) {
        if(focus==0 && items.size<MAX_VISIT) {
            if(partial.isNotEmpty()) Text("В одной проверке можно сохранить до трёх фрагментов без ракурса.",color=Muted,fontSize=14.sp,lineHeight=19.sp)
            Button(camera,Modifier.fillMaxWidth().heightIn(min=52.dp)) {
                Text("Продолжить сканирование")
            }
        }
        Text("Добавить к проверке",fontWeight=FontWeight.Medium,fontSize=15.sp)
        ImportActions(gallery,video)
        } else if(demo) Text("Пример на иллюстрации",color=Muted)
        else Text("Сохранено ${library.opened?.created?.fullDate().orEmpty()}",color=Muted)
        SafetyNote()
    }
    Column {
        TopBar(when { archived -> "Из архива"; onlyFragments -> "Проверка"; else -> "Карта зубов" },back) {
            PdfAction(session,items)
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            if(maxWidth>=740.dp && maxHeight>=460.dp) Row {
                Box(Modifier.weight(1f)) { ContentColumn(summary) }
                Box(Modifier.weight(1f)) { ContentColumn(details) }
            } else ContentColumn { summary();details() }
        }
    }
}

@Composable
private fun DentalChart(visible:Set<Int>,marked:Set<Int>,focus:Int,onTap:(Int)->Unit) {
    // Anatomical right appears at viewer left. Each column has separate semantics and hit testing.
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        for(upper in listOf(true,false)) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            for(i in 0..15) {
                val id=chartNumber(i,upper)
                val n=id%10
                val seen=id in visible
                val color=chartColor(id,visible,marked)
                Column(Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                    .background(if(focus==id) Blue else Color.Transparent)
                    .clickable(enabled=seen,onClickLabel="Снимки зуба $id") { onTap(id) },
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    val number:@Composable ()->Unit={
                        androidx.compose.foundation.text.BasicText(id.toString(),Modifier.padding(vertical=3.dp),
                            style=androidx.compose.ui.text.TextStyle(color=if(seen) Color.White else Color(0xFFA8BBD9),fontWeight=FontWeight.Medium),
                            maxLines=1,autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(8.sp,14.sp))
                    }
                    if(upper) number()
                    Canvas(Modifier.fillMaxWidth().aspectRatio(.40f)) {
                        drawChartTooth(n,upper,color)
                    }
                    if(!upper) number()
                }
            }
        }
    }
}
