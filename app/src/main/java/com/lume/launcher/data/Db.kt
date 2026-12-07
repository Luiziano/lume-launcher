package com.lume.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatMessage(val id: Long, val role: String, val text: String, val createdAt: Long)
data class Chat(val id: Long, val title: String, val updatedAt: Long)
data class Memory(val id: String, val text: String, val kind: String, val createdAt: Long)

/**
 * Banco de dados local do usuário. Tudo é separado por e-mail da conta,
 * então já está pronto para vários usuários no futuro.
 */
class Db(context: Context) : SQLiteOpenHelper(context, "lume.db", null, 3) {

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
}
