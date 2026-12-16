package com.dentalcheck.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
internal fun PdfAction(session:ScanSession,items:List<ImageScanResult>) {
    val launcher=rememberLauncherForActivityResult(CreateDocument("application/pdf")) { uri ->
        if(uri!=null && items.isNotEmpty()) session.library.export(uri,items)
    }
    Button({
        val name=if(items.any { it.demo }) "DentalCheck-Demo" else "DentalCheck"
        runCatching { launcher.launch("$name-${items.first().timestamp}.pdf") }
            .onFailure { session.failure="Не удалось открыть выбор папки." }
    },contentPadding=PaddingValues(horizontal=15.dp),modifier=Modifier.heightIn(min=46.dp)) {
        Glyph(R.drawable.ic_save,Color.White,18.dp,"Экспорт проверки в PDF")
        Spacer(Modifier.width(6.dp))
        Text("PDF",fontWeight=FontWeight.Bold)
    }
}

@Composable
internal fun VisitActions(session:ScanSession,items:List<ImageScanResult>) {
    if(items.isEmpty() || items.any { it.demo }) return
    val library=session.library
    val saved=library.opened!=null || library.savedDraft!=null
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        if(library.opened==null) Button({ library.save(items) },
            Modifier.weight(1f).heightIn(min=50.dp),enabled=!saved,contentPadding=PaddingValues(8.dp)) {
            if(saved) Glyph(R.drawable.ic_tick,Muted,17.dp)
            Text(if(saved) "В архиве" else "Сохранить",fontWeight=FontWeight.Bold)
        }
        OutlinedButton({
            library.comparison=items.take(2)
            session.screen=Screen.Compare
        },Modifier.weight(1f).heightIn(min=50.dp),contentPadding=PaddingValues(8.dp)) {
            Text("Сравнить",fontWeight=FontWeight.Bold)
        }
    }
}

@Composable
internal fun History(session:ScanSession,back:()->Unit) {
    val library=session.library
    val index=library.index
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column {
        TopBar("История",back)
        Row(Modifier.padding(horizontal=18.dp).background(Ice,Panel).padding(4.dp)) {
            listOf("Архив","Недавние").forEachIndexed { i,title ->
                val active=tab==i
                Box(Modifier.weight(1f).clip(Panel).background(if(active) Color.White else Color.Transparent)
                    .clickable { tab=i }.heightIn(min=46.dp),Alignment.Center) {
                    Text(title,color=if(active) Blue else Muted,fontWeight=FontWeight.Bold)
                }
            }
        }
        if(tab==1) {
            ContentColumn {
                Spacer(Modifier.height(2.dp))
                Text("Чтобы оставить снимки в архиве, нажмите «Сохранить» на карте.",color=Muted)
                if(session.history.isEmpty()) Text("В этом сеансе пока нет снимков.")
                session.history.forEach { check ->
                    CheckRow(check,check.layout.angle.label) { session.show(check,viaHistory=true) }
                }
            }
        } else LazyColumn(Modifier.fillMaxWidth(),contentPadding=PaddingValues(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            item {
                Text("При удалении приложения архив исчезнет.",
                    color=Muted,fontSize=14.sp,lineHeight=19.sp)
            }
            if(index.visits.isEmpty() && index.damaged.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical=28.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Glyph(R.drawable.ic_history,Blue,48.dp)
                    Text("Архив пока пуст",style=Heading)
                    Text("Откройте карту зубов и нажмите «Сохранить». Демо-снимки в архив не попадают.",color=Muted)
                    if(session.shots.isNotEmpty() && session.shots.none { it.demo })
                        Button({ session.screen=Screen.Map }) { Text("Открыть карту") }
                    else Button(back) { Text("На главную") }
                }
            }
            items(index.visits,key={ it.id }) { visit ->
                Column(Modifier.fillMaxWidth().clip(Panel).background(Color.White)
                    .clickable(onClickLabel="Открыть проверку") { library.open(visit,session) }
                    .padding(start=14.dp,end=10.dp,top=10.dp,bottom=15.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(visit.created.fullDate(),fontWeight=FontWeight.Bold,fontSize=16.sp)
                            Text("${visit.angles.summary()} · ${zones(visit.frames.sumOf { it.boxes.size })}",
                                color=Muted,fontSize=14.sp)
                        }
                        RoundAction(R.drawable.ic_delete,"Удалить проверку",{ deleting=visit.id },Paper,Muted)
                    }
                    Spacer(Modifier.height(12.dp))
                    if(visit.angles.any { it!=Angle.Partial }) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        standardAngles.forEach { angle ->
                            val found=angle in visit.angles
                            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                                Box(Modifier.fillMaxWidth().height(5.dp).background(if(found) Blue else Ice,Panel))
                                Spacer(Modifier.height(5.dp))
                                androidx.compose.foundation.text.BasicText(angle.label,maxLines=1,
                                    style=androidx.compose.ui.text.TextStyle(color=if(found) Blue else Muted),
                                    autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(8.sp,13.sp))
                            }
                        }
                    }
                }
            }
            items(index.damaged) { id ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Повреждённая запись",Modifier.weight(1f))
                    TextButton({ deleting=id }) { Text("Удалить") }
                }
            }
        }
    }
    deleting?.let { id ->
        AlertDialog({ deleting=null },title={ Text("Удалить проверку?") },
            text={ Text("Снимки и отметки этой проверки исчезнут из архива. Исходные файлы в галерее и экспортированные отчёты останутся.") },
            confirmButton={ TextButton({ deleting=null; library.remove(id,session) }) { Text("Удалить",color=Color(0xFFAB2338)) } },
            dismissButton={ TextButton({ deleting=null }) { Text("Отмена") } })
    }
}

