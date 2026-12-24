package com.ryhandd.searchscreenshot.data

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore.Images.Media
import com.ryhandd.searchscreenshot.core.NameDate
import java.time.Instant
import java.time.ZoneId

/** Reads the list of screenshots, and of the pictures in the chosen [folders], from the phone's media store. */
class MediaScreens(private val context: Context, private val folders: Folders) {

    enum class Access { NONE, PARTIAL, FULL }

    val access: Access
        get() = when {
            Build.VERSION.SDK_INT < 33 -> if (has(READ_EXTERNAL_STORAGE)) Access.FULL else Access.NONE
            has(READ_MEDIA_IMAGES) -> Access.FULL
            Build.VERSION.SDK_INT >= 34 && has(READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
            else -> Access.NONE
        }

    private fun has(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Null when the media store cannot answer, which is different from having no screenshots. */
    fun list(): List<Found>? {
        if (access == Access.NONE) return null
        val columns = arrayOf(
            Media._ID, Media.DISPLAY_NAME, Media.DATE_TAKEN, Media.DATE_ADDED, Media.DATE_MODIFIED,
            Media.SIZE, Media.WIDTH, Media.HEIGHT,
        )
        val places = SCREENSHOTS.map { "%$it%" } + folders.on.value.flatMap { it.paths }
        val where = places.joinToString(" OR ") { "${Media.RELATIVE_PATH} LIKE ?" } + " OR ${Media.DISPLAY_NAME} LIKE ?"
        val args = (places + "Screenshot%").toTypedArray()
        val cursor = context.contentResolver.query(Media.EXTERNAL_CONTENT_URI, columns, where, args, null) ?: return null
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        return cursor.use { c ->
            ArrayList<Found>(c.count).apply {
                while (c.moveToNext()) {
                    val name = c.getString(1).orEmpty()
                    val added = c.getLong(3) * 1000
                    val taken = NameDate.parse(name, zone, now) ?: c.getLong(2).takeIf { it > 0 } ?: added
                    add(Found(c.getLong(0), name, taken, c.getLong(4), c.getLong(5), c.getInt(6), c.getInt(7)))
                }
            }
        }
    }

    private companion object {
        /** Folder names used by phone makers. LIKE ignores case. */
        val SCREENSHOTS = listOf("screenshot", "screen shot", "screencapture", "tangkapan layar")
    }
}
