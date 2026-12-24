package com.ryhandd.searchscreenshot

import android.app.ActivityManager
import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.ryhandd.searchscreenshot.data.MediaScreens
import com.ryhandd.searchscreenshot.data.ShotDb
import com.ryhandd.searchscreenshot.scan.Ocr
import com.ryhandd.searchscreenshot.scan.ScanJob
import com.ryhandd.searchscreenshot.scan.Scanner
import com.ryhandd.searchscreenshot.security.AppLock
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
    val media by lazy { MediaScreens(this) }
    val db by lazy { ShotDb(this) }
    val scanner by lazy { Scanner(media, db, List(readers()) { Ocr(this) }) }
    val lock by lazy { AppLock(this) }

    private var scan: Job? = null

    override fun onCreate() {
        super.onCreate()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = scanSoon()
        }
        contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    /** How many screenshots to read at once. One reader keeps four cores busy, so a second one needs more than that. */
    private fun readers(): Int =
        if (Runtime.getRuntime().availableProcessors() < 6 || getSystemService(ActivityManager::class.java).isLowRamDevice) 1 else 2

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

    /** Called once the app may read images: read now, and keep watching after the app is closed. */
    fun startScanning() {
        scanSoon()
        ScanJob.watch(this)
        ScanJob.catchUp(this)
    }
}
