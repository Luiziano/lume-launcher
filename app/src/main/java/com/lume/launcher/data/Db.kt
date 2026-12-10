package com.lume.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatMessage(val id: Long, val role: String, val text: String, val createdAt: Long)
data class Chat(val id: Long, val title: String, val updatedAt: Long)
data class Memory(val id: String, val text: String, val kind: String, val createdAt: Long)

/**
 * Um horário fixo da rotina (treinar, tomar banho…).
 * days: bits de segunda (bit 0) a domingo (bit 6). before: avisar quantos minutos antes.
 */
data class Routine(
    val id: Long = 0,
    val title: String,
    val emoji: String,
    val hour: Int,
    val minute: Int,
    val duration: Int = 0,
    val days: Int = Routine.EVERY_DAY,
    val remind: Boolean = true,
    val before: Int = 0,
) {
    val minuteOfDay get() = hour * 60 + minute
    fun on(dayOfWeek: java.time.DayOfWeek) = days and (1 shl (dayOfWeek.value - 1)) != 0
    companion object {
        const val EVERY_DAY = 0b1111111
        const val WEEKDAYS = 0b0011111
        const val WEEKEND = 0b1100000
    }
}

/**
 * Banco de dados local do usuário. Tudo é separado por e-mail da conta,
 * então já está pronto para vários usuários no futuro.
 */
