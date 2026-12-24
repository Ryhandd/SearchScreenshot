package com.ryhandd.searchscreenshot.core

/** Finds the numbers that somebody will want to type in elsewhere: where the money goes, how much it is, and where a parcel is. */
object Numbers {

    enum class What { PARCEL, ACCOUNT, VIRTUAL_ACCOUNT, AMOUNT }

    /** [shown] is how it stands on the screenshot. [copy] is what a form accepts: without spaces, dots and "Rp". */
    data class Item(val what: What, val shown: String, val copy: String)

    /** Of each kind. More would be a list, and nobody picks from that faster than from the picture. */
    private const val MANY = 3

    fun find(page: Page): List<Item> {
        val rows = page.rows()
        val kinds = Classifier.classify(page)
        val parcels = ArrayList<Item>()
        val accounts = ArrayList<Item>()
        rows.forEachIndexed { r, row ->
            val text = row.joinToString(" ") { it.text }
            val folded = Norm.fold(text)
            var from = 0
            for (match in LONG.findAll(folded)) {
                val around = Around(rows, r, folded, from, match.range)
                from = match.range.last + 1
                val shown = text.substring(match.range)
                when {
                    isParcel(match, around, Kind.RECEIPT in kinds) -> parcels += Item(What.PARCEL, shown, shown.bare().uppercase())
                    isAccount(match, around, Kind.TRANSACTION in kinds) ->
                        accounts += Item(if (around.says(VIRTUAL)) What.VIRTUAL_ACCOUNT else What.ACCOUNT, shown, shown.bare())
                }
            }
        }
        val all = parcels.distinctBy { it.copy }.take(MANY) + accounts.distinctBy { it.copy }.take(MANY) + amounts(rows)
        return all.distinctBy { it.copy }
    }

    private fun String.bare() = filter(Char::isLetterOrDigit)

    /**
     * The text next to a number. What it means is said to the left of it, but not before the number that came last, which ends
     * at [from]. When nothing is there, it is in the row above.
     */
    private class Around(rows: List<List<Line>>, r: Int, row: String, from: Int, range: IntRange) {
        val before: String = listOf(row.substring(from, range.first), row.substring(0, range.first))
            .find { it.any(Char::isLetter) } ?: above(rows, r)
        val after: String = row.substring(range.last + 1)

        private fun above(rows: List<List<Line>>, r: Int): String {
            val upper = rows.getOrNull(r - 1) ?: return ""
            val gap = rows[r].minOf { it.box.top } - upper.maxOf { it.box.bottom }
            return if (gap < rows[r].maxOf { it.box.height } * 2) upper.joinToString(" ") { Norm.fold(it.text) } else ""
        }

        /** True when [label] is there, and nothing closer to the number says that it is something else. */
        fun says(label: Regex): Boolean {
            val at = label.findAll(before).lastOrNull()?.range?.last ?: return false
            return at > (OTHER.findAll(before).lastOrNull()?.range?.last ?: -1)
        }
    }

    // ---- parcels and accounts ----

    /** 8 to 19 digits, in groups or not, maybe with the letters of a courier around them. Not a part of an address or of "****1234". */
    private val LONG = Regex("(?<![\\w.,*/=@#+-])([a-z]{1,6}-?)?\\d(?:[ -]?\\d){7,18}[a-z]{0,2}(?![\\w*/]|[.,]\\d)")

    private val PARCEL = words("(?:no\\.? ?|nomor )?resi", "awb", "airwaybill", "tracking(?: number| no\\.?| id)?", "(?:no\\.?|nomor|kode) pelacakan")
    private val ACCOUNT = words("(?:no\\.? ?|nomor )?rekening", "no\\.? ?rek", "norek", "rek")
    private val VIRTUAL = words("virtual account", "(?:no\\.? ?|nomor |kode )?va")
    private val BANK = words(
        "bank", "bca", "bri", "bni", "btn", "bsi", "mandiri", "cimb", "permata", "danamon", "ocbc", "panin", "maybank", "mega", "jago",
        "seabank", "jenius", "btpn", "neo", "allo", "blu", "superbank", "krom", "muamalat", "bukopin", "sinarmas",
    )
    private val WALLET = words("dana", "ovo", "go-?pay", "shopee ?pay", "link ?aja", "isaku")
    private val TO = Regex("(?<![a-z])(?:ke|kepada|tujuan) ?:? ?$")

