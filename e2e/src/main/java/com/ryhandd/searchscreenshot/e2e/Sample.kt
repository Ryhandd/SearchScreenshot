package com.ryhandd.searchscreenshot.e2e

import android.content.ContentValues
import android.provider.MediaStore.Images.Media
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals

/**
 * The made-up screenshots in `e2e/contoh`, named the way different phones name theirs.
 * Their ages lie right on and right behind the edges of the date filter.
 *
 * @param unique a word that no other sample contains
 */
enum class Sample(
    val file: String,
    private val daysAgo: Long,
    private val time: String,
    val kind: String?,
    val unique: String,
    val shoes: Boolean,
    private val naming: (LocalDateTime) -> String,
) {
    BANK("transfer.png", 0, "14:02", "TRANSACTION", "langkah", true, { "Screenshot_${it.stamp("yyyyMMdd-HHmmss")}.png" }),
    CHAT("chat.jpg", 1, "19:25", "CHAT", "dibuang", true, { "Screenshot_${it.stamp("yyyyMMdd_HHmmss")}_WhatsApp.jpg" }),
    NIGHT("gelap.png", 2, "21:08", "CHAT", "kampus", true, { "Screenshot_${it.stamp("yyyy-MM-dd-HH-mm-ss")}-12_0a1b2c.png" }),
    PARCEL("resi.png", 3, "09:11", "RECEIPT", "lx4471920385", true, { "Screenshot_${it.stamp("yyyyMMdd-HHmmss")}_Toko.png" }),
    SHOP("web.png", 6, "21:40", "LINK", "keranjang", true, { "Screenshot ${it.stamp("yyyy-MM-dd")} at ${it.stamp("HH.mm.ss")}.png" }),
    SEMINAR("seminar.jpg", 7, "10:05", "LINK", "sertifikat", false, { "Screenshot_${it.stamp("yyyy-MM-dd-HH-mm-ss")}-91.jpg" }),
    NOTES("catatan.png", 12, "08:30", null, "futsal", true, { "Screenshot_${it.stamp("yyyyMMdd-HHmmss")}.png" }),
    STORE("struk.png", 29, "16:44", "TRANSACTION", "kembalian", false, { "Screenshot_${it.stamp("yyyyMMdd_HHmmss")}.png" }),
    TIMETABLE("jadwal.png", 30, "07:15", null, "statistika", false, { "Screenshot_${it.stamp("yyyyMMdd-HHmmss")}.png" }),
    GAME("gim.jpg", 45, "22:10", null, "hadiah", true, { "Screenshot_${it.stamp("yyyyMMdd_HHmmss")}_Gim.jpg" }),
    PICTURE("gambar.png", 60, "17:50", null, "", false, { "Screenshot_${it.stamp("yyyyMMdd-HHmmss")}.png" }),
    TERMS("panjang.png", 400, "13:37", null, "hemat25", false, { "Screenshot_${it.stamp("yyyyMMdd-HHmmss")}_Promo.png" });

    val day: LocalDate get() = LocalDate.now().minusDays(daysAgo)
    private val taken: LocalDateTime get() = day.atTime(LocalTime.parse(time))
    private val fileName get() = naming(taken)

    /** The time as the result list shows it. */
    val shownTime: String get() = if (day.year == LocalDate.now().year) taken.stamp("d MMM, HH.mm") else fullTime

    /** The same with the year, as in the gallery's descriptions and above an opened screenshot. */
    val fullTime: String get() = taken.stamp("d MMM yyyy, HH.mm")

    fun bytes(): ByteArray = Phone.context.assets.open(file).use { it.readBytes() }

    /** Removes the image for good, like a gallery app without a trash would. */
    fun delete() {
        val gone = Phone.context.contentResolver.delete(Media.EXTERNAL_CONTENT_URI, "${Media.DISPLAY_NAME} = ?", arrayOf(fileName))
        assertEquals("$fileName was not deleted", 1, gone)
    }

    private fun save(fileName: String = this.fileName) {
        val resolver = Phone.context.contentResolver
        val row = ContentValues().apply {
            put(Media.DISPLAY_NAME, fileName)
            put(Media.MIME_TYPE, if (file.endsWith(".png")) "image/png" else "image/jpeg")
            put(Media.RELATIVE_PATH, "Pictures/Screenshots")
            put(Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(Media.EXTERNAL_CONTENT_URI, row)) { "Cannot save $file" }
        checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes()) }
        resolver.update(uri, ContentValues().apply { put(Media.IS_PENDING, 0) }, null, null)
    }

    companion object {
        /** So many that reading them takes a few minutes. */
        const val MANY = 100

        /** Makes sure that exactly these images are on the phone. Does nothing when they already are. */
        fun install() = install(entries.map { it.fileName to it })

        /** What piles up on a phone over the months: copies of the smaller samples, one per minute. */
        fun installMany() {
            val small = entries - TERMS - PICTURE
            install(
                List(MANY) { i ->
                    val sample = small[i % small.size]
                    "Screenshot_${LocalDate.of(2025, 3, 1).atTime(8, 0).plusMinutes(i.toLong()).stamp("yyyyMMdd-HHmmss")}.${sample.file.substringAfter('.')}" to sample
                },
            )
        }

        private fun install(files: List<Pair<String, Sample>>) {
            val names = files.map { it.first }.sorted()
            if (onThePhone() == names) return
            Phone.sh("content delete --uri content://media/external/images/media")
            for ((name, sample) in files) sample.save(name)
            assertEquals(names, onThePhone())
        }

        private fun onThePhone(): List<String> =
            Phone.sh("content query --uri content://media/external/images/media --projection _display_name")
                .lines().filter { it.startsWith("Row:") }.map { it.substringAfter("_display_name=") }.sorted()
    }
}

val Indonesian: Locale = Locale.forLanguageTag("id-ID")

private fun LocalDateTime.stamp(pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, Indonesian))
