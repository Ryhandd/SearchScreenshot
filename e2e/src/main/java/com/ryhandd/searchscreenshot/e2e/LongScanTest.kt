package com.ryhandd.searchscreenshot.e2e

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The first day with a phone full of screenshots. Nobody should have to wait in front of the screen for that. */
@RunWith(AndroidJUnit4::class)
class LongScanTest {

    @get:Rule val watch = Watch()

    @After fun backToNormal() {
        Phone.sh(
            """
            cmd statusbar collapse
            device_config delete activity_manager data_sync_fgs_timeout_duration
            device_config delete activity_manager deferred_fgs_notification_interval
            am fgs-notification-rate-limit enable
            dumpsys deviceidle unforce
            dumpsys battery reset
            input keyevent WAKEUP
            wm dismiss-keyguard
            """.trimIndent(),
        )
    }

    @Test fun goesOnWhileThePhoneIsAsleep() {
        startWithManyScreenshots(notifications = true)
        val start = SystemClock.elapsedRealtime()
        eventually(20) {
            val text = Sss.words("progress")
            assertTrue(text, Regex("Membaca teks, \\d+ dari ${Sample.MANY} selesai Boleh ditinggal, membacanya tetap jalan\\.").matches(text))
        }
        Phone.keep("latar-1-ditinggal")

        Sss.leave()
        assertTrue("no service keeps the app alive", isStaying())
        eventually(15) { assertEquals("Membaca teks di screenshot", notification()?.title) }
        Phone.sh("cmd statusbar expand-notifications")
        eventually(15) { notificationOnScreen() }
        SystemClock.sleep(700)
        Phone.keep("latar-2-notifikasi")

        // The way a phone lies on the table: no cable, the screen off, and Android puts everything to sleep that it can.
        Phone.sh("cmd statusbar collapse; dumpsys battery unplug; input keyevent SLEEP; sleep 2; dumpsys deviceidle force-idle")
        assertEquals("IDLE", Phone.sh("dumpsys deviceidle get deep"))
        val lock = Phone.sh("dumpsys power").lines().firstOrNull { "'${Sss.ID}:scan'" in it }
        assertTrue("the phone may stop the processor at any time: $lock", lock != null && "PARTIAL_WAKE_LOCK" in lock && "DISABLED" !in lock)
        val before = checkNotNull(notification()) { "the notification is gone" }
        SystemClock.sleep(15_000)
        val after = notification()
        assertTrue("nothing happened while the phone was asleep: $before, then $after", after == null || after.isAheadOf(before))

        eventually(300) { assertEquals("Semua screenshot sudah bisa dicari", notification()?.title) }
        val searchable = SystemClock.elapsedRealtime()
        assertFalse("somebody opened the app", "mStopped=false" in Phone.sh("dumpsys activity ${Sss.ID}/.ui.MainActivity"))
        eventually(300) { assertFalse("the service does not end", isStaying()) }
        assertNull("the notification is still there", notification())
        File(Phone.results, "lama.txt").writeText(
            "${Sample.MANY} screenshot: bisa dicari semua setelah ${(searchable - start) / 1000} detik, " +
                "selesai diperiksa setelah ${(SystemClock.elapsedRealtime() - start) / 1000} detik\n",
        )

        backToNormal()
        Sss.start()
        Sss.waitUntilRead(Sample.MANY)
        Sss.type("sepatu")
        Sss.summary("${Sample.MANY / 10 * 7} screenshot cocok")
    }

    @Test fun newScreenshotsDoNotWaitForTheOldOnes() {
        startWithManyScreenshots(notifications = true)
        Sss.leave()
        val during = Sss.newWord()
        Phone.takeScreenshotOf("Kode booking $during")
        eventually(30) { assertTrue("the new screenshot was not read", Sss.hasRead(during.lowercase())) }
        val then = waitForNotification()
        assertTrue("$then, so it may just have been its turn", then.reading && then.done < Sample.MANY * 2 / 3)

        // Afterwards everything is as before: no service and no notification, only a job that waits for the next one.
        eventually(300) { assertFalse("the service does not end", isStaying()) }
        Sss.loseProcess()
        val after = Sss.newWord()
        Phone.takeScreenshotOf("Kode booking $after")
        eventually(120) { assertTrue("nothing is waiting for new screenshots any more", Sss.hasRead(after.lowercase())) }
        assertFalse(isStaying())
    }

