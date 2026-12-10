package com.portafoglio.app.sync

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String
)

object AppUpdater {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/MicheleRabesco/Portafoglio/releases/latest"
    private const val LATEST_RELEASE_WEB =
        "https://github.com/MicheleRabesco/Portafoglio/releases/latest"
    private const val APK_ASSET_NAME = "app-debug.apk"

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val rParts = remote.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val cParts = current.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    suspend fun checkForUpdate(currentVersionName: String): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Portafoglio-Android-App")
        }
        val code = conn.responseCode
        if (code == 403) {
            return@withContext checkViaWebJson(currentVersionName)
        }
        if (code !in 200..299) {
            throw IllegalStateException("Errore controllo aggiornamenti ($code)")
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val tagName = json.optString("tag_name", "")
        if (!isNewerVersion(tagName, currentVersionName)) return@withContext null

        val assets = json.optJSONArray("assets") ?: return@withContext null
        var apkUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val name = asset.optString("name", "")
            if (name.endsWith(".apk", ignoreCase = true)) {
                apkUrl = asset.optString("browser_download_url", "")
                break
            }
        }
        if (apkUrl.isNullOrBlank()) return@withContext null

        AppUpdateInfo(
            versionName = tagName.removePrefix("v"),
            downloadUrl = apkUrl,
            releaseNotes = json.optString("body", "")
        )
    }

    private fun checkViaWebJson(currentVersionName: String): AppUpdateInfo? {
        val conn = (URL(LATEST_RELEASE_WEB).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Portafoglio-Android-App")
        }
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("Errore controllo aggiornamenti (${conn.responseCode})")
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val tagName = json.optString("tag_name", "")
        if (tagName.isBlank() || !isNewerVersion(tagName, currentVersionName)) return null
        return AppUpdateInfo(
            versionName = tagName.removePrefix("v"),
            downloadUrl = "https://github.com/MicheleRabesco/Portafoglio/releases/download/$tagName/$APK_ASSET_NAME",
            releaseNotes = ""
        )
    }

    suspend fun downloadAndInstallApk(context: Context, downloadUrl: String) = withContext(Dispatchers.IO) {
        val apkFile = File(context.cacheDir, "portafoglio-update.apk")
        val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "Portafoglio-Android-App")
        }
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("Download fallito (${conn.responseCode})")
        }
        conn.inputStream.use { input ->
            apkFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(installIntent)
        }
    }
}
