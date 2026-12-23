package com.ryhandd.searchscreenshot.e2e

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.view.Gravity
import android.widget.TextView

/** What the stand-ins received. They run in the same process as the tests. */
object Inbox {
    class Shared(val type: String?, val bytes: ByteArray, val allowed: Boolean)

    @Volatile var clipboard: String? = null
    @Volatile var link: String? = null
    @Volatile var shared: Shared? = null
}

/** Shows a text, so that Android's own screenshot key has something to capture. */
class PageActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(
            TextView(this).apply {
                text = intent.getStringExtra("text")
                textSize = 28f
                gravity = Gravity.CENTER
                setTextColor(Color.BLACK)
                setBackgroundColor(Color.WHITE)
            },
        )
    }
}

/** Only the app in front may read the clipboard, so this one steps in front for a moment. */
class ClipboardActivity : Activity() {
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || isFinishing) return
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        Inbox.clipboard = clip?.getItemAt(0)?.text?.toString().orEmpty()
        finish()
    }
}

/** The browser. */
class BrowserActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Inbox.link = intent.dataString
        finish()
    }
}

/** The app a screenshot is shared with. */
class ReceiverActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (uri != null) {
            Inbox.shared = Inbox.Shared(
                type = intent.type,
                bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0),
                allowed = checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
                    PackageManager.PERMISSION_GRANTED,
            )
        }
        finish()
    }
}
