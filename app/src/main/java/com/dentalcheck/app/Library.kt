package com.dentalcheck.app

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.io.File

internal class Library(private val app:Application,private val scope:CoroutineScope) {
    private val store=ArchiveStore(File(app.noBackupFilesDir,"visits"))
    var index by mutableStateOf(ArchiveIndex(emptyList(),emptyList()))
    var opened by mutableStateOf<SavedVisit?>(null)
    var archived by mutableStateOf<List<ImageScanResult>>(emptyList())
    var savedDraft by mutableStateOf<String?>(null)
    var operation by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var comparison by mutableStateOf<List<ImageScanResult>>(emptyList())

    init {
        scope.launch {
            try { index=withContext(Dispatchers.IO) { store.list() } }
            catch(e:Exception) {
                if(e is CancellationException) throw e
                error="Не удалось загрузить список проверок."
            }
        }
    }

    private fun <T> run(label:String,work:()->T,done:(T)->Unit) {
        if(operation!=null) return
        operation=label
        scope.launch {
            try { done(withContext(Dispatchers.IO) { work() }) }
            catch(e:Exception) {
                if(e is CancellationException) throw e
                error="Не удалось завершить операцию. Проверьте доступ к файлу и свободное место."
            } finally { operation=null }
        }
    }

    private fun notifyUser(message:String)=Toast.makeText(app,message,Toast.LENGTH_SHORT).show()

    fun save(items:List<ImageScanResult>) {
        if(savedDraft!=null || opened!=null || items.isEmpty() || items.any { it.demo }) return
        run("Сохраняем проверку…",{ store.store(items) }) { visit ->
            savedDraft=visit.id
            index=index.copy(visits=listOf(visit)+index.visits)
            notifyUser("Проверка сохранена на устройстве")
        }
    }

    fun open(visit:SavedVisit,session:ScanSession) {
        run("Открываем проверку…",{ visit.frames.indices.map { store.restore(visit,it) } }) {
            archived=it
            opened=visit
            session.mapFocus.intValue=0
            session.screen=Screen.Map
        }
    }

    fun leaveVisit() {
        archived=emptyList()
        opened=null
    }

    fun remove(id:String,session:ScanSession) {
        val keys=index.visits.find { it.id==id }?.frames?.map { it.timestamp to it.angle }.orEmpty()
        run("Удаляем проверку…",{ store.delete(id) }) {
            if(savedDraft==id) {
                savedDraft=null
                session.shots.clear()
                session.mapFocus.intValue=0
            }
            session.history.removeAll { (it.timestamp to it.layout.angle) in keys }
            index=ArchiveIndex(index.visits.filterNot { it.id==id },index.damaged-id)
            comparison=emptyList()
            notifyUser("Проверка удалена")
        }
    }

    var preview by mutableStateOf<ReportPreview?>(null)
        private set

    fun openReport(items:List<ImageScanResult>,session:ScanSession) {
        if(items.isEmpty() || preview!=null) return
        run("Готовим PDF…",{
            val file=File.createTempFile("report-", ".pdf", app.cacheDir)
            try {
                file.outputStream().use { writePdf(items,it) }
                val prefix=if(items.any { it.demo }) "DentalCheck-Demo" else "DentalCheck"
                ReportPreview(file,"$prefix-${items.first().timestamp}.pdf")
            } catch(e:Exception) {
                file.delete()
                throw e
            }
        }) {
            preview=it
            session.screen=Screen.Report
        }
    }

    fun closeReport() {
        preview?.file?.delete()
        preview=null
    }

    fun export(uri:Uri,report:ReportPreview) {
        run("Сохраняем PDF…",{
            report.file.inputStream().use { input ->
                checkNotNull(app.contentResolver.openOutputStream(uri,"wt")).use { input.copyTo(it) }
            }
        }) { notifyUser("PDF сохранён") }
    }

    fun pick(visit:SavedVisit,index:Int,slot:Int) {
        run("Открываем снимок…",{ store.restore(visit,index) }) { replace(it,slot) }
    }

    fun replace(item:ImageScanResult,slot:Int) {
        val updated=comparison.toMutableList()
        if(slot<updated.size) updated[slot]=item else updated.add(item)
        comparison=updated
    }
}
