package org.tvtorrentplayer.tv.parse

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

class ParseKnowledgeStore(context: Context) : SQLiteOpenHelper(context, "parse_knowledge.db", null, 1) {

    private val lock = Any()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE meta (
              k TEXT PRIMARY KEY,
              v TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE submission (
              url TEXT NOT NULL,
              prompt_version TEXT NOT NULL,
              page_hash TEXT NOT NULL,
              canonical_json TEXT NOT NULL,
              contributor_id TEXT NOT NULL,
              created_ms INTEGER NOT NULL,
              PRIMARY KEY (url, page_hash, canonical_json, contributor_id)
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun contributorId(): String = synchronized(lock) {
        val db = writableDatabase
        val existing = db.rawQuery("SELECT v FROM meta WHERE k = 'contributor'", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        db.execSQL("INSERT INTO meta (k, v) VALUES ('contributor', ?)", arrayOf(created))
        created
    }

    fun upsert(submission: KnowledgeSubmission) = synchronized(lock) {
        writableDatabase.execSQL(
            """
            INSERT OR REPLACE INTO submission
              (url, prompt_version, page_hash, canonical_json, contributor_id, created_ms)
            VALUES (?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf(
                submission.url,
                submission.promptVersion,
                submission.pageHash,
                submission.canonicalJson,
                submission.contributorId,
                System.currentTimeMillis(),
            ),
        )
    }

    fun hasUrl(url: String): Boolean = synchronized(lock) {
        readableDatabase.rawQuery(
            "SELECT 1 FROM submission WHERE url = ? LIMIT 1",
            arrayOf(url),
        ).use { it.moveToFirst() }
    }

    fun all(): List<KnowledgeSubmission> = synchronized(lock) {
        readableDatabase.rawQuery(
            """
            SELECT url, prompt_version, page_hash, canonical_json, contributor_id
            FROM submission
            ORDER BY created_ms DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            val out = ArrayList<KnowledgeSubmission>()
            while (cursor.moveToNext()) {
                out.add(
                    KnowledgeSubmission(
                        url = cursor.getString(0),
                        promptVersion = cursor.getString(1),
                        pageHash = cursor.getString(2),
                        canonicalJson = cursor.getString(3),
                        contributorId = cursor.getString(4),
                    ),
                )
            }
            out
        }
    }

    fun clearSubmissions() = synchronized(lock) {
        writableDatabase.execSQL("DELETE FROM submission")
    }
}
