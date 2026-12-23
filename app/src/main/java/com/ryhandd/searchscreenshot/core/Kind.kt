package com.ryhandd.searchscreenshot.core

/** What a screenshot is about. One screenshot can be several kinds at once, so they are stored as bits. */
enum class Kind(val bit: Int) {
    TRANSACTION(1),
    RECEIPT(2),
    CHAT(4),
    LINK(8);

    companion object {
        fun toMask(kinds: Set<Kind>) = kinds.fold(0) { mask, k -> mask or k.bit }
        fun fromMask(mask: Int) = entries.filterTo(LinkedHashSet()) { mask and it.bit != 0 }
    }
}

/** Decides the kinds of a screenshot from its text and layout. Rules only, nothing leaves the phone. */
object Classifier {

    fun classify(page: Page): Set<Kind> {
        val text = Norm.fold(page.text)
        return buildSet {
            if (isTransaction(text)) add(Kind.TRANSACTION)
            if (isReceipt(text)) add(Kind.RECEIPT)
            if (isChat(page, text)) add(Kind.CHAT)
            if (Links.find(page).isNotEmpty()) add(Kind.LINK)
        }
    }

    // ---- money ----

    private val MONEY = Regex("(?<![a-z])(?:rp|idr)\\.?\\s?\\d{1,3}(?:[.,]\\d{3})+|(?<![a-z])(?:rp|idr)\\.?\\s?\\d{3,}")

    private val MONEY_STRONG = words(
        "transfer", "transaksi", "no\\.? ?ref", "nomor referensi", "no\\.? referensi", "ref id", "biaya admin",
        "nominal", "rekening", "virtual account", "qris", "top ?up", "tarik tunai", "mutasi", "struk",
        "bukti pembayaran", "pembayaran berhasil", "pembayaran sukses", "payment successful", "transaction",
        "receipt", "e-?statement", "saldo akhir", "sumber dana",
    )
    private val MONEY_WEAK = words(
        "berhasil", "sukses", "total", "saldo", "bayar", "pembayaran", "dibayar", "penerima", "pengirim",
        "tanggal", "waktu", "invoice", "tagihan", "payment", "paid", "amount", "kembalian", "tunai", "debit", "kredit",
    )

    private fun isTransaction(text: String): Boolean {
        if (!MONEY.containsMatchIn(text)) return false
        return distinct(MONEY_STRONG, text) >= 1 && distinct(MONEY_STRONG, text) + distinct(MONEY_WEAK, text) >= 2 ||
            distinct(MONEY_WEAK, text) >= 3
    }

    // ---- parcels ----

    private val TRACKING_WORD = words("no\\.? ?resi", "nomor resi", "resi", "awb", "airwaybill", "tracking number", "no\\.? pelacakan", "nomor pelacakan")
    private val COURIER = words(
        "jne", "j&t", "j ?& ?t express", "jnt", "sicepat", "anteraja", "ninja ?(?:xpress|van)", "spx", "shopee ?express",
        "lion parcel", "tiki", "id ?express", "wahana", "pos indonesia", "gosend", "grab ?express", "paxel", "sap express", "rex", "lex",
    )
    private val SHIPPING = words(
        "lacak", "paket", "kurir", "pengiriman", "dikirim", "diantar", "pengantaran", "gudang", "sortir", "transit",
        "ekspedisi", "jasa kirim", "estimasi tiba", "out for delivery", "delivered", "shipment", "alamat pengiriman",
    )

    /** 8 to 20 characters, mostly digits, with an optional courier prefix: "LX4471920385", "0023 4567 8901". */
    private val TRACKING_NUMBER = Regex("(?<![\\w.])(?:[a-z]{1,6}-?)?\\d{8,18}[a-z]{0,2}(?![\\w])")

    private fun isReceipt(text: String): Boolean {
        val number = TRACKING_NUMBER.containsMatchIn(Norm.squeeze(text))
        val shipping = distinct(SHIPPING, text)
        return when {
            TRACKING_WORD.containsMatchIn(text) -> number || shipping >= 1
            COURIER.containsMatchIn(text) -> shipping >= 2 || number && shipping >= 1
            else -> number && shipping >= 3
        }
    }

    // ---- chat ----

    /** Clock at the end of a bubble, with up to a few characters of misread tick marks. */
    private val BUBBLE_CLOCK = Regex("(?:^|\\s)([01]?\\d|2[0-3])[.:][0-5]\\d(?:\\s?[ap]m)?(?:\\s?[^\\w\\s]{1,3}|\\s?[vw/]{1,3})?$")

    /** Whole month names only: "jangan" and "sepatu" also start like a month. */
    private const val MONTH = "(?:jan(?:uar[iy])?|feb(?:ruar[iy])?|mar(?:et|ch)?|apr(?:il)?|mei|may|jun[ie]?|jul[iy]?|" +
        "agu(?:stus)?|agt|aug(?:ust)?|sept?(?:ember)?|o[kc]t(?:ober)?|nov(?:ember)?|nop|de[sc](?:ember)?)\\b"
    private val DATE_NEAR = Regex("\\d{1,2}[\\s-]$MONTH|\\b$MONTH\\s\\d{1,2}(?![\\d.:])|\\d{1,2}[/-]\\d{1,2}")
    private val CHAT_INPUT = words("ketik pesan", "tulis pesan", "kirim pesan", "type a message", "write a message", "send message", "message", "pesan")
    private val CHAT_STATUS = words("online", "terakhir dilihat.*", "last seen.*", "mengetik.*", "sedang mengetik.*", "typing.*", "aktif .*", "active .*")
    private val CHAT_DAY = words("hari ini", "kemarin", "today", "yesterday")
    private val CHAT_NOTICE = words("terenkripsi", "dienkripsi", "end-to-end", "meneruskan pesan", "pesan ini dihapus", "pesan dihapus", "this message was deleted", "anda menghapus pesan ini")

    private fun isChat(page: Page, text: String): Boolean {
        val clocks = page.lines.filter { line ->
            val t = Norm.fold(line.text)
            line.box.top > page.height * 0.05 && BUBBLE_CLOCK.containsMatchIn(t) && !DATE_NEAR.containsMatchIn(t)
        }
        val left = clocks.count { it.box.right < page.width * 0.85 && it.box.centerX < page.width * 0.55 }
        val right = clocks.count { it.box.right >= page.width * 0.8 }
        val whole = page.lines.map { Norm.fold(it.text).trim() }

        var score = 0
        if (clocks.size >= 3) score += 2
        if (clocks.size >= 5) score += 1
        if (left >= 1 && right >= 1 && clocks.size >= 3) score += 2
        if (whole.any { CHAT_INPUT.matches(it) }) score += 2
        if (whole.any { CHAT_STATUS.matches(it) }) score += 2
        if (whole.any { CHAT_DAY.matches(it) }) score += 1
        if (CHAT_NOTICE.containsMatchIn(text)) score += 2
        return score >= 4
    }

    // ---- helpers ----

    /** Whole words only, so "resi" is not found in "presiden" or "resiko". */
    private fun words(vararg options: String) = Regex("(?<![a-z0-9])(?:${options.joinToString("|")})(?![a-z0-9])")

    private fun distinct(regex: Regex, text: String) = regex.findAll(text).map { it.value }.toSet().size
}
