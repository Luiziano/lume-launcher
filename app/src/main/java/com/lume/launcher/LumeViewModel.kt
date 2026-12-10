package com.lume.launcher

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lume.launcher.agent.Actions
import com.lume.launcher.ai.Gemini
import com.lume.launcher.cloud.Cloud
import com.lume.launcher.data.AppEntry
import com.lume.launcher.data.Apps
import com.lume.launcher.data.Chat
import com.lume.launcher.data.ChatMessage
import com.lume.launcher.data.Db
import com.lume.launcher.data.Memory
import com.lume.launcher.data.Prefs
import com.lume.launcher.data.Routine
import com.lume.launcher.routine.Reminders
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

enum class Screen { Login, Home, Drawer, Routine, Chat, Settings }

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
}

class LumeViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val db = Db.get(app)

    var account by mutableStateOf(prefs.accountEmail)
        private set
    var screen by mutableStateOf(if (prefs.accountEmail == null && !prefs.skippedLogin) Screen.Login else Screen.Home)
    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var favorites by mutableStateOf(prefs.favorites)
        private set
    val messages = mutableStateListOf<ChatMessage>()
    /** Cada conversa é um chat próprio, sobre um assunto. null = chat novo (ainda sem mensagens). */
    var chats by mutableStateOf<List<Chat>>(emptyList())
        private set
    var chatId by mutableStateOf<Long?>(null)
        private set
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
    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    var checkingUpdate by mutableStateOf(false)
        private set
    var toast by mutableStateOf<String?>(null)
    var hasUsageAccess by mutableStateOf(false)
        private set
    var usage by mutableStateOf<UsageSummary?>(null)
        private set

    // Biblioteca de papéis de parede (declarada antes do init, que já começa a carregar).
    var library by mutableStateOf<com.lume.launcher.agent.WallpaperLibrary.Catalog?>(null)
        private set
    var libraryError by mutableStateOf<String?>(null)
        private set
    var applyingWallpaper by mutableStateOf<String?>(null)
        private set

    private val userKey get() = account ?: "local"

    // ---------- Rotina (horários do dia) ----------
    var routines by mutableStateOf<List<Routine>>(emptyList())
        private set
    /** Horários marcados como feitos hoje, e de que dia é essa lista (vira à meia-noite). */
    var doneToday by mutableStateOf<Set<Long>>(emptySet())
        private set
    var doneDate by mutableStateOf("")
        private set

    fun loadRoutines() {
        val user = userKey
        viewModelScope.launch {
            val day = Reminders.today()
            val (list, done) = withContext(Dispatchers.IO) { db.routines(user) to db.doneOn(day) }
            routines = list
            doneToday = done
            doneDate = day
        }
    }

    private fun afterRoutineChange() {
        val app = getApplication<Application>()
        loadRoutines()
        viewModelScope.launch(Dispatchers.IO) { Reminders.schedule(app) }
    }

    fun saveRoutine(r: Routine) {
        val user = userKey
        val clean = r.copy(title = r.title.trim().take(40).ifEmpty { "Horário" })
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.saveRoutine(user, clean) }
            afterRoutineChange()
            toast = if (r.id == 0L) "${clean.emoji} ${clean.title} adicionado à rotina" else null
        }
    }

    fun deleteRoutine(id: Long) {
        routines = routines.filter { it.id != id }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteRoutine(id) }
            afterRoutineChange()
        }
    }

    fun toggleDone(id: Long) {
        val day = Reminders.today()
        val done = id !in doneToday
        doneToday = if (done) doneToday + id else doneToday - id
        viewModelScope.launch(Dispatchers.IO) { db.setDone(id, day, done) }
        if (done) runCatching {
            getApplication<Application>().getSystemService(android.app.NotificationManager::class.java).cancel(id.toInt())
        }
    }

    /** A engrenagem saiu da tela inicial: mostra uma dica até a pessoa abrir as configurações uma vez. */
    var showSettingsHint by mutableStateOf(!prefs.settingsHintSeen)
        private set

    fun dismissSettingsHint() {
        showSettingsHint = false
        prefs.settingsHintSeen = true
    }

    /** Nuvem ligada = entrou com Google e o APK tem o Firebase. */
    var cloudOn by mutableStateOf(false)
        private set
    var signingIn by mutableStateOf(false)
        private set

    val firstName: String?
        get() = Cloud.displayName?.substringBefore(" ")?.takeIf { it.isNotBlank() } ?: account?.substringBefore("@")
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
        if (Cloud.init(app) && Cloud.uid != null) {
            cloudOn = true
            Cloud.email?.let { if (it != account) { prefs.accountEmail = it; account = it } }
        }
        reloadUserData()
        loadLibrary()
        Reminders.onChanged = { loadRoutines() }
    }

    override fun onCleared() {
        Reminders.onChanged = null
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

    val cloudAvailable get() = Cloud.available

    /** Entrar com Google de verdade (Firebase): liga a nuvem/cérebro da Lume. */
    fun signInWithGoogle(activity: android.app.Activity, fallback: () -> Unit) {
        if (!Cloud.available) { fallback(); return }
        if (signingIn) return
        signingIn = true
        viewModelScope.launch {
            try {
                val email = Cloud.signIn(activity)
                val before = account ?: "local"
                cloudOn = true
                onAccountChosen(email)
                migrateLocalMemories(listOf(before, email, "local").distinct())
            } catch (e: Exception) {
                toast = e.message ?: "Não foi possível entrar"
            } finally {
                signingIn = false
            }
        }
    }

    /** Leva para a nuvem o que a Lume já tinha aprendido só no celular. */
    private suspend fun migrateLocalMemories(users: List<String>) {
        runCatching {
            val cloud = Cloud.memories().map { it.text.lowercase() }.toSet()
            val local = withContext(Dispatchers.IO) { users.flatMap { db.memories(it) } }
            local.filter { it.text.lowercase() !in cloud }.distinctBy { it.text.lowercase() }
                .forEach { Cloud.addMemory(it.text, it.kind, it.createdAt) }
            memories = Cloud.memories()
        }
    }

    fun logout() {
        Cloud.signOut()
        cloudOn = false
        prefs.accountEmail = null
        prefs.skippedLogin = false
        account = null
        reloadUserData()
        screen = Screen.Login
    }

    private fun reloadUserData() {
        val user = userKey
        viewModelScope.launch {
            chats = withContext(Dispatchers.IO) { db.chats(user) }
            chatId = null
            messages.clear()
            memories = loadMemories(user)
        }
        loadRoutines()
        viewModelScope.launch(Dispatchers.IO) { Reminders.schedule(getApplication()) }
    }

    private suspend fun loadMemories(user: String = userKey): List<Memory> =
        if (cloudOn) runCatching { Cloud.memories() }.getOrElse { withContext(Dispatchers.IO) { db.memories(user) } }
        else withContext(Dispatchers.IO) { db.memories(user) }

    private suspend fun addMemory(user: String, text: String, kind: String) {
        if (cloudOn) runCatching { Cloud.addMemory(text, kind) }.onFailure { withContext(Dispatchers.IO) { db.addMemory(user, text, kind) } }
        else withContext(Dispatchers.IO) { db.addMemory(user, text, kind) }
    }

    private suspend fun removeMemory(m: Memory) {
        if (cloudOn && m.id.toLongOrNull() == null) runCatching { Cloud.deleteMemory(m.id) }
        else withContext(Dispatchers.IO) { db.deleteMemory(m.id) }
    }

    // ---------- Biblioteca de papéis de parede ----------

    fun loadLibrary() {
        viewModelScope.launch {
            libraryError = null
            runCatching { com.lume.launcher.agent.WallpaperLibrary.load(getApplication()) }
                .onSuccess { library = it }
                .onFailure { if (library == null) libraryError = "Sem internet para carregar a biblioteca." }
        }
    }

    fun applyLibraryWallpaper(item: com.lume.launcher.agent.WallpaperLibrary.Item, home: Boolean, lock: Boolean) {
        if (applyingWallpaper != null) return
        applyingWallpaper = item.id
        viewModelScope.launch {
            toast = runCatching { com.lume.launcher.agent.WallpaperLibrary.apply(getApplication(), item, home, lock) }
                .fold({ "“${item.title}” aplicado" + when { home && lock -> ""; home -> " na tela inicial"; else -> " na tela de bloqueio" } },
                    { "Não deu para trocar: ${it.message}" })
            applyingWallpaper = null
        }
    }

    fun applyWallpaper(t: com.lume.launcher.agent.Wallpapers.Theme, home: Boolean, lock: Boolean) {
        viewModelScope.launch {
            toast = withContext(Dispatchers.IO) {
                runCatching { com.lume.launcher.agent.Wallpapers.apply(getApplication(), t, home, lock) }
                    .fold({ "Papel de parede “${t.name}” aplicado" }, { "Não deu para trocar: ${it.message}" })
            }
        }
    }

    // ---------- Tempo de uso ----------
    fun refreshUsage() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            hasUsageAccess = Usage.hasAccess(app)
            if (hasUsageAccess) usage = withContext(Dispatchers.IO) { runCatching { Usage.summary(app) }.getOrNull() }
            // A cada 3 horas, o resumo de uso vai para a nuvem (a Lume aprende a rotina de apps).
            val u = usage
            if (cloudOn && u != null && System.currentTimeMillis() - prefs.lastUsageSync > 3 * 60 * 60 * 1000L) {
                runCatching { Cloud.saveAppUsage(u.weekTop, u.today / 60_000, u.week / 60_000) }
                    .onSuccess { prefs.lastUsageSync = System.currentTimeMillis() }
            }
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

    // ---------- Chats ----------
    /** Começa um chat novo: a próxima mensagem vira um chat com o assunto dela. */
    fun newChat() {
        chatId = null
        messages.clear()
    }

    fun openChat(id: Long) {
        if (id == chatId) return
        chatId = id
        viewModelScope.launch {
            val msgs = withContext(Dispatchers.IO) { db.messages(id) }
            if (chatId == id) { messages.clear(); messages.addAll(msgs) }
        }
    }

    fun deleteChat(id: Long) {
        val user = userKey
        if (id == chatId) newChat()
        chats = chats.filter { it.id != id }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteChat(id) }
            chats = withContext(Dispatchers.IO) { db.chats(user) }
        }
    }

    fun renameChat(id: Long, title: String) {
        val t = title.trim().take(60).ifEmpty { return }
        chats = chats.map { if (it.id == id) it.copy(title = t) else it }
        viewModelScope.launch(Dispatchers.IO) { db.renameChat(id, t) }
    }

    private suspend fun refreshChats() {
        val user = userKey
        chats = withContext(Dispatchers.IO) { db.chats(user) }
    }

    // ---------- IA ----------
    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || thinking) return
        val user = userKey
        viewModelScope.launch {
            val isNew = chatId == null
            val cid = chatId ?: withContext(Dispatchers.IO) { db.createChat(user, shortTitle(t)) }.id.also { chatId = it }
            val mine = withContext(Dispatchers.IO) { db.addMessage(user, cid, "user", t) }
            if (chatId == cid) messages.add(mine)
            refreshChats()
            if (!aiReady) {
                messages.add(ChatMessage(-1, "model", "A IA ainda não está ativada nesta versão. Atualize a Lume para a versão mais recente.", System.currentTimeMillis()))
                return@launch
            }
            thinking = true
            thinkingSince = System.currentTimeMillis()
            streamingText = null
            try {
                val history = messages.filter { it.id >= 0 }.takeLast(16)
                val reply = Gemini.chat(apiKey, Gemini.MODEL, systemPrompt(isNew), history) { partial ->
                    val visible = partial.substringBefore("[[").trim()
                    viewModelScope.launch { if (thinking) streamingText = visible }
                }
                // 1) Memória: o que aprender e o que esquecer.
                val facts = MEMORY_TAG.findAll(reply).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.map { raw ->
                    val kind = raw.substringBefore("|", "").trim().lowercase().takeIf { it in KINDS } ?: "geral"
                    kind to raw.substringAfter("|").trim()
                }.filter { it.second.isNotEmpty() }.toList()
                val forget = FORGET_TAG.findAll(reply).map { it.groupValues[1].trim().lowercase() }.filter { it.length > 2 }.toList()
                // 2) Ações no celular.
                val actions = Actions.TAG.findAll(reply).map { it.groupValues[1] }.toList()
                val results = withContext(Dispatchers.IO) {
                    actions.map { Actions.run(getApplication(), it, apps, library?.items.orEmpty()) }
                }
                if (actions.any { it.contains("rotina") }) loadRoutines()
                TITLE_TAG.find(reply)?.groupValues?.get(1)?.trim()?.trim('"', '.')?.takeIf { isNew && it.length in 2..60 }?.let { title ->
                    withContext(Dispatchers.IO) { db.renameChat(cid, title) }
                }
                var clean = reply.replace(MEMORY_TAG, "").replace(FORGET_TAG, "").replace(Actions.TAG, "").replace(TITLE_TAG, "").trim()
                val failed = results.mapNotNull { it.exceptionOrNull()?.message }
                if (failed.isNotEmpty()) clean += "\n\n⚠️ " + failed.joinToString("\n⚠️ ")
                if (clean.isEmpty()) clean = results.mapNotNull { it.getOrNull() }.joinToString("\n") { "✅ $it" }
                    .ifEmpty { if (facts.isNotEmpty()) "Anotado! 📝" else "…" }

                if (forget.isNotEmpty()) memories.filter { m -> forget.any { m.text.lowercase().contains(it) || it.contains(m.text.lowercase()) } }
                    .forEach { removeMemory(it) }
                facts.forEach { (kind, fact) -> addMemory(user, fact, kind) }
                if (facts.isNotEmpty() || forget.isNotEmpty()) memories = loadMemories(user)
                val answer = withContext(Dispatchers.IO) { db.addMessage(user, cid, "model", clean) }
                if (chatId == cid) messages.add(answer)
            } catch (e: Exception) {
                if (chatId == cid) messages.add(ChatMessage(-1, "model", "⚠️ Não consegui responder: ${e.message}", System.currentTimeMillis()))
            } finally {
                thinking = false
                streamingText = null
                refreshChats()
            }
        }
    }

    private fun daysText(days: Int): String = when (days) {
        Routine.EVERY_DAY -> "todo dia"
        Routine.WEEKDAYS -> "seg a sex"
        Routine.WEEKEND -> "fim de semana"
        else -> listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom").filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
    }

    private fun shortTitle(t: String): String {
        val one = t.replace(Regex("\\s+"), " ").trim()
        return if (one.length <= 38) one else one.take(36).substringBeforeLast(" ").ifBlank { one.take(36) } + "…"
    }

    private fun systemPrompt(newChat: Boolean = false): String {
        val now = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy, HH:mm", Locale("pt", "BR")))
        val mem = if (memories.isEmpty()) "(nada ainda)"
            else memories.groupBy { it.kind }.entries.joinToString("\n") { (k, l) -> "[$k]\n" + l.joinToString("\n") { "- ${it.text}" } }
        val u = usage
        val usageText = if (u == null) "(sem acesso ao tempo de uso)" else buildString {
            append("Hoje: ${u.today / 60_000} min de tela. ")
            if (u.top.isNotEmpty()) append("Mais usados hoje: " + u.top.joinToString { "${it.first} (${it.second / 60_000} min)" } + ". ")
            if (u.weekTop.isNotEmpty()) append("Mais usados na semana: " + u.weekTop.joinToString { "${it.first} (${it.second / 60_000} min)" } + ".")
        }
        val installed = apps.joinToString(", ") { it.label }
        val routineText = if (routines.isEmpty()) "(nenhum horário ainda)" else routines.joinToString("\n") { r ->
            "- %02d:%02d ${r.emoji} ${r.title}".format(r.hour, r.minute) +
                (if (r.duration > 0) " (${Reminders.durationText(r.duration)})" else "") + " · " + daysText(r.days) +
                (if (r.id in doneToday) " · já feito hoje" else "")
        }
        return """
            Você é a Lume, a assistente pessoal e agente que vive dentro do launcher (tela inicial) do celular Android do usuário.
            Você conversa, ajuda no dia a dia (rotina, planos, lembretes, dúvidas, ideias) e também FAZ coisas no celular.
            Responda sempre em português do Brasil, de forma curta, clara e calorosa. Use listas quando ajudar.
            Agora é $now.
            Nome do usuário: ${firstName ?: "não informado"}.

            O QUE VOCÊ SABE SOBRE O USUÁRIO (sua memória${if (cloudOn) " na nuvem" else ""}):
            $mem

            USO DO CELULAR: $usageText
            APPS INSTALADOS: $installed

            ROTINA DO USUÁRIO (tela "Rotina" do launcher, com avisos no horário):
            $routineText
            Para criar/alterar/apagar horários da rotina use as ações "rotina" e "apagar_rotina". Para montar uma rotina,
            pergunte o essencial (horários de acordar, trabalho/estudo, treino, dormir) e depois crie vários horários de uma vez.

            AÇÕES NO CELULAR: quando o usuário pedir para fazer algo que está na lista abaixo, faça de verdade colocando no FINAL
            da resposta uma linha [[acao: {json}]] por ação, com JSON válido, e diga em poucas palavras o que fez.
            Se faltar algo essencial (ex.: a hora do alarme), pergunte antes. Para horários relativos ("daqui a 20 minutos")
            calcule a partir de agora. Se pedirem algo fora da lista, explique que ainda não consegue fazer isso.
            ${Actions.CATALOG.replace("\n", "\n            ")}

            Papéis de parede da biblioteca (use o id no campo "tema"): ${library?.items?.joinToString { "${it.id} (${it.title}${if (it.subtitle.isNotBlank()) " – " + it.subtitle else ""})" } ?: "(carregando)"}

            MEMÓRIA: você aprende sobre o usuário a cada conversa. Quando ele contar algo duradouro ou útil para o futuro
            (nome, apelido, aniversário e datas importantes, família, amigos e pets, onde mora, trabalho/estudo, rotina,
            gostos, metas, saúde que ele mencionar, dúvidas e assuntos que ele pergunta com frequência) ou pedir para lembrar,
            adicione no FINAL da resposta uma linha por fato no formato exato [[lembrar: tipo | fato curto em terceira pessoa]].
            Tipos: ${KINDS.joinToString(", ")}.
            Se um fato mudou ou o usuário pedir para esquecer, use [[esquecer: trecho do fato antigo]] (e lembre o novo, se houver).
            Não repita fatos que já estão na memória. Use a memória com naturalidade, sem ficar listando o que sabe.
            ${if (newChat) "TÍTULO: esta é a primeira mensagem de um chat novo. Coloque também no FINAL uma linha [[titulo: assunto em 2 a 5 palavras]] que resuma o assunto deste chat." else "Este chat é sobre um assunto específico: mantenha o foco nele (a memória sobre o usuário vale para todos os chats)."}
            Essas linhas [[...]] são escondidas do usuário.
        """.trimIndent()
    }

    fun cancelAnswer() = Gemini.cancel()

    fun deleteMemory(m: Memory) {
        val user = userKey
        viewModelScope.launch {
            removeMemory(m)
            memories = loadMemories(user)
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
        private val MEMORY_TAG = Regex("""\[\[\s*lembrar\s*:(.*?)]]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val FORGET_TAG = Regex("""\[\[\s*esquecer\s*:(.*?)]]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val TITLE_TAG = Regex("""\[\[\s*t[ií]tulo\s*:(.*?)]]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val KINDS = listOf("perfil", "datas", "pessoas", "rotina", "gostos", "metas", "interesses", "saude", "geral")
    }
}
