package com.dentalcheck.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min

class CariesDetector(context: Context) {
    private val interpreter = Interpreter(loadModel(context), Interpreter.Options().apply {
        setNumThreads(4)
    })
    private val inputTensor = interpreter.getInputTensor(0)
    private val outputTensor = interpreter.getOutputTensor(0)
    private val inputShape = inputTensor.shape()
    private val outputShape = outputTensor.shape()
    private val inputType = inputTensor.dataType()

    private val inputWidth = inputShape[2]
    private val inputHeight = inputShape[1]
    private val defaultConfidenceThreshold = 0.60f
    private val iouThreshold = 0.45f

    @Synchronized
    fun close() = interpreter.close()

    @Synchronized
    fun analyze(bitmap: Bitmap, confidenceThreshold: Float = defaultConfidenceThreshold): DetectionAnalysis {
        return analyzeAtScale(bitmap,confidenceThreshold,min(inputWidth,inputHeight))
    }

    @Synchronized
    internal fun analyzeShot(bitmap:Bitmap,threshold:Float,angle:Angle):DetectionAnalysis {
        val standard=analyze(bitmap,threshold)
        if(angle!=Angle.Partial) return standard
        return mergeScales(standard,analyzeAtScale(bitmap,threshold,320))
    }

    // Keep fixed tensor size and map
    // every detection back to the original photograph before combining observations.
    @Synchronized
    internal fun analyzeAtScale(bitmap: Bitmap, confidenceThreshold: Float, contentSide: Int): DetectionAnalysis {
        require(contentSide in 1..min(inputWidth,inputHeight))
        val preprocessed = letterbox(bitmap,contentSide)
        val input = makeInput(preprocessed.bitmap)

        val outputSize = outputShape.reduce { acc, value -> acc * value }
        val output = FloatArray(outputSize)
        val outputBuffer = ByteBuffer
            .allocateDirect(outputSize * 4)
            .order(ByteOrder.nativeOrder())

        interpreter.run(input, outputBuffer)
        outputBuffer.rewind()
        outputBuffer.asFloatBuffer().get(output)

        val parsed = parseOutput(output, preprocessed, confidenceThreshold)
        return DetectionAnalysis(
            detections = nonMaximumSuppression(parsed.candidates),
            maxConfidence = parsed.maxConfidence,
            confidenceThreshold = confidenceThreshold
        )
    }

    private fun makeInput(bitmap: Bitmap): ByteBuffer {
        val bytesPerChannel = if (inputType == DataType.FLOAT32) 4 else 1
        val buffer = ByteBuffer
            .allocateDirect(1 * inputWidth * inputHeight * 3 * bytesPerChannel)
            .order(ByteOrder.nativeOrder())

        val pixels = IntArray(inputWidth * inputHeight)
        bitmap.getPixels(pixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)

        for (pixel in pixels) {
            val r = (pixel shr 16 and 0xFF)
            val g = (pixel shr 8 and 0xFF)
            val b = (pixel and 0xFF)
            if (inputType == DataType.FLOAT32) {
                buffer.putFloat(r / 255f)
                buffer.putFloat(g / 255f)
                buffer.putFloat(b / 255f)
            } else {
                buffer.put(r.toByte())
                buffer.put(g.toByte())
                buffer.put(b.toByte())
            }
        }
        buffer.rewind()
        return buffer
    }

    private fun parseOutput(
        output: FloatArray,
        preprocessed: PreprocessedInput,
        confidenceThreshold: Float
    ): ParsedOutput {
        if (outputShape.size < 3) return ParsedOutput(emptyList(), 0f)

        val dim1 = outputShape[1]
        val dim2 = outputShape[2]
        val candidates = mutableListOf<Detection>()
        var maxConfidence = 0f

        if (dim1 <= 8) {
            // YOLO export shape: [1, 5, N] where rows are x,y,w,h,confidence.
            for (i in 0 until dim2) {
                val x = output[0 * dim2 + i]
                val y = output[1 * dim2 + i]
                val w = output[2 * dim2 + i]
                val h = output[3 * dim2 + i]
                val conf = output[4 * dim2 + i]
                maxConfidence = max(maxConfidence, conf)
                addCandidate(candidates, x, y, w, h, conf, preprocessed, confidenceThreshold)
            }
        } else {
            // Alternative shape: [1, N, 5].
            for (i in 0 until dim1) {
                val base = i * dim2
                val x = output[base]
                val y = output[base + 1]
                val w = output[base + 2]
                val h = output[base + 3]
                val conf = output[base + 4]
                maxConfidence = max(maxConfidence, conf)
                addCandidate(candidates, x, y, w, h, conf, preprocessed, confidenceThreshold)
            }
        }

        return ParsedOutput(candidates, maxConfidence)
    }

