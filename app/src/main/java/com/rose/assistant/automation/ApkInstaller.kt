package com.rose.assistant.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/** Готовый APK из GitHub Actions: достать из zip и открыть системный установщик. */
object ApkInstaller {

    fun unzipApk(context: Context, zip: File): File? {
        val dir = File(context.cacheDir, "apk").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        var apk: File? = null
        runCatching {
            ZipInputStream(zip.inputStream()).use { stream ->
                while (true) {
                    val entry = stream.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (!entry.name.endsWith(".apk", ignoreCase = true)) continue
                    val out = File(dir, "rose-update.apk")
                    FileOutputStream(out).use { output -> stream.copyTo(output) }
                    apk = out
                }
            }
        }
        return apk?.takeIf { it.length() > 0 }
    }

    fun install(context: Context, apk: File): Boolean = runCatching {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            apk,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
