package com.lume.launcher.data

import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/** Um app instalado que a pessoa não abre há muito tempo. lastUsed = 0: não aparece no histórico do celular. */
data class UnusedApp(
    val pkg: String,
    val label: String,
    val icon: ImageBitmap,
    val lastUsed: Long,
    val installedAt: Long,
    val bytes: Long,
) {
    val idleDays: Long get() = (System.currentTimeMillis() - (if (lastUsed > 0) lastUsed else installedAt)) / DAY
}

private const val DAY = 24 * 60 * 60 * 1000L

/**
 * Limpeza: apps que não são abertos há [days] dias. Usa o mesmo acesso de "Tempo de tela"
 * (histórico de uso do Android) e calcula quanto espaço cada um ocupa. Nada sai do celular.
 */
object Cleanup {
    const val DAYS = 30

    fun unused(ctx: Context, keep: Set<String>, days: Int = DAYS): List<UnusedApp> {
        val pm = ctx.packageManager
        val now = System.currentTimeMillis()
        val limit = now - days * DAY
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        // O Android guarda o histórico por até ~2 anos (somado por ano/mês/semana/dia).
        val stats = runCatching { usm.queryAndAggregateUsageStats(now - 730 * DAY, now) }.getOrDefault(emptyMap())
        val storage = ctx.getSystemService(StorageStatsManager::class.java)
        val homes = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet()

        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { ai ->
                ai.packageName != ctx.packageName && ai.packageName !in keep && ai.packageName !in homes &&
                    ai.flags and ApplicationInfo.FLAG_SYSTEM == 0 // apps do sistema não dá para desinstalar
            }
            .mapNotNull { ai ->
                val pkg = ai.packageName
                val installed = runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(now)
                if (installed > limit) return@mapNotNull null // instalado há pouco tempo
                val s = stats[pkg]
                var last = s?.lastTimeUsed ?: 0L
                if (s != null && Build.VERSION.SDK_INT >= 29) last = maxOf(last, s.lastTimeVisible)
                if (last < 31_536_000_000L) last = 0L // datas "zeradas" (1970) = sem registro
                if (last > limit) return@mapNotNull null
                val bytes = runCatching {
                    val st = storage.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
                    st.appBytes + st.dataBytes + st.cacheBytes
                }.getOrDefault(0L)
                val icon = runCatching { pm.getApplicationIcon(ai).toBitmap(112, 112).asImageBitmap() }
                    .getOrElse { android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap() }
                UnusedApp(pkg, pm.getApplicationLabel(ai).toString(), icon, last, installed, bytes)
            }
            .sortedWith(compareByDescending<UnusedApp> { it.bytes }.thenByDescending { it.idleDays })
    }

    fun size(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> "%.1f GB".format(bytes / 1_000_000_000.0).replace('.', ',')
        bytes >= 1_000_000L -> "${bytes / 1_000_000} MB"
        bytes > 0 -> "${maxOf(1, bytes / 1_000)} KB"
        else -> ""
    }

    fun idleText(a: UnusedApp): String = when {
        a.lastUsed == 0L -> "Sem uso registrado"
        a.idleDays >= 60 -> "Não abre há ${a.idleDays / 30} meses"
        else -> "Não abre há ${a.idleDays} dias"
    }
}
