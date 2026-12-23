package com.ryhandd.searchscreenshot.e2e

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.assertTrue
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** The emulator around the app: shell, pictures of the screen, and the windows that belong to Android itself. */
object Phone {

    const val PIN = "1234"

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

    fun picture(): Bitmap {
        device.waitForIdle()
        val shot = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "Android did not return a picture of the screen" }
        return shot.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Saves the screen as a file that CI hands out, to look at the design and at failures. */
    fun keep(name: String) {
        val shot = picture()
        File(results, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun clipboard(): String {
        Inbox.clipboard = null
        sh("am start -W -n ${context.packageName}/.ClipboardActivity")
        return eventually { Inbox.clipboard ?: throw AssertionError("Nobody read the clipboard") }
    }

    // ---- windows of Android itself ----

    /** Presses a button of the photo permission window: `allow` also stands for "allow all". */
    fun permission(allow: Boolean) {
        val id = if (allow) "permission_allow(_all)?_button" else "permission_deny(_and_dont_ask_again)?_button"
        eventually(20) {
            val button = device.findObject(By.res(Pattern.compile(".*:id/$id")))
                ?: throw AssertionError("The permission window has no button $id")
            button.click()
        }
        device.waitForIdle()
    }

    /** Answers "allow this app to move the photo to the trash?". */
    fun confirm(yes: Boolean) {
        eventually(20) {
            val button = device.findObject(By.res(if (yes) "android:id/button1" else "android:id/button2"))
                ?: throw AssertionError("Android did not ask for a confirmation")
            button.click()
        }
        device.waitForIdle()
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

/** Marker yellow found in a part of the screen. [box] outlines all of it. */
class Yellow(val count: Int, val box: Rect, private val area: Rect) {
    val share get() = count.toFloat() / (area.width() * area.height())
}

fun Bitmap.yellow(where: Rect): Yellow {
    val area = Rect(where)
    check(area.intersect(0, 0, width, height)) { "$where is not on the screen" }
    val pixels = IntArray(area.width() * area.height())
    getPixels(pixels, 0, area.width(), area.left, area.top, area.width(), area.height())
    var count = 0
    val box = Rect()
    for (i in pixels.indices) {
        if (!isMarker(pixels[i])) continue
        val x = area.left + i % area.width()
        val y = area.top + i / area.width()
        if (count++ == 0) box.set(x, y, x + 1, y + 1) else box.union(x, y)
    }
    return Yellow(count, box, area)
}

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