    @Test fun notificationStaysAwayOnceItIsSwipedAway() {
        assumeTrue("Android 14 brought this possibility", Build.VERSION.SDK_INT >= 34)
        startWithManyScreenshots(notifications = true)
        Sss.leave()
        eventually(15) { assertEquals("Membaca teks di screenshot", notification()?.title) }
        eventually(30) {
            if (notification() != null) swipeNotificationAway()
            SystemClock.sleep(500)
            assertNull(notification())
        }
        Phone.keep("latar-3-digeser")
        // Meanwhile the app has news for the notification more than once, and none of it is a reason to show it again.
        repeat(8) {
            SystemClock.sleep(1000)
            assertNull("the notification is back", notification())
        }
        assertTrue("reading ended as well", isStaying())
    }

    /** Android 15 and later stop such a service after six hours a day, and the app with it if it does not react. */
    @Test fun acceptsTheTimeLimitOfAndroid() {
        assumeTrue("Android 15 brought this limit", Build.VERSION.SDK_INT >= 35)
        Phone.sh("device_config put activity_manager data_sync_fgs_timeout_duration 10000")
        // Without the permission nothing is shown, but it works all the same.
        startWithManyScreenshots(notifications = false)
        eventually(20) { assertTrue("no service keeps the app alive", isStaying()) }
        val process = Phone.sh("pidof ${Sss.ID}")
        Sss.leave()
        eventually(40) { assertFalse("the time is up", isStaying()) }
        SystemClock.sleep(15_000)
        assertEquals("the app was ended", process, Phone.sh("pidof ${Sss.ID}"))

        Phone.sh("device_config delete activity_manager data_sync_fgs_timeout_duration")
        Sss.start()
        eventually(20) { assertTrue("opening the app does not go on with it", isStaying()) }
        Sss.waitUntilRead(Sample.MANY)
        eventually(20) { assertFalse(isStaying()) }
    }

    /** Whoever opens a screenshot wants its text now, and not after hundreds of others. */
    @Test fun readsAnOpenedScreenshotFirst() {
        startWithManyScreenshots(notifications = true)
        eventually { Sss.find("gallery").fling(Direction.DOWN) }
        eventually {
            // Not one at the very bottom, where Android's own buttons may be in front of it.
            Sss.all("thumbnail").lastOrNull { it.visibleCenter.y < Phone.device.displayHeight * 5 / 6 }?.click()
            SystemClock.sleep(700)
            Sss.find("status")
        }
        eventually(15) { assertEquals("Ketuk baris teks untuk menyalin sebagian saja.", Sss.words("status")) }
        val now = waitForNotification()
        assertTrue("$now, so it may just have been its turn", now.reading && now.done < Sample.MANY * 2 / 3)
        Phone.device.pressBack()
        Sss.waitUntilRead(Sample.MANY)
    }

    private fun startWithManyScreenshots(notifications: Boolean) {
        Sss.forgetEverything()
        Sample.installMany()
        Phone.sh("pm grant ${Sss.ID} ${Phone.photoPermission}")
        // Android often holds such notifications back for ten seconds, but not this one. Always, and for ten minutes,
        // is something no test can miss.
        Phone.sh(
            """
            am fgs-notification-rate-limit disable
            device_config put activity_manager deferred_fgs_notification_interval 600000
            """.trimIndent(),
        )
        Sss.start()
        if (Build.VERSION.SDK_INT >= 33) {
            Phone.waitForPermissionWindow()
            Phone.keep("latar-0-izin-notifikasi")
            Phone.permission(allow = notifications)
        }
    }

    private fun isStaying() = "isForeground=true" in Phone.sh("dumpsys activity services ${Sss.ID}/.scan.ScanService")

    private data class Shown(val title: String, val text: String, val done: Int) {
        val reading get() = title == "Membaca teks di screenshot"
        fun isAheadOf(other: Shown) = other.reading && !reading || done > other.done
    }

    /** First Android needs the permission, and then the app some news to tell. */
    private fun waitForNotification() = eventually(15) { notification() ?: throw AssertionError("there is no notification") }

    private fun notificationOnScreen() =
        Phone.device.findObject(By.text("Membaca teks di screenshot")) ?: throw AssertionError("the notification is not on the screen")

    private fun swipeNotificationAway() {
        Phone.sh("cmd statusbar expand-notifications")
        val title = eventually { notificationOnScreen().visibleBounds }
        Phone.flick(title.left, Phone.device.displayWidth - 1, title.centerY())
    }

    /** What the notification of the app says, or null when there is none. */
    private fun notification(): Shown? {
        val own = Phone.sh("dumpsys notification --noredact").substringAfter("Notification List:").split("NotificationRecord(")
            .firstOrNull { it.substringBefore('\n').contains("pkg=${Sss.ID} ") } ?: return null
        fun extra(name: String) = checkNotNull(Regex("android\\.$name=\\w+ \\((.*)\\)").find(own)) { "no $name in\n$own" }.groupValues[1]
        return Shown(extra("title"), extra("text"), extra("progress").toInt())
    }
}
