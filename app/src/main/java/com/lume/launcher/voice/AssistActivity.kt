package com.lume.launcher.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import com.lume.launcher.LumeViewModel
import com.lume.launcher.MainActivity
import com.lume.launcher.data.Prefs
import com.lume.launcher.routine.Reminders
import com.lume.launcher.ui.LumeTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * A Lume por cima de qualquer app (botão de ligar, bloco da barra de cima ou dizendo "Lume").
 *
 * O ditado é contínuo, como no Claude: o texto vai sendo escrito enquanto você fala, as pausas
 * não cortam nada, você pode corrigir o texto e mandar quando quiser.
 * No modo conversa (ou quando chamou dizendo "Lume") ela envia sozinha quando você termina,
 * responde falando e volta a ouvir.
 */
class AssistActivity : ComponentActivity() {
    private val vm: LumeViewModel by viewModels()
    private val prefs by lazy { Prefs(this) }
    private val main = Handler(Looper.getMainLooper())

    lateinit var dictation: Dictation
        private set
    lateinit var speaker: Speaker
        private set

    /** O texto que está sendo ditado/escrito (dá para editar antes de enviar). */
    var draft by mutableStateOf("")
    var hint by mutableStateOf<String?>(null)
        private set
    /** Mãos livres: envia sozinho ao terminar de falar e volta a ouvir depois da resposta. */
    var handsFree by mutableStateOf(false)
        private set

