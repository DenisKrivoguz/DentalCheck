package com.dentalcheck.app

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    private val session by viewModels<ScanSession>()
    private var allowed by mutableStateOf(false)

    override fun onResume() {
        super.onResume()
        allowed = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val camera = session.screen == Screen.Live
            val dark = camera && allowed
            DisposableEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0x55000000)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
                onDispose { }
            }
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, surface = Color.White,
                onSurface = Ink, background = Paper, onBackground = Ink, surfaceContainerHigh = Color.White)) {
                Surface(Modifier.fillMaxSize(), color = if (dark) Night else Paper, contentColor = Ink) {
                    Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = when { dark -> 1800.dp; session.screen in listOf(Screen.Map,Screen.Result,Screen.Compare,Screen.Report) -> 1120.dp; else -> 600.dp }).fillMaxSize()) {
                            DentalCheck(session, allowed) { allowed = it }
                        }
                    }
                }
            }
        }
    }
}

internal enum class Screen { Home, Live, Result, History, Map, Compare, Report }
internal enum class Sheet { Settings, Tips }
internal enum class Mode(val title: String, val threshold: Float, val description: String) {
    Strict("Строгий", 0.70f, "Меньше отметок"),
    Normal("Обычный", 0.60f, "По умолчанию"),
    Sensitive("Мягкий", 0.45f, "Больше отметок, возможны лишние")
}

internal data class ImageScanResult(
    val bitmap: Bitmap,
    val detections: List<Detection>,
    val source: String,
    val maxConfidence: Float,
    val mode: Mode,
    val quality: ImageQuality,
    val layout: LayoutPrediction,
    val timestamp: Long = System.currentTimeMillis(),
    val threshold: Float = mode.threshold,
    val models: String = if(layout.angle==Angle.Partial) "$MODEL_PAIR · 640 + 320" else MODEL_PAIR,
    val origin: String = if(layout.angle==Angle.Partial) "Без привязки" else NUMBER_ORIGIN,
    val numbers: List<Int?> = detections.map { layout.tooth(it) },
    val pairStarts: List<Int?> = List(detections.size){ null }
) {
    fun numberLabel(i:Int):String = numbers[i]?.let { "Зуб $it?" }
        ?: pairStarts[i]?.let { "$it или ${it+1}" } ?: "Без номера"
    val demo get() = source.startsWith("Имитация")
}

internal data class ImageQuality(
    val brightness: Float,
    val contrast: Float,
    val status: String,
    val advice: String,
    val isUsable: Boolean
)

internal class ScanSession(app: Application) : AndroidViewModel(app) {
    var screen by mutableStateOf(Screen.Home)
    var mode by mutableStateOf(Mode.Normal)
    var sheet by mutableStateOf<Sheet?>(null)
    var busy by mutableStateOf(false)
    var failure by mutableStateOf<String?>(null)
    var result by mutableStateOf<ImageScanResult?>(null)
    var sound by mutableStateOf(true)
    var fromHistory = false
    var fromMap = false
    var progress by mutableStateOf<Progress?>(null)
    var stream = StreamScan(true)
        private set
    var runId by mutableIntStateOf(0)
    val mapFocus=mutableIntStateOf(0)
    val shots = mutableStateListOf<ImageScanResult>()
    val angles get()=shots.map { it.layout.angle }
    val library=Library(app,viewModelScope)
    val updates = Updates(app, viewModelScope).apply { checkNow(manual = false) }
    var example by mutableStateOf<ImageScanResult?>(null)
    val displayed get()=example?.let { listOf(it) }
        ?: if(library.opened!=null) library.archived else shots.sortedBy { it.layout.angle.ordinal }
    val history = mutableStateListOf<ImageScanResult>()
    private val detector = lazy { CariesDetector(app) }
    val layout = lazy { LayoutDetector(app) }
    private var job: Job? = null

    fun stop() {
        runId++
        job?.cancel()
        busy=false
        progress=null
        if(screen != Screen.Live) stream = StreamScan(true)
    }

