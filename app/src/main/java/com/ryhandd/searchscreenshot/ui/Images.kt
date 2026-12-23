package com.ryhandd.searchscreenshot.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Crop
import com.ryhandd.searchscreenshot.core.Matcher
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.data.Shot
import com.ryhandd.searchscreenshot.data.ShotDb
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A matched spot in image pixels. [onDark] means light text on a dark background. */
data class Mark(val box: Box, val onDark: Boolean)

/** The piece of a screenshot shown in the result list. */
class Strip(val image: ImageBitmap, val crop: Box, val marks: List<Mark>, val matches: Int)

/** Decodes only what is on screen and keeps the latest pieces in memory. */
class Images(private val context: Context, private val db: ShotDb) {

    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    // A few at a time keeps scrolling smooth on phones with little memory.
    private val decoding: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(3)

    /**
     * Small picture for the gallery, made and cached by Android itself. Android would squeeze a very tall
     * screenshot into a blur a few pixels wide, so of those only the top is shown, but sharp.
     */
    suspend fun thumbnail(shot: Shot, width: Int): ImageBitmap? = load("t${shot.id}/$width") {
        if (shot.height > shot.width * 5 / 2) {
            region(shot.id) {
                val top = Rect(0, 0, it.width, minOf(it.width * 2, it.height))
                it.decodeRegion(top, sampled(it.width / width.coerceAtLeast(1)))
            }
        } else {
            context.contentResolver.loadThumbnail(shot.uri, Size(width, width * 2), null)
        }
    }

    /** Strip around the matches, or null when the screenshot is gone or was not read yet. */
    suspend fun strip(id: Long, query: Query, width: Int): Strip? = withContext(decoding) {
        val page = db.page(id) ?: return@withContext null
        val boxes = Matcher.find(page, query)
        val crop = Crop.strip(page.width, page.height, boxes)
        val key = "s$id/${crop.left},${crop.top},${crop.width}/$width"
        val bitmap = cache[key] ?: decode {
            region(id) { it.decodeRegion(crop.toRect(), sampled(crop.width / width.coerceAtLeast(1))) }
        }?.also { cache.put(key, it) } ?: return@withContext null
        val scale = bitmap.width.toFloat() / crop.width
        val marks = boxes
            .filter { it.bottom > crop.top && it.top < crop.bottom && it.right > crop.left && it.left < crop.right }
            .map { Mark(it, bitmap.isDarkAround(it.offset(-crop.left, -crop.top), scale)) }
        Strip(bitmap.asImageBitmap(), crop, marks, boxes.size)
    }

    /** Opens a screenshot for the detail screen. */
    suspend fun open(id: Long): Picture? = withContext(decoding) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode {
            stream(id).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > Picture.MAX_SIDE) sample *= 2
            stream(id).use { BitmapFactory.decodeStream(it, null, sampled(sample)) }?.let { base ->
                Picture(bounds.outWidth, bounds.outHeight, base, sample) { region(id) { decoder -> decoder.decodeRegion(it, null) } }
            }
        }
    }

    private suspend fun load(key: String, make: () -> Bitmap?): ImageBitmap? {
        cache[key]?.let { return it.asImageBitmap() }
        return withContext(decoding) { decode(make)?.also { cache.put(key, it) }?.asImageBitmap() }
    }

    /** A screenshot can disappear at any moment, and a broken file must not take the app down. */
    private inline fun <T> decode(block: () -> T?): T? = try {
        block()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun stream(id: Long) = context.contentResolver.openInputStream(Shot.uriOf(id)) ?: throw IOException("Gone: $id")

    private fun region(id: Long, read: (BitmapRegionDecoder) -> Bitmap?): Bitmap? {
        val decoder = stream(id).use {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(it, false)
        } ?: return null
        return try {
            read(decoder)
        } finally {
            decoder.recycle()
        }
    }

    private fun sampled(sample: Int) = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
}

/** An opened screenshot. Very tall ones have a reduced [base] and sharp tiles that are read when needed. */
class Picture(
    val width: Int,
    val height: Int,
    private val bitmap: Bitmap,
    val sample: Int,
    private val read: (Rect) -> Bitmap?,
) {
    val base: ImageBitmap = bitmap.asImageBitmap()
    val tiles: Int get() = if (sample == 1) 0 else (height + TILE - 1) / TILE

    private val turn = Mutex()

    fun tileBox(index: Int) = Box(0, index * TILE, width, minOf((index + 1) * TILE, height))

    suspend fun tile(index: Int): ImageBitmap? = turn.withLock {
        withContext(Dispatchers.IO) {
            try {
                read(tileBox(index).toRect())?.asImageBitmap()
            } catch (_: IOException) {
                null
            }
        }
    }

    fun mark(box: Box) = Mark(box, bitmap.isDarkAround(box, bitmap.width.toFloat() / width))

    companion object {
        const val MAX_SIDE = 4096
        const val TILE = 1024
    }
}

private fun Box.toRect() = Rect(left, top, right, bottom)

/** Looks at the pixels along the top and bottom edge of a box, where there is background but no text. */
private fun Bitmap.isDarkAround(box: Box, scale: Float): Boolean {
    val left = box.left * scale
    val right = box.right * scale
    val above = (box.top * scale).toInt().minus(1).coerceIn(0, height - 1)
    val below = (box.bottom * scale).toInt().plus(1).coerceIn(0, height - 1)
    var sum = 0f
    for (i in 0..SAMPLES) {
        val x = (left + (right - left) * i / SAMPLES).toInt().coerceIn(0, width - 1)
        sum += luma(getPixel(x, above)) + luma(getPixel(x, below))
    }
    return sum / ((SAMPLES + 1) * 2) < 0.45f
}

private const val SAMPLES = 8

private fun luma(argb: Int): Float {
    val r = argb shr 16 and 0xFF
    val g = argb shr 8 and 0xFF
    val b = argb and 0xFF
    return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
}
