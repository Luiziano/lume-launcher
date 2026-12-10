package com.lume.launcher.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.lume.launcher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long)

/** Verifica o GitHub Releases e instala a nova versão por cima (sem perder dados). */
object Updater {

    /**
     * A API do GitHub sem login aceita só 60 consultas por hora por internet (o Wi-Fi da casa toda conta junto).
     * Quando ela recusa, descobre a versão pela página normal de Releases, que não tem esse limite.
     */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        runCatching { fromApi() }.getOrNull() ?: runCatching { fromPage() }.getOrNull()
    }

    private fun fromPage(): Release? {
        val conn = URL("https://github.com/${BuildConfig.GITHUB_REPO}/releases/latest").openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "Lume-Launcher")
            conn.connectTimeout = 15_000; conn.readTimeout = 15_000
            val loc = conn.getHeaderField("Location") ?: return null   // .../releases/tag/v1.21.1
            val tag = loc.substringAfterLast("/tag/", "").takeIf { it.startsWith("v") } ?: return null
            val ver = tag.removePrefix("v")
            return Release(ver, "", "https://github.com/${BuildConfig.GITHUB_REPO}/releases/download/$tag/Lume-$ver.apk", 0L)
        } finally { conn.disconnect() }
    }

    private fun fromApi(): Release? {
        val conn = URL("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest")
            .openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Lume-Launcher")
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            if (conn.responseCode != 200) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) {
                    return Release(
                        version = json.getString("tag_name").removePrefix("v"),
                        notes = json.optString("body", ""),
                        apkUrl = a.getString("browser_download_url"),
                        size = a.optLong("size", 0L)
                    )
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    fun isNewer(remote: String, local: String = BuildConfig.VERSION_NAME): Boolean {
        fun parts(v: String) = v.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 } + listOf(0, 0, 0)
        val r = parts(remote); val l = parts(local)
        for (i in 0 until 3) if (r[i] != l[i]) return r[i] > l[i]
        return false
    }

    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val out = File(context.cacheDir, "update.apk")
            var url = URL(release.apkUrl)
            var conn: HttpURLConnection
            var redirects = 0
            while (true) {
                conn = url.openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("User-Agent", "Lume-Launcher")
                conn.connectTimeout = 20_000
                conn.readTimeout = 60_000
                val code = conn.responseCode
                if (code in 300..399 && redirects < 5) {
                    url = URL(url, conn.getHeaderField("Location")); conn.disconnect(); redirects++
                } else break
            }
            try {
                if (conn.responseCode != 200) error("Falha ao baixar (HTTP ${conn.responseCode})")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.size
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            output.write(buf, 0, n); done += n
                            if (total > 0) onProgress(done.toFloat() / total)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            out
        }

    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("lume.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags)
            session.commit(pi.intentSender)
        }
    }
}
