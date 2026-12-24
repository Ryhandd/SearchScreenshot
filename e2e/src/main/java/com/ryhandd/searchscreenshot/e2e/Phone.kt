package com.ryhandd.searchscreenshot.e2e

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** The emulator around the app: shell, pictures of the screen, and the windows that belong to Android itself. */
object Phone {

    const val PIN = "1234"

    /** The app under test in Android's list of apps to share a picture with, where this stands below its name. */
    const val SHARE_WITH_SSS = "Baca teks"

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context: Context = instrumentation.targetContext
    val device: UiDevice = UiDevice.getInstance(instrumentation).apply { setCompressedLayoutHierarchy(false) }

    private val folder = checkNotNull(context.getExternalFilesDir(null)) { "The storage is not ready" }
    val results = File(folder, "hasil").apply { mkdirs() }

    /** Runs a script as root, because CI calls `adb root` first. Returns everything it printed. */
    fun sh(script: String): String {
        val file = File(folder, "perintah.sh")
        file.writeText("exec 2>&1\n$script\n")
        return device.executeShellCommand("sh ${file.path.replace("/storage/emulated/0", "/data/media/0")}").trim()
    }

    fun picture(): Bitmap = checkNotNull(pictureIfAllowed()) { "Android did not return a picture of the screen" }

    /** Null while an app forbids pictures of itself, which the lock does on Android 11 and 12. */
    fun pictureIfAllowed(): Bitmap? {
        device.waitForIdle()
        return pictureRightNow()
    }

