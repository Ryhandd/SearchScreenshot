package com.ryhandd.searchscreenshot.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Draft
import com.ryhandd.searchscreenshot.core.Line
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.Reading
import com.ryhandd.searchscreenshot.core.Snap
import com.ryhandd.searchscreenshot.core.Word
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Reads text from images with the model that ships inside the app, so no connection is ever needed.
 * It takes one image at a time. Reading several at once needs several of these.
 */
class Ocr(private val context: Context) : AutoCloseable {

    /** ML Kit shares one model between clients with equal options. Only a thread of their own makes them independent. */
    private val options by lazy {
        val thread = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { work ->
            Thread({
                Process.setThreadPriority(BEHIND_THE_SCREEN)
                work.run()
            }, "ocr")
        }
        thread.allowCoreThreadTimeOut(true)
        TextRecognizerOptions.Builder().setExecutor(thread).build()
    }
    private var client: TextRecognizer? = null

    /** Gives the memory for the model back. The next image loads it again. */
    override fun close() {
        client?.close()
        client = null
    }

    /** Reads an image. Unless it has to be [thorough], doubtful lines are only pointed out, which saves about half of the time. */
    suspend fun read(uri: Uri, thorough: Boolean = true): Draft {
        val lines = ArrayList<Line>()
        val doubtful = LinkedHashMap<Int, Line>()
        val size = eachStrip(uri) { bitmap, top, rows ->
            for (found in detect(bitmap)) {
                if (found.line.box.centerY + top !in rows) continue
                if (!found.sure && !thorough) doubtful[lines.size] = found.line.down(top)
                lines += snapped(if (found.sure || !thorough) found.line else settled(found.line, bitmap), bitmap).down(top)
            }
        }
        return Draft(Page(size.width, size.height, lines), doubtful)
    }

    /** Checks the doubtful lines of a [draft] of the same image. The result is what reading it thoroughly would have given. */
    suspend fun check(uri: Uri, draft: Draft): Draft {
        val lines = draft.page.lines.toMutableList()
        eachStrip(uri, { rows -> draft.doubtful.values.any { it.box.centerY in rows } }) { bitmap, top, rows ->
            for ((i, line) in draft.doubtful) {
                if (line.box.centerY in rows) lines[i] = snapped(settled(line.down(-top), bitmap), bitmap).down(top)
            }
        }
        return Draft(draft.page.copy(lines = lines))
    }

