package com.lume.launcher.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import com.lume.launcher.R
import com.lume.launcher.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * "Lume!": a Lume fica ouvindo só o próprio nome, sem internet (reconhecimento offline Vosk,
 * nada sai do celular). Só com a tela ligada e desbloqueada, e para quando outro app usa o microfone.
 */
object Hotword {
    private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip"
    private const val MODEL_DIR = "vosk-pt"
    /** "lume" + palavras parecidas, para "volume", "costume"… não acordarem a Lume. */
    // Palavras parecidas competem com "lume" para ela não acordar com "ciúme", "volume", "lumeira"…
    /**
     * Decide se a frase foi mesmo "Lume": a palavra com confiança alta, sozinha
     * (ou ao lado de ruído / outro "Lume"), nunca grudada em outra palavra da lista.
     */
    fun isWake(words: List<Pair<String, Double>>, double: Boolean, sensitivity: Int = 1): Boolean {
        val ok = setOf("[unk]", "lume")
        val minConf = when (sensitivity) { 0 -> 0.78; 2 -> 0.5; else -> 0.6 }
        for (i in words.indices) {
            val (w, conf) = words[i]
            if (w != "lume" || conf < minConf) continue
            val prev = words.getOrNull(i - 1)?.first; val next = words.getOrNull(i + 1)?.first
            // Baixa: nada grudado. Normal/alta: só barra o que forma outra palavra ("uma lume" = lumeira, "lúmen"…).
            if (sensitivity == 0 && ((prev != null && prev !in ok) || (next != null && next !in ok))) continue
            if (sensitivity > 0 && (prev in setOf("uma", "legume", "lúmen") || next in setOf("uma", "nome"))) continue
            if (!double) return true
            val other = words.getOrNull(i + 1)
            if (other != null && other.first == "lume" && other.second >= 0.6) return true
        }
        return false
    }

    /** Palpite parcial (acorda na hora, sem esperar a frase acabar). */
    fun isPartialWake(text: String, double: Boolean, sensitivity: Int): Boolean {
        if (sensitivity == 0) return false
        val w = text.split(' ').filter { it.isNotBlank() }
        val n = w.count { it == "lume" }
        if (n == 0 || (double && n < 2)) return false
        if (sensitivity == 2) return w.getOrNull(w.indexOf("lume") - 1) !in setOf("uma", "legume", "lúmen")
        return w.size <= 3 && w.all { it == "lume" || it == "[unk]" }
    }

    const val GRAMMAR = """["lume", "volume", "costume", "perfume", "legume", "lúmen", "fome", "nome", "uma", "ciúme", "lumeira", "cardume", "queixume", "leme", "[unk]"]"""

    @Volatile internal var pausedBy = 0

    fun modelDir(ctx: Context) = File(ctx.filesDir, MODEL_DIR)
    fun modelReady(ctx: Context) = File(modelDir(ctx), "am/final.mdl").exists() || File(modelDir(ctx), "final.mdl").exists()

