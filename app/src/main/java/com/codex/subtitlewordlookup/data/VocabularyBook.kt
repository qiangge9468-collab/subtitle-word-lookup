package com.codex.subtitlewordlookup.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VocabularyEntry(
    val word: String,
    val phonetic: String,
    val meaning: String,
    val date: String,
    val lookupCount: Int,
    val lastSeenAt: Long
)

data class VocabularyDaySummary(
    val date: String,
    val entryCount: Int,
    val lookupCount: Int,
    val lastSeenAt: Long
)

class VocabularyBook(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE entries (
                word TEXT NOT NULL,
                date TEXT NOT NULL,
                phonetic TEXT NOT NULL DEFAULT '',
                meaning TEXT NOT NULL,
                lookup_count INTEGER NOT NULL DEFAULT 1,
                first_seen_at INTEGER NOT NULL,
                last_seen_at INTEGER NOT NULL,
                PRIMARY KEY(word, date)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_entries_date ON entries(date DESC, last_seen_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS entries")
        onCreate(db)
    }

    fun record(meaning: WordMeaning) {
        val cleaned = cleanLookupTerm(meaning.word)
        if (cleaned.isBlank()) return
        val now = System.currentTimeMillis()
        val date = dayFormat.format(Date(now))
        val nextLookupCount = currentLookupCount(cleaned, date) + 1
        writableDatabase.beginTransaction()
        try {
            val updated = writableDatabase.update(
                "entries",
                ContentValues().apply {
                    put("phonetic", meaning.phonetic)
                    put("meaning", meaning.meaning)
                    put("last_seen_at", now)
                    put("lookup_count", nextLookupCount)
                },
                "word = ? AND date = ?",
                arrayOf(cleaned, date)
            )
            if (updated == 0) {
                writableDatabase.insert(
                    "entries",
                    null,
                    ContentValues().apply {
                        put("word", cleaned)
                        put("date", date)
                        put("phonetic", meaning.phonetic)
                        put("meaning", meaning.meaning)
                        put("lookup_count", 1)
                        put("first_seen_at", now)
                        put("last_seen_at", now)
                    }
                )
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun daySummaries(limitDays: Int = 60): List<VocabularyDaySummary> {
        return readableDatabase.rawQuery(
            """
            SELECT date, COUNT(*) AS entry_count, SUM(lookup_count) AS lookup_count, MAX(last_seen_at) AS last_seen_at
            FROM entries
            GROUP BY date
            ORDER BY date DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limitDays.toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        VocabularyDaySummary(
                            date = cursor.getString(0).orEmpty(),
                            entryCount = cursor.getInt(1),
                            lookupCount = cursor.getInt(2),
                            lastSeenAt = cursor.getLong(3)
                        )
                    )
                }
            }
        }
    }

    fun entriesForDate(date: String): List<VocabularyEntry> {
        return readableDatabase.rawQuery(
            """
            SELECT word, phonetic, meaning, date, lookup_count, last_seen_at
            FROM entries
            WHERE date = ?
            ORDER BY last_seen_at DESC
            """.trimIndent(),
            arrayOf(date)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        VocabularyEntry(
                            word = cursor.getString(0).orEmpty(),
                            phonetic = cursor.getString(1).orEmpty(),
                            meaning = cursor.getString(2).orEmpty(),
                            date = cursor.getString(3).orEmpty(),
                            lookupCount = cursor.getInt(4),
                            lastSeenAt = cursor.getLong(5)
                        )
                    )
                }
            }
        }
    }

    fun recentEntries(limitDays: Int = 14): List<VocabularyEntry> {
        return readableDatabase.rawQuery(
            """
            SELECT word, phonetic, meaning, date, lookup_count, last_seen_at
            FROM entries
            WHERE date IN (
                SELECT DISTINCT date FROM entries ORDER BY date DESC LIMIT ?
            )
            ORDER BY date DESC, last_seen_at DESC
            """.trimIndent(),
            arrayOf(limitDays.toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        VocabularyEntry(
                            word = cursor.getString(0).orEmpty(),
                            phonetic = cursor.getString(1).orEmpty(),
                            meaning = cursor.getString(2).orEmpty(),
                            date = cursor.getString(3).orEmpty(),
                            lookupCount = cursor.getInt(4),
                            lastSeenAt = cursor.getLong(5)
                        )
                    )
                }
            }
        }
    }

    private fun currentLookupCount(word: String, date: String): Int {
        return readableDatabase.rawQuery(
            "SELECT lookup_count FROM entries WHERE word = ? AND date = ? LIMIT 1",
            arrayOf(word, date)
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun cleanLookupTerm(term: String): String {
        return term
            .lowercase(Locale.US)
            .replace(Regex("[^a-z'\\-\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    companion object {
        private const val DB_NAME = "vocabulary_book.db"
        private const val DB_VERSION = 1
        private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
}
