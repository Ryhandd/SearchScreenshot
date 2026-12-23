package com.ryhandd.searchscreenshot.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.ryhandd.searchscreenshot.core.Classifier
import com.ryhandd.searchscreenshot.core.DateRange
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Norm
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.PageCodec
import com.ryhandd.searchscreenshot.core.Query
import java.time.ZoneId

/**
 * Index of every screenshot and the text on it.
 *
 * Searching is a plain substring scan over `content.search`. That table holds nothing else, so even
 * ten thousand screenshots are only a few megabytes to read, and parts of words are found as well.
 */
class ShotDb(context: Context, name: String? = "shots.db") : SQLiteOpenHelper(context, name, null, 1) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE shot(
                id INTEGER PRIMARY KEY, name TEXT NOT NULL, taken INTEGER NOT NULL, modified INTEGER NOT NULL,
                size INTEGER NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL,
                state INTEGER NOT NULL DEFAULT $WAITING, tries INTEGER NOT NULL DEFAULT 0,
                kinds INTEGER NOT NULL DEFAULT 0)""",
        )
        db.execSQL("CREATE INDEX shot_taken ON shot(taken)")
        db.execSQL("CREATE INDEX shot_state ON shot(state)")
        db.execSQL("CREATE TABLE content(id INTEGER PRIMARY KEY REFERENCES shot(id) ON DELETE CASCADE, search TEXT NOT NULL)")
        db.execSQL("CREATE TABLE page(id INTEGER PRIMARY KEY REFERENCES shot(id) ON DELETE CASCADE, data BLOB NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Brings the list in line with the media store. Returns true when anything was added, changed or removed. */
    fun sync(found: List<Found>): Boolean = write { db ->
        val known = HashMap<Long, Long>()
        db.rawQuery("SELECT id, modified FROM shot", null).use {
            while (it.moveToNext()) known[it.getLong(0)] = it.getLong(1)
        }
        var dirty = false
        for (f in found) {
            if (known.remove(f.id) == f.modified) continue
            dirty = true
            delete(db, f.id)
            db.insertOrThrow("shot", null, ContentValues().apply {
                put("id", f.id)
                put("name", f.name)
                put("taken", f.taken)
                put("modified", f.modified)
                put("size", f.size)
                put("width", f.width)
                put("height", f.height)
            })
        }
        for (gone in known.keys) delete(db, gone)
        dirty || known.isNotEmpty()
    }

    /** Next screenshot to read: newest first, ones that failed before go last. */
    fun nextWaiting(): Long? =
        readableDatabase.rawQuery("SELECT id FROM shot WHERE state=$WAITING ORDER BY tries, taken DESC LIMIT 1", null)
            .use { if (it.moveToFirst()) it.getLong(0) else null }

    fun save(id: Long, page: Page) = write { db ->
        val row = ContentValues().apply {
            put("state", READ)
            put("kinds", Kind.toMask(Classifier.classify(page)))
        }
        // The screenshot may have been deleted while it was being read.
        if (db.update("shot", row, "id=$id", null) == 1) {
            db.replaceOrThrow("content", null, ContentValues().apply { put("id", id); put("search", Norm.searchText(page)) })
            db.replaceOrThrow("page", null, ContentValues().apply { put("id", id); put("data", PageCodec.encode(page)) })
        }
    }

    /** Gives up on an image after a few attempts, so one broken file never blocks the rest. */
    fun fail(id: Long) = writableDatabase.execSQL(
        "UPDATE shot SET tries=tries+1, state=CASE WHEN tries+1>=$MAX_TRIES THEN $BROKEN ELSE state END WHERE id=$id",
    )

    /** How many screenshots there are, and how many of them are finished. */
    fun progress(): Pair<Int, Int> =
        readableDatabase.rawQuery("SELECT COUNT(*), COALESCE(SUM(state<>$WAITING),0) FROM shot", null)
            .use { it.moveToFirst(); it.getInt(0) to it.getInt(1) }

    /** Newest first. An empty query lists everything, including screenshots that are not read yet. */
    fun search(query: Query, range: DateRange? = null, zone: ZoneId = ZoneId.systemDefault()): List<Shot> {
        val sql = StringBuilder("SELECT $COLUMNS FROM shot s")
        val args = ArrayList<String>()
        if (!query.isEmpty) sql.append(" JOIN content c ON c.id=s.id")
        sql.append(" WHERE 1")
        for (term in query.terms) {
            sql.append(term.spellings.joinToString(" OR ", " AND (", ")") { "instr(c.search,?)>0" })
            args += term.spellings
        }
        if (range != null) sql.append(" AND s.taken>=${range.startMillis(zone)} AND s.taken<${range.endMillis(zone)}")
        sql.append(" ORDER BY s.taken DESC, s.id DESC")
        return readableDatabase.rawQuery(sql.toString(), args.toTypedArray()).use { c ->
            ArrayList<Shot>(c.count).apply { while (c.moveToNext()) add(shot(c)) }
        }
    }

    fun shot(id: Long): Shot? =
        readableDatabase.rawQuery("SELECT $COLUMNS FROM shot s WHERE s.id=$id", null)
            .use { if (it.moveToFirst()) shot(it) else null }

    /** Null while the screenshot has not been read yet. */
    fun page(id: Long): Page? =
        readableDatabase.rawQuery("SELECT data FROM page WHERE id=$id", null)
            .use { if (it.moveToFirst()) PageCodec.decode(it.getBlob(0)) else null }

    fun remove(ids: Collection<Long>) = write { db -> ids.forEach { delete(db, it) } }

    private fun delete(db: SQLiteDatabase, id: Long) = db.delete("shot", "id=$id", null)

    private fun shot(c: Cursor) = Shot(
        c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3), c.getInt(4), c.getLong(5), Kind.fromMask(c.getInt(6)),
    )

    private inline fun <T> write(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            return block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    private companion object {
        const val WAITING = 0
        const val READ = 1
        const val BROKEN = 2
        const val MAX_TRIES = 3
        const val COLUMNS = "s.id,s.name,s.taken,s.width,s.height,s.size,s.kinds"
    }
}
