package com.skdigitalcybercafe.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

data class AppUpdate(val versionName: String, val versionCode: Long, val downloadUrl: String)

object AppUpdater {
    private const val RELEASES_API = "https://api.github.com/repos/shivangkumar13-del/sk-digital-cyber-cafe/releases?per_page=20"
    private const val APK_ASSET = "sk-digital-native-release.apk"
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun check(context: Context): AppUpdate? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(RELEASES_API)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "SK-Digital-Android-Updater")
            .get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("अपडेट सर्वर अभी उपलब्ध नहीं है।")
            val releases = JSONArray(response.body?.string().orEmpty())
            val installed = context.packageManager.getPackageInfo(context.packageName, 0)
            val installedCode = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode else @Suppress("DEPRECATION") installed.versionCode.toLong()
            // Stable installs must never be offered prerelease builds. Beta/test installs
            // may receive newer prereleases so controlled testing can continue.
            val installedVersionName = installed.versionName.orEmpty()
            val installedIsBeta = installedVersionName.contains("beta", ignoreCase = true) ||
                installedVersionName.contains("test", ignoreCase = true)
            var best: AppUpdate? = null
            for (i in 0 until releases.length()) {
                val release = releases.optJSONObject(i) ?: continue
                if (release.optBoolean("draft", true)) continue
                if (!installedIsBeta && release.optBoolean("prerelease", false)) continue
                val versionName = release.optString("tag_name").removePrefix("v")
                val versionCode = Regex("SK_VERSION_CODE=(\\d+)")
                    .find(release.optString("body"))?.groupValues?.get(1)?.toLongOrNull() ?: continue
                if (versionCode <= installedCode || (best != null && versionCode <= best!!.versionCode)) continue
                val assets = release.optJSONArray("assets") ?: continue
                var downloadUrl = ""
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    if (asset.optString("name") == APK_ASSET) {
                        downloadUrl = asset.optString("browser_download_url")
                        break
                    }
                }
                if (downloadUrl.startsWith("https://github.com/shivangkumar13-del/sk-digital-cyber-cafe/releases/download/")) {
                    best = AppUpdate(versionName, versionCode, downloadUrl)
                }
            }
            best
        }
    }

    suspend fun downloadAndInstall(context: Context, update: AppUpdate) = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settings)
            throw IOException("इस ऐप के लिए Install unknown apps की अनुमति दें, फिर अपडेट बटन दबाएँ।")
        }
        val request = Request.Builder()
            .url(update.downloadUrl)
            .header("User-Agent", "SK-Digital-Android-Updater")
            .get().build()
        val folder = File(context.cacheDir, "updates")
        if (!folder.exists() && !folder.mkdirs()) throw IOException("अपडेट फोल्डर नहीं बन सका।")
        val apk = File(folder, "sk-digital-update.apk")
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("APK डाउनलोड नहीं हो सका।")
            val bytes = response.body?.bytes() ?: throw IOException("डाउनलोड खाली है।")
            if (bytes.isEmpty() || bytes.size > 100 * 1024 * 1024) throw IOException("APK फाइल का आकार सही नहीं है।")
            apk.writeBytes(bytes)
        }
        val archive = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
            ?: throw IOException("डाउनलोड की गई APK सही नहीं है।")
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else @Suppress("DEPRECATION") archive.versionCode.toLong()
        if (archive.packageName != context.packageName || archiveCode != update.versionCode)
            throw IOException("APK की पहचान या संस्करण मेल नहीं खाता।")
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", apk)
        val install = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(install)
    }
}
