package com.ryhandd.searchscreenshot

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.PrintWriter
import java.util.Locale
import kotlin.random.Random
import org.junit.Test
import org.junit.runner.RunWith

/** Temporary: reads the same pages at different sizes and writes down what comes out. */
@RunWith(AndroidJUnit4::class)
class OcrTrial {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private lateinit var out: PrintWriter

    private class Variant(val name: String, val sx: Float, val sy: Float = sx, val dx: Float = 0f, val dy: Float = 0f)

    private val variants = listOf(
        Variant("1.00", 1f), Variant("0.50", 0.5f), Variant("0.60", 0.6f), Variant("0.67", 0.67f), Variant("0.75", 0.75f),
        Variant("0.85", 0.85f), Variant("1.25", 1.25f), Variant("1.50", 1.5f), Variant("2.00", 2f),
        Variant("geser", 1f, 1f, 7f, 5f), Variant("sempit", 0.85f, 1f), Variant("lebar", 1.15f, 1f),
    )

    private fun read(bitmap: Bitmap): Pair<Text, Long> {
        val start = SystemClock.elapsedRealtime()
        val text = Tasks.await(client.process(InputImage.fromBitmap(bitmap, 0)))
        return text to SystemClock.elapsedRealtime() - start
    }

    private fun Bitmap.changed(v: Variant): Bitmap {
        val w = (width * v.sx).toInt()
        val h = (height * v.sy).toInt()
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(result).apply {
            drawColor(getPixel(2, 2))
            drawBitmap(this@changed, Matrix().apply { setScale(v.sx, v.sy); postTranslate(v.dx, v.dy) }, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return result
    }

    private fun row(page: String, variant: String, ms: Long, l: Float, t: Float, r: Float, b: Float, text: String, detail: String = "") =
        out.println(listOf(page, variant, ms, l.toInt(), t.toInt(), r.toInt(), b.toInt(), text.replace('\t', ' ').replace('\n', ' '), detail).joinToString("\t"))

    /** Every letter with its place and how sure the OCR is. */
    private fun letters(line: Text.Line) = line.elements.joinToString("  ") { e ->
        "%.2f=".format(Locale.US, e.confidence) + e.symbols.joinToString(" ") { s ->
            "${s.text}:${s.boundingBox?.left}:${s.boundingBox?.right}:${"%.2f".format(Locale.US, s.confidence)}"
        }
    }

    private fun trial(page: String, bitmap: Bitmap) {
        var first: Text? = null
        for (v in variants) {
            val picture = bitmap.changed(v)
            val (text, ms) = read(picture)
            picture.recycle()
            if (first == null) first = text
            for (line in text.textBlocks.flatMap { it.lines }) {
                val b = line.boundingBox ?: continue
                row(page, v.name, ms, (b.left - v.dx) / v.sx, (b.top - v.dy) / v.sy, (b.right - v.dx) / v.sx, (b.bottom - v.dy) / v.sy, line.text, letters(line))
            }
        }
        // Every line once more by itself, at three sizes.
        for (line in first!!.textBlocks.flatMap { it.lines }) {
            val b = line.boundingBox ?: continue
            val h = b.height()
            val area = Rect(b.left - h, b.top - h / 2, b.right + h, b.bottom + h / 2)
            if (!area.intersect(0, 0, bitmap.width, bitmap.height)) continue
            val crop = Bitmap.createBitmap(bitmap, area.left, area.top, area.width(), area.height())
            for (s in listOf(0.7f, 1f, 1.5f)) {
                val picture = crop.changed(Variant("", s))
                if (picture.width < 32 || picture.height < 32) continue
                val (text, ms) = read(picture)
                row(page, "baris$s", ms, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), text.textBlocks.flatMap { it.lines }.joinToString(" ") { it.text })
            }
        }
        out.flush()
        bitmap.recycle()
    }

    @Test fun measure() {
        File(context.getExternalFilesDir(null), "coba.tsv").printWriter().use { writer ->
            out = writer
            val random = Random(11)
            for (size in listOf(30f, 34f, 38f, 42f, 46f, 50f, 56f)) for (dark in listOf(false, true)) {
                val name = "buatan-${size.toInt()}-${if (dark) "gelap" else "terang"}"
                val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap).apply { drawColor(if (dark) Color.rgb(17, 27, 33) else Color.WHITE) }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = if (dark) Color.rgb(233, 237, 239) else Color.rgb(29, 33, 38)
                    textSize = size
                }
                var y = 120f
                var n = 0
                while (y < 2360) {
                    paint.typeface = if (n % 4 == 3) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    val text = StringBuilder()
                    while (true) {
                        val next = if (random.nextInt(9) == 0) SPECIAL[random.nextInt(SPECIAL.size)] else WORDS[random.nextInt(WORDS.size)]
                        val longer = if (text.isEmpty()) next.replaceFirstChar { it.uppercase() } else "$text $next"
                        if (paint.measureText(longer) > 960) break
                        text.clear().append(longer)
                    }
                    canvas.drawText(text.toString(), 60f, y, paint)
                    row(name, "benar", 0, 60f, y - size * 0.75f, 60 + paint.measureText(text.toString()), y + size * 0.2f, text.toString())
                    y += size * 2.1f
                    n++
                }
                trial(name, bitmap)
            }
            for (file in File("/data/local/tmp/contoh").listFiles().orEmpty().sortedBy { it.name }) {
                val whole = BitmapFactory.decodeFile(file.path) ?: continue
                trial(file.name, if (whole.height > 2400) Bitmap.createBitmap(whole, 0, 0, whole.width, 2400) else whole)
            }
        }
    }

    private companion object {
        val SPECIAL = listOf(
            "https://toko.example.com/sepatu-lari", "https://wa.me/628123456789", "bit.ly/3kWmNz9", "daftar.example.com/seminar-ui",
            "https://www.example.co.id/promo/minuman", "admin@example.com", "Rp1.250.000", "Rp350.000", "LX4471920385", "261220140298",
            "08.45 WITA", "17.30 WIB", "JNE", "mnemonic", "Rp27.500", "0812-3456-7890", "No. 14", "WIFI", "QRIS", "example.org/immune",
        )
        val WORDS = """
            penerima pengirim nominal rekening berhasil transaksi pembayaran jumlah minimum maksimum memakai menemukan nama nomor
            alamat rumah malam minggu senin selasa rabu kamis jumat sabtu minuman makanan kemarin besok lusa minta tolong kirim
            gambar layar pesan semua sudah belum mungkin memang dalam aman nyaman komputer statistika praktikum antarmuka seminar
            sertifikat pendaftaran peserta materi promo diskon pesanan dibatalkan voucher ongkos anggota akun ketentuan syarat
            jaringan basis data grafika jadwal kuliah kampus dosen mahasiswa tugas kelompok presentasi pertemuan ruangan gedung
            lantai kamar kunci mandi lampu kabel mesin motor mobil ban oli bengkel kurir paket gudang berangkat diserahkan tiba
            menunggu konfirmasi lunas tagihan listrik pulsa token meteran wewenang warna wajah waktu warung swalayan mewah
            sepatu lari putih hitam merah ukuran stok habis tinggal harga murah mahal bulan tahun tanggal jam menit pukul
            aku kamu kita mereka dia siapa kapan dimana mengapa bagaimana karena supaya sambil sampai selama setelah sebelum
            ibu ayah kakak adik teman saudara tetangga bank kartu kredit debit tunai kembalian struk belanja telur minyak gula
            beras garam kopi teh susu roti mentega cokelat ayam ikan daging sayur bayam wortel tomat bawang cabai rawit
            hubungi nomer untuk info lengkap kunjungi situs unduh aplikasi masuk keluar ubah hapus simpan bagikan salin buka
        """.trim().split(Regex("\\s+"))
    }
}
