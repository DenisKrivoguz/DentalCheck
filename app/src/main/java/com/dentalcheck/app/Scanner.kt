package com.dentalcheck.app

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.concurrent.*

internal data class Frame(val photo: Bitmap, val quality: FrameQuality, val time: Long, val number: Int = 0)

// Retain at most three images, ranked within this uninterrupted window only.
internal fun bestFrames(previous: List<Frame>, next: Frame, since: Long): List<Frame> =
    (previous + next).filter { it.time >= since && it.quality.problem == null }
        .sortedByDescending { it.quality.score }.take(3).sortedBy { it.number }

@Composable
internal fun Scanner(session: ScanSession, close: () -> Unit) {
    val guide=rememberGuidance(session)
    val context=LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    } }
    val main = remember { ContextCompat.getMainExecutor(context) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var focus by remember { mutableStateOf<Offset?>(null) }
    var refocus by remember { mutableStateOf(RefocusPolicy()) }
    var acceptAfter by remember { mutableLongStateOf(0L) }
    var attempt by remember { mutableIntStateOf(0) }
    val executor = remember(viewport,attempt) { Executors.newSingleThreadExecutor() }

    val stream=session.stream
    var armed by remember { mutableStateOf(false) }
    var decision by remember { mutableStateOf<Decision?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    fun disarm() {
        focus = null
        stream.interrupt()
        armed = false
        decision = null
        generation++
        guide.stop()
    }
    fun focusAt(spot: Offset, cam: Camera, retry: Boolean = false) {
        val point = preview.meteringPointFactory.createPoint(spot.x,spot.y,0.17f)
        // Do not mistake exposure-only support for an autofocus retry.
        val flags = if (retry) FocusMeteringAction.FLAG_AF
            else FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        val action = FocusMeteringAction.Builder(point,flags)
            .setAutoCancelDuration(4, TimeUnit.SECONDS).build()
        val future = runCatching {
            if (cam.cameraInfo.isFocusMeteringSupported(action))
                cam.cameraControl.startFocusAndMetering(action) else null
        }.getOrNull()
        if (future == null) {
            if (retry) refocus.unavailable()
            return
        }
        val token = ++generation
        acceptAfter = SystemClock.elapsedRealtime() + 300L
        stream.interrupt()
        decision = null
        armed = true
        focus = spot
        future.addListener({
            if (generation == token && focus != null) {
                // A completed request is not evidence that the image is sharp.
                // Discard frames that were already being analysed while the lens moved.
                acceptAfter = maxOf(acceptAfter, SystemClock.elapsedRealtime())
                focus = null
            }
        },main)
    }
    var paused by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    val coverage=stream.coverage
    val instruction=coverage.instruction()
    LaunchedEffect(camera,paused,session.busy,viewport,error,leave) {
        val cam=camera ?: return@LaunchedEffect
        if(!leave && !paused && !session.busy && viewport!=IntSize.Zero && error==null) {
            stream.interrupt()
            armed=true
            refocus = RefocusPolicy()
            focusAt(Offset(viewport.width/2f,viewport.height/2f),cam)
        } else disarm()
    }
    LaunchedEffect(instruction,session.sound,paused,camera,session.busy,leave) {
        if(session.sound && !leave && !paused && !session.busy && camera!=null) {
            delay(400)
            guide.say(instruction,coverage.angles.isNotEmpty())
        }
    }
    val cue=decision?.cue
    CueEffect(session.sound && !paused && !session.busy,guide,
        cue?.takeUnless { it==Cue.Hold || it==Cue.Done || it==Cue.Motion },true)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) paused=false
            if (event == Lifecycle.Event.ON_PAUSE) {
                disarm()
                paused=true
                torch = false
                camera?.cameraControl?.enableTorch(false)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(focus, generation) {
        if (focus != null) {
            delay(3500L)
            acceptAfter = SystemClock.elapsedRealtime()
            focus = null
        }
    }

    DisposableEffect(owner, viewport, attempt) {
        var active = true
        var bound: ProcessCameraProvider? = null

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(android.util.Size(1280,960),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        val feed = Preview.Builder().build()

        if (viewport != IntSize.Zero) {
            val provider = ProcessCameraProvider.getInstance(context)
            provider.addListener({
                if (!active) return@addListener
                try {
                    val service = provider.get()
                    val group = UseCaseGroup.Builder().setViewPort(requireNotNull(preview.viewPort))
                        .addUseCase(feed).addUseCase(analysis)

                    feed.setSurfaceProvider(preview.surfaceProvider)
                    val selected = service.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,group.build())
                    bound = service
                    camera = selected

                    var last = 0L
                    var sequence = 0
                    analysis.setAnalyzer(executor) { image ->
                        val time = SystemClock.elapsedRealtime()
                        if (time-last < SAMPLE_MS || session.busy || !armed || focus!=null || time<acceptAfter) {
                            image.close()
                            return@setAnalyzer
                        }
                        last = time
                        try {
                            val token = generation

                            val bitmap = try { image.uprightFrame() } finally { image.close() }
                            val targetH=minOf(bitmap.height,(bitmap.width*.68f).toInt())
                            val field=Bitmap.createBitmap(bitmap,0,(bitmap.height-targetH)/2,bitmap.width,targetH)
                            val fraction = field.height.toFloat() / bitmap.height
                            val quality = session.layout.value.assess(field).forStream(field)
                            val frame = Frame(field,quality,time,++sequence)
                            val pick = candidate(field,"Видеосканер",session.layout.value,quality)
                            pick?.layout?.centers
                            main.execute {
                                if (active && !session.busy && time >= acceptAfter && token == generation &&
                                    owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                    if (focus != null || !armed) return@execute
                                    val signal = stream.sample(frame,pick)
                                    val target = refocus.sample(time,quality,signal.cue)
                                    if (target != null) {
                                        focusAt(Offset(viewport.width * target.x,
                                            viewport.height * target.previewY(fraction)), selected, retry = true)
                                        if (focus != null) return@execute
                                    }
                                    decision = if (signal.cue == Cue.Soft && refocus.stepBack)
                                        Decision(Cue.StepBack) else signal
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("DentalCheck","Preview analysis",e)
                            main.execute { if (active) { disarm(); error = "Не удалось проанализировать кадр" } }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("DentalCheck","Camera startup",e)
                    error = "Задняя камера недоступна"
                }
            },main)
        }
        onDispose {
            active = false
            generation++
            armed=false
            stream.interrupt()
            decision = null
            focus = null
            analysis.clearAnalyzer()
            bound?.unbind(feed,analysis)
            camera=null
            executor.shutdown()
        }
    }

    val hint=when {
        focus!=null -> "Наводим резкость…"
        cue==Cue.Done -> "Ведите камеру дальше"
        cue==Cue.Motion -> "Ведите камеру медленнее"
        cue==Cue.Hold -> "Задержитесь здесь"
        else -> cue?.text ?: "Наведите камеру на зубы"
    }
    fun exit() { if(stream.hasFrames) leave=true else close() }
    androidx.activity.compose.BackHandler(!session.busy && !leave) { exit() }
    if(leave) AlertDialog(onDismissRequest={leave=false},title={Text("Закончить съёмку?")},
        confirmButton={TextButton({ leave=false; session.finishStream() }) { Text("Проверить") }},
        dismissButton={TextButton(close) { Text("Выйти без сохранения") }})
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val compact = maxHeight < 660.dp && !wide
        val top: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth().padding(10.dp,6.dp),verticalAlignment=Alignment.CenterVertically) {
                RoundAction(R.drawable.ic_close,"Закрыть",::exit,Ink, Color.White)
                Text("Видеосканер",Modifier.weight(1f),color=Color.White,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                VoiceToggle(session)
                RoundAction(R.drawable.ic_flash,if (torch) "Выключить фонарик" else "Включить фонарик",{
                    camera?.let { cam ->
                        val desired = !torch
                        val job = cam.cameraControl.enableTorch(desired)
                        job.addListener({ if (runCatching { job.get() }.isSuccess) torch = desired },main)
                    }
                }, if (torch) Gold else Ink,if (torch) Ink else Color.White, camera?.cameraInfo?.hasFlashUnit() == true)
            }
        }
        val controls: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(10.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if (error != null) {
                    Text(error!!, color=Gold,textAlign=TextAlign.Center)
                    Button({ error=null; torch=false; attempt++ }) { Text("Повторить") }
                } else {
                    Text(instruction,color=Color.White,fontSize=19.sp,lineHeight=23.sp,
                        fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                }
                MiniChart(coverage,stream.current,compact=compact)
                if(coverage.fragments>0) Text("Без номера · ${coverage.fragments}",color=Color.White,fontSize=13.sp)
                Button({ if(stream.hasFrames) session.finishStream() else close() },
                    enabled=!session.busy && (stream.hasFrames || session.shots.isNotEmpty()),
                    modifier=Modifier.widthIn(max=450.dp).fillMaxWidth().heightIn(min=48.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=Mint,contentColor=Night,
                        disabledContainerColor=Ink,disabledContentColor=Color(0xFFACBFDB))) {
                    Text(if(!stream.hasFrames && session.shots.isNotEmpty()) "К карте" else "Завершить и проверить",
                        fontWeight=FontWeight.Bold,fontSize=16.sp)
                }
            }
        }
        val lens: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier,Alignment.Center) {
                Box(Modifier.aspectRatio(if (wide) 4f/3 else 3f/4).clip(RoundedCornerShape(24.dp))) {
                    AndroidView(factory = { preview },modifier=Modifier.fillMaxSize().onSizeChanged { viewport=it })
                    Guide(focus)
                    Box(Modifier.align(Alignment.BottomCenter).padding(10.dp)
                        .background(Night.copy(alpha=.88f),RoundedCornerShape(18.dp))
                        .padding(horizontal=14.dp,vertical=6.dp)) {
                        Text(hint,color=Mint,fontSize=14.sp,textAlign=TextAlign.Center)
                    }

                }
            }
        }
        if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
            lens(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width((this@BoxWithConstraints.maxWidth * 0.46f).coerceIn(212.dp,312.dp))) { top(); controls() }
        } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            top()
            lens(Modifier.weight(1f).fillMaxWidth())
            Box(Modifier.heightIn(max=this@BoxWithConstraints.maxHeight*.47f)) { controls() }
        }
    }
}

@Composable
private fun Guide(focus: Offset?) {
    Canvas(Modifier.fillMaxSize()) {
        val x = size.width*0.095f
        val y = maxOf(size.height*.07f,(size.height-size.width*.68f)/2f)
        val side = minOf(42.dp.toPx(),size.height*.25f)
        val paint = Stroke(width = 3.dp.toPx(),cap=StrokeCap.Round)
        for ((p,angle) in listOf(Offset(x,y) to 180f,Offset(size.width-x-side,y) to 270f,
            Offset(x,size.height-y-side) to 90f, Offset(size.width-x-side,size.height-y-side) to 0f)) {
            drawArc(Night.copy(alpha=0.4f),angle,90f,false,p,Size(side,side),style=Stroke(5.dp.toPx()))
            drawArc(Mint,angle,90f,false,p,Size(side,side),style=paint)
        }
        focus?.let {
            drawCircle(Night,30.dp.toPx(),it,style=Stroke(4.dp.toPx()))
            drawCircle(Gold,30.dp.toPx(),it,style=Stroke(2.dp.toPx()))
        }
    }
}