    private suspend fun analyze(item:Candidate,chosen:Mode,
        neighbours:suspend () -> List<Frame>):ImageScanResult {
        val main=detector.value.analyzeShot(item.photo,chosen.threshold,item.layout.angle)
        val nearby=neighbours()
        val alternate=if(main.detections.isEmpty() && nearby.size==2)
            detector.value.alternateReference(item,nearby,chosen.threshold,layout.value) else null
        val reference=alternate?.first ?: item
        val analysis=alternate?.second ?: detector.value.checkNeighbours(item,main,nearby)
        return layout.value.assign(ImageScanResult(reference.photo,analysis.detections,reference.source,
            analysis.maxConfidence,chosen,assessImageQuality(reference.photo),reference.layout))
    }

    private fun record(check:ImageScanResult, keepView:Boolean=false) {
        if(check.layout.angle==Angle.Partial) {
            val parts=shots.filter { it.layout.angle==Angle.Partial }
            if(parts.size>=MAX_FRAGMENTS) return
        } else if (!keepView) shots.removeAll { it.layout.angle==check.layout.angle }
        shots.add(check)
        library.savedDraft=null
        if(check.demo) return
        history.add(0,check)
        val budget=minOf(Runtime.getRuntime().maxMemory()/4,96L*1024*1024)
        while(history.size>1 && (history.size>20 || history.sumOf { it.bitmap.byteCount.toLong() }>budget))
            history.removeAt(history.lastIndex)
    }

    fun show(check:ImageScanResult, viaMap:Boolean=false, viaHistory:Boolean=false) {
        result=check
        fromMap=viaMap
        fromHistory=viaHistory
        screen=Screen.Result
    }

    fun files(source: Source, append:Boolean=false) {
        if(busy) return
        mapFocus.intValue=0
        busy=true
        val chosen=mode
        val previous=if(append) shots.toList() else emptyList()
        val existing=previous.filter { it.layout.angle==Angle.Partial }
        val token=++runId
        job=viewModelScope.launch {
            try {
                val checks=withContext(Dispatchers.IO) {
                    val picks=inspectFiles(getApplication(),source,layout.value,previous) {
                        if(runId==token) progress=it
                    }
                    val signatures=existing.map { estimateFrame(it.bitmap).samples }
                    var capacity=MAX_FRAGMENTS-existing.size
                    val selected = picks.filter { item ->
                        if(item.layout.angle!=Angle.Partial) true
                        else if(capacity<=0) false
                        else {
                            val sig=estimateFrame(item.photo).samples
                            val fresh=signatures.none { nearDuplicate(it,sig) }
                            if(fresh) capacity--
                            fresh
                        }
                    }
                    val reader = if (selected.any { it.neighbourIndices.isNotEmpty() })
                        ReplaySource(getApplication(),source) else null
                    reader.use { replay ->
                        val ready = try {
                            replay?.open() != null
                        } catch (e:Exception) {
                            if (e is CancellationException) throw e
                            false
                        }
                        selected.mapIndexed { i,item ->
                            ensureActive()
                            if (source is Source.Video && runId==token)
                                progress=Progress(i,selected.size,selected.size,item.photo.progressThumb(),
                                    progress?.coverage,reviewing=true)
                            analyze(item,chosen) {
                                if (!ready || replay == null) emptyList() else
                                    item.neighbourIndices.distinct().mapNotNull { index ->
                                        ensureActive()
                                        try { replay.read(index,layout.value) }
                                        catch (e:Exception) {
                                            if (e is CancellationException) throw e
                                            null
                                        }
                                    }
                            }
                        }
                    }
                }
                if(token!=runId) return@launch
                if(checks.isEmpty()) {
                    failure=when {
                        append && source is Source.Video -> "Новых участков на видео не найдено."
                        existing.size>=MAX_FRAGMENTS -> "В проверке уже три фрагмента. Для другого участка начните новую проверку."
                        existing.isNotEmpty() -> "Новых подходящих кадров нет. Снимите другой участок при хорошем освещении."
                        else -> "Не удалось проверить снимок. Покажите зубы в центре кадра, проверьте свет и резкость."
                    }
                } else {
                    if(!append) shots.clear()
                    checks.forEach { record(it,keepView=source is Source.Video) }
                    screen=Screen.Map
                }
            } catch(e:Exception) {
                if(e is CancellationException) throw e
                Log.e("DentalCheck","Files",e)
                failure="Не удалось обработать файлы. Проверьте формат и повторите."
            } finally { if(token==runId) { busy=false;progress=null } }
        }
    }

