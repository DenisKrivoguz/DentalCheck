package com.dentalcheck.app

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class LayoutDetector(context:Context) {
    private val presence=ToothPresence(context)

    // A wide arch can be too small for the close-up model. Keep the 0.4.1 path only
    // if both its original quality test and its strict whole-view check succeed.
    fun assess(photo:Bitmap):FrameQuality {
        val region=estimateFrame(photo,presence)
        if(region.problem==null) return region
        val center=estimateFrame(photo)
        if(center.problem!=null) return region
        val known=predict(photo) ?: return region
        return center.copy(verified=known)
    }
    private fun buffer(bytes:Int)=ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
    private val net=Interpreter(context.assets.open("auto.tflite").use {
        val data=it.readBytes()
        buffer(data.size).apply { put(data); rewind() }
    },Interpreter.Options().apply { setNumThreads(3) })
    private val input=buffer(128*128*5*4)
    private val masks=buffer(64*64*33*4)
    private val views=buffer(6*4)
    private val outputs=(0..1).associateWith {
        val shape=net.getOutputTensor(it).shape()
        when {
            shape.contentEquals(intArrayOf(1,64,64,33))->masks
            shape.contentEquals(intArrayOf(1,6))->views
            else->error("Unsupported auto model")
        }
    }
    private val logits=FloatArray(64*64*33)
    private val colors=IntArray(128*128)
    @Synchronized fun close() { presence.close();net.close() }
    @Synchronized fun predict(photo:Bitmap):LayoutPrediction? {
        val v=runLayout(photo,false)
        return decodeLayout(v,logits)
    }

    // Only the accepted photograph needs a second opinion. No additional inference in the live gate.
    @Synchronized fun assign(item:ImageScanResult):ImageScanResult {
        val a=item.layout.angle
        if ((a!=Angle.Upper && a!=Angle.Lower) || item.numbers.none { it==null }) return item
        val expected=if(a==Angle.Upper) 3 else 4
        fun agrees(v:FloatArray) = 1.0 / v.sumOf { kotlin.math.exp((it-v[expected]).toDouble()) } >= .80
        if(!agrees(runLayout(item.bitmap,false))) return item
        val original=logits.copyOf()
        if(!agrees(runLayout(item.bitmap,true))) return item
        val links=item.detections.map { ToothLinker.link(item.layout,it,original,logits) }
        return item.copy(numbers=links.map { it.number },pairStarts=links.map { it.pairStart })
    }

    private fun runLayout(photo:Bitmap,mirror:Boolean):FloatArray {
        // Average a 4x4 grid per pixel for high-resolution sources. Avoid point-sampling on Android.
        val w=photo.width.coerceAtMost(512)
        val h=photo.height.coerceAtMost(512)
        val intermediate=Bitmap.createScaledBitmap(photo,w,h,true)
        val reduced=Bitmap.createScaledBitmap(intermediate,256,256,true)
        val small=Bitmap.createScaledBitmap(reduced,128,128,true)
        small.getPixels(colors,0,128,0,0,128,128)
        input.rewind()
        for(i in colors.indices) {
            val c=colors[if(mirror) (i xor 127) else i]
            input.putFloat((c shr 16 and 255)/255f)
            input.putFloat((c shr 8 and 255)/255f)
            input.putFloat((c and 255)/255f)
            input.putFloat((i%128)*2f/127-1)
            input.putFloat((i/128)*2f/127-1)
        }
        input.rewind(); masks.rewind(); views.rewind()
        net.runForMultipleInputsOutputs(arrayOf(input),outputs)
        masks.rewind(); views.rewind()
        masks.asFloatBuffer().get(logits)
        val v=FloatArray(6)
        views.asFloatBuffer().get(v)
        return v
    }
}
