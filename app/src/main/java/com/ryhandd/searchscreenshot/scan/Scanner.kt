package com.ryhandd.searchscreenshot.scan

import android.util.Log
import com.ryhandd.searchscreenshot.data.MediaScreens
import com.ryhandd.searchscreenshot.data.Pending
import com.ryhandd.searchscreenshot.data.Shot
import com.ryhandd.searchscreenshot.data.ShotDb
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the index complete. Every result is saved right away, so stopping halfway loses nothing.
 *
 * With a lot to do, everything is read just once at first, so it can be searched as soon as possible.
 * After that the doubtful lines are checked. A few new screenshots are read thoroughly right away.
 *
 * One at a time is as fast as it gets: ML Kit never uses more than four threads, however many images it is given.
 */
class Scanner(private val media: MediaScreens, private val db: ShotDb, private val ocr: Ocr) {

    /**
     * [done] of [total] screenshots can be searched, and [drafts] of those still have to be checked.
     * [version] goes up whenever the index changed, which tells open screens to search again.
     */
    data class State(
        val total: Int = 0,
        val done: Int = 0,
        val drafts: Int = 0,
        val running: Boolean = false,
        val version: Int = 0,
    ) {
        /** So much that nobody wants to keep the app open for it. */
        val isLong get() = running && total - done + drafts > FEW
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val turn = Mutex()
    private val stale = AtomicBoolean(true)
    @Volatile private var wanted: Long? = null

    /** The media store changed. A run in progress looks again before its next image, so new screenshots go first. */
    fun invalidate() = stale.set(true)

    /** True when something changed after the last look at the media store. */
    val isStale: Boolean get() = stale.get()

    /** Somebody is looking at this screenshot, so it jumps the queue. */
    fun prefer(id: Long?) {
        wanted = id
    }

    /**
     * Finds new screenshots and reads them, newest first. May be called from several places at once:
     * a second caller waits for its turn and then only handles what is left.
     */
    suspend fun run() = withContext(Dispatchers.Default) {
        invalidate()
        turn.withLock {
            var hurry = false
            try {
                while (true) {
                    ensureActive()
                    if (stale.getAndSet(false)) {
                        val found = media.list() ?: break
                        if (db.sync(found)) changed()
                    }
                    val waiting = publish(running = true)
                    hurry = waiting > FEW || hurry && waiting > 0
                    read(db.next(wanted) ?: break, thorough = !hurry)
                }
            } finally {
                publish(running = false)
            }
        }
    }

    private suspend fun read(what: Pending, thorough: Boolean) {
        val uri = Shot.uriOf(what.id)
        try {
            db.save(what, if (what.draft == null) ocr.read(uri, thorough) else ocr.check(uri, what.draft))
            changed()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Screenshot ${what.id} could not be read", e)
            db.fail(what.id)
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Screenshot ${what.id} is too large", e)
            db.fail(what.id)
        }
    }

    /** Call after the index was changed from outside, for example when screenshots were deleted. */
    fun changed() = _state.update { it.copy(version = it.version + 1) }

    /** Tells everyone how far it is. Returns how many screenshots nobody has read yet. */
    private fun publish(running: Boolean): Int {
        val (total, done, drafts) = db.progress()
        _state.update { it.copy(total = total, done = done, drafts = drafts, running = running && (done < total || drafts > 0)) }
        return total - done
    }

    companion object {
        private const val TAG = "Scanner"

        /** Up to this many are read while the app is open, or by a job. */
        const val FEW = 20
    }
}
