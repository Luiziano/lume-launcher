package com.lume.launcher.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.widget.TextView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/** Widgets de outros apps (relógio do Google, clima, agenda…) hospedados na tela inicial da Lume. */
object LumeWidgets {
    private const val HOST_ID = 4242
    @Volatile private var host: AppWidgetHost? = null

    fun host(ctx: Context): AppWidgetHost = host ?: synchronized(this) {
        host ?: AppWidgetHost(ctx.applicationContext, HOST_ID).also { host = it }
    }

    fun manager(ctx: Context): AppWidgetManager = AppWidgetManager.getInstance(ctx)

    fun providers(ctx: Context): List<AppWidgetProviderInfo> = runCatching {
        val pm = ctx.packageManager
        manager(ctx).installedProviders.sortedBy { it.loadLabel(pm).lowercase() }
    }.getOrDefault(emptyList())

    fun start(ctx: Context) { runCatching { host(ctx).startListening() } }
    fun stop(ctx: Context) { runCatching { host(ctx).stopListening() } }
    fun delete(ctx: Context, id: Int) { if (id >= 0) runCatching { host(ctx).deleteAppWidgetId(id) } }
}

@Composable
fun AndroidWidgetView(widgetId: Int, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { c ->
            val info = runCatching { LumeWidgets.manager(c).getAppWidgetInfo(widgetId) }.getOrNull()
            if (info == null) TextView(c).apply { text = "Widget indisponível"; gravity = Gravity.CENTER; setTextColor(android.graphics.Color.WHITE) }
            else LumeWidgets.host(c).createView(c, widgetId, info).apply { setPadding(0, 0, 0, 0) }
        }
    )
}

/**
 * Devolve uma função para adicionar um widget de outro app: pede a permissão do Android
 * (só na primeira vez), abre a configuração do widget se ele tiver, e chama onAdded com o id.
 */
@Composable
fun rememberWidgetAdder(onAdded: (Int) -> Unit): (AppWidgetProviderInfo) -> Unit {
    val ctx = LocalContext.current
    val added by rememberUpdatedState(onAdded)
    var pending by remember { mutableStateOf<Pair<Int, AppWidgetProviderInfo>?>(null) }

    val configure = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val p = pending ?: return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK) added(p.first) else LumeWidgets.delete(ctx, p.first)
        pending = null
    }

    fun configureOrAdd(id: Int, info: AppWidgetProviderInfo) {
        val cfg = info.configure
        if (cfg == null) { added(id); pending = null; return }
        val ok = runCatching {
            configure.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(cfg).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        }.isSuccess
        // Configuração fechada para outros apps: coloca assim mesmo, com o padrão do widget.
        if (!ok) { added(id); pending = null }
    }

    val bind = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val p = pending ?: return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK) configureOrAdd(p.first, p.second)
        else { LumeWidgets.delete(ctx, p.first); pending = null }
    }

    return { info ->
        val id = LumeWidgets.host(ctx).allocateAppWidgetId()
        pending = id to info
        val allowed = runCatching { LumeWidgets.manager(ctx).bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (allowed) configureOrAdd(id, info)
        else bind.launch(
            Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        )
    }
}
