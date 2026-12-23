package com.ryhandd.searchscreenshot.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Line
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.Reading
import com.ryhandd.searchscreenshot.core.Snap
import com.ryhandd.searchscreenshot.core.Word
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Reads text from images with the model that ships inside the app, so no connection is ever needed. */
class Ocr(private val context: Context) {

    private val client by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun read(uri: Uri): Page {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        return if (bounds.outHeight > WHOLE_LIMIT) readInTiles(uri) else readWhole(uri)
    }

    private suspend fun readWhole(uri: Uri): Page {
        val bitmap = open(uri).use { BitmapFactory.decodeStream(it) } ?: throw IOException("Cannot decode $uri")
        return try {
            Page(bitmap.width, bitmap.height, recognise(bitmap))
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Scrolling screenshots can be tens of thousands of pixels tall and would not fit in memory.
     * They are read in overlapping strips; a line in the overlap belongs to the strip whose half it is in.
     */
    private suspend fun readInTiles(uri: Uri): Page {
        val decoder = open(uri).use { stream ->
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(stream, false)
        } ?: throw IOException("Cannot decode $uri")
        try {
            val lines = ArrayList<Line>()
            var top = 0
            while (true) {
                val bottom = minOf(top + TILE, decoder.height)
                val first = top == 0
                val last = bottom == decoder.height
                val from = if (first) Int.MIN_VALUE else top + OVERLAP / 2
                val until = if (last) Int.MAX_VALUE else bottom - OVERLAP / 2
                val bitmap = decoder.decodeRegion(Rect(0, top, decoder.width, bottom), BitmapFactory.Options())
                try {
                    recognise(bitmap)
                        .map { line -> Line(line.words.map { it.copy(box = it.box.offset(0, top)) }) }
                        .filterTo(lines) { it.box.centerY in from..<until }
                } finally {
                    bitmap.recycle()
                }
                if (last) break
                top += TILE - OVERLAP
            }
            return Page(decoder.width, decoder.height, lines)
        } finally {
            decoder.recycle()
        }
    }

    private suspend fun recognise(bitmap: Bitmap): List<Line> =
        detect(bitmap).map { snapped(if (it.sure) it.line else settled(it.line, bitmap), bitmap) }

    private class Found(val line: Line, val sure: Boolean)

    private suspend fun detect(bitmap: Bitmap): List<Found> {
        currentCoroutineContext().ensureActive()
        // Cannot be cancelled half way: the bitmap must not be recycled while it is still being read.
        val result = suspendCoroutine<Text> { waiting ->
            client.process(InputImage.fromBitmap(bitmap, 0))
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

        /** Measured on 2,400 words: every misread line has a letter below this. Many correct ones do too, which only costs time. */
        const val SURE = 0.72f

        /** The gap after a "1" is easily taken for a space: "wa.me/6281 23456789". Not when the line is a bit narrower. */
        const val NARROWER = 0.85f

        /** ML Kit refuses anything smaller. */
        const val SMALLEST = 32
    }
}
