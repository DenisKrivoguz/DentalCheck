package com.dentalcheck.app

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.io.Closeable

internal sealed class Source(val title: String) {
    class Video(val uri: Uri) : Source("Видео")
    class Photos(val files: List<Uri>) : Source("Серия фото")
}

internal const val SAMPLE_MS = 200L

internal fun Long.clock(): String = "%02d:%02d,%d".format(this / 60000, this / 1000 % 60, this / 100 % 10)

// A sampled timeline, without audio. Seek using source timestamps even when decoding is slow.
internal class ReplaySource(private val context: Context, private val source: Source) : Closeable {
    private val reader = if (source is Source.Video) MediaMetadataRetriever() else null
    private var videoWidth = 0
    private var videoHeight = 0

    fun open(): Int = when (source) {
        is Source.Photos -> source.files.size
        is Source.Video -> {
            val video = requireNotNull(reader)
            video.setDataSource(context,source.uri)
            val duration = requireNotNull(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
            val w = requireNotNull(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)).toInt()
            val h = requireNotNull(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)).toInt()
            require(duration > 0 && w > 0 && h > 0)
            val factor = minOf(1f, 1152f / maxOf(w,h))
            videoWidth = (w * factor).toInt().coerceAtLeast(1)
            videoHeight = (h * factor).toInt().coerceAtLeast(1)
            ((duration - 1) / SAMPLE_MS + 1).toInt()
        }
    }

    fun read(index: Int,detector:LayoutDetector): Frame {
        val time = index * SAMPLE_MS
        val photo = when (source) {
            is Source.Photos -> loadPhoto(context,source.files[index])
            is Source.Video -> {
                val option = MediaMetadataRetriever.OPTION_CLOSEST
                val result = if (Build.VERSION.SDK_INT >= 27) {
                    reader!!.getScaledFrameAtTime(time*1000,option,videoWidth,videoHeight)
                } else reader!!.getFrameAtTime(time*1000,option)?.limitSize()
                requireNotNull(result)
            }
        }
        val quality = detector.assess(photo)
        return Frame(photo, if (source is Source.Photos) quality else quality.forStream(photo), time, index+1)
    }

    override fun close() { reader?.release() }
}
