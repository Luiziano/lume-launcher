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

    // Chave nova ("model_v2") para que todos passem a usar o modelo rápido padrão.
    var geminiModel: String
        get() = sp.getString("model_v2", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("model_v2", v.trim().ifBlank { DEFAULT_MODEL }).apply()

    var favorites: List<String>
        get() = sp.getString("favorites", "")!!.split("|").filter { it.isNotBlank() }
        set(v) = sp.edit().putString("favorites", v.joinToString("|")).apply()

    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0L)
        set(v) = sp.edit().putLong("last_update_check", v).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-flash-lite-latest"
    }
}