    /** Numbers that look the same but are of no use to anybody else. */
    private val OTHER = words(
        "ref", "reff", "referensi", "reference", "(?:id|no\\.?|nomor|kode) ?(?:transaksi|trx|transaction)", "transaction id", "order(?: id)?",
        "pesanan", "invoice", "inv", "faktur", "nik", "ktp", "npwp", "terminal", "merchant(?: id)?", "pelanggan", "customer", "stan", "batch",
        "approval", "trace", "kartu", "card", "telp", "tlp", "telepon", "hp", "wa", "whatsapp", "phone", "booking", "token", "barcode", "imei",
    )
    private val NOT_A_COURIER = setOf("inv", "ord", "order", "trx", "ref", "id", "no", "rp", "idr", "hp", "wa", "nik", "imei", "ktp", "npwp", "va")

    private fun isParcel(match: MatchResult, around: Around, receipt: Boolean): Boolean {
        val letters = match.groupValues[1].filter(Char::isLetter)
        if (letters in NOT_A_COURIER) return false
        if (around.says(PARCEL)) return true
        // "LX4471920385" explains itself, as long as the rest of the page is about a parcel.
        return receipt && letters.length >= 2 && !OTHER.containsMatchIn(around.before)
    }

    private fun isAccount(match: MatchResult, around: Around, transaction: Boolean): Boolean {
        val digits = match.value.filter(Char::isDigit)
        if (match.value.any(Char::isLetter) || digits.length < 9) return false
        val phone = digits.length in 10..14 && (digits.startsWith("08") || digits.startsWith("628"))
        return when {
            // The number of a wallet is a phone number, and any other phone number is just that.
            phone && WALLET.containsMatchIn(around.before + " " + around.after) -> true
            around.says(ACCOUNT) || around.says(VIRTUAL) -> true
            phone -> false
            OTHER.containsMatchIn(around.before) -> false
            BANK.containsMatchIn(around.before + " " + around.after) -> true
            else -> transaction && TO.containsMatchIn(around.before)
        }
    }

    // ---- money ----

    private val MONEY = Regex("(?<![a-z])(?:rp|idr)\\.? ?(\\d{1,3}(?:[.,]\\d{3})+|\\d{3,})(?:[.,]\\d{2}(?!\\d))?(?!\\d)")
    private val MAIN = words("(?:grand )?total\\w*", "jumlah", "nominal", "(?:di|mem)?bayar\\w*", "pembayaran", "tagihan", "transfer")
    private val ASIDE = words(
        "sub ?total\\w*", "biaya", "admin", "ongkir", "ongkos", "diskon", "potongan", "cashback", "saldo", "kembali", "kembalian", "tunai", "pajak", "ppn", "hemat", "poin",
    )

    /** The total rather than the small change. With too many of the same kind, as in a shop, none of them is meant. */
    private fun amounts(rows: List<List<Line>>): List<Item> {
        val heights = rows.flatten().map { it.box.height }.sorted()
        if (heights.isEmpty()) return emptyList()
        val large = heights[heights.size / 2] * 1.5f
        val found = LinkedHashMap<String, Pair<Item, Int>>()
        rows.forEachIndexed { r, row ->
            // "Rp" is often much smaller than the number, and then the OCR takes them for two lines.
            val text = row.joinToString(" ") { it.text }
            val folded = Norm.fold(text)
            var from = 0
            for (match in MONEY.findAll(folded)) {
                val label = Around(rows, r, folded, from, match.range).before
                from = match.range.last + 1
                val value = match.groupValues[1].bare().trimStart('0')
                if (value.isEmpty()) continue
                val weight = when {
                    ASIDE.containsMatchIn(label) -> -1
                    MAIN.containsMatchIn(label) -> 2
                    row.filter { it.text.any(Char::isDigit) }.maxOf { it.box.height } >= large -> 2
                    else -> 0
                }
                if (weight > (found[value]?.second ?: Int.MIN_VALUE)) found[value] = Item(What.AMOUNT, text.substring(match.range), value) to weight
            }
        }
        val best = found.values.maxOfOrNull { it.second } ?: return emptyList()
        val chosen = found.values.filter { it.second == best }.map { it.first }
        return if (chosen.size <= MANY || best > 0) chosen.take(MANY) else emptyList()
    }

    /** Whole words only, so "dana" is not found in "danau". */
    private fun words(vararg options: String) = Regex("(?<![a-z0-9])(?:${options.joinToString("|")})(?![a-z0-9])")
}
