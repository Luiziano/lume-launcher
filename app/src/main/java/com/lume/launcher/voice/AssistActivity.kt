package com.lume.launcher.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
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
import com.lume.launcher.routine.Reminders
import com.lume.launcher.ui.LumeTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * A Lume por cima de qualquer app: abre ao segurar o botão de ligar / deslizar do canto
 * (quando a Lume é o assistente do celular) ou pelo bloco "Lume" das configurações rápidas.
 * Já começa ouvindo; responde na própria janela e pode falar a resposta.
 */
class AssistActivity : ComponentActivity() {
    private val vm: LumeViewModel by viewModels()

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    /** Uma tela nossa está por cima (permissão do microfone, voz do Google): não fechar. */
    private var keepOpen = false
    /** Saiu da tela no meio de uma resposta: fecha quando ela terminar (para salvar no chat). */
    private var finishWhenDone = false
    private var askedByVoice = false

    var listening by mutableStateOf(false)
        private set
    var heard by mutableStateOf("")
        private set
    var level by mutableStateOf(0f)
        private set
    var hint by mutableStateOf<String?>(null)
        private set

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        keepOpen = false
        if (ok) listen() else hint = "Sem o microfone, digite sua pergunta aqui embaixo."
    }

    private val googleVoice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        keepOpen = false
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (text.isNullOrBlank()) hint = "Não ouvi nada. Toque no microfone para tentar de novo." else ask(text, byVoice = true)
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
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("pt", "BR")
        }
        setContent { LumeTheme { VoiceOverlay(vm, this) } }

        // Resposta terminou: fala (se a pergunta foi por voz) e fecha se a pessoa já saiu.
        lifecycleScope.launch {
            snapshotFlow { vm.thinking }.distinctUntilChanged().collect { thinking ->
                if (thinking) return@collect
                if (finishWhenDone) { finish(); return@collect }
                val last = vm.messages.lastOrNull()
                if (askedByVoice && vm.voiceSpeak && last?.role == "model") speak(last.text)
            }
        }
        lifecycleScope.launch {
            snapshotFlow { vm.toast }.collect { t -> if (t != null) { Toast.makeText(this@AssistActivity, t, Toast.LENGTH_LONG).show(); vm.toast = null } }
        }
        if (savedInstanceState == null) listen()
    }

    /** Chamou a Lume de novo com a janela aberta: ouve outra vez. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!vm.thinking) listen()
    }

    fun listen() {
        tts?.stop()
        hint = null
        if (vm.thinking) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { googleVoiceFallback(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            keepOpen = true
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(listener)
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            )
        }
        heard = ""
        listening = true
    }

    fun stopListening() {
        recognizer?.stopListening()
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

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { level = 0f }
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let { heard = it }
        }
        override fun onResults(results: Bundle?) {
            listening = false
            level = 0f
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.ifBlank { null } ?: heard
            if (text.isBlank()) hint = "Não ouvi nada. Toque no microfone para tentar de novo." else ask(text, byVoice = true)
        }
        override fun onError(error: Int) {
            listening = false
            level = 0f
            hint = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Não ouvi nada. Toque no microfone para tentar de novo."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "Sem internet para ouvir. Digite sua pergunta."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "A Lume precisa do microfone. Toque no microfone para permitir."
                else -> { if (heard.isBlank()) { googleVoiceFallback(); null } else "Não entendi. Toque no microfone e fale de novo." }
            }
            if (heard.isNotBlank() && hint == null) ask(heard, byVoice = true)
        }
    }

    fun ask(text: String, byVoice: Boolean) {
        val t = text.trim()
        if (t.isEmpty() || vm.thinking) return
        tts?.stop()
        hint = null
        heard = t
        askedByVoice = byVoice
        vm.send(t)
    }

    private fun speak(raw: String) {
        if (!ttsReady) return
        val clean = com.lume.launcher.ui.stripTags(raw)
            .replace(Regex("[*_#`>]"), "")
            .replace(Regex("[\\p{So}\\p{Cn}\\x{1F000}-\\x{1FAFF}]"), "")
            .replace("⚠️", "")
            .trim()
        if (clean.isNotEmpty()) tts?.speak(clean.take(3500), TextToSpeech.QUEUE_FLUSH, null, "lume")
    }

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
        tts?.stop()
        recognizer?.cancel()
        if (vm.thinking) { finishWhenDone = true; moveTaskToBack(true) } else finish()
    }

    override fun onStop() {
        super.onStop()
        // Abriu outro app (ex.: "abre o WhatsApp") ou saiu: a janela some.
        if (keepOpen || isChangingConfigurations || isFinishing) return
        recognizer?.cancel()
        listening = false
        if (vm.thinking) finishWhenDone = true else finish()
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        tts?.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CHAT = "lume_chat_id"
    }
}
