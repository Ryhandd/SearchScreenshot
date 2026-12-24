package com.ryhandd.searchscreenshot.scan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.ryhandd.searchscreenshot.App
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.ui.MainActivity
import com.ryhandd.searchscreenshot.ui.number
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lets a long scan finish after the app was left. Android would soon put the app to sleep otherwise, and a job only
 * gets some minutes every few hours. The work itself is done by [Scanner]: this keeps the phone awake for it,
 * shows how far it is, and ends together with it.
 */
class ScanService : Service() {

    private val scope = MainScope()
    private val scanner get() = (application as App).scanner
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val awake by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:scan")
            .apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (isRunning) return START_NOT_STICKY
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW),
        )
        try {
            startForeground(NOTIFICATION, notification(scanner.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: IllegalStateException) {
            // The app was left in this very moment. The job takes care of the rest.
            Log.w(TAG, "Not allowed to stay", e)
            stopSelf()
            return START_NOT_STICKY
        }
        isRunning = true
        ScanJob.checkBack(this)
        scope.launch { follow() }
        return START_NOT_STICKY
    }

    private suspend fun follow() {
        var last: Scanner.State? = null
        var shown = false
        var quiet = 0
        // One run may be followed by the next, so a single look is not enough.
        while (quiet < 3) {
            val state = scanner.state.value
            if (state.running) quiet = 0 else quiet++
            if (state.running && state != last) {
                // Only for as long as it gets ahead. A scan that hangs must not drain the battery.
                awake.acquire(AWAKE_MILLIS)
                // Whoever swiped it away does not want to see it again a few seconds later.
                if (!shown || notifications.activeNotifications.any { it.id == NOTIFICATION }) {
                    // Nothing is shown before Android has the permission for it, which may come in the middle of a scan.
                    shown = shown || notifications.areNotificationsEnabled()
                    notifications.notify(NOTIFICATION, notification(state))
                }
                last = state
            }
            // Often enough to see it move. Every update is work for the phone as well, which has enough to do now.
            delay(if (state.running) 3_000 else 1_000)
        }
        stopSelf()
    }

    private fun notification(state: Scanner.State): Notification {
        val reading = state.done < state.total
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_scan)
            .setContentTitle(getString(if (reading) R.string.notification_reading else R.string.notification_checking))
            .setContentText(
                if (reading) getString(R.string.notification_reading_body, number(state.done), number(state.total))
                else getString(R.string.notification_checking_body, number(state.drafts)),
            )
            .setProgress(state.total, if (reading) state.done else state.total - state.drafts, false)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_PROGRESS)
            // Android would hold it back for ten seconds, in case it is over by then. A long scan is not.
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .build()
    }

    /** Since Android 15 this is over after six hours a day. The job, or the next visit to the app, goes on from there. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        if (awake.isHeld) awake.release()
    }

    companion object {
        private const val TAG = "ScanService"
        private const val CHANNEL = "scan"
        private const val NOTIFICATION = 1
        private const val AWAKE_MILLIS = 10 * 60_000L

        /** True while a scan does not need the app to stay open, nor a job. */
        @Volatile var isRunning = false
            private set

        /** Android only allows this while the app is on the screen. */
        fun start(context: Context) {
            try {
                context.startService(Intent(context, ScanService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Not allowed to start", e)
            }
        }
    }
}
