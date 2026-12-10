package com.lume.launcher.agent

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Normalizer

/**
 * "Mãos" da Lume: com a Acessibilidade ligada, ela entra no WhatsApp, procura a pessoa
 * na lista do próprio WhatsApp, abre a conversa, escreve e (com a sua confirmação) envia.
 * Só age quando você pede, e só nos apps da lista [ALLOWED].
 */
class LumeControlService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var card: View? = null

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { instance = null; stopWriting(); hideCard(); scope.cancel(); super.onDestroy() }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }

    // ---------------- WhatsApp ----------------

    fun whatsappCall(pkg: String, names: List<String>, video: Boolean, autoCall: Boolean) {
        job?.cancel()
        job = scope.launch {
            try {
                val chat = openChat(pkg, names)
                val kind = if (video) "de vídeo" else "de voz"
                suspend fun dial() {
                    val r = root(pkg) ?: error("O WhatsApp fechou")
                    val btn = (if (video) byId(r, pkg, "video_call_btn") ?: byDesc(r, listOf("chamada de video", "videochamada", "video call", "video"))
                        else byId(r, pkg, "voice_call_btn") ?: byDesc(r, listOf("chamada de voz", "ligar", "voice call", "call", "audio call")))
                        ?: error("Não achei o botão de chamada $kind na conversa")
                    click(btn)
                    // Às vezes o WhatsApp pergunta "Iniciar chamada?": confirma.
                    waitFor(2_500) { root(pkg)?.let { rr -> byId(rr, "android", "button1") ?: textButton(rr, listOf("ligar", "call", "iniciar", "start")) } }?.let { click(it) }
                    showCard("📞 Ligando $kind para ${chat}", done = true)
                }
                if (autoCall) dial()
                else {
                    val ok = ask("Ligar $kind para $chat?", "Ligar")
                    if (ok) dial() else hideCard()
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { showCard("⚠️ ${e.message ?: "Algo deu errado no WhatsApp"}", done = true) }
        }
    }

    /** Só entra na conversa da pessoa, sem escrever nada. */
    fun whatsappOpen(pkg: String, names: List<String>) {
        job?.cancel()
        job = scope.launch {
            try { val name = openChat(pkg, names); showCard("✓ Conversa com $name aberta. Diga “Lume, escreva…” para ditar.", done = true) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { showCard("⚠️ ${e.message ?: "Algo deu errado no WhatsApp"}", done = true) }
        }
    }

    // ---------------- O app que está por baixo da Lume (ex.: a conversa aberta) ----------------

    /** Pacote do app aberto por baixo da janela da Lume. */
    fun appBelow(): String? = windows
        .filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
        .mapNotNull { runCatching { it.root?.packageName?.toString() }.getOrNull() }
        .firstOrNull { it != packageName && it != "com.android.systemui" }

    /** Campo de escrever do app por baixo (na conversa do WhatsApp, o campo de mensagem). */
    fun inputBelow(): AccessibilityNodeInfo? {
        val pkg = appBelow() ?: return null
        val r = root(pkg) ?: return null
        // Aqui o campo pode estar coberto pelo cartão da Lume: não exige "visível".
        val eds = all(r).filter { it.isEditable }
        return idAny(r, pkg, "entry") ?: eds.firstOrNull { it.isFocused } ?: eds.lastOrNull()
    }

    /** Nome de quem está na conversa aberta (quando dá para saber). */
    fun chatNameBelow(): String? {
        val pkg = appBelow() ?: return null
        val r = root(pkg) ?: return null
        return (idAny(r, pkg, "conversation_contact_name") ?: idAny(r, pkg, "conversation_contact"))?.text?.toString()
    }

    fun writeBelow(text: String): Boolean {
        val n = inputBelow() ?: return false
        setText(n, text)
        return true
    }

    fun sendBelow(): Boolean {
        val pkg = appBelow() ?: return false
        val r = root(pkg) ?: return false
        if (inputBelow()?.text.isNullOrBlank()) return false
        val btn = idAny(r, pkg, "send") ?: all(r).firstOrNull { n -> n.contentDescription?.let { d -> norm(d.toString()).let { it == "enviar" || it == "send" } } == true } ?: return false
        click(btn)
        return true
    }

    /** Abre o WhatsApp, acha a pessoa na lista dele e entra na conversa. Devolve o nome achado. */
    private suspend fun openChat(pkg: String, names: List<String>): String {
        val who = names.first()
        showCard("Abrindo o WhatsApp…")
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: error("O WhatsApp não está instalado")
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        waitFor(10_000) { root(pkg) } ?: error("O WhatsApp não abriu")
        delay(900)
        showCard("Procurando “$who” no WhatsApp…")
        val chosen = findChat(pkg, names) ?: error("Não achei “$who” no WhatsApp. Como a pessoa está salva lá?")
        click(chosen.second)
        waitFor(7_000) { root(pkg)?.let { r -> chatEntry(r, pkg) } } ?: error("Toquei em ${chosen.first}, mas a conversa não abriu")
        return chosen.first
    }

    /** Mostra uma pergunta no cartão e espera a resposta. */
    private suspend fun ask(question: String, yes: String): Boolean {
        val answer = kotlinx.coroutines.CompletableDeferred<Boolean>()
        showCard(question, actionLabel = yes, onAction = { answer.complete(true) }, onDecline = { answer.complete(false) })
        return answer.await()
    }

    private fun textButton(r: AccessibilityNodeInfo, words: List<String>) =
        all(r).firstOrNull { n -> n.isVisibleToUser && n.isClickable && n.text?.let { t -> norm(t.toString()) in words } == true }

    // ---------------- Fazer qualquer coisa num app liberado (a IA olha a tela e decide o próximo toque) ----------------

    fun agent(pkg: String, label: String, task: String) {
        job?.cancel()
        job = scope.launch {
            try { runAgent(pkg, label, task) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { showCard("⚠️ ${e.message ?: "Algo deu errado no $label"}", done = true) }
        }
    }

    private suspend fun runAgent(pkg: String, label: String, task: String) {
        val prefs = com.lume.launcher.data.Prefs(this)
        val key = com.lume.launcher.BuildConfig.GEMINI_API_KEY.ifBlank { prefs.geminiKey }.ifBlank { error("A IA não está ativada") }
        showCard("Abrindo o $label…")
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: error("O $label não abre")
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitFor(10_000) { root(pkg) } ?: error("O $label não abriu")
        val history = mutableListOf<String>()
        repeat(20) { step ->
            delay(1_300)
            val r = root(pkg) ?: rootInActiveWindow ?: error("Perdi a tela do $label")
            if (r.packageName != pkg && r.packageName != packageName) error("Saí do $label (${r.packageName}); parei por segurança")
            val (screen, nodes) = describe(r)
            val prompt = """
                Você controla o app "$label" no celular do usuário, tocando na tela por ele.
                TAREFA: $task
                Já feito: ${if (history.isEmpty()) "nada ainda" else history.joinToString(" → ")}
                TELA ATUAL (elementos numerados):
                $screen

                Responda SÓ um JSON, uma ação por vez:
                {"acao":"tocar","i":3,"diz":"Abrindo a busca"}
                {"acao":"digitar","i":5,"texto":"...","diz":"Digitando a música"}
                {"acao":"enter","diz":"Pesquisando"}
                {"acao":"rolar","direcao":"baixo","diz":"Procurando mais"}   (ou "cima")
                {"acao":"voltar","diz":"Voltando"}
                {"acao":"confirmar","i":7,"pergunta":"Enviar a mensagem para Ana?"}   (OBRIGATÓRIO antes de enviar, ligar, publicar, apagar, aceitar ou seguir alguém)
                {"acao":"pronto","resumo":"Tocando Louvor da manhã"}
                {"acao":"falhar","motivo":"..."}
                Regras: nunca digite senhas, códigos, dados de cartão ou banco; nunca compre nem pague nada (use "falhar").
                Não invente elementos: use só os números da lista. Se já cumpriu a tarefa, responda "pronto".
            """.trimIndent()
            val raw = com.lume.launcher.ai.Gemini.chat(key, com.lume.launcher.ai.Gemini.MODEL, "Você é o agente de toque da Lume. Responda apenas JSON.",
                listOf(com.lume.launcher.data.ChatMessage(-1, "user", prompt, System.currentTimeMillis())))
            val j = org.json.JSONObject(Regex("""\{.*\}""", RegexOption.DOT_MATCHES_ALL).find(raw)?.value ?: error("A IA não entendeu a tela"))
            val node = j.optInt("i", -1).let { nodes.getOrNull(it) }
            val say = j.optString("diz")
            when (j.optString("acao")) {
                "tocar" -> { showCard("${step + 1}. ${say.ifBlank { "Tocando" }}…"); click(node ?: error("A IA escolheu algo que não está na tela")) }
                "digitar" -> {
                    val n = node ?: editables(r).firstOrNull() ?: error("Não achei onde digitar")
                    showCard("${step + 1}. ${say.ifBlank { "Digitando" }}…")
                    n.performAction(AccessibilityNodeInfo.ACTION_CLICK); n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    setText(n, j.optString("texto"))
                }
                "enter" -> {
                    showCard("${step + 1}. ${say.ifBlank { "Confirmando" }}…")
                    val n = editables(r).firstOrNull { it.isFocused } ?: editables(r).firstOrNull()
                    if (n == null || android.os.Build.VERSION.SDK_INT < 30 ||
                        !n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) error("Não consegui confirmar a busca")
                }
                "rolar" -> {
                    showCard("${step + 1}. ${say.ifBlank { "Rolando" }}…")
                    val sc = all(r).firstOrNull { it.isScrollable && it.isVisibleToUser }
                    sc?.performAction(if (j.optString("direcao") == "cima") AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }
                "voltar" -> { showCard("${step + 1}. Voltando…"); performGlobalAction(GLOBAL_ACTION_BACK) }
                "confirmar" -> {
                    val target = node ?: error("A IA escolheu algo que não está na tela")
                    if (prefs.autoSend || ask(j.optString("pergunta").ifBlank { "Posso continuar?" }, "Sim")) click(target)
                    else { hideCard(); return }
                }
                "pronto" -> { showCard("✓ ${j.optString("resumo").ifBlank { "Pronto" }}", done = true); return }
                "falhar" -> error(j.optString("motivo").ifBlank { "Não consegui fazer isso no $label" })
                else -> error("A IA respondeu algo que não entendi")
            }
            history += "${j.optString("acao")} ${node?.let { "“" + nodeLabel(it) + "”" } ?: ""} ${j.optString("texto")}".trim()
        }
        showCard("⚠️ Fiz 20 passos e não terminei. Parei por segurança.", done = true)
    }

    private fun nodeLabel(n: AccessibilityNodeInfo): String =
        (n.text ?: n.contentDescription ?: n.hintText ?: n.viewIdResourceName?.substringAfter("/") ?: "").toString().replace("\n", " ").take(50)

    /** A tela em texto para a IA: só o que dá para tocar, digitar ou ler. */
    private fun describe(r: AccessibilityNodeInfo): Pair<String, List<AccessibilityNodeInfo>> {
        val list = all(r).filter { n ->
            n.isVisibleToUser && (n.isClickable || n.isEditable || n.isScrollable || !n.text.isNullOrBlank() || !n.contentDescription.isNullOrBlank())
        }.filter { !it.isPassword }.take(150)
        val text = list.mapIndexed { i, n ->
            val kind = when { n.isEditable -> "campo"; n.isClickable -> "botão"; n.isScrollable -> "lista"; else -> "texto" }
            val b = Rect().also { n.getBoundsInScreen(it) }
            "[$i] $kind “${nodeLabel(n)}” (${b.centerX()},${b.centerY()})"
        }.joinToString("\n")
        return text to list
    }

    fun whatsapp(pkg: String, names: List<String>, text: String, autoSend: Boolean) {
        job?.cancel()
        job = scope.launch {
            try { runWhatsapp(pkg, names, text, autoSend) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { showCard("⚠️ ${e.message ?: "Algo deu errado no WhatsApp"}", done = true) }
        }
    }

    private suspend fun runWhatsapp(pkg: String, names: List<String>, text: String, autoSend: Boolean) {
        val who = names.first()
        showCard("Abrindo o WhatsApp…")
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: error("O WhatsApp não está instalado")
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        waitFor(10_000) { root(pkg) } ?: error("O WhatsApp não abriu")
        delay(900)

        showCard("Procurando “$who” no WhatsApp…")
        val chosen = findChat(pkg, names) ?: error("Não achei “$who” no WhatsApp. Como a pessoa está salva lá?")
        click(chosen.second)

        // Espera a conversa abrir de verdade: o campo de mensagem aparece e a busca some.
        val entry = waitFor(7_000) { root(pkg)?.let { r -> chatEntry(r, pkg) } }
            ?: error("Toquei em ${chosen.first}, mas a conversa não abriu")
        showCard("Escrevendo para ${chosen.first}…")
        entry.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        entry.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        setText(entry, text)
        delay(600)
        val written = root(pkg)?.let { chatEntry(it, pkg) }?.text?.toString().orEmpty()
        if (written.isBlank() || written == entryHint) error("Não consegui escrever a mensagem no WhatsApp")

        if (autoSend) { send(pkg, chosen.first) }
        else showCard("Mensagem escrita para ${chosen.first}.", actionLabel = "Enviar", onAction = { scope.launch { send(pkg, chosen.first) } })
    }

    private suspend fun send(pkg: String, name: String) {
        val btn = waitFor(3_000) { root(pkg)?.let { r -> byId(r, pkg, "send") ?: byDesc(r, listOf("enviar", "send")) } }
            ?.takeIf { root(pkg)?.let { r -> chatEntry(r, pkg) } != null }
            ?: run { showCard("⚠️ Não achei o botão de enviar. Toque nele você mesmo.", done = true); return }
        click(btn)
        showCard("✓ Enviada para $name", done = true)
    }

    /** Abre a busca do WhatsApp e tenta cada forma do nome até achar a conversa/contato. */
    private suspend fun findChat(pkg: String, names: List<String>): Pair<String, AccessibilityNodeInfo>? {
        val search = waitFor(6_000) { root(pkg)?.let { r ->
            byId(r, pkg, "menuitem_search") ?: byId(r, pkg, "my_search_bar") ?: byId(r, pkg, "search_bar")
                ?: byDesc(r, listOf("pesquisar", "search", "buscar"))
        } } ?: error("Não achei a busca do WhatsApp")
        click(search)
        val queries = names.flatMap { Messaging.queryForms(it) }.distinct()
        for (q in queries) {
            val field = waitFor(4_000) { root(pkg)?.let { r -> byId(r, pkg, "search_input") ?: editables(r).firstOrNull() } } ?: error("Não consegui digitar na busca")
            setText(field, q)
            delay(1_300)
            val r = root(pkg) ?: continue
            val fieldBottom = Rect().also { field.refresh(); field.getBoundsInScreen(it) }.bottom
            val candidates = textNodes(r).filter { n ->
                val b = Rect().also { n.getBoundsInScreen(it) }
                b.top >= fieldBottom - 4 && !n.isEditable && n.text!!.toString().let { t -> t.length in 1..60 && norm(t) !in HEADERS }
            }
            val scored = candidates.map { it to Messaging.score(Messaging.cleanName(it.text.toString()), Messaging.cleanName(q)) }.filter { it.second >= 60 }
            val best = scored.maxOfOrNull { it.second } ?: continue
            val top = scored.filter { it.second == best }
            val distinct = top.map { it.first.text.toString().trim() }.distinct()
            if (distinct.size > 1 && best < 100) error("Achei mais de uma pessoa no WhatsApp: ${distinct.take(4).joinToString()}. Qual delas?")
            val node = top.first().first
            return node.text.toString().trim() to (clickableParent(node) ?: node)
        }
        return null
    }

    private var entryHint: String? = null

    /** Campo de escrever da conversa (nunca o campo da busca). */
    private fun chatEntry(r: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val searchOpen = byId(r, pkg, "search_input") != null || byId(r, pkg, "search_src_text") != null
        val n = byId(r, pkg, "entry")
            ?: if (searchOpen) null else editables(r).lastOrNull { e ->
                val hint = (e.hintText ?: "").toString().lowercase()
                hint.contains("mensagem") || hint.contains("message") || hint.isBlank()
            }
        entryHint = n?.hintText?.toString()
        return n
    }

    // ---------------- Ajudantes de tela ----------------

    private fun root(pkg: String): AccessibilityNodeInfo? =
        windows.mapNotNull { runCatching { it.root }.getOrNull() }.firstOrNull { it.packageName == pkg }
            ?: rootInActiveWindow?.takeIf { it.packageName == pkg }

    private suspend fun <T> waitFor(ms: Long, find: () -> T?): T? {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { runCatching(find).getOrNull()?.let { return it }; delay(250) }
        return null
    }

    private fun byId(r: AccessibilityNodeInfo, pkg: String, id: String) =
        r.findAccessibilityNodeInfosByViewId("$pkg:id/$id").firstOrNull { it.isVisibleToUser }

    private fun idAny(r: AccessibilityNodeInfo, pkg: String, id: String) =
        r.findAccessibilityNodeInfosByViewId("$pkg:id/$id").firstOrNull()

    private fun byDesc(r: AccessibilityNodeInfo, words: List<String>): AccessibilityNodeInfo? =
        all(r).firstOrNull { n -> n.isVisibleToUser && n.contentDescription?.let { d -> norm(d.toString()).let { s -> words.any { s == it || s.startsWith("$it ") } } } == true }

    private fun editables(r: AccessibilityNodeInfo) = all(r).filter { it.isEditable && it.isVisibleToUser }
    private fun textNodes(r: AccessibilityNodeInfo) = all(r).filter { it.isVisibleToUser && !it.text.isNullOrBlank() }

    private fun all(r: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>(); val stack = ArrayDeque(listOf(r))
        while (stack.isNotEmpty() && out.size < 3000) {
            val n = stack.removeLast(); out += n
            for (i in n.childCount - 1 downTo 0) n.getChild(i)?.let { stack.addLast(it) }
        }
        return out
    }

    private fun clickableParent(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var p: AccessibilityNodeInfo? = n
        repeat(8) { if (p?.isClickable == true) return p; p = p?.parent }
        return null
    }

    private fun click(n: AccessibilityNodeInfo) {
        val target = clickableParent(n) ?: n
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!ok) {
            // Toque de dedo de verdade no meio do item (escondendo o cartão para não ficar na frente).
            card?.visibility = View.INVISIBLE
            scope.launch { delay(400); card?.visibility = View.VISIBLE }
            val b = Rect().also { n.getBoundsInScreen(it) }
            val path = android.graphics.Path().apply { moveTo(b.exactCenterX(), b.exactCenterY()) }
            dispatchGesture(android.accessibilityservice.GestureDescription.Builder()
                .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null)
        }
    }

    private fun setText(n: AccessibilityNodeInfo, text: String) {
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        })
    }

    // ---------------- Ditar direto na conversa aberta ----------------

    private var dictation: com.lume.launcher.voice.Dictation? = null
    private var writePanel: View? = null
    private var writeLive: TextView? = null
    private var writeHint: TextView? = null
    private var written = ""
    val writing get() = dictation != null

    /**
     * Fica por cima do app (sem tirar ele da frente), ouvindo: o que você fala vai sendo escrito
     * no campo de mensagem. "envie" manda, "apaga" limpa, "pronto" para.
     */
    fun startWriting(target: String, first: String) {
        stopWriting()
        written = ""
        val d = com.lume.launcher.voice.Dictation(this).apply {
            bias = { listOf("envie", "apaga", "pronto") }
            onText = { phrase -> writePhrase(phrase) }
        }
        dictation = d
        showWritePanel(target)
        if (first.isNotBlank()) writePhrase(first) else writeBelow("")
        d.start()
        // Mostra o que está sendo ouvido ao vivo, no painel e no próprio campo.
        scope.launch {
            var last = ""
            while (dictation === d) {
                if (!d.active) { stopWriting(); break }
                val live = com.lume.launcher.voice.Dictation.append(written, d.partial)
                if (live != last) {
                    last = live
                    writeBelow(live)
                    writeLive?.text = live.ifBlank { "Pode falar a mensagem…" }
                }
                delay(200)
            }
        }
    }

    private fun writePhrase(phrase: String) {
        val vc = com.lume.launcher.voice.VoiceCommands
        when {
            vc.isSend(phrase) -> { sendWritten(); return }
            vc.isEraseAll(phrase) -> written = ""
            vc.isEraseWord(phrase) -> written = written.trimEnd().substringBeforeLast(' ', "")
            vc.isDone(phrase) -> { writeBelow(written); stopWriting(); return }
            else -> {
                val before = vc.textBeforeSend(phrase)
                if (before != null) { written = com.lume.launcher.voice.Dictation.append(written, before); writeBelow(written); sendWritten(); return }
                written = com.lume.launcher.voice.Dictation.append(written, phrase)
            }
        }
        writeBelow(written)
        writeLive?.text = written.ifBlank { "Pode falar a mensagem…" }
    }

    private fun sendWritten() {
        if (written.isBlank()) { writeHint?.text = "Ainda não tem nada escrito. Fale a mensagem primeiro."; return }
        writeBelow(written)
        scope.launch {
            delay(350)
            val ok = sendBelow()
            writeHint?.text = if (ok) "✓ Enviada" else "Não achei o botão de enviar. Toque nele você mesmo."
            delay(if (ok) 900 else 2500)
            stopWriting()
        }
    }

    fun stopWriting() {
        val d = dictation ?: run { writePanel?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }; writePanel = null; return }
        dictation = null
        d.onText = {}
        d.destroy()
        writePanel?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        writePanel = null; writeLive = null; writeHint = null
    }

    private fun showWritePanel(target: String) {
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt() }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(0xF51C1D24.toInt()) }
            elevation = dp(10).toFloat()
        }
        box.addView(TextView(this).apply { text = "✍️  Escrevendo em $target"; setTextColor(0xFFB8B8C0.toInt()); textSize = 14f; maxLines = 1 })
        val live = TextView(this).apply {
            text = "Pode falar a mensagem…"; setTextColor(0xFFFFFFFF.toInt()); textSize = 18f; maxLines = 6
            setPadding(0, dp(8), 0, dp(10))
        }
        box.addView(live)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(label: String, primary: Boolean, click: () -> Unit) = TextView(this).apply {
            text = label; textSize = 14f; setPadding(dp(16), dp(8), dp(16), dp(8))
            setTextColor(if (primary) 0xFF1A1300.toInt() else 0xFFFFFFFF.toInt())
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(if (primary) 0xFFFFB020.toInt() else 0x22FFFFFF) }
            setOnClickListener { click() }
        }.also { row.addView(it, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }) }
        button("Enviar", true) { writePhrase("envie") }
        button("Apagar", false) { writePhrase("apaga") }
        button("Pronto", false) { writePhrase("pronto") }
        box.addView(row)
        val hint = TextView(this).apply { text = "Ou diga: “envie”, “apaga”, “pronto”"; setTextColor(0xFF8A8A94.toInt()); textSize = 12f; setPadding(0, dp(8), 0, 0) }
        box.addView(hint)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP; y = dp(40); horizontalMargin = 0.03f }
        runCatching { getSystemService(WindowManager::class.java).addView(box, lp); writePanel = box; writeLive = live; writeHint = hint }
    }

    // ---------------- Cartão flutuante ----------------

    private fun showCard(msg: String, done: Boolean = false, actionLabel: String? = null, onAction: (() -> Unit)? = null, onDecline: (() -> Unit)? = null) {
        hideCard()
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt() }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(10), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xF01C1D24.toInt()) }
            elevation = dp(8).toFloat()
        }
        box.addView(TextView(this).apply { text = "●"; setTextColor(0xFFFFB020.toInt()); textSize = 14f; setPadding(0, 0, dp(10), 0) })
        box.addView(TextView(this).apply { text = msg; setTextColor(0xFFFFFFFF.toInt()); textSize = 15f },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fun button(label: String, primary: Boolean, click: () -> Unit) = TextView(this).apply {
            text = label; textSize = 14f; setPadding(dp(14), dp(8), dp(14), dp(8))
            setTextColor(if (primary) 0xFF1A1300.toInt() else 0xFFFFFFFF.toInt())
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(if (primary) 0xFFFFB020.toInt() else 0x22FFFFFF) }
            setOnClickListener { click() }
        }.also { box.addView(it, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) }) }
        if (actionLabel != null && onAction != null) {
            button("Agora não", false) { hideCard(); onDecline?.invoke() }
            button(actionLabel, true) { onAction() }
        } else if (!done) button("Parar", false) { job?.cancel(); hideCard() }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM; y = dp(96); horizontalMargin = 0.03f }
        runCatching { getSystemService(WindowManager::class.java).addView(box, lp); card = box }
        if (done) scope.launch { delay(4_000); if (card === box) hideCard() }
    }

    private fun hideCard() {
        card?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        card = null
    }

    companion object {
        @Volatile var instance: LumeControlService? = null
        val WHATSAPP = listOf("com.whatsapp", "com.whatsapp.w4b")

        fun openPermissions(ctx: Context) {
            runCatching { ctx.startActivity(Intent(ctx, com.lume.launcher.MainActivity::class.java)
                .putExtra(com.lume.launcher.routine.Reminders.EXTRA_OPEN, "permissoes").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        private val HEADERS = setOf("conversas", "chats", "contatos", "contacts", "mensagens", "messages", "outros contatos",
            "other contacts", "fotos", "photos", "links", "videos", "documentos", "gifs", "audio", "nao lidas", "unread",
            "grupos", "groups", "comunidades", "canais", "channels", "pesquisar", "search")

        fun isEnabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, LumeControlService::class.java).flattenToString()
            return Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')?.any { it.equals(me, true) } == true
        }

        fun openSettings(ctx: Context) {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
    }
}
