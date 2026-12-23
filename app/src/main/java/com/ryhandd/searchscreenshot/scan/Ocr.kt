package com.ryhandd.searchscreenshot.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Line
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.Snap
import com.ryhandd.searchscreenshot.core.Word
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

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

    private suspend fun recognise(bitmap: Bitmap): List<Line> {
        // Cannot be cancelled half way: the bitmap must not be recycled while it is still being read.
        val result = suspendCoroutine<Text> { waiting ->
            client.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { waiting.resume(it) }
                .addOnFailureListener { waiting.resumeWithException(it) }
        }
        return result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.elements
                .mapNotNull { e -> e.boundingBox?.let { b -> Word(e.text, Box(b.left, b.top, b.right, b.bottom)) } }
                .filter { it.text.isNotBlank() }
                .takeIf { it.isNotEmpty() }
                ?.let { snapped(Line(it), bitmap) }
        }
    }

    /** Puts the word boxes exactly around the letters. */
    private fun snapped(line: Line, bitmap: Bitmap): Line {
        val room = (line.box.height * Snap.MARGIN).toInt()
        val left = (line.box.left - room).coerceAtLeast(0)
        val width = minOf(line.box.right + room, bitmap.width) - left
        val top = line.box.top.coerceAtLeast(0)
        val height = minOf(line.box.bottom, bitmap.height) - top
        if (width <= 0 || height <= 0) return line
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        return Snap.words(line, pixels, left, width)
    }

    private fun open(uri: Uri) = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")

    private companion object {
        const val WHOLE_LIMIT = 4096
        const val TILE = 2400
        const val OVERLAP = 240
    }
}
