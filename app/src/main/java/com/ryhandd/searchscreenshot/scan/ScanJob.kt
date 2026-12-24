package com.ryhandd.searchscreenshot.scan

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.util.Log
import com.ryhandd.searchscreenshot.App
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Reads new screenshots while the app is closed. Android wakes this job when the media store changes,
 * so nothing has to keep running in between and no permanent notification is needed.
 * A job only gets a few minutes at a time. For more there is [ScanService].
 */
class ScanJob : JobService() {

    /** Only touched on the main thread. */
    private val running = HashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as App
        if (ScanService.isRunning) {
            // That reads everything by itself. This job would only use up its time by waiting.
            app.scanner.invalidate()
            if (params.jobId == WATCH) watch(this) else checkBack(this)
            return false
        }
        running[params.jobId] = app.scope.launch {
            try {
                app.scanner.run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ScanJob", "Background scan failed", e)
            }
            running.remove(params.jobId)
            // Scheduling the watch again replaces this job, and also reports changes made while it ran.
            if (params.jobId == WATCH) watch(this@ScanJob) else jobFinished(params, false)
        }
        return true
    }

    /** Out of time: whatever is left continues in a later run. */
    override fun onStopJob(params: JobParameters): Boolean {
        val job = running.remove(params.jobId) ?: return false
        job.cancel()
        if (params.jobId == CATCH_UP) return true
        watch(this)
        catchUp(this)
        return false
    }

    companion object {
        private const val WATCH = 1
        private const val CATCH_UP = 2
        private const val QUARTER_HOUR = 15 * 60_000L

        /** Wakes up a moment after a new screenshot was saved. Has to be set again after every run and reboot. */
        fun watch(context: Context) {
            val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val job = JobInfo.Builder(WATCH, ComponentName(context, ScanJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(uri, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(1_500)
                .setTriggerContentMaxDelay(10_000)
                .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }

        /** Finishes whatever is left in the background, in as many runs as it takes. */
        fun catchUp(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(CATCH_UP) == null) scheduler.schedule(rest(context).build())
        }

        /** The same, but not before some time has passed. In case Android ends [ScanService] before it is done. */
        fun checkBack(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(rest(context).setMinimumLatency(QUARTER_HOUR).build())
        }

        private fun rest(context: Context) =
            JobInfo.Builder(CATCH_UP, ComponentName(context, ScanJob::class.java))
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
    }
}

/** A watch job does not survive a reboot or an update of the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        ScanJob.watch(context)
        ScanJob.catchUp(context)
    }
}
