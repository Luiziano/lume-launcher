package com.lume.launcher.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lume.launcher.BuildConfig
import com.lume.launcher.ai.Gemini
import com.lume.launcher.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * A voz da Lume. "Natural" usa as vozes do Gemini (soam como gente); se falhar
 * (sem internet, limite do plano grátis), usa a voz do próprio celular na hora.
 */
class Speaker(private val ctx: Context, private val scope: CoroutineScope) {
    private val prefs = Prefs(ctx)
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var track: AudioTrack? = null
    private var job: Job? = null
    private var onDone: (() -> Unit)? = null
    /** A voz natural falhou nesta sessão: não fica tentando de novo a cada frase. */
    private var naturalFailed = false

    var speaking by mutableStateOf(false)
        private set
    /** Preparando a voz natural (o áudio está sendo gerado). */
    var preparing by mutableStateOf(false)
        private set

    init {
        tts = TextToSpeech(ctx) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) applyAndroidVoice()
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { scope.launch { finished() } }
            @Deprecated("") override fun onError(id: String?) { scope.launch { finished() } }
        })
    }

    private fun applyAndroidVoice() {
        val t = tts ?: return
        t.language = Locale("pt", "BR")
        prefs.androidVoice?.let { name -> t.voices?.firstOrNull { it.name == name }?.let { t.voice = it } }
        t.setSpeechRate(prefs.voiceRate)
    }

    /** Vozes em português instaladas no celular (as melhores primeiro). */
    fun androidVoices(): List<Voice> = runCatching {
        tts?.voices.orEmpty()
            .filter { it.locale.language == "pt" && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareByDescending<Voice> { it.locale.country == "BR" }.thenByDescending { it.quality }.thenBy { it.name })
    }.getOrDefault(emptyList())

    fun speak(raw: String, done: (() -> Unit)? = null) {
        stop()
        val text = clean(raw)
        if (text.isEmpty()) { done?.invoke(); return }
        onDone = done
        speaking = true
        val key = com.lume.launcher.ai.Endpoints.also { it.init(ctx) }.keyOr(prefs.geminiKey)
        if (prefs.voiceEngine == "natural" && key.isNotBlank() && !naturalFailed) {
            preparing = true
            job = scope.launch {
                // Se a voz natural demorar, fala com a voz do celular para não deixar você esperando.
                val audio = kotlinx.coroutines.withTimeoutOrNull(7_000) { runCatching { Gemini.speech(key, text.take(1200), prefs.naturalVoice) }.getOrNull() }
                preparing = false
                if (!speaking) return@launch
                if (audio == null) { naturalFailed = true; speakAndroid(text) } else play(audio)
            }
        } else speakAndroid(text)
    }

    private fun speakAndroid(text: String) {
        if (!ttsReady) { finished(); return }
        applyAndroidVoice()
        tts?.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "lume")
    }

    private suspend fun play(s: Gemini.Speech) {
        withContext(Dispatchers.IO) {
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(s.rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(s.rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 16_384))
                .build()
            track = t
            runCatching {
                t.play()
                var off = 0
                while (off < s.pcm.size && speaking && track === t) {
                    val n = t.write(s.pcm, off, minOf(8192, s.pcm.size - off))
                    if (n <= 0) break
                    off += n
                }
                // Espera o fim do que já foi para o alto-falante.
                val frames = s.pcm.size / 2
                while (speaking && track === t && t.playbackHeadPosition < frames) Thread.sleep(40)
            }
            runCatching { t.stop(); t.release() }
            if (track === t) track = null
        }
        if (speaking) finished()
    }

    private fun finished() {
        if (!speaking) return
        speaking = false
        preparing = false
        val d = onDone
        onDone = null
        d?.invoke()
    }

    fun stop() {
        job?.cancel()
        job = null
        tts?.stop()
        track?.let { runCatching { it.pause(); it.flush() } }
        track = null
        speaking = false
        preparing = false
        onDone = null
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }

    companion object {
        /** Vozes naturais do Gemini que soam bem em português. */
        val NATURAL_VOICES = listOf(
            "Kore" to "Feminina · firme", "Aoede" to "Feminina · leve", "Leda" to "Feminina · jovem", "Zephyr" to "Feminina · alegre",
            "Charon" to "Masculina · calma", "Puck" to "Masculina · animada", "Orus" to "Masculina · firme", "Fenrir" to "Masculina · empolgada",
        )

        /** Tira markdown, marcações e emojis para a fala ficar limpa. */
        fun clean(raw: String): String = com.lume.launcher.ui.stripTags(raw)
            .replace(Regex("""\*\*|__|[*_#`>]"""), "")
            .replace(Regex("""[\x{1F000}-\x{1FAFF}\x{2600}-\x{27BF}\x{FE0F}\x{200D}]"""), "")
            .replace(Regex("""^\s*[-•]\s+""", RegexOption.MULTILINE), "")
            .replace(Regex("""\n{2,}"""), ".\n")
            .trim()
    }
}
