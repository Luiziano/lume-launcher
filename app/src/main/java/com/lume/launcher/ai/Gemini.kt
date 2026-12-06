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

    class GeminiException(message: String) : Exception(message)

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
            throw GeminiException(stopReason ?: "Sem conexão com a IA (${e.message ?: "erro de rede"}).")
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

        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse")
            .openConnection() as HttpURLConnection
        current = conn
        if (stopReason != null) throw GeminiException(stopReason!!)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 45_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", apiKey)
            androidPackage?.let { conn.setRequestProperty("X-Android-Package", it) }
            androidCertSha1?.let { conn.setRequestProperty("X-Android-Cert", it) }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val text = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                    .getOrDefault("Erro HTTP $code")
                throw GeminiException(msg)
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
}
