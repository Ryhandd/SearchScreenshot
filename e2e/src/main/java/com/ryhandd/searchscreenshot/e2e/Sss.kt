package com.ryhandd.searchscreenshot.e2e

import android.graphics.Rect
import android.os.SystemClock
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** The app under test. Tests only see what is on its screen; the names are the test tags in its code. */
object Sss {

    const val ID = "com.ryhandd.searchscreenshot"
    private const val DATA = "/data/data/$ID"

    private val device get() = Phone.device

    // ---- starting and stopping ----

    fun start() {
        Phone.sh("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $ID/.ui.MainActivity")
    }

    fun isRunning() = Phone.sh("pidof $ID").isNotEmpty()

    /** On the screen or put aside, as opposed to a process that only reads new screenshots. */
    fun isOpen() = "mStopped=" in Phone.sh("dumpsys activity $ID/.ui.MainActivity")

    /** Goes to the home screen and stays there until Android has really put the app away, which takes a moment. */
    fun leave() {
        device.pressHome()
        val end = SystemClock.uptimeMillis() + 6000
        while ("mStopped=true" !in Phone.sh("dumpsys activity $ID/.ui.MainActivity") && SystemClock.uptimeMillis() < end) SystemClock.sleep(200)
        SystemClock.sleep(500)
    }

    /** Ends the process the way Android does when it needs memory. Jobs and saved screens stay. */
    fun loseProcess() {
        leave()
        Phone.sh("am kill $ID; sleep 1; pid=$(pidof $ID) && kill -9 \$pid")
        eventually { assertFalse("the app is still running", isRunning()) }
    }

    /** Like a fresh install: no data and no permission. */
    fun forgetEverything() {
        cleanPhone()
        Phone.sh("pm clear $ID; pm revoke $ID ${Phone.photoPermission}")
    }

    /** Where most tests begin: just started, all samples read, no lock, no favourite, nothing searched for, light like the phone. */
    fun ready() {
        cleanPhone()
        Sample.install()
        Phone.sh(
            """
            am force-stop $ID
            cd $DATA/shared_prefs && rm -f lock.xml looks.xml folders.xml history.xml
            pm grant $ID ${Phone.photoPermission}
            """.trimIndent(),
        )
        val stars = "$DATA/databases/shots.db"
        Phone.sh("[ -f $stars ] && { sqlite3 $stars 'DELETE FROM star' || rm -f $stars*; }")
        start()
        waitUntilRead()
    }

    private fun cleanPhone() {
        Phone.sh(
            """
            locksettings clear --old ${Phone.PIN}
            input keyevent WAKEUP
            wm dismiss-keyguard
            cmd uimode night no
            settings put system font_scale 1.0
            settings put system accelerometer_rotation 0
            settings put system user_rotation 0
            cmd role add-role-holder android.app.role.BROWSER ${Phone.context.packageName}
            """.trimIndent(),
        )
    }

    /** A file with settings of the app, or nothing when there is none. */
    fun settings(name: String) = Phone.sh("cat $DATA/shared_prefs/$name.xml 2>/dev/null")

    /** Changes such a file while the app is not running. It stays the same file, so the app may still read it. */
    fun change(name: String, old: String, new: String) {
        val file = "$DATA/shared_prefs/$name.xml"
        val before = settings(name)
        assertTrue("\"$old\" is not in $before", old in before)
        Phone.sh("sed 's|$old|$new|' $file > /data/local/tmp/sss.xml; cat /data/local/tmp/sss.xml > $file")
        assertTrue(settings(name), new in settings(name))
    }

    /** All screenshots are listed and the progress bar is gone, twice in a row. */
    fun waitUntilRead(count: Int = Sample.entries.size) {
        fun check() {
            assertEquals("$count screenshot", words("summary"))
            assertFalse("still reading", has("progress"))
        }
        eventually(300) {
            check()
            SystemClock.sleep(900)
            check()
        }
    }

    /** True once [word] is in the app's database, looked up without opening the app. */
    fun hasRead(word: String): Boolean {
        val hits = Phone.sh("cat $DATA/databases/shots.db $DATA/databases/shots.db-wal | grep -a -c '$word'").lines().last()
        return (hits.toIntOrNull() ?: 0) > 0
    }

    /** A word that is on no screenshot yet, and an ordinary one: random letters are misread now and then. */
    fun newWord() = WORDS.shuffled().first { !hasRead(it.lowercase()) }