    /**
     * Opens an image and calls [block] with it, and with the rows whose lines belong to that part of it.
     * Scrolling screenshots can be tens of thousands of pixels tall and would not fit in memory. They come in overlapping
     * strips: a line in the overlap belongs to the strip whose half it is in. Strips that are not [needed] are left out.
     */
    private suspend fun eachStrip(
        uri: Uri,
        needed: (IntRange) -> Boolean = { true },
        block: suspend (bitmap: Bitmap, top: Int, rows: IntRange) -> Unit,
    ): Size {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outHeight <= WHOLE_LIMIT) {
            val bitmap = open(uri).use { BitmapFactory.decodeStream(it) } ?: throw IOException("Cannot decode $uri")
            val size = Size(bitmap.width, bitmap.height)
            try {
                block(bitmap, 0, Int.MIN_VALUE..<Int.MAX_VALUE)
            } finally {
                bitmap.recycle()
            }
            return size
        }
        val decoder = open(uri).use { stream ->
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(stream, false)
        } ?: throw IOException("Cannot decode $uri")
        try {
            var top = 0
            while (true) {
                val bottom = minOf(top + TILE, decoder.height)
                val last = bottom == decoder.height
                val rows = (if (top == 0) Int.MIN_VALUE else top + OVERLAP / 2)..<(if (last) Int.MAX_VALUE else bottom - OVERLAP / 2)
                if (needed(rows)) {
                    val bitmap = decoder.decodeRegion(Rect(0, top, decoder.width, bottom), BitmapFactory.Options())
                    try {
                        block(bitmap, top, rows)
                    } finally {
                        bitmap.recycle()
                    }
                }
                if (last) return Size(decoder.width, decoder.height)
                top += TILE - OVERLAP
            }
        } finally {
            decoder.recycle()
        }
    }

    private class Found(val line: Line, val sure: Boolean)

    private suspend fun detect(bitmap: Bitmap): List<Found> {
        currentCoroutineContext().ensureActive()
        val reader = client ?: TextRecognition.getClient(options).also { client = it }
        // Cannot be cancelled half way: the bitmap must not be recycled while it is still being read.
        val result = suspendCoroutine<Text> { waiting ->
            reader.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { waiting.resume(it) }
                .addOnFailureListener { waiting.resumeWithException(it) }
        }
        return result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.elements
                .mapNotNull { e -> e.boundingBox?.let { b -> Word(Reading.corrected(e.text), Box(b.left, b.top, b.right, b.bottom)) } }
                .filter { it.text.isNotBlank() }
                .takeIf { it.isNotEmpty() }
                ?.let { words ->
                    val read = Line(words)
                    Found(read, !Reading.hasToBeExact(read.text) && line.elements.all { e -> e.symbols.all { it.confidence >= SURE } })
                }
        }
    }

    /**
     * Now and then an "m" comes out as "nm" or a letter gets lost, and then the OCR is less sure of the line.
     * Such a line is read again by itself and, if that says something else, once more at another size.
     * Addresses and long numbers are always checked like this.
     */
    private suspend fun settled(first: Line, bitmap: Bitmap): Line {
        val second = readAgain(first, bitmap, 1f) ?: return first
        if (Reading.agree(first, second)) return first
        return Reading.best(listOfNotNull(first, second, readAgain(first, bitmap, 2f)))
    }

    private suspend fun readAgain(first: Line, bitmap: Bitmap, scale: Float): Line? {
        val box = first.box
        val left = (box.left - box.height).coerceAtLeast(0)
        val top = (box.top - box.height / 2).coerceAtLeast(0)
        val width = minOf(box.right + box.height, bitmap.width) - left
        val height = minOf(box.bottom + box.height / 2, bitmap.height) - top
        if (minOf(width * NARROWER, height.toFloat()) < SMALLEST) return null
        val narrower = Matrix().apply { setScale(scale * NARROWER, scale) }
        val cut = Bitmap.createBitmap(bitmap, left, top, width, height, narrower, true)
        val found = try {
            detect(cut)
        } finally {
            if (cut !== bitmap) cut.recycle()
        }
        return found.sortedBy { it.line.box.left }.flatMap { it.line.words }
            .map { it.copy(box = it.box.scaled(1 / (scale * NARROWER), 1 / scale).offset(left, top)) }
            // The edge of the cutting shows parts of the neighbours too.
            .filter { it.box.centerX in box.left..box.right && it.box.centerY in box.top..box.bottom }
            .takeIf { it.isNotEmpty() }
            ?.let { Reading.completed(Line(it), first) }
    }

    private fun Box.scaled(x: Float, y: Float) =
        Box((left * x).roundToInt(), (top * y).roundToInt(), (right * x).roundToInt(), (bottom * y).roundToInt())

    /** Puts the word boxes exactly around the letters, which also shows the spaces that are none. */
    private fun snapped(line: Line, bitmap: Bitmap): Line {
        val room = (line.box.height * Snap.MARGIN).toInt()
        val left = (line.box.left - room).coerceAtLeast(0)
        val width = minOf(line.box.right + room, bitmap.width) - left
        val top = line.box.top.coerceAtLeast(0)
        val height = minOf(line.box.bottom, bitmap.height) - top
        if (width <= 0 || height <= 0) return line
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        return Reading.closed(Snap.words(line, pixels, left, width))
    }

    private fun open(uri: Uri) = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")

    private companion object {
        const val WHOLE_LIMIT = 4096
        const val TILE = 2400
        const val OVERLAP = 240

        /** Reading takes all the processor time it can get. This way whatever is on the screen still goes first. */
        const val BEHIND_THE_SCREEN = 5 * Process.THREAD_PRIORITY_LESS_FAVORABLE

        /** Measured on 2,400 words: every misread line has a letter below this. Many correct ones do too, which only costs time. */
        const val SURE = 0.72f

        /** The gap after a "1" is easily taken for a space: "wa.me/6281 23456789". Not when the line is a bit narrower. */
        const val NARROWER = 0.85f

        /** ML Kit refuses anything smaller. */
        const val SMALLEST = 32
    }
}
