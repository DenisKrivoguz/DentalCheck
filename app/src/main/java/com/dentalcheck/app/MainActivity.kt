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
    var processing by mutableStateOf(false)
    var liveMessage by mutableStateOf("")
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
        processing=false
        progress=null
        liveMessage=""
    }

    private suspend fun analyze(item:Candidate,chosen:Mode,
        neighbours:suspend () -> List<Frame>):ImageScanResult {
        val photo=item.photo
        val main=detector.value.analyzeShot(photo,chosen.threshold,item.layout.angle)
        val analysis=if (main.detections.isEmpty()) main
            else detector.value.checkNeighbours(item,main,neighbours())
        return layout.value.assign(ImageScanResult(photo,analysis.detections,item.source,analysis.maxConfidence,
            chosen,assessImageQuality(photo),item.layout))
    }

    private fun record(check:ImageScanResult) {
        if(check.layout.angle==Angle.Partial) {
            val parts=shots.filter { it.layout.angle==Angle.Partial }
            if(parts.size>=MAX_FRAGMENTS) return
        } else shots.removeAll { it.layout.angle==check.layout.angle }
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
        if(busy || processing) return
        mapFocus.intValue=0
        busy=true
        val chosen=mode
        val existing=if(append) shots.filter { it.layout.angle==Angle.Partial } else emptyList()
        val token=++runId
        job=viewModelScope.launch {
            try {
                val checks=withContext(Dispatchers.IO) {
                    val picks=inspectFiles(getApplication(),source,layout.value) {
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
                        selected.map { item ->
                            ensureActive()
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
                        existing.size>=MAX_FRAGMENTS -> "В проверке уже три фрагмента. Для другого участка начните новую проверку."
                        existing.isNotEmpty() -> "Новых подходящих кадров нет. Снимите другой участок при хорошем освещении."
                        else -> "Не удалось проверить снимок. Покажите зубы в центре кадра, проверьте свет и резкость."
                    }
                } else {
                    if(!append) shots.clear()
                    checks.forEach(::record)
                    screen=Screen.Map
                }
            } catch(e:Exception) {
                if(e is CancellationException) throw e
                Log.e("DentalCheck","Files",e)
                failure="Не удалось обработать файлы. Проверьте формат и повторите."
            } finally { if(token==runId) { busy=false;progress=null } }
        }
    }

    fun live(recent:List<Frame>) {
        val frame = recent.maxBy { it.quality.score }
        if(processing || screen!=Screen.Live) return
        val token=runId
        processing=true
        val chosen=mode
        val done=angles.toSet()
        val parts=shots.filter { it.layout.angle==Angle.Partial }
        job=viewModelScope.launch {
            try {
                val (angle,check)=withContext(Dispatchers.Default) {
                    val item=candidate(frame.photo,"Сканер",layout.value,frame.quality)
                    val angle=item?.layout?.angle
                    val skip=if(angle==Angle.Partial) parts.size>=MAX_FRAGMENTS ||
                        parts.any { nearDuplicate(estimateFrame(it.bitmap).samples,frame.quality.samples) }
                    else angle in done
                    angle to item?.takeUnless { skip }?.let { itemToCheck ->
                        analyze(itemToCheck,chosen) { recent.filter { it.number != frame.number } }
                    }
                }
                if(token!=runId) return@launch
                if(check!=null) record(check)
                val next=nextAngle(angles.toSet())
                liveMessage=when {
                    angle==null -> "Расположите зубы в рамке"
                    angle==Angle.Partial && check==null -> "Снимите другой участок"
                    angle==Angle.Partial -> "Снимок готов"
                    check==null -> "Этот ракурс уже есть"
                    else -> "Снято · ${angle.label.lowercase()}"
                }
                if(angle==Angle.Partial && parts.size>=MAX_FRAGMENTS) {
                    failure="В проверке уже три фрагмента. Для другого участка начните новую проверку."
                    screen=Screen.Map
                } else if(check!=null && (next==null || angle==Angle.Partial)) screen=Screen.Map
                else delay(1250)
            } catch(e:Exception) {
                if(e is CancellationException) throw e
                Log.e("DentalCheck","Capture",e)
                failure="Не удалось обработать кадр."
                screen=if(shots.isEmpty()) Screen.Home else Screen.Map
            } finally { if(token==runId) { processing=false;liveMessage="" } }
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
        session.screen=Screen.Live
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
                Text("Проверяем снимки",style=Heading)
                if(p==null) LinearProgressIndicator() else {
                    p.thumbnail?.let { Image(it.asImageBitmap(),"Кадр",Modifier.fillMaxWidth().height(150.dp)) }
                    LinearProgressIndicator(progress={p.done.toFloat()/p.total},modifier=Modifier.fillMaxWidth())
                    Text("Обработка ${p.done} из ${p.total} · отобрано ${p.found}")
                }
            }
        })
    }
    session.failure?.let {
        AlertDialog(onDismissRequest = { session.failure = null },
            confirmButton = { TextButton({ session.failure = null }) { Text("Закрыть") } }, text = { Text(it) })
    }
}