    private fun letterbox(bitmap: Bitmap, contentSide: Int): PreprocessedInput {
        val scale = min(contentSide / bitmap.width.toFloat(), contentSide / bitmap.height.toFloat())
        val resizedWidth = (bitmap.width * scale).toInt().coerceAtLeast(1).coerceAtLeast(1)
        val resizedHeight = (bitmap.height * scale).toInt().coerceAtLeast(1).coerceAtLeast(1)
        val padX = (inputWidth - resizedWidth) / 2f
        val padY = (inputHeight - resizedHeight) / 2f

        val resized = Bitmap.createScaledBitmap(bitmap, resizedWidth, resizedHeight, true)
        val letterboxed = Bitmap.createBitmap(inputWidth, inputHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(letterboxed)
        canvas.drawColor(Color.rgb(114, 114, 114))
        canvas.drawBitmap(resized, padX, padY, Paint(Paint.FILTER_BITMAP_FLAG))

        return PreprocessedInput(
            bitmap = letterboxed,
            originalWidth = bitmap.width,
            originalHeight = bitmap.height,
            scale = scale,
            padX = padX,
            padY = padY
        )
    }

    private fun addCandidate(
        candidates: MutableList<Detection>,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        conf: Float,
        preprocessed: PreprocessedInput,
        confidenceThreshold: Float
    ) {
        if (conf < confidenceThreshold) return

        val usesPixelCoordinates = max(max(x, y), max(w, h)) > 2f
        val centerX = if (usesPixelCoordinates) x else x * inputWidth
        val centerY = if (usesPixelCoordinates) y else y * inputHeight
        val boxWidth = if (usesPixelCoordinates) w else w * inputWidth
        val boxHeight = if (usesPixelCoordinates) h else h * inputHeight

        val leftOriginal = (centerX - boxWidth / 2f - preprocessed.padX) / preprocessed.scale
        val topOriginal = (centerY - boxHeight / 2f - preprocessed.padY) / preprocessed.scale
        val rightOriginal = (centerX + boxWidth / 2f - preprocessed.padX) / preprocessed.scale
        val bottomOriginal = (centerY + boxHeight / 2f - preprocessed.padY) / preprocessed.scale

        val left = (leftOriginal / preprocessed.originalWidth).coerceIn(0f, 1f)
        val top = (topOriginal / preprocessed.originalHeight).coerceIn(0f, 1f)
        val right = (rightOriginal / preprocessed.originalWidth).coerceIn(0f, 1f)
        val bottom = (bottomOriginal / preprocessed.originalHeight).coerceIn(0f, 1f)
        if (right <= left || bottom <= top) return

        candidates += Detection(left, top, right, bottom, conf)
    }

    private fun nonMaximumSuppression(input: List<Detection>): List<Detection> {
        val sorted = input.sortedByDescending { it.confidence }.toMutableList()
        val selected = mutableListOf<Detection>()

        while (sorted.isNotEmpty() && selected.size < MAX_MARKS) {
            val best = sorted.removeAt(0)
            selected += best
            sorted.removeAll { overlap(best, it) > iouThreshold }
        }

        return selected
    }

    private fun loadModel(context: Context): MappedByteBuffer {
        val descriptor = context.assets.openFd("caries_detector_float16.tflite")
        FileInputStream(descriptor.fileDescriptor).use { input ->
            return input.channel.map(
                FileChannel.MapMode.READ_ONLY,
                descriptor.startOffset,
                descriptor.declaredLength
            )
        }
    }
}

data class DetectionAnalysis(
    val detections: List<Detection>,
    val maxConfidence: Float,
    val confidenceThreshold: Float
)

private data class ParsedOutput(
    val candidates: List<Detection>,
    val maxConfidence: Float
)

private data class PreprocessedInput(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
    val scale: Float,
    val padX: Float,
    val padY: Float
)
