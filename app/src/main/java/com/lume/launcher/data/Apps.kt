package com.lume.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(
    val label: String,
    val pkg: String,
    val cls: String,
    val icon: ImageBitmap,
    val category: String = AppCategory.UTIL,
) {
    val key get() = "$pkg/$cls"
}

/** Pastas automáticas da tela de apps (estilo Biblioteca de Apps do iPhone). */
object AppCategory {
    const val SOCIAL = "Social"
    const val FUN = "Entretenimento"
    const val MONEY = "Finanças"
    const val SHOP = "Compras e comida"
    const val TRAVEL = "Mapas e transporte"
    const val PHOTO = "Fotos e câmera"
    const val WORK = "Produtividade"
    const val GAME = "Jogos"
    const val UTIL = "Utilidades"

    val ORDER = listOf(SOCIAL, FUN, MONEY, SHOP, WORK, TRAVEL, PHOTO, GAME, UTIL)

    private val rules: List<Pair<String, List<String>>> = listOf(
        UTIL to listOf(
            "googlequicksearchbox", "deskclock", "clock", "calculator", "calendar.widget", "com.android.settings",
            "documentsui", "files", "vending", "com.android.stk", "simtoolkit", "weather", "flashlight",
        ),
        SOCIAL to listOf(
            "whatsapp", "telegram", "instagram", "facebook", "messenger", "twitter", "com.x.android", "tiktok",
            "musically", "snapchat", "discord", "linkedin", "reddit", "pinterest", "kwai", "signal", "threads",
            "messaging", "mms", "dialer", "contacts", "com.android.phone", "telefone", "mensagens", "contatos", "bereal", "tinder", "bumble",
        ),
        FUN to listOf(
            "youtube", "netflix", "spotify", "primevideo", "avod", "disney", "hbo", "wbd", "globo", "deezer",
            "twitch", "music", "crunchyroll", "pluto", "podcast", "audible", "kindle", "paramount", "radio",
        ),
        MONEY to listOf(
            "com.nu.", "nubank", "itau", "bradesco", "santander", "caixa", "br.com.bb", "bancointer",
            "picpay", "mercadopago", "c6bank", "pagseguro", "pagbank", "neon", "wallet", "bank", "banco", "binance",
            "xpi", "btg", "sicoob", "sicredi", "nomad", "wise", "paypal", "serasa", "nubank",
        ),
        SHOP to listOf(
            "ifood", "mercadolibre", "mercadolivre", "amazon.mshop", "shopee", "aliexpress", "magalu", "luizalabs",
            "americanas", "shein", "rappi", "ubereats", "temu", "olx", "casasbahia", "zedelivery", "kfc", "mcdonalds",
            "burgerking", "netshoes", "carrefour", "ubercab.eats", "shop",
        ),
        TRAVEL to listOf(
            "maps", "waze", "ubercab", "com.ubercab", "taxis99", "99app", "airbnb", "booking", "latam", "voegol",
            "azul", "decolar", "moovit", "cittamobi", "indrive", "blablacar",
        ),
        PHOTO to listOf("camera", "câmera", "photos", "gallery", "galeria", "snapseed", "lightroom", "capcut", "inshot", "picsart", "canva"),
        WORK to listOf(
            "gmail", "email", "mail", "calendar", "agenda", "drive", "docs", "sheets", "slides", "keep", "notes",
            "office", "outlook", "teams", "notion", "word", "excel", "powerpoint", "zoom", "meet", "classroom",
            "todo", "tasks", "evernote", "trello", "slack", "chatgpt", "gemini", "claude", "translate", "chrome",
            "browser", "firefox", "edge", "opera", "brave",
        ),
    )

    fun of(pkg: String, label: String, info: ApplicationInfo?): String {
        val p = pkg.lowercase()
        val l = label.lowercase()
        // Jogos são marcados pelo próprio app.
        if (info != null && (info.category == ApplicationInfo.CATEGORY_GAME ||
                @Suppress("DEPRECATION") (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0)) return GAME
        for ((cat, keys) in rules) if (keys.any { p.contains(it) || l.contains(it) }) return cat
        return when (info?.category) {
            ApplicationInfo.CATEGORY_SOCIAL -> SOCIAL
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_NEWS -> FUN
            ApplicationInfo.CATEGORY_IMAGE -> PHOTO
            ApplicationInfo.CATEGORY_MAPS -> TRAVEL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> WORK
            else -> UTIL
        }
    }
}

object Apps {
    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { ri ->
                val icon = runCatching { ri.loadIcon(pm).toBitmap(112, 112).asImageBitmap() }
                    .getOrElse { android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap() }
                val label = ri.loadLabel(pm).toString()
                val pkg = ri.activityInfo.packageName
                AppEntry(label, pkg, ri.activityInfo.name, icon, AppCategory.of(pkg, label, ri.activityInfo.applicationInfo))
            }
            .distinctBy { it.key }
            .sortedBy { it.label.lowercase() }
    }

    fun launch(context: Context, app: AppEntry) {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.pkg, app.cls)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { context.startActivity(i) }
    }

    fun openInfo(context: Context, pkg: String) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun uninstall(context: Context, pkg: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
