package com.dentalcheck.app

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal class ReportPreview(val file:File, val name:String) {
    fun page(index:Int):Pair<Bitmap,Int> {
        ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                pdf.openPage(index).use { page ->
                    val scale=2000f/maxOf(page.width,page.height)
                    val bitmap=Bitmap.createBitmap((page.width*scale).toInt(),(page.height*scale).toInt(),Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmap to pdf.pageCount
                }
            }
        }
    }
}

@Composable
internal fun ReportScreen(session:ScanSession,preview:ReportPreview,back:()->Unit) {
    val library=session.library
    val images=session.displayed
    val sheets=remember(preview) { reportPages(images.map { it.numbers },images.map { it.pairStarts }) }
    var index by rememberSaveable(preview.name) { mutableIntStateOf(0) }
    val launcher=rememberLauncherForActivityResult(CreateDocument("application/pdf")) { uri ->
        if(uri!=null) library.export(uri,preview)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Отчёт",back) {
            Button({
                runCatching { launcher.launch(preview.name) }.onFailure { session.failure="Не удалось выбрать папку." }
            },contentPadding=PaddingValues(horizontal=14.dp)) {
                Glyph(R.drawable.ic_save,Color.White,18.dp)
                Spacer(Modifier.width(6.dp))
                Text("Сохранить PDF",fontWeight=FontWeight.Bold)
            }
        }
        var count by remember(preview) { mutableIntStateOf(0) }
        Box(Modifier.fillMaxWidth().weight(1f).background(Ice).padding(8.dp),Alignment.Center) {
            key(preview,index) {
                var image by remember { mutableStateOf<Bitmap?>(null) }
                var failed by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    try {
                        val page=withContext(Dispatchers.IO) { preview.page(index) }
                        count=page.second
                        image=page.first
                    } catch(e:Exception) {
                        if(e is CancellationException) throw e
                        failed=true
                    }
                }
                val current=image
                if(current!=null) ZoomPhoto(current,Modifier.fillMaxSize()) { x,y ->
                    photoPageAt(sheets,index,x*595f,y*842f,images.size)?.let { index=it }
                }
                else if(failed) Text("Не удалось открыть страницу")
                else CircularProgressIndicator()
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp),horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically) {
            TextButton({index--},enabled=index>0) { Text("Назад") }
            if(count>0) TextButton({index=0},enabled=index!=0) {
                Text(if(index==0) "1 / $count" else "Карта  ·  ${index+1} / $count",fontWeight=FontWeight.Bold)
            }
            TextButton({index++},enabled=index+1<count) { Text("Далее") }
        }
    }
}
