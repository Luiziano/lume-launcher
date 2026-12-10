package com.lume.launcher.data

import android.content.Context
import android.os.Build
import com.lume.launcher.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Backup de tudo o que é da pessoa: rotina, chats, memória e preferências.
 * O mesmo JSON vai para a nuvem (compactado) ou para um arquivo que ela escolhe.
 * Restaurar sempre SOMA ao que já existe (nunca apaga nada) e ignora o que já está igual.
 */
object Backup {
    private const val FORMAT = 1

    data class Info(val createdAt: Long, val device: String, val routines: Int, val chats: Int)
    data class Result(val routines: Int, val chats: Int, val memories: Int)

    fun build(ctx: Context, user: String, memories: List<Memory>, maxMessagesPerChat: Int = 400): JSONObject {
        val db = Db.get(ctx)
        val prefs = Prefs(ctx)
        return JSONObject().apply {
            put("format", FORMAT)
            put("app", "lume")
            put("version", BuildConfig.VERSION_NAME)
            put("createdAt", System.currentTimeMillis())
            put("device", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
            put("prefs", JSONObject().apply {
                put("favorites", JSONArray(prefs.favorites))
                put("voiceSpeak", prefs.voiceSpeak)
                put("cleanupKeep", JSONArray(prefs.cleanupKeep.toList()))
            })
            put("routines", JSONArray().apply {
                db.routines(user).forEach { r ->
                    put(JSONObject().apply {
                        put("title", r.title); put("emoji", r.emoji); put("hour", r.hour); put("minute", r.minute)
                        put("duration", r.duration); put("days", r.days); put("remind", r.remind); put("before", r.before)
                    })
                }
            })
            put("memories", JSONArray().apply {
                memories.forEach { m -> put(JSONObject().apply { put("text", m.text); put("kind", m.kind); put("createdAt", m.createdAt) }) }
            })
            put("chats", JSONArray().apply {
                db.chatRows(user).forEach { c ->
                    put(JSONObject().apply {
                        put("title", c.title); put("createdAt", c.createdAt); put("updatedAt", c.updatedAt)
                        put("messages", JSONArray().apply {
                            db.messages(c.id, maxMessagesPerChat).forEach { m ->
                                put(JSONObject().apply { put("role", m.role); put("text", m.text); put("at", m.createdAt) })
                            }
                        })
                    })
                }
            })
        }
    }

    fun info(json: JSONObject) = Info(
        json.optLong("createdAt"),
        json.optString("device"),
        json.optJSONArray("routines")?.length() ?: 0,
        json.optJSONArray("chats")?.length() ?: 0,
    )

    fun isBackup(json: JSONObject) = json.optString("app") == "lume" && json.has("format")

    /**
     * Soma o backup ao que já existe. Memórias são devolvidas para quem chamou decidir
     * se vão para a nuvem ou para o banco local.
     */
    fun restore(ctx: Context, user: String, json: JSONObject, addMemory: (text: String, kind: String) -> Unit, existingMemories: List<Memory>): Result {
        require(isBackup(json)) { "Este arquivo não é um backup da Lume." }
        val db = Db.get(ctx)
        val prefs = Prefs(ctx)

        json.optJSONObject("prefs")?.let { p ->
            p.optJSONArray("favorites")?.let { a -> prefs.favorites = (prefs.favorites + List(a.length()) { a.getString(it) }).distinct() }
            if (p.has("voiceSpeak")) prefs.voiceSpeak = p.optBoolean("voiceSpeak", true)
            p.optJSONArray("cleanupKeep")?.let { a -> prefs.cleanupKeep = prefs.cleanupKeep + List(a.length()) { a.getString(it) } }
        }

        val have = db.routines(user).map { "${it.title.lowercase()}|${it.hour}|${it.minute}" }.toMutableSet()
        var routines = 0
        json.optJSONArray("routines")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val title = o.optString("title").trim()
                if (title.isEmpty()) continue
                val r = Routine(
                    title = title, emoji = o.optString("emoji", "⏰"),
                    hour = o.optInt("hour").coerceIn(0, 23), minute = o.optInt("minute").coerceIn(0, 59),
                    duration = o.optInt("duration"), days = o.optInt("days", Routine.EVERY_DAY).takeIf { it in 1..127 } ?: Routine.EVERY_DAY,
                    remind = o.optBoolean("remind", true), before = o.optInt("before"),
                )
                if (have.add("${r.title.lowercase()}|${r.hour}|${r.minute}")) { db.saveRoutine(user, r); routines++ }
            }
        }

        val haveChats = db.chatRows(user).map { "${it.title}|${it.createdAt}" }.toMutableSet()
        var chats = 0
        json.optJSONArray("chats")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val title = o.optString("title").ifBlank { "Conversa" }
                val created = o.optLong("createdAt")
                if (!haveChats.add("$title|$created")) continue
                val msgs = o.optJSONArray("messages") ?: JSONArray()
                val list = List(msgs.length()) { k ->
                    val m = msgs.getJSONObject(k)
                    ChatMessage(0, m.optString("role", "user"), m.optString("text"), m.optLong("at"))
                }.filter { it.text.isNotBlank() }
                if (list.isEmpty()) continue
                db.restoreChat(user, title, created, o.optLong("updatedAt", created), list)
                chats++
            }
        }

        val haveMem = existingMemories.map { it.text.lowercase() }.toMutableSet()
        var mems = 0
        json.optJSONArray("memories")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val text = o.optString("text").trim()
                if (text.isNotEmpty() && haveMem.add(text.lowercase())) { addMemory(text, o.optString("kind", "geral")); mems++ }
            }
        }
        return Result(routines, chats, mems)
    }

    fun gzip(s: String): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(s.toByteArray()) } }.toByteArray()
    fun gunzip(b: ByteArray): String = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes().toString(Charsets.UTF_8) }
}
