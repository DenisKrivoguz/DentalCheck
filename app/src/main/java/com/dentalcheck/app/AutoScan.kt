package com.dentalcheck.app

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.*

internal data class Candidate(val photo:Bitmap,val source:String,val layout:LayoutPrediction,val rank:Float,
    val neighbourIndices:List<Int> = emptyList())
internal data class Progress(val done:Int,val total:Int,val found:Int,val thumbnail:Bitmap?)

internal fun candidate(photo: Bitmap,source:String,detector:LayoutDetector,
                       quality:FrameQuality=detector.assess(photo)):Candidate? {
    if (quality.problem!=null) return null
    val layout=quality.verified ?: detector.predict(photo) ?: unplaced()
    return Candidate(photo,source,layout,quality.score.toFloat() * if(layout.angle==Angle.Partial) 1f else layout.probability)
}

internal suspend fun inspectFiles(context:Context,source:Source,detector:LayoutDetector,
                                  update:(Progress)->Unit):List<Candidate> {
    val best=BestPerAngle<Candidate>()
    val partial=Fragments<Candidate>()
    val stills=source is Source.Photos
    var gate=CaptureGate()
    var recent=emptyList<Frame>()
    ReplaySource(context,source).use { reader ->
        val n=reader.open()
        for(i in 0 until n) {
            currentCoroutineContext().ensureActive()
            val frame=try { reader.read(i,detector) } catch (e:Exception) {
                if(e is CancellationException) throw e
                gate=CaptureGate();recent=emptyList();continue
            }
            if(i%5==0 || stills) {
                val b=frame.photo
                val ratio=300f/maxOf(b.width,b.height)
                val thumb=Bitmap.createScaledBitmap(b,(b.width*ratio).toInt().coerceAtLeast(1),
                    (b.height*ratio).toInt().coerceAtLeast(1),true)
                update(Progress(i+1,n,best.ordered().size+partial.ordered().size,thumb))
            }
            val chosen=if(stills) frame else {
                val decision=gate.sample(frame.time,frame.quality)
                recent=decision?.since?.let { bestFrames(recent,frame,it) }.orEmpty()
                if(decision?.cue!=Cue.Done) continue
                gate=CaptureGate()
                recent.maxBy { it.quality.score }
            }
            val name=if(stills) "Фото ${chosen.number}" else "${source.title} ${chosen.time.clock()}"
            // Keep only timestamps for video runners-up, not two extra bitmaps per angle.
            val neighbours = if (source is Source.Video)
                recent.filter { it.number != chosen.number }.map { it.number-1 } else emptyList()
            recent = emptyList()
            val item=candidate(chosen.photo,name,detector,chosen.quality)
                ?.copy(neighbourIndices=neighbours) ?: continue
            if(item.layout.angle==Angle.Partial) partial.add(chosen.quality.samples,item.rank,item)
            else best.add(item.layout.angle,item.rank,item)
        }
    }
    return best.ordered()+partial.ordered()
}
