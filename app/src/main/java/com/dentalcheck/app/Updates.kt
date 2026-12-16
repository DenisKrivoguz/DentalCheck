package com.dentalcheck.app

import android.app.Application
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.runtime.*
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private fun <T> fetch(address: String, read: (InputStream) -> T): T {
    val connection = URL(address).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 12_000
        connection.readTimeout = 25_000
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "DentalCheck-Android")
        connection.setRequestProperty("Accept-Encoding", "identity")
        check(connection.responseCode == 200)
        return connection.inputStream.use(read)
    } finally {
        connection.disconnect()
    }
}

private fun latest(): UpdateRelease? = fetch("https://api.github.com/repos/$RELEASE_REPO/releases/latest") { stream ->
    val json = JSONObject(stream.bufferedReader().readText())
    check(!json.getBoolean("draft") && !json.getBoolean("prerelease"))
    val tag = json.getString("tag_name")
    check(tag.startsWith("v"))
    val version = tag.drop(1)
    if (!isUpgrade(version, BuildConfig.VERSION_NAME)) return@fetch null
    val assets = json.getJSONArray("assets")
    val apk = (0 until assets.length()).map(assets::getJSONObject).single {
        it.getString("name") == RELEASE_APK && it.getString("state") == "uploaded"
    }
    UpdateRelease(version, apk.getLong("size"), apk.getString("digest")).also {
        check(it.url == apk.getString("browser_download_url"))
    }
}

@Suppress("DEPRECATION")
private fun Context.checkPackage(file: File, release: UpdateRelease) {
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val current = packageManager.getPackageInfo(packageName, flags)
    val next = checkNotNull(packageManager.getPackageArchiveInfo(file.absolutePath, flags))
    check(next.packageName == packageName && next.versionName == release.version)
    check(PackageInfoCompat.getLongVersionCode(next) > PackageInfoCompat.getLongVersionCode(current))
    fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= 28)
        signingInfo?.apkContentsSigners.orEmpty().toSet() else signatures.orEmpty().toSet()
    val trusted = current.signers()
    check(trusted.isNotEmpty() && next.signers() == trusted)
}

internal class Updates(private val app: Application, private val scope: CoroutineScope) {
    val supported = app.packageName == "com.dentalcheck.app"
    private val dir = File(app.cacheDir, "updates")
    val file = File(dir, RELEASE_APK)
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    var auto by mutableStateOf(prefs.getBoolean("wifi", true))
        private set
    var release by mutableStateOf<UpdateRelease?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var progress by mutableIntStateOf(-1)
        private set

    private fun wifi(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return false
        return !cm.isActiveNetworkMetered &&
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    fun setWifi(value: Boolean) {
        auto = value
        prefs.edit().putBoolean("wifi", value).apply()
        if (value && release != null && !busy && !ready && wifi()) download()
    }

    fun checkNow(manual: Boolean = true) {
        if (!supported || busy) return
        val last = prefs.getLong("last", 0)
        if (!manual && System.currentTimeMillis() - last in 0L until 6*3600_000L && !prefs.getBoolean("pending", false)) return
        busy = true
        message = "Проверяем обновления…"
        scope.launch {
            try {
                val next = withContext(Dispatchers.IO) { latest() }
                val cached = withContext(Dispatchers.IO) {
                    if (next == null) {
                        file.delete()
                        false
                    } else file.exists() && runCatching { validate(next) }.isSuccess
                }
                ready = cached
                release = next
                prefs.edit().putLong("last", System.currentTimeMillis()).putBoolean("pending", next != null).apply()
                message = if (next == null) "Установлена последняя версия" else ""
                if (next != null && !cached && auto && wifi()) transfer(next)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Не удалось проверить обновления. Проверьте подключение к интернету."
            } finally { busy = false }
        }
    }

    fun download() {
        val next = release ?: return
        if (busy || ready) return
        busy = true
        scope.launch {
            try { transfer(next) } finally { busy = false }
        }
    }

    private fun validate(next: UpdateRelease) {
        file.inputStream().use { next.verifyStream(it) }
        app.checkPackage(file, next)
    }

    private suspend fun transfer(next: UpdateRelease) {
        message = ""
        progress = 0
        try {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                val part = File(dir, "pending.apk")
                try {
                    fetch(next.url) { source ->
                        part.outputStream().use { dest ->
                            next.verifyStream(source, dest) { p ->
                                ensureActive()
                                progress = p
                            }
                        }
                    }
                    app.checkPackage(part, next)
                    check(part.renameTo(file))
                } finally { part.delete() }
            }
            ready = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Не удалось загрузить или проверить APK. Повторите попытку."
        } finally { progress = -1 }
    }

    fun install(start: () -> Unit) {
        val next = release ?: return
        if (busy || !ready) return
        busy = true
        message = "Проверяем файл…"
        scope.launch {
            try {
                withContext(Dispatchers.IO) { validate(next) }
                message = ""
                start()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ready = false
                message = "Не удалось открыть обновление. Скачайте его ещё раз."
            } finally { busy = false }
        }
    }
}