    fun hasMic(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    /** "Aparecer sobre outros apps": sem isso o Android não deixa a Lume abrir por cima de outro app. */
    fun canOverlay(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun openOverlaySettings(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Baixa o "ouvido" offline da Lume (~32 MB, uma vez só). */
    suspend fun downloadModel(ctx: Context, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val zip = File(ctx.cacheDir, "vosk-pt.zip")
        val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (conn.responseCode !in 200..299) error("Erro ${conn.responseCode} ao baixar")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: 32_453_112L
            conn.inputStream.use { input ->
                zip.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        progress((done.toFloat() / total).coerceAtMost(0.99f))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val tmp = File(ctx.filesDir, "$MODEL_DIR.tmp").apply { deleteRecursively(); mkdirs() }
        val base = tmp.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                // Tira a pasta de cima do zip (vosk-model-small-pt-0.3/…).
                val name = e.name.substringAfter('/', "")
                if (name.isEmpty()) continue
                val f = File(tmp, name)
                if (!f.canonicalPath.startsWith(base)) continue // nunca escreve fora da pasta
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
            }
        }
        zip.delete()
        val dir = modelDir(ctx)
        dir.deleteRecursively()
        if (!tmp.renameTo(dir)) error("Não deu para salvar o modelo de voz")
        progress(1f)
    }

    /** Liga ou desliga conforme a configuração (chamado quando a Lume abre). */
    fun sync(ctx: Context) {
        val on = Prefs(ctx).hotword && hasMic(ctx) && modelReady(ctx)
        val i = Intent(ctx, HotwordService::class.java)
        if (on) runCatching { ctx.startForegroundService(i) } else ctx.stopService(i)
    }

    /** A Lume vai usar o microfone (ditado): solta o microfone. */
    fun pause(ctx: Context) {
        pausedBy++
        HotwordService.instance?.refresh()
    }

    fun resume(ctx: Context) {
        pausedBy = (pausedBy - 1).coerceAtLeast(0)
        HotwordService.instance?.refresh()
    }
}

/**
 * Lê o microfone direto (em vez do SpeechService do Vosk) para poder ajustar o volume:
 * no modo "reconhecimento de voz" muitos celulares mandam o áudio baixo e sem ganho,
 * e o "Lume" dito a um metro de distância se perdia. Aqui entra um ganho automático
 * (mais a redução de ruído do próprio celular, se houver).
 */
class MicLoop(
    private val rec: Recognizer,
    private val onPartial: (String) -> Unit,
    private val onResult: (String) -> Unit,
    private val onError: () -> Unit,
) {
    @Volatile private var running = false
    private var thread: Thread? = null
    private val main = Handler(Looper.getMainLooper())

    @android.annotation.SuppressLint("MissingPermission")
    fun start() {
        running = true
        thread = Thread {
            val rate = 16000
            val min = android.media.AudioRecord.getMinBufferSize(rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT)
            val ar = runCatching {
                android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                    android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 3200) * 2)
            }.getOrNull()
            if (ar == null || ar.state != android.media.AudioRecord.STATE_INITIALIZED) { ar?.release(); main.post(onError); return@Thread }
            val ns = runCatching { if (android.media.audiofx.NoiseSuppressor.isAvailable()) android.media.audiofx.NoiseSuppressor.create(ar.audioSessionId)?.apply { enabled = true } else null }.getOrNull()
            val agcFx = runCatching { if (android.media.audiofx.AutomaticGainControl.isAvailable()) android.media.audiofx.AutomaticGainControl.create(ar.audioSessionId)?.apply { enabled = true } else null }.getOrNull()
            val buf = ShortArray(1600) // 0,1 s
            var gain = 1.0; var noise = 200.0
            try {
                ar.startRecording()
                while (running) {
                    val n = ar.read(buf, 0, buf.size)
                    if (n <= 0) { if (n < 0) { main.post(onError); break } else continue }
                    // Ganho automático: sobe a voz até ~4000 de nível, sem inflar o chiado do silêncio.
                    var sum = 0.0
                    for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
                    val rms = kotlin.math.sqrt(sum / n) + 1e-6
                    noise = if (rms < noise * 3) minOf(noise * 1.01 + 1, rms) else noise * 1.002
                    if (rms > noise * 2) gain = 0.9 * gain + 0.1 * minOf(12.0, 4000.0 / rms)
                    if (gain != 1.0) for (i in 0 until n) buf[i] = (buf[i] * gain).coerceIn(-32768.0, 32767.0).toInt().toShort()
                    if (rec.acceptWaveForm(buf, n)) { val r = rec.result; main.post { onResult(r) } }
                    else { val p = rec.partialResult; main.post { onPartial(p) } }
                }
            } catch (e: Exception) { main.post(onError) }
            finally {
                runCatching { ar.stop() }; ar.release(); ns?.release(); agcFx?.release()
                runCatching { rec.close() }
            }
        }.apply { name = "lume-hotword"; start() }
    }

    /** Para e espera soltar o microfone (o ditado vai precisar dele logo em seguida). */
    fun stop() {
        running = false
        runCatching { thread?.join(600) }
        thread = null
    }
}

