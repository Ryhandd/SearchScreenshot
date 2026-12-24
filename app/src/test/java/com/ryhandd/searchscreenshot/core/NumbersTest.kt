package com.ryhandd.searchscreenshot.core

import com.ryhandd.searchscreenshot.core.Numbers.What
import org.junit.Assert.assertEquals
import org.junit.Test

class NumbersTest {

    /** Rows from top to bottom. Whatever stands behind a "|" is at the right edge. */
    private fun page(vararg rows: String, gap: Int = 100) = PageBuilder().apply {
        rows.forEachIndexed { i, row ->
            val sides = row.split("|")
            if (sides[0].isNotEmpty()) at(80, 200 + i * gap, sides[0])
            if (sides.size > 1) rightAt(1000, 200 + i * gap, sides[1])
        }
    }.build()

    private fun check(page: Page, vararg expected: Pair<What, String>) =
        assertEquals(page.text, expected.toList(), Numbers.find(page).map { it.what to it.copy })

    @Test fun samples() {
        check(Samples.transfer, What.AMOUNT to "350000")
        check(Samples.parcel, What.PARCEL to "LX4471920385")
        check(Samples.browser, What.AMOUNT to "350000")
        for (page in listOf(Samples.chat, Samples.chatCropped, Samples.schedule, Samples.note)) check(page)
    }

    @Test fun showsItLikeTheScreenshotAndCopiesItLikeAForm() {
        val items = Numbers.find(page("No. Rekening|1190 0112 3451", "Nominal|Rp350.000,00"))
        assertEquals(listOf("1190 0112 3451" to "119001123451", "Rp350.000,00" to "350000"), items.map { it.shown to it.copy })
    }

    @Test fun parcels() {
        check(page("Paket sedang diantar kurir", "J&T Express", "JP8812345678", "Estimasi tiba besok"), What.PARCEL to "JP8812345678")
        check(page("Nomor Resi|0023 4567 8901", "Pengiriman reguler"), What.PARCEL to "002345678901")
        check(page("Resi: SPXID045678912345", "No. Pesanan|2412208ABCDEF"), What.PARCEL to "SPXID045678912345")
        check(page("Paket dikirim kurir", "No. pesanan|INV20261220123", "Estimasi tiba besok"))
    }

    @Test fun accounts() {
        check(page("Transfer ke BCA 1234567890 a.n. Budi"), What.ACCOUNT to "1234567890")
        check(page("Bank Mandiri", "1370-0112-34512", "a.n. Siti", gap = 60), What.ACCOUNT to "1370011234512")
        check(page("Kirim ke 1234567890 (BCA) ya"), What.ACCOUNT to "1234567890")
        check(page("Nomor VA|8808 0812 3456 7890"), What.VIRTUAL_ACCOUNT to "8808081234567890")
        check(page("BCA Virtual Account", "80777081234567890", gap = 60), What.VIRTUAL_ACCOUNT to "80777081234567890")
        check(page("DANA 0812-3456-7890 a.n. Rina"), What.ACCOUNT to "081234567890")
        check(page("WA 0812-3456-7890, BCA 1234567890"), What.ACCOUNT to "1234567890")
        check(page("BRI 002101123451509 / 1190 0112 3451"), What.ACCOUNT to "002101123451509", What.ACCOUNT to "119001123451")
    }

    @Test fun otherLongNumbersAreLeftAlone() {
        for (row in listOf(
            "Hubungi 0812-3456-7890", "Telp|081234567890", "NIK|7171012345678901", "Kartu 1234 5678 9012 3456", "No. Kartu BCA|1234567890123",
            "Rekening ****1234", "wa.me/6281234567890", "No. referensi|261220140298", "ID Transaksi BRI|261220140298123", "20.12.2026 14.02.33",
            "Stok 1.250.000.000",
        )) check(page(row))
    }

    @Test fun theTotalIsWhatMatters() {
        check(page("Beras 5 kg|Rp74.500", "Telur 1 kg|Rp28.000", "Total|Rp122.000", "Tunai|Rp150.000", "Kembalian|Rp28.000"), What.AMOUNT to "122000")
        check(
            page("Subtotal", "Rp120.000", "Biaya layanan", "Rp2.000", "Total pembayaran", "Rp122.000", gap = 60),
            What.AMOUNT to "122000",
        )
        check(page("Saldo|Rp2.150.000", "Tagihan|Rp350.000"), What.AMOUNT to "350000")
    }

    @Test fun theLargestNumberIsTheAmountEvenWithASmallRp() {
        val page = PageBuilder().at(80, 200, "Berhasil").at(300, 520, "Rp", 30).at(360, 480, "350.000", 90)
            .at(80, 700, "Dari saku utama").at(80, 800, "Rp9.000 poin").build()
        check(page, What.AMOUNT to "350000")
    }

    @Test fun aListOfPricesIsNotAnAmount() {
        check(page("Kaos|Rp90.000", "Celana|Rp150.000", "Topi|Rp45.000", "Tas|Rp210.000"))
        check(page("Kaos|Rp90.000", "Celana|Rp150.000"), What.AMOUNT to "90000", What.AMOUNT to "150000")
    }

    @Test fun nothingIsListedTwice() {
        check(page("Total|Rp350.000", "Bayar|Rp350.000", "Rek BRI 002101123451509", "Rekening|0021 0112 3451 509"), What.ACCOUNT to "002101123451509", What.AMOUNT to "350000")
    }
}
