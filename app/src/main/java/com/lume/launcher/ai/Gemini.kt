package com.lume.launcher.ai

import com.lume.launcher.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Cliente mínimo da API Gemini (REST), sem bibliotecas extras. */
object Gemini {

    class GeminiException(message: String) : Exception(message)

    /** Identidade do app enviada junto com a chave, para a chave poder ser restrita só à Lume. */
    var androidPackage: String? = null
    var androidCertSha1: String? = null

    suspend fun chat(apiKey: String, model: String, system: String, history: List<ChatMessage>): String =
        withContext(Dispatchers.IO) {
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
            }

            val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                .openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.connectTimeout = 20_000
                conn.readTimeout = 90_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("x-goog-api-key", apiKey)
                androidPackage?.let { conn.setRequestProperty("X-Android-Package", it) }
                androidCertSha1?.let { conn.setRequestProperty("X-Android-Cert", it) }
                conn.outputStream.use { it.write(body.toString().toByteArray()) }

                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                        .getOrDefault("Erro HTTP $code")
                    throw GeminiException(msg)
                }
                val json = JSONObject(text)
                val candidates = json.optJSONArray("candidates")
                    ?: throw GeminiException("A IA não retornou resposta (talvez bloqueada por segurança).")
                val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
                    ?: throw GeminiException("Resposta vazia da IA.")
                buildString {
                    for (i in 0 until parts.length()) {
                        val p = parts.getJSONObject(i)
                        if (!p.optBoolean("thought", false)) append(p.optString("text"))
                    }
                }.trim()
            } finally {
                conn.disconnect()
            }
        }
}
