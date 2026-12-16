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
    data class Pick(val frame:Frame,val item:Candidate,val evidence:VideoEvidence)
    val recent=mutableListOf<Pick>()
    var acceptedShortView=false
    ReplaySource(context,source).use { reader ->
        val n=reader.open()
        for(i in 0 until n) {
            currentCoroutineContext().ensureActive()
            val frame=try { reader.read(i,detector) } catch (e:Exception) {
                if(e is CancellationException) throw e
                gate=CaptureGate();recent.clear();acceptedShortView=false;continue
            }
            if(i%5==0 || stills) {
                val b=frame.photo
                val ratio=300f/maxOf(b.width,b.height)
                val thumb=Bitmap.createScaledBitmap(b,(b.width*ratio).toInt().coerceAtLeast(1),
                    (b.height*ratio).toInt().coerceAtLeast(1),true)
                update(Progress(i+1,n,best.ordered().size+partial.ordered().size,thumb))
            }
            var decision=if(stills) null else gate.sample(frame.time,frame.quality)
            if(decision?.cue==Cue.Motion) {
                gate=CaptureGate()
                decision=gate.sample(frame.time,frame.quality)
            }
            if(!stills) {
                val since=decision?.since
                if(since==null) {
                    recent.clear()
                    acceptedShortView=false
                    continue
                }
                if(recent.any { it.frame.time<since }) {
                    recent.clear()
                    acceptedShortView=false
                }
            }
            val name=if(stills) "Фото ${frame.number}" else "${source.title} ${frame.time.clock()}"
            val item=candidate(frame.photo,name,detector,frame.quality)
            if(stills) {
                if(item==null) continue
                if(item.layout.angle==Angle.Partial) partial.add(frame.quality.samples,item.rank,item)
                else best.add(item.layout.angle,item.rank,item)
                continue
            }
            if(item!=null) {
                val view=item.layout
                recent+=Pick(frame,item,VideoEvidence(i,view.angle,frame.quality.score.toFloat(),
                    view.probability,view.visible.size))
            }
            val complete=decision?.cue==Cue.Done
            val selected=chooseVideoFrame(recent.map { it.evidence },complete)
            if(selected!=null) {
                val chosen=recent.first { it.evidence==selected }
                val neighbours=recent.filter { it!==chosen && it.evidence.angle==selected.angle }
                    .sortedByDescending { it.evidence.sharpness }.take(2).map { it.evidence.index }
                val result=chosen.item.copy(rank=selected.rank,neighbourIndices=neighbours)
                if(selected.angle!=Angle.Partial) {
                    best.add(selected.angle,selected.rank,result)
                    if(!complete) acceptedShortView=true
                } else if(!acceptedShortView) partial.add(chosen.frame.quality.samples,selected.rank,result)
            }
            if(complete) {
                gate=CaptureGate()
                recent.clear()
                acceptedShortView=false
            }
        }
    }
    return best.ordered()+partial.ordered()
}
