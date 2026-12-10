package com.lume.launcher.ai

import com.lume.launcher.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cliente mínimo da API Gemini (REST + streaming SSE), sem bibliotecas extras.
 * A resposta chega aos poucos (onText) e há um limite total de tempo,
 * então o app nunca fica "pensando" para sempre.
 */
object Gemini {

    class GeminiException(message: String, val code: Int = 0) : Exception(message)

    /** Identidade do app enviada junto com a chave, para a chave poder ser restrita só à Lume. */
    var androidPackage: String? = null
    var androidCertSha1: String? = null

    /** O mesmo modelo para todo mundo (rápido e barato). */
    const val MODEL = "gemini-flash-lite-latest"

    private const val TOTAL_TIMEOUT_MS = 60_000L

    @Volatile private var current: HttpURLConnection? = null
    @Volatile private var stopReason: String? = null

    /** Interrompe a resposta em andamento (botão Cancelar). */
    fun cancel() {
        stopReason = "Resposta cancelada."
        current?.disconnect()
    }

    suspend fun chat(
        apiKey: String,
        model: String,
        system: String,
        history: List<ChatMessage>,
        onText: (String) -> Unit = {},
    ): String = coroutineScope {
        stopReason = null
        val watchdog = launch {
            delay(TOTAL_TIMEOUT_MS)
            stopReason = "A IA demorou demais para responder (mais de 1 minuto). Tente de novo."
            current?.disconnect()
        }
        try {
            try {
                request(apiKey, model, system, history, lowThinking = true, onText)
            } catch (e: GeminiException) {
                // Alguns modelos não aceitam a configuração de "pensamento": tenta sem ela.
                if (e.message.orEmpty().contains("thinking", ignoreCase = true))
                    request(apiKey, model, system, history, lowThinking = false, onText)
                else throw e
            }
        } catch (e: IOException) {
            throw GeminiException(stopReason ?: "Sem conexão com a IA (${e.message ?: "erro de rede"}).", if (stopReason == "Resposta cancelada.") -1 else 0)
        } finally {
            watchdog.cancel()
            current = null
        }
    }

    private suspend fun request(
        apiKey: String,
        model: String,
        system: String,
        history: List<ChatMessage>,
        lowThinking: Boolean,
        onText: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val contents = JSONArray()
        history.forEach { m ->
            contents.put(JSONObject().apply {
                put("role", if (m.role == "user") "user" else "model")
                put("parts", JSONArray().put(JSONObject().put("text", m.text)))
            })
        }
        val body = JSONObject().apply {
            put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            put("contents", contents)
            if (lowThinking) put(
                "generationConfig",
                JSONObject().put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
            )
        }

        val conn = URL("${Endpoints.gemini(apiKey)}/v1beta/models/$model:streamGenerateContent?alt=sse")
            .openConnection() as HttpURLConnection
        current = conn
        if (stopReason != null) throw GeminiException(stopReason!!)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 45_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            Endpoints.auth(conn, apiKey, bearer = false)
            androidPackage?.let { conn.setRequestProperty("X-Android-Package", it) }
            androidCertSha1?.let { conn.setRequestProperty("X-Android-Cert", it) }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val text = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                    .getOrDefault("Erro HTTP $code")
                throw GeminiException(msg, code)
            }

            val sb = StringBuilder()
            var blocked: String? = null
            conn.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (!line.startsWith("data:")) continue
                    val json = runCatching { JSONObject(line.removePrefix("data:").trim()) }.getOrNull() ?: continue
                    json.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotBlank() }?.let { blocked = it }
                    val parts = json.optJSONArray("candidates")?.optJSONObject(0)
                        ?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                    var changed = false
                    for (i in 0 until parts.length()) {
                        val p = parts.getJSONObject(i)
                        if (!p.optBoolean("thought", false) && p.has("text")) {
                            sb.append(p.optString("text")); changed = true
                        }
                    }
                    if (changed) onText(sb.toString())
                }
            }
            val result = sb.toString().trim()
            when {
                result.isNotEmpty() -> result
                blocked != null -> throw GeminiException("A IA recusou responder ($blocked).")
                else -> throw GeminiException(stopReason ?: "A IA não retornou texto. Tente de novo.")
            }
        } finally {
            conn.disconnect()
        }
    }

    // ---------------------------------------------------------------- Ver uma imagem (a tela)

    /** Pergunta sobre uma imagem JPEG (sem streaming). */
    suspend fun vision(apiKey: String, model: String, prompt: String, jpeg: ByteArray): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray()
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg")
                .put("data", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))))
            .put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal")))
        val conn = URL("${Endpoints.gemini(apiKey)}/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"; conn.connectTimeout = 15_000; conn.readTimeout = 45_000; conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            Endpoints.auth(conn, apiKey, bearer = false)
            androidPackage?.let { conn.setRequestProperty("X-Android-Package", it) }
            androidCertSha1?.let { conn.setRequestProperty("X-Android-Cert", it) }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw GeminiException(runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault("Erro HTTP $code"), code)
            val parts = JSONObject(text).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            (0 until parts.length()).map { parts.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }.trim()
        } finally { conn.disconnect() }
    }

    // ---------------------------------------------------------------- Voz natural (TTS)

    /** Modelos de voz do Gemini, do mais novo para o mais antigo (se um falhar, tenta o próximo). */
    private val TTS_MODELS = listOf("gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts")
    @Volatile private var ttsModel: String? = null

    /** Áudio PCM 16 bits mono e a taxa (normalmente 24000 Hz). */
    class Speech(val pcm: ByteArray, val rate: Int)

    suspend fun speech(apiKey: String, text: String, voice: String): Speech = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for (model in listOfNotNull(ttsModel) + TTS_MODELS.filter { it != ttsModel }) {
            try {
                return@withContext speechWith(apiKey, model, text, voice).also { ttsModel = model }
            } catch (e: Exception) { last = e }
        }
        throw last ?: GeminiException("Voz indisponível")
    }

    private fun speechWith(apiKey: String, model: String, text: String, voice: String): Speech {
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                "Fale em português do Brasil, com voz calorosa, natural e no ritmo de uma conversa: $text")))))
            put("generationConfig", JSONObject().apply {
                put("responseModalities", JSONArray().put("AUDIO"))
                put("speechConfig", JSONObject().put("voiceConfig",
                    JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))))
            })
        }
        val conn = URL("${Endpoints.gemini(apiKey)}/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            Endpoints.auth(conn, apiKey, bearer = false)
            androidPackage?.let { conn.setRequestProperty("X-Android-Package", it) }
            androidCertSha1?.let { conn.setRequestProperty("X-Android-Cert", it) }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text2 = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw GeminiException(
                runCatching { JSONObject(text2).getJSONObject("error").getString("message") }.getOrDefault("Erro HTTP $code"))
            val part = JSONObject(text2).getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
                .getJSONArray("parts").let { ps -> (0 until ps.length()).map { ps.getJSONObject(it) }.first { it.has("inlineData") } }
            val inline = part.getJSONObject("inlineData")
            val rate = Regex("""rate=(\d+)""").find(inline.optString("mimeType"))?.groupValues?.get(1)?.toIntOrNull() ?: 24000
            return Speech(android.util.Base64.decode(inline.getString("data"), android.util.Base64.DEFAULT), rate)
        } finally {
            conn.disconnect()
        }
    }
}