class Db(context: Context) : SQLiteOpenHelper(context, "lume.db", null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE users(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                email TEXT NOT NULL UNIQUE,
                display_name TEXT,
                created_at INTEGER NOT NULL,
                last_login INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE messages(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_email TEXT NOT NULL,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                chat_id INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE INDEX idx_messages_user ON messages(user_email, id)")
        createChats(db)
        db.execSQL(
            """CREATE TABLE memories(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_email TEXT NOT NULL,
                text TEXT NOT NULL,
                kind TEXT NOT NULL DEFAULT 'geral',
                created_at INTEGER NOT NULL)"""
        )
        createRoutines(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Migrações (nunca apagar dados do usuário).
        if (oldVersion < 2) db.execSQL("ALTER TABLE memories ADD COLUMN kind TEXT NOT NULL DEFAULT 'geral'")
        if (oldVersion < 3) {
            // Chats separados: a conversa antiga de cada conta vira o chat "Conversa anterior".
            db.execSQL("ALTER TABLE messages ADD COLUMN chat_id INTEGER NOT NULL DEFAULT 0")
            createChats(db)
            val users = db.rawQuery("SELECT user_email, MIN(created_at), MAX(created_at) FROM messages GROUP BY user_email", null)
                .use { c -> buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getLong(1), c.getLong(2))) } }
            users.forEach { (user, first, last) ->
                val id = db.insert("chats", null, ContentValues().apply {
                    put("user_email", user); put("title", "Conversa anterior"); put("created_at", first); put("updated_at", last)
                })
                db.update("messages", ContentValues().apply { put("chat_id", id) }, "user_email=?", arrayOf(user))
            }
        }
        if (oldVersion < 4) createRoutines(db)
    }

    private fun createRoutines(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE routines(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_email TEXT NOT NULL,
                title TEXT NOT NULL,
                emoji TEXT NOT NULL,
                hour INTEGER NOT NULL,
                minute INTEGER NOT NULL,
                duration INTEGER NOT NULL DEFAULT 0,
                days INTEGER NOT NULL DEFAULT 127,
                remind INTEGER NOT NULL DEFAULT 1,
                remind_before INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL)"""
        )
        // Quais horários foram feitos em cada dia (day = 2026-12-09).
        db.execSQL("CREATE TABLE routine_done(routine_id INTEGER NOT NULL, day TEXT NOT NULL, PRIMARY KEY(routine_id, day))")
    }

    // ---------- Rotina ----------
    fun routines(user: String): List<Routine> =
        readableDatabase.rawQuery(
            "SELECT id, title, emoji, hour, minute, duration, days, remind, remind_before FROM routines WHERE user_email=? ORDER BY hour, minute",
            arrayOf(user)
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Routine(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getInt(4), c.getInt(5), c.getInt(6), c.getInt(7) == 1, c.getInt(8))
                )
            }
        }

    private fun Routine.values(user: String?) = ContentValues().apply {
        user?.let { put("user_email", it); put("created_at", System.currentTimeMillis()) }
        put("title", title); put("emoji", emoji); put("hour", hour); put("minute", minute)
        put("duration", duration); put("days", days); put("remind", if (remind) 1 else 0); put("remind_before", before)
    }

    fun saveRoutine(user: String, r: Routine): Long =
        if (r.id == 0L) writableDatabase.insert("routines", null, r.values(user))
        else { writableDatabase.update("routines", r.values(null), "id=?", arrayOf(r.id.toString())); r.id }

    fun deleteRoutine(id: Long) {
        writableDatabase.delete("routine_done", "routine_id=?", arrayOf(id.toString()))
        writableDatabase.delete("routines", "id=?", arrayOf(id.toString()))
    }

    fun doneOn(day: String): Set<Long> =
        readableDatabase.rawQuery("SELECT routine_id FROM routine_done WHERE day=?", arrayOf(day))
            .use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }

    fun setDone(id: Long, day: String, done: Boolean) {
        if (done) writableDatabase.insertWithOnConflict("routine_done", null,
            ContentValues().apply { put("routine_id", id); put("day", day) }, SQLiteDatabase.CONFLICT_IGNORE)
        else writableDatabase.delete("routine_done", "routine_id=? AND day=?", arrayOf(id.toString(), day))
    }

    private fun createChats(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE chats(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_email TEXT NOT NULL,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL)"""
        )
        db.execSQL("CREATE INDEX idx_messages_chat ON messages(chat_id, id)")
    }

    // ---------- Chats ----------
    fun chats(user: String): List<Chat> =
        readableDatabase.rawQuery(
            "SELECT id, title, updated_at FROM chats WHERE user_email=? ORDER BY updated_at DESC", arrayOf(user)
        ).use { c -> buildList { while (c.moveToNext()) add(Chat(c.getLong(0), c.getString(1), c.getLong(2))) } }

    fun createChat(user: String, title: String): Chat {
        val now = System.currentTimeMillis()
        val id = writableDatabase.insert("chats", null, ContentValues().apply {
            put("user_email", user); put("title", title); put("created_at", now); put("updated_at", now)
        })
        return Chat(id, title, now)
    }

    fun renameChat(id: Long, title: String) {
        writableDatabase.update("chats", ContentValues().apply { put("title", title) }, "id=?", arrayOf(id.toString()))
    }

    fun deleteChat(id: Long) {
        writableDatabase.delete("messages", "chat_id=?", arrayOf(id.toString()))
        writableDatabase.delete("chats", "id=?", arrayOf(id.toString()))
    }

    fun upsertUser(email: String, displayName: String?) {
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("email", email); put("display_name", displayName)
            put("created_at", now); put("last_login", now)
        }
        val db = writableDatabase
        if (db.insertWithOnConflict("users", null, cv, SQLiteDatabase.CONFLICT_IGNORE) == -1L) {
            db.update("users", ContentValues().apply { put("last_login", now) }, "email=?", arrayOf(email))
        }
    }

    fun addMessage(user: String, chatId: Long, role: String, text: String): ChatMessage {
        val now = System.currentTimeMillis()
        val id = writableDatabase.insert("messages", null, ContentValues().apply {
            put("user_email", user); put("chat_id", chatId); put("role", role); put("text", text); put("created_at", now)
        })
        writableDatabase.update("chats", ContentValues().apply { put("updated_at", now) }, "id=?", arrayOf(chatId.toString()))
        return ChatMessage(id, role, text, now)
    }

    fun messages(chatId: Long, limit: Int = 300): List<ChatMessage> =
        readableDatabase.rawQuery(
            "SELECT * FROM (SELECT id, role, text, created_at FROM messages WHERE chat_id=? ORDER BY id DESC LIMIT ?) ORDER BY id ASC",
            arrayOf(chatId.toString(), limit.toString())
        ).use { c ->
            buildList { while (c.moveToNext()) add(ChatMessage(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) }
        }

    fun addMemory(user: String, text: String, kind: String = "geral") {
        writableDatabase.insert("memories", null, ContentValues().apply {
            put("user_email", user); put("text", text); put("kind", kind); put("created_at", System.currentTimeMillis())
        })
    }

    fun memories(user: String): List<Memory> =
        readableDatabase.rawQuery(
            "SELECT id, text, kind, created_at FROM memories WHERE user_email=? ORDER BY id ASC", arrayOf(user)
        ).use { c ->
            buildList { while (c.moveToNext()) add(Memory(c.getLong(0).toString(), c.getString(1), c.getString(2), c.getLong(3))) }
        }

    fun deleteMemory(id: String) {
        writableDatabase.delete("memories", "id=?", arrayOf(id))
    }

    // ---------- Backup ----------
    data class ChatRow(val id: Long, val title: String, val createdAt: Long, val updatedAt: Long)

    fun chatRows(user: String): List<ChatRow> =
        readableDatabase.rawQuery(
            "SELECT id, title, created_at, updated_at FROM chats WHERE user_email=? ORDER BY updated_at DESC", arrayOf(user)
        ).use { c -> buildList { while (c.moveToNext()) add(ChatRow(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3))) } }

    /** Coloca de volta um chat do backup, com as datas originais. */
    fun restoreChat(user: String, title: String, createdAt: Long, updatedAt: Long, messages: List<ChatMessage>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = db.insert("chats", null, ContentValues().apply {
                put("user_email", user); put("title", title); put("created_at", createdAt); put("updated_at", updatedAt)
            })
            messages.forEach { m ->
                db.insert("messages", null, ContentValues().apply {
                    put("user_email", user); put("chat_id", id); put("role", m.role); put("text", m.text); put("created_at", m.createdAt)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        @Volatile private var instance: Db? = null
        /** Um banco só para o app todo (tela, lembretes e ações da IA). */
        fun get(context: Context): Db = instance ?: synchronized(this) {
            instance ?: Db(context.applicationContext).also { instance = it }
        }
    }
}