    fun beginStream() {
        stream=StreamScan(true,shots.toList())
        screen=Screen.Live
    }

    fun discardStream() { stream=StreamScan(true) }

    fun finishStream() {
        if(busy || screen!=Screen.Live || !stream.hasFrames) return
        val bursts=stream.bursts()
        val coverage=stream.coverage
        val current=shots.toList()
        val chosen=mode
        val token=++runId
        busy=true
        job=viewModelScope.launch {
            try {
                val checks=withContext(Dispatchers.Default) {
                    val prior=current.filter { it.layout.angle==Angle.Partial }
                        .map { estimateFrame(it.bitmap).samples }
                    var capacity=MAX_FRAGMENTS-prior.size
                    bursts.mapIndexedNotNull { i,burst ->
                        ensureActive()
                        val item=burst.item
                        if(item.layout.angle==Angle.Partial) {
                            val sig=estimateFrame(item.photo).samples
                            if(capacity<=0 || prior.any { nearDuplicate(it,sig) }) return@mapIndexedNotNull null
                            capacity--
                        }
                        if(token==runId) progress=Progress(i,bursts.size,bursts.size,
                            item.photo.progressThumb(),coverage,reviewing=true)
                        analyze(item,chosen) { burst.neighbours }
                    }
                }
                if(token!=runId) return@launch
                checks.forEach { record(it,keepView=true) }
                discardStream()
                screen=Screen.Map
            } catch(e:Exception) {
                if(e is CancellationException) throw e
                Log.e("DentalCheck","Video review",e)
                failure="Не удалось проверить видео. Попробуйте ещё раз."
            } finally { if(token==runId) { busy=false;progress=null } }
        }
    }

    override fun onCleared() {
        library.closeReport()
        if (detector.isInitialized()) detector.value.close()
        if (layout.isInitialized()) layout.value.close()
    }
}

