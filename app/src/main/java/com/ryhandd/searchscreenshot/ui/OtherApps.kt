package com.ryhandd.searchscreenshot.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import com.ryhandd.searchscreenshot.R

/** Whatever leaves the app: copied text, opened links and shared pictures. [say] shows a message to the user. */
class OtherApps(private val activity: Activity, private val say: (Int) -> Unit) {

    /** Returns false when no app can handle it. */
    fun start(intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    /** Android shows what was copied for a moment, but not when it is a [secret]. */
    fun copy(text: String, secret: Boolean = false) {
        val clip = ClipData.newPlainText(activity.getString(R.string.app_name), text)
        if (secret && Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        // Since Android 13 the system shows its own confirmation.
        if (Build.VERSION.SDK_INT < 33) say(R.string.copied)
    }

    fun openLink(link: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (!start(intent)) say(R.string.no_app_for_link)
    }

    fun share(pictures: List<Uri>) {
        if (pictures.isEmpty()) return
        if (pictures.size > MOST) return say(R.string.too_many_to_share)
        val send = if (pictures.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, pictures.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(pictures))
        }
        send.type = "image/*"
        // The permission to read a picture goes along with the clip.
        send.clipData = ClipData.newUri(activity.contentResolver, activity.getString(R.string.app_name), pictures.first())
            .apply { for (picture in pictures.drop(1)) addItem(ClipData.Item(picture)) }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Sharing with this very app would lead nowhere.
        val own = arrayOf(ComponentName(activity, ReceiveActivity::class.java))
        start(Intent.createChooser(send, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, own))
    }

    private companion object {
        /** An intent has to stay small, and no messenger takes more than this at once anyway. */
        const val MOST = 500
    }
}