    /** Does not wait until the screen has come to rest. */
    fun pictureRightNow(): Bitmap? = instrumentation.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false)

    /** Saves the screen as a file that CI hands out, to look at the design and at failures. */
    fun keep(name: String, picture: Bitmap? = pictureIfAllowed()) {
        val shot = picture ?: return
        File(results, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Shows a page with [text] on it and presses Android's own screenshot key. */
    fun takeScreenshotOf(text: String) {
        // Without clearing the task, Android only brings the page back that was there before.
        sh("am start -W --activity-clear-task -n ${context.packageName}/.PageActivity --es text '$text'")
        eventually { assertTrue("the page does not show \"$text\"", device.hasObject(By.text(text))) }
        SystemClock.sleep(1500)
        sh("input keyevent SYSRQ")
    }

    fun clipboard(): String {
        Inbox.clipboard = null
        sh("am start -W -n ${context.packageName}/.ClipboardActivity")
        val text = eventually { Inbox.clipboard ?: throw AssertionError("Nobody read the clipboard") }
        eventually { assertTrue("the app is not back in front", device.hasObject(By.pkg(Sss.ID))) }
        // Since Android 13 a small window shows what was copied. It lies over the buttons of the app and takes their taps.
        sh("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        eventually(20) { assertFalse("Android still shows what was copied", device.hasObject(By.res("com.android.systemui:id/clipboard_ui"))) }
        device.waitForIdle()
        return text
    }

    /**
     * Makes the next look at the screen a fresh one. Android 11 does not always notice that a list was scrolled, and goes on
     * naming what was there before. It forgets that as soon as somebody changes these settings, even to what they are.
     */
    fun lookAgain() {
        val automation = instrumentation.uiAutomation
        automation.setServiceInfo(automation.serviceInfo)
    }

    /**
     * A finger that goes from one side to the other in 0.4 seconds. [UiDevice.swipe] waits after every step until the
     * phone has dealt with it. That takes an emulator so long that Android 14 sees a finger standing still, and puts a
     * notification back in its place.
     */
    fun flick(from: Int, to: Int, height: Int) {
        val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val place = MotionEvent.PointerCoords().apply { y = height.toFloat(); pressure = 1f; size = 1f }
        val start = SystemClock.uptimeMillis()
        for (step in 0..40) {
            val time = start + step * 10
            SystemClock.sleep((time - SystemClock.uptimeMillis()).coerceAtLeast(0))
            place.x = from + (to - from) * step / 40f
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                40 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(
                start, time, action, 1, arrayOf(finger), arrayOf(place), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            check(instrumentation.uiAutomation.injectInputEvent(event, false)) { "Android refuses this touch" }
            event.recycle()
        }
    }

    // ---- windows of Android itself ----

    /** Presses a button until it is gone. Android ignores taps on a window that has only just appeared. */
    fun press(button: BySelector, problem: String) {
        eventually(20) { assertTrue(problem, device.hasObject(button)) }
        eventually(20) {
            device.findObject(button)?.click()
            SystemClock.sleep(700)
            assertFalse("the button does not react: $button", device.hasObject(button))
        }
        device.waitForIdle()
    }

    fun waitForPermissionWindow() = eventually(20) {
        assertTrue("Android did not ask for a permission", device.hasObject(By.res(Pattern.compile(".*:id/permission_message"))))
    }

    /** Presses a button of a permission window: `allow` also stands for "allow all". */
    fun permission(allow: Boolean) {
        val id = if (allow) "permission_allow(_all)?_button" else "permission_deny(_and_dont_ask_again)?_button"
        press(By.res(Pattern.compile(".*:id/$id")), "The permission window has no button $id")
    }

    /** Android asks "allow this app to move the photo to the trash?". */
    fun waitForConfirmation() =
        eventually(20) { assertTrue("Android did not ask for a confirmation", device.hasObject(By.res("android:id/button1"))) }

    /** Answers that question. */
    fun confirm(yes: Boolean) =
        press(By.res(if (yes) "android:id/button1" else "android:id/button2"), "Android did not ask for a confirmation")

    /** How many pictures are in Android's trash. */
    fun inTrash(): Int {
        val query = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, null)
        }
        return context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), query, null)!!.use { it.count }
    }

    /** Picks an app in Android's list of apps to share with. Returns everything that was offered up to there. */
    fun chooseApp(name: String): Set<String> {
        val offered = LinkedHashSet<String>()
        var tapped = false
        eventually(60) {
            val tile = device.findObject(By.text(name))?.tile()
            if (tile == null && tapped) return@eventually
            device.findObjects(By.clazz("android.widget.TextView")).mapNotNullTo(offered) { it.text }
            // The list can be longer than the screen. Down there are Android's own buttons, or its gesture for going home.
            if (tile == null || tile.visibleCenter.y > device.displayHeight * 0.94f) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 20)
                throw AssertionError(if (tile == null) "$name is not among $offered" else "$name stays at the edge of the screen")
            }
            // The list changes a few more times after it has appeared. What was tapped then is another app, or nothing.
            val spot = tile.visibleCenter
            repeat(16) {
                SystemClock.sleep(250)
                assertEquals("the list of apps still moves", spot, tile.visibleCenter)
            }
            tile.click()
            tapped = true
            SystemClock.sleep(1500)
            assertFalse("the list of apps does not react", device.hasObject(By.text(name)))
        }
        return offered
    }

    /** The icon together with its name. In the last row the name alone is too close to the edge of the screen for a tap. */
    private fun UiObject2.tile(): UiObject2 = if (isClickable) this else parent?.tile() ?: this

    /** Shares with the stand-in for another app, and returns what arrived there. */
    fun receive(share: () -> Unit): Inbox.Shared {
        Inbox.shared = null
        share()
        val offered = chooseApp("Uji Terima")
        assertFalse("the app offers itself: $offered", SHARE_WITH_SSS in offered)
        return eventually(20) { Inbox.shared ?: throw AssertionError("nothing arrived") }
    }

    /** Puts a picture where another app would have saved it, and lets Android know. [path] begins at the storage that people see. */
    fun place(path: String, picture: ByteArray) {
        val file = File(folder, "titipan").apply { writeBytes(picture) }
        val there = "/data/media/0/$path"
        sh(
            """
            umask 0
            mkdir -p '${there.substringBeforeLast('/')}'
            cp '${file.path.replace("/storage/emulated/0", "/data/media/0")}' '$there'
            chown media_rw:media_rw '$there'
            content call --uri content://media --method scan_file --arg '/storage/emulated/0/$path'
            """.trimIndent(),
        )
        val name = path.substringAfterLast('/')
        eventually { assertTrue("Android does not know $name", name in sh("content query --uri content://media/external/images/media --projection _display_name")) }
    }

    /** 720 by 1612 pixels, like many affordable phones. */
    fun onASmallScreen(block: () -> Unit) {
        try {
            sh("wm size 720x1612; wm density 320")
            SystemClock.sleep(3000)
            block()
        } finally {
            sh("wm size reset; wm density reset")
            SystemClock.sleep(2000)
        }
    }

    fun waitForPrompt(title: String) =
        eventually(15) { assertTrue("Android did not show \"$title\"", device.hasObject(By.text(title))) }

    fun enterPin(title: String) {
        waitForPrompt(title)
        SystemClock.sleep(800) // the input field of that window needs a moment
        sh("input text $PIN; input keyevent ENTER")
    }

    fun cancelPrompt(title: String) {
        waitForPrompt(title)
        eventually(15) {
            // The first press may only close the keyboard.
            if (device.hasObject(By.text(title))) {
                device.pressBack()
                SystemClock.sleep(1000) // pressing again too soon would leave the app
                if (device.hasObject(By.text(title))) throw AssertionError("\"$title\" does not go away")
            }
        }
    }

    /** The script that started the tests listens to the log and puts this finger on the emulator's sensor. */
    fun finger(id: Int) {
        Log.i("SSS-JARI", "jari $id")
    }

    val photoPermission: String
        get() = if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_IMAGES" else "android.permission.READ_EXTERNAL_STORAGE"
}

