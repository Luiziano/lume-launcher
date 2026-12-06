package com.lume.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatMessage(val id: Long, val role: String, val text: String, val createdAt: Long)
data class Memory(val id: String, val text: String, val kind: String, val createdAt: Long)

/**
 * Banco de dados local do usuário. Tudo é separado por e-mail da conta,
 * então já está pronto para vários usuários no futuro.
 */
class Db(context: Context) : SQLiteOpenHelper(context, "lume.db", null, 2) {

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
                created_at INTEGER NOT NULL)"""
        )
        db.execSQL("CREATE INDEX idx_messages_user ON messages(user_email, id)")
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

    fun addMessage(user: String, role: String, text: String): ChatMessage {
        val now = System.currentTimeMillis()
        val id = writableDatabase.insert("messages", null, ContentValues().apply {
            put("user_email", user); put("role", role); put("text", text); put("created_at", now)
        })
        return ChatMessage(id, role, text, now)
    }

    fun messages(user: String, limit: Int = 200): List<ChatMessage> =
        readableDatabase.rawQuery(
            "SELECT * FROM (SELECT id, role, text, created_at FROM messages WHERE user_email=? ORDER BY id DESC LIMIT ?) ORDER BY id ASC",
            arrayOf(user, limit.toString())
        ).use { c ->
            buildList { while (c.moveToNext()) add(ChatMessage(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) }
        }

    fun clearMessages(user: String) {
        writableDatabase.delete("messages", "user_email=?", arrayOf(user))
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
