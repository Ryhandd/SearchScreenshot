package com.ryhandd.searchscreenshot.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.ryhandd.searchscreenshot.core.Classifier
import com.ryhandd.searchscreenshot.core.DateRange
import com.ryhandd.searchscreenshot.core.Draft
import com.ryhandd.searchscreenshot.core.Kind
import com.ryhandd.searchscreenshot.core.Norm
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.PageCodec
import com.ryhandd.searchscreenshot.core.Query
import java.time.ZoneId

/** A screenshot with something left to do: nobody read it yet or, if there is a [draft], that is not final. */
class Pending(val id: Long, val modified: Long, val draft: Draft?)

/** [done] of [total] screenshots can be searched, and [drafts] of those still have to be checked. */
data class Progress(val total: Int, val done: Int, val drafts: Int)

/**
 * Index of every screenshot and the text on it.
 *
 * Searching is a plain substring scan over `content.search`. That table holds nothing else, so even
 * ten thousand screenshots are only a few megabytes to read, and parts of words are found as well.
 */
class ShotDb(context: Context, name: String? = "shots.db") : SQLiteOpenHelper(context, name, null, 3) {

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
        createDoubt(db)
        createStar(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 checked everything right away, so there is nothing to catch up on.
        if (oldVersion < 2) createDoubt(db)
        if (oldVersion < 3) {
            createStar(db)
            // The text of all of them is there, but nobody has looked for QR codes yet.
            db.execSQL("UPDATE shot SET state=$DRAFT WHERE state=$READ")
        }
    }

    /** The lines of a draft that still have to be checked: which ones, and what the OCR saw there. */
    private fun createDoubt(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE doubt(id INTEGER PRIMARY KEY REFERENCES shot(id) ON DELETE CASCADE, lines TEXT NOT NULL, data BLOB NOT NULL)",
    )

    /**
     * The favourites. Not tied to the list of screenshots: whoever brings one back from the trash, or turns a folder on
     * again, gets the star back as well. The media store never gives an id to another picture.
     */
    private fun createStar(db: SQLiteDatabase) = db.execSQL("CREATE TABLE star(id INTEGER PRIMARY KEY)")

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

    /**
     * Next screenshot to work on. Unread ones come before drafts, both newest first, and what failed before goes last.
     * Only the [wanted] one jumps the queue.
     */
    fun next(wanted: Long? = null): Pending? =
        readableDatabase.rawQuery(
            """SELECT id, modified FROM shot WHERE state IN ($WAITING,$DRAFT)
                ORDER BY id=${wanted ?: 0} DESC, state, tries, taken DESC LIMIT 1""",
            null,
        ).use { if (it.moveToFirst()) Pending(it.getLong(0), it.getLong(1), draft(it.getLong(0))) else null }

    private fun draft(id: Long): Draft? =
        readableDatabase.rawQuery("SELECT p.data, d.lines, d.data FROM page p LEFT JOIN doubt d ON d.id=p.id WHERE p.id=$id", null).use {
            if (!it.moveToFirst()) return null
            val page = PageCodec.decode(it.getBlob(0))
            if (it.isNull(1)) return Draft(page)
            val places = it.getString(1).split(",").map(String::toInt)
            Draft(page, places.zip(PageCodec.decode(it.getBlob(2)).lines).toMap())
        }

    /** Does nothing when the screenshot was deleted or changed while it was being read. */
    fun save(what: Pending, result: Draft) = write { db ->
        val id = what.id
        val row = ContentValues().apply {
            put("state", if (result.isFinal) READ else DRAFT)
            put("kinds", Kind.toMask(Classifier.classify(result.page)))
        }
        if (db.update("shot", row, "id=$id AND modified=${what.modified}", null) == 1) {
            db.replaceOrThrow("content", null, ContentValues().apply { put("id", id); put("search", Norm.searchText(result.page)) })
            db.replaceOrThrow("page", null, ContentValues().apply { put("id", id); put("data", PageCodec.encode(result.page)) })
            if (result.doubtful.isEmpty()) db.delete("doubt", "id=$id", null)
            else db.replaceOrThrow("doubt", null, ContentValues().apply {
                put("id", id)
                put("lines", result.doubtful.keys.joinToString(","))
                put("data", PageCodec.encode(result.page.copy(lines = result.doubtful.values.toList())))
            })
        }
    }

    /** Gives up on an image after a few attempts, so one broken file never blocks the rest. */
    fun fail(id: Long) = writableDatabase.execSQL(
        "UPDATE shot SET tries=tries+1, state=CASE WHEN tries+1>=$MAX_TRIES THEN $BROKEN ELSE state END WHERE id=$id",
    )

    fun progress(): Progress =
        readableDatabase.rawQuery("SELECT COUNT(*), COALESCE(SUM(state<>$WAITING),0), COALESCE(SUM(state=$DRAFT),0) FROM shot", null)
            .use { it.moveToFirst(); Progress(it.getInt(0), it.getInt(1), it.getInt(2)) }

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

    /** Hands out every screenshot whose text is known, newest first, one at a time because all of them may not fit in memory. */
    fun eachPage(block: (Shot, Page) -> Unit) =
        readableDatabase.rawQuery("SELECT $COLUMNS,p.data FROM shot s JOIN page p ON p.id=s.id ORDER BY s.taken DESC, s.id DESC", null).use {
            while (it.moveToNext()) block(shot(it), PageCodec.decode(it.getBlob(it.columnCount - 1)))
        }

    fun star(ids: Collection<Long>, on: Boolean) = write { db ->
        for (id in ids) db.execSQL(if (on) "INSERT OR IGNORE INTO star VALUES($id)" else "DELETE FROM star WHERE id=$id")
    }

    fun remove(ids: Collection<Long>) = write { db -> ids.forEach { delete(db, it) } }

    private fun delete(db: SQLiteDatabase, id: Long) = db.delete("shot", "id=$id", null)

    private fun shot(c: Cursor) = Shot(
        c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3), c.getInt(4), c.getLong(5), Kind.fromMask(c.getInt(6)), c.getInt(7) != 0,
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
        const val DRAFT = 3
        const val MAX_TRIES = 3
        const val COLUMNS = "s.id,s.name,s.taken,s.width,s.height,s.size,s.kinds,EXISTS(SELECT 1 FROM star f WHERE f.id=s.id)"
    }
}
