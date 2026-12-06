package com.lume.launcher.music

import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Track(val id: String, val title: String, val artist: String) {
    val thumb get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", title).put("a", artist)

    companion object {
        fun fromJson(o: JSONObject) = Track(o.getString("id"), o.optString("t"), o.optString("a"))
        fun listToJson(l: List<Track>) = JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()
        fun listFromJson(s: String?): List<Track> = runCatching {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}

/** Busca oficial do YouTube (YouTube Data API v3), só vídeos de música que podem ser tocados fora do YouTube. */
object YouTube {
    class YouTubeException(message: String) : Exception(message)

    var androidPackage: String? = null
    var androidCertSha1: String? = null

    suspend fun search(apiKey: String, query: String): List<Track> = withContext(Dispatchers.IO) {
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoEmbeddable=true" +
            "&videoCategoryId=10&maxResults=25&regionCode=BR&relevanceLanguage=pt" +
            "&q=" + URLEncoder.encode(query, "UTF-8")
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("x-goog-api-key", apiKey)
            androidPackage?.let { conn.setRequestProperty("X-Android-Package", it) }
            androidCertSha1?.let { conn.setRequestProperty("X-Android-Cert", it) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val text = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault("Erro $code")
                throw YouTubeException(
                    when {
                        msg.contains("quota", true) -> "Limite diário de buscas do YouTube atingido. Tente amanhã."
                        msg.contains("has not been used", true) || msg.contains("disabled", true) ||
                            msg.contains("blocked", true) || msg.contains("not valid", true) ->
                            "A busca do YouTube ainda não está ativada para a chave do app."
                        else -> "Erro na busca: $msg"
                    }
                )
            }
            val items = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("items") ?: JSONArray()
            (0 until items.length()).mapNotNull { i ->
                val it = items.getJSONObject(i)
                val id = it.optJSONObject("id")?.optString("videoId").orEmpty()
                val sn = it.optJSONObject("snippet") ?: return@mapNotNull null
                if (id.isBlank()) null
                else Track(id, clean(sn.optString("title")), clean(sn.optString("channelTitle")).removeSuffix(" - Topic").removeSuffix("VEVO"))
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun clean(s: String) = Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString()
}
