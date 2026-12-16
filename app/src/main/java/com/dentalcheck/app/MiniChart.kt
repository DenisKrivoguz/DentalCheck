package com.dentalcheck.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
internal fun MiniChart(coverage:Coverage, current:Set<Int>, compact:Boolean=false) {
    val title="Распознано зубов · ${coverage.count}"
    val description=coverage.views.entries.sortedBy { it.key }.joinToString(". ") { (id,views) ->
        "$id " + views.joinToString { it.label }
    }
    Column(Modifier.widthIn(max=450.dp).fillMaxWidth().background(Ink,Panel)
        .padding(horizontal=if(compact) 10.dp else 14.dp,vertical=10.dp),
        verticalArrangement=Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically) {
            Text(title,color=Color.White,fontWeight=FontWeight.Bold,fontSize=if(compact) 13.sp else 15.sp)
            Text("${coverage.angles.size} из 5 ракурсов",color=Color(0xFFBDCCE2),fontSize=12.sp)
        }
        Column(Modifier.fillMaxWidth().semantics { contentDescription=description },
            verticalArrangement=Arrangement.spacedBy(2.dp)) {
            for (upper in listOf(true,false)) Row(Modifier.fillMaxWidth()) {
                for (i in 0..15) {
                    val id=chartNumber(i,upper)
                    val color=when {
                        id%10==8 -> Color(0xFF304668)
                        coverage.views[id].orEmpty().size>1 -> Color.White
                        id in coverage.views -> Mint
                        else -> NoData
                    }
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                        val active=if(id in current) Color(0xFF7DB6FF) else Color.Transparent
                        if(upper) Box(Modifier.fillMaxWidth(.65f).height(3.dp).background(active,CircleShape))
                        Canvas(Modifier.fillMaxWidth().height(if(compact) 30.dp else 40.dp)) {
                            drawChartTooth(id%10,upper,color)
                        }
                        if(!upper) Box(Modifier.fillMaxWidth(.65f).height(3.dp).background(active,CircleShape))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            for ((color,label) in listOf(NoData to "Нет данных",Mint to "1 ракурс", Color.White to "2 и более")) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(color,CircleShape))
                    Spacer(Modifier.width(4.dp))
                    Text(label,fontSize=if(compact) 11.sp else 12.sp,lineHeight=16.sp,color=Color.White)
                }
            }
        }
    }
}
