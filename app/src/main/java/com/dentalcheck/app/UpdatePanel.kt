package com.dentalcheck.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.util.Locale

@Composable
internal fun UpdatePanel(updates: Updates) {
    val context = LocalContext.current
    var permissionHint by remember { mutableStateOf(false) }
    fun install() {
        updates.install {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", updates.file)
            context.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
    val permission = rememberLauncherForActivityResult(StartActivityForResult()) {
        permissionHint = !context.packageManager.canRequestPackageInstalls()
        if (!permissionHint) install()
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("DentalCheck " + BuildConfig.VERSION_NAME, fontWeight = FontWeight.Bold)
        val next = updates.release
        if (next != null) {
            val mb = String.format(Locale.forLanguageTag("ru"), "%.1f", next.size / 1e6)
            Text("Версия " + next.version + "  ·  " + mb + " МБ", color = Blue)
            if (updates.progress >= 0) {
                LinearProgressIndicator(progress = { updates.progress / 100f }, modifier = Modifier.fillMaxWidth())
                Text("Загрузка " + updates.progress + " %")
            } else {
                Button({
                    when {
                        !updates.ready -> updates.download()
                        context.packageManager.canRequestPackageInstalls() -> install()
                        else -> runCatching {
                            permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + context.packageName)))
                        }.onFailure { permissionHint = true }
                    }
                }, enabled = !updates.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (updates.ready) "Установить обновление" else "Скачать обновление")
                }
                if (permissionHint && updates.ready)
                    Text("Разрешите установку из DentalCheck в настройках Android.", color = Muted)
            }
        }
        if (updates.message.isNotEmpty()) Text(updates.message, fontSize = 14.sp, color = Muted)
        OutlinedButton({ updates.checkNow() }, Modifier.fillMaxWidth(), enabled = !updates.busy) {
            Text("Проверить обновления")
        }
        Row(Modifier.fillMaxWidth().toggleable(updates.auto, role = Role.Switch, onValueChange = updates::setWifi)
            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Автозагрузка по Wi-Fi", Modifier.weight(1f), fontSize = 14.sp)
            Switch(updates.auto, onCheckedChange = null)
        }
    }
}
