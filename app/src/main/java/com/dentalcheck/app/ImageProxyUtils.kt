package com.dentalcheck.app

import android.content.Context
import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import androidx.camera.core.ImageProxy

private const val PHOTO_LIMIT = 1600

internal fun Bitmap.limitSize(): Bitmap {
    val ratio = PHOTO_LIMIT.toFloat() / maxOf(width, height)
    if (ratio >= 1f) return this
    return Bitmap.createScaledBitmap(this, (width * ratio).toInt().coerceAtLeast(1),
        (height * ratio).toInt().coerceAtLeast(1), true)
}

internal fun loadPhoto(context: Context, uri: Uri): Bitmap {
    fun stream() = requireNotNull(context.contentResolver.openInputStream(uri))
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream().use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth > 0 && options.outHeight > 0)
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > PHOTO_LIMIT * 2) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    options.inJustDecodeBounds = false
    val orientation = runCatching {
        stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    }.getOrDefault(1)
    val bitmap = requireNotNull(stream().use { BitmapFactory.decodeStream(it, null, options) }).limitSize()
    val transform = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
        }
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
}

// CameraX supplies a shared ViewPort crop for preview, capture and analysis.
internal fun ImageProxy.uprightFrame(): Bitmap {
    val bounds = cropRect
    val transform = Matrix().apply { setRotate(imageInfo.rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(toBitmap(), bounds.left, bounds.top, bounds.width(), bounds.height(), transform, true)
}