@Composable
internal fun Comparison(session:ScanSession,back:()->Unit) {
    val lib=session.library
    val pair=lib.comparison
    var slot by rememberSaveable { mutableIntStateOf(-1) }
    var marked by rememberSaveable { mutableStateOf(false) }
    val pane:@Composable (Int,Modifier)->Unit={ index,modifier ->
        val check=pair.getOrNull(index)
        Column(modifier.clip(Panel).background(Night)) {
            Row(Modifier.fillMaxWidth().clickable { slot=index }.padding(14.dp,8.dp).heightIn(min=42.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(check?.layout?.angle?.label ?: "Второй снимок",fontWeight=FontWeight.Bold,color=Color.White)
                    check?.let { Text(it.timestamp.fullDate(),fontSize=13.sp,lineHeight=16.sp,color=Color(0xFFCDDBED)) }
                }
                Text(if(check==null) "Открыть" else "Сменить",color=Mint,fontSize=14.sp)
            }
            if(check!=null) key(check) {
                ZoomPhoto(check.bitmap,Modifier.weight(1f).fillMaxWidth().padding(bottom=8.dp),
                    if(marked) check.detections else emptyList())
            } else Box(Modifier.fillMaxSize().padding(18.dp),Alignment.Center) {
                Text("Для сравнения откройте второй снимок из архива или этой проверки.",color=Color.White)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Сравнение",back) {
            TextButton({ marked=!marked }) { Text(if(marked) "Оригиналы" else "Рамки") }
        }
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal=12.dp)) {
            if(maxWidth>maxHeight || maxWidth>=720.dp)
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    pane(0,Modifier.weight(1f).fillMaxHeight());pane(1,Modifier.weight(1f).fillMaxHeight())
                }
            else Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                pane(0,Modifier.weight(1f).fillMaxWidth());pane(1,Modifier.weight(1f).fillMaxWidth())
            }
        }
        Text("Коснитесь снимка дважды, чтобы увеличить его. Сравнивайте снимки одного человека.",
            Modifier.padding(16.dp,10.dp),fontSize=13.sp,lineHeight=17.sp,color=Muted)
    }
    if(slot>=0) {
        val other=pair.getOrNull(1-slot)
        val current=pair.getOrNull(slot)
        fun available(time:Long,angle:Angle)=listOfNotNull(current,other).none { it.timestamp==time && it.layout.angle==angle }
        val choices=session.displayed.filter { available(it.timestamp,it.layout.angle) }
        val saved=lib.index.visits.filter { it.id!=(lib.opened?.id ?: lib.savedDraft) }
        AlertDialog({slot=-1},title={Text("Открыть снимок")},confirmButton={TextButton({slot=-1}) { Text("Закрыть") }},
            text={
                LazyColumn(Modifier.heightIn(max=450.dp)) {
                    if(choices.isEmpty() && saved.isEmpty()) item { Text("Других снимков пока нет. Сохраните ещё одну проверку на карте.") }
                    if(choices.isNotEmpty()) item { Text("Эта проверка",color=Muted) }
                    items(choices) { item ->
                        TextButton({ lib.replace(item,slot);slot=-1 },Modifier.fillMaxWidth()) { Text(item.layout.angle.label) }
                    }
                    items(saved) { visit ->
                        Text(visit.created.fullDate(),color=Muted)
                        visit.frames.forEachIndexed { i,frame ->
                            if(available(frame.timestamp,frame.angle))
                                TextButton({ lib.pick(visit,i,slot);slot=-1 },Modifier.fillMaxWidth()) { Text(frame.angle.label) }
                        }
                    }
                }
            })
    }
}
