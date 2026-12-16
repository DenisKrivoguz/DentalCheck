package com.dentalcheck.app

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal const val RELEASE_REPO = "DenisKrivoguz/DentalCheck"
internal const val RELEASE_APK = "DentalCheck.apk"

internal data class UpdateRelease(val version: String, val size: Long, val digest: String) {
    val url get() = "https://github.com/$RELEASE_REPO/releases/download/v$version/$RELEASE_APK"

    init {
        versionParts(version)
        require(size in 1..128L*1024*1024)
        require(digest.matches(Regex("sha256:[0-9a-f]{64}")))
    }
}

private fun versionParts(value: String): List<Int> {
    require(value.matches(Regex("[0-9]{1,6}([.][0-9]{1,6}){2}")))
    return value.split('.').map { it.toInt() }
}

internal fun isUpgrade(candidate: String, installed: String): Boolean {
    val a = versionParts(candidate)
    val b = versionParts(installed)
    return a.zip(b).firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: false
}

internal fun UpdateRelease.verifyStream(input: InputStream, output: OutputStream? = null,
                                        progress: (Int) -> Unit = {}) {
    val md = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var last = -1
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        check(total <= size)
        md.update(buffer, 0, n)
        output?.write(buffer, 0, n)
        val percent = (total * 100 / size).toInt()
        if (last != percent) progress(percent)
        last = percent
    }
    check(total == size && digest == "sha256:" + md.digest().joinToString("") { "%02x".format(it) })
}