/** Repeats [check] until it passes, because screens need a moment. The last failure is the one that is reported. */
fun <T> eventually(seconds: Int = 10, check: () -> T): T {
    val end = SystemClock.uptimeMillis() + seconds * 1000L
    while (true) {
        try {
            return check()
        } catch (e: AssertionError) {
            if (SystemClock.uptimeMillis() > end) throw e
        } catch (e: StaleObjectException) {
            if (SystemClock.uptimeMillis() > end) throw e
        }
        SystemClock.sleep(150)
    }
}

/** The most common colour in a part of the screen, and its share. Looks at 3600 points, which is plenty for that. */
fun Bitmap.mainColour(where: Rect = Rect(0, 0, width, height)): Pair<Int, Float> {
    val points = 60
    val counts = HashMap<Int, Int>()
    for (row in 0 until points) for (column in 0 until points) {
        val colour = getPixel(where.left + where.width() * column / points, where.top + where.height() * row / points)
        counts[colour] = (counts[colour] ?: 0) + 1
    }
    val (colour, count) = counts.maxBy { it.value }
    return colour to count.toFloat() / (points * points)
}

/** Marker yellow found in a part of the screen. [box] outlines all of it, single yellowish pixels do not count. */
class Yellow(val count: Int, val box: Rect, private val area: Rect) {
    val share get() = count.toFloat() / (area.width() * area.height())
}

fun Bitmap.yellow(where: Rect): Yellow {
    val area = Rect(where)
    check(area.intersect(0, 0, width, height)) { "$where is not on the screen" }
    val pixels = IntArray(area.width() * area.height())
    val w = area.width()
    getPixels(pixels, 0, w, area.left, area.top, w, area.height())
    val isYellow = BooleanArray(pixels.size) { isMarker(pixels[it]) }
    val counts = BooleanArray(pixels.size)
    val box = Rect()
    for (y in 0..area.height() - PATCH) for (x in 0..w - PATCH) {
        if (!isYellow[y * w + x]) continue
        val patch = (0 until PATCH * PATCH).map { (y + it / PATCH) * w + x + it % PATCH }
        if (!patch.all { isYellow[it] }) continue
        patch.forEach { counts[it] = true }
        box.union(area.left + x, area.top + y, area.left + x + PATCH, area.top + y + PATCH)
    }
    return Yellow(counts.count { it }, box, area)
}

/** Yellow counts from this many pixels in a square on. */
private const val PATCH = 3

/** The hue of #FFE04A, also where it lies over grey. Orange and pale yellow do not count. */
private fun isMarker(argb: Int): Boolean {
    val r = Color.red(argb)
    val g = Color.green(argb)
    val b = Color.blue(argb)
    val span = r - b
    return span > 90 && r >= g && g > b && 60 * (g - b) / span in 43..56
}

/** Keeps a picture and the contents of the screen for every failed test. */
class Watch : TestWatcher() {
    override fun failed(e: Throwable, test: Description) {
        val name = "gagal-${test.testClass?.simpleName}-${test.methodName}"
        runCatching { Phone.keep(name) }
        runCatching { Phone.device.dumpWindowHierarchy(File(Phone.results, "$name.xml")) }
    }
}
