package com.lume.launcher.data

import android.content.Context

/** Configurações simples do app (sobrevivem às atualizações). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("lume", Context.MODE_PRIVATE)

    var accountEmail: String?
        get() = sp.getString("account_email", null)
        set(v) = sp.edit().putString("account_email", v).apply()

    var skippedLogin: Boolean
        get() = sp.getBoolean("skipped_login", false)
        set(v) = sp.edit().putBoolean("skipped_login", v).apply()

    var geminiKey: String
        get() = sp.getString("gemini_key", "") ?: ""
        set(v) = sp.edit().putString("gemini_key", v.trim()).apply()

    var favorites: List<String>
        get() = sp.getString("favorites", "")!!.split("|").filter { it.isNotBlank() }
        set(v) = sp.edit().putString("favorites", v.joinToString("|")).apply()

    var lastUsageSync: Long
        get() = sp.getLong("last_usage_sync", 0L)
        set(v) = sp.edit().putLong("last_usage_sync", v).apply()

    var settingsHintSeen: Boolean
        get() = sp.getBoolean("settings_hint_seen", false)
        set(v) = sp.edit().putBoolean("settings_hint_seen", v).apply()

    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0L)
        set(v) = sp.edit().putLong("last_update_check", v).apply()
}
