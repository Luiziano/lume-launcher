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

/** Cliente das IAs no formato da OpenAI (Groq, OpenRouter e outras), com streaming. */
object OpenAiCompat {

    /** Erro com o código HTTP e o tempo de espera que o servidor pediu (para o rodízio decidir). */
    class ApiException(message: String, val code: Int, val retryAfterSec: Long? = null) : Exception(message)

    private const val TOTAL_TIMEOUT_MS = 45_000L
    @Volatile private var current: HttpURLConnection? = null
    @Volatile private var stopReason: String? = null

    fun cancel() { stopReason = "Resposta cancelada."; current?.disconnect() }

    suspend fun chat(
        baseUrl: String, apiKey: String, model: String, system: String, history: List<ChatMessage>,
        extra: JSONObject? = null, inlineSystem: Boolean = false, onText: (String) -> Unit = {},
    ): String = coroutineScope {
        stopReason = null
        val watchdog = launch { delay(TOTAL_TIMEOUT_MS); stopReason = "A IA demorou demais."; current?.disconnect() }
        try { request(baseUrl, apiKey, model, system, history, extra, inlineSystem, onText) }
        catch (e: IOException) { throw ApiException(stopReason ?: "Sem conexão (${e.message ?: "rede"})", if (stopReason == "Resposta cancelada.") -1 else 0) }
        finally { watchdog.cancel(); current = null }
    }

    private suspend fun request(
        baseUrl: String, apiKey: String, model: String, system: String, history: List<ChatMessage>,
        extra: JSONObject?, inlineSystem: Boolean, onText: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val msgs = JSONArray()
        // Alguns modelos (ex.: Gemma) não aceitam instrução de sistema: vai junto da primeira mensagem.
        if (!inlineSystem) msgs.put(JSONObject().put("role", "system").put("content", system))
        history.forEachIndexed { i, m ->
            val text = if (inlineSystem && i == 0) "[Instruções]\n$system\n\n[Mensagem]\n${m.text}" else m.text
            msgs.put(JSONObject().put("role", if (m.role == "user") "user" else "assistant").put("content", text))
        }
        val body = JSONObject().put("model", model).put("messages", msgs).put("stream", true).put("temperature", 0.6)
        extra?.keys()?.forEach { k -> body.put(k, extra.get(k)) }

        val conn = URL(baseUrl.trimEnd('/') + "/chat/completions").openConnection() as HttpURLConnection
        current = conn
        if (stopReason != null) throw ApiException(stopReason!!, -1)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 40_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            Endpoints.auth(conn, apiKey, bearer = true)
            conn.setRequestProperty("X-Title", "Lume")
            if (baseUrl.contains("googleapis.com") || baseUrl.contains("/p/gemini")) { // chave do Google restrita ao app
                Gemini.androidPackage?.let { conn.setRequestProperty("X-Android-Package", it) }
                Gemini.androidCertSha1?.let { conn.setRequestProperty("X-Android-Cert", it) }
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val text = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                val msg = runCatching { JSONObject(text).getJSONObject("error").optString("message") }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: text.take(200).ifBlank { "Erro HTTP $code" }
                throw ApiException(msg, code, conn.getHeaderField("retry-after")?.toDoubleOrNull()?.toLong())
            }
            val sb = StringBuilder()
            conn.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    json.optJSONObject("error")?.let { throw ApiException(it.optString("message", "Erro da IA"), it.optInt("code", 500)) }
                    val piece = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")?.optString("content", "") ?: ""
                    if (piece.isNotEmpty() && piece != "null") { sb.append(piece); onText(clean(sb.toString())) }
                }
            }
            clean(sb.toString()).ifBlank { throw ApiException(stopReason ?: "A IA não retornou texto.", if (stopReason == "Resposta cancelada.") -1 else 500) }
        } finally { conn.disconnect() }
    }

    /** Tira o "pensamento" que alguns modelos escrevem entre <think> … </think>. */
    private fun clean(s: String): String {
        var t = s.replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "")
        if (t.contains("<think>")) t = t.substringBefore("<think>")
        return t.trim()
    }
}