class HotwordService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var speech: MicLoop? = null
    private var screenOn = true
    private var otherRecording = false
    private var lastTrigger = 0L
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            screenOn = i.action != Intent.ACTION_SCREEN_OFF
            refresh()
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            // Outro app (ligação, gravador, WhatsApp…) quer o microfone: a Lume sai da frente.
            val others = configs.size - (if (speech != null) 1 else 0)
            val busy = others > 0
            if (busy != otherRecording) { otherRecording = busy; main.postDelayed({ refresh() }, if (busy) 0 else 1500) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Ouvindo “Lume”", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Aparece enquanto a Lume espera você chamar pelo nome"
            setShowBadge(false)
        })
        val stop = PendingIntent.getService(this, 1, Intent(this, HotwordService::class.java).setAction(ACTION_OFF), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 2, Intent(this, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Diga “Lume” para chamar")
            .setContentText("Ouvindo só o nome dela, sem internet")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Desligar", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(NOTIF_ID, n)
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(screenReceiver, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) })
        audio.registerAudioRecordingCallback(recordingCallback, main)
        Thread {
            model = runCatching { Model(Hotword.modelDir(this).absolutePath) }.getOrNull()
            main.post { if (model == null) stopSelf() else refresh() }
        }.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_OFF) {
            Prefs(this).hotword = false
            stopSelf()
            return START_NOT_STICKY
        }
        refresh()
        return START_STICKY
    }

    /** Liga ou solta o microfone conforme a tela, o ditado da Lume e outros apps. */
    fun refresh() {
        main.post {
            val want = model != null && (screenOn || Prefs(this).hotwordScreenOff) && Hotword.pausedBy == 0 && !otherRecording && Hotword.hasMic(this)
            if (want && speech == null) startListening() else if (!want && speech != null) stopListening()
        }
    }

    private fun startListening() {
        val m = model ?: return
        runCatching {
            val rec = Recognizer(m, 16000f, Hotword.GRAMMAR).apply { setWords(true) }
            speech = MicLoop(rec, onPartial = { checkPartial(it) }, onResult = { check(it) }, onError = {
                stopListening(); main.postDelayed({ refresh() }, 2000)
            }).also { it.start() }
        }.onFailure { speech = null }
    }

    private fun stopListening() {
        speech?.stop()
        speech = null
    }

    private fun checkPartial(json: String?) {
        val text = runCatching { JSONObject(json ?: return).optString("partial") }.getOrNull() ?: return
        val p = Prefs(this)
        if (Hotword.isPartialWake(text, p.hotwordDouble, p.hotwordSensitivity)) wake()
    }

    private fun check(json: String?) {
        val words = runCatching {
            val arr = JSONObject(json ?: return).optJSONArray("result") ?: return
            (0 until arr.length()).map { arr.getJSONObject(it).let { w -> w.optString("word") to w.optDouble("conf") } }
        }.getOrNull() ?: return
        val p = Prefs(this)
        if (!Hotword.isWake(words, p.hotwordDouble, p.hotwordSensitivity)) return
        wake()
    }

    private fun wake() {
        val now = System.currentTimeMillis()
        if (now - lastTrigger < 3000) return
        lastTrigger = now
        stopListening() // o ditado da Lume vai precisar do microfone
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 60).startTone(ToneGenerator.TONE_PROP_BEEP, 120) }
        runCatching {
            startActivity(Intent(this, AssistActivity::class.java)
                .putExtra(AssistActivity.EXTRA_FROM_HOTWORD, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        main.postDelayed({ refresh() }, 1500)
    }

    override fun onDestroy() {
        instance = null
        main.removeCallbacksAndMessages(null)
        stopListening()
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { audio.unregisterAudioRecordingCallback(recordingCallback) }
        model?.close()
        model = null
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: HotwordService? = null
        private const val CHANNEL = "hotword"
        private const val NOTIF_ID = 7001
        private const val ACTION_OFF = "com.lume.launcher.HOTWORD_OFF"
    }
}
