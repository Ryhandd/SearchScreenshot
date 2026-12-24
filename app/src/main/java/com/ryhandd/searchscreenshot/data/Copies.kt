package com.ryhandd.searchscreenshot.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Cover
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copies to share, with parts of the picture blacked out. The original is only read. */
class Copies(private val context: Context) {

    private val folder = File(context.cacheDir, "shared")

    /**
     * Writes a copy on which [parts] are black, and returns an address that other apps can read. The copy has nothing of the
     * original but its pixels: no place, no name, no thumbnail. Null when the picture is gone or the phone cannot do it.
     */
    suspend fun covered(uri: Uri, parts: List<Box>): Uri? = withContext(Dispatchers.IO) {
        try {
            val (bitmap, type) = black(uri, parts)
            forgetOldOnes()
            val jpeg = type == "image/jpeg"
            val name = "sensor-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT))}"
            val file = File(folder.apply { mkdirs() }, name + if (jpeg) ".jpg" else ".png")
            val written = file.outputStream().use {
                bitmap.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, QUALITY, it)
            }
            bitmap.recycle()
            if (written) FileProvider.getUriForFile(context, "${context.packageName}.files", file) else null
        } catch (e: IOException) {
            Log.w(TAG, "Cannot make a copy", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot make a copy", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "The picture is too large for a copy", e)
            null
        }
    }

    private fun black(uri: Uri, parts: List<Box>): Pair<Bitmap, String?> = ImageFile(context, uri).use { image ->
        var sample = 1
        var opened: Bitmap? = null
        while (opened == null) {
            // Very tall screenshots may not fit in memory. A smaller copy is better than none.
            opened = try {
                image.whole(sample, mutable = true)
            } catch (e: OutOfMemoryError) {
                if (sample == SMALLEST) throw e
                sample *= 2
                null
            }
        }
        val bitmap = if (opened.isMutable) opened else opened.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { color = Color.BLACK }
        val x = bitmap.width.toFloat() / image.width
        val y = bitmap.height.toFloat() / image.height
        for (part in parts) {
            val area = Cover.area(part, image.width, image.height)
            // Whole pixels, always outwards: a grey edge would show a little of what is under it.
            canvas.drawRect(
                kotlin.math.floor(area.left * x), kotlin.math.floor(area.top * y),
                kotlin.math.ceil(area.right * x), kotlin.math.ceil(area.bottom * y), paint,
            )
        }
        bitmap to image.type
    }

    /** The app that received a copy may still be reading it, so only those from a while ago go. */
    private fun forgetOldOnes() {
        val limit = System.currentTimeMillis() - KEEP
        folder.listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
    }

    private companion object {
        const val TAG = "Copies"
        const val QUALITY = 92
        const val SMALLEST = 4
        const val KEEP = 60 * 60 * 1000L
    }
}
