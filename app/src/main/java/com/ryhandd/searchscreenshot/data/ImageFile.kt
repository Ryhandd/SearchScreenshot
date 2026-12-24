package com.ryhandd.searchscreenshot.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import com.ryhandd.searchscreenshot.core.Box
import java.io.IOException

/**
 * A picture file, the way it is meant to be looked at. Cameras store most photos lying on their side and only make a note
 * of it. All sizes and places here are those of the upright picture.
 *
 * A file can disappear at any moment. Then every function throws an [IOException], and so does the constructor.
 */
class ImageFile(private val context: Context, private val uri: Uri) : AutoCloseable {

    /** Such as "image/png". */
    val type: String?
    val width: Int
    val height: Int

    private val storedWidth: Int
    private val storedHeight: Int

    /** How far the stored picture has to be turned to stand upright, clockwise. */
    private val turn: Int

    private var regions: BitmapRegionDecoder? = null

    init {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Cannot decode $uri")
        type = bounds.outMimeType
        storedWidth = bounds.outWidth
        storedHeight = bounds.outHeight
        // Android turns the other formats by itself.
        turn = if (type == "image/jpeg") noted() else 0
        val lying = turn % 180 != 0
        width = if (lying) storedHeight else storedWidth
        height = if (lying) storedWidth else storedHeight
    }

    private fun noted(): Int = try {
        when (open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: IOException) {
        0
    }

    /** The whole picture, [sample] times smaller. */
    fun whole(sample: Int = 1, mutable: Boolean = false): Bitmap {
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inMutable = mutable }
        return upright(open().use { BitmapFactory.decodeStream(it, null, options) })
    }

    /** A part of the picture, [sample] times smaller. Faster than the whole when more than one is needed. */
    fun part(area: Box, sample: Int = 1): Bitmap {
        val decoder = regions ?: decoder().also { regions = it } ?: return cutOut(area, sample)
        return upright(decoder.decodeRegion(stored(area), BitmapFactory.Options().apply { inSampleSize = sample }))
    }

    private fun decoder(): BitmapRegionDecoder? = try {
        @Suppress("DEPRECATION")
        open().use { BitmapRegionDecoder.newInstance(it, false) }
    } catch (_: IOException) {
        null
    }

    /** For the few formats that Android can only open as a whole. */
    private fun cutOut(area: Box, sample: Int): Bitmap {
        val all = whole(sample)
        val left = (area.left / sample).coerceIn(0, all.width - 1)
        val top = (area.top / sample).coerceIn(0, all.height - 1)
        val width = (area.width / sample).coerceIn(1, all.width - left)
        val height = (area.height / sample).coerceIn(1, all.height - top)
        return Bitmap.createBitmap(all, left, top, width, height)
    }

    private fun stored(area: Box) = with(area) {
        when (turn) {
            90 -> Rect(top, storedHeight - right, bottom, storedHeight - left)
            180 -> Rect(storedWidth - right, storedHeight - bottom, storedWidth - left, storedHeight - top)
            270 -> Rect(storedWidth - bottom, left, storedWidth - top, right)
            else -> Rect(left, top, right, bottom)
        }
    }

    private fun upright(bitmap: Bitmap?): Bitmap {
        if (bitmap == null) throw IOException("Cannot decode $uri")
        if (turn == 0) return bitmap
        val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { setRotate(turn.toFloat()) }, false)
        bitmap.recycle()
        return turned
    }

    private fun open() = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")

    override fun close() {
        regions?.recycle()
        regions = null
    }
}
