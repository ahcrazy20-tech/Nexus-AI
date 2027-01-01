package com.ahcrazy.nexusai.memory

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.ahcrazy.nexusai.chat.ChatTurn
import com.ahcrazy.nexusai.documents.DocumentText

/** App-private database. No file sharing, backup or remote synchronization. */
class LocalMemory(context: Context) : SQLiteOpenHelper(context.applicationContext, "nexus_memory.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE turns(id INTEGER PRIMARY KEY, user TEXT NOT NULL, answer TEXT NOT NULL)")
        db.execSQL("CREATE TABLE documents(id INTEGER PRIMARY KEY, name TEXT NOT NULL, text TEXT NOT NULL, truncated INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun recentTurns(): List<ChatTurn> = readableDatabase.rawQuery("SELECT user, answer FROM turns ORDER BY id DESC LIMIT 100", null).use {
        buildList { while (it.moveToNext()) add(ChatTurn(it.getString(0), it.getString(1))) }.asReversed()
    }
    fun addTurn(turn: ChatTurn) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("turns", null, ContentValues().apply { put("user", turn.user.take(6000)); put("answer", turn.answer.take(12000)) })
            db.execSQL("DELETE FROM turns WHERE id NOT IN (SELECT id FROM turns ORDER BY id DESC LIMIT 100)")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun clearTurns() { writableDatabase.delete("turns", null, null) }
    fun saveDocument(doc: DocumentText): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val count = db.rawQuery("SELECT COUNT(*) FROM documents", null).use { it.moveToFirst(); it.getInt(0) }
            require(count < 30) { "Memory library is full; remove a document first" }
            val id = db.insertOrThrow("documents", null, ContentValues().apply {
                put("name", doc.name.take(240)); put("text", doc.text.take(100000)); put("truncated", if (doc.truncated) 1 else 0)
            })
            db.setTransactionSuccessful()
            return id
        } finally { db.endTransaction() }
    }
    fun documents(): List<Pair<Long, DocumentText>> = readableDatabase.rawQuery("SELECT id, name, text, truncated FROM documents ORDER BY id DESC", null).use {
        buildList { while (it.moveToNext()) add(it.getLong(0) to DocumentText(it.getString(1), it.getString(2), it.getInt(3) != 0)) }
    }
    fun deleteDocument(id: Long) { writableDatabase.delete("documents", "id=?", arrayOf(id.toString())) }
}
