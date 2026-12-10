package com.lume.launcher.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Ditado contínuo, no estilo do Claude: enquanto está ligado, o texto vai sendo escrito
 * e o microfone NÃO desliga quando você faz uma pausa. Cada frase reconhecida é somada
 * ao texto (onText); o que ainda está sendo ouvido aparece em [partial].
 * Só para quando você toca no microfone de novo (ou depois de 2 minutos em silêncio).
 */
class Dictation(private val ctx: Context) {
    var active by mutableStateOf(false)
        private set
    /** O que está sendo ouvido agora (ainda pode mudar). */
    var partial by mutableStateOf("")
        private set
    /** Volume da voz, de 0 a 1 (para animar o microfone). */
    var level by mutableStateOf(0f)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** A pessoa está falando neste momento. */
    var speaking by mutableStateOf(false)
        private set

    /** Frase reconhecida e confirmada: quem usa soma ao texto. */
    var onText: (String) -> Unit = {}
    /** Ficou em silêncio depois de falar (para o "modo conversa" enviar sozinho). */
    var onPause: () -> Unit = {}
    /** Palavras que devem ser reconhecidas melhor (Lume, nomes de apps, da rotina…). */
    var bias: () -> List<String> = { listOf("Lume") }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var lastSpeech = 0L
    private var failures = 0
    private val idleStop = Runnable { if (active && System.currentTimeMillis() - lastSpeech > IDLE_MS) stop() }

    val available get() = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun start() {
        if (active) return
        error = null
        failures = 0
        active = true
        lastSpeech = System.currentTimeMillis()
        Hotword.pause(ctx)
        listen()
    }

    fun stop() {
        if (!active) return
        active = false
        speaking = false
        level = 0f
        main.removeCallbacksAndMessages(null)
        // Termina a frase que estava sendo ouvida (vira texto) antes de desligar.
        val pending = partial
        partial = ""
        recognizer?.cancel()
        if (pending.isNotBlank()) onText(pending)
        Hotword.resume(ctx)
    }

    fun toggle() = if (active) stop() else start()

    fun destroy() {
        stop()
        recognizer?.destroy()
        recognizer = null
    }

    private fun listen() {
        if (!active) return
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(ctx).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
            // Espera mais antes de achar que a frase acabou (alguns celulares respeitam).
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        if (Build.VERSION.SDK_INT >= 33) {
            // Pontuação e letras maiúsculas automáticas + palavras que importam para a Lume.
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
            i.putExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(bias().filter { it.isNotBlank() }.distinct().take(60)))
        }
        runCatching { r.startListening(i) }.onFailure { retry(400) }
    }

    private fun retry(delayMs: Long) {
        if (!active) return
        main.postDelayed({ listen() }, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { failures = 0 }
        override fun onBeginningOfSpeech() { speaking = true; lastSpeech = System.currentTimeMillis() }
        override fun onRmsChanged(rmsdB: Float) {
            level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (rmsdB > 4f) lastSpeech = System.currentTimeMillis()
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { speaking = false; level = 0f }
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(results: Bundle?) {
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let { partial = it; lastSpeech = System.currentTimeMillis() }
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                .ifEmpty { partial.trim() }
            partial = ""
            speaking = false
            if (text.isNotEmpty()) { onText(text); onPause() }
            // Continua ouvindo: a pausa não encerra o ditado.
            if (active) { scheduleIdleStop(); retry(60) }
        }

        override fun onError(code: Int) {
            speaking = false
            level = 0f
            if (!active) return
            val pending = partial.trim()
            partial = ""
            if (pending.isNotEmpty()) { onText(pending); onPause() }
            when (code) {
                // Silêncio: só recomeça a ouvir.
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { scheduleIdleStop(); retry(60) }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    recognizer?.destroy(); recognizer = null
                    if (++failures > 5) fail("O reconhecimento de voz parou. Toque no microfone de novo.") else retry(300L * failures)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("A Lume precisa da permissão do microfone.")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    if (++failures > 3) fail("Sem internet para reconhecer a voz.") else retry(800)
                else -> if (++failures > 5) fail("Não consegui ouvir. Toque no microfone de novo.") else retry(300)
            }
        }
    }

    private fun scheduleIdleStop() {
        main.removeCallbacks(idleStop)
        main.postDelayed(idleStop, IDLE_MS + 500)
    }

    private fun fail(msg: String) {
        error = msg
        stop()
    }

    companion object {
        private const val IDLE_MS = 120_000L

        /** Junta uma frase nova ao texto: espaço, e maiúscula no começo de frase. */
        fun append(text: String, phrase: String): String {
            val p = phrase.trim()
            if (p.isEmpty()) return text
            val t = text.trimEnd()
            if (t.isEmpty()) return p.replaceFirstChar { it.uppercase() }
            val newSentence = t.last() in ".!?\n"
            return t + " " + if (newSentence) p.replaceFirstChar { it.uppercase() } else p
        }
    }
}
