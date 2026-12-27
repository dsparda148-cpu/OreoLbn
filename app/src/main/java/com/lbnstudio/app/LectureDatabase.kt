package com.lbnstudio.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SessionRow(val id: Long, val title: String, val status: String, val parts: Int, val durationMs: Long)

class LectureDatabase(context: Context) : SQLiteOpenHelper(context, "lbn_studio.db", null, 2) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'OPEN', created_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE audio_parts (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE, name TEXT NOT NULL, path TEXT NOT NULL, mime TEXT, bytes INTEGER NOT NULL, duration_ms INTEGER NOT NULL DEFAULT 0, position INTEGER NOT NULL, added_at INTEGER NOT NULL, UNIQUE(session_id,position))")
        db.execSQL("CREATE INDEX audio_session_order ON audio_parts(session_id,position)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE audio_parts ADD COLUMN duration_ms INTEGER NOT NULL DEFAULT 0")
    }

    fun createSession(title: String): Long {
        val v = ContentValues().apply {
            put("title", title.trim().ifBlank { "Untitled lecture" })
            put("status", "OPEN")
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("sessions", null, v)
    }

    fun addPart(id: Long, name: String, path: String, mime: String?, bytes: Long, durationMs: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val open = db.rawQuery("SELECT 1 FROM sessions WHERE id=? AND status='OPEN'", arrayOf(id.toString()))
            val canAdd = open.use { it.moveToFirst() }
            check(canAdd) { "This lecture session is no longer open." }
            val c = db.rawQuery("SELECT COALESCE(MAX(position),0)+1 FROM audio_parts WHERE session_id=?", arrayOf(id.toString()))
            val position = c.use { if (it.moveToFirst()) it.getInt(0) else 1 }
            val v = ContentValues().apply {
                put("session_id", id); put("name", name); put("path", path); put("mime", mime)
                put("bytes", bytes); put("duration_ms", durationMs); put("position", position)
                put("added_at", System.currentTimeMillis())
            }
            db.insertOrThrow("audio_parts", null, v)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun status(id: Long): String? =
        readableDatabase.rawQuery("SELECT status FROM sessions WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun finish(id: Long): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val c = db.rawQuery("SELECT COUNT(*) FROM audio_parts WHERE session_id=?", arrayOf(id.toString()))
            val count = c.use { if (it.moveToFirst()) it.getInt(0) else 0 }
            if (count == 0) return false
            val v = ContentValues().apply { put("status", "READY") }
            val changed = db.update("sessions", v, "id=? AND status='OPEN'", arrayOf(id.toString())) > 0
            if (changed) db.setTransactionSuccessful()
            return changed
        } finally {
            db.endTransaction()
        }
    }

    fun sessions(): List<SessionRow> =
        readableDatabase.rawQuery(
            "SELECT s.id,s.title,s.status,COUNT(a.id),COALESCE(SUM(a.duration_ms),0) " +
                "FROM sessions s LEFT JOIN audio_parts a ON a.session_id=s.id " +
                "GROUP BY s.id ORDER BY s.created_at DESC", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    SessionRow(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4))
                )
            }
        }
}
