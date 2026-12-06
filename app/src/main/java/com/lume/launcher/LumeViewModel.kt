package com.lume.launcher

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lume.launcher.ai.Gemini
import com.lume.launcher.data.AppEntry
import com.lume.launcher.data.Apps
import com.lume.launcher.data.ChatMessage
import com.lume.launcher.data.Db
import com.lume.launcher.data.Memory
import com.lume.launcher.data.Prefs
import com.lume.launcher.data.Usage
import com.lume.launcher.data.UsageSummary
import com.lume.launcher.update.Release
import com.lume.launcher.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Screen { Login, Home, Drawer, Chat, Settings }

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
}

class LumeViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val db = Db(app)

    var account by mutableStateOf(prefs.accountEmail)
        private set
    var screen by mutableStateOf(if (prefs.accountEmail == null && !prefs.skippedLogin) Screen.Login else Screen.Home)
    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var favorites by mutableStateOf(prefs.favorites)
        private set
    val messages = mutableStateListOf<ChatMessage>()
    var memories by mutableStateOf<List<Memory>>(emptyList())
        private set
    var thinking by mutableStateOf(false)
        private set
    /** Texto da resposta chegando aos poucos (streaming). */
    var streamingText by mutableStateOf<String?>(null)
        private set
    var thinkingSince by mutableStateOf(0L)
        private set
    var geminiKey by mutableStateOf(prefs.geminiKey)
        private set
    var geminiModel by mutableStateOf(prefs.geminiModel)
        private set
    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    var checkingUpdate by mutableStateOf(false)
        private set
    var toast by mutableStateOf<String?>(null)
    var hasUsageAccess by mutableStateOf(false)
        private set
    var usage by mutableStateOf<UsageSummary?>(null)
        private set

    /** Aumenta quando o botão Home é tocado: a tela inicial volta para a primeira página. */
    var homeTick by mutableStateOf(0)

    /** Aba de música (YouTube) ao lado da tela inicial. */
    val music = com.lume.launcher.music.MusicState(app, viewModelScope) { toast = it }

    private val userKey get() = account ?: "local"

    val firstName: String?
        get() = account?.substringBefore("@")
            ?.split('.', '_', '-')?.firstOrNull()
            ?.filter { it.isLetter() }
            ?.takeIf { it.isNotBlank() }
            ?.lowercase()?.replaceFirstChar { it.uppercase() }

    /** A IA já vem pronta no APK; uma chave salva manualmente (versões antigas) só é usada se o APK não tiver. */
    private val apiKey get() = BuildConfig.GEMINI_API_KEY.ifBlank { geminiKey }
    val aiReady get() = apiKey.isNotBlank()

    init {
        Gemini.androidPackage = app.packageName
        Gemini.androidCertSha1 = signingSha1(app)
        com.lume.launcher.music.YouTube.androidPackage = app.packageName
        com.lume.launcher.music.YouTube.androidCertSha1 = Gemini.androidCertSha1
        reloadUserData()
    }

    // ---------- Conta ----------
    fun onAccountChosen(email: String) {
        prefs.accountEmail = email
        account = email
        viewModelScope.launch(Dispatchers.IO) { db.upsertUser(email, firstName) }
        reloadUserData()
        screen = Screen.Home
    }

    fun skipLogin() {
        prefs.skippedLogin = true
        screen = Screen.Home
    }

    fun logout() {
        prefs.accountEmail = null
        prefs.skippedLogin = false
        account = null
        reloadUserData()
        screen = Screen.Login
    }

    private fun reloadUserData() {
        val user = userKey
        viewModelScope.launch {
            val (msgs, mems) = withContext(Dispatchers.IO) { db.messages(user) to db.memories(user) }
            messages.clear(); messages.addAll(msgs)
            memories = mems
        }
    }

    // ---------- Tempo de uso ----------
    fun refreshUsage() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            hasUsageAccess = Usage.hasAccess(app)
            if (hasUsageAccess) usage = withContext(Dispatchers.IO) { runCatching { Usage.summary(app) }.getOrNull() }
        }
    }

    // ---------- Apps ----------
    fun refreshApps() {
        viewModelScope.launch {
            apps = withContext(Dispatchers.IO) { Apps.load(getApplication()) }
        }
    }

    fun isFavorite(app: AppEntry) = app.key in favorites

    fun toggleFavorite(app: AppEntry) {
        favorites = if (isFavorite(app)) favorites - app.key else favorites + app.key
        prefs.favorites = favorites
    }

    // ---------- IA ----------
    fun saveModel(model: String) {
        prefs.geminiModel = model
        geminiModel = prefs.geminiModel
        toast = "Modelo da IA salvo"
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || thinking) return
        val user = userKey
        viewModelScope.launch {
            messages.add(withContext(Dispatchers.IO) { db.addMessage(user, "user", t) })
            if (!aiReady) {
                messages.add(ChatMessage(-1, "model", "A IA ainda não está ativada nesta versão. Atualize a Lume para a versão mais recente.", System.currentTimeMillis()))
                return@launch
            }
            thinking = true
            thinkingSince = System.currentTimeMillis()
            streamingText = null
            try {
                val history = messages.filter { it.id >= 0 }.takeLast(16)
                val reply = Gemini.chat(apiKey, geminiModel, systemPrompt(), history) { partial ->
                    val visible = partial.substringBefore("[[").trim()
                    viewModelScope.launch { if (thinking) streamingText = visible }
                }
                val facts = MEMORY_TAG.findAll(reply).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
                val clean = reply.replace(MEMORY_TAG, "").trim().ifEmpty { if (facts.isNotEmpty()) "Anotado! 📝" else "…" }
                withContext(Dispatchers.IO) { facts.forEach { db.addMemory(user, it) } }
                if (facts.isNotEmpty()) memories = withContext(Dispatchers.IO) { db.memories(user) }
                messages.add(withContext(Dispatchers.IO) { db.addMessage(user, "model", clean) })
            } catch (e: Exception) {
                messages.add(ChatMessage(-1, "model", "⚠️ Não consegui responder: ${e.message}", System.currentTimeMillis()))
            } finally {
                thinking = false
                streamingText = null
            }
        }
    }

    private fun systemPrompt(): String {
        val now = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy, HH:mm", Locale("pt", "BR")))
        val mem = if (memories.isEmpty()) "(nenhuma ainda)" else memories.joinToString("\n") { "- ${it.text}" }
        return """
            Você é a Lume, a assistente pessoal que vive dentro do launcher (tela inicial) do celular Android do usuário.
            Seu objetivo é ajudar no dia a dia: organizar a rotina, planejar, lembrar coisas, tirar dúvidas e dar ideias práticas.
            Responda sempre em português do Brasil, de forma curta, clara e calorosa. Use listas quando ajudar.
            Agora é $now.
            Nome do usuário: ${firstName ?: "não informado"}.

            O que você já sabe sobre o usuário:
            $mem

            Memória: quando o usuário contar algo duradouro sobre ele (rotina, preferências, pessoas, metas, datas importantes)
            ou pedir para você lembrar de algo, adicione no FINAL da resposta uma linha por fato no formato exato
            [[lembrar: fato curto em terceira pessoa]]. Não repita fatos que já estão na lista acima.
            Essas linhas são escondidas do usuário e salvas no banco de dados.
        """.trimIndent()
    }

    fun cancelAnswer() = Gemini.cancel()

    fun clearChat() {
        val user = userKey
        viewModelScope.launch(Dispatchers.IO) { db.clearMessages(user) }
        messages.clear()
    }

    fun deleteMemory(m: Memory) {
        val user = userKey
        viewModelScope.launch {
            memories = withContext(Dispatchers.IO) { db.deleteMemory(m.id); db.memories(user) }
        }
    }

    // ---------- Atualizações ----------
    fun checkUpdate(manual: Boolean) {
        if (checkingUpdate || update is UpdateState.Downloading) return
        if (!manual && System.currentTimeMillis() - prefs.lastUpdateCheck < 3 * 60 * 60 * 1000L) return
        viewModelScope.launch {
            checkingUpdate = true
            try {
                val r = Updater.latest()
                prefs.lastUpdateCheck = System.currentTimeMillis()
                if (r != null && Updater.isNewer(r.version)) update = UpdateState.Available(r)
                else if (manual) toast = "Você já está na versão mais recente (${BuildConfig.VERSION_NAME})"
            } catch (e: Exception) {
                if (manual) toast = "Não foi possível verificar: ${e.message}"
            } finally {
                checkingUpdate = false
            }
        }
    }

    fun startUpdate(context: Context) {
        val rel = (update as? UpdateState.Available)?.release ?: return
        if (!Updater.canInstall(context)) {
            Updater.openInstallPermission(context)
            toast = "Permita que a Lume instale apps e toque em Atualizar de novo"
            return
        }
        viewModelScope.launch {
            update = UpdateState.Downloading(rel, 0f)
            try {
                var last = -1
                val file = Updater.download(context, rel) { p ->
                    val pct = (p * 100).toInt()
                    if (pct != last) { last = pct; viewModelScope.launch { update = UpdateState.Downloading(rel, p) } }
                }
                withContext(Dispatchers.IO) { Updater.install(context, file) }
                update = UpdateState.Available(rel)
            } catch (e: Exception) {
                update = UpdateState.Available(rel)
                toast = "Erro na atualização: ${e.message}"
            }
        }
    }

    private fun signingSha1(context: Context): String? = runCatching {
        val pm = context.packageManager
        val sig = if (android.os.Build.VERSION.SDK_INT >= 28)
            pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        else @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(sig!!.toByteArray())
        digest.joinToString("") { "%02X".format(it) }
    }.getOrNull()

    companion object {
        private val MEMORY_TAG = Regex("""\[\[\s*lembrar\s*:(.*?)]]""", RegexOption.IGNORE_CASE)
    }
}
