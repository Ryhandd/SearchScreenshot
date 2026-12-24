package com.ryhandd.searchscreenshot

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.ryhandd.searchscreenshot.data.Copies
import com.ryhandd.searchscreenshot.data.Folder
import com.ryhandd.searchscreenshot.data.Folders
import com.ryhandd.searchscreenshot.data.History
import com.ryhandd.searchscreenshot.data.MediaScreens
import com.ryhandd.searchscreenshot.data.ShotDb
import com.ryhandd.searchscreenshot.scan.Ocr
import com.ryhandd.searchscreenshot.scan.ScanJob
import com.ryhandd.searchscreenshot.scan.Scanner
import com.ryhandd.searchscreenshot.security.AppLock
import com.ryhandd.searchscreenshot.ui.Looks
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Holds the few objects the whole app shares. */
class App : Application() {

    /** A full disk or a permission taken away halfway stops this scan, not the app. The next one tries again. */
    private val failures = CoroutineExceptionHandler { _, e -> Log.e("App", "Scan failed", e) }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + failures)
    val folders by lazy { Folders(this) }
    val media by lazy { MediaScreens(this, folders) }
    val db by lazy { ShotDb(this) }
    val ocr by lazy { Ocr(this) }
    val scanner by lazy { Scanner(media, db, ocr) }
    val copies by lazy { Copies(this) }
    val history by lazy { History(this) }
    val lock by lazy { AppLock(this) }
    val looks by lazy { Looks(this) }

    private var scan: Job? = null

    override fun onCreate() {
        super.onCreate()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = scanSoon()
        }
        contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    /** Starts reading, or tells the run in progress to look for new screenshots first. */
    fun scanSoon() {
        scanner.invalidate()
        if (scan?.isActive == true) return
        scan = scope.launch {
            // Saving one screenshot causes several notifications.
            delay(400)
            do scanner.run() while (scanner.isStale)
        }
    }

    /** The pictures in there are read right away, or forgotten. */
    fun read(folder: Folder, on: Boolean) {
        folders.set(folder, on)
        scanSoon()
    }

    /** Called once the app may read images: read now, and keep watching after the app is closed. */
    fun startScanning() {
        scanSoon()
        ScanJob.watch(this)
        ScanJob.catchUp(this)
    }
}
