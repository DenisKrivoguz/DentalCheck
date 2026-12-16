package com.dentalcheck.app

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Binary region scores only. This network has no side, tooth number or caries classes. */
internal class ToothPresence(context:Context) {
    private val net=Interpreter(context.assets.open("teeth.tflite").use {
        val bytes=it.readBytes()
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() }
    },Interpreter.Options().apply { setNumThreads(2) })
    private val colors=IntArray(4096)
    private val input=ByteBuffer.allocateDirect(4096*3*4).order(ByteOrder.nativeOrder())
    private val output=ByteBuffer.allocateDirect(64*4).order(ByteOrder.nativeOrder())

    @Synchronized fun scores(photo:Bitmap):FloatArray {
        var b=photo
        for(side in intArrayOf(512,256,128,64)) {
            b=Bitmap.createScaledBitmap(b,if(side==64) side else minOf(b.width,side),
                if(side==64) side else minOf(b.height,side),true)
        }
        b.getPixels(colors,0,64,0,0,64,64)
        input.rewind()
        for(c in colors) {
            input.putFloat((c shr 16 and 255)/255f)
            input.putFloat((c shr 8 and 255)/255f)
            input.putFloat((c and 255)/255f)
        }
        input.rewind();output.rewind()
        net.run(input,output)
        output.rewind()
        return FloatArray(64).also { output.asFloatBuffer().get(it) }
    }
    @Synchronized fun close()=net.close()
}
