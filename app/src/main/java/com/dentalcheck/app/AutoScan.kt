package com.dentalcheck.app

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.*

internal data class Candidate(val photo:Bitmap,val source:String,val layout:LayoutPrediction,val rank:Float,
    val neighbourIndices:List<Int> = emptyList())
internal data class Progress(val done:Int,val total:Int,val found:Int,val thumbnail:Bitmap?,
    val coverage:Coverage?=null, val reviewing:Boolean=false)

internal fun candidate(photo: Bitmap,source:String,detector:LayoutDetector,
                       quality:FrameQuality=detector.assess(photo)):Candidate? {
    if (quality.problem!=null) return null
    val layout=quality.verified ?: detector.predict(photo) ?: unplaced()
    return Candidate(photo,source,layout,quality.score.toFloat() * if(layout.angle==Angle.Partial) 1f else layout.probability)
}

internal fun Bitmap.progressThumb(): Bitmap {
    val ratio=300f/maxOf(width,height)
    return Bitmap.createScaledBitmap(this,(width*ratio).toInt().coerceAtLeast(1),
        (height*ratio).toInt().coerceAtLeast(1),true)
}

internal suspend fun inspectFiles(context:Context,source:Source,detector:LayoutDetector,
                                  existing:List<ImageScanResult> = emptyList(),
                                  update:(Progress)->Unit):List<Candidate> {
    val best=BestPerAngle<Candidate>()
    val partial=Fragments<Candidate>()
    val video=if (source is Source.Video) StreamScan(false,existing) else null
    ReplaySource(context,source).use { reader ->
        val n=reader.open()
        for(i in 0 until n) {
            currentCoroutineContext().ensureActive()
            val frame=try { reader.read(i,detector) } catch (e:Exception) {
                if(e is CancellationException) throw e
                video?.interrupt()
                continue
            }
            val name=if(video==null) "Фото ${frame.number}" else "Видео ${frame.time.clock()}"
            val item=candidate(frame.photo,name,detector,frame.quality)
            if(video!=null) video.sample(frame,item)
            else if(item!=null) {
                if(item.layout.angle==Angle.Partial) partial.add(frame.quality.samples,item.rank,item)
                else best.add(item.layout.angle,item.rank,item)
            }
            if(video==null || i%2==0 || i==n-1) {
                update(Progress(i+1,n,video?.bursts()?.size ?: (best.ordered().size+partial.ordered().size),
                    frame.photo.progressThumb(),video?.coverage))
            }
        }
    }
    return video?.bursts()?.map { it.item } ?: (best.ordered()+partial.ordered())
}