    private var keepOpen = false
    private var finishWhenDone = false
    private var askedByVoice = false
    private var dictatedSomething = false

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        keepOpen = false
        if (ok) listen() else hint = "Sem o microfone, digite sua pergunta aqui embaixo."
    }

    private val googleVoice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        keepOpen = false
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
            draft = Dictation.append(draft, it); dictatedSomething = true
        }
    }

    private val autoSend = Runnable {
        if (handsFree && dictation.active && !dictation.speaking && dictation.partial.isBlank() && draft.isNotBlank()) send()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        vm.voiceMode = true
        vm.refreshApps()
        vm.refreshUsage()
        handsFree = prefs.conversationMode || intent.getBooleanExtra(EXTRA_FROM_HOTWORD, false)
        // Chamada pelo "Lume" com a tela desligada/bloqueada: acende a tela e aparece por cima do bloqueio.
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        vm.unlockGate = { unlock() }
        speaker = Speaker(this, lifecycleScope)
        dictation = Dictation(this).apply {
            bias = { vm.voiceBias() }
            onText = onText@{ phrase ->
                // Comandos na hora, sem esperar a IA: "escreva …" com uma conversa aberta, e "envie".
                if (draft.isBlank() && startWriteIfPossible(phrase)) return@onText
                if (draft.isBlank() && VoiceCommands.isSend(phrase) && sendBelowNow()) return@onText
                draft = Dictation.append(draft, phrase)
                dictatedSomething = true
                main.removeCallbacks(autoSend)
            }
            onPause = {
                main.removeCallbacks(autoSend)
                if (handsFree) main.postDelayed(autoSend, 1400)
            }
        }
        applyWindow()
        setContent { LumeTheme { VoiceOverlay(vm, this) } }


        // Resposta pronta: fala (se você perguntou falando) e, no modo conversa, volta a ouvir.
        lifecycleScope.launch {
            snapshotFlow { vm.thinking }.distinctUntilChanged().collect { thinking ->
                if (thinking) return@collect
                if (finishWhenDone) { finish(); return@collect }
                val last = vm.messages.lastOrNull()?.takeIf { it.role == "model" } ?: return@collect
                // Só volta a ouvir sozinha no "modo conversa"; chamada pelo nome, ela responde e para.
                val again = askedByVoice && prefs.conversationMode
                if (!prefs.conversationMode) handsFree = false
                if (askedByVoice && vm.voiceSpeak) speaker.speak(last.text) { if (again && !isFinishing) followUp() }
                else if (again) followUp()
            }
        }
        lifecycleScope.launch {
            snapshotFlow { vm.toast }.collect { t -> if (t != null) { Toast.makeText(this@AssistActivity, t, Toast.LENGTH_LONG).show(); vm.toast = null } }
        }
        if (savedInstanceState == null) listen()
        if (intent.getBooleanExtra(EXTRA_FROM_HOTWORD, false)) main.postDelayed(closeIfSilent, 9_000)
    }

    /** Chamada pelo "Lume" mas ninguém pediu nada: fecha sozinha em vez de ficar aberta ouvindo. */
    private val closeIfSilent = Runnable {
        if (!vm.thinking && draft.isBlank() && dictation.partial.isBlank() && vm.messages.none { it.role == "user" && System.currentTimeMillis() - it.createdAt < 15_000 }) finish()
    }

    /** Chamou a Lume de novo com a janela aberta: volta a ouvir. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_FROM_HOTWORD, false)) { handsFree = true; main.removeCallbacks(closeIfSilent); main.postDelayed(closeIfSilent, 9_000) }
        if (!vm.thinking) listen()
    }

    /**
     * A janela cobre só o cartão (não a tela toda): assim o Android continua mostrando o app
     * por baixo para a Lume (senão ela não acha a conversa aberta para escrever).
     * Escurecer o fundo e fechar ao tocar fora são feitos pela própria janela.
     */
    private fun applyWindow() {
        val w = window
        val lp = w.attributes
        lp.width = android.view.WindowManager.LayoutParams.MATCH_PARENT
        lp.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT
        lp.gravity = android.view.Gravity.BOTTOM
        lp.dimAmount = 0.38f
        w.attributes = lp
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        // Tocou fora do cartão: fecha.
        if (event.action == android.view.MotionEvent.ACTION_OUTSIDE) { close(); return true }
        return super.onTouchEvent(event)
    }

    // ---------------- Ditar na conversa aberta ----------------

    private fun startWriteIfPossible(text: String): Boolean {
        val rest = VoiceCommands.writeRest(text) ?: return false
        val svc = com.lume.launcher.agent.LumeControlService.instance ?: return false
        val pkg = svc.appBelow() ?: return false
        if (com.lume.launcher.agent.Privacy.isBlocked(this, pkg) || svc.inputBelow() == null) return false
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("app")
        val target = svc.chatNameBelow()?.let { "$label · $it" } ?: label
        // O painel de ditar fica por cima da conversa (pelo "Controlar apps"); esta janela sai da frente.
        main.removeCallbacksAndMessages(null)
        speaker.stop()
        dictation.stop()
        draft = ""
        svc.startWriting(target, rest)
        finish()
        return true
    }

    /** "Envie" sozinho, com uma mensagem já escrita na conversa aberta. */
    private fun sendBelowNow(): Boolean {
        val svc = com.lume.launcher.agent.LumeControlService.instance ?: return false
        if (svc.appBelow()?.let { !com.lume.launcher.agent.Privacy.isBlocked(this, it) } != true) return false
        if (!svc.sendBelow()) return false
        dictation.stop(); hint = "✓ Enviada"
        main.postDelayed({ if (!isFinishing) finish() }, 900)
        return true
    }

    /** Modo conversa: escuta a próxima pergunta, mas se ninguém falar em 8 s ela para (não fica ouvindo a TV). */
    private val giveUp = Runnable {
        if (dictation.active && draft.isBlank() && dictation.partial.isBlank()) { dictation.stop(); hint = "Parei de ouvir. Toque no microfone ou diga “Lume”." }
    }

    private fun followUp() {
        handsFree = true
        listen()
        main.removeCallbacks(giveUp); main.postDelayed(giveUp, 8_000)
    }

    /** Pede para desbloquear (digital, rosto ou senha) antes de mexer em apps com o celular bloqueado. */
    private suspend fun unlock(): Boolean {
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (!km.isKeyguardLocked) return true
        hint = "Desbloqueie o celular para eu continuar"
        return kotlinx.coroutines.suspendCancellableCoroutine { c ->
            km.requestDismissKeyguard(this, object : android.app.KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { if (c.isActive) c.resumeWith(Result.success(true)) }
                override fun onDismissCancelled() { if (c.isActive) c.resumeWith(Result.success(false)) }
                override fun onDismissError() { if (c.isActive) c.resumeWith(Result.success(false)) }
            })
        }
    }

    fun listen() {
        speaker.stop()
        hint = null
        if (vm.thinking || dictation.active) return
        if (!dictation.available) { googleVoiceFallback(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            keepOpen = true
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        dictation.start()
    }

    /** Botão do microfone: liga/desliga o ditado (e interrompe a Lume se ela estiver falando). */
    fun toggleMic() {
        if (speaker.speaking) { speaker.stop(); listen(); return }
        if (dictation.active) { main.removeCallbacks(autoSend); dictation.stop() } else listen()
    }

    fun toggleHandsFree() {
        handsFree = !handsFree
        prefs.conversationMode = handsFree
        hint = if (handsFree) "Modo conversa: eu envio quando você terminar de falar e respondo falando." else "Modo conversa desligado: você envia quando quiser."
    }

    private fun googleVoiceFallback() {
        keepOpen = true
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale com a Lume")
        runCatching { googleVoice.launch(i) }.onFailure {
            keepOpen = false
            hint = "Reconhecimento de voz indisponível neste celular. Digite sua pergunta aqui embaixo."
        }
    }

    /** Envia o texto (ditado e/ou digitado). */
    fun send() {
        main.removeCallbacks(autoSend)
        dictation.stop() // termina a frase que estava sendo ouvida e não escuta a própria voz da Lume
        val t = draft.trim()
        if (t.isEmpty() || vm.thinking) return
        if (startWriteIfPossible(t)) return
        if (VoiceCommands.isSend(t) && sendBelowNow()) { draft = ""; return }
        speaker.stop()
        hint = null
        askedByVoice = dictatedSomething
        dictatedSomething = false
        draft = ""
        vm.send(t)
    }

    fun stopSpeaking() = speaker.stop()

    /** "Continuar no chat": abre a Lume no chat desta conversa. */
    fun openInChat() {
        val id = vm.chatId ?: return
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(Reminders.EXTRA_OPEN, "chat")
                .putExtra(EXTRA_CHAT, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    fun close() {
        main.removeCallbacks(autoSend)
        speaker.stop()
        dictation.stop()
        if (vm.thinking) { finishWhenDone = true; moveTaskToBack(true) } else finish()
    }

    override fun onStop() {
        super.onStop()
        // Abriu outro app (ex.: "abre o WhatsApp") ou saiu: a janela some.
        if (keepOpen || isChangingConfigurations || isFinishing) return
        main.removeCallbacks(autoSend)
        dictation.stop()
        if (vm.thinking) finishWhenDone = true else if (!speaker.speaking) finish()
    }

    override fun onDestroy() {
        if (vm.unlockGate != null) vm.unlockGate = null
        main.removeCallbacksAndMessages(null)
        dictation.destroy()
        speaker.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CHAT = "lume_chat_id"
        const val EXTRA_FROM_HOTWORD = "lume_hotword"
    }
}
