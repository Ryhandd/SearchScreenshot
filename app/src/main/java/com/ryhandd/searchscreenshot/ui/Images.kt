package com.ryhandd.searchscreenshot.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Crop
import com.ryhandd.searchscreenshot.core.Matcher
import com.ryhandd.searchscreenshot.core.Query
import com.ryhandd.searchscreenshot.core.Twins
import com.ryhandd.searchscreenshot.data.ImageFile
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
    suspend fun thumbnail(shot: Shot, width: Int): ImageBitmap? {
        val key = "t${shot.id}/$width"
        cache[key]?.let { return it.asImageBitmap() }
        return withContext(decoding) {
            decode {
                if (shot.height > shot.width * 5 / 2) {
                    file(shot.uri) { it.part(Box(0, 0, it.width, minOf(it.width * 2, it.height)), sample(it.width, width)) }
                } else {
                    context.contentResolver.loadThumbnail(shot.uri, Size(width, width * 2), null)
                }
            }?.also { cache.put(key, it) }?.asImageBitmap()
        }
    }

    /** Strip around the matches, or null when the screenshot is gone or was not read yet. */
    suspend fun strip(id: Long, query: Query, width: Int): Strip? = withContext(decoding) {
        val page = db.page(id) ?: return@withContext null
        val boxes = Matcher.find(page, query)
        val crop = Crop.strip(page.width, page.height, boxes)
        val key = "s$id/${crop.left},${crop.top},${crop.width}/$width"
        val bitmap = cache[key]
            ?: decode { file(Shot.uriOf(id)) { it.part(crop, sample(crop.width, width)) } }?.also { cache.put(key, it) }
            ?: return@withContext null
        val scale = bitmap.width.toFloat() / crop.width
        val marks = boxes
            .filter { it.bottom > crop.top && it.top < crop.bottom && it.right > crop.left && it.left < crop.right }
            .map { Mark(it, bitmap.isDarkAround(it.offset(-crop.left, -crop.top), scale)) }
        Strip(bitmap.asImageBitmap(), crop, marks, boxes.size)
    }

    /** Opens a picture to look at it closely. */
    suspend fun open(uri: Uri): Picture? = withContext(decoding) {
        decode {
            file(uri) { image ->
                var sample = 1
                while (maxOf(image.width, image.height) / sample > MAX_SIDE || image.width / sample * (image.height / sample) > MAX_PIXELS) sample *= 2
                Picture(image.width, image.height, image.whole(sample), sample) { area -> decode { file(uri) { it.part(area) } } }
            }
        }
    }

    /** Tiny and grey, to compare it with others of the same size. */
    suspend fun look(uri: Uri): ByteArray? = withContext(decoding) {
        decode {
            file(uri) { image ->
                val sample = minOf(sample(image.width, Twins.WIDTH * 4), sample(image.height, Twins.HEIGHT * 4))
                val small = Bitmap.createScaledBitmap(image.whole(sample), Twins.WIDTH, Twins.HEIGHT, true)
                val pixels = IntArray(Twins.WIDTH * Twins.HEIGHT)
                small.getPixels(pixels, 0, Twins.WIDTH, 0, 0, Twins.WIDTH, Twins.HEIGHT)
                ByteArray(pixels.size) { (luma(pixels[it]) * 255).toInt().toByte() }
            }
        }
    }

    private inline fun <T> file(uri: Uri, block: (ImageFile) -> T): T = ImageFile(context, uri).use(block)

    /** How many times smaller a picture [from] pixels wide can be while it still fills [to] pixels. */
    private fun sample(from: Int, to: Int): Int {
        var sample = 1
        while (from / (sample * 2) >= to.coerceAtLeast(1)) sample *= 2
        return sample
    }

    private companion object {
        /** No larger picture fits on the graphics chip of every phone. */
        const val MAX_SIDE = 4096

        /** Twice the pixels of an ordinary screenshot. Photos have many more, and take a lot of memory. */
        const val MAX_PIXELS = 6_000_000
    }
}

/** A picture can disappear at any moment, and a broken or huge one must not take the app down. */
private inline fun <T> decode(block: () -> T): T? = try {
    block()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (e: OutOfMemoryError) {
    Log.w("Images", "A picture is too large", e)
    null
}

/** An opened picture. Very large ones have a reduced [base] and sharp tiles that are read when needed. */
class Picture(
    val width: Int,
    val height: Int,
    private val bitmap: Bitmap,
    val sample: Int,
    private val read: (Box) -> Bitmap?,
) {
    val base: ImageBitmap = bitmap.asImageBitmap()
    val tiles: Int get() = if (sample == 1) 0 else (height + TILE - 1) / TILE

    private val turn = Mutex()

    fun tileBox(index: Int) = Box(0, index * TILE, width, minOf((index + 1) * TILE, height))

    suspend fun tile(index: Int): ImageBitmap? = turn.withLock {
        withContext(Dispatchers.IO) { read(tileBox(index))?.asImageBitmap() }
    }

    fun mark(box: Box) = Mark(box, bitmap.isDarkAround(box, bitmap.width.toFloat() / width))

    companion object {
        const val TILE = 1024
    }
}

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
