package com.dentalcheck.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal val Paper = Color(0xFFF3F6FC)
internal val Ink = Color(0xFF102345)
internal val Blue = Color(0xFF174BDD)
internal val Muted = Color(0xFF526681)
internal val Ice = Color(0xFFE6EEFF)
internal val Mint = Color(0xFF63F5E0)
internal val Gold = Color(0xFFFFD05A)
internal val Night = Color(0xFF07152C)
internal val Panel = RoundedCornerShape(22.dp)
internal val Heading = androidx.compose.ui.text.TextStyle(
    fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp
)

@Composable
internal fun Glyph(id: Int, tint: Color = Blue, size: Dp = 24.dp, label: String? = null) {
    Icon(painterResource(id), label, Modifier.size(size), tint)
}

@Composable
internal fun RoundAction(id: Int, label: String, onClick: () -> Unit,
                         bg: Color = Color.White, tint: Color = Ink, enabled: Boolean = true) {
    IconButton(onClick, Modifier.size(48.dp), enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(containerColor = bg)) {
        Glyph(id, if (enabled) tint else Muted, 23.dp, label)
    }
}

@Composable
internal fun TopBar(title: String, back: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundAction(R.drawable.ic_back, "Назад", back)
        Text(title, Modifier.weight(1f), style = Heading)
        end()
    }
}

@Composable
internal fun ContentColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

@Composable
internal fun SafetyNote() {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(R.drawable.ic_info, Muted, 19.dp)
        Text("Предварительная проверка на кариес не заменяет осмотр стоматолога.",
            color = Muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ScannerPanel(open: () -> Unit) {
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val background = Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF1031B6), Color(0xFF1764ED), Color(0xFF143CC9))))
    val launch: @Composable (Modifier) -> Unit = { modifier ->
        Button(open, modifier.heightIn(min = 56.dp), shape = RoundedCornerShape(17.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Blue)) {
            Glyph(R.drawable.ic_scan)
            Spacer(Modifier.width(10.dp))
            Text("Открыть сканер", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
    if (landscape) {
        Row(background, verticalAlignment = Alignment.CenterVertically) {
            ToothIllustration(Modifier.fillMaxWidth(0.46f).aspectRatio(1.81f))
            launch(Modifier.weight(1f).padding(end = 16.dp, top = 14.dp, bottom = 14.dp))
        }
    } else {
        Column(background) {
            ToothIllustration(Modifier.fillMaxWidth().heightIn(max = 250.dp).aspectRatio(1.81f))
            launch(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp))
        }
    }
}

// Everything in this illustration is in a 360 × 200 viewport.
@Composable
private fun ToothIllustration(modifier: Modifier) {
    Canvas(modifier) {
        val s = minOf(size.width / 360f, size.height / 200f)
        translate(center.x - 180*s, center.y - 100*s) {
            scale(s, s, Offset.Zero) {
                val white = Color.White
                val glow = Offset(180f, 104f)
                drawCircle(Brush.radialGradient(listOf(Color(0x994BDEFF),Color.Transparent), glow, 146f), 146f, glow)
                for (i in 0..3) {
                    val r = 109f + 32*i
                    drawCircle(white.copy(alpha = 0.13f - 0.02f*i), r, glow, style = Stroke(0.9f))
                }
                for (i in -10..10) for (j in -4..4) {
                    if (kotlin.math.abs(i) > 5) drawCircle(white.copy(alpha = 0.22f), 0.9f, Offset(180+i*16f,104+j*16f))
                }
                val frame = Path().apply {
                    moveTo(112f,62f); lineTo(112f,47f); quadraticTo(112f,36f,123f,36f); lineTo(139f,36f)
                }
                for (x in listOf(1f,-1f)) for (y in listOf(1f,-1f)) {
                    scale(x,y,glow) { drawPath(frame,white.copy(alpha = 0.88f), style = Stroke(2.6f,cap=StrokeCap.Round)) }
                }
                val tooth = Path().apply {
                    moveTo(178f,43f)
                    cubicTo(152f,33f,131f,36f,128f,66f)
                    cubicTo(125f,84f,139f,97f,141f,114f)
                    cubicTo(145f,146f,154f,169f,163f,164f)
                    cubicTo(172f,159f,164f,115f,180f,115f)
                    cubicTo(196f,115f,188f,159f,198f,164f)
                    cubicTo(210f,170f,217f,135f,220f,114f)
                    cubicTo(223f,97f,237f,83f,233f,62f)
                    cubicTo(229f,37f,210f,32f,190f,41f)
                    quadraticTo(182f,45f,178f,43f); close()
                }
                translate(2f,6f) { drawPath(tooth,Color(0x22131D7B)) }
                drawPath(tooth,Brush.linearGradient(listOf(white,Color(0xFFB5D9FF),Color(0xFF5888ED)),
                    Offset(136f,65f),Offset(221f,138f)))
                clipPath(tooth) {
                    drawCircle(Brush.radialGradient(listOf(white,Color(0xFFEFF8FF),Color(0x00EDF7FF)),
                        Offset(169f,66f),65f), 66f, Offset(169f,66f))
                    val ridge = Path().apply {
                        moveTo(145f,53f)
                        cubicTo(161f,34f,179f,65f,202f,47f)
                        cubicTo(181f,75f,166f,48f,145f,53f)
                    }
                    drawPath(ridge, Brush.verticalGradient(listOf(Color(0xA186B4F7),Color.Transparent),44f,61f))
                    val edge = Path().apply {
                        moveTo(207f,44f); cubicTo(240f,48f,219f,89f,213f,101f)
                        cubicTo(217f,82f,229f,55f,207f,44f)
                    }
                    drawPath(edge,white.copy(alpha=0.7f))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Mint.copy(alpha=0.65f)),80f,103f),
                        Offset(120f,80f), Size(120f,23f))
                    drawRect(Brush.verticalGradient(listOf(Color(0x663B83F8),Color.Transparent),103f,153f),
                        Offset(120f,103f), Size(120f,55f))
                }
                drawPath(tooth,white.copy(alpha=0.65f),style=Stroke(1.3f))
                val beam = Path().apply {
                    moveTo(82f,103f); lineTo(116f,88f); lineTo(244f,88f); lineTo(278f,103f); close()
                }
                drawPath(beam,Brush.verticalGradient(listOf(Mint.copy(alpha=0.03f),Mint.copy(alpha=0.55f)),88f,103f))
                for (w in listOf(12f,6f,2.4f)) {
                    drawLine(if (w<3f) white else Mint.copy(alpha=0.20f),Offset(82f,103f),Offset(278f,103f),w,StrokeCap.Round)
                }
                for (x in listOf(82f,278f)) {
                    val p = Offset(x,103f)
                    drawCircle(Brush.radialGradient(listOf(Mint,Color.Transparent),p,12f),12f,p)
                    drawCircle(white,2.4f,p)
                }
            }
        }
    }
}
