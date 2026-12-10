package com.lume.launcher.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

data class UsageSummary(
    val today: Long,
    val yesterday: Long,
    val week: Long,
    /** Últimos 7 dias, do mais antigo até hoje. */
    val days: List<Long>,
    val dayLabels: List<String>,
    val top: List<Pair<String, Long>>,
    /** Apps mais usados nos últimos 7 dias (para a IA conhecer a rotina). */
    val weekTop: List<Pair<String, Long>> = emptyList(),
    /** Tempo de uso de hoje por pacote (para mostrar ao lado de cada app na lista). */
    val todayByPkg: Map<String, Long> = emptyMap(),
)

/** Tempo de tela por app, calculado só no aparelho (nada sai do celular). */
object Usage {

    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT)
            context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        else mode == AppOpsManager.MODE_ALLOWED
    }

    fun openSettings(context: Context) {
        val withPkg = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(withPkg) }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun summary(context: Context): UsageSummary {
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val pm0 = context.packageManager
        // Outras telas iniciais (launchers) não contam como uso de app.
        val homes = pm0.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
        val exclude = setOf(context.packageName, "com.android.systemui", "com.android.settings.intelligence") + homes
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val perDay = (6 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            d to usageBetween(usm, start, end, exclude)
        }
        val days = perDay.map { it.second.values.sum() }
        val pm = context.packageManager
        val top = perDay.last().second.entries
            .filter { it.value >= 60_000 }
            .sortedByDescending { it.value }
            .mapNotNull { (pkg, ms) ->
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()?.let { it to ms }
            }
            .take(3)
        val weekTop = perDay.flatMap { it.second.entries }.groupBy({ it.key }, { it.value })
            .mapValues { it.value.sum() }.entries
            .filter { it.value >= 5 * 60_000 }
            .sortedByDescending { it.value }
            .take(8)
            .mapNotNull { (pkg, ms) ->
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()?.let { it to ms }
            }
        return UsageSummary(
            today = days.last(),
            yesterday = days[5],
            week = days.sum(),
            days = days,
            dayLabels = perDay.map { (d, _) -> dayLetter(d.dayOfWeek) },
            top = top,
            weekTop = weekTop,
            todayByPkg = perDay.last().second,
        )
    }

    private fun dayLetter(d: DayOfWeek) = when (d) {
        DayOfWeek.SUNDAY -> "D"; DayOfWeek.MONDAY -> "S"; DayOfWeek.TUESDAY -> "T"
        DayOfWeek.WEDNESDAY -> "Q"; DayOfWeek.THURSDAY -> "Q"; DayOfWeek.FRIDAY -> "S"; DayOfWeek.SATURDAY -> "S"
    }

    private fun usageBetween(usm: UsageStatsManager, start: Long, end: Long, exclude: Set<String>): Map<String, Long> {
        val events = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        val open = HashMap<String, Long>()   // chave: pacote/atividade -> início
        val total = HashMap<String, Long>()  // pacote -> ms
        fun close(key: String, t: Long) {
            open.remove(key)?.let { s ->
                val pkg = key.substringBefore('/')
                total[pkg] = (total[pkg] ?: 0L) + (t - s).coerceAtLeast(0L)
            }
        }
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            val key = "$pkg/${e.className}"
            when (e.eventType) {
                1 -> if (pkg !in exclude && key !in open) open[key] = e.timeStamp        // ACTIVITY_RESUMED
                2, 23 -> close(key, e.timeStamp)                                          // ACTIVITY_PAUSED / STOPPED
                16 -> open.keys.toList().forEach { close(it, e.timeStamp) }               // tela desligada
            }
        }
        val last = minOf(end, System.currentTimeMillis())
        open.keys.toList().forEach { close(it, last) }
        return total
    }

    fun format(ms: Long): String {
        val totalMin = ms / 60_000
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }
}
