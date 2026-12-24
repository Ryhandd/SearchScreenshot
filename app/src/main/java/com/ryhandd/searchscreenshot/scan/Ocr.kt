package com.ryhandd.searchscreenshot.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Process
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ryhandd.searchscreenshot.core.Box
import com.ryhandd.searchscreenshot.core.Code
import com.ryhandd.searchscreenshot.core.Draft
import com.ryhandd.searchscreenshot.core.Line
import com.ryhandd.searchscreenshot.core.Page
import com.ryhandd.searchscreenshot.core.Reading
import com.ryhandd.searchscreenshot.core.Snap
import com.ryhandd.searchscreenshot.core.Word
import com.ryhandd.searchscreenshot.data.ImageFile
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Reads text and QR codes from images with the models that ship inside the app, so no connection is ever needed. */
class Ocr(private val context: Context) {

    private val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.Builder().setExecutor(thread("ocr")).build()) }

    private val scanner by lazy {
        BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).setExecutor(thread("qr")).build())
    }

    /** One at a time. The threads that do the work take over the priority of the one that starts them. */
    private fun thread(name: String) = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { work ->
        Thread({
            Process.setThreadPriority(BEHIND_THE_SCREEN)
            work.run()
        }, name)
    }.apply { allowCoreThreadTimeOut(true) }

    /** Reads an image. Unless it has to be [thorough], doubtful lines are only pointed out, which saves about half of the time. */
    suspend fun read(uri: Uri, thorough: Boolean = true): Draft = ImageFile(context, uri).use { image ->
        val lines = ArrayList<Line>()
        val doubtful = LinkedHashMap<Int, Line>()
        var codes: List<Code>? = null
        eachStrip(image) { strip ->
            coroutineScope {
                // Both at once hardly take longer than the text alone.
                val search = if (strip.isAll) async { codesOn(strip) } else null
                for (found in detect(strip.bitmap)) {
                    if (!strip.owns(found.line)) continue
                    if (!found.sure && !thorough) doubtful[lines.size] = found.line.moved(strip::toImage)
                    lines += snapped(if (found.sure || !thorough) found.line else settled(found.line, strip.bitmap), strip.bitmap)
                        .moved(strip::toImage)
                }
                codes = search?.await()
            }
        }
        Draft(Page(image.width, image.height, lines, codes ?: findCodes(image)), doubtful).withoutNoise()
    }

    /** Does what is left to do on the [draft] of the same image. The result is what reading it thoroughly would have given. */
    suspend fun check(uri: Uri, draft: Draft): Draft = ImageFile(context, uri).use { image ->
        val lines = draft.page.lines.toMutableList()
        eachStrip(image, needed = { rows -> draft.doubtful.values.any { it.box.centerY in rows } }) { strip ->
            for ((i, line) in draft.doubtful) {
                if (line.box.centerY !in strip.rows) continue
                lines[i] = snapped(settled(line.moved(strip::fromImage), strip.bitmap), strip.bitmap).moved(strip::toImage)
            }
        }
        Draft(draft.page.copy(lines = lines, codes = draft.page.codes ?: findCodes(image))).withoutNoise()
    }

    /**
     * A part of an image that starts [top] rows down and is [sample] times smaller. [rows] are the rows of the image that
     * belong to it, the others are only there so that nothing is cut in two.
     */
    private class Strip(val bitmap: Bitmap, val top: Int, val rows: IntRange, val sample: Int) {
        val isAll get() = rows == ALL

        fun toImage(box: Box) = with(box) { Box(left * sample, top * sample + this@Strip.top, right * sample, bottom * sample + this@Strip.top) }

        fun fromImage(box: Box) = with(box) {
            Box(left / sample, (top - this@Strip.top) / sample, right / sample, (bottom - this@Strip.top) / sample)
        }

        fun owns(line: Line) = toImage(line.box).centerY in rows

        companion object {
            val ALL = Int.MIN_VALUE..Int.MAX_VALUE
        }
    }

    /**
     * Calls [block] with the image. Scrolling screenshots can be tens of thousands of pixels tall and would not fit in memory.
     * They come in strips of which two always share [shared] rows: a line in there belongs to the strip whose half it is in.
     * Strips that are not [needed] are left out.
     */
    private suspend fun eachStrip(
        image: ImageFile,
        shared: Int = OVERLAP,
        needed: (IntRange) -> Boolean = { true },
        block: suspend (Strip) -> Unit,
    ) {
        // Only photos are this wide. They have far more pixels than it takes to read what is on them.
        var sample = 1
        while (image.width / sample > WIDEST) sample *= 2

        suspend fun use(bitmap: Bitmap, top: Int, rows: IntRange) = try {
            block(Strip(bitmap, top, rows, sample))
        } finally {
            bitmap.recycle()
        }

        if (image.height <= WHOLE_LIMIT * sample) {
            if (needed(Strip.ALL)) use(image.whole(sample), 0, Strip.ALL)
            return
        }
        val overlap = shared * sample
        var top = 0
        while (true) {
            val bottom = minOf(top + TILE * sample, image.height)
            val last = bottom == image.height
            val rows = (if (top == 0) Int.MIN_VALUE else top + overlap / 2)..(if (last) Int.MAX_VALUE else bottom - overlap / 2 - 1)
            if (needed(rows)) use(image.part(Box(0, top, image.width, bottom), sample), top, rows)
            if (last) return
            top += TILE * sample - overlap
        }
    }

    // ---- codes ----

    /** Looks for codes only. They have to be in one piece, and are as wide as they are tall, so a phone cannot show larger ones. */
    private suspend fun findCodes(image: ImageFile): List<Code> {
        val codes = ArrayList<Code>()
        eachStrip(image, shared = TILE / 2) { codes += codesOn(it) }
        return codes.distinctBy { it.text }
    }

    private suspend fun codesOn(strip: Strip): List<Code> {
        if (minOf(strip.bitmap.width, strip.bitmap.height) < SMALLEST) return emptyList()
        val found = try {
            scanner.process(InputImage.fromBitmap(strip.bitmap, 0)).result()
        } catch (e: Exception) {
            // The text matters more. It must not get lost because of this.
            Log.w(TAG, "Cannot look for QR codes", e)
            return emptyList()
        }
        return found
            .mapNotNull { code -> code.rawValue?.let { text -> code.boundingBox?.let { Code(text, strip.toImage(Box(it.left, it.top, it.right, it.bottom))) } } }
            .filter { it.text.isNotBlank() && it.text.length <= LONGEST }
            .distinctBy { it.text }
    }

    // ---- text ----

    private class Found(val line: Line, val sure: Boolean)

    private suspend fun detect(bitmap: Bitmap): List<Found> {
        currentCoroutineContext().ensureActive()
        if (minOf(bitmap.width, bitmap.height) < SMALLEST) return emptyList()
        return reader.process(InputImage.fromBitmap(bitmap, 0)).result().textBlocks.flatMap { it.lines }.mapNotNull { line ->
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

    /** Cannot be cancelled half way: the bitmap must not be recycled while it is still being read. */
    private suspend fun <T> Task<T>.result(): T = suspendCoroutine { waiting ->
        addOnSuccessListener { waiting.resume(it) }
        addOnFailureListener { waiting.resumeWithException(it) }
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

    private companion object {
        const val TAG = "Ocr"
        const val WHOLE_LIMIT = 4096
        const val WIDEST = 2600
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

        /** No QR code holds more letters than this. */
        const val LONGEST = 4300
    }
}