    private val WORDS = listOf(
        "JEMBATAN", "PERAHU", "GUNUNG", "TANGGA", "MENARA", "PAYUNG", "BENDERA", "KOMPAS", "KELAPA", "PEPAYA", "RAMBUTAN", "MANGGA",
        "SEMANGKA", "KENTANG", "JAGUNG", "KACANG", "WORTEL", "KANGKUNG", "GAJAH", "KERBAU", "ANGSA", "ELANG", "MUSANG", "LANDAK",
    )

    // ---- screen ----

    /** A day in the calendar, which speaks Indonesian even though this phone is set to English. */
    fun day(day: LocalDate): UiObject2 {
        val spoken = day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Indonesian))
        return device.findObject(By.text(Pattern.compile(".*\\b$spoken"))) ?: throw AssertionError("the calendar does not show $spoken")
    }

    fun has(tag: String) = device.hasObject(By.res(tag))

    fun find(tag: String): UiObject2 = device.findObject(By.res(tag)) ?: throw AssertionError("\"$tag\" is not on the screen")

    fun all(tag: String): List<UiObject2> = device.findObjects(By.res(tag))

    fun tap(tag: String) = eventually { find(tag).click() }

    /** Scrolls until an element can be seen, if that is necessary: a few times down, and then back up again. */
    fun reach(tag: String): UiObject2 {
        var swipes = 0
        return eventually(30) {
            if (!has(tag)) {
                val (from, to) = if (swipes++ / 5 % 2 == 0) 2 to 1 else 1 to 2
                device.swipe(device.displayWidth / 2, device.displayHeight * from / 3, device.displayWidth / 2, device.displayHeight * to / 3, 20)
                Phone.lookAgain()
            }
            find(tag)
        }
    }

    /** Moves a list by half of its height. */
    fun scroll(list: String, down: Boolean = true) {
        find(list).scroll(if (down) Direction.DOWN else Direction.UP, 0.5f)
        Phone.lookAgain()
    }

    fun tapText(text: String) = eventually {
        (device.findObject(By.text(text)) ?: throw AssertionError("\"$text\" is not on the screen")).click()
    }

    /** All text of an element and what is inside it. */
    fun words(tag: String) = find(tag).words()

    fun type(text: String) = eventually { find("search").text = text }

    fun summary(expected: String, seconds: Int = 15) = eventually(seconds) { assertEquals(expected, words("summary")) }

    /** What a list shows of [sample], as far as it is on the screen. */
    fun thumbnail(sample: Sample): UiObject2 =
        all("thumbnail").find { sample.fullTime in it.spoken() } ?: throw AssertionError("${sample.name} is not on the screen")

    /** The samples on the screen, in the order they are shown. */
    fun shown(which: (UiObject2) -> Boolean = { true }): List<Sample> =
        all("thumbnail").filter(which).mapNotNull { one -> one.spoken().let { words -> Sample.entries.find { it.fullTime in words } } }

    /** Searches for a word that only [sample] contains and opens it. */
    fun open(sample: Sample) {
        type(sample.unique)
        summary("1 screenshot cocok")
        // The search before this one may have had a single result as well.
        eventually { assertTrue("${sample.name} is not the result", sample.shownTime in words("strip")) }
        tap("strip")
        eventually(15) {
            find("picture")
            assertTrue(words("status"), words("status").startsWith("1 cocok"))
        }
    }

    /** Where a spot of the opened screenshot is on the screen, as long as nobody zoomed or moved it. */
    fun onScreen(spot: Rect, width: Int = 1080, height: Int = 2400): Rect {
        val view = eventually { find("picture") }.visibleBounds
        val scale = minOf(view.width().toFloat() / width, view.height().toFloat() / height)
        val left = view.left + (view.width() - width * scale) / 2
        val top = view.top + (view.height() - height * scale) / 2
        return Rect(
            (left + spot.left * scale).roundToInt(), (top + spot.top * scale).roundToInt(),
            (left + spot.right * scale).roundToInt(), (top + spot.bottom * scale).roundToInt(),
        )
    }
}

/** What a screen reader says about an element. Compose keeps the description in a child of its own. */
fun UiObject2.spoken(): String =
    (listOf(contentDescription) + children.map { it.spoken() }).filterNot { it.isNullOrBlank() }.joinToString(" ")

fun UiObject2.words(): String =
    (listOf(text) + children.map { it.words() })
        .filterNot { it.isNullOrBlank() }
        .joinToString(" ")
        .replace('\u00A0', ' ')
        .replace(Regex(" +"), " ")
        .trim()
