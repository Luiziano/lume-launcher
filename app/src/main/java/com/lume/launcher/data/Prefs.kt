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

    /** Último backup (na nuvem ou em arquivo), em ms. */
    var lastBackup: Long
        get() = sp.getLong("last_backup", 0L)
        set(v) = sp.edit().putLong("last_backup", v).apply()

    /** Já perguntou se quer restaurar o backup da nuvem nesta conta. */
    var restoreAsked: Boolean
        get() = sp.getBoolean("restore_asked", false)
        set(v) = sp.edit().putBoolean("restore_asked", v).apply()

    /** A Lume responde falando quando a pergunta foi por voz. */
    var voiceSpeak: Boolean
        get() = sp.getBoolean("voice_speak", true)
        set(v) = sp.edit().putBoolean("voice_speak", v).apply()

    /** Apps que a pessoa decidiu manter (não aparecem mais na limpeza). */
    var cleanupKeep: Set<String>
        get() = sp.getStringSet("cleanup_keep", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("cleanup_keep", v).apply()

    /** Voz da Lume: "natural" (Gemini) ou "android" (voz do celular). */
    var voiceEngine: String
        get() = sp.getString("voice_engine", "natural") ?: "natural"
        set(v) = sp.edit().putString("voice_engine", v).apply()

    var naturalVoice: String
        get() = sp.getString("natural_voice", "Kore") ?: "Kore"
        set(v) = sp.edit().putString("natural_voice", v).apply()

    var androidVoice: String?
        get() = sp.getString("android_voice", null)
        set(v) = sp.edit().putString("android_voice", v).apply()

    var voiceRate: Float
        get() = sp.getFloat("voice_rate", 1.05f)
        set(v) = sp.edit().putFloat("voice_rate", v).apply()

    /** Modo conversa: envia sozinho quando você para de falar e volta a ouvir depois da resposta. */
    var conversationMode: Boolean
        get() = sp.getBoolean("conversation_mode", false)
        set(v) = sp.edit().putBoolean("conversation_mode", v).apply()

    /** Ficar ouvindo a palavra "Lume" (com a tela ligada). */
    var hotword: Boolean
        get() = sp.getBoolean("hotword", false)
        set(v) = sp.edit().putBoolean("hotword", v).apply()

    /** A Lume toca em "enviar" sozinha, sem perguntar, depois de escrever a mensagem. */
    var autoSend: Boolean
        get() = sp.getBoolean("auto_send", false)
        set(v) = sp.edit().putBoolean("auto_send", v).apply()

    /** Continua ouvindo o "Lume" com a tela desligada (gasta mais bateria). */
    var hotwordScreenOff: Boolean
        get() = sp.getBoolean("hotword_screen_off", false)
        set(v) = sp.edit().putBoolean("hotword_screen_off", v).apply()

    /** Só acorda com "Lume, Lume" (duas vezes), para quase nunca ativar sozinha. */
    var hotwordDouble: Boolean
        get() = sp.getBoolean("hotword_double", false)
        set(v) = sp.edit().putBoolean("hotword_double", v).apply()

    /** Apps que a Lume pode controlar pela Acessibilidade (pacotes). */
    var allowedApps: Set<String>
        get() = sp.getStringSet("allowed_apps", null) ?: setOf("com.whatsapp", "com.whatsapp.w4b")
        set(v) = sp.edit().putStringSet("allowed_apps", v).apply()

    /** Apps que o usuário proibiu a Lume de ver ou mexer (além de bancos, galeria e senhas, que são sempre proibidos). */
    var blockedApps: Set<String>
        get() = sp.getStringSet("blocked_apps", null) ?: emptySet()
        set(v) = sp.edit().putStringSet("blocked_apps", v).apply()

    /** A Lume aprende com o seu uso (onde você toca em cada app). Fica só no celular. */
    var learning: Boolean
        get() = sp.getBoolean("learning", true)
        set(v) = sp.edit().putBoolean("learning", v).apply()

    /** Sensibilidade do "Lume": 0 = baixa (quase nunca ativa sozinha), 1 = normal, 2 = alta (acorda mais fácil). */
    var hotwordSensitivity: Int
        get() = sp.getInt("hotword_sensitivity", 1)
        set(v) = sp.edit().putInt("hotword_sensitivity", v.coerceIn(0, 2)).apply()

    // ---- Outras IAs (reserva quando a cota de uma acaba) ----
    var groqKey: String
        get() = sp.getString("groq_key", "") ?: ""
        set(v) = sp.edit().putString("groq_key", v.trim()).apply()
    var openrouterKey: String
        get() = sp.getString("openrouter_key", "") ?: ""
        set(v) = sp.edit().putString("openrouter_key", v.trim()).apply()
    var customAiUrl: String
        get() = sp.getString("custom_ai_url", "") ?: ""
        set(v) = sp.edit().putString("custom_ai_url", v.trim()).apply()
    var customAiKey: String
        get() = sp.getString("custom_ai_key", "") ?: ""
        set(v) = sp.edit().putString("custom_ai_key", v.trim()).apply()
    var customAiModel: String
        get() = sp.getString("custom_ai_model", "") ?: ""
        set(v) = sp.edit().putString("custom_ai_model", v.trim()).apply()
    /** Chaves das outras IAs (NVIDIA, Mistral, Cohere, Cloudflare…), guardadas só no celular. */
    fun aiKey(name: String): String = sp.getString("ai_key_$name", "") ?: ""
    fun setAiKey(name: String, v: String) = sp.edit().putString("ai_key_$name", v.trim()).apply()

    /** Visual da lista de apps (estilo, colunas, tamanho dos ícones…). */
    var drawerLook: DrawerLook
        get() = DrawerLook.fromJson(sp.getString("drawer_look", null))
        set(v) = sp.edit().putString("drawer_look", v.toJson()).apply()

    /** Como a pessoa montou a tela inicial (widgets, posições, estilo). */
    var homeLayout: HomeLayout
        get() = HomeLayout.fromJson(sp.getString("home_layout", null))
        set(v) = sp.edit().putString("home_layout", v.toJson()).apply()
}
