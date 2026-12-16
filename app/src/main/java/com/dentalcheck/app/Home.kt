package com.dentalcheck.app

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.text.SimpleDateFormat
import java.util.*

internal fun Float.score() = "%.2f".format(Locale.forLanguageTag("ru"), this)
internal fun Long.date() = SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("ru")).format(Date(this))
internal fun zones(n: Int) = when(n) {
    0 -> "Нет отметок"
    1 -> "1 зона"
    2, 3, 4 -> "$n зоны"
    else -> "$n зон"
}

@Composable
internal fun Home(session: ScanSession, camera: () -> Unit, gallery: () -> Unit, video: () -> Unit, demo: () -> Unit) {
    ContentColumn {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)), Alignment.Center) {
                Image(painterResource(R.drawable.scan_art), null, Modifier.fillMaxSize())
            }
            androidx.compose.foundation.text.BasicText("DentalCheck", Modifier.weight(1f).padding(start = 9.dp),
                style = Heading.copy(color = Ink, letterSpacing = (-0.8).sp), maxLines = 1,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(14.sp, 23.sp))
            RoundAction(R.drawable.ic_history, "История проверок", { session.screen = Screen.History })
            Spacer(Modifier.width(6.dp))
            RoundAction(R.drawable.ic_adjust, "Настройки и обновления", { session.sheet = Sheet.Settings })
        }
        session.updates.release?.let { next ->
            FilledTonalButton({ session.sheet = Sheet.Settings }, Modifier.fillMaxWidth()) {
                Text("Обновление " + next.version + when {
                    session.updates.ready -> " готово к установке"
                    session.updates.progress >= 0 -> "  ·  " + session.updates.progress + " %"
                    else -> " доступно"
                })
            }
        }
        ScannerPanel(camera)
        if(session.shots.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().clip(Panel).background(Ink).clickable { session.screen=Screen.Map }.padding(16.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Image(painterResource(R.drawable.scan_art), null, Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)))
                Column(Modifier.weight(1f)) {
                    Text(if(Angle.Partial in session.angles) "Моя проверка" else "Карта зубов",color=Color.White,fontWeight=FontWeight.Bold)
                    Text(session.angles.summary(),color=Mint,fontSize=14.sp)
                }
                Glyph(R.drawable.ic_right,Mint,19.dp)
            }
        }
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Из галереи", Modifier.weight(1f), style = Heading)
                TextButton({ session.sheet = Sheet.Tips }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Glyph(R.drawable.ic_help, size = 17.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("Как снять", fontWeight = FontWeight.SemiBold)
                }
            }
            ImportActions(gallery,video)
        }
        CheckRow(null, "Пример проверки", demo)
        SafetyNote()
        if (session.mode != Mode.Normal) {
            TextButton({ session.sheet = Sheet.Settings }) {
                Text("Режим «${session.mode.title}»")
            }
        }
        Credits()
    }
}

@Composable
internal fun CheckRow(check: ImageScanResult?, title: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Panel).background(Color.White).clickable(onClick = open)
        .padding(13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val frame = Modifier.size(62.dp).clip(RoundedCornerShape(13.dp))
        if (check == null) Box(frame.background(Blue),contentAlignment=Alignment.Center) {
            Image(painterResource(R.drawable.scan_art), null, Modifier.fillMaxSize())
        }
        else Image(check.bitmap.asImageBitmap(), null, frame, contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(if (check == null) "Карта зубов и отметки" else
                "${check.timestamp.date()}  ·  ${zones(check.detections.size)}", color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
        Glyph(R.drawable.ic_right, Muted, 19.dp)
    }
}

@Composable
private fun Credits() {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.sfedu_logo), "ЮФУ", Modifier.width(94.dp).height(32.dp))
        TextButton({
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/d_krivoguz"))) }
                .onFailure { Toast.makeText(context, "Не удалось открыть Telegram", Toast.LENGTH_SHORT).show() }
        }) {
            Glyph(R.drawable.ic_telegram, Color.Unspecified, 20.dp, "Telegram")
            Spacer(Modifier.width(6.dp))
            Text("@d_krivoguz", color = Muted)
        }
    }
}

@Composable
internal fun Options(sheet: Sheet, updates: Updates, mode: Mode, change: (Mode) -> Unit, dismiss: () -> Unit) {
    val settings = sheet == Sheet.Settings
    AlertDialog(onDismissRequest = dismiss,
        title = { Text(if (settings) "Настройки" else "Как снять зубы", style = Heading) },
        confirmButton = { TextButton(dismiss) { Text("Готово") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (settings) {
                    if (updates.supported) {
                        UpdatePanel(updates)
                        HorizontalDivider(color = Ice)
                    }
                    Text("Чувствительность", fontWeight = FontWeight.Bold)
                    Mode.entries.forEach { item ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (item == mode) Ice else Paper).clickable { change(item) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, color = Ink, fontWeight = FontWeight.Bold)
                                Text(item.description, color = Muted, fontSize = 13.sp)
                            }
                            if (item == mode) Glyph(R.drawable.ic_tick, label = "Выбран")
                        }
                    }
                } else {
                    Text("Расположите зубы в центре рамки.")
                    Text("Уберите блики и тени. Если темно, включите фонарик.")
                    Text("Держите телефон ровно. Если снимок нечёткий, немного отодвиньте камеру.")
                    Text("Медленно ведите камеру вдоль зубов. Следите за картой и задерживайтесь на серых участках.")
                    Text("Для проверки из галереи выберите оригинал без надписей и зеркального отражения.")
                    Text("Карта показывает постоянные зубы, кроме зубов мудрости. Разные ракурсы не гарантируют, что видны все поверхности.")
                }
            }
        })
}
