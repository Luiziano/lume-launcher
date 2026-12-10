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
 * Só age quando você pede. Nunca olha nem mexe em banco, galeria ou senhas ([Privacy]).
 * Também observa onde você toca para aprender ([Learner]).
 */
class LumeControlService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var card: View? = null

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { event?.let { runCatching { Learner.onEvent(this, it) } } }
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

    // ---------------- Fazer qualquer coisa em qualquer app (menos banco, galeria e senhas) ----------------

    /** [pkg] nulo = começa no app que já está aberto na frente. */
    fun agent(pkg: String?, label: String?, task: String) {
        job?.cancel()
        job = scope.launch {
            Learner.paused = true
            try { runAgent(pkg, label, task) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { showCard("⚠️ ${e.message ?: "Algo deu errado"}", done = true) }
            finally { Learner.paused = false }
        }
    }

    private fun appName(pkg: String) =
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    /** A tela do app que está na frente (sem contar a Lume, o teclado e a barra de cima). */
    fun frontRoot(): AccessibilityNodeInfo? {
        rootInActiveWindow?.takeIf { val p = it.packageName?.toString(); p != packageName && !Privacy.isChrome(p) }?.let { return it }
        return windows.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .firstOrNull { val p = it.packageName?.toString(); p != packageName && !Privacy.isChrome(p) }
    }

    /**
     * O que está escrito na tela do app aberto (para a Lume "ler a tela" quando você pergunta).
     * Nunca lê banco, galeria, senhas nem campos de senha.
     */
    fun screenText(max: Int = 2500): Pair<String, String>? {
        val r = frontRoot() ?: return null
        val pkg = r.packageName?.toString() ?: return null
        if (Privacy.isBlocked(this, pkg)) return null
        val lines = all(r).filter { it.isVisibleToUser && !it.isPassword }
            .mapNotNull { n -> (n.text ?: n.contentDescription)?.toString()?.replace('\n', ' ')?.trim()?.takeIf { it.isNotBlank() } }
            .distinct()
        return appName(pkg) to lines.joinToString("\n").take(max)
    }

    private suspend fun runAgent(startPkg: String?, startLabel: String?, task: String) {
        if (!com.lume.launcher.ai.Brain.anyReady(this)) error("A IA não está ativada")
        val prefs = com.lume.launcher.data.Prefs(this)
        val apps = com.lume.launcher.data.Apps.load(this).filter { !Privacy.isBlocked(this, it.pkg) }
        if (startPkg != null) {
            Privacy.reason(this, startPkg)?.let { error("Não mexo em ${startLabel ?: appName(startPkg)} ($it). Isso fica só com você.") }
            showCard("Abrindo o ${startLabel ?: appName(startPkg)}…")
            val launch = packageManager.getLaunchIntentForPackage(startPkg) ?: error("O ${startLabel ?: "app"} não abre")
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor(10_000) { frontRoot()?.takeIf { it.packageName == startPkg } } ?: error("O ${startLabel ?: "app"} não abriu")
        } else showCard("Olhando a tela…")
        val appList = apps.map { it.label }.distinct().sorted().joinToString(", ").take(1500)
        val history = mutableListOf<String>()
        var mainPkg = startPkg
        var wantImage = false
        var lastScreen = ""
        var same = 0
        for (step in 0 until 40) {
            delay(if (step == 0) 900 else 1_300)
            val r = frontRoot() ?: error("Não consegui ver a tela")
            val pkg = r.packageName?.toString().orEmpty()
            Privacy.reason(this, pkg)?.let { error("Parei: o app na frente é de $it, e lá eu não olho nem mexo.") }
            if (mainPkg == null) mainPkg = pkg
            val label = appName(pkg)
            val (screen, nodes) = describe(r)
            same = if (screen == lastScreen) same + 1 else 0
            lastScreen = screen
            val know = Learner.knowledge(this, pkg, task)
            val prompt = """
                Você controla o celular Android do usuário, tocando na tela por ele.
                TAREFA: $task
                App na frente agora: $label
                Já feito: ${if (history.isEmpty()) "nada ainda" else history.takeLast(12).joinToString(" → ")}
                ${if (know.isNotBlank()) "O QUE VOCÊ JÁ APRENDEU NESTE APP (vendo o usuário usar):\n$know" else ""}
                ${if (same >= 2) "ATENÇÃO: a tela não mudou nas últimas ações. Tente outro caminho (outro botão, rolar, voltar ou ver_imagem)." else ""}
                TELA ATUAL (elementos numerados, com posição x,y na tela):
                ${screen.ifBlank { "(a lista veio vazia: use ver_imagem)" }}

                Responda SÓ um JSON com UMA ação:
                {"acao":"tocar","i":3,"diz":"Abrindo a busca"}
                {"acao":"tocar_xy","x":540,"y":1200,"diz":"…"}   (só se o que precisa não está na lista)
                {"acao":"segurar","i":3,"diz":"…"}
                {"acao":"digitar","i":5,"texto":"…","diz":"…"}   (textos longos — e-mail, currículo, legenda — escreva completos e bem feitos)
                {"acao":"enter","diz":"Pesquisando"}
                {"acao":"rolar","direcao":"baixo","diz":"Procurando mais"}   (ou "cima")
                {"acao":"voltar","diz":"Voltando"}
                {"acao":"abrir_app","nome":"Gmail","diz":"Abrindo o Gmail"}
                {"acao":"ver_imagem","diz":"Olhando a tela"}   (quando a lista não mostra o que precisa, ex.: editores como Canva e CapCut)
                {"acao":"esperar","diz":"Carregando"}
                {"acao":"confirmar","i":7,"pergunta":"Enviar o e-mail para Ana?"}   (OBRIGATÓRIO antes de enviar, ligar, publicar, postar, apagar, comprar, assinar, desinstalar, trocar senha ou aceitar termos)
                {"acao":"pronto","resumo":"…"}
                {"acao":"falhar","motivo":"…"}
                Apps instalados que você pode abrir: $appList
                Regras: nunca digite senhas, códigos de verificação, dados de cartão ou de banco; nunca pague nem compre nada;
                nunca abra apps de banco, galeria de fotos ou senhas. Não invente elementos: use os números da lista.
                Quando a tarefa estiver cumprida, responda "pronto".
            """.trimIndent()
            val poor = nodes.count { it.isClickable || it.isEditable } < 3
            val raw = (if ((wantImage || poor) && android.os.Build.VERSION.SDK_INT >= 30) askWithImage(prompt) else null)
                ?: com.lume.launcher.ai.Brain.chat(this@LumeControlService, "Você é o agente de toque da Lume. Responda apenas JSON.",
                    listOf(com.lume.launcher.data.ChatMessage(-1, "user", prompt, System.currentTimeMillis())))
            wantImage = false
            val j = org.json.JSONObject(Regex("""\{.*\}""", RegexOption.DOT_MATCHES_ALL).find(raw)?.value ?: error("A IA não entendeu a tela"))
            val node = j.optInt("i", -1).let { nodes.getOrNull(it) }
            val say = j.optString("diz")
            val n = step + 1
            when (j.optString("acao")) {
                "tocar" -> { showCard("$n. ${say.ifBlank { "Tocando" }}…"); click(node ?: error("A IA escolheu algo que não está na tela")) }
                "tocar_xy" -> { showCard("$n. ${say.ifBlank { "Tocando" }}…"); tap(j.optDouble("x").toFloat(), j.optDouble("y").toFloat(), 60) }
                "segurar" -> {
                    showCard("$n. ${say.ifBlank { "Segurando" }}…")
                    val t = node ?: error("A IA escolheu algo que não está na tela")
                    if (!(clickableParent(t) ?: t).performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
                        val b = Rect().also { t.getBoundsInScreen(it) }; tap(b.exactCenterX(), b.exactCenterY(), 700)
                    }
                }
                "digitar" -> {
                    val e = node?.takeIf { it.isEditable } ?: editables(r).firstOrNull { it.isFocused } ?: editables(r).firstOrNull() ?: error("Não achei onde digitar")
                    showCard("$n. ${say.ifBlank { "Digitando" }}…")
                    e.performAction(AccessibilityNodeInfo.ACTION_CLICK); e.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    setText(e, j.optString("texto"))
                }
                "enter" -> {
                    showCard("$n. ${say.ifBlank { "Confirmando" }}…")
                    val e = editables(r).firstOrNull { it.isFocused } ?: editables(r).firstOrNull()
                    if (e == null || android.os.Build.VERSION.SDK_INT < 30 ||
                        !e.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) error("Não consegui confirmar")
                }
                "rolar" -> {
                    showCard("$n. ${say.ifBlank { "Rolando" }}…")
                    val up = j.optString("direcao") == "cima"
                    val sc = node?.takeIf { it.isScrollable } ?: all(r).filter { it.isScrollable && it.isVisibleToUser }
                        .maxByOrNull { Rect().also { b -> it.getBoundsInScreen(b) }.let { b -> b.width() * b.height() } }
                    if (sc?.performAction(if (up) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) != true) {
                        val m = resources.displayMetrics
                        swipe(m.widthPixels / 2f, m.heightPixels * (if (up) 0.3f else 0.7f), m.heightPixels * (if (up) 0.7f else 0.3f))
                    }
                }
                "voltar" -> { showCard("$n. Voltando…"); performGlobalAction(GLOBAL_ACTION_BACK) }
                "abrir_app" -> {
                    val app = Actions.findApp(apps, j.optString("nome")) ?: error("Não achei o app “${j.optString("nome")}”")
                    showCard("$n. Abrindo o ${app.label}…")
                    startActivity((packageManager.getLaunchIntentForPackage(app.pkg) ?: error("O ${app.label} não abre")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    waitFor(8_000) { frontRoot()?.takeIf { it.packageName == app.pkg } }
                }
                "ver_imagem" -> {
                    if (android.os.Build.VERSION.SDK_INT < 30) error("Este Android não deixa eu ver a imagem da tela")
                    showCard("$n. ${say.ifBlank { "Olhando a tela" }}…"); wantImage = true; continue
                }
                "esperar" -> { showCard("$n. ${say.ifBlank { "Esperando" }}…"); delay(2_000) }
                "confirmar" -> {
                    val target = node ?: error("A IA escolheu algo que não está na tela")
                    if (prefs.autoSend || ask(j.optString("pergunta").ifBlank { "Posso continuar?" }, "Sim")) click(target)
                    else { hideCard(); return }
                }
                "pronto" -> {
                    mainPkg?.let { Learner.recipe(this, it, task, history) }
                    showCard("✓ ${j.optString("resumo").ifBlank { "Pronto" }}", done = true); return
                }
                "falhar" -> error(j.optString("motivo").ifBlank { "Não consegui fazer isso no $label" })
                else -> error("A IA respondeu algo que não entendi")
            }
            history += "$label: ${j.optString("acao")} ${node?.let { "“" + nodeLabel(it) + "”" } ?: ""} ${j.optString("nome")}".trim() +
                (j.optString("texto").takeIf { it.isNotBlank() }?.let { " (texto)" } ?: "")
        }
        showCard("⚠️ Fiz 40 passos e não terminei. Parei por segurança.", done = true)
    }

    /** Toque de dedo de verdade numa posição da tela. */
    private suspend fun tap(x: Float, y: Float, ms: Long) {
        card?.visibility = View.INVISIBLE
        val path = android.graphics.Path().apply { moveTo(x, y) }
        dispatchGesture(android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, ms)).build(), null, null)
        delay(ms + 250); card?.visibility = View.VISIBLE
    }

    private suspend fun swipe(x: Float, y1: Float, y2: Float) {
        card?.visibility = View.INVISIBLE
        val path = android.graphics.Path().apply { moveTo(x, y1); lineTo(x, y2) }
        dispatchGesture(android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 350)).build(), null, null)
        delay(600); card?.visibility = View.VISIBLE
    }

    /** Foto da tela (sem o cartão da Lume), em JPEG reduzido, e a escala usada. */
    @android.annotation.TargetApi(30)
    private suspend fun screenshot(): Pair<ByteArray, Float>? {
        card?.visibility = View.INVISIBLE
        delay(150)
        val bmp = kotlinx.coroutines.suspendCancellableCoroutine<android.graphics.Bitmap?> { cont ->
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(s: ScreenshotResult) {
                    val hw = android.graphics.Bitmap.wrapHardwareBuffer(s.hardwareBuffer, s.colorSpace)
                    val copy = hw?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    s.hardwareBuffer.close()
                    if (cont.isActive) cont.resumeWith(Result.success(copy))
                }
                override fun onFailure(errorCode: Int) { if (cont.isActive) cont.resumeWith(Result.success(null)) }
            })
        }
        card?.visibility = View.VISIBLE
        bmp ?: return null
        val scale = (720f / bmp.width).coerceAtMost(1f)
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        val out = java.io.ByteArrayOutputStream()
        small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, out)
        return out.toByteArray() to scale
    }

    /** Pergunta à IA mostrando a imagem da tela; converte as coordenadas de volta para a tela real. */
    private suspend fun askWithImage(prompt: String): String? {
        if (android.os.Build.VERSION.SDK_INT < 30) return null
        val shot = screenshot() ?: return null
        val (w, h) = resources.displayMetrics.let { (it.widthPixels * shot.second).toInt() to (it.heightPixels * shot.second).toInt() }
        val text = com.lume.launcher.ai.Brain.vision(this, prompt +
            "\nA IMAGEM anexada é a tela agora ($w x $h pixels). Para tocar no que só aparece na imagem, use tocar_xy com x,y EM PIXELS DA IMAGEM.",
            shot.first) ?: return null
        val j = Regex("""\{.*\}""", RegexOption.DOT_MATCHES_ALL).find(text)?.value?.let { runCatching { org.json.JSONObject(it) }.getOrNull() } ?: return text
        if (j.optString("acao") == "tocar_xy") { j.put("x", j.optDouble("x") / shot.second); j.put("y", j.optDouble("y") / shot.second) }
        return j.toString()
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
