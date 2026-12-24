package com.ryhandd.searchscreenshot.e2e

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.OpenableColumns
import android.view.Gravity
import android.widget.TextView
import java.io.File

/** What the stand-ins received. They run in the same process as the tests. */
object Inbox {
    class Shared(val type: String?, val pictures: List<ByteArray>, val allowed: Boolean)

    @Volatile var clipboard: String? = null

    /** Android was asked not to show what was copied last. */
    @Volatile var secret = false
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
        Inbox.secret = clip?.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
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

/** The app that screenshots are shared with. */
class ReceiverActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        @Suppress("DEPRECATION")
        val pictures = if (intent.action == Intent.ACTION_SEND_MULTIPLE) intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        else listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        Inbox.shared = Inbox.Shared(
            type = intent.type,
            pictures = pictures.map { picture -> contentResolver.openInputStream(picture)?.use { it.readBytes() } ?: ByteArray(0) },
            allowed = pictures.isNotEmpty() && pictures.all {
                checkUriPermission(it, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
            },
        )
        finish()
    }
}

/** An app with a picture in it, and with a button to share it that somebody has just pressed. */
class SenderActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(TextView(this).apply { text = PAGE; gravity = Gravity.CENTER })
        if (state != null) return
        val picture = Uri.parse("content://$packageName.gambar/${intent.getStringExtra("name")}")
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, picture).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, picture)
        startActivity(if (intent.getBooleanExtra("ask", false)) Intent.createChooser(send, null) else send.setClassName(Sss.ID, "${Sss.ID}.ui.ReceiveActivity"))
    }

    companion object {
        const val PAGE = "Aplikasi pengirim"

        /** Hands a picture to the app under test, right away or by way of Android's list of apps. */
        fun send(picture: ByteArray, ask: Boolean = false) {
            File(Phone.context.cacheDir, "kiriman.png").writeBytes(picture)
            Phone.sh("am start -W --activity-clear-task -n ${Phone.context.packageName}/.SenderActivity --es name kiriman.png --ez ask $ask")
        }
    }
}

/** Where the pictures of [SenderActivity] are. Only those it shares them with may look at them. */
class SenderProvider : ContentProvider() {

    private fun file(uri: Uri) = File(context!!.cacheDir, uri.lastPathSegment!!)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun getType(uri: Uri) = "image/png"

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(uri.lastPathSegment, file(uri).length())) }

    override fun onCreate() = true
    override fun insert(uri: Uri, row: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, row: ContentValues?, where: String?, args: Array<String>?) = 0
}
