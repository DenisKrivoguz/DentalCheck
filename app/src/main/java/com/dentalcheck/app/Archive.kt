package com.dentalcheck.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.text.SimpleDateFormat
import java.util.*

internal fun Long.fullDate()=SimpleDateFormat("d MMM yyyy, HH:mm:ss", Locale.forLanguageTag("ru")).format(Date(this))

internal fun ArchiveStore.store(items:List<ImageScanResult>)=save(items.size) { i,file ->
    val check=items[i]
    file.outputStream().buffered().use { kotlin.check(check.bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
    val layout=check.layout
    SavedFrame(layout.angle,check.timestamp,check.source,check.mode.name,check.threshold,
        check.maxConfidence,layout.probability,layout.mask,layout.visible,check.detections,
        check.numbers,file.digest(),check.models,check.origin,check.pairStarts)
}

internal fun ArchiveStore.restore(visit:SavedVisit,i:Int):ImageScanResult {
    val f=visit.frames[i]
    val bitmap=checkNotNull(BitmapFactory.decodeFile(image(visit,i).path))
    return ImageScanResult(bitmap,f.boxes,f.source,f.maximum,Mode.valueOf(f.mode),assessImageQuality(bitmap),
        LayoutPrediction(f.angle,f.probability,f.mask,f.visible),f.timestamp,f.threshold,f.models,f.origin,f.numbers,f.pairStarts)
}
