package com.dentalcheck.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*

internal val NoData=Color(0xFF597599)

internal fun chartNumber(column:Int,upper:Boolean):Int {
    val quadrant=if(upper) (if(column<8) 1 else 2) else (if(column<8) 4 else 3)
    return 10*quadrant + if(column<8) 8-column else column-7
}

internal fun chartColor(id:Int,visible:Set<Int>,marked:Set<Int>)=when(id) {
    in marked -> Gold
    in visible -> Mint
    else -> NoData
}

// Shared by interactive cells and PDF. Roots are schematic, never inferred from photos.
internal fun DrawScope.drawChartTooth(n:Int,upper:Boolean,color:Color) {
    val h=size.height
    val w=size.width
    val drop=h*.19f*(n-1)/7
    val length=h*(if(n==1) .99f else if(n<4) .94f else .82f)
    scale(w/20f,(if(upper) 1 else -1)*length/50f,Offset.Zero) {
        translate(0f,((if(upper) h else 0f)-drop)*50/length-50) {
            val tooth=Path().apply {
                moveTo(2f,43f)
                cubicTo(2f,34f,1f,32f,4f,26f)
                if(n<=3) {
                    cubicTo(6f,19f,7f,2f,10f,2f)
                    cubicTo(13f,2f,14f,19f,16f,26f)
                } else {
                    cubicTo(4f,21f,1f,6f,4f,5f)
                    cubicTo(7f,5f,7f,19f,10f,19f)
                    cubicTo(13f,19f,13f,5f,16f,5f)
                    cubicTo(19f,6f,16f,21f,16f,26f)
                }
                cubicTo(19f,31f,18f,36f,18f,43f)
                if(n==3) lineTo(10f,49f) else if(n>3) {
                    cubicTo(17f,50f,12f,46f,10f,46f)
                    cubicTo(8f,46f,4f,50f,2f,43f)
                } else cubicTo(18f,49f,2f,49f,2f,43f)
                close()
            }
            drawPath(tooth,Brush.verticalGradient(listOf(color.copy(alpha=.45f),color),2f,40f))
            drawPath(tooth,color,style=Stroke(.8f))
            drawLine(Color.White.copy(alpha=.48f),Offset(5f,34f),Offset(5f,41f),1.2f,StrokeCap.Round)
        }
    }
}