@Composable
private fun DentalCheck(session: ScanSession, allowed: Boolean, permissionChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val camera = rememberLauncherForActivityResult(RequestPermission(), permissionChanged)
    val picker=rememberLauncherForActivityResult(OpenMultipleDocuments()) { files ->
        if(files.isNotEmpty()) session.files(Source.Photos(files),session.screen==Screen.Map)
    }
    val movie=rememberLauncherForActivityResult(OpenDocument()) { file ->
        if(file!=null) session.files(Source.Video(file),session.screen==Screen.Map)
    }
    val modelsAvailable = remember(context) {
        val files = context.assets.list("").orEmpty().toSet()
        files.containsAll(listOf("auto.tflite", "teeth.tflite", "caries_detector_float16.tflite"))
    }
    fun ready(): Boolean {
        if (!modelsAvailable) session.failure = "Для анализа нужны файлы моделей. В этой сборке доступен просмотр интерфейса."
        return modelsAvailable
    }
    fun gallery() { if (!ready()) return
        runCatching { picker.launch(arrayOf("image/*")) }.onFailure { session.failure="Не удалось открыть галерею." } }
    fun video() { if (!ready()) return
        runCatching { movie.launch(arrayOf("video/*")) }.onFailure { session.failure="Не удалось открыть видео." } }
    val library=session.library
    fun home() {
        library.leaveVisit()
        session.stop()
        session.result=null
        session.screen=Screen.Home
    }
    fun back() {
        if(library.operation!=null) return
        session.stop()
        if (session.screen==Screen.Live) session.discardStream()
        session.screen=when {
            session.screen==Screen.Report -> { library.closeReport(); Screen.Map }
            session.screen==Screen.Compare -> { library.comparison=emptyList(); Screen.Map }
            session.screen==Screen.Map && library.opened!=null -> { library.leaveVisit();Screen.History }
            session.screen==Screen.Result && session.fromHistory -> Screen.History
            session.screen==Screen.Result && session.fromMap -> Screen.Map
            session.screen==Screen.Live && session.shots.isNotEmpty() -> Screen.Map
            else -> Screen.Home
        }
        if (session.screen == Screen.Home && session.example != null) {
            session.example = null
            session.mapFocus.intValue = 0
        }
        session.result=null
    }
    fun startCamera() {
        if (!ready()) return
        session.mapFocus.intValue=0
        if(session.screen!=Screen.Map) {
            session.shots.clear()
            library.savedDraft=null
        }
        session.beginStream()
        if(!allowed) camera.launch(Manifest.permission.CAMERA)
    }
    BackHandler(session.screen!=Screen.Home || session.busy) { if(session.busy) session.stop() else back() }
    when(session.screen) {
        Screen.Report -> library.preview?.let { ReportScreen(session,it,::back) }
        Screen.Compare -> Comparison(session,::back)
        Screen.Map -> Overview(session,::back,::startCamera,::gallery,::video)
        Screen.Home -> Home(session,::startCamera,::gallery,::video) {
            session.mapFocus.intValue = 0
            session.example = exampleResult()
            session.screen = Screen.Map
        }
        Screen.Live -> if (allowed) {
            Scanner(session,::back)
        } else Column {
            TopBar("Доступ к камере", ::back)
            ContentColumn {
                Text("Для сканирования нужен доступ к камере. Готовые фото можно открыть без него.")
                Button({ camera.launch(Manifest.permission.CAMERA) }) { Text("Разрешить доступ") }
                TextButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + context.packageName))) }) { Text("Настройки приложения") }
            }
        }
        Screen.History -> History(session,::home)
        Screen.Result -> session.result?.let { check ->
            var exporting by remember { mutableStateOf(false) }
            val document = rememberLauncherForActivityResult(CreateDocument("image/jpeg")) { uri ->
                if (uri != null) {
                    exporting = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { saveReport(context, check, uri) }
                        exporting = false
                        Toast.makeText(context, if (ok) "Отчёт сохранён" else "Не удалось сохранить отчёт", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Result(check, ::back, session.fromMap, if(session.fromMap) session.mapFocus.intValue else 0, exporting) {
                if (android.os.Build.VERSION.SDK_INT < 29) document.launch("DentalCheck_${check.timestamp}.jpg")
                else {
                    exporting = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { saveReport(context, check) }
                        exporting = false
                        Toast.makeText(context, if (ok) "Отчёт в галерее" else "Не удалось сохранить отчёт", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    library.operation?.let { label ->
        AlertDialog(onDismissRequest={},confirmButton={},text={
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text(label)
            }
        })
    }
    library.error?.let { message ->
        AlertDialog({ library.error=null },confirmButton={ TextButton({ library.error=null }) { Text("Закрыть") } },
            text={ Text(message) })
    }
    session.sheet?.let { Options(it, session.updates, session.mode, { selection -> session.mode = selection }) { session.sheet = null } }
    if (session.busy) {
        val p=session.progress
        AlertDialog(onDismissRequest = session::stop,
            confirmButton = { TextButton(session::stop) { Text("Отменить") } }, text = {
            Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(if(p?.reviewing==true) "Проверяем участки" else if(p?.coverage!=null) "Смотрим видео" else "Проверяем снимки",style=Heading)
                if(p==null) LinearProgressIndicator() else {
                    p.thumbnail?.let { Image(it.asImageBitmap(),"Кадр",Modifier.fillMaxWidth().height(150.dp)) }
                    LinearProgressIndicator(progress={p.done.toFloat()/p.total},modifier=Modifier.fillMaxWidth())
                    p.coverage?.let { MiniChart(it,emptySet(),compact=true) }
                    if(p.reviewing) Text("Кадр ${p.done+1} из ${p.total}")
                    else if(p.coverage==null) Text("Обработка ${p.done} из ${p.total} · отобрано ${p.found}")
                }
            }
        })
    }
    session.failure?.let {
        AlertDialog(onDismissRequest = { session.failure = null },
            confirmButton = { TextButton({ session.failure = null }) { Text("Закрыть") } }, text = { Text(it) })
    }
}
